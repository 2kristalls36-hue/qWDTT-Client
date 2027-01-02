package main

// Координатор восстановления: связывает машину состояний (recovery.go) с
// потоками, группами и stdin/stdout движка.
//
// Kotlin → Go (stdin): NET_CHANGED|<epoch>|address, NET_CHANGED|<epoch>|caps,
// необязательно NET_MOBILE|1 (сотовая сеть) и NET_MOBILE|0.
// Go → Kotlin (stdout): RECOVERY|<epoch>|healthy|suspect|recovering|restart
// при каждом переходе; restart — просьба перезапустить процесс (сам себя
// движок не перезапускает).

import (
	"context"
	"fmt"
	"log"
	"sort"
	"strconv"
	"strings"
	"sync"
	"sync/atomic"
	"time"
)

const recoveryTick = 250 * time.Millisecond

// streamHandle — поток (одна попытка RunSession) в глазах координатора.
// Поля lastRx/userRx обновляются из горутин приёма без блокировок.
type streamHandle struct {
	c        *recoveryCoordinator
	id       int
	group    int
	gen      int64
	credsGen string
	cancel   context.CancelFunc
	res      *seatReservation

	txSince     *atomic.Int64 // общий для поколения, UnixNano
	lastRx      atomic.Int64  // unix ms последнего пакета от сервера
	userRx      atomic.Int64  // unix ms последнего пользовательского пакета
	readyAt     atomic.Int64  // unix ms готовности к обмену (после Allocate)
	allocated   atomic.Bool
	canceled    atomic.Bool // отменён координатором (эпизод)
	deadlineHit atomic.Bool // не ответил за 8 с

	// Только горутина keepalive этого потока.
	probe     controlProbe
	sched     probeSchedule
	seenRx    int64
	lastFresh time.Time
}

type groupRec struct {
	normal    int
	had486    bool
	budgetOut bool
	refreshed bool
	request   context.Context
	cancel    context.CancelFunc
	retryAt   time.Time
}

type recoveryCoordinator struct {
	txSince     *atomic.Int64
	healthyAt   time.Time
	suspectLogs map[string]time.Time
	mu          sync.Mutex
	now         func() time.Time
	emit        func(string)
	m           *recoveryMachine
	handles     map[*streamHandle]struct{}
	groups      map[int]*groupRec
	control     map[int]bool
	wake        chan struct{}

	ledger     *allocLedger
	ledgerPath string
	seats      *seatBudget

	// Эпизод (с входа в RECOVERING, пока ёмкость не вернулась).
	episodeOpen   bool
	episodeStart  time.Time
	firstRespLogd bool
	userRxLogd    bool
	capacityLogd  bool
	registrations int
	mobile        atomic.Bool
}

func newRecoveryCoordinator(now func() time.Time, emit func(string)) *recoveryCoordinator {
	l := newAllocLedger()
	return &recoveryCoordinator{
		now:     now,
		emit:    emit,
		m:       newRecoveryMachine(),
		handles: map[*streamHandle]struct{}{},
		groups:  map[int]*groupRec{},
		control: map[int]bool{},
		wake:    make(chan struct{}),
		ledger:  l,
		seats:   newSeatBudget(l, turnQuotaPerCall),
	}
}

// recCoord — координатор процесса (один эпизод на процесс).
var recCoord = newRecoveryCoordinator(time.Now, func(s string) { fmt.Println(s) })

// ConfigureLedger включает файл состояния брошенных аллокаций.
func (c *recoveryCoordinator) ConfigureLedger(path string) {
	c.mu.Lock()
	defer c.mu.Unlock()
	c.ledgerPath = path
	if n := loadLedgerFile(path, c.ledger, c.now()); n > 0 {
		log.Printf("[Восстановление] Брошенные аллокации прошлого запуска: записей %d", n)
	}
}

// parseNetChanged разбирает NET_CHANGED|epoch|kind.
func parseNetChanged(line string) (epoch int64, kind string, ok bool) {
	parts := strings.Split(strings.TrimSpace(line), "|")
	if len(parts) != 3 || parts[0] != "NET_CHANGED" {
		return 0, "", false
	}
	e, err := strconv.ParseInt(strings.TrimSpace(parts[1]), 10, 64)
	if err != nil || e <= 0 {
		return 0, "", false
	}
	k := strings.TrimSpace(parts[2])
	if k != "address" && k != "caps" {
		return 0, "", false
	}
	return e, k, true
}

// HandleStdin разбирает команды NET_CHANGED и NET_MOBILE; true — команда распознана.
func (c *recoveryCoordinator) HandleStdin(line string) bool {
	switch {
	case strings.HasPrefix(line, "NET_CHANGED|"):
		if e, k, ok := parseNetChanged(line); ok {
			c.NetChanged(e, k)
		} else {
			log.Printf("[СЕТЬ] Команда не разобрана")
		}
		return true
	case strings.HasPrefix(line, "NET_MOBILE|"):
		c.mobile.Store(strings.TrimSpace(strings.TrimPrefix(line, "NET_MOBILE|")) == "1")
		return true
	}
	return false
}

func (c *recoveryCoordinator) NetChanged(epoch int64, kind string) {
	c.mu.Lock()
	defer c.mu.Unlock()
	now := c.now()
	r := c.m.NetChanged(now, epoch, kind)
	if r.Ignored {
		log.Printf("[СЕТЬ] Команда epoch %d (%s) пропущена: %s", epoch, kind, r.Reason)
		return
	}
	if kind == "address" {
		log.Printf("[СЕТЬ] адрес изменился (epoch %d)", epoch)
	} else {
		for _, g := range c.groups {
			g.stopRequest()
		}
		// Kotlin отменяет отложенный restart старого epoch.
		c.m.restartSent = false
		log.Printf("[СЕТЬ] параметры сети изменились (epoch %d)", epoch)
	}
	c.applyLocked(now, r)
}

// Silence — контрольный поток заметил тишину (HEALTHY → SUSPECT).
func (c *recoveryCoordinator) Silence(reason string) {
	c.mu.Lock()
	defer c.mu.Unlock()
	now := c.now()
	c.applyLocked(now, c.m.Silence(now, reason))
}

func (c *recoveryCoordinator) logSuspectLocked(now time.Time, reason string) bool {
	if last, ok := c.suspectLogs[reason]; ok && now.Sub(last) < 10*time.Second {
		return false
	}
	if c.suspectLogs == nil {
		c.suspectLogs = make(map[string]time.Time)
	}
	c.suspectLogs[reason] = now
	return true
}

func (c *recoveryCoordinator) applyLocked(now time.Time, r recResult) {
	if r.Ignored {
		return
	}
	if r.Restart {
		log.Printf("[Восстановление] эпизод %d: причина %s, состояние %s — перезапуск процесса", c.m.epoch, r.Reason, c.m.state)
		c.emit(fmt.Sprintf("RECOVERY|%d|restart", c.m.epoch))
		return
	}
	if !r.Changed {
		return
	}
	if r.NewGen {
		c.startEpisodeLocked(now)
	}
	if r.To != recSuspect || c.logSuspectLocked(now, r.Reason) {
		log.Printf("[Восстановление] эпизод %d: причина %s, состояние %s", c.m.epoch, r.Reason, r.To)
	}
	if r.To == recHealthy {
		c.healthyAt = now
		log.Printf("[Восстановление] эпизод %d: первый ответ сервера через %d мс", c.m.epoch, r.Elapsed.Milliseconds())
		c.firstRespLogd = true
		c.logStreamsLocked()
	}
	c.emit(fmt.Sprintf("RECOVERY|%d|%s", c.m.epoch, r.To))
}

// startEpisodeLocked — вход в RECOVERING: старые потоки брошены (их аллокации
// считаются занятыми), отменяются, режим эпизода начинается заново.
func (c *recoveryCoordinator) startEpisodeLocked(now time.Time) {
	c.txSince = nil // старые потоки сохраняют прежний таймер
	abandoned := map[int]int{}
	for h := range c.handles {
		if h.gen >= c.m.gen || h.canceled.Swap(true) {
			continue
		}
		if h.allocated.Load() {
			c.ledger.Abandon(h.group, h.credsGen, 1, now)
			abandoned[h.group]++
		}

		if h.cancel != nil {
			h.cancel()
		}
	}
	saveLedgerFile(c.ledgerPath, c.ledger, now)
	c.openBudgetLocked(now)
	ids := make([]int, 0, len(abandoned))
	for g := range abandoned {
		ids = append(ids, g)
	}
	sort.Ints(ids)
	for _, g := range ids {
		log.Printf("[Восстановление] эпизод %d: группа %d, брошено аллокаций %d", c.m.epoch, g, abandoned[g])
	}
}

func (c *recoveryCoordinator) openBudgetLocked(now time.Time) {
	c.episodeOpen = true
	c.episodeStart = now
	c.firstRespLogd, c.userRxLogd, c.capacityLogd = false, false, false
	c.registrations = 0
	for _, g := range c.groups {
		g.stopRequest()
		g.retryAt = time.Time{}
		g.had486, g.budgetOut, g.refreshed = false, false, false
	}
	close(c.wake)
	c.wake = make(chan struct{})
}

func (c *recoveryCoordinator) logStreamsLocked() {
	per := map[int]int{}
	for h := range c.handles {
		if h.allocated.Load() && !h.canceled.Load() {
			per[h.group]++
		}
	}
	ids := make([]int, 0, len(per))
	for g := range per {
		ids = append(ids, g)
	}
	sort.Ints(ids)
	parts := make([]string, 0, len(ids))
	for _, g := range ids {
		parts = append(parts, fmt.Sprintf("звонок %d: %d", g, per[g]))
	}
	log.Printf("[Восстановление] эпизод %d: живые потоки — %s", c.m.epoch, strings.Join(parts, ", "))
}

// workingLocked — рабочие потоки текущего поколения, ответившие в этом эпизоде, по группам.
func (c *recoveryCoordinator) workingLocked() (total int, perGroup map[int]int) {
	perGroup = map[int]int{}
	since := c.episodeStart.UnixMilli()
	for h := range c.handles {
		if !h.allocated.Load() || h.canceled.Load() || h.gen != c.m.gen {
			continue
		}
		if h.lastRx.Load() >= since && h.lastRx.Load() > 0 {
			total++
			perGroup[h.group]++
		}
	}
	return
}

func (c *recoveryCoordinator) tick() {
	c.mu.Lock()
	defer c.mu.Unlock()
	now := c.now()

	if c.m.state != recHealthy {
		since := c.m.enteredAt
		if c.m.state == recRecovering {
			since = c.m.episodeAt
		}
		sinceMs := since.UnixMilli()
		for h := range c.handles {
			if h.canceled.Load() {
				continue
			}
			if rx := h.lastRx.Load(); rx > 0 && rx >= sinceMs {
				if r := c.m.Response(now, h.gen); r.Changed {
					c.applyLocked(now, r)
					break
				}
			}
		}
	}

	working, perGroup := c.workingLocked()
	had486, budgetOut := false, false
	for _, g := range c.groups {
		had486 = had486 || g.had486
		budgetOut = budgetOut || g.budgetOut
	}
	r := c.m.Tick(now, working, had486, budgetOut)
	c.applyLocked(now, r)
	if r.NewGen {
		// Переход по таймауту отменил старые потоки. Их ответы не
		// подтверждают восстановление ёмкости нового поколения.
		_, perGroup = c.workingLocked()
	}

	if c.episodeOpen && now.Sub(c.episodeStart) > abandonedTTL+time.Minute {
		// Брошенные места к этому времени освободились: эпизод закрывается.
		c.episodeOpen = false
		for _, g := range c.groups {
			g.stopRequest()
		}
		log.Printf("[Восстановление] эпизод %d: закрыт по времени, регистраций %d", c.m.epoch, c.registrations)
	}
	if c.episodeOpen {
		if !c.userRxLogd {
			since := c.episodeStart.UnixMilli()
			for h := range c.handles {
				if !h.canceled.Load() && h.gen == c.m.gen && h.userRx.Load() >= since && h.userRx.Load() > 0 {
					c.userRxLogd = true
					log.Printf("[Восстановление] эпизод %d: первый пользовательский пакет через %d мс", c.m.epoch, now.Sub(c.episodeStart).Milliseconds())
					break
				}
			}
		}
		if len(c.groups) > 0 && !c.capacityLogd {
			full := true
			for id, g := range c.groups {
				if perGroup[id] < g.normal {
					full = false
					break
				}
			}
			if full {
				c.capacityLogd = true
				c.episodeOpen = false
				for _, g := range c.groups {
					g.stopRequest()
				}
				log.Printf("[Восстановление] эпизод %d: штатная ёмкость через %d мс, регистраций %d", c.m.epoch, now.Sub(c.episodeStart).Milliseconds(), c.registrations)
			}
		}
	}

	// Контрольные потоки: до 3 из разных звонков.
	cands := make([]controlCandidate, 0, len(c.handles))
	for h := range c.handles {
		if h.allocated.Load() && !h.canceled.Load() && h.gen == c.m.gen {
			cands = append(cands, controlCandidate{ID: h.id, Group: h.group})
		}
	}
	sort.Slice(cands, func(i, j int) bool { return cands[i].ID < cands[j].ID })
	c.control = pickControlStreams(cands, recControlStreams)
}

// run — цикл координатора до отмены ctx.
func (c *recoveryCoordinator) run(ctx context.Context) {
	t := time.NewTicker(recoveryTick)
	defer t.Stop()
	for {
		select {
		case <-ctx.Done():
			return
		case <-t.C:
			c.tick()
		}
	}
}

// ── Потоки и группы ──────────────────────────────────────────────────────

// SetGroup — штатная ёмкость группы.
func (c *recoveryCoordinator) SetGroup(group, normal int) {
	if c == nil {
		return
	}
	c.mu.Lock()
	defer c.mu.Unlock()
	g := c.groups[group]
	if g == nil {
		g = &groupRec{}
		c.groups[group] = g
	}
	g.normal = normal
}

// Reserve занимает место под аллокацию группы; ok=false — места сейчас нет.
func (c *recoveryCoordinator) Reserve(group int, credsGen string) (res *seatReservation, ok bool) {
	if c == nil {
		return nil, true
	}
	c.mu.Lock()
	defer c.mu.Unlock()
	now := c.now()
	res, exhausted, left := c.seats.Reserve(group, credsGen, now)
	if res != nil {
		if left < turnQuotaPerCall-1 && c.ledger.Count(group, credsGen, now) > 0 {
			log.Printf("[Восстановление] группа %d: после этой аллокации свободных мест в бюджете %d", group, left)
		}
		return res, true
	}
	if exhausted && !c.episodeOpen && c.ledger.Count(group, credsGen, now) >= turnQuotaPerCall {
		if len(c.handles) == 0 {
			c.applyLocked(now, c.m.enter(now, recRecovering, "бюджет занят после запуска"))
		} else {
			c.openBudgetLocked(now)
		}
	}
	if exhausted && c.episodeOpen {
		if g := c.groups[group]; g != nil && !g.budgetOut {
			g.budgetOut = true
			log.Printf("[Восстановление] эпизод %d: группа %d, бюджет аллокаций исчерпан локально (брошенных %d)", c.m.epoch, group, c.ledger.Count(group, credsGen, now))
		}
	}
	return nil, false
}

// Register заводит поток. cancel отменяет его сессию при смене поколения.
func (c *recoveryCoordinator) Register(group, id int, credsGen string, cancel context.CancelFunc, res *seatReservation) *streamHandle {
	if c == nil {
		return nil
	}
	c.mu.Lock()
	defer c.mu.Unlock()
	if c.txSince == nil {
		c.txSince = new(atomic.Int64)
	}
	h := &streamHandle{txSince: c.txSince, c: c, id: id, group: group, gen: c.m.gen, credsGen: credsGen, cancel: cancel, res: res}
	c.handles[h] = struct{}{}
	return h
}

func (c *recoveryCoordinator) Unregister(h *streamHandle) {
	if c == nil || h == nil {
		return
	}
	c.mu.Lock()
	delete(c.handles, h)
	c.mu.Unlock()
}

// Note486 — в эпизоде подтверждён 486 «квота исчерпана».
func (c *recoveryCoordinator) Note486(group int) {
	if c == nil {
		return
	}
	c.mu.Lock()
	defer c.mu.Unlock()
	if !c.episodeOpen {
		return
	}
	if g := c.groups[group]; g != nil && !g.had486 {
		g.had486 = true
		log.Printf("[Восстановление] эпизод %d: группа %d, получен 486", c.m.epoch, group)
	}
}

// EpisodeOpen — идёт эпизод восстановления: старое правило «после двух 486
// обновить креды» внутри него не действует.
func (c *recoveryCoordinator) EpisodeOpen() bool {
	if c == nil {
		return false
	}
	c.mu.Lock()
	defer c.mu.Unlock()
	return c.episodeOpen
}

// WakeChan закрывается при начале нового эпизода: потоки в паузе повторяют сразу.
func (c *recoveryCoordinator) WakeChan() <-chan struct{} {
	if c == nil {
		return nil
	}
	c.mu.Lock()
	defer c.mu.Unlock()
	return c.wake
}

// RefreshDue — группе пора обновить креды (одна регистрация на группу в эпизоде).
func (c *recoveryCoordinator) RefreshDue(group int) (bool, string) {
	if c == nil {
		return false, ""
	}
	c.mu.Lock()
	defer c.mu.Unlock()
	return c.refreshDueLocked(group)
}
func (c *recoveryCoordinator) refreshDueLocked(group int) (bool, string) {
	g := c.groups[group]
	if !c.episodeOpen || g == nil || g.request != nil || c.now().Before(g.retryAt) {
		return false, ""
	}
	_, per := c.workingLocked()
	return refreshDue(refreshInput{
		Now: c.now(), EpisodeStart: c.episodeStart,
		Working: per[group], Normal: g.normal,
		Blocked: g.had486 || g.budgetOut, Done: g.refreshed,
	})
}

func (g *groupRec) stopRequest() {
	if g.cancel != nil {
		g.cancel()
		g.cancel = nil
		g.request = nil
	}
}

func (c *recoveryCoordinator) beginRefresh(parent context.Context, group int, episode bool) context.Context {
	c.mu.Lock()
	defer c.mu.Unlock()
	g := c.groups[group]
	if g == nil || g.request != nil || episode != c.episodeOpen {
		return nil
	}
	if episode {
		if due, _ := c.refreshDueLocked(group); !due {
			return nil
		}
	}
	g.request, g.cancel = context.WithCancel(parent)
	return g.request
}

func (c *recoveryCoordinator) finishRefresh(group int, req context.Context, gen string, publish func()) bool {
	c.mu.Lock()
	defer c.mu.Unlock()
	g := c.groups[group]
	if g.request != req {
		return false
	}
	defer g.stopRequest()
	if req.Err() != nil {
		return false
	}
	if publish == nil {
		g.retryAt = c.now().Add(15 * time.Second)
		return false
	}
	publish()
	if c.episodeOpen {
		g.refreshed = true
		c.registrations++
		log.Printf("[Восстановление] эпизод %d: группа %d, регистраций %d", c.m.epoch, group, c.registrations)
	}
	c.ledger.ForgetOtherGen(group, gen)
	saveLedgerFile(c.ledgerPath, c.ledger, c.now())
	return true
}

func (h *streamHandle) noteWrite(pkt []byte, now time.Time) {
	if h != nil && len(pkt) > 0 && pkt[0] != keepaliveByte {
		h.txSince.CompareAndSwap(0, now.UnixNano())
	}
}
func (h *streamHandle) notePacket(pkt []byte, now time.Time) bool {
	h.noteRx(now)
	return len(pkt) == 1 && pkt[0] == keepaliveByte
}

func (h *streamHandle) noteRx(now time.Time) {
	if h != nil {
		h.txSince.Store(0)
		h.lastRx.Store(now.UnixMilli())
	}
}

func (h *streamHandle) noteUserRx(now time.Time) {
	if h != nil {
		h.userRx.Store(now.UnixMilli())
	}
}

// Allocated — Allocate удался: поток готов к обмену с сервером.
func (h *streamHandle) Allocated(now time.Time) {
	if h == nil {
		return
	}
	h.readyAt.Store(now.UnixMilli())
	h.allocated.Store(true)
	h.res.Allocated()
}

// RecoveryCancelled — сессию отменил координатор (эпизод).
func (h *streamHandle) RecoveryCancelled() bool { return h != nil && h.canceled.Load() }

// watchFirstReply — дедлайн первого ответа: 8 с от готовности; действует
// только для потоков текущего эпизода. Нет ответа — сессия снимается.
func (h *streamHandle) watchFirstReply(ctx context.Context, sessCancel context.CancelFunc, sessionID int) {
	if h == nil {
		return
	}
	readyAt := time.UnixMilli(h.readyAt.Load())
	t := time.NewTimer(recFirstReplyDeadline)
	defer t.Stop()
	select {
	case <-ctx.Done():
		return
	case <-t.C:
	}
	c := h.c
	c.mu.Lock()
	inEpisode := c.episodeOpen && h.gen == c.m.gen && !h.canceled.Load()
	c.mu.Unlock()
	got := h.lastRx.Load() >= readyAt.UnixMilli()
	if inEpisode && firstReplyExpired(readyAt, time.Now(), got) {
		h.deadlineHit.Store(true)
		log.Printf("[Восстановление] поток #%d не ответил за %d с после Allocate — пересоздаём", sessionID, int(recFirstReplyDeadline.Seconds()))
		sessCancel()
	}
}

// Duties — нужно ли потоку отправить служебный keepalive сейчас: проверка в
// SUSPECT (по caps 0 / 0,5 / 1,5 с; по Silence 0 / 0,5 / 1,5 / 3 / 5 с),
// контрольный в HEALTHY (раз в 2 с, экран включён, сотовая сеть), частый у
// нового потока эпизода, пока от сервера ничего нет.
func (h *streamHandle) Duties(now time.Time, screenOff bool) bool {
	if h == nil {
		return false
	}
	c := h.c
	c.mu.Lock()
	state, enteredAt, gen := c.m.state, c.m.enteredAt, c.m.gen
	suspectFromSilence := c.m.suspectFromSilence
	if state == recHealthy && h.gen == gen && !h.canceled.Load() && now.Sub(c.healthyAt) >= recControlInterval {
		if tx := h.txSince.Load(); tx != 0 && now.Sub(time.Unix(0, tx)) >= recControlInterval {
			c.applyLocked(now, c.m.trafficSilence(now, c.mobile.Load()))
			c.mu.Unlock()
			return false
		}
	}
	control := c.control[h.id]
	open := c.episodeOpen
	c.mu.Unlock()

	if h.canceled.Load() {
		return false
	}
	rx := h.lastRx.Load()
	switch state {
	case recSuspect:
		return h.sched.Due(enteredAt, now, suspectFromSilence)
	case recRecovering:
		// Новый поток ждёт первого ответа: keepalive раз в секунду.
		if h.allocated.Load() && h.gen == gen && rx < h.readyAt.Load() && now.Sub(h.lastFresh) >= time.Second {
			h.lastFresh = now
			return true
		}
	case recHealthy:
		if open && h.allocated.Load() && h.gen == gen && rx < h.readyAt.Load() && now.Sub(h.lastFresh) >= time.Second {
			h.lastFresh = now
			return true
		}
		if !control || screenOff || !c.mobile.Load() {
			h.probe = controlProbe{}
			return false
		}
		if rx > h.seenRx {
			h.seenRx = rx
			h.probe.OnRx()
		}
		if reason, bad := h.probe.Suspect(now); bad {
			h.probe = controlProbe{}
			c.Silence(reason)
			return false
		}
		if h.probe.DueSend(now) {
			h.probe.OnSend(now)
			return true
		}
	}
	return false
}

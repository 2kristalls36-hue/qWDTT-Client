package main

// Восстановление после смены вышки или адреса (1.5.0, этап 1).
//
// Здесь только чистая логика без сети и без своих часов: время всегда
// передаёт вызывающий, поэтому переходы, дедлайны и правила проверяются
// тестами на поддельных часах. Сетевая обвязка — recovery_coord.go,
// учёт брошенных аллокаций — recovery_ledger.go.
//
// Состояния: healthy → suspect → recovering → healthy. suspect только
// проверяет (keepalive по всем потокам), ничего не пересоздаёт. recovering
// пересоздаёт потоки; первый ответ сервера сразу возвращает healthy, а
// восстановление полной ёмкости идёт фоном, вне машины состояний.

import (
	"fmt"
	"time"
)

type recState int

const (
	recHealthy recState = iota
	recSuspect
	recRecovering
)

func (s recState) String() string {
	switch s {
	case recSuspect:
		return "suspect"
	case recRecovering:
		return "recovering"
	default:
		return "healthy"
	}
}

// Временные пороги (до журнала из поездки).
const (
	// recSuspectNoAnswer — столько SUSPECT после caps ждёт хоть одного ответа.
	recSuspectNoAnswer = 3 * time.Second
	// recSilenceNoAnswer — столько SUSPECT после Silence ждёт хоть одного ответа.
	recSilenceNoAnswer = 8 * time.Second
	// recRestartDeadline — рестарт процесса, если за это время от входа в
	// RECOVERING не появилось ни одного рабочего потока.
	recRestartDeadline = 10 * time.Second
	// recFirstReplyDeadline — первый ответ нового потока, от готовности к
	// обмену с сервером (после Allocate).
	recFirstReplyDeadline = 8 * time.Second

	// recControlInterval — keepalive контрольных потоков в HEALTHY.
	recControlInterval = 2 * time.Second
	// recControlMissed — столько неотвеченных keepalive подряд.
	recControlMissed = 2
	// recControlStreams — сколько контрольных потоков (из разных звонков).
	recControlStreams = 3

	// Правила refreshCreds в эпизоде.
	recRefreshNoWorking = 15 * time.Second
	recRefreshPartial   = 120 * time.Second

	// turnQuotaPerCall — квота VK: одновременных аллокаций на звонок и личность.
	turnQuotaPerCall = 10
	// abandonedTTL — сколько брошенная аллокация считается занимающей место.
	abandonedTTL = 10 * time.Minute
)

// recSuspectProbeOffsets — когда после входа в SUSPECT по caps слать keepalive.
var recSuspectProbeOffsets = []time.Duration{0, 500 * time.Millisecond, 1500 * time.Millisecond}

// recSilenceProbeOffsets — когда после входа в SUSPECT из Silence слать keepalive:
// проверки идут, пока не истечёт recSilenceNoAnswer.
var recSilenceProbeOffsets = []time.Duration{0, 500 * time.Millisecond, 1500 * time.Millisecond, 3 * time.Second, 5 * time.Second}

// recResult — итог одного вызова машины.
type recResult struct {
	Changed bool
	From    recState
	To      recState
	Reason  string
	// NewGen — начато новое поколение потоков: потоки старых поколений
	// отменяются, их результаты игнорируются.
	NewGen  bool
	Restart bool          // сообщить Kotlin о рестарте процесса (RECOVERY|epoch|restart)
	Ignored bool          // устаревший epoch или неизвестный вид события
	Elapsed time.Duration // для healthy: сколько прошло от начала проверки/эпизода до первого ответа
}

// recoveryMachine — машина состояний координатора. Не потокобезопасна:
// синхронизацию держит вызывающий.
type recoveryMachine struct {
	state     recState
	epoch     int64 // из последнего NET_CHANGED
	gen       int64 // поколение потоков; растёт при каждом входе в RECOVERING
	enteredAt time.Time
	episodeAt time.Time // вход в RECOVERING
	// suspectFromSilence — SUSPECT начат по Silence, а не по подтверждённой смене параметров сети.
	suspectFromSilence bool
	// Новый сигнал может ускорить проверку, но не отодвигает её конец.
	suspectSince, suspectDeadline time.Time
	// restartSent — рестарт по дедлайну уже объявлен в этом эпизоде.
	restartSent bool
}

func newRecoveryMachine() *recoveryMachine { return &recoveryMachine{} }

func (m *recoveryMachine) enter(now time.Time, to recState, reason string) recResult {
	r := recResult{Changed: m.state != to, From: m.state, To: to, Reason: reason}
	m.state = to
	m.enteredAt = now
	if to != recSuspect {
		m.suspectFromSilence = false
	}
	if to == recRecovering {
		m.gen++
		m.episodeAt = now
		m.restartSent = false
		r.NewGen = true
		r.Changed = true // новый эпизод — всегда событие, даже recovering → recovering
	}
	return r
}

// NetChanged — команда Kotlin NET_CHANGED|epoch|kind. Старый epoch (не больше
// текущего) игнорируется. address — сразу RECOVERING; caps — проверка (SUSPECT),
// а если эпизод уже идёт, его сроки и потоки сохраняются.
func (m *recoveryMachine) NetChanged(now time.Time, epoch int64, kind string) recResult {
	if epoch <= m.epoch {
		return recResult{Ignored: true, From: m.state, To: m.state, Reason: "устаревший epoch"}
	}
	switch kind {
	case "address":
		m.epoch = epoch
		return m.enter(now, recRecovering, "смена адреса")
	case "caps":
		m.epoch = epoch
		if m.state == recRecovering {
			return recResult{From: m.state, To: m.state}
		}
		// При переходах Wi-Fi ↔ мобильная сеть Android иногда шлёт несколько
		// событий подряд. Проверяем свежий путь, сохраняя более ранний срок.
		if m.state != recSuspect {
			m.suspectSince = now
		}
		if until := now.Add(recSuspectNoAnswer); m.state != recSuspect || until.Before(m.suspectDeadline) {
			m.suspectDeadline = until
		}
		r := m.enter(now, recSuspect, "смена параметров сети")
		m.suspectFromSilence = false
		r.Changed = true // перезапуск проверки с новым расписанием
		return r
	}
	return recResult{Ignored: true, From: m.state, To: m.state, Reason: "неизвестный вид события"}
}

// Silence — вход в SUSPECT из HEALTHY: исходящий трафик без входящего,
// пропущенные контрольные ответы. Без подтверждённой смены сети SUSPECT ждёт
// ответа дольше (recSilenceNoAnswer). В других состояниях ничего не делает.
func (m *recoveryMachine) Silence(now time.Time, reason string) recResult {
	if m.state != recHealthy {
		return recResult{Ignored: true, From: m.state, To: m.state}
	}
	m.suspectFromSilence = true
	m.suspectSince = now
	m.suspectDeadline = now.Add(recSilenceNoAnswer)
	return m.enter(now, recSuspect, reason)
}

// При активном мобильном трафике первые 2 с без ответа уже измерены.
// Остальные проверки и их расписание не меняются. Даже после сна у движка
// остаётся время отправить все пять проб, прежде чем заменять потоки.
func (m *recoveryMachine) trafficSilence(now time.Time, mobile bool) recResult {
	r := m.Silence(now, "исходящий трафик без входящего 2 с")
	if r.Changed && mobile {
		m.suspectSince = now.Add(-recControlInterval)
		m.suspectDeadline = m.suspectSince.Add(recSilenceNoAnswer)
	}
	return r
}

// Response — пришёл ответ сервера на поток поколения gen. Ответ потока
// старого поколения игнорируется (его результаты после отмены не нужны).
func (m *recoveryMachine) Response(now time.Time, gen int64) recResult {
	if m.state == recHealthy || gen != m.gen {
		return recResult{Ignored: true, From: m.state, To: m.state}
	}
	since := m.enteredAt
	if m.state == recRecovering {
		since = m.episodeAt
	}
	from := m.state
	m.state = recHealthy
	m.enteredAt = now
	m.suspectFromSilence = false
	return recResult{Changed: true, From: from, To: recHealthy, Reason: "первый ответ сервера", Elapsed: now.Sub(since)}
}

// Tick — дедлайны. working — число рабочих потоков, had486 и budgetOut —
// был подтверждённый 486 в эпизоде / бюджет аллокаций исчерпан локально.
func (m *recoveryMachine) Tick(now time.Time, working int, had486, budgetOut bool) recResult {
	switch m.state {
	case recSuspect:
		if !now.Before(m.suspectDeadline) {
			return m.enter(now, recRecovering, fmt.Sprintf("нет ответов %d с", int(now.Sub(m.suspectSince).Seconds())))
		}
	case recRecovering:
		if !m.restartSent && now.Sub(m.episodeAt) >= recRestartDeadline &&
			working == 0 && !had486 && !budgetOut {
			m.restartSent = true
			return recResult{Restart: true, From: m.state, To: m.state,
				Reason: fmt.Sprintf("нет рабочих потоков %d с", int(recRestartDeadline.Seconds()))}
		}
	}
	return recResult{From: m.state, To: m.state}
}

// probeSchedule — расписание keepalive потока в SUSPECT (по caps: 0 / 0,5 / 1,5 с;
// по Silence: 0 / 0,5 / 1,5 / 3 / 5 с).
type probeSchedule struct {
	since       time.Time
	sent        int
	fromSilence bool
}

// Due — пора ли слать очередной проверочный keepalive. since — вход в SUSPECT;
// новое значение или причина входа сбрасывает расписание.
func (p *probeSchedule) Due(since, now time.Time, fromSilence bool) bool {
	if !since.Equal(p.since) || p.fromSilence != fromSilence {
		p.since, p.sent, p.fromSilence = since, 0, fromSilence
	}
	offsets := recSuspectProbeOffsets
	if fromSilence {
		offsets = recSilenceProbeOffsets
	}
	if p.sent < len(offsets) && now.Sub(since) >= offsets[p.sent] {
		p.sent++
		return true
	}
	return false
}

// controlProbe — наблюдение за контрольным потоком в HEALTHY: keepalive раз
// в 2 с; тишина после исходящего 2 с или 2 неотвеченных подряд — повод для SUSPECT.
type controlProbe struct {
	pending  int
	lastSent time.Time
}

func (c *controlProbe) OnSend(now time.Time) {
	c.pending++
	c.lastSent = now
}
func (c *controlProbe) OnRx() { c.pending = 0 }

// DueSend — пора слать очередной контрольный keepalive.
func (c *controlProbe) DueSend(now time.Time) bool {
	return c.lastSent.IsZero() || now.Sub(c.lastSent) >= recControlInterval
}

// Suspect — признак входа в SUSPECT и его причина.
func (c *controlProbe) Suspect(now time.Time) (string, bool) {
	if c.pending >= recControlMissed && c.DueSend(now) {
		return fmt.Sprintf("%d контрольных ответа пропущены подряд", c.pending), true
	}
	return "", false
}

// controlCandidate — поток-кандидат в контрольные.
type controlCandidate struct {
	ID    int
	Group int
}

// pickControlStreams выбирает до max потоков из разных звонков: от каждой
// группы самый ранний (по порядку в списке) поток. Порядок групп — по первому
// появлению. Результат — множество ID.
func pickControlStreams(cands []controlCandidate, max int) map[int]bool {
	out := make(map[int]bool)
	seen := make(map[int]bool)
	for _, c := range cands {
		if len(out) >= max {
			break
		}
		if seen[c.Group] {
			continue
		}
		seen[c.Group] = true
		out[c.ID] = true
	}
	return out
}

// firstReplyExpired — дедлайн первого ответа нового потока: 8 с от готовности
// к обмену с сервером; ответом считается любой пакет от сервера после неё.
func firstReplyExpired(readyAt, now time.Time, gotReply bool) bool {
	return !gotReply && !readyAt.IsZero() && now.Sub(readyAt) >= recFirstReplyDeadline
}

// refreshInput — состояние группы для правил refreshCreds в эпизоде.
type refreshInput struct {
	Now          time.Time
	EpisodeStart time.Time
	Working      int  // рабочие потоки группы
	Normal       int  // штатная ёмкость группы
	Blocked      bool // подтверждён 486 или бюджет исчерпан локально
	Done         bool // регистрация в этом эпизоде уже была
}

// refreshDue — нужен ли refreshCreds (одна регистрация на группу в эпизоде):
//   - нет рабочих потоков и подтверждён 486 или бюджет исчерпан — через 15 с;
//   - есть рабочие, но ёмкость ниже штатной — один раз через 120 с, независимо от 486;
//   - ёмкость штатная — не нужен.
func refreshDue(in refreshInput) (bool, string) {
	if in.Done || in.Working >= in.Normal {
		return false, ""
	}
	age := in.Now.Sub(in.EpisodeStart)
	if in.Working == 0 {
		if in.Blocked && age >= recRefreshNoWorking {
			return true, "нет рабочих потоков, места заняты"
		}
		return false, ""
	}
	if age >= recRefreshPartial {
		return true, "ёмкость ниже штатной"
	}
	return false, ""
}

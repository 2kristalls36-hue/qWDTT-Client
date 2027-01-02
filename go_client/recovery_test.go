package main

import (
	"context"
	"os"
	"path/filepath"
	"testing"
	"time"
)

var t0 = time.Date(2026, 12, 12, 10, 0, 0, 0, time.UTC)

func at(ms int) time.Time { return t0.Add(time.Duration(ms) * time.Millisecond) }

func TestMachineTransitions(t *testing.T) {
	type step struct {
		name   string
		do     func(m *recoveryMachine) recResult
		want   recState
		chg    bool
		reason string
	}
	cases := []struct {
		name  string
		steps []step
	}{
		{"caps → suspect → ответ → healthy", []step{
			{"caps", func(m *recoveryMachine) recResult { return m.NetChanged(at(0), 1, "caps") }, recSuspect, true, ""},
			{"ответ", func(m *recoveryMachine) recResult { return m.Response(at(400), 0) }, recHealthy, true, ""},
		}},
		{"caps suspect 3 с без ответа → recovering", []step{
			{"caps", func(m *recoveryMachine) recResult { return m.NetChanged(at(0), 1, "caps") }, recSuspect, true, ""},
			{"2,9 с", func(m *recoveryMachine) recResult { return m.Tick(at(2900), 0, false, false) }, recSuspect, false, ""},
			{"3 с", func(m *recoveryMachine) recResult { return m.Tick(at(3000), 0, false, false) }, recRecovering, true, "нет ответов 3 с"},
		}},
		{"silence suspect 8 с без ответа → recovering", []step{
			{"silence", func(m *recoveryMachine) recResult { return m.Silence(at(0), "тишина") }, recSuspect, true, ""},
			{"3 с", func(m *recoveryMachine) recResult { return m.Tick(at(3000), 0, false, false) }, recSuspect, false, ""},
			{"7,9 с", func(m *recoveryMachine) recResult { return m.Tick(at(7900), 0, false, false) }, recSuspect, false, ""},
			{"8 с", func(m *recoveryMachine) recResult { return m.Tick(at(8000), 0, false, false) }, recRecovering, true, "нет ответов 8 с"},
		}},
		{"ответ в silence suspect через 5 с → healthy", []step{
			{"silence", func(m *recoveryMachine) recResult { return m.Silence(at(0), "тишина") }, recSuspect, true, ""},
			{"ответ через 5 с", func(m *recoveryMachine) recResult { return m.Response(at(5000), 0) }, recHealthy, true, ""},
		}},
		{"address сразу recovering", []step{
			{"address", func(m *recoveryMachine) recResult { return m.NetChanged(at(0), 5, "address") }, recRecovering, true, ""},
		}},
		{"silence вне healthy игнорируется", []step{
			{"address", func(m *recoveryMachine) recResult { return m.NetChanged(at(0), 1, "address") }, recRecovering, true, ""},
			{"silence", func(m *recoveryMachine) recResult { return m.Silence(at(100), "x") }, recRecovering, false, ""},
		}},
		{"ответ в recovering → healthy", []step{
			{"address", func(m *recoveryMachine) recResult { return m.NetChanged(at(0), 1, "address") }, recRecovering, true, ""},
			{"ответ нового поколения", func(m *recoveryMachine) recResult { return m.Response(at(1200), 1) }, recHealthy, true, ""},
		}},
		{"caps в recovering — сохраняет эпизод", []step{
			{"address", func(m *recoveryMachine) recResult { return m.NetChanged(at(0), 1, "address") }, recRecovering, true, ""},
			{"caps", func(m *recoveryMachine) recResult { return m.NetChanged(at(2000), 2, "caps") }, recRecovering, false, ""},
		}},
	}
	for _, c := range cases {
		t.Run(c.name, func(t *testing.T) {
			m := newRecoveryMachine()
			for _, s := range c.steps {
				r := s.do(m)
				if m.state != s.want || r.Changed != s.chg {
					t.Fatalf("%s: state=%v changed=%v, want %v %v", s.name, m.state, r.Changed, s.want, s.chg)
				}
				if s.reason != "" && r.Reason != s.reason {
					t.Fatalf("%s: reason=%q, want %q", s.name, r.Reason, s.reason)
				}
			}
		})
	}
}

func TestMachineEpochCancel(t *testing.T) {
	m := newRecoveryMachine()
	m.NetChanged(at(0), 3, "address")
	gen1 := m.gen
	if r := m.NetChanged(at(100), 3, "address"); !r.Ignored {
		t.Fatal("тот же epoch должен игнорироваться")
	}
	if r := m.NetChanged(at(100), 2, "caps"); !r.Ignored || m.state != recRecovering {
		t.Fatal("старый epoch должен игнорироваться")
	}
	r := m.NetChanged(at(200), 4, "address")
	if !r.NewGen || m.gen == gen1 || m.epoch != 4 {
		t.Fatalf("новый epoch: gen=%d epoch=%d", m.gen, m.epoch)
	}
	// Ответ потока прошлого поколения игнорируется.
	if r := m.Response(at(300), gen1); !r.Ignored || m.state != recRecovering {
		t.Fatal("ответ старого поколения не должен вести в HEALTHY")
	}
	if r := m.Response(at(300), m.gen); !r.Changed || m.state != recHealthy {
		t.Fatal("ответ текущего поколения должен вести в HEALTHY")
	}
	if r := m.NetChanged(at(400), 5, "bogus"); !r.Ignored {
		t.Fatal("неизвестный вид события")
	}
}

func TestMachineRestartDeadline(t *testing.T) {
	cases := []struct {
		name      string
		working   int
		had486    bool
		budgetOut bool
		at        int
		restart   bool
	}{
		{"9,9 с — рано", 0, false, false, 9900, false},
		{"10 с без потоков — рестарт", 0, false, false, 10000, true},
		{"есть рабочий поток", 1, false, false, 10000, false},
		{"был 486", 0, true, false, 10000, false},
		{"бюджет исчерпан локально", 0, false, true, 10000, false},
	}
	for _, c := range cases {
		t.Run(c.name, func(t *testing.T) {
			m := newRecoveryMachine()
			m.NetChanged(at(0), 1, "address")
			r := m.Tick(at(c.at), c.working, c.had486, c.budgetOut)
			if r.Restart != c.restart {
				t.Fatalf("restart=%v, want %v", r.Restart, c.restart)
			}
			if c.restart {
				if r2 := m.Tick(at(c.at+500), 0, false, false); r2.Restart {
					t.Fatal("рестарт объявляется один раз за эпизод")
				}
			}
		})
	}
}

func TestMachineRestartMeasuredFromRecoveringEntry(t *testing.T) {
	m := newRecoveryMachine()
	m.Silence(at(0), "x")
	m.Tick(at(8000), 0, false, false) // → recovering
	if m.state != recRecovering {
		t.Fatal("ожидался recovering")
	}
	if r := m.Tick(at(17900), 0, false, false); r.Restart {
		t.Fatal("10 с считаются от входа в RECOVERING (8 с), а не от SUSPECT")
	}
	if r := m.Tick(at(18000), 0, false, false); !r.Restart {
		t.Fatal("рестарт должен сработать через 10 с после входа в RECOVERING")
	}
}

func TestProbeSchedule(t *testing.T) {
	cases := []struct {
		name        string
		fromSilence bool
		until       int
		want        []int
	}{
		{"caps: 0 / 0,5 / 1,5 с", false, 3000, []int{0, 500, 1500}},
		{"silence: 0 / 0,5 / 1,5 / 3 / 5 с", true, 8000, []int{0, 500, 1500, 3000, 5000}},
	}
	for _, c := range cases {
		t.Run(c.name, func(t *testing.T) {
			var p probeSchedule
			since := at(0)
			var fired []int
			for ms := 0; ms <= c.until; ms += 250 {
				if p.Due(since, at(ms), c.fromSilence) {
					fired = append(fired, ms)
				}
			}
			if len(fired) != len(c.want) {
				t.Fatalf("fired=%v, want %v", fired, c.want)
			}
			for i := range fired {
				if fired[i] != c.want[i] {
					t.Fatalf("fired=%v, want %v", fired, c.want)
				}
			}
		})
	}
	// Новый SUSPECT сбрасывает расписание.
	var p probeSchedule
	if !p.Due(at(5000), at(5000), false) {
		t.Fatal("новое расписание должно начаться с 0 с")
	}
	if !p.Due(at(5000), at(5000), true) {
		t.Fatal("смена причины входа в SUSPECT должна сбросить расписание")
	}
}

func TestControlProbe(t *testing.T) {
	t.Run("ответы приходят — тишины нет", func(t *testing.T) {
		var c controlProbe
		for i := 0; i < 5; i++ {
			c.OnSend(at(i * 2000))
			c.OnRx()
			if _, bad := c.Suspect(at(i*2000 + 1000)); bad {
				t.Fatal("ложное срабатывание")
			}
		}
	})
	t.Run("исходящий без входящего 2 с", func(t *testing.T) {
		h := newHarness()
		s := h.stream(1)
		s.noteWrite([]byte{1}, at(0))
		suspect := func(now time.Time) (string, bool) { s.Duties(now, true); return "", h.c.m.state == recSuspect }
		if _, bad := suspect(at(1900)); bad {
			t.Fatal("рано")
		}
		if _, bad := suspect(at(2000)); !bad {
			t.Fatal("должен сработать на 2 с")
		}
	})
	t.Run("два пропуска подряд", func(t *testing.T) {
		var c controlProbe
		c.OnSend(at(0))
		if _, bad := c.Suspect(at(2000)); bad {
			t.Fatal("one miss")
		}
		c.OnSend(at(2000))
		if reason, bad := c.Suspect(at(4000)); !bad || reason == "" {
			t.Fatal("2 пропуска подряд — SUSPECT")
		}
	})
	t.Run("интервал 2 с", func(t *testing.T) {
		var c controlProbe
		if !c.DueSend(at(0)) {
			t.Fatal("первый сразу")
		}
		c.OnSend(at(0))
		if c.DueSend(at(1900)) || !c.DueSend(at(2000)) {
			t.Fatal("интервал 2 с")
		}
	})
}

func TestPickControlStreams(t *testing.T) {
	cands := []controlCandidate{{1, 1}, {2, 1}, {3, 2}, {4, 2}, {5, 3}, {6, 4}}
	got := pickControlStreams(cands, 3)
	if len(got) != 3 || !got[1] || !got[3] || !got[5] {
		t.Fatalf("got %v", got)
	}
	if got := pickControlStreams(cands[:2], 3); len(got) != 1 || !got[1] {
		t.Fatalf("одна группа — один контрольный поток: %v", got)
	}
}

func TestFirstReplyDeadline(t *testing.T) {
	ready := at(0)
	cases := []struct {
		now  int
		got  bool
		want bool
	}{
		{7999, false, false},
		{8000, false, true},
		{8000, true, false},
		{20000, true, false},
	}
	for _, c := range cases {
		if got := firstReplyExpired(ready, at(c.now), c.got); got != c.want {
			t.Errorf("now=%d got=%v: %v, want %v", c.now, c.got, got, c.want)
		}
	}
	if firstReplyExpired(time.Time{}, at(99999), false) {
		t.Error("поток не готов — дедлайн не идёт")
	}
}

func TestRefreshRules(t *testing.T) {
	cases := []struct {
		name string
		in   refreshInput
		want bool
	}{
		{"0 потоков, 486, 14 с", refreshInput{Working: 0, Normal: 8, Blocked: true}, false},
		{"0 потоков, 486, 15 с", refreshInput{Working: 0, Normal: 8, Blocked: true}, true},
		{"0 потоков без 486 — не нужен", refreshInput{Working: 0, Normal: 8}, false},
		{"есть потоки, 119 с", refreshInput{Working: 3, Normal: 8}, false},
		{"есть потоки, 120 с, без 486", refreshInput{Working: 3, Normal: 8}, true},
		{"есть потоки, 120 с, с 486", refreshInput{Working: 3, Normal: 8, Blocked: true}, true},
		{"ёмкость штатная", refreshInput{Working: 8, Normal: 8, Blocked: true}, false},
		{"уже была регистрация", refreshInput{Working: 3, Normal: 8, Done: true}, false},
	}
	ages := map[string]int{
		"0 потоков, 486, 14 с": 14000, "0 потоков, 486, 15 с": 15000, "0 потоков без 486 — не нужен": 60000,
		"есть потоки, 119 с": 119000, "есть потоки, 120 с, без 486": 120000, "есть потоки, 120 с, с 486": 120000,
		"ёмкость штатная": 200000, "уже была регистрация": 200000,
	}
	for _, c := range cases {
		in := c.in
		in.EpisodeStart = at(0)
		in.Now = at(ages[c.name])
		if got, _ := refreshDue(in); got != c.want {
			t.Errorf("%s: %v, want %v", c.name, got, c.want)
		}
	}
}

func TestParseNetChanged(t *testing.T) {
	cases := []struct {
		line string
		e    int64
		k    string
		ok   bool
	}{
		{"NET_CHANGED|7|address", 7, "address", true},
		{"NET_CHANGED|8|caps", 8, "caps", true},
		{"NET_CHANGED|x|caps", 0, "", false},
		{"NET_CHANGED|0|caps", 0, "", false},
		{"NET_CHANGED|3|other", 0, "", false},
		{"NET_CHANGED|3", 0, "", false},
	}
	for _, c := range cases {
		e, k, ok := parseNetChanged(c.line)
		if e != c.e || k != c.k || ok != c.ok {
			t.Errorf("%q: %d %q %v", c.line, e, k, ok)
		}
	}
}

// ── Брошенные аллокации ──────────────────────────────────────────────────

func TestLedgerForgetsAfterTTLAndOnCredsChange(t *testing.T) {
	l := newAllocLedger()
	gen := credsGeneration("user-a")
	l.Abandon(1, gen, 8, at(0))
	if n := l.Count(1, gen, at(9*60*1000)); n != 8 {
		t.Fatalf("через 9 мин: %d", n)
	}
	if n := l.Count(1, gen, at(10*60*1000)); n != 0 {
		t.Fatalf("через 10 мин запись должна быть забыта: %d", n)
	}
	l.Abandon(1, gen, 8, at(0))
	if n := l.Count(1, credsGeneration("user-b"), at(1000)); n != 0 {
		t.Fatalf("другие креды квоту обходят: %d", n)
	}
	l.ForgetOtherGen(1, credsGeneration("user-b"))
	if n := l.Count(1, gen, at(1000)); n != 0 {
		t.Fatalf("после смены кредов записи забыты: %d", n)
	}
	l.Abandon(2, gen, 3, at(0))
	if n := l.Count(1, gen, at(1000)); n != 0 {
		t.Fatalf("группы независимы: %d", n)
	}
}

func TestSeatBudget(t *testing.T) {
	gen := credsGeneration("u")
	l := newAllocLedger()
	b := newSeatBudget(l, turnQuotaPerCall)

	// Без брошенных: 10 мест.
	var held []*seatReservation
	for i := 0; i < turnQuotaPerCall; i++ {
		r, _, _ := b.Reserve(1, gen, at(0))
		if r == nil {
			t.Fatalf("место %d должно быть", i)
		}
		held = append(held, r)
	}
	if r, exhausted, _ := b.Reserve(1, gen, at(0)); r != nil || exhausted {
		t.Fatal("11-е место: нет, но бюджет не «исчерпан» — потоки живут/создаются")
	}
	for _, r := range held {
		r.Release()
	}

	// Смена адреса: 8 брошенных → 2 новых.
	l.Abandon(1, gen, 8, at(1000))
	r1, _, left := b.Reserve(1, gen, at(2000))
	r2, _, _ := b.Reserve(1, gen, at(2000))
	if r1 == nil || r2 == nil || left != 1 {
		t.Fatalf("после смены адреса должно быть 2 места: %v %v left=%d", r1, r2, left)
	}
	if r3, exhausted, _ := b.Reserve(1, gen, at(2000)); r3 != nil || exhausted {
		t.Fatal("третье место недоступно, но два создаются — не «исчерпан»")
	}
	r1.Allocated()
	r2.Release()
	if b.Live(1) != 1 {
		t.Fatalf("live=%d", b.Live(1))
	}
	r1.Release()

	// Повторная смена адреса: 8 + 2 брошенных → нет ни одной аллокации.
	l.Abandon(1, gen, 2, at(3000))
	if r, exhausted, _ := b.Reserve(1, gen, at(4000)); r != nil || !exhausted {
		t.Fatalf("бюджет исчерпан локально: r=%v exhausted=%v", r, exhausted)
	}
	// Через 10 мин места освобождаются.
	if r, _, _ := b.Reserve(1, gen, at(10*60*1000+1500)); r == nil {
		t.Fatal("после TTL места свободны")
	}
	// Свежие креды квоту обходят.
	if r, _, _ := b.Reserve(1, credsGeneration("other"), at(4000)); r == nil {
		t.Fatal("новые креды — новая квота")
	}
}

func TestLedgerFilePersistence(t *testing.T) {
	dir := t.TempDir()
	creds := filepath.Join(dir, "creds.json")
	path := ledgerPathFor(creds)
	if filepath.Dir(path) != dir {
		t.Fatalf("файл должен лежать рядом с кредами: %s", path)
	}
	if ledgerPathFor("") != "" {
		t.Fatal("без файла кредов — без файла состояния")
	}
	gen := credsGeneration("203.0.113.7-user")
	l := newAllocLedger()
	l.Abandon(1, gen, 8, at(0))
	l.Abandon(2, gen, 5, at(30_000))
	saveLedgerFile(path, l, at(60_000))

	raw, err := os.ReadFile(path)
	if err != nil {
		t.Fatal(err)
	}
	if s := string(raw); containsAny(s, "user", "203.0.113") {
		t.Fatalf("в файле не должно быть кредов и адресов: %s", s)
	}
	info, _ := os.Stat(path)
	if info.Mode().Perm()&0o077 != 0 {
		t.Logf("права файла %v", info.Mode().Perm())
	}

	// Рестарт процесса через 9 мин: запись группы 1 жива, группы 2 — тоже.
	l2 := newAllocLedger()
	if n := loadLedgerFile(path, l2, at(9*60*1000)); n != 2 {
		t.Fatalf("загружено %d", n)
	}
	if l2.Count(1, gen, at(9*60*1000)) != 8 || l2.Count(2, gen, at(9*60*1000)) != 5 {
		t.Fatal("учёт не пережил рестарт")
	}
	// Через 10 мин 30 с первая запись забыта, вторая ещё жива.
	l3 := newAllocLedger()
	if n := loadLedgerFile(path, l3, at(10*60*1000+10_000)); n != 1 {
		t.Fatalf("загружено %d", n)
	}
	// Повреждённый файл — пусто.
	_ = os.WriteFile(path, []byte("{oops"), 0o600)
	if n := loadLedgerFile(path, newAllocLedger(), at(0)); n != 0 {
		t.Fatal("повреждённый файл должен читаться как пустой")
	}
}

func containsAny(s string, subs ...string) bool {
	for _, sub := range subs {
		for i := 0; i+len(sub) <= len(s); i++ {
			if s[i:i+len(sub)] == sub {
				return true
			}
		}
	}
	return false
}

// ── Координатор на поддельных часах ──────────────────────────────────────

type coordHarness struct {
	c    *recoveryCoordinator
	now  time.Time
	out  []string
	canc int
}

func newHarness() *coordHarness {
	h := &coordHarness{now: t0}
	h.c = newRecoveryCoordinator(func() time.Time { return h.now }, func(s string) { h.out = append(h.out, s) })
	h.c.SetGroup(1, 8)
	return h
}

func (h *coordHarness) advance(d time.Duration) {
	h.now = h.now.Add(d)
	h.c.tick()
}

func (h *coordHarness) stream(id int) *streamHandle {
	res, ok := h.c.Reserve(1, "g1")
	if !ok {
		return nil
	}
	s := h.c.Register(1, id, "g1", func() { h.canc++ }, res)
	s.Allocated(h.now)
	return s
}

func TestCoordinatorAddressChangeFlow(t *testing.T) {
	h := newHarness()
	var old []*streamHandle
	for i := 1; i <= 8; i++ {
		old = append(old, h.stream(i))
	}
	h.c.NetChanged(1, "address")
	if len(h.out) != 1 || h.out[0] != "RECOVERY|1|recovering" {
		t.Fatalf("out=%v", h.out)
	}
	if h.canc != 8 {
		t.Fatalf("старые потоки должны быть отменены: %d", h.canc)
	}
	for _, s := range old {
		if !s.RecoveryCancelled() {
			t.Fatal("поток не помечен отменённым")
		}
	}
	if n := h.c.ledger.Count(1, "g1", h.now); n != 8 {
		t.Fatalf("брошено %d, ожидалось 8", n)
	}
	// Освобождаем старые места (сессии закончились) и создаём новые: лимит 2.
	for _, s := range old {
		h.c.Unregister(s)
		s.res.Release()
	}
	n1, n2 := h.stream(11), h.stream(12)
	if n1 == nil || n2 == nil || h.stream(13) != nil {
		t.Fatal("после смены адреса с 8 брошенными должно быть ровно 2 места")
	}
	// Ответ старого потока игнорируется, нового — нет.
	old[0].noteRx(h.now.Add(500 * time.Millisecond))
	h.advance(time.Second)
	if len(h.out) != 1 {
		t.Fatalf("ответ отменённого потока не должен менять состояние: %v", h.out)
	}
	n1.noteRx(h.now)
	h.advance(100 * time.Millisecond)
	if len(h.out) != 2 || h.out[1] != "RECOVERY|1|healthy" {
		t.Fatalf("out=%v", h.out)
	}
}

func TestCoordinatorSuspectRecoveryAndRestart(t *testing.T) {
	h := newHarness()
	s := h.stream(1)
	h.c.NetChanged(1, "caps")
	if h.out[len(h.out)-1] != "RECOVERY|1|suspect" {
		t.Fatalf("out=%v", h.out)
	}
	h.advance(3 * time.Second)
	if h.out[len(h.out)-1] != "RECOVERY|1|recovering" {
		t.Fatalf("после 3 с без ответа: %v", h.out)
	}
	if !s.RecoveryCancelled() {
		t.Fatal("поток должен быть отменён при входе в RECOVERING")
	}
	h.advance(9 * time.Second)
	for _, o := range h.out {
		if o == "RECOVERY|1|restart" {
			t.Fatal("рестарт раньше 10 с")
		}
	}
	h.advance(time.Second)
	if h.out[len(h.out)-1] != "RECOVERY|1|restart" {
		t.Fatalf("ожидался restart: %v", h.out)
	}
	// Один раз за эпизод.
	n := len(h.out)
	h.advance(5 * time.Second)
	if len(h.out) != n {
		t.Fatalf("повторный рестарт: %v", h.out[n:])
	}
}

func TestCoordinatorSilenceSuspectDeadline(t *testing.T) {
	h := newHarness()
	s := h.stream(1)
	h.c.Silence("тишина")
	if len(h.out) != 1 || h.out[0] != "RECOVERY|0|suspect" {
		t.Fatalf("out=%v", h.out)
	}
	h.advance(3 * time.Second)
	if h.c.m.state != recSuspect || s.RecoveryCancelled() || h.canc != 0 {
		t.Fatal("на 3 с тишина ещё не должна пересоздавать потоки")
	}
	h.advance(4900 * time.Millisecond)
	if h.c.m.state != recSuspect || s.RecoveryCancelled() || h.canc != 0 {
		t.Fatal("на 7,9 с тишина ещё не должна пересоздавать потоки")
	}
	h.advance(100 * time.Millisecond)
	if h.c.m.state != recRecovering || !s.RecoveryCancelled() || h.canc != 1 {
		t.Fatal("на 8 с тишина должна перейти в recovering")
	}
	if last := h.out[len(h.out)-1]; last != "RECOVERY|0|recovering" {
		t.Fatalf("out=%v", h.out)
	}
}

func TestCoordinatorSilenceSuspectResponseAt5s(t *testing.T) {
	h := newHarness()
	s := h.stream(1)
	h.c.Silence("тишина")
	h.advance(5 * time.Second)
	if h.c.m.state != recSuspect || s.RecoveryCancelled() {
		t.Fatal("на 5 с ещё ожидается suspect")
	}
	s.noteRx(h.now)
	h.advance(100 * time.Millisecond)
	if h.c.m.state != recHealthy || s.RecoveryCancelled() || h.canc != 0 {
		t.Fatal("ответ на 5 с должен вернуть healthy без отмены потока")
	}
	if last := h.out[len(h.out)-1]; last != "RECOVERY|0|healthy" {
		t.Fatalf("out=%v", h.out)
	}
}

func TestCoordinatorNoRestartAfter486OrBudgetOut(t *testing.T) {
	for _, mode := range []string{"486", "budget"} {
		t.Run(mode, func(t *testing.T) {
			h := newHarness()
			h.c.NetChanged(1, "address")
			if mode == "486" {
				h.c.Note486(1)
			} else {
				h.c.ledger.Abandon(1, "g1", 10, h.now)
				if r, ok := h.c.Reserve(1, "g1"); r != nil || ok {
					t.Fatal("бюджет должен быть исчерпан")
				}
			}
			h.advance(12 * time.Second)
			for _, o := range h.out {
				if o == "RECOVERY|1|restart" {
					t.Fatal("рестарт с теми же кредами не освобождает места")
				}
			}
		})
	}
}

func TestCoordinatorRefreshInEpisode(t *testing.T) {
	h := newHarness()
	h.c.NetChanged(1, "address")
	h.c.Note486(1)
	h.advance(14 * time.Second)
	if due, _ := h.c.RefreshDue(1); due {
		t.Fatal("рано: 15 с")
	}
	h.advance(time.Second)
	if due, _ := h.c.RefreshDue(1); !due {
		t.Fatal("через 15 с при 486 и нуле потоков — refreshCreds")
	}
	req := h.c.beginRefresh(context.Background(), 1, true)
	h.c.finishRefresh(1, req, "g2", func() {})
	if due, _ := h.c.RefreshDue(1); due {
		t.Fatal("одна регистрация на группу в эпизоде")
	}
	if !h.c.EpisodeOpen() {
		t.Fatal("эпизод открыт")
	}
}

// Отчёты 5 и 7: до тишины отвечали все восемь потоков. На том же тике,
// где они отменяются, их ответы не должны закрыть новый эпизод.
func TestCoordinatorPartialCapacityAfterSilence(t *testing.T) {
	h := newHarness()
	var old []*streamHandle
	for i := 1; i <= 8; i++ {
		s := h.stream(i)
		s.noteRx(h.now)
		old = append(old, s)
	}
	h.advance(2 * time.Second)
	h.c.Silence("тишина")
	h.advance(recSilenceNoAnswer)
	if h.canc != len(old) || !h.c.EpisodeOpen() {
		t.Fatalf("отменено %d потоков, эпизод открыт: %t", h.canc, h.c.EpisodeOpen())
	}
	for _, s := range old {
		h.c.Unregister(s)
		s.res.Release()
	}
	h.advance(5 * time.Second)
	for i := 1; i <= 2; i++ {
		s := h.stream(i)
		if s == nil {
			t.Fatal("нет места для нового потока")
		}
		s.noteRx(h.now)
	}
	h.advance(time.Second)
	if h.c.m.state != recHealthy || !h.c.EpisodeOpen() {
		t.Fatal("связь вернулась, но до полной ёмкости эпизод должен оставаться открытым")
	}
	h.advance(114 * time.Second)
	if due, _ := h.c.RefreshDue(1); !due {
		t.Fatal("через 120 с при двух из восьми потоков пора обновить креды")
	}
}

func TestCoordinatorPartialCapacityRefresh(t *testing.T) {
	h := newHarness()
	for i := 1; i <= 8; i++ {
		h.stream(i)
	}
	h.c.NetChanged(1, "address")
	// Освобождаем старые сессии, создаём 2 новых.
	h.c.mu.Lock()
	for s := range h.c.handles {
		if s.canceled.Load() {
			delete(h.c.handles, s)
			s.res.Release()
		}
	}
	h.c.mu.Unlock()
	fresh := []*streamHandle{h.stream(11), h.stream(12)}
	h.advance(time.Second)
	for _, s := range fresh {
		s.noteRx(h.now)
	}
	h.advance(100 * time.Millisecond)
	if h.out[len(h.out)-1] != "RECOVERY|1|healthy" {
		t.Fatalf("out=%v", h.out)
	}
	h.advance(100 * time.Second)
	if due, _ := h.c.RefreshDue(1); due {
		t.Fatal("до 120 с рано")
	}
	h.advance(21 * time.Second)
	if due, why := h.c.RefreshDue(1); !due || why == "" {
		t.Fatal("через 120 с при неполной ёмкости — один refresh, независимо от 486")
	}
	// Ёмкость штатная — refresh не нужен.
	h2 := newHarness()
	for i := 1; i <= 8; i++ {
		h2.stream(i)
	}
	h2.c.NetChanged(1, "caps")
	h2.c.NetChanged(2, "address")
	h2.c.mu.Lock()
	for s := range h2.c.handles {
		delete(h2.c.handles, s)
		s.res.Release()
	}
	h2.c.mu.Unlock()
	var full []*streamHandle
	h2.c.ledger.ForgetOtherGen(1, "new")
	for i := 21; i <= 28; i++ {
		full = append(full, h2.stream(i))
	}
	h2.advance(time.Second)
	for _, s := range full {
		s.noteRx(h2.now)
	}
	h2.advance(300 * time.Millisecond)
	h2.advance(200 * time.Second)
	if due, _ := h2.c.RefreshDue(1); due || h2.c.EpisodeOpen() {
		t.Fatal("штатная ёмкость — эпизод закрыт, refresh не нужен")
	}
}

func TestCoordinatorStaleEpochIgnored(t *testing.T) {
	h := newHarness()
	h.c.NetChanged(5, "address")
	n := len(h.out)
	h.c.NetChanged(4, "address")
	h.c.NetChanged(5, "caps")
	if len(h.out) != n {
		t.Fatalf("устаревшие команды не должны менять состояние: %v", h.out)
	}
}

func TestDutiesSuspectSchedule(t *testing.T) {
	cases := []struct {
		name  string
		start func(h *coordHarness)
		until int
		want  []int
	}{
		{"caps", func(h *coordHarness) { h.c.NetChanged(1, "caps") }, 2500, []int{0, 500, 1500}},
		{"silence", func(h *coordHarness) { h.c.Silence("тишина") }, 6000, []int{0, 500, 1500, 3000, 5000}},
	}
	for _, c := range cases {
		t.Run(c.name, func(t *testing.T) {
			h := newHarness()
			s := h.stream(1)
			c.start(h)
			var fired []int
			for ms := 0; ms <= c.until; ms += 250 {
				h.now = t0.Add(time.Duration(ms) * time.Millisecond)
				if s.Duties(h.now, false) {
					fired = append(fired, ms)
				}
			}
			if len(fired) != len(c.want) {
				t.Fatalf("fired=%v, want %v", fired, c.want)
			}
			for i := range fired {
				if fired[i] != c.want[i] {
					t.Fatalf("fired=%v, want %v", fired, c.want)
				}
			}
		})
	}
}

func TestDutiesControlHealthyToSuspect(t *testing.T) {
	h := newHarness()
	h.c.mobile.Store(true)
	s := h.stream(1)
	h.c.tick() // выбор контрольных потоков
	if !h.c.control[1] {
		t.Fatal("поток должен быть контрольным")
	}
	if !s.Duties(h.now, false) {
		t.Fatal("первый контрольный keepalive сразу")
	}
	if s.Duties(h.now.Add(time.Second), false) {
		t.Fatal("раз в 2 с")
	}
	// Первый пропуск — остаёмся в HEALTHY и отправляем второй keepalive.
	h.now = h.now.Add(2 * time.Second)
	if !s.Duties(h.now, false) {
		t.Fatal("ожидался второй контрольный keepalive")
	}
	if len(h.out) != 0 {
		t.Fatalf("после первого пропуска out=%v", h.out)
	}
	// Второй пропуск подряд → SUSPECT.
	h.now = h.now.Add(2 * time.Second)
	s.Duties(h.now, false)
	if len(h.out) == 0 || h.out[len(h.out)-1] != "RECOVERY|0|suspect" {
		t.Fatalf("out=%v", h.out)
	}
	// Экран выключен — контрольных нет.
	h2 := newHarness()
	h2.c.mobile.Store(true)
	s2 := h2.stream(1)
	h2.c.tick()
	if s2.Duties(h2.now, true) {
		t.Fatal("при выключенном экране контрольных keepalive нет")
	}
	// Не сотовая сеть — тоже.
	h3 := newHarness()
	s3 := h3.stream(1)
	h3.c.tick()
	if s3.Duties(h3.now, false) {
		t.Fatal("вне сотовой сети — как раньше")
	}
}

func TestCoordPacket(t *testing.T) {
	h := newHarness()
	s := h.stream(1)
	for i, p := range [][]byte{{keepaliveByte}, {1, 2}} {
		now := at(i + 1)
		if s.notePacket(p, now) != (i == 0) || s.lastRx.Load() != now.UnixMilli() {
			t.Fatal(i)
		}
	}
}
func TestCoordRepeatedChange(t *testing.T) {
	h := newHarness()
	h.stream(1)
	h.c.NetChanged(1, "address")
	h.c.NetChanged(2, "address")
	if h.canc != 1 || h.c.ledger.Count(1, "g1", h.now) != 1 {
		t.Fatal("duplicate abandonment")
	}
	s := h.stream(2)
	h.advance(time.Second)
	h.c.NetChanged(3, "caps")
	if s.RecoveryCancelled() || !h.c.m.episodeAt.Equal(t0) {
		t.Fatal("caps reset recovery")
	}
}
func TestCoordBudgetRefreshRetry(t *testing.T) {
	h := newHarness()
	c := h.c
	c.ledger.Abandon(1, "g1", 10, h.now)
	if h.stream(1) != nil || !c.EpisodeOpen() {
		t.Fatal("budget")
	}
	h.advance(15 * time.Second)
	begin := func() context.Context { return c.beginRefresh(context.Background(), 1, true) }
	if c.beginRefresh(context.Background(), 1, false) != nil {
		t.Fatal("legacy refresh")
	}
	req := begin()
	if req == nil || begin() != nil {
		t.Fatal("in flight")
	}
	c.finishRefresh(1, req, "", nil)
	if begin() != nil {
		t.Fatal("backoff")
	}
	h.advance(15 * time.Second)
	req = begin()
	if req == nil {
		t.Fatal("retry")
	}
	c.NetChanged(1, "caps")
	if req.Err() == nil || c.finishRefresh(1, req, "g2", func() { t.Fatal("stale") }) || c.ledger.Count(1, "g1", h.now) != 10 {
		t.Fatal("epoch")
	}
}

func TestContinuousTxWithOtherStreamRx(t *testing.T) {
	h := newHarness()
	tx, rx := h.stream(1), h.stream(2)
	for ms := 0; ms <= 13000; ms += 10 {
		h.now = at(ms)
		tx.noteWrite([]byte{1}, h.now)
		if ms%200 == 0 {
			rx.notePacket([]byte{keepaliveByte}, h.now)
		}
		if ms%250 == 0 {
			tx.Duties(h.now, true)
		}
		if h.c.m.state != recHealthy {
			t.Fatalf("suspect at %d ms", ms)
		}
	}
}

func TestContinuousTxWithoutRx(t *testing.T) {
	h := newHarness()
	tx, rx := h.stream(1), h.stream(2)
	for ms := 0; ms <= 3000; ms += 10 {
		h.now = at(ms)
		if ms == 990 {
			rx.noteRx(h.now)
		}
		tx.noteWrite([]byte{1}, h.now)
		tx.Duties(h.now, true)
		if ms < 2990 && h.c.m.state != recHealthy {
			t.Fatalf("early suspect at %d ms", ms)
		}
		if ms >= 2990 && h.c.m.state != recSuspect {
			t.Fatalf("expected suspect at %d ms", ms)
		}
	}
}

func TestHandoverBurstsDoNotStarveRecovery(t *testing.T) {
	h := newHarness()
	s := h.stream(1)
	for epoch := int64(1); epoch <= 3; epoch++ {
		h.c.NetChanged(epoch, "caps")
		h.advance(time.Second)
	}
	if !s.RecoveryCancelled() || h.canc != 1 || h.out[len(h.out)-1] != "RECOVERY|3|recovering" {
		t.Fatalf("expected one recovery after 3 s using the latest epoch, got %v", h.out)
	}
	// A later change does not tear down streams created in the ongoing episode.
	fresh := h.stream(2)
	h.c.NetChanged(4, "caps")
	h.advance(100 * time.Millisecond)
	fresh.noteRx(h.now)
	h.advance(recoveryTick)
	if h.canc != 1 || h.out[len(h.out)-1] != "RECOVERY|4|healthy" {
		t.Fatalf("fresh reply did not restore the connection: %v", h.out)
	}
}

func TestHandoverReplyKeepsStreams(t *testing.T) {
	h := newHarness()
	s := h.stream(1)
	h.c.NetChanged(1, "caps")
	h.advance(time.Second)
	h.c.NetChanged(2, "caps")
	h.advance(1500 * time.Millisecond)
	s.noteRx(h.now)
	h.advance(time.Second)
	if h.canc != 0 || h.out[len(h.out)-1] != "RECOVERY|2|healthy" {
		t.Fatalf("server replied during the handover: %v", h.out)
	}
	// The next unrelated change gets a new full deadline.
	h.c.NetChanged(3, "caps")
	h.advance(2900 * time.Millisecond)
	if h.c.m.state != recSuspect || h.canc != 0 {
		t.Fatal("a previous deadline was carried into an independent handover")
	}
}

func TestMobileSilentHandover(t *testing.T) {
	for _, mobile := range []bool{false, true} {
		for _, replies := range []bool{false, true} {
			h := newHarness()
			h.c.mobile.Store(mobile)
			s := h.stream(1)
			s.noteWrite([]byte{1}, h.now)
			h.advance(2 * time.Second)
			s.Duties(h.now, true) // user traffic counts with the screen off too
			if h.c.m.state != recSuspect {
				t.Fatal("outgoing traffic without a reply did not trigger probes")
			}
			probes := 0
			for ms := 0; ms <= 5500; ms += 250 {
				if s.Duties(h.now, true) {
					probes++
				}
				h.advance(recoveryTick)
			}
			if probes != 5 || h.canc != 0 {
				t.Fatalf("before deadline: probes=%d cancelled=%d", probes, h.canc)
			}
			if replies {
				s.noteRx(h.now)
			}
			h.advance(recoveryTick) // 8 s total since the first missed packet
			if s.RecoveryCancelled() != (mobile && !replies) {
				t.Fatalf("mobile=%v replies=%v got %v", mobile, replies, h.out)
			}
			h.advance(2 * time.Second)
			if s.RecoveryCancelled() == replies {
				t.Fatalf("unexpected state: mobile=%v replies=%v %v", mobile, replies, h.out)
			}
		}
	}
}

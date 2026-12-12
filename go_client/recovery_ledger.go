package main

// Учёт брошенных TURN-аллокаций и бюджет мест на звонок.
//
// После смены адреса клиента старые аллокации закрыть нельзя: VK держит их
// место на квоте (10 на звонок и личность) до истечения lifetime — считаем до
// 10 минут. Пока они «потенциально заняты», новых потоков можно создавать
// только столько, сколько остаётся: живые + брошенные + создаваемые ≤ 10.
// Свежие креды квоту обходят — записи другого поколения кредов не считаются.
//
// Файл состояния лежит рядом с файлом кредов, без секретов: группа, короткий
// отпечаток кредов (не обратимый), число мест и время. Переживает рестарт
// процесса.

import (
	"crypto/sha256"
	"encoding/hex"
	"encoding/json"
	"log"
	"os"
	"path/filepath"
	"sort"
	"sync"
	"time"
)

const ledgerFileVersion = 1

// credsGeneration — короткий необратимый отпечаток кредов: поколение кредов.
func credsGeneration(user string) string {
	if user == "" {
		return ""
	}
	sum := sha256.Sum256([]byte("qwdtt-creds-gen|" + user))
	return hex.EncodeToString(sum[:4])
}

type abandonedEntry struct {
	Group int    `json:"group"`
	Gen   string `json:"gen"`
	At    int64  `json:"at"` // unix ms
	N     int    `json:"n"`
}

type ledgerFile struct {
	Version int              `json:"version"`
	Entries []abandonedEntry `json:"entries"`
}

// allocLedger — брошенные аллокации. Потокобезопасен; время передаёт вызывающий.
type allocLedger struct {
	mu      sync.Mutex
	ttl     time.Duration
	entries []abandonedEntry
}

func newAllocLedger() *allocLedger { return &allocLedger{ttl: abandonedTTL} }

func (l *allocLedger) pruneLocked(now time.Time) bool {
	kept := l.entries[:0]
	changed := false
	for _, e := range l.entries {
		if e.N > 0 && now.Sub(time.UnixMilli(e.At)) < l.ttl {
			kept = append(kept, e)
		} else {
			changed = true
		}
	}
	l.entries = kept
	return changed
}

// Abandon записывает n брошенных аллокаций группы group на кредах gen.
func (l *allocLedger) Abandon(group int, gen string, n int, now time.Time) {
	if n <= 0 {
		return
	}
	l.mu.Lock()
	defer l.mu.Unlock()
	l.pruneLocked(now)
	l.entries = append(l.entries, abandonedEntry{Group: group, Gen: gen, At: now.UnixMilli(), N: n})
}

// Count — сколько мест группы на кредах gen ещё считаются занятыми.
func (l *allocLedger) Count(group int, gen string, now time.Time) int {
	l.mu.Lock()
	defer l.mu.Unlock()
	l.pruneLocked(now)
	total := 0
	for _, e := range l.entries {
		if e.Group == group && e.Gen == gen {
			total += e.N
		}
	}
	return total
}

// ForgetOtherGen забывает записи группы, не относящиеся к кредам gen (смена кредов).
func (l *allocLedger) ForgetOtherGen(group int, gen string) {
	l.mu.Lock()
	defer l.mu.Unlock()
	kept := l.entries[:0]
	for _, e := range l.entries {
		if e.Group != group || e.Gen == gen {
			kept = append(kept, e)
		}
	}
	l.entries = kept
}

// Snapshot — копия записей (после очистки просроченных), по порядку.
func (l *allocLedger) Snapshot(now time.Time) []abandonedEntry {
	l.mu.Lock()
	defer l.mu.Unlock()
	l.pruneLocked(now)
	out := append([]abandonedEntry(nil), l.entries...)
	sort.Slice(out, func(i, j int) bool {
		if out[i].At != out[j].At {
			return out[i].At < out[j].At
		}
		return out[i].Group < out[j].Group
	})
	return out
}

// Marshal — содержимое файла состояния.
func (l *allocLedger) Marshal(now time.Time) ([]byte, error) {
	return json.Marshal(ledgerFile{Version: ledgerFileVersion, Entries: l.Snapshot(now)})
}

// Load подгружает записи из содержимого файла (просроченные отбрасываются).
// Повреждённый или чужой файл — пусто.
func (l *allocLedger) Load(raw []byte, now time.Time) int {
	var f ledgerFile
	if json.Unmarshal(raw, &f) != nil || f.Version != ledgerFileVersion {
		return 0
	}
	l.mu.Lock()
	defer l.mu.Unlock()
	l.entries = nil
	for _, e := range f.Entries {
		if e.N > 0 && e.Gen != "" && now.Sub(time.UnixMilli(e.At)) < l.ttl {
			l.entries = append(l.entries, e)
		}
	}
	return len(l.entries)
}

// saveLedgerFile пишет файл атомарно (0600). Пустой path — не сохранять.
func saveLedgerFile(path string, l *allocLedger, now time.Time) {
	if path == "" {
		return
	}
	raw, err := l.Marshal(now)
	if err != nil {
		return
	}
	tmp, err := os.CreateTemp(filepath.Dir(path), filepath.Base(path)+".*.tmp")
	if err != nil {
		log.Printf("[Восстановление] Учёт брошенных аллокаций не сохранён: %v", err)
		return
	}
	_, err = tmp.Write(raw)
	if cerr := tmp.Close(); err == nil {
		err = cerr
	}
	if err == nil {
		err = os.Rename(tmp.Name(), filepath.Clean(path))
	}
	if err != nil {
		_ = os.Remove(tmp.Name())
		log.Printf("[Восстановление] Учёт брошенных аллокаций не сохранён: %v", err)
	}
}

// loadLedgerFile читает файл состояния в ledger; возвращает число живых записей.
func loadLedgerFile(path string, l *allocLedger, now time.Time) int {
	if path == "" {
		return 0
	}
	raw, err := os.ReadFile(path)
	if err != nil {
		return 0
	}
	return l.Load(raw, now)
}

// ledgerPathFor — файл состояния рядом с файлом кредов; пусто, если файла кредов нет.
func ledgerPathFor(credsCachePath string) string {
	if credsCachePath == "" {
		return ""
	}
	return filepath.Join(filepath.Dir(credsCachePath), "recovery_allocs.json")
}

// seatBudget — бюджет мест: живые + брошенные + создаваемые ≤ quota.
type seatBudget struct {
	mu       sync.Mutex
	quota    int
	ledger   *allocLedger
	live     map[int]int
	creating map[int]int
}

func newSeatBudget(l *allocLedger, quota int) *seatBudget {
	return &seatBudget{quota: quota, ledger: l, live: map[int]int{}, creating: map[int]int{}}
}

// Available — сколько новых аллокаций ещё можно создать в группе.
func (b *seatBudget) Available(group int, gen string, now time.Time) int {
	b.mu.Lock()
	defer b.mu.Unlock()
	return b.availableLocked(group, gen, now)
}

func (b *seatBudget) availableLocked(group int, gen string, now time.Time) int {
	n := b.quota - b.live[group] - b.creating[group] - b.ledger.Count(group, gen, now)
	if n < 0 {
		return 0
	}
	return n
}

// seatReservation — место под одну создаваемую аллокацию.
type seatReservation struct {
	b         *seatBudget
	group     int
	allocated bool
	released  bool
}

// Reserve занимает место. exhausted — места нет вовсе и ни одной аллокации
// группы нет ни живой, ни создаваемой: локально исчерпанный бюджет.
func (b *seatBudget) Reserve(group int, gen string, now time.Time) (res *seatReservation, exhausted bool, left int) {
	b.mu.Lock()
	defer b.mu.Unlock()
	avail := b.availableLocked(group, gen, now)
	if avail <= 0 {
		return nil, b.live[group] == 0 && b.creating[group] == 0, 0
	}
	b.creating[group]++
	return &seatReservation{b: b, group: group}, false, avail - 1
}

// Allocated — Allocate удался: место создаваемое становится живым.
func (r *seatReservation) Allocated() {
	if r == nil {
		return
	}
	r.b.mu.Lock()
	defer r.b.mu.Unlock()
	if r.allocated || r.released {
		return
	}
	r.allocated = true
	r.b.creating[r.group]--
	r.b.live[r.group]++
}

// Release — сессия закончилась (или Allocate не удался).
func (r *seatReservation) Release() {
	if r == nil {
		return
	}
	r.b.mu.Lock()
	defer r.b.mu.Unlock()
	if r.released {
		return
	}
	r.released = true
	if r.allocated {
		r.b.live[r.group]--
	} else {
		r.b.creating[r.group]--
	}
}

// Live — число живых аллокаций группы.
func (b *seatBudget) Live(group int) int {
	b.mu.Lock()
	defer b.mu.Unlock()
	return b.live[group]
}

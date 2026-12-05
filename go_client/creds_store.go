package main

// Сохранение TURN-кредов между запусками движка: анонимный путь по ссылке и
// VK Teams (у VK Teams — не дольше teamsReuseMaxAge от выдачи).
//
// Каждый запуск раньше заново входил в звонок от каждой группы: пять запросов
// к VK и риск капчи на каждый. Приложение перезапускает движок чаще, чем
// меняется сеть (сторож, пробуждение, повторное подключение пользователем),
// и в той же сети креды прошлого запуска ещё живы — их срок около 10 минут.
//
// Креды берутся только для той же сети, в которой получены (ключ сети даёт
// приложение, -net-key): VK привязывает их к адресу («ip mismatch»), а после
// смены сети аллокации прошлого процесса вне досягаемости и держат места на
// квоте этой личности до истечения (замеры anton48/vk-turn-proxy-ios,
// pkg/proxy/outofreach.go) — там лекарство как раз новая личность.

import (
	"encoding/json"
	"log"
	"os"
	"path/filepath"
	"sort"
	"sync"
	"time"
)

const credsStoreVersion = 1

// credsReuseMinRemaining — креды с меньшим запасом срока не берутся: первая
// же аллокация не успела бы до истечения, а потом всё равно новый вход.
const credsReuseMinRemaining = 90 * time.Second

type persistedCreds struct {
	CacheID   int      `json:"cache_id"`
	Link      string   `json:"link"`
	User      string   `json:"user"`
	Pass      string   `json:"pass"`
	Addrs     []string `json:"addrs"`
	ExpiresAt int64    `json:"expires_at"` // unix ms
	Net       string   `json:"net"`
	Minted    int64    `json:"minted,omitempty"` // unix ms, когда выданы (VK Teams)
}

type credsStoreFile struct {
	Version int              `json:"version"`
	Entries []persistedCreds `json:"entries"`
}

var credsStoreState struct {
	mu        sync.Mutex
	path      string
	net       string
	preloaded map[int]bool
}

// isGroupCacheID — кэш группы (credStreamID = groupID*100 → cacheID кратен 10);
// кэши диагностики и пинга (990, 999 → 99) не сохраняются.
func isGroupCacheID(cacheID int) bool { return cacheID > 0 && cacheID%10 == 0 }

// setupCredsStore включает сохранение кредов в path для сети netKey и
// подгружает подходящие креды прошлого запуска. Возвращает число подгруженных.
// Пустой path или netKey — сохранение выключено.
func setupCredsStore(path, netKey string, now time.Time) int {
	credsStoreState.mu.Lock()
	credsStoreState.path = path
	credsStoreState.net = netKey
	credsStoreState.preloaded = make(map[int]bool)
	credsStoreState.mu.Unlock()
	if path == "" || netKey == "" {
		return 0
	}
	teams := getVkAuthMode() == vkAuthModeTeams
	loaded := 0
	for _, e := range readCredsStore(path) {
		expires := time.UnixMilli(e.ExpiresAt)
		if e.Net != netKey || !isGroupCacheID(e.CacheID) || e.Link == "" || e.User == "" ||
			len(e.Addrs) == 0 || expires.Sub(now) < credsReuseMinRemaining {
			continue
		}
		// Креды другого способа подключения этому запуску не подходят.
		if teams != (e.Link == teamsLinkPlaceholder) {
			continue
		}
		var minted time.Time
		if e.Minted > 0 {
			minted = time.UnixMilli(e.Minted)
		}
		if teams && (minted.IsZero() || now.Sub(minted) > teamsReuseMaxAge) {
			continue
		}
		cache := getStreamCache(e.CacheID * streamsPerCache)
		cache.mutex.Lock()
		cache.creds = TurnCredentials{
			Username:    e.User,
			Password:    e.Pass,
			ServerAddrs: cloneStringSlice(e.Addrs),
			ExpiresAt:   expires,
			Link:        e.Link,
			MintedAt:    minted,
		}
		cache.mutex.Unlock()
		credsStoreState.mu.Lock()
		credsStoreState.preloaded[e.CacheID] = true
		credsStoreState.mu.Unlock()
		loaded++
	}
	if loaded > 0 {
		log.Printf("[VK Auth] Креды прошлого запуска в той же сети: %d", loaded)
	}
	return loaded
}

// readCredsStore — записи файла; отсутствующий, повреждённый или чужой файл —
// пусто.
func readCredsStore(path string) []persistedCreds {
	raw, err := os.ReadFile(path)
	if err != nil {
		return nil
	}
	var file credsStoreFile
	if json.Unmarshal(raw, &file) != nil || file.Version != credsStoreVersion {
		return nil
	}
	return file.Entries
}

// credsPreloaded — креды этого кэша взяты из прошлого запуска.
func credsPreloaded(cacheID int) bool {
	credsStoreState.mu.Lock()
	defer credsStoreState.mu.Unlock()
	return credsStoreState.preloaded[cacheID]
}

// persistCreds записывает в файл креды кэшей cacheIDs (живые сохраняет,
// сброшенные удаляет) и оставляет остальные живые записи этой сети: файл пишут
// и другие процессы движка (пинг, проверка соединения). Без cacheIDs — все
// кэши этого процесса. Атомарно, 0600. В режиме аккаунта VK не пишет — там
// креды выдаёт приложение.
func persistCreds(cacheIDs ...int) {
	credsStoreState.mu.Lock()
	path, netKey := credsStoreState.path, credsStoreState.net
	credsStoreState.mu.Unlock()
	if path == "" || netKey == "" || getVkAuthMode() == "account" {
		return
	}
	if len(cacheIDs) == 0 {
		credentialsStore.mu.RLock()
		for id := range credentialsStore.caches {
			cacheIDs = append(cacheIDs, id)
		}
		credentialsStore.mu.RUnlock()
	}

	persistMu.Lock()
	defer persistMu.Unlock()
	now := time.Now()
	byID := make(map[int]persistedCreds)
	for _, e := range readCredsStore(path) {
		if e.Net == netKey && isGroupCacheID(e.CacheID) && time.UnixMilli(e.ExpiresAt).After(now) {
			byID[e.CacheID] = e
		}
	}
	for _, cacheID := range cacheIDs {
		if !isGroupCacheID(cacheID) {
			continue
		}
		delete(byID, cacheID)
		credentialsStore.mu.RLock()
		cache := credentialsStore.caches[cacheID]
		credentialsStore.mu.RUnlock()
		if cache == nil {
			continue
		}
		cache.mutex.RLock()
		c := cache.creds
		cache.mutex.RUnlock()
		if c.Username == "" || len(c.ServerAddrs) == 0 || !c.ExpiresAt.After(now) {
			continue
		}
		e := persistedCreds{
			CacheID: cacheID, Link: c.Link, User: c.Username, Pass: c.Password,
			Addrs: cloneStringSlice(c.ServerAddrs), ExpiresAt: c.ExpiresAt.UnixMilli(), Net: netKey,
		}
		if !c.MintedAt.IsZero() {
			e.Minted = c.MintedAt.UnixMilli()
		}
		byID[cacheID] = e
	}

	file := credsStoreFile{Version: credsStoreVersion}
	for _, e := range byID {
		file.Entries = append(file.Entries, e)
	}
	sort.Slice(file.Entries, func(i, j int) bool { return file.Entries[i].CacheID < file.Entries[j].CacheID })
	raw, err := json.Marshal(file)
	if err != nil {
		return
	}
	// Временный файл со своим именем: другой процесс может писать тот же файл.
	tmp, err := os.CreateTemp(filepath.Dir(path), filepath.Base(path)+".*.tmp")
	if err != nil {
		log.Printf("[VK Auth] Креды не сохранены: %v", err)
		return
	}
	_, err = tmp.Write(raw)
	if closeErr := tmp.Close(); err == nil {
		err = closeErr
	}
	if err == nil {
		err = os.Rename(tmp.Name(), filepath.Clean(path))
	}
	if err != nil {
		_ = os.Remove(tmp.Name())
		log.Printf("[VK Auth] Креды не сохранены: %v", err)
	}
}

// persistMu — запись файла по одной (сохранения идут из разных горутин).
var persistMu sync.Mutex

// persistPending — сохранения, запущенные в фоне после получения кредов.
var persistPending sync.WaitGroup

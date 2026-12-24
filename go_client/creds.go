package main

import (
	"context"
	"fmt"
	"log"
	"math/rand"
	"net"
	"strconv"
	"strings"
	"sync"
	"sync/atomic"
	"time"
)

// ─── Credential Caching ───

type TurnCredentials struct {
	Username    string
	Password    string
	ServerAddrs []string
	ExpiresAt   time.Time
	Link        string
	// MintedAt — когда креды выданы (VK Teams: срок переиспользования между
	// запусками считается от него, см. creds_store.go). Пусто — неизвестно.
	MintedAt time.Time
}

type StreamCredentialsCache struct {
	creds         TurnCredentials
	mutex         sync.RWMutex
	errorCount    atomic.Int32
	lastErrorTime atomic.Int64
}

const (
	credentialLifetime = 10 * time.Minute
	cacheSafetyMargin  = 60 * time.Second
	maxCacheErrors     = 3
	errorWindow        = 10 * time.Second
)

var streamsPerCache = 10

func getCacheID(streamID int) int {
	return streamID / streamsPerCache
}

var credentialsStore = struct {
	mu     sync.RWMutex
	caches map[int]*StreamCredentialsCache
}{
	caches: make(map[int]*StreamCredentialsCache),
}

func getStreamCache(streamID int) *StreamCredentialsCache {
	cacheID := getCacheID(streamID)

	credentialsStore.mu.RLock()
	cache, exists := credentialsStore.caches[cacheID]
	credentialsStore.mu.RUnlock()

	if exists {
		return cache
	}

	credentialsStore.mu.Lock()
	defer credentialsStore.mu.Unlock()

	if cache, exists = credentialsStore.caches[cacheID]; exists {
		return cache
	}

	cache = &StreamCredentialsCache{}
	credentialsStore.caches[cacheID] = cache
	return cache
}

func (c *StreamCredentialsCache) invalidate(streamID int) {
	c.mutex.Lock()
	c.creds = TurnCredentials{}
	c.mutex.Unlock()

	c.errorCount.Store(0)
	c.lastErrorTime.Store(0)

	log.Printf("[STREAM %d] [VK Auth] Credentials cache invalidated", streamID)
	// Сброшенные креды не должны вернуться при следующем запуске. Синхронно:
	// invalidate не вызывается под локом кэша (см. вызовы).
	persistCreds(getCacheID(streamID))
}

func cloneStringSlice(in []string) []string {
	out := make([]string, len(in))
	copy(out, in)
	return out
}

func isAuthError(err error) bool {
	if err == nil {
		return false
	}
	errStr := err.Error()
	return strings.Contains(errStr, "401") ||
		strings.Contains(errStr, "Unauthorized") ||
		strings.Contains(errStr, "authentication") ||
		strings.Contains(errStr, "invalid credential") ||
		strings.Contains(errStr, "stale nonce")
}

func handleAuthError(streamID int) bool {
	cache := getStreamCache(streamID)
	cacheID := getCacheID(streamID)

	now := time.Now().Unix()

	if now-cache.lastErrorTime.Load() > int64(errorWindow.Seconds()) {
		cache.errorCount.Store(0)
	}

	count := cache.errorCount.Add(1)
	cache.lastErrorTime.Store(now)

	log.Printf("[STREAM %d] Auth error (cache=%d, count=%d/%d)", streamID, cacheID, count, maxCacheErrors)

	if count >= maxCacheErrors {
		log.Printf("[VK Auth] Multiple auth errors detected (%d), invalidating cache %d", count, cacheID)
		cache.invalidate(streamID)
		return true
	}
	return false
}

// ─── Cached credential fetcher ───

func getVkCredsCached(ctx context.Context, link string, streamID int) (string, string, []string, error) {
	source := fetchCachedVKCredentials
	if getVkAuthMode() == vkAuthModeTeams {
		source = fetchTeamsCredentials
	}
	return getStreamCache(streamID).getOrRefresh(ctx, link, streamID, source)
}

// credentialSource выдаёт свежие креды для кэша streamID: вход в звонок VK
// аккаунта (fetchCachedVKCredentials) или звонок VK Teams (fetchTeamsCredentials).
type credentialSource func(ctx context.Context, link string, streamID int) (TurnCredentials, error)

// getOrRefresh отдаёт живые креды кэша или берёт новые у source (один запрос
// на кэш: остальные потоки ждут его под локом) и сохраняет их между запусками.
func (cache *StreamCredentialsCache) getOrRefresh(ctx context.Context, link string, streamID int, source credentialSource) (string, string, []string, error) {
	cacheID := getCacheID(streamID)

	cache.mutex.RLock()
	if cache.creds.Link == link && time.Now().Before(cache.creds.ExpiresAt) && len(cache.creds.ServerAddrs) > 0 {
		expires := time.Until(cache.creds.ExpiresAt)
		u, p := cache.creds.Username, cache.creds.Password
		addr := cache.creds.ServerAddrs[streamID%len(cache.creds.ServerAddrs)]
		addrs := cloneStringSlice(cache.creds.ServerAddrs)
		cache.mutex.RUnlock()
		log.Printf("[STREAM %d] [VK Auth] Using cached credentials (cache=%d, expires in %v, selected=%s, urls=%d)", streamID, cacheID, expires.Truncate(time.Second), addr, len(addrs))
		return u, p, addrs, nil
	}
	cache.mutex.RUnlock()

	cache.mutex.Lock()
	defer cache.mutex.Unlock()

	// Double-check inside lock
	if cache.creds.Link == link && time.Now().Before(cache.creds.ExpiresAt) && len(cache.creds.ServerAddrs) > 0 {
		return cache.creds.Username, cache.creds.Password, cloneStringSlice(cache.creds.ServerAddrs), nil
	}
	if err := ctx.Err(); err != nil {
		return "", "", nil, err
	}

	fresh, err := source(ctx, link, streamID)
	if err != nil {
		return "", "", nil, err
	}
	if !time.Now().Before(fresh.ExpiresAt) || len(fresh.ServerAddrs) == 0 || fresh.Username == "" || fresh.Password == "" {
		return "", "", nil, fmt.Errorf("TURN source returned expired or incomplete credentials")
	}
	fresh.Link = link
	fresh.ServerAddrs = cloneStringSlice(fresh.ServerAddrs)
	cache.creds = fresh
	// Вне лока этого кэша: persistCreds читает кэш.
	persistPending.Add(1)
	go func() {
		defer persistPending.Done()
		persistCreds(cacheID)
	}()
	return fresh.Username, fresh.Password, cloneStringSlice(fresh.ServerAddrs), nil
}

// fetchCachedVKCredentials — креды звонка аккаунта VK: их выдаёт приложение (vk_account.go).
func fetchCachedVKCredentials(ctx context.Context, link string, streamID int) (TurnCredentials, error) {
	user, pass, addrs, err := fetchVkCredsSerialized(ctx, link, streamID)
	if err != nil {
		return TurnCredentials{}, err
	}

	expires, fromVK := credentialsExpiry(user, time.Now())
	if fromVK {
		log.Printf("[STREAM %d] [VK Auth] Credentials valid until %s by VK (cache=%d)", streamID, expires.Add(cacheSafetyMargin).UTC().Format("15:04:05"), getCacheID(streamID))
	}
	return TurnCredentials{
		Username:    user,
		Password:    pass,
		ServerAddrs: addrs,
		ExpiresAt:   expires,
	}, nil
}

// credentialsExpiry — до какого момента кэш держит креды. По умолчанию
// credentialLifetime (10 мин) с запасом. Если VK отдал имя в формате TURN REST
// «<unix-время окончания>:…» и это время позже, креды живут до него (с тем же
// запасом): за долгую сессию к VK реже ходят за новыми. Время раньше 10 минут, в прошлом или дальше недели —
// не срок окончания, тогда остаётся значение по умолчанию.
func credentialsExpiry(user string, now time.Time) (time.Time, bool) {
	def := now.Add(credentialLifetime - cacheSafetyMargin)
	i := strings.IndexByte(user, ':')
	if i <= 0 || i > 13 {
		return def, false
	}
	ts, err := strconv.ParseInt(user[:i], 10, 64)
	if err != nil || ts <= 0 {
		return def, false
	}
	if ts > 100_000_000_000 { // миллисекунды
		ts /= 1000
	}
	end := time.Unix(ts, 0)
	if end.Before(now.Add(credentialLifetime)) || end.After(now.Add(7*24*time.Hour)) {
		return def, false
	}
	return end.Add(-cacheSafetyMargin), true
}

// ─── Serialized (throttled) fetcher ───

var (
	vkRequestMu           sync.Mutex
	globalLastVkFetchTime time.Time
)

func fetchVkCredsSerialized(ctx context.Context, link string, streamID int) (string, string, []string, error) {
	vkRequestMu.Lock()
	defer vkRequestMu.Unlock()

	// Запросы кредов к VK идут строго по одному (мьютекс выше) с короткой
	// паузой между ними. Раньше пауза была 3-6 с, и каждая следующая группа
	// из 9 потоков ждала её целиком — на 18-36 потоках это главная задержка
	// набора. csqtt держит 0,1 с при тех же VK-лимитах; берём с запасом.
	minInterval := 600*time.Millisecond + time.Duration(rand.Intn(400))*time.Millisecond
	elapsed := time.Since(globalLastVkFetchTime)

	if !globalLastVkFetchTime.IsZero() && elapsed < minInterval {
		wait := minInterval - elapsed
		log.Printf("[STREAM %d] [VK Auth] Throttling: waiting %v to prevent rate limit...", streamID, wait.Truncate(time.Millisecond))
		select {
		case <-ctx.Done():
			return "", "", nil, ctx.Err()
		case <-time.After(wait):
		}
	}

	defer func() {
		globalLastVkFetchTime = time.Now()
	}()

	return fetchAccountVkCreds(ctx, link, streamID)
}

// ─── GetCreds returns TURN credentials for a given stream ───

func GetCreds(ctx context.Context, link string, streamID int) (string, string, []string, error) {
	return getVkCredsCached(ctx, link, streamID)
}

// ─── DNS dialer setup ───

func goDNSServersForPreset(preset string) []string {
	switch strings.ToLower(strings.TrimSpace(preset)) {
	case "cloudflare":
		return []string{"1.1.1.1:53", "1.0.0.1:53"}
	case "google":
		return []string{"8.8.8.8:53", "8.8.4.4:53"}
	default:
		return []string{"77.88.8.8:53", "77.88.8.1:53"}
	}
}

func isLoopbackDNSAddress(address string) bool {
	host, _, err := net.SplitHostPort(address)
	if err != nil {
		host = address
	}
	host = strings.Trim(host, "[]")
	return host == "127.0.0.1" || host == "::1" || host == "localhost" || host == "0.0.0.0"
}

func goDNSServersForArg(arg string) []string {
	arg = strings.TrimSpace(arg)
	if strings.HasPrefix(arg, "custom:") {
		raw := strings.TrimPrefix(arg, "custom:")
		var out []string
		for _, part := range strings.Split(raw, ",") {
			part = strings.TrimSpace(part)
			if part == "" {
				continue
			}
			if !strings.Contains(part, ":") {
				part += ":53"
			}
			out = append(out, part)
		}
		if len(out) > 0 {
			return out
		}
		return goDNSServersForPreset("yandex")
	}
	return goDNSServersForPreset(arg)
}

func goDNSLabel(arg string) string {
	arg = strings.TrimSpace(arg)
	if strings.HasPrefix(arg, "custom:") {
		return "Свой DNS"
	}
	if strings.HasPrefix(arg, "doh:") {
		return "Свой DoH"
	}
	switch strings.ToLower(arg) {
	case "cloudflare":
		return "Cloudflare"
	case "google":
		return "Google DNS"
	case "doh-cloudflare":
		return "Cloudflare DoH"
	case "doh-google":
		return "Google DoH"
	case "doh-yandex":
		return "Яндекс DoH"
	default:
		return "Яндекс DNS"
	}
}

func formatGoDNSServers(servers []string) string {
	parts := make([]string, 0, len(servers))
	for _, s := range servers {
		host, port, err := net.SplitHostPort(s)
		if err != nil {
			parts = append(parts, s)
			continue
		}
		if port == "53" {
			parts = append(parts, host)
		} else {
			parts = append(parts, s)
		}
	}
	return strings.Join(parts, ", ")
}

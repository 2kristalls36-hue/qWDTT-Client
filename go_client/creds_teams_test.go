package main

import (
	"context"
	"encoding/json"
	"errors"
	"fmt"
	neturl "net/url"
	"os"
	"path/filepath"
	"strconv"
	"strings"
	"sync"
	"sync/atomic"
	"testing"
	"time"
)

// fakeTeams answers like the live service and checks that each step's token
// reaches the next one.
func fakeTeams(t *testing.T, serverNow time.Time, lastReply string) teamsPost {
	return func(_ context.Context, url, _, body string, headers map[string]string) (map[string]interface{}, string, error) {
		form, _ := neturl.ParseQuery(body)
		want := func(got, expected string) {
			t.Helper()
			if got != expected {
				t.Errorf("%s: got %q, want %q", url, got, expected)
			}
		}
		var reply string
		switch {
		case strings.HasSuffix(url, "/auth/guest"):
			reply = `{"status":{"code":20000},"results":{"sn":"x@guest","token":"G"}}`
		case strings.HasSuffix(url, "/startSession"):
			want(form.Get("a"), "G")
			want(form.Get("userSn"), "x@guest")
			reply = `{"response":{"statusCode":200,"data":{"aimsid":"AIM"}}}`
		case strings.HasSuffix(url, "/getAuthToken"):
			want(headers["X-Teams-Aimsid"], "AIM")
			reply = `{"results":{"token":"AUTH"}}`
		case form.Get("method") == "auth.anonymLogin":
			var data map[string]interface{}
			_ = json.Unmarshal([]byte(form.Get("session_data")), &data)
			if data["auth_token"] != "AUTH" {
				t.Errorf("auth_token = %v", data["auth_token"])
			}
			reply = `{"session_key":"SK"}`
		case form.Get("method") == "vchat.startConversation":
			want(form.Get("session_key"), "SK")
			want(form.Get("anonymToken"), "AUTH")
			reply = lastReply
		default:
			t.Errorf("unexpected request %s", url)
			return nil, "", errors.New("unexpected request")
		}
		var out map[string]interface{}
		if err := json.Unmarshal([]byte(reply), &out); err != nil {
			t.Error(err)
			return nil, "", err
		}
		return out, serverNow.UTC().Format("Mon, 02 Jan 2006 15:04:05 GMT"), nil
	}
}

func TestMintTeamsCredentials(t *testing.T) {
	serverNow := time.Date(2030, 1, 1, 12, 0, 0, 0, time.UTC)
	// The device clock is a day behind: the lifetime left must not change.
	deviceNow := serverNow.Add(-24 * time.Hour)
	reply := `{"turn_server":{"urls":["turn:192.0.2.1:19302","turn:192.0.2.2:19302?transport=udp"],` +
		`"username":"` + "1893528000" + `:u","credential":"p"}}` // serverNow + 8h

	creds, err := mintTeamsCredentials(context.Background(), fakeTeams(t, serverNow, reply), func() time.Time { return deviceNow })
	if err != nil {
		t.Fatal(err)
	}
	if got := strings.Join(creds.ServerAddrs, " "); got != "192.0.2.1:19302 192.0.2.2:19302" {
		t.Errorf("addresses = %q", got)
	}
	if got := creds.ExpiresAt.Sub(deviceNow); got != 8*time.Hour-teamsExpiryMargin {
		t.Errorf("lifetime = %v", got)
	}
	if !creds.MintedAt.Equal(deviceNow) {
		t.Errorf("minted at %v, want %v", creds.MintedAt, deviceNow)
	}
}

func TestMintTeamsErrorHidesTokens(t *testing.T) {
	post := fakeTeams(t, time.Now(), `{"error_code":4,"error_msg":"Rate limit","secret_token":"LEAK"}`)
	_, err := mintTeamsCredentials(context.Background(), post, time.Now)
	if err == nil || !strings.Contains(err.Error(), "Rate limit") || strings.Contains(err.Error(), "LEAK") {
		t.Fatalf("err = %v", err)
	}
}

func TestTeamsAuthModeSurvivesNormalization(t *testing.T) {
	previous := getVkAuthMode()
	defer setVkAuthMode(previous)
	for in, want := range map[string]string{"Teams": "teams", "anonymous": "teams", "account": "account", "": "teams"} {
		if got := setVkAuthMode(in); got != want {
			t.Errorf("setVkAuthMode(%q) = %q, want %q", in, got, want)
		}
	}
}

// withFakeTeams puts the engine in the VK Teams mode with a fake network and
// resets the limits between tests. Returns the number of registrations made.
func withFakeTeams(t *testing.T, post teamsPost) *int {
	t.Helper()
	resetCredentialCaches(t)
	mints := 0
	previousPost, previousDelay, previousMode := teamsNewPost, teamsRetryDelay, getVkAuthMode()
	reset := func() {
		teamsLastFetch, teamsLockedUntil, teamsRecent = time.Time{}, time.Time{}, nil
		teamsMinted.Store(false)
	}
	reset()
	setVkAuthMode(vkAuthModeTeams)
	teamsRetryDelay = time.Millisecond
	teamsNewPost = func() (teamsPost, error) { mints++; return post, nil }
	t.Cleanup(func() {
		teamsNewPost, teamsRetryDelay = previousPost, previousDelay
		setVkAuthMode(previousMode)
		reset()
	})
	return &mints
}

func goodTurnReply() string {
	return `{"turn_server":{"urls":["turn:192.0.2.1:19302"],"username":"` +
		strconv.FormatInt(time.Now().Add(8*time.Hour).Unix(), 10) + `:u","credential":"p"}}`
}

// Each group gets its own guest and call; a new process on the same network takes
// them from the store for up to two hours, another network or the account mode does not.
func TestTeamsCredsReusedAcrossRestarts(t *testing.T) {
	// The directory first: its removal then runs after the background saves end.
	path := filepath.Join(t.TempDir(), "vk_turn_cache.json")
	mints := withFakeTeams(t, fakeTeams(t, time.Now(), goodTurnReply()))
	now := time.Now()
	get := func(streamID int) {
		t.Helper()
		if _, _, _, err := getVkCredsCached(context.Background(), teamsLinkPlaceholder, streamID); err != nil {
			t.Fatal(err)
		}
	}

	setupCredsStore(path, "net-A", now)
	get(100)
	get(105) // the same group: the same call
	get(200) // group 2: a call of its own
	if *mints != 2 {
		t.Fatalf("registrations = %d, want 2", *mints)
	}
	persistPending.Wait()

	// A restart on the same network: both groups come from the store.
	resetCredentialCaches(t)
	if n := setupCredsStore(path, "net-A", now); n != 2 {
		t.Fatalf("loaded %d, want 2", n)
	}
	get(100)
	get(200)
	if *mints != 2 {
		t.Fatalf("registrations after a restart = %d, want 2", *mints)
	}

	// Older than two hours, another network, the account mode: nothing is reused.
	resetCredentialCaches(t)
	if n := setupCredsStore(path, "net-A", now.Add(teamsReuseMaxAge+time.Minute)); n != 0 {
		t.Fatalf("loaded %d credentials older than %v", n, teamsReuseMaxAge)
	}
	if n := setupCredsStore(path, "net-B", now); n != 0 {
		t.Fatalf("loaded %d on another network", n)
	}
	setVkAuthMode("account")
	if n := setupCredsStore(path, "net-A", now); n != 0 {
		t.Fatalf("loaded %d VK Teams credentials in the account mode", n)
	}
	setVkAuthMode(vkAuthModeTeams)

	info, err := os.Stat(path)
	if err != nil || info.Mode().Perm() != 0o600 {
		t.Errorf("store file mode: %v %v", info, err)
	}
}

func TestTeamsRetriesTransientErrors(t *testing.T) {
	good := fakeTeams(t, time.Now(), goodTurnReply())
	failures := 2
	withFakeTeams(t, func(ctx context.Context, url, ct, body string, h map[string]string) (map[string]interface{}, string, error) {
		if failures > 0 {
			failures--
			return nil, "", errors.New("connection reset")
		}
		return good(ctx, url, ct, body, h)
	})
	if _, err := fetchTeamsCredentials(context.Background(), teamsLinkPlaceholder, 100); err != nil {
		t.Fatal(err)
	}
}

func TestTeamsStopsOnRateLimitAndBudget(t *testing.T) {
	mints := withFakeTeams(t, fakeTeams(t, time.Now(), `{"error_code":4,"error_msg":"Rate limit"}`))
	for i := 0; i < 3; i++ {
		if _, err := fetchTeamsCredentials(context.Background(), teamsLinkPlaceholder, 100); err == nil {
			t.Fatal("want error")
		}
	}
	if *mints != 1 {
		t.Fatalf("registrations during the lockout = %d, want 1", *mints)
	}

	teamsLockedUntil, teamsRecent = time.Time{}, nil
	for i := 0; i < teamsBudget; i++ {
		teamsRecent = append(teamsRecent, time.Now())
	}
	if err := teamsWait(context.Background(), 1); err == nil {
		t.Fatal("budget not enforced")
	}
}

func TestTeamsWorkerPlan(t *testing.T) {
	for _, c := range []struct{ requested, perCall, total, group int }{
		{8, 8, 8, 8},     // Стабильный: one call
		{16, 8, 16, 8},   // Сбалансированный: two
		{24, 8, 24, 8},   // Максимальный: three
		{0, 0, 1, 8},     // nothing asked: one stream, the default group
		{500, 8, 48, 8},  // no more than teamsMaxCalls calls
		{30, 12, 30, 10}, // the per-call count stays within the relay quota
	} {
		total, group := teamsWorkerPlan(c.requested, c.perCall)
		if total != c.total || group != c.group {
			t.Errorf("teamsWorkerPlan(%d, %d) = %d, %d; want %d, %d", c.requested, c.perCall, total, group, c.total, c.group)
		}
	}
}

func TestRefreshUsesSourceExpiry(t *testing.T) {
	var cache StreamCredentialsCache
	var calls atomic.Int32
	source := func(context.Context, string, int) (TurnCredentials, error) {
		n := calls.Add(1)
		return TurnCredentials{Username: fmt.Sprint(n), Password: "local", ServerAddrs: []string{"127.0.0.1:3478"}, ExpiresAt: time.Now().Add(time.Hour)}, nil
	}
	read := func(want string) {
		t.Helper()
		user, _, _, err := cache.getOrRefresh(context.Background(), "local", 0, source)
		if err != nil || user != want {
			t.Errorf("user=%q err=%v, want %q", user, err, want)
		}
	}
	read("1")
	cache.mutex.Lock()
	cache.creds.ExpiresAt = time.Now().Add(-time.Second)
	cache.mutex.Unlock()
	var wg sync.WaitGroup
	for i := 0; i < 8; i++ {
		wg.Add(1)
		go func() { defer wg.Done(); read("2") }()
	}
	wg.Wait()
	if calls.Load() != 2 {
		t.Fatalf("source calls=%d", calls.Load())
	}
}

func TestRejectExpiredSourceCredentials(t *testing.T) {
	var cache StreamCredentialsCache
	_, _, _, err := cache.getOrRefresh(context.Background(), "local", 0, func(context.Context, string, int) (TurnCredentials, error) {
		return TurnCredentials{Username: "expired", Password: "local", ServerAddrs: []string{"localhost"}, ExpiresAt: time.Now().Add(-time.Minute)}, nil
	})
	if err == nil || cache.creds.Username != "" {
		t.Fatal("expired credentials accepted")
	}
}

// Live check: TEAMS_LIVE=1 go test -run TeamsLive -v
// Registers one guest and creates one call.
func TestTeamsLive(t *testing.T) {
	if os.Getenv("TEAMS_LIVE") != "1" {
		t.Skip("needs TEAMS_LIVE=1")
	}
	creds, err := fetchTeamsCredentials(context.Background(), teamsLinkPlaceholder, 100)
	if err != nil {
		t.Fatal(err)
	}
	t.Logf("TURN %v, expires in %v", creds.ServerAddrs, time.Until(creds.ExpiresAt))
}

package main

import (
	"context"
	"crypto/tls"
	"net"
	"strings"
	"sync"
	"testing"
	"time"

	"github.com/pion/dtls/v3"
	"github.com/pion/dtls/v3/pkg/crypto/selfsign"
)

// startFakeRawPort — порт RAW сервера: на чужой пароль отвечает отказом.
func startFakeRawPort(t *testing.T, key []byte) int {
	t.Helper()
	pc, err := net.ListenPacket("udp4", "127.0.0.1:0")
	if err != nil {
		t.Fatal(err)
	}
	t.Cleanup(func() { pc.Close() })
	w := &wrappedConn{PacketConn: pc, key: key}
	go func() {
		buf := make([]byte, 2048)
		for {
			n, from, err := w.ReadFrom(buf)
			if err != nil {
				return
			}
			first := string(buf[:n])
			if !strings.HasPrefix(first, "GETCONF_RAW:") || strings.HasSuffix(first, "|good") {
				continue
			}
			_, _ = w.WriteTo([]byte("DENIED:wrong_password"), from)
		}
	}()
	return pc.LocalAddr().(*net.UDPAddr).Port
}

// wrappedConn — сторона сервера: кадры RTP с ключом пароля.
type wrappedConn struct {
	net.PacketConn
	key   []byte
	mu    sync.Mutex
	cfg   *ObfsConfig
	state *ObfsState // один на соединение: повторы номеров клиент отбрасывает
}

func (w *wrappedConn) ReadFrom(p []byte) (int, net.Addr, error) {
	buf := make([]byte, 2048)
	for {
		n, from, err := w.PacketConn.ReadFrom(buf)
		if err != nil {
			return 0, from, err
		}
		if m, err := obfsUnwrapPacket(w.key, buf[:n], p); err == nil {
			return m, from, nil
		}
	}
}

func (w *wrappedConn) WriteTo(p []byte, to net.Addr) (int, error) {
	w.mu.Lock()
	defer w.mu.Unlock()
	if w.state == nil {
		w.cfg, _ = NewObfsConfig("audio")
		w.state, _ = NewObfsState()
	}
	wire, err := obfsWrapPacket(w.key, p, w.cfg, w.state)
	if err != nil {
		return 0, err
	}
	_, err = w.PacketConn.WriteTo(wire, to)
	return len(p), err
}

// startOldServer — основной порт сервера до 1.4.5: пробы отбрасывает, но рукопожатие проходит.
func startOldServer(t *testing.T, key []byte) int {
	t.Helper()
	pc, err := net.ListenPacket("udp4", "127.0.0.1:0")
	if err != nil {
		t.Fatal(err)
	}
	t.Cleanup(func() { pc.Close() })
	w := &handshakeOnly{wrappedConn: &wrappedConn{PacketConn: pc, key: key}}
	go func() {
		cert, err := selfsign.GenerateSelfSigned()
		if err != nil {
			return
		}
		buf := make([]byte, 2048)
		n, from, err := w.ReadFrom(buf) // первый кадр рукопожатия; клиент повторит его сам
		if err != nil || n == 0 {
			return
		}
		c, err := dtls.Server(w, from, &dtls.Config{
			Certificates:          []tls.Certificate{cert},
			ExtendedMasterSecret:  dtls.RequireExtendedMasterSecret,
			CipherSuites:          []dtls.CipherSuiteID{dtls.TLS_ECDHE_ECDSA_WITH_AES_128_GCM_SHA256},
			ConnectionIDGenerator: dtls.RandomCIDGenerator(8),
		})
		if err != nil {
			return
		}
		defer c.Close()
		ctx, cancel := context.WithTimeout(context.Background(), 10*time.Second)
		defer cancel()
		_ = c.HandshakeContext(ctx)
	}()
	return pc.LocalAddr().(*net.UDPAddr).Port
}

type handshakeOnly struct{ *wrappedConn }

func (h *handshakeOnly) ReadFrom(p []byte) (int, net.Addr, error) {
	for {
		n, from, err := h.wrappedConn.ReadFrom(p)
		if err != nil || !strings.HasPrefix(string(p[:n]), diagRequestMagic) {
			return n, from, err
		}
	}
}

// silentPort слушает и молчит; closedPort никто не слушает.
func silentPort(t *testing.T) int {
	t.Helper()
	pc, err := net.ListenPacket("udp4", "127.0.0.1:0")
	if err != nil {
		t.Fatal(err)
	}
	t.Cleanup(func() { pc.Close() })
	return pc.LocalAddr().(*net.UDPAddr).Port
}

func closedPort(t *testing.T) int {
	t.Helper()
	pc, err := net.ListenPacket("udp4", "127.0.0.1:0")
	if err != nil {
		t.Fatal(err)
	}
	defer pc.Close()
	return pc.LocalAddr().(*net.UDPAddr).Port
}

func TestRawSupport(t *testing.T) {
	pass, diag := testKeys(t, "good")
	withPorts := func(raw int, keys map[string][]byte) int {
		ports := map[string]int{"dtls": 56000}
		if raw > 0 {
			ports["raw"] = raw
		}
		return startFakeDiagServer(t, "127.0.0.1", keys, "ok", func(s *fakeDiagServer) { s.ports = ports }).port()
	}
	byPass := map[string][]byte{"pass": pass}
	hidden := silentPort(t)
	cases := []struct {
		name      string
		main, raw int
		diagKey   []byte
		want      rawSupport
		atMost    time.Duration
	}{
		{"порт RAW отвечает", silentPort(t), startFakeRawPort(t, pass), nil, rawAccepted, time.Second},
		{"RAW выключен", withPorts(0, byPass), silentPort(t), nil, rawRefused, time.Second},
		{"RAW выключен, пароль неизвестен", withPorts(0, map[string][]byte{"diag": diag}), silentPort(t), diag, rawRefused, time.Second},
		{"RAW включён, но порт закрыт снаружи", withPorts(hidden, byPass), hidden, nil, rawRefused, 0},
		{"старый сервер без RAW", startOldServer(t, pass), silentPort(t), nil, rawRefused, 0},
		{"старый сервер с RAW", startOldServer(t, pass), startFakeRawPort(t, pass), nil, rawAccepted, time.Second},
		{"порт RAW никто не слушает", silentPort(t), closedPort(t), nil, rawRefused, 0},
		{"сервер выключен", closedPort(t), closedPort(t), nil, rawUnknown, 0},
		{"сеть молчит", silentPort(t), silentPort(t), nil, rawUnknown, 0},
		{"список портов не передан", startFakeDiagServer(t, "127.0.0.1", byPass, "ok").port(), startFakeRawPort(t, pass), nil, rawAccepted, time.Second},
	}
	for _, c := range cases {
		t.Run(c.name, func(t *testing.T) {
			t.Parallel()
			cfg := newDiagBench(t, nil, c.main, "good", c.diagKey, map[string]int{"dtls": c.main, "raw": c.raw})
			cfg.TP.WrapKey = pass
			start := time.Now()
			got, why := checkRawSupport(context.Background(), cfg)
			took := time.Since(start)
			if got != c.want {
				t.Fatalf("%s (%s), ожидалось %s", got, why, c.want)
			}
			if (c.atMost > 0 && took > c.atMost) || took > rawCheckWindow+time.Second {
				t.Fatalf("%v", took)
			}
		})
	}
}

// Неверный пароль: сервер молчит на всё, и о RAW ничего не известно.
func TestRawSupportWithAForeignPassword(t *testing.T) {
	pass, _ := testKeys(t, "good")
	typo, _ := testKeys(t, "typo")
	mainPort := startFakeDiagServer(t, "127.0.0.1", map[string][]byte{"pass": pass}, "ok").port()
	raw := startFakeRawPort(t, pass)
	cfg := newDiagBench(t, nil, mainPort, "typo", nil, map[string]int{"dtls": mainPort, "raw": raw})
	cfg.TP.WrapKey = typo
	if got, why := checkRawSupport(context.Background(), cfg); got != rawUnknown {
		t.Fatalf("%s (%s)", got, why)
	}
}

// То же самое при подключении, через VK: сервер работает, RAW на нём нет.
func TestDiagnoseRawOff(t *testing.T) {
	pass, _ := testKeys(t, "good")
	raw := silentPort(t)
	turnAddr := startTestTURN(t)
	diagnose := func(mainPort int) diagVerdict {
		cfg := newDiagBench(t, []string{turnAddr}, raw, "good", nil, map[string]int{"dtls": mainPort, "raw": raw})
		cfg.Listener = "raw"
		cfg.TP.WrapKey = pass
		return diagnoseQuiet(t, cfg)
	}
	listing := func(ports map[string]int) int {
		return startFakeDiagServer(t, "127.0.0.1", map[string][]byte{"pass": pass}, "ok", func(s *fakeDiagServer) { s.ports = ports }).port()
	}
	if v := diagnose(listing(map[string]int{"dtls": 56000})); v.Code != "raw_off" {
		t.Fatalf("новый сервер: %+v", v)
	}
	if v := diagnose(listing(map[string]int{"dtls": 56000, "raw": raw})); v.Code != "port_closed" {
		t.Fatalf("RAW включён, порт молчит: %+v", v)
	}
	if v := diagnose(startOldServer(t, pass)); v.Code != "raw_off" {
		t.Fatalf("старый сервер: %+v", v)
	}
}

package main

import (
	"context"
	"crypto/rand"
	"encoding/hex"
	"errors"
	"net"
	"strings"
	"syscall"
	"time"
)

// Принимает ли сервер подключения RAW: приложение спрашивает это до добавления
// профиля, напрямую, без VK и туннеля. RAW на сервере включается отдельно
// (-listen-raw), и без него профиль подключиться не может.
//
// Порт RAW любой версии на GETCONF_RAW с чужим паролем отвечает отказом и ничего
// у себя не меняет: ответ — порт работает. Молчание само по себе ничего не
// значит (сеть, другой пароль), поэтому рядом спрашиваем основной порт:
// с 1.4.5 он на пробу (netdiag.go) перечисляет открытые порты, а более старый
// сервер выдаёт себя обычным рукопожатием.

type rawSupport string

const (
	rawAccepted rawSupport = "yes"
	rawRefused  rawSupport = "no"
	rawUnknown  rawSupport = "unknown"
)

var (
	// rawCheckSends — когда повторять вопрос; rawCheckSilence — когда перестать ждать.
	rawCheckSends   = []time.Duration{0, 500 * time.Millisecond, 1200 * time.Millisecond, 2200 * time.Millisecond}
	rawCheckSilence = 3500 * time.Millisecond
	// rawCheckHandshakeAfter — сколько ждать ответа на пробу, прежде чем
	// предположить старый сервер и начать рукопожатие.
	rawCheckHandshakeAfter = 1200 * time.Millisecond
	rawCheckWindow         = 5 * time.Second
)

// portAnswer — чем кончился вопрос одному порту.
type portAnswer struct {
	reply  *diagReply // основной порт с 1.4.5
	ok     bool       // порт ответил
	closed bool       // система сервера сообщила, что порт никто не слушает
}

// askPort задаёт вопрос с повторами; каждый повтор — новый кадр, и ask
// вызывается заново: пробу с прежним nonce сервер отбросит.
func askPort(ctx context.Context, dst *net.UDPAddr, key []byte, ask func() []byte, accept func(plain []byte, a *portAnswer)) portAnswer {
	var a portAnswer
	// Соединённый сокет: только он узнаёт об ICMP «порт недоступен».
	conn, err := net.DialUDP("udp", nil, dst)
	if err != nil {
		return a
	}
	defer conn.Close()
	defer context.AfterFunc(ctx, func() { _ = conn.SetReadDeadline(time.Now()) })()
	cfg, err := NewObfsConfig("audio")
	if err != nil {
		return a
	}
	state, err := NewObfsState()
	if err != nil {
		return a
	}
	buf, plain := make([]byte, 2048), make([]byte, 2048)
	start := time.Now()
	for i := range rawCheckSends {
		until := rawCheckSilence
		if i+1 < len(rawCheckSends) {
			until = rawCheckSends[i+1]
		}
		if wire, err := obfsWrapPacket(key, ask(), cfg, state); err == nil {
			if _, err := conn.Write(wire); errors.Is(err, syscall.ECONNREFUSED) {
				a.closed = true // отказ на прошлый кадр; этот не ушёл
				_, _ = conn.Write(wire)
			}
		}
		_ = conn.SetReadDeadline(start.Add(until))
		for {
			if ctx.Err() != nil {
				return a
			}
			n, err := conn.Read(buf)
			if errors.Is(err, syscall.ECONNREFUSED) {
				a.closed = true
				continue
			}
			var ne net.Error
			if errors.As(err, &ne) && ne.Timeout() {
				break
			}
			if err != nil {
				return a
			}
			if !obfsIsRTPPacket(buf[:n]) {
				continue
			}
			if m, err := obfsUnwrapPacket(key, buf[:n], plain); err == nil {
				if accept(plain[:m], &a); a.ok {
					a.closed = false
					return a
				}
			}
		}
	}
	return a
}

// askRawPort: слушает ли кто-то порт RAW.
func askRawPort(ctx context.Context, dst *net.UDPAddr, key []byte) portAnswer {
	var other [16]byte
	_, _ = rand.Read(other[:])
	question := []byte("GETCONF_RAW:check|" + hex.EncodeToString(other[:]))
	return askPort(ctx, dst, key, func() []byte { return question }, func(plain []byte, a *portAnswer) {
		a.ok = strings.HasPrefix(string(plain), "DENIED:")
	})
}

// askMainPort: проба с перечнем портов в ответе, ключом key.
func askMainPort(ctx context.Context, dst *net.UDPAddr, key []byte, passID string) portAnswer {
	asked := map[string]bool{}
	return askPort(ctx, dst, key, func() []byte {
		nonce := newDiagNonce()
		asked[nonce] = true
		return buildDiagRequest(nonce, passID, "", 0, 0)
	}, func(plain []byte, a *portAnswer) {
		if r, ok := parseDiagReply(plain); ok && asked[r.Nonce] {
			a.reply, a.ok = r, true
		}
	})
}

// checkRawSupport — ответ и чем он обоснован (для журнала, без адресов).
func checkRawSupport(ctx context.Context, cfg *diagConfig) (rawSupport, string) {
	keys, err := cfg.keys()
	if err != nil {
		return rawUnknown, "нет пароля"
	}
	ctx, cancel := context.WithTimeout(ctx, rawCheckWindow)
	defer cancel()
	addr := func(port int) *net.UDPAddr { return &net.UDPAddr{IP: cfg.Peer.IP, Port: port, Zone: cfg.Peer.Zone} }
	mainAddr, rawAddr := addr(cfg.Ports["dtls"]), addr(cfg.Ports["raw"])

	rawCh := make(chan portAnswer, 1)
	go func() { rawCh <- askRawPort(ctx, rawAddr, cfg.TP.WrapKey) }()
	mainCh := make(chan portAnswer, len(keys))
	for _, k := range keys {
		go func() { mainCh <- askMainPort(ctx, mainAddr, k.key, wrapKeyID(cfg.Password)) }()
	}
	handshakeCh := make(chan bool, 1)
	answered := make(chan struct{})
	go func() {
		select {
		case <-time.After(rawCheckHandshakeAfter):
			handshakeCh <- directHandshake(ctx, cfg.TP, mainAddr) == nil
		case <-answered: // сервер понимает пробы: рукопожатие не нужно
			handshakeCh <- false
		case <-ctx.Done():
			handshakeCh <- false
		}
	}()

	var raw, server portAnswer
	alive := false
	for left := 2 + len(keys); left > 0; left-- {
		select {
		case raw = <-rawCh:
			if raw.ok {
				return rawAccepted, "порт RAW ответил"
			}
		case m := <-mainCh:
			switch {
			case m.ok && len(m.reply.Ports) > 0 && m.reply.Ports["raw"] == 0:
				return rawRefused, "RAW на сервере выключен"
			case m.ok && !alive:
				alive = true
				close(answered)
			}
			server.closed = server.closed || m.closed
		case ok := <-handshakeCh:
			alive = alive || ok
		}
	}
	switch {
	case alive:
		return rawRefused, "сервер отвечает, порт RAW молчит"
	case raw.closed && !server.closed:
		return rawRefused, "порт RAW закрыт"
	case raw.closed:
		return rawUnknown, "порты сервера закрыты"
	}
	return rawUnknown, "нет ответа"
}

// directHandshake — обычное DTLS-рукопожатие с основным портом, мимо VK.
func directHandshake(ctx context.Context, tp *TurnParams, dst *net.UDPAddr) error {
	conn, err := net.ListenUDP("udp", nil)
	if err != nil {
		return err
	}
	defer conn.Close()
	return dtlsHandshake(ctx, tp, conn, dst)
}

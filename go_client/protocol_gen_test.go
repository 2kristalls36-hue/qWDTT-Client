package main

import (
	"net"
	"net/url"
	"strings"
	"testing"
	"unicode/utf8"
)

func TestHelloFields(t *testing.T) {
	if got := helloFields("dev", "pw", 0); got != "dev|pw" {
		t.Errorf("without a generation: %q", got)
	}
	if got := helloFields("dev", "pw", 1732500000000); got != "dev|pw|gen=1732500000000" {
		t.Errorf("with a generation: %q", got)
	}
}

func TestSendAuthCarriesGeneration(t *testing.T) {
	for _, c := range []struct {
		gen  int64
		want string
	}{
		{0, "AUTH:dev|pw"},
		{77, "AUTH:dev|pw|gen=77"},
	} {
		a, b := net.Pipe()
		go func() { _ = SendAuth(a, "dev", "pw", c.gen) }()
		buf := make([]byte, 64)
		n, err := b.Read(buf)
		_ = a.Close()
		_ = b.Close()
		if err != nil || string(buf[:n]) != c.want {
			t.Errorf("SendAuth gen=%d sent %q (%v), want %q", c.gen, buf[:n], err, c.want)
		}
	}
}

func TestModelField(t *testing.T) {
	for _, c := range []struct{ model, want string }{
		{"", ""},
		{"  \n", ""},
		{"\xff\xfe", ""},
		{"OnePlus CPH2747", "|m=OnePlus+CPH2747"},
		{"A|m=B\nC", "|m=A%7Cm%3DB%0AC"},
		{"Яндекс 1", "|m=%D0%AF%D0%BD%D0%B4%D0%B5%D0%BA%D1%81+1"},
	} {
		if got := modelField(c.model); got != c.want {
			t.Errorf("%q: %q, want %q", c.model, got, c.want)
		}
	}
	if got := modelField(strings.Repeat("a", 200)); got != "|m="+strings.Repeat("a", 64) {
		t.Errorf("64 letters at most: %q", got)
	}
	// Six bytes a letter, twelve an emoji: the cut falls between characters.
	for _, long := range []string{strings.Repeat("Ж", 100), "a" + strings.Repeat("Ж", 100), strings.Repeat("📱", 50), strings.Repeat("| ", 60)} {
		field := strings.TrimPrefix(modelField(long), "|m=")
		back, err := url.QueryUnescape(field)
		if err != nil || !utf8.ValidString(back) || !strings.HasPrefix(long, back) {
			t.Errorf("cut inside a character: %q (%v)", field, err)
		}
		if len(field) > 120 || len(field) < 60 {
			t.Errorf("%d bytes: %q", len(field), field)
		}
		if strings.ContainsAny(field, "| \n") {
			t.Errorf("breaks the fields: %q", field)
		}
	}
}

// The model is the last field of both requests for a configuration; AUTH never has it.
func TestRequestsCarryTheModel(t *testing.T) {
	sent := func(ask func(net.Conn)) string {
		a, b := net.Pipe()
		defer a.Close()
		defer b.Close()
		go ask(a)
		buf := make([]byte, 512)
		n, err := b.Read(buf)
		if err != nil {
			t.Fatal(err)
		}
		return string(buf[:n])
	}
	for _, c := range []struct{ model, field string }{{"", ""}, {"OnePlus CPH2747", "|m=OnePlus+CPH2747"}} {
		raw := sent(func(conn net.Conn) { _, _, _, _ = RequestRawConfig(conn, "dev", "pw", 77, c.model) })
		if raw != "GETCONF_RAW:dev|pw|gen=77"+c.field {
			t.Errorf("RAW: %q", raw)
		}
		wg := sent(func(conn net.Conn) { _, _ = RequestConfig(conn, "9000", "dev", "pw", c.model) })
		if wg != "GETCONF:9000|dev|pw"+c.field {
			t.Errorf("WireGuard: %q", wg)
		}
	}
	deviceModel = "OnePlus CPH2747"
	defer func() { deviceModel = "" }()
	if auth := sent(func(conn net.Conn) { _ = SendAuth(conn, "dev", "pw", 77) }); auth != "AUTH:dev|pw|gen=77" {
		t.Errorf("AUTH: %q", auth)
	}
}

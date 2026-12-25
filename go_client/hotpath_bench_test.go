package main

import (
	"bytes"
	"net"
	"testing"
	"time"
)

// loopRelay — relay, который отдаёт один и тот же пакет и принимает любые.
type loopRelay struct {
	wire []byte
	last []byte
}

func (r *loopRelay) ReadFrom(b []byte) (int, net.Addr, error) { return copy(b, r.wire), nil, nil }
func (r *loopRelay) WriteTo(b []byte, _ net.Addr) (int, error) {
	r.last = append(r.last[:0], b...)
	return len(b), nil
}
func (r *loopRelay) Close() error                     { return nil }
func (r *loopRelay) LocalAddr() net.Addr              { return &net.UDPAddr{} }
func (r *loopRelay) SetDeadline(time.Time) error      { return nil }
func (r *loopRelay) SetReadDeadline(time.Time) error  { return nil }
func (r *loopRelay) SetWriteDeadline(time.Time) error { return nil }

func newBenchConn(tb testing.TB) (*obfsDirectConn, *loopRelay) {
	key := bytes.Repeat([]byte{7}, wrapKeyLen)
	st, err := NewObfsState()
	if err != nil {
		tb.Fatal(err)
	}
	st.EnableExtension()
	relay := &loopRelay{}
	return &obfsDirectConn{
		relay: relay, peer: &net.UDPAddr{}, wrapKey: key,
		cfg: &ObfsConfig{SSRC: 1234, PayloadType: 111, PaddingMax: 16}, writeState: st,
	}, relay
}

func BenchmarkDirectWrite(b *testing.B) {
	c, _ := newBenchConn(b)
	pkt := make([]byte, 1280)
	b.SetBytes(int64(len(pkt)))
	b.ReportAllocs()
	for b.Loop() {
		if _, err := c.Write(pkt); err != nil {
			b.Fatal(err)
		}
	}
}

func BenchmarkUnwrap(b *testing.B) {
	c, relay := newBenchConn(b)
	if _, err := c.Write(make([]byte, 1280)); err != nil {
		b.Fatal(err)
	}
	dst := make([]byte, 2000)
	b.SetBytes(1280)
	b.ReportAllocs()
	for b.Loop() {
		if _, err := obfsUnwrapPacket(c.wrapKey, relay.last, dst); err != nil {
			b.Fatal(err)
		}
	}
}

func BenchmarkPktBuf(b *testing.B) {
	b.ReportAllocs()
	for b.Loop() {
		putPktBuf(getPktBuf(1280))
	}
}

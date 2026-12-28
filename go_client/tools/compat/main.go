// Command compat helps tools/check_compat.sh: a TURN server on the loopback, and the hand that
// gives the engine an interface as Android does (RAW) or a WireGuard client over its local port
// (the mode the servers before 1.4 have only) and sends pings through the tunnel. A module of its
// own: WireGuard is not among the dependencies of the engine.
package main

import (
	"fmt"
	"net"
	"os"
	"time"

	"github.com/pion/turn/v5"
	"golang.org/x/sys/unix"
)

func csum(b []byte) uint16 {
	var s uint32
	for i := 0; i+1 < len(b); i += 2 {
		s += uint32(b[i])<<8 | uint32(b[i+1])
	}
	if len(b)%2 == 1 {
		s += uint32(b[len(b)-1]) << 8
	}
	for s>>16 != 0 {
		s = s&0xffff + s>>16
	}
	return ^uint16(s)
}

func main() {
	switch os.Args[1] {
	case "turn":
		pc, err := net.ListenPacket("udp4", "127.0.0.1:3478")
		if err != nil {
			panic(err)
		}
		_, err = turn.NewServer(turn.ServerConfig{
			Realm: "t",
			AuthHandler: func(ra *turn.RequestAttributes) (string, []byte, bool) {
				return ra.Username, turn.GenerateAuthKey(ra.Username, ra.Realm, "p"), true
			},
			PacketConnConfigs: []turn.PacketConnConfig{{PacketConn: pc, RelayAddressGenerator: &turn.RelayAddressGeneratorStatic{RelayAddress: net.ParseIP("127.0.0.1"), Address: "127.0.0.1"}}},
		})
		if err != nil {
			panic(err)
		}
		fmt.Println("turn ready")
		select {}
	case "tun": // tun <sock> <ip>
		var uc *net.UnixConn
		for i := 0; i < 150; i++ {
			c, err := net.DialUnix("unix", nil, &net.UnixAddr{Name: os.Args[2], Net: "unix"})
			if err == nil {
				uc = c
				break
			}
			time.Sleep(50 * time.Millisecond)
		}
		fds, err := unix.Socketpair(unix.AF_UNIX, unix.SOCK_SEQPACKET, 0)
		if err != nil || uc == nil {
			panic(err)
		}
		if _, _, err := uc.WriteMsgUnix([]byte("x"), unix.UnixRights(fds[1]), nil); err != nil {
			panic(err)
		}
		time.Sleep(1500 * time.Millisecond)
		src, dst := net.ParseIP(os.Args[3]).To4(), net.ParseIP(os.Args[4]).To4()
		const each = 40
		got := map[int]int{}
		done := make(chan struct{})
		go func() {
			defer close(done)
			buf := make([]byte, 2000)
			for got[64]+got[1200] < 2*each {
				n, err := unix.Read(fds[0], buf)
				if err != nil || n <= 0 {
					return
				}
				if n > 28 && buf[9] == 1 && buf[20] == 0 && csum(buf[20:n]) == 0 {
					got[n]++
				}
			}
		}()
		for i := 0; i < each; i++ {
			for _, size := range []int{64, 1200} {
				p := make([]byte, size)
				p[0], p[2], p[3], p[8], p[9] = 0x45, byte(size>>8), byte(size), 64, 1
				copy(p[12:], src)
				copy(p[16:], dst)
				c := csum(p[:20])
				p[10], p[11] = byte(c>>8), byte(c)
				p[20], p[25], p[27] = 8, 1, byte(i)
				for j := 28; j < size; j++ {
					p[j] = byte(j)
				}
				c = csum(p[20:])
				p[22], p[23] = byte(c>>8), byte(c)
				_, _ = unix.Write(fds[0], p)
			}
			time.Sleep(15 * time.Millisecond)
		}
		select {
		case <-done:
		case <-time.After(1200 * time.Millisecond):
		}
		fmt.Printf("мелких %d/%d, крупных %d/%d\n", got[64], each, got[1200], each)
	case "wg": // wg <wg-turn.conf> <address of the server in the tunnel>
		if err := pingThroughWireGuard(os.Args[2], os.Args[3]); err != nil {
			fmt.Println(err)
			os.Exit(1)
		}
	}
}

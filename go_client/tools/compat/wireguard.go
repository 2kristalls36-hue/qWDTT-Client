package main

import (
	"encoding/base64"
	"encoding/hex"
	"fmt"
	"net/netip"
	"os"
	"strings"
	"time"

	"golang.org/x/net/icmp"
	"golang.org/x/net/ipv4"
	"golang.zx2c4.com/wireguard/conn"
	"golang.zx2c4.com/wireguard/device"
	"golang.zx2c4.com/wireguard/tun/netstack"
)

// pingThroughWireGuard brings up a WireGuard client in this process with the configuration the
// engine has saved and pings the server through it, 40 small and 40 large packets.
func pingThroughWireGuard(file, server string) error {
	text, err := os.ReadFile(file)
	if err != nil {
		return err
	}
	conf := map[string]string{}
	for _, line := range strings.Split(string(text), "\n") {
		if k, v, ok := strings.Cut(line, "="); ok {
			conf[strings.TrimSpace(k)] = strings.TrimSpace(v)
		}
	}
	key := func(name string) string {
		raw, _ := base64.StdEncoding.DecodeString(conf[name])
		return hex.EncodeToString(raw)
	}
	address, err := netip.ParsePrefix(conf["Address"])
	if err != nil {
		return fmt.Errorf("address: %w", err)
	}
	tun, stack, err := netstack.CreateNetTUN([]netip.Addr{address.Addr()}, nil, 1280)
	if err != nil {
		return err
	}
	dev := device.NewDevice(tun, conn.NewDefaultBind(), device.NewLogger(device.LogLevelSilent, ""))
	defer dev.Close()
	if err := dev.IpcSet(fmt.Sprintf("private_key=%s\npublic_key=%s\nendpoint=%s\nallowed_ip=0.0.0.0/0\n",
		key("PrivateKey"), key("PublicKey"), conf["Endpoint"])); err != nil {
		return err
	}
	if err := dev.Up(); err != nil {
		return err
	}
	ping, err := stack.Dial("ping4", server)
	if err != nil {
		return err
	}
	const each = 40
	got := map[int]int{}
	// One by one, the first ones again until the handshake is over.
	for _, size := range []int{36, 1172} {
		for i, late := 0, 0; i < each && late < 8; {
			body := icmp.Message{Type: ipv4.ICMPTypeEcho, Body: &icmp.Echo{Seq: i, Data: make([]byte, size)}}
			b, _ := body.Marshal(nil)
			if _, err := ping.Write(b); err != nil {
				return err
			}
			_ = ping.SetReadDeadline(time.Now().Add(time.Second))
			buf := make([]byte, 2000)
			n, err := ping.Read(buf)
			if err != nil {
				late++
				continue
			}
			if m, err := icmp.ParseMessage(1, buf[:n]); err == nil && m.Type == ipv4.ICMPTypeEchoReply {
				if e, ok := m.Body.(*icmp.Echo); ok && e.Seq == i && len(e.Data) == size {
					got[size]++
				}
			}
			i++
		}
	}
	fmt.Printf("мелких %d/%d, крупных %d/%d\n", got[36], each, got[1172], each)
	return nil
}

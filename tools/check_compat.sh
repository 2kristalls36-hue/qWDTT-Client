#!/bin/bash
# Our engine against servers of the original qWDTT and of ours, each a binary built for this machine:
#   go build -o /tmp/server-1.5.1 ./server          (in a checkout of that version)
#   tools/check_compat.sh /tmp/server-1.4 /tmp/server-1.5.1 …
# Everything runs in a network namespace of its own (root, iproute2), nothing leaves the machine.
# For each server: the RAW question with RAW on and off, then a tunnel through a local TURN with
# 8 and with 40 workers, both maskings, and pings both ways. Exit code 1 if anything fails.
set -u
if [ -z "${COMPAT_INSIDE:-}" ]; then
  [ $# -gt 0 ] || { sed -n '2,8p' "$0"; exit 2; }
  W=$(mktemp -d); trap 'rm -rf "$W"' EXIT
  cd "$(dirname "$0")/../go_client" && go build -ldflags=-checklinkname=0 -o "$W/client" . && go build -o "$W/compat" ./tools/compat || exit 1
  cd "$OLDPWD" || exit 1
  servers=(); for s in "$@"; do servers+=("$(realpath "$s")"); done
  COMPAT_INSIDE=1 W=$W unshare -n bash "$(realpath "$0")" "${servers[@]}"
  exit $?
fi

ip link set lo up
bad=0
say() { echo "$1"; [ "$2" = ok ] || bad=1; }
PORTS=dtls=56000,direct=56002,raw=56003
cred='{"u":"u","p":"p","urls":["turn:127.0.0.1:3478?transport=udp"]}'
echo "{\"hashes\":{\"c1\":$cred,\"c2\":$cred,\"c3\":$cred,\"c4\":$cred,\"c5\":$cred}}" > "$W/creds.json"
"$W/compat" turn > "$W/turn.txt" 2>&1 & TURN=$!
trap 'kill $TURN 2>/dev/null' EXIT
sleep 0.4

start() { # server, extra options
  D=$(mktemp -d "$W/cfg.XXXX")
  "$1" -config-dir "$D" -password secret -listen 127.0.0.1:56000 ${2:-} > "$D/server.txt" 2>&1 & SRV=$!
  for _ in $(seq 60); do grep -q "Готов" "$D/server.txt" && break; sleep 0.1; done
}

for server in "$@"; do
  name=$(basename "$server")
  for want in no yes; do
    if [ $want = yes ]; then start "$server" "-listen-raw 127.0.0.1:56003"; else start "$server"; fi
    r=$("$W/client" -raw-check -peer 127.0.0.1:56003 -diag-ports $PORTS -password secret 2>/dev/null | grep '^RAW_CHECK')
    [[ $r == "RAW_CHECK|$want|"* ]] && k=ok || k=bad
    say "$name: RAW $want — $k ($r)" $k
    [ $want = no ] && { kill $SRV; wait $SRV 2>/dev/null; }
  done
  for run in "8 c1 audio" "8 c1 unified" "40 c1,c2,c3,c4,c5 unified"; do
    read -r n calls obfs <<< "$run"
    R=$(mktemp -d "$W/run.XXXX"); mkfifo "$R/in"
    "$W/client" -mode rawtun -tun-fd-sock "$R/s" -vk-auth account -vk "$calls" -account-per-hash 8 -n "$n" -peer 127.0.0.1:56003 \
      -password secret -device-id dev1 -obfs "$obfs" -vk-creds-file "$W/creds.json" -listen 127.0.0.1:9000 -diag-ports $PORTS \
      -creds-cache "$R/cache" -net-key k < "$R/in" > "$R/client.txt" 2>&1 & C=$!
    exec 7> "$R/in"; echo "NET_MOBILE|0" >&7
    for _ in $(seq 80); do grep -q "IP = " "$R/client.txt" && break; sleep 0.1; done
    addr=$(grep -oE "IP = [0-9.]+" "$R/client.txt" | head -1 | cut -d' ' -f3)
    gw=$(ip -o -4 addr show dev wdttraw0 2>/dev/null | awk '{print $4}' | cut -d/ -f1)
    r="нет конфига"; [ -n "$addr" ] && r=$(timeout 8 "$W/compat" tun "$R/s" "$addr" "$gw" 2>&1 | tail -1)
    [ "$r" = "мелких 40/40, крупных 40/40" ] && k=ok || k=bad
    echo STOP >&7; exec 7>&-
    for _ in $(seq 30); do kill -0 $C 2>/dev/null || break; sleep 0.1; done
    if kill -0 $C 2>/dev/null; then k=bad; r="$r, не завершился по STOP"; kill -9 $C; fi
    wait $C 2>/dev/null
    say "$name: туннель, потоков $n, $obfs — $k ($r)" $k
  done
  kill $SRV; wait $SRV 2>/dev/null
done
exit $bad

#!/bin/bash
# Our engine against servers of the original qWDTT and of ours, each a binary built for this machine:
#   go build -o /tmp/server-1.5.1 ./server          (in a checkout of that version)
#   tools/check_compat.sh /tmp/server-1.4 /tmp/server-1.5.1 …
# Everything runs in a network namespace of its own (root, iproute2), nothing leaves the machine.
# For each server: the RAW question with RAW on and off, then tunnels through a local TURN, RAW
# (8 and 40 workers, both maskings) and WireGuard, with pings both ways. The password allows one
# device: the model of the phone (the field m=) comes and goes between the runs and may not cost a
# second place; another device must be refused. Exit code 1 if anything fails. A server without
# RAW (1.3) is checked with WireGuard only.
set -u
if [ -z "${COMPAT_INSIDE:-}" ]; then
  [ $# -gt 0 ] || { sed -n '2,11p' "$0"; exit 2; }
  W=$(mktemp -d); trap 'rm -rf "$W"' EXIT
  cd "$(dirname "$0")/../go_client" && go build -ldflags=-checklinkname=0 -o "$W/client" . && (cd tools/compat && go build -ldflags=-checklinkname=0 -o "$W/compat" .) || exit 1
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
  echo '{"passwords":{"limited":{"device_id":"","device_ids":[],"max_devices":1,"expires_at":4102444800}},"devices":{}}' > "$D/passwords.json"
  "$1" -config-dir "$D" -password secret -listen 127.0.0.1:56000 ${2:-} > "$D/server.txt" 2>&1 & SRV=$!
  for _ in $(seq 60); do grep -q "Готов" "$D/server.txt" && break; sleep 0.1; done
}

client() { # device, model, calls, workers, masking, port of the server, more options; its log is $R/client.txt
  R=$(mktemp -d "$W/run.XXXX"); mkfifo "$R/in"
  (cd "$R" && exec "$W/client" -vk-auth account -vk "$3" -account-per-hash 8 -n "$4" -peer "127.0.0.1:$6" \
    -password limited -device-id "$1" -device-model "$2" -obfs "$5" -vk-creds-file "$W/creds.json" -listen 127.0.0.1:9000 \
    -diag-ports $PORTS -creds-cache "$R/cache" -net-key k "${@:7}" < "$R/in" > "$R/client.txt" 2>&1) & C=$!
  exec 7> "$R/in"; echo "NET_MOBILE|0" >&7
}

finish() { # what ran; $r and $k hold the result so far
  echo STOP >&7; exec 7>&-
  for _ in $(seq 30); do kill -0 $C 2>/dev/null || break; sleep 0.1; done
  if kill -0 $C 2>/dev/null; then k=bad; r="$r, не завершился по STOP"; kill -9 $C; fi
  wait $C 2>/dev/null
  say "$1 — $k ($r)" $k
}

until_line() { for _ in $(seq 80); do grep -qE "$1" "$R/client.txt" && break; sleep 0.1; done; }

ODD='Яндекс|Телефон 5G|m=x'
LONG='Очень длинная модель телефона с пробелами и чертой | для проверки предела длины поля'
for server in "$@"; do
  name=$(basename "$server"); raw=yes
  "$server" -h 2>&1 | grep -q listen-raw || raw=no
  for want in no yes; do
    [ $want$raw = yesno ] && { start "$server"; continue; }
    if [ $want = yes ]; then start "$server" "-listen-raw 127.0.0.1:56003"; else start "$server"; fi
    r=$("$W/client" -raw-check -peer 127.0.0.1:56003 -diag-ports $PORTS -password secret 2>/dev/null | grep '^RAW_CHECK')
    [[ $r == "RAW_CHECK|$want|"* ]] && k=ok || k=bad
    say "$name: RAW $want — $k ($r)" $k
    [ $want = no ] && { kill $SRV; wait $SRV 2>/dev/null; }
  done
  runs=("wg 8 c1 audio|" "wg 8 c1 audio|OnePlus CPH2747" "wg 8 c1 audio|$ODD" "wg 8 c1 audio|$LONG")
  [ $raw = yes ] && runs=("raw 8 c1 audio|" "raw 8 c1 unified|OnePlus CPH2747" "raw 8 c1 audio|$ODD" "raw 40 c1,c2,c3,c4,c5 unified|$LONG" "${runs[@]}")
  for run in "${runs[@]}"; do
    read -r kind n calls obfs <<< "${run%%|*}"; model=${run#*|}
    r="нет конфига"
    if [ $kind = raw ]; then
      client dev1 "$model" "$calls" "$n" "$obfs" 56003 -mode rawtun -tun-fd-sock s
      until_line "IP = "
      addr=$(grep -oE "IP = [0-9.]+" "$R/client.txt" | head -1 | cut -d' ' -f3)
      gw=$(ip -o -4 addr show dev wdttraw0 2>/dev/null | awk '{print $4}' | cut -d/ -f1)
      [ -n "$addr" ] && r=$(timeout 8 "$W/compat" tun "$R/s" "$addr" "$gw" 2>&1 | tail -1)
    else
      client dev1 "$model" "$calls" "$n" "$obfs" 56000 -mode vpn
      until_line "Сохранён в wg-turn.conf"
      [ -s "$R/wg-turn.conf" ] && r=$(timeout 15 "$W/compat" wg "$R/wg-turn.conf" 10.66.66.1 2>&1 | tail -1)
    fi
    [ "$r" = "мелких 40/40, крупных 40/40" ] && k=ok || k=bad
    finish "$name: $kind, потоков $n, $obfs, модель «$model»"
  done
  bound=$(python3 -c 'import json,sys; print(*json.load(open(sys.argv[1]))["passwords"]["limited"]["device_ids"])' "$D/passwords.json")
  [ "$bound" = dev1 ] && k=ok || k=bad
  say "$name: занято одно место — $k ($bound)" $k
  # The limit is real: a second device with the same password is refused.
  if [ $raw = yes ]; then client dev2 "OnePlus CPH2747" c1 8 audio 56003 -mode rawtun -tun-fd-sock s
  else client dev2 "OnePlus CPH2747" c1 8 audio 56000 -mode vpn; fi
  until_line "FATAL_AUTH|IP = |wg-turn.conf"
  r=$(grep -oE "FATAL_AUTH[^|]*" "$R/client.txt" | head -1); [ -n "$r" ] && k=ok || k=bad
  finish "$name: второе устройство не принято"
  kill $SRV; wait $SRV 2>/dev/null
done
exit $bad

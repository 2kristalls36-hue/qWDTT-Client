#!/bin/bash
# One-off: packs the signing key and its passwords for the owner.
# Inside: a 7z archive closed with the owner's own password (secret KEY_BACKUP_PASSWORD).
# Outside: encrypted to outer.pem, so the log of a public repository gives nothing away,
# not even a chance to guess the password. Printed in hex: the log masks pieces of text that
# look like a secret, and a short alias could turn up in base64.
set -euo pipefail
umask 077
for v in KEYSTORE_BASE64 KEYSTORE_PASSWORD KEY_ALIAS KEY_PASSWORD KEY_BACKUP_PASSWORD; do
  if [ -z "${!v:-}" ]; then echo "Secret for $v is not set" >&2; exit 1; fi
done
if [ "${#KEY_BACKUP_PASSWORD}" -lt 16 ]; then echo "KEY_BACKUP_PASSWORD is shorter than 16 characters" >&2; exit 1; fi
if printf '%s' "$KEY_BACKUP_PASSWORD" | LC_ALL=C grep -q '[^!-~]'; then
  echo "KEY_BACKUP_PASSWORD: Latin letters, digits and signs only, no spaces" >&2; exit 1
fi
cert="$1"; want="${2:-}"
dir="$(mktemp -d)"; trap 'rm -rf "$dir"' EXIT
mkdir "$dir/key"
printf '%s' "$KEYSTORE_BASE64" | base64 --decode > "$dir/key/release.jks"
# The four values must really open the key, and it must be the one the releases are signed with.
sum="$(keytool -exportcert -keystore "$dir/key/release.jks" -storepass:env KEYSTORE_PASSWORD \
  -alias "$KEY_ALIAS" 2>/dev/null | sha256sum | cut -d' ' -f1)" || { echo "The store password or the alias does not fit" >&2; exit 1; }
keytool -certreq -keystore "$dir/key/release.jks" -storepass:env KEYSTORE_PASSWORD \
  -alias "$KEY_ALIAS" -keypass:env KEY_PASSWORD > /dev/null 2>&1 || { echo "The values do not open the key" >&2; exit 1; }
echo "Certificate SHA-256: $sum"
if [ -n "$want" ] && [ "$sum" != "$want" ]; then echo "Not the release key" >&2; exit 1; fi
base64 -w 0 "$dir/key/release.jks" > "$dir/key/ANDROID_KEYSTORE_BASE64.txt"
printf '%s' "$KEYSTORE_PASSWORD" > "$dir/key/ANDROID_KEYSTORE_PASSWORD.txt"
printf '%s' "$KEY_ALIAS" > "$dir/key/ANDROID_KEY_ALIAS.txt"
printf '%s' "$KEY_PASSWORD" > "$dir/key/ANDROID_KEY_PASSWORD.txt"
(cd "$dir/key" && 7z a -t7z -mhe=on -p"$KEY_BACKUP_PASSWORD" "$dir/key.7z" ./* > /dev/null)
7z t -p"$KEY_BACKUP_PASSWORD" "$dir/key.7z" > /dev/null
openssl cms -encrypt -binary -aes-256-cbc -outform DER -in "$dir/key.7z" -out "$dir/out" "$cert"
echo "Packed SHA-256: $(sha256sum "$dir/out" | cut -d' ' -f1)"
echo "PACKED-BEGIN"
od -An -v -tx1 -w64 "$dir/out" | tr -d ' ' | sed 's/^/P:/'
echo "PACKED-END"

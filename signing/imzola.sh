#!/usr/bin/env bash
# APK'ni yangi kalit bilan imzolaydi: bash signing/imzola.sh kirish.apk chiqish.apk
# Parol KALIT o'zgaruvchisidan olinadi (GitHub: Settings > Secrets > Actions > KALIT).
# zanjir.bin eski imzoni yangisiga bog'laydi: Android 9+ da ilova o'chirilmasdan yangilanadi.
set -euo pipefail
in="$1"; out="$2"
dir="$(cd "$(dirname "$0")" && pwd)"
export KALIT="$(printf '%s' "${KALIT:-}" | tr -d '[:space:]')"
if [ -z "$KALIT" ]; then echo "KALIT secret'i yo'q"; exit 1; fi

signer="$(ls -d "${ANDROID_HOME:-/yoq}"/build-tools/*/apksigner 2>/dev/null | sort -V | tail -n 1 || true)"
[ -n "$signer" ] || signer="$(command -v apksigner)"

tmp="$(mktemp -d)"
trap 'rm -rf "$tmp"' EXIT
if ! printf '%s' "$KALIT" | gpg --batch --yes --quiet --pinentry-mode loopback --passphrase-fd 0 \
    --output "$tmp/kalit.p12" --decrypt "$dir/kalit.p12.gpg" 2>/dev/null; then
  echo "::error::KALIT secret'i noto'g'ri: parol kalitni ochmadi"; exit 1
fi

# Yangi apksigner almashtirishni odatda faqat Android 13+ uchun yozadi, shuning uchun 28 (Android 9) beriladi.
rot=()
if "$signer" sign --help 2>&1 | grep -q -- '--rotation-min-sdk-version'; then rot=(--rotation-min-sdk-version 28); fi

"$signer" sign --ks "$tmp/kalit.p12" --ks-key-alias kalit --ks-pass env:KALIT \
  --lineage "$dir/zanjir.bin" "${rot[@]}" --min-sdk-version 28 \
  --v1-signing-enabled false --v2-signing-enabled false --v3-signing-enabled true --v4-signing-enabled false \
  --out "$out" "$in"

"$signer" verify --min-sdk-version 28 --print-certs "$out" | grep -F "CN=Abdulaziz, C=UZ" >/dev/null
"$signer" lineage --in "$out" >/dev/null
echo "Imzolandi: $out"

#!/usr/bin/env bash
# Downloads Cabinet Grotesk and Switzer from Fontshare (Indian Type Foundry) at build time.
# The font files are embedded in the APK and deliberately not committed to this public repository.
set -euo pipefail
root="$(cd "$(dirname "$0")/.." && pwd)"
tmp="$(mktemp -d)"
mkdir -p "$root/app/src/main/res/font" "$root/app/src/main/assets/licenses"
fetch() { # slug, file stem, resource name
  curl -fsSL --retry 3 "https://api.fontshare.com/v2/fonts/download/$1" -o "$tmp/$1.zip"
  unzip -q "$tmp/$1.zip" -d "$tmp/$1"
  ttf="$(find "$tmp/$1" -type f -name "$2-Variable.ttf" | head -1)"
  [ -n "$ttf" ] || { echo "No variable TTF for $1"; find "$tmp/$1" -type f; exit 1; }
  cp "$ttf" "$root/app/src/main/res/font/$3.ttf"
  lic="$(find "$tmp/$1" -type f \( -iname '*FFL*' -o -iname '*licen*' \) | head -1)"
  [ -n "$lic" ] || { echo "No licence file for $1"; find "$tmp/$1" -type f; exit 1; }
  cp "$lic" "$root/app/src/main/assets/licenses/$1.txt"
}
fetch cabinet-grotesk CabinetGrotesk cabinet_file
fetch switzer Switzer switzer_file

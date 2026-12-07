#!/bin/bash
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT/mac"
swift build -c release
APP="$ROOT/dist/Daymark.app"
mkdir -p "$APP/Contents/MacOS" "$APP/Contents/Resources"
cp .build/release/DaymarkMac "$APP/Contents/MacOS/DaymarkMac"
cp "$ROOT/mac/Info.plist" "$APP/Contents/Info.plist"
chmod +x "$APP/Contents/MacOS/DaymarkMac"
if command -v codesign >/dev/null 2>&1; then codesign --force --sign - "$APP"; fi
printf '\nBuilt %s\n' "$APP"

#!/bin/bash
set -e
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT"
if ! command -v python3 >/dev/null 2>&1; then
  echo "Python 3 is required to start the local sync relay."
  echo "Install Python 3 or the Xcode developer command line tools."
  exit 1
fi
python3 server/server.py

#!/usr/bin/env bash
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT"
if [[ -f ./gradlew ]]; then
  ./gradlew check
else
  echo "gradlew not found" >&2
  exit 1
fi
echo "PreTradeRiskEngine check OK"

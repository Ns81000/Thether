#!/usr/bin/env bash
set -euo pipefail
dir=$(mktemp -d)
export QR_FILE="$dir/qr" CODE_FILE="$dir/code" REJECT_FILE="$dir/rejected"
trap 'kill ${sim:-} ${worker:-} 2>/dev/null || true; rm -rf "$dir"' EXIT
(cd relay && exec node local.mjs serve) &
worker=$!
for i in {1..80}; do
  if curl -fs http://127.0.0.1:8787/health | grep -q Tether; then break; fi
  sleep .25
done
kill -0 "$worker"
(cd pc && cargo test --locked --no-run)
(cd pc && exec cargo test --locked simulate -- --ignored) &
sim=$!
for i in {1..80}; do
  if test -s "$QR_FILE"; then break; fi
  sleep .25
done
test -s "$QR_FILE"
cd android
./gradlew :app:testDebugUnitTest --tests io.tether.IntegrationTest.roundtrip
test "$(cat "$REJECT_FILE")" = denied
wait "$sim"
sim=

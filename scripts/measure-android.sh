#!/usr/bin/env bash
# Run only on the disposable CI emulator after the instrumentation job.
set -euo pipefail
[[ "$(adb shell getprop ro.kernel.qemu | tr -d '\r')" == 1 ]]
dir=$(mktemp -d)
trap 'rm -rf "$dir"' EXIT
export QA_PASS
QA_PASS=$(openssl rand -hex 24)
keytool -genkeypair -keystore "$dir/qa.p12" -storetype PKCS12 -alias qa -storepass:env QA_PASS -keyalg RSA -keysize 3072 -validity 2 -dname "CN=Disposable emulator"
tool="$ANDROID_HOME/build-tools/36.0.0/apksigner"
"$tool" sign --ks "$dir/qa.p12" --ks-pass env:QA_PASS --v4-signing-enabled false --out "$dir/qa.apk" "$1"
unset QA_PASS
"$tool" verify "$dir/qa.apk"
wc -c "$dir/qa.apk"
adb uninstall io.tether.remote.test
adb uninstall io.tether.remote
adb install --no-streaming "$dir/qa.apk"
for iteration in 1 2 3; do
  echo "Cold process launch $iteration, first pairing screen"
  result=$(adb shell am start -S -W -n io.tether.remote/io.tether.MainActivity)
  grep -F 'Status: ok' <<<"$result"
  grep -E 'TotalTime|WaitTime|LaunchState' <<<"$result"
  sleep 3
  adb shell dumpsys meminfo io.tether.remote | grep -E 'TOTAL (PSS|[0-9])|TOTAL RSS'
done

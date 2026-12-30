#!/usr/bin/env bash
set -Eeuo pipefail

# Bound ADB waits so a broken emulator cannot stall the job indefinitely.
run_with_timeout() {
  local seconds="$1"
  shift

  if command -v timeout >/dev/null 2>&1; then
    timeout --foreground "${seconds}s" "$@"
  else
    "$@"
  fi
}

echo "Waiting for Android emulator device..."
if ! run_with_timeout 30 adb wait-for-device; then
  echo "::error::ADB device did not become available within 30 seconds."
  adb devices -l || true
  exit 1
fi

echo "Waiting for Android boot and package manager..."
android_ready=false

for attempt in $(seq 1 30); do
  boot_completed="$(run_with_timeout 10 adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r' || true)"

  if [[ "$boot_completed" == "1" ]] && run_with_timeout 15 adb shell pm path android >/dev/null 2>&1; then
    android_ready=true
    echo "Android boot and package manager are ready."
    break
  fi

  echo "Android is not fully ready (attempt ${attempt}/30; boot_completed=${boot_completed:-unknown})."
  sleep 5
done

if [[ "$android_ready" != "true" ]]; then
  echo "::error::Android did not finish booting or package manager did not become ready."
  adb devices -l || true
  run_with_timeout 10 adb shell getprop 2>/dev/null | grep -E 'sys.boot_completed|init.svc.(zygote|zygote64|system_server)' || true
  run_with_timeout 10 adb shell service check package || true
  run_with_timeout 15 adb logcat -d -b all -t 3000 2>/dev/null | grep -iE 'PackageManager|PackageManagerService|system_server|FATAL EXCEPTION' | tail -n 160 || true
  exit 1
fi

echo "Running Room persistence instrumentation tests..."
gradle --no-daemon :app:connectedDebugAndroidTest

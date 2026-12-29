#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd -- "$SCRIPT_DIR/.." && pwd)"
cd "$REPO_ROOT"

RUN_DIR="$(mktemp -d "${TMPDIR:-/tmp}/ios-tests.XXXXXX")"
SIMCTL_JSON="$RUN_DIR/simctl.json"
RESULT_BUNDLE="$RUN_DIR/iosAppTests.xcresult"
SUMMARY_JSON="$RUN_DIR/iosAppTests-summary.json"
BOOT_LIMIT_SECONDS=600
BOOT_PID=""
cleanup() {
  [[ -z "$BOOT_PID" ]] || kill "$BOOT_PID" 2>/dev/null || true
  rm -f "$SIMCTL_JSON" "$SUMMARY_JSON"
  printf 'XCTest result bundle preserved at: %s\n' "$RESULT_BUNDLE"
  printf 'XCTest run directory preserved at: %s\n' "$RUN_DIR"
}
trap cleanup EXIT

xcrun simctl list devices available -j > "$SIMCTL_JSON"
DEVICE_ID="$(python3 - "$SIMCTL_JSON" <<'PY'
import json
import platform
import re
import sys

if platform.machine() != "arm64":
    raise SystemExit("An arm64 macOS host is required for an arm64 simulator")
with open(sys.argv[1], encoding="utf-8") as handle:
    payload = json.load(handle)
iphone = []
for runtime, entries in payload.get("devices", {}).items():
    if "iOS" not in runtime or "Simulator" not in runtime:
        continue
    runtime_version = tuple(int(part) for part in re.findall(r"\d+", runtime))
    for device in entries:
        if device.get("isAvailable") and device.get("name", "").startswith("iPhone"):
            udid = device.get("udid")
            if udid:
                iphone.append((runtime_version, runtime, device.get("name", ""), udid))
if not iphone:
    raise SystemExit("No available iPhone simulator for arm64 host/runtime")
iphone.sort(reverse=True)
print(iphone[0][3])
PY
)"
test -n "$DEVICE_ID"

# Boots the simulator if needed and waits until it is ready. macOS has no `timeout`, and an
# alarm survives exec, so perl puts the limit on simctl.
boot_simulator() {
  exec perl -e 'alarm shift; exec @ARGV or die $!' "$BOOT_LIMIT_SECONDS" \
    xcrun simctl bootstatus "$DEVICE_ID" -b
}

run_xcodebuild() {
  xcodebuild "$@" \
    -project iosApp/iosApp.xcodeproj \
    -scheme iosApp \
    -destination "platform=iOS Simulator,id=$DEVICE_ID" \
    CODE_SIGNING_ALLOWED=NO CODE_SIGNING_REQUIRED=NO CODE_SIGN_IDENTITY=''
}

# A cold boot takes minutes on a CI runner, so it runs next to the build.
boot_simulator > "$RUN_DIR/boot.log" 2>&1 &
BOOT_PID=$!

run_xcodebuild build-for-testing

BOOT_STATUS=0
wait "$BOOT_PID" || BOOT_STATUS=$?
BOOT_PID=""
cat "$RUN_DIR/boot.log"
# Only the boot gets a second attempt. A failed test must stay a failure.
if [[ "$BOOT_STATUS" -ne 0 ]]; then
  printf 'Simulator boot failed (status %s), trying once more\n' "$BOOT_STATUS"
  xcrun simctl shutdown "$DEVICE_ID" || true
  (boot_simulator)
fi

run_xcodebuild test-without-building -resultBundlePath "$RESULT_BUNDLE"
xcrun xcresulttool get test-results summary --path "$RESULT_BUNDLE" --compact > "$SUMMARY_JSON"
python3 - "$SUMMARY_JSON" <<'PY'
import json
import sys

with open(sys.argv[1], encoding="utf-8") as handle:
    summary = json.load(handle)
assert summary.get("result") == "Passed", summary
assert int(summary.get("totalTestCount", 0)) > 0, summary
assert int(summary.get("failedTests", 0)) == 0, summary
PY

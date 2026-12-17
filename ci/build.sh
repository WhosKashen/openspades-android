#!/usr/bin/env bash
# Full build: tools -> SDK/NDK -> dependencies -> patched OpenSpades -> Gradle -> APK.
# All output is also written to out/build.log (uploaded as a CI artifact even on failure).
set -euo pipefail
cd "$(dirname "$0")/.."
ROOT=$PWD
mkdir -p out
exec > >(tee out/build.log) 2>&1

echo "=== OpenSpades Android build  $(date -u +%FT%TZ) ==="
echo "runner: $(uname -a)"; nproc; free -m | head -2; df -h . | tail -1

step() { echo; echo "##### $* #####"; }

step "1/6 apt packages"
export DEBIAN_FRONTEND=noninteractive
SUDO=""; [ "$(id -u)" != "0" ] && SUDO="sudo"
$SUDO apt-get update -qq
$SUDO apt-get install -y -qq --no-install-recommends git curl unzip ca-certificates python3 patch ccache ninja-build make > /dev/null
ccache --max-size=2G || true

step "2/6 Android SDK + NDK"
bash ci/setup_sdk.sh

step "3/6 dependencies (pinned, from source)"
bash ci/fetch_deps.sh

step "4/6 patched OpenSpades source"
bash ci/prepare_source.sh

step "5/6 Gradle build (assembleDebug, arm64-v8a only)"
GRADLE_VER=8.9
curl -fsSL -o /tmp/gradle.zip "https://services.gradle.org/distributions/gradle-${GRADLE_VER}-bin.zip"
unzip -q /tmp/gradle.zip -d "$HOME/gradle-dist" && export PATH="$HOME/gradle-dist/gradle-${GRADLE_VER}/bin:$PATH"
gradle --version | head -4
cd android
gradle --no-daemon --console=plain assembleDebug -Pandroid.native.buildOutput=verbose
cd "$ROOT"

step "6/6 verify + collect"
APK=$(ls android/app/build/outputs/apk/debug/*.apk | head -1)
cp "$APK" out/OpenSpades-android-arm64-debug.apk
bash ci/verify_apk.sh out/OpenSpades-android-arm64-debug.apk | tee out/apk_report.txt
ccache -s || true
echo "BUILD OK -> out/OpenSpades-android-arm64-debug.apk"

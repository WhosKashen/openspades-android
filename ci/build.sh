#!/usr/bin/env bash
# Usage: ci/build.sh [apt|sdk|deps|source|native|gradle|verify|all]   (default: all)
# Each stage appends to out/build.log (uploaded as a CI artifact even on failure).
set -euo pipefail
cd "$(dirname "$0")/.."
ROOT=$PWD
mkdir -p out
exec > >(tee -a out/build.log) 2>&1
STAGE=${1:-all}
step() { echo; echo "##### $* #####"; }
SUDO=""; [ "$(id -u)" != "0" ] && SUDO="sudo"

do_apt() {
  do_check_sources
  step "apt packages"
  echo "=== OpenSpades Android build  $(date -u +%FT%TZ) ==="; uname -a; nproc; free -m | head -2; df -h . | tail -1
  export DEBIAN_FRONTEND=noninteractive
  $SUDO apt-get update -qq
  $SUDO apt-get install -y -qq --no-install-recommends git curl unzip ca-certificates python3 patch ccache ninja-build make > /dev/null
  ccache --max-size=2G || true
}
do_check_sources() {
  for f in android/app/src/main/java/org/openspades/android/LauncherActivity.kt android/app/src/main/java/org/openspades/android/GameActivity.kt; do
    [ -f "$f" ] || { echo "MISSING $f (is it git-ignored / not pushed?)"; exit 1; }
  done
}
do_sdk()    { step "Android SDK + NDK";            bash ci/setup_sdk.sh; }
do_deps()   { step "dependencies (pinned)";        bash ci/fetch_deps.sh; }
do_source() { step "patched OpenSpades source";    bash ci/prepare_source.sh; }
do_native() {
  step "native compile (keeps going after errors, collects ALL of them)"
  NDK="$ANDROID_HOME/ndk/26.3.11579264"; CM="$ANDROID_HOME/cmake/3.22.1/bin"
  "$CM/cmake" -S android/app/src/main/cpp -B native-build -G Ninja -DCMAKE_MAKE_PROGRAM="$CM/ninja" \
    -DCMAKE_TOOLCHAIN_FILE="$NDK/build/cmake/android.toolchain.cmake" -DANDROID_ABI=arm64-v8a \
    -DANDROID_PLATFORM=android-24 -DANDROID_STL=c++_shared -DCMAKE_BUILD_TYPE=Release \
    -DCMAKE_C_COMPILER_LAUNCHER=ccache -DCMAKE_CXX_COMPILER_LAUNCHER=ccache -DCMAKE_POLICY_VERSION_MINIMUM=3.5 > out/native_configure.log 2>&1 \
    || { echo "CMAKE CONFIGURE FAILED"; grep -n -B2 -A12 "CMake Error" out/native_configure.log | cut -c1-220 | head -60; exit 1; }
  set +e; "$CM/ninja" -C native-build -k 0 > out/native_build.log 2>&1; RC=$?; set -e
  grep -E "error:|undefined (reference|symbol)|FAILED:" out/native_build.log | sed -E 's#/home/runner/work/[^ ]*/openspades/Sources/##; s#/home/runner/work/[^ ]*/third_party/##' | cut -c1-260 | sort -u > out/native_errors.txt || true
  echo "native build exit code: $RC   (errors listed: $(grep -c 'error:' out/native_errors.txt || true))"
  if [ "$RC" != "0" ]; then echo "=== ALL ERRORS ==="; head -n 120 out/native_errors.txt; exit 1; fi
}
do_gradle() {
  step "Gradle build (assembleDebug, arm64-v8a only)"
  python3 ci/check_kotlin_comments.py android/app/src/main/java || { echo "Kotlin comment problem (see above)"; exit 1; }
  python3 ci/make_override_pak.py
  GRADLE_VER=8.9
  curl -fsSL -o /tmp/gradle.zip "https://services.gradle.org/distributions/gradle-${GRADLE_VER}-bin.zip"
  unzip -q -o /tmp/gradle.zip -d "$HOME/gradle-dist"
  export PATH="$HOME/gradle-dist/gradle-${GRADLE_VER}/bin:$PATH"
  gradle --version | head -4
  # Maven Central sometimes answers 429 (rate limit) to shared CI runners. That is transient, so retry
  # with a growing pause; Gradle keeps what it already downloaded between attempts.
  local attempt ok=0
  for attempt in 1 2 3 4 5; do
    if ( cd android && gradle --no-daemon --console=plain assembleDebug -Pandroid.native.buildOutput=verbose \
           -Dorg.gradle.internal.http.connectionTimeout=60000 -Dorg.gradle.internal.http.socketTimeout=60000 \
           -Dorg.gradle.internal.repository.max.retries=6 -Dorg.gradle.internal.repository.initial.backoff=2000 ) 2>&1 | tee /tmp/gradle-attempt.log; then
      ok=1; break
    fi
    # Only a download problem is worth retrying; a real compile error will not fix itself.
    if ! grep -qE "status code 429|Could not GET|Could not resolve|Read timed out|Connection reset" /tmp/gradle-attempt.log; then
      echo "Gradle failed with a non-network error; not retrying."
      mkdir -p out
      grep -E "^e: |error:|Unresolved|Type mismatch|Overload resolution" /tmp/gradle-attempt.log | sort -u > out/compile-errors.txt || true
      echo "=============== COMPILE ERRORS ($(wc -l < out/compile-errors.txt)) ==============="
      cat out/compile-errors.txt
      echo "====================================================="
      exit 1
    fi
    echo "Gradle attempt $attempt failed; waiting before retry (rate limit / network?)"
    sleep $((attempt * 45))
  done
  [ "$ok" = 1 ] || { echo "Gradle failed after 5 attempts"; exit 1; }
}
do_verify() {
  step "verify + collect"
  APK=$(ls android/app/build/outputs/apk/debug/*.apk | head -1)
  cp "$APK" out/OpenSpades-android-arm64-debug.apk
  bash ci/verify_apk.sh out/OpenSpades-android-arm64-debug.apk | tee out/apk_report.txt
  ccache -s || true
  echo "BUILD OK -> out/OpenSpades-android-arm64-debug.apk"
}
case "$STAGE" in
  apt) do_apt;; sdk) do_sdk;; deps) do_deps;; source) do_source;; native) do_native;; gradle) do_gradle;; verify) do_verify;;
  all) do_apt; do_sdk; do_deps; do_source; do_native; do_gradle; do_verify;;
  *) echo "unknown stage $STAGE"; exit 2;;
esac

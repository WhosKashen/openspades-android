#!/usr/bin/env bash
set -euo pipefail
: "${ANDROID_HOME:?}"
CMDLINE_BUILD=11076708     # Android command-line tools (pinned)
NDK_VERSION=26.3.11579264  # NDK r26d
mkdir -p "$ANDROID_HOME/cmdline-tools"
if [ ! -x "$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager" ]; then
  curl -fsSL -o /tmp/cmdline.zip "https://dl.google.com/android/repository/commandlinetools-linux-${CMDLINE_BUILD}_latest.zip"
  unzip -q /tmp/cmdline.zip -d "$ANDROID_HOME/cmdline-tools"
  mv "$ANDROID_HOME/cmdline-tools/cmdline-tools" "$ANDROID_HOME/cmdline-tools/latest"
fi
SDKM="$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager"
yes | "$SDKM" --licenses > /dev/null || true
"$SDKM" "platform-tools" "platforms;android-34" "build-tools;34.0.0" "ndk;${NDK_VERSION}" "cmake;3.22.1" | grep -v "^\[=" || true
test -d "$ANDROID_HOME/ndk/${NDK_VERSION}" && echo "NDK ${NDK_VERSION} installed"

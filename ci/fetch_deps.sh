#!/usr/bin/env bash
# Clone every dependency at a PINNED tag (all tags verified to exist) into android/third_party.
set -euo pipefail
cd "$(dirname "$0")/../android"
mkdir -p third_party && cd third_party

clone() { # name url ref
  local name=$1 url=$2 ref=$3
  if [ -d "$name/.git" ]; then echo "[skip] $name"; return; fi
  echo "[clone] $name @ $ref"
  git clone -q --depth 1 --branch "$ref" "$url" "$name"
  echo "   $(git -C "$name" rev-parse --short HEAD)  $name  $ref" >> ../../out/deps_versions.txt
}
mkdir -p ../../out; : > ../../out/deps_versions.txt

clone SDL        https://github.com/libsdl-org/SDL.git        release-2.30.8   # zlib license
clone SDL_image  https://github.com/libsdl-org/SDL_image.git  release-2.8.2     # zlib license
clone openal     https://github.com/kcat/openal-soft.git      1.23.1           # LGPL-2 (shipped as a separate .so)
clone ogg        https://github.com/xiph/ogg.git              v1.3.5           # BSD-3
clone opus       https://github.com/xiph/opus.git             v1.5.2           # BSD-3
clone opusfile   https://github.com/xiph/opusfile.git         v0.12            # BSD-3
clone freetype   https://github.com/freetype/freetype.git     VER-2-13-2       # FTL/GPLv2
clone curl       https://github.com/curl/curl.git             curl-8_10_1      # curl license

# AngelScript 2.38.0 (native ARM64 calling convention; OpenSpades bundles 2.31.1 which has none)
if [ ! -d angelscript-mirror/.git ]; then
  git clone -q https://github.com/codecat/angelscript-mirror.git angelscript-mirror
  git -C angelscript-mirror checkout -q c81df25
  echo "   c81df25  angelscript-mirror (AngelScript 2.38.0)" >> ../../out/deps_versions.txt
fi

# SDL's Java glue (SDLActivity etc.) must match the native SDL version exactly.
JAVA_DST=../app/src/main/java/org/libsdl/app
mkdir -p "$JAVA_DST"
cp SDL/android-project/app/src/main/java/org/libsdl/app/*.java "$JAVA_DST"/
echo "copied $(ls $JAVA_DST | wc -l) SDL java files"
cat ../../out/deps_versions.txt

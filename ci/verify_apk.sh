#!/usr/bin/env bash
# Evidence that the APK is a real native ARM64 app (no Wine/Winlator/emulation).
set -euo pipefail
APK=$1
echo "APK: $APK  ($(du -h "$APK" | cut -f1))"
echo "--- native libraries inside the APK:"
unzip -l "$APK" | grep -E "lib/.*\.so" || { echo "NO NATIVE LIBS"; exit 1; }
echo "--- must contain only arm64-v8a:"
if unzip -l "$APK" | grep -E "lib/(armeabi|x86)" ; then echo "UNEXPECTED ABI"; exit 1; else echo "ok: only arm64-v8a"; fi
echo "--- ELF machine type of libmain.so:"
TMP=$(mktemp -d); unzip -q -o "$APK" "lib/arm64-v8a/libmain.so" -d "$TMP"
python3 - "$TMP/lib/arm64-v8a/libmain.so" <<'PY'
import struct,sys
d=open(sys.argv[1],'rb').read(20)
assert d[:4]==b'\x7fELF'
m=struct.unpack('<H',d[18:20])[0]
print("e_machine =",hex(m),"(0xb7 = AArch64)")
sys.exit(0 if m==0xb7 else 1)
PY
echo "--- no Windows binaries inside:"
if unzip -l "$APK" | grep -i -E "\.exe|\.dll|wine|winlator"; then echo "FOUND WINDOWS FILES"; exit 1; else echo "ok"; fi
echo "--- launcher + game activity classes must be inside classes.dex:"
TMP2=$(mktemp -d); unzip -q -o "$APK" 'classes*.dex' -d "$TMP2"
for c in LauncherActivity GameActivity org/libsdl/app/SDLActivity; do
  if cat "$TMP2"/classes*.dex | strings | grep -q "$c"; then echo "ok: $c"; else echo "MISSING CLASS: $c (Kotlin sources not built/committed?)"; exit 1; fi
done

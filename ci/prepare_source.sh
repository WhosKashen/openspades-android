#!/usr/bin/env bash
# Pristine OpenSpades v0.1.3 (commit dcf449c) + our Android patch + AngelScript 2.38.
set -euo pipefail
cd "$(dirname "$0")/.."
ROOT=$PWD
DST=android/openspades
rm -rf "$DST"
git clone -q --depth 1 --branch v0.1.3 https://github.com/yvt/openspades.git "$DST"
HEAD=$(git -C "$DST" rev-parse --short HEAD)
echo "OpenSpades source at $HEAD (expected dcf449c)"
[ "$HEAD" = "dcf449c" ] || { echo "WRONG SOURCE COMMIT"; exit 1; }
rm -rf "$DST/.git"

( cd "$DST" && patch -p1 --no-backup-if-mismatch < "$ROOT/patches/openspades-0.1.3-android.patch" )

# --- swap in AngelScript 2.38 (ARM64-capable) ---
AS_SRC=android/third_party/angelscript-mirror/sdk
AS_DST="$DST/Sources/AngelScript"
rm -rf "$AS_DST/include" "$AS_DST/source"
cp -r "$AS_SRC/angelscript/include" "$AS_DST/include"
cp -r "$AS_SRC/angelscript/source"  "$AS_DST/source"
for f in "$AS_DST"/addons/*.cpp "$AS_DST"/addons/*.h; do
  b=$(basename "$f"); n=$(ls "$AS_SRC"/add_on/*/"$b" 2>/dev/null | head -1 || true)
  [ -n "$n" ] && cp "$n" "$f"
done
# 2.38 add-ons live in sub-folders and include each other as "../scriptarray/scriptarray.h".
# We keep them flat, so copy the one extra header they need and rewrite those includes.
cp "$AS_SRC/add_on/autowrapper/aswrappedcall.h" "$AS_DST/addons/"
sed -i 's|#include "\.\./[a-z]*/|#include "|' "$AS_DST"/addons/*.cpp "$AS_DST"/addons/*.h
if grep -n '#include "\.\./' "$AS_DST"/addons/*.cpp "$AS_DST"/addons/*.h; then echo "unfixed relative include"; exit 1; fi
# AngelScript 2.38 add-on bug: on Android the "restore locale" lines are outside the #if that
# declares orig_locale/locale -> "use of undeclared identifier 'orig_locale'". Move them inside.
python3 - "$AS_DST/addons/scriptstdstring.cpp" <<'PY'
import re,sys
p=sys.argv[1]
s=open(p,encoding='latin-1',newline='').read()      # file has a non-UTF-8 byte; keep bytes intact
pat=re.compile(r"(#if !defined\(ANDROID\) && !defined\(__psp2__\)(\r?\n))#endif\r?\n(\tuselocale\(orig_locale\);\r?\n\tfreelocale\(locale\);\r?\n)#endif")
m=pat.search(s)
assert m, "locale block not found (AngelScript version changed?)"
nl=m.group(2)
s=s[:m.start()]+m.group(1)+m.group(3)+"#endif"+nl+"#endif"+s[m.end():]
open(p,'w',encoding='latin-1',newline='').write(s)
print("patched scriptstdstring.cpp locale block")
PY
sed -i -f patches/angelscript-scriptbuilder-virtual.sed "$AS_DST/addons/scriptbuilder.h"
grep -q "virtual int LoadScriptSection" "$AS_DST/addons/scriptbuilder.h" || { echo "scriptbuilder patch failed"; exit 1; }
# Restore the 2.31 rule "a class member that is not a funcdef/opCall object does not hide a type"
python3 patches/angelscript-type-over-property.py "$AS_DST/source/as_compiler.cpp"
grep -q "OpenSpades patch: restore AngelScript 2.31 behaviour" "$AS_DST/source/as_compiler.cpp" || { echo "as_compiler patch failed"; exit 1; }
echo "AngelScript: $(grep -o 'ANGELSCRIPT_VERSION_STRING *"[^"]*"' "$AS_DST/include/angelscript.h")"

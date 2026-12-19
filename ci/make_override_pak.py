#!/usr/bin/env python3
"""Packs android-override/ (our modified in-game UI scripts) into the APK asset pak900-Android.pak.
The launcher copies it next to the user's game data; OpenSpades loads paks by number and the higher
number wins, so these scripts override the stock ones from pak002/pak010."""
import os, sys, zipfile
root = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..")
src = os.path.join(root, "android-override")
dst = os.path.join(root, "android", "app", "src", "main", "assets", "pak900-Android.pak")
os.makedirs(os.path.dirname(dst), exist_ok=True)
n = 0
with zipfile.ZipFile(dst, "w", zipfile.ZIP_DEFLATED) as z:
    for d, _, files in sorted(os.walk(src)):
        for f in sorted(files):
            full = os.path.join(d, f)
            rel = os.path.relpath(full, src).replace(os.sep, "/")
            zi = zipfile.ZipInfo(rel, (2020, 1, 1, 0, 0, 0))   # fixed timestamp: reproducible
            zi.compress_type = zipfile.ZIP_DEFLATED
            z.writestr(zi, open(full, "rb").read())
            n += 1
print("pak900-Android.pak: %d file(s), %d bytes" % (n, os.path.getsize(dst)))

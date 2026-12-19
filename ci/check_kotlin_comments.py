#!/usr/bin/env python3
"""Kotlin block comments NEST: a '/*' inside a comment (e.g. a path like Resources/*.pak) opens a second
comment, so the file ends with 'Unclosed comment' and everything after it silently disappears."""
import re, sys, pathlib
bad = 0
for f in pathlib.Path(sys.argv[1]).rglob("*.kt"):
    s = f.read_text(encoding="utf-8")
    i, depth, n, line = 0, 0, len(s), 1
    start = 0
    while i < n:
        c = s[i:i+2]
        if depth == 0 and s[i] == '"':           # string literal (no raw strings used in this project)
            j = i + 1
            while j < n and s[j] != '"' and s[j] != '\n':
                j += 2 if s[j] == '\\' else 1
            i = j + 1; continue
        if depth == 0 and c == '//':
            while i < n and s[i] != '\n': i += 1
            continue
        if c == '/*':
            if depth > 0:
                print(f"{f}:{s.count(chr(10), 0, i) + 1}: nested '/*' inside a comment (Kotlin nests comments)"); bad += 1
            else:
                start = i
            depth += 1; i += 2; continue
        if c == '*/' and depth > 0:
            depth -= 1; i += 2; continue
        i += 1
    if depth > 0:
        print(f"{f}: unclosed comment starting line {s.count(chr(10), 0, start) + 1}"); bad += 1
sys.exit(1 if bad else 0)

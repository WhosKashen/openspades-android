#!/usr/bin/env python3
"""Offline validation of OpenSpades GLSL shaders as OpenGL ES 3.00 (Android port).

Reproduces what Sources/Draw/GLProgramManager.cpp does on Android (prelude + #define
flags + extension stripping), then runs `glslangValidator -l` so each program is
compiled AND linked (vertex/fragment interface matching) without needing a GPU.

usage: validate_shaders.py <Resources/Shaders dir> [--keep DIR]
"""
import os, re, subprocess, sys, tempfile, itertools

def prelude(stage):
    s = ("#version 300 es\nprecision highp float;\nprecision highp int;\n"
         "precision highp sampler2D;\nprecision highp sampler3D;\n"
         "precision highp sampler2DArray;\nprecision highp sampler2DShadow;\n"
         "#define texture2D texture\n#define texture2DLod textureLod\n"
         "#define texture2DProj textureProj\n#define texture3D texture\n"
         "#define texture2DArray texture\n")
    if stage == 'vs':
        s += "#define attribute in\n#define varying out\n"
    else:
        s += ("#define varying in\nlayout(location = 0) out vec4 spadesFragColor;\n"
              "#define gl_FragColor spadesFragColor\n"
              "vec4 shadow2D(sampler2DShadow s, vec3 c) { return vec4(texture(s, c)); }\n")
    return s

def assemble(path, stage, hdr, fog, ssao):
    text = open(path, encoding='utf-8', errors='replace').read()
    text = "\n".join("" if "#extension GL_EXT_texture_array" in l else l for l in text.split("\n"))
    flags = (f"#define USE_HDR {hdr}\n#define LINEAR_FRAMEBUFFER {hdr}\n"
             f"#define USE_VOLUMETRIC_FOG {fog}\n#define USE_SSAO {ssao}\n")
    return prelude(stage) + flags + text

def main():
    root = sys.argv[1]
    keep = sys.argv[sys.argv.index('--keep')+1] if '--keep' in sys.argv else None
    tmp = keep or tempfile.mkdtemp()
    os.makedirs(tmp, exist_ok=True)
    programs = []
    for d, _, fs in os.walk(root):
        for f in fs:
            if f.endswith('.program'):
                programs.append(os.path.join(d, f))
    programs.sort()
    ok = bad = skipped = 0
    failures = []
    for prog in programs:
        lines = [l.strip() for l in open(prog) if l.strip() and not l.startswith('#')]
        shaders = [l for l in lines if not l.startswith('*')]
        if any(l.startswith('*') for l in lines):
            pass  # special entries (e.g. *DynamicLightShader*) are generated in C++; skipped
        if not shaders or any(l.startswith('*') for l in lines):
            skipped += 1
            continue
        # Variants of the feature defines the engine can toggle at runtime.
        for hdr, fog, ssao in [(1,1,1),(0,0,0)]:
            files = []
            for sh in shaders:
                stage = 'vs' if sh.endswith('.vs') else 'fs' if sh.endswith('.fs') else None
                if stage is None:
                    continue
                src = os.path.join(os.path.dirname(root.rstrip('/')), sh)
                if not os.path.exists(src):
                    src = os.path.join(root, os.path.relpath(sh, 'Shaders'))
                out = os.path.join(tmp, f"{os.path.basename(prog)}.{hdr}{fog}{ssao}.{os.path.basename(sh)}" + (".vert" if stage == 'vs' else ".frag"))
                open(out, 'w').write(assemble(src, stage, hdr, fog, ssao))
                files.append(out)
            r = subprocess.run(['glslangValidator', '-l'] + files, capture_output=True, text=True)
            if r.returncode == 0:
                ok += 1
            else:
                bad += 1
                failures.append((os.path.relpath(prog, root), (hdr,fog,ssao), r.stdout.strip()))
    print(f"programs OK: {ok}   FAILED: {bad}   skipped(special): {skipped}")
    for name, var, msg in failures:
        print("\n== FAIL", name, "variant(hdr,fog,ssao)=", var)
        print("\n".join(msg.split("\n")[:12]))
    sys.exit(1 if bad else 0)

main()

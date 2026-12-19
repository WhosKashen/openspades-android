#!/usr/bin/env python3
"""Offline validation of OpenSpades GLSL shaders as OpenGL ES 3.00 (Android port).

OpenGL ES (unlike desktop GL) cannot link several separately compiled shader objects of the
same stage: every shader object must be complete on its own. OpenSpades' .program files list
several files per stage (e.g. SoftSprite.program = SoftSprite.fs + SoftSprite.vs + Fog.vs, and
the generated *shadow* / *dlight* / *shadowmap* entries), so the Android build merges all files
of a stage into ONE shader (prelude + #defines once, then each file in order).

This script builds exactly that merged source for every program (expanding the special entries
with the same file lists as GLShadowShader / GLDynamicLightShader / GLShadowMapShader), then runs
`glslangValidator -l` so each program is compiled and linked without needing a GPU.

usage: validate_shaders.py <dir containing Shaders/> [--keep DIR]
"""
import os, subprocess, sys, tempfile


def prelude(stage):
    s = ("#version 300 es\nprecision highp float;\nprecision highp int;\n"
         "precision highp sampler2D;\nprecision highp sampler3D;\n"
         "precision highp sampler2DArray;\nprecision highp sampler2DShadow;\n"
         "#define texture2D texture\n#define texture2DLod textureLod\n"
         "#define texture2DProj textureProj\n#define texture3D texture\n"
         "#define texture2DArray texture\n#define texture2DArrayLod textureLod\n")
    if stage == 'vs':
        s += "#define attribute in\n#define varying out\n"
    else:
        s += ("#define varying in\nlayout(location = 0) out vec4 spadesFragColor;\n"
              "#define gl_FragColor spadesFragColor\n"
              "vec4 shadow2D(sampler2DShadow s, vec3 c) { return vec4(texture(s, c)); }\n")
    return s


def read_body(path):
    text = open(path, encoding='utf-8', errors='replace').read()
    if path.replace('\\', '/').endswith('Shaders/Fog.vs'):   # same patch as GLProgramManager::CreateShader
        needle = "distance = min(distance * (1. / 128. / 128.), 1.);"
        assert needle in text
        text = "uniform float osFogOff;\n" + text.replace(needle, "distance = min(distance * (1. / 128. / 128.) * (1. - osFogOff), 1.);")
    return "\n".join("" if "#extension GL_EXT_texture_array" in l else l for l in text.split("\n"))


def merge_bodies(bodies):
    """Concatenate the files of one stage. Desktop GL links separately compiled objects, which
    tolerates the same `uniform`/`varying` being declared in several files; inside one ES
    shader that is a redefinition error, so repeated identical global declarations are blanked
    (line numbers stay stable). Keep in sync with GLShader::MergeSources in the C++ code."""
    seen = set()
    out = []
    for body in bodies:
        lines = []
        for line in body.split("\n"):
            t = " ".join(line.split())
            if t.endswith(';') and '(' not in t and t.split(' ')[0] in ('uniform', 'varying', 'attribute'):
                if t in seen:
                    lines.append("")
                    continue
                seen.add(t)
            lines.append(line)
        out.append("\n".join(lines))
    return "\n".join(out)


def special(name, model_shadows, sparse, radiosity):
    """File lists of the generated entries (keep in sync with the C++ RegisterShader functions)."""
    if name in ('*shadow*', '*shadow-lite*', '*shadow-variance*'):
        variance = name == '*shadow-variance*'
        lite = name == '*shadow-lite*'
        f = ["Shaders/Shadow/CommonNoSSAO.fs" if lite else "Shaders/Shadow/Common.fs",
             "Shaders/Shadow/Common.vs"]
        f += (["Shaders/Shadow/MapVariance.fs", "Shaders/Shadow/MapVariance.vs"] if variance
              else ["Shaders/Shadow/Map.fs", "Shaders/Shadow/Map.vs"])
        if model_shadows:
            m = "ModelSparse" if sparse else "Model"
        else:
            m = "ModelNull"
        f += [f"Shaders/Shadow/{m}.fs", f"Shaders/Shadow/{m}.vs"]
        if radiosity:
            f += ["Shaders/Shadow/MapRadiosity.fs" if radiosity >= 2 else "Shaders/Shadow/MapRadiosityLow.fs",
                  "Shaders/Shadow/MapRadiosity.vs"]
        else:
            f += ["Shaders/Shadow/MapRadiosityNull.fs", "Shaders/Shadow/MapRadiosityNull.vs"]
        return f
    if name == '*dlight*':
        return ["Shaders/DynamicLight/Common.fs", "Shaders/DynamicLight/Common.vs",
                "Shaders/DynamicLight/MapNull.fs", "Shaders/DynamicLight/MapNull.vs"]
    if name == '*shadowmap*':
        return ["Shaders/ShadowMap/Common.fs", "Shaders/ShadowMap/Common.vs",
                "Shaders/ShadowMap/Basic.fs", "Shaders/ShadowMap/Basic.vs"]
    raise SystemExit("unknown special entry " + name)


def main():
    root = sys.argv[1]
    keep = sys.argv[sys.argv.index('--keep') + 1] if '--keep' in sys.argv else None
    tmp = keep or tempfile.mkdtemp()
    os.makedirs(tmp, exist_ok=True)
    programs = []
    for d, _, fs in os.walk(os.path.join(root, 'Shaders')):
        for f in fs:
            if f.endswith('.program'):
                programs.append(os.path.join(d, f))
    programs.sort()
    # (model_shadows, sparse, radiosity) variants for programs using *shadow* entries
    shadow_variants = [(1, 1, 0), (0, 0, 0), (1, 0, 0), (1, 1, 1), (1, 1, 2)]
    feature_variants = [(0, 0, 0), (1, 1, 1)]
    ok = bad = 0
    failures = []
    for prog in programs:
        entries = [l.strip() for l in open(prog) if l.strip() and not l.startswith('#')]
        uses_shadow = any(e.startswith('*shadow') for e in entries)
        for ms, sp, rad in (shadow_variants if uses_shadow else [(1, 1, 0)]):
            for hdr, fog, ssao in feature_variants:
                files = {'vs': [], 'fs': []}
                for e in entries:
                    names = special(e, ms, sp, rad) if e.startswith('*') else [e]
                    for n in names:
                        stage = 'vs' if n.endswith('.vs') else 'fs' if n.endswith('.fs') else None
                        if stage:
                            files[stage].append(os.path.join(root, n))
                flags = (f"#define USE_HDR {hdr}\n#define LINEAR_FRAMEBUFFER {hdr}\n"
                         f"#define USE_VOLUMETRIC_FOG {fog}\n#define USE_SSAO {ssao}\n")
                outs = []
                for stage, ext in (('vs', '.vert'), ('fs', '.frag')):
                    if not files[stage]:
                        continue
                    src = prelude(stage) + flags + merge_bodies([read_body(p) for p in files[stage]])
                    out = os.path.join(tmp, f"{os.path.basename(prog)}.{ms}{sp}{rad}.{hdr}{fog}{ssao}{ext}")
                    open(out, 'w').write(src)
                    outs.append(out)
                r = subprocess.run(['glslangValidator', '-l'] + outs, capture_output=True, text=True)
                if r.returncode == 0:
                    ok += 1
                else:
                    bad += 1
                    failures.append((os.path.relpath(prog, root), (ms, sp, rad), (hdr, fog, ssao), r.stdout.strip()))
    print(f"program variants OK: {ok}   FAILED: {bad}")
    seen = set()
    for name, sv, fv, msg in failures:
        key = (name, msg)
        if key in seen:
            continue
        seen.add(key)
        print("\n== FAIL", name, "shadow-variant(model,sparse,radiosity)=", sv, "features(hdr,fog,ssao)=", fv)
        print("\n".join(msg.split("\n")[:14]))
    sys.exit(1 if bad else 0)


main()

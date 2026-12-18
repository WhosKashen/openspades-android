# Status (evidence-based)

## Verified in the dev sandbox (host compiler / glslang / qemu — NOT an Android build)
- Source = yvt/openspades tag v0.1.3 = dcf449c; our patch applies cleanly to it.
- 205 engine .cpp files pass a clang syntax check in Android mode (GLES3 headers, real SDL2/SDL_image/freetype/curl/opusfile/AngelScript headers).
- AngelScript 2.38.0 replaces bundled 2.31.1 (which has NO ARM64 native-call backend). aarch64 binary run under qemu: all native-call styles OpenSpades uses passed (glibc, not bionic).
- 30/30 shader programs validate as GLSL ES 3.00 with glslang (27 compile+link, 3 compile-only). 13 "special" programs are generated in C++ and NOT yet validated.
- ci/fetch_deps.sh and ci/prepare_source.sh executed successfully; all pinned tags exist.

## NOT yet done / unknown
- No Android compile/link yet (NDK unreachable in sandbox) -> first CI run will likely show errors; fix loop starts there.
- GLSL ES validation != driver behaviour; real Adreno/Mali may reject things.
- Touch controls: NOT implemented (SDL maps touch to mouse: menus tappable, FPS play not usable yet).
- ES gaps: no conditional render, no geometry shaders, timer queries 32-bit, multisample/sRGB enables are no-ops.
- OpenAL Soft on Android (OpenSL backend), curl HTTP-only, game-data import untested on a device.
- No performance numbers, no gameplay tests.

## Round 6
- Shader fix: OpenGL ES cannot link several shader objects per stage, so all files of a stage in a `.program` are merged into one object (duplicate global declarations removed, `texture2DArrayLod` defined in the ES prelude). Offline-validated with glslang (166/166 variants); NOT yet run on the Mali compiler.
- Shader failures now log name/stage/GLSL version/compiler output/line numbers/identifiers/numbered source (`SHADER COMPILE FAILED`); the report ZIP has `shader-failures.txt`.
- Fatal error screen: native code writes `UserResources/fatal.txt` and returns; the launcher shows Exit to Android Launcher / View Diagnostics / Export Diagnostic Report. Launcher has an Exit button. Untested on a device (no Kotlin compiler in the build sandbox).

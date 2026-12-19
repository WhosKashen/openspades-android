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

## Round 7
- Launcher is landscape-only (sensorLandscape, no activity restarts on rotation/density changes).
- Touch controls: `ControlsView` overlay in `GameActivity` injects real SDL key/mouse events (WASD, Space, Ctrl, Shift, R, 1-4, T, Tab, Esc, LMB/RMB...). Every finger is bound to one control (or the free-look area) at touch-down, so turning can never press Fire. Overlay is hidden in menus (game asks for an absolute pointer) so normal touch->mouse works there.
- Editor (`ControlsEditorActivity`, launcher > Touch Controls): drag, size, opacity, visible, hold/toggle, per-button reset, sensitivity X/Y, dead zone, look-joystick speed, free look, mirror, presets (Default/Beginner/Compact/Advanced/Left-handed), multiple layouts (new/duplicate/rename/delete), import/export via clipboard, Test-touches mode that shows which control owns each finger. Saved automatically.
- Keyboard: engine sets SDL_HINT_ENABLE_SCREEN_KEYBOARD=0 and re-arms SDL text input; `GameActivity` shows the IME on a tap when the game has a focused text field and hides it when not. Back hides keyboard first; otherwise Back = Escape, double Back leaves the game.
- Game Files: in-app download of the official OpenSpades 0.1.3 Windows archive (resume, retry, cancel, progress/speed), extract only pak/PackageInfo.json, SHA-256 verify, staged install with backup, or import your own zip.
- NOT done yet: motion blur toggle, FPS counter, Misc settings audit, SPConfig flush/backup, launcher Graphics/Audio/Profile/Multiplayer pages, custom icon prep.

## Round 8
- App icon: user image integrated (legacy mipmaps mdpi..xxxhdpi + adaptive foreground/background in mipmap-anydpi-v26, manifest icon/roundIcon).
- Motion blur = the renderer's camera blur filter (`r_cameraBlur`, GLCameraBlurFilter). Default OFF on Android. The filter is now created lazily so it can be switched on mid-match. In-game Preferences > Graphics toggles it immediately.
- FPS counter (`cg_fpsCounter`, position/size/frame-time/detail/colour): real frame times from Client::RunFrame, 0.5 s windows, avg/min over ~5 s.
- Misc tab: the stock tab only had "Enable Startup Window" (no startup window exists on Android). Replaced with working Master Volume (`s_gain`), Hide HUD, Show Statistics and an Android note. Delivered as a script override pak (`pak900-Android.pak` built from `android-override/` by ci/make_override_pak.py, copied by the launcher).
- Settings persistence: SPConfig.cfg written atomically (tmp + fsync + rename, previous kept as .bak, restored if missing), flushed on background/terminate events, every 30 s in-game and when leaving the client loop. Touch layouts autosave (SharedPreferences).
- Not done: launcher Graphics/Audio/Profile/Multiplayer pages, Low/Medium/High blur levels (the filter has no strength parameter), measured before/after FPS (needs the device).

## Round 9
- Fog on/off at run time (`r_fog`, in-game Preferences > Graphics): Fog.vs gets a `uniform float osFogOff` (GLSL ES 3.00 has no uniform initializers) and GLProgramManager::SetFogEnabled() updates every linked program. glslang: 166/166 variants still pass with the patched Fog.vs.
- Render resolution (launcher > Display / Resolution): fixed-size surface (SurfaceHolder.setFixedSize) applied at game start, optional aspect-correct black bars. Presets 16:9, 4:3, ultra-wide, custom.

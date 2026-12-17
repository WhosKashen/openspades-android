# OpenSpades 0.1.3 → native Android ARM64

Real native port of the GPLv3 OpenSpades source (commit dcf449c): `libmain.so` (arm64-v8a) + SDL2 + OpenAL Soft + OpenGL ES 3.0.
No Wine/Winlator/emulation. Game data is NOT bundled; you import your own `OpenSpades-0.1.3-Windows.zip`.

## Build on your phone with GitLab (free) — no PC
1. Create a free account at https://gitlab.com (sign up in the phone browser).
   NOTE: GitLab asks for a credit/debit card *verification* before free shared runners work. If you cannot do that, tell me; fallback = Termux build.
2. New project → **Create blank project** → name `openspades-android` → Private → create.
3. In the project: **+ → Upload file**: upload `openspades-android-port.tar.gz`, commit.
4. **+ → New file**, name it exactly `.gitlab-ci.yml`, paste the content of the `.gitlab-ci.yml` I sent, commit.
5. **Build → Pipelines**: a pipeline starts. Wait (est. 30–60 min first time; unmeasured).
6. When it ends: open the job → **Browse** artifacts → `out/` → download `OpenSpades-android-arm64-debug.apk` (success) and ALWAYS `build.log`.
7. If red: open `build.log` (or the job page), copy the last ~100 lines (or screenshot) and send them to me.

## Install & test (after a green build)
1. Allow "install unknown apps" for your browser/Files app, install the APK.
2. Open **OpenSpades** → **Import game data** → pick `OpenSpades-0.1.3-Windows.zip` → wait for "Imported N files".
3. Tap **Play**. Expected: SDL window, then the OpenSpades main menu.
4. Report: screenshot + **Share logs / diagnostics** (send to me).

## Status
See docs/STATUS.md.

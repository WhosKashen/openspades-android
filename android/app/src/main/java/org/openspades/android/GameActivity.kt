package org.openspades.android

import org.libsdl.app.SDLActivity

/** Hosts the native OpenSpades engine (libmain.so, entry point SDL_main) via SDL2. */
class GameActivity : SDLActivity() {
    // Load order matters: C++ runtime, SDL2 (JNI glue lives there), SDL2_image, OpenAL (dlopen'ed by the engine), game.
    override fun getLibraries(): Array<String> = arrayOf("c++_shared", "SDL2", "SDL2_image", "openal", "main")
}

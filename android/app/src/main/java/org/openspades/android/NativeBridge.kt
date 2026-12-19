package org.openspades.android

/** JNI bridge into libmain.so (see Sources/Gui/SDLRunner.cpp). */
object NativeBridge {
    /** bit0 = game wants text input, bit1 = game wants an absolute pointer (menus). */
    @JvmStatic external fun flags(): Int

    fun safeFlags(): Int = try { flags() } catch (e: Throwable) { 2 }
}

package org.openspades.android

import android.content.Context

/**
 * Render resolution. The game draws into a fixed-size surface of w x h pixels (0 x 0 = the phone's native
 * resolution) which Android scales to the screen. It is applied when the game starts, because the engine
 * creates its framebuffers at start-up.
 */
object DisplayPrefs {
    class Preset(val label: String, val w: Int, val h: Int)

    val PRESETS = listOf(
        Preset("Native (full resolution)", 0, 0),
        Preset("16:9  1280 x 720", 1280, 720),
        Preset("16:9  960 x 540 (faster)", 960, 540),
        Preset("16:9  1600 x 900", 1600, 900),
        Preset("4:3  960 x 720", 960, 720),
        Preset("4:3  800 x 600 (faster)", 800, 600),
        Preset("4:3  1280 x 960", 1280, 960),
        Preset("Ultra-wide  1920 x 720", 1920, 720)
    )

    fun width(c: Context) = c.getSharedPreferences("display", Context.MODE_PRIVATE).getInt("w", 0)
    fun height(c: Context) = c.getSharedPreferences("display", Context.MODE_PRIVATE).getInt("h", 0)
    fun keepAspect(c: Context) = c.getSharedPreferences("display", Context.MODE_PRIVATE).getBoolean("keep", true)

    fun save(c: Context, w: Int, h: Int, keep: Boolean) {
        c.getSharedPreferences("display", Context.MODE_PRIVATE).edit()
            .putInt("w", w).putInt("h", h).putBoolean("keep", keep).apply()
    }

    fun describe(c: Context): String {
        val w = width(c)
        val h = height(c)
        if (w <= 0 || h <= 0) return "Native"
        return w.toString() + " x " + h + (if (keepAspect(c)) " (keep aspect)" else " (stretch)")
    }
}

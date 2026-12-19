package org.openspades.android

import android.content.Context
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import android.view.View
import android.view.WindowInsets
import android.view.SurfaceView
import android.view.ViewGroup
import android.widget.RelativeLayout
import android.view.inputmethod.InputMethodManager
import org.libsdl.app.SDLActivity

/**
 * Hosts the native OpenSpades engine (libmain.so, entry point SDL_main) via SDL2.
 *
 * Adds two things on top of SDL:
 *  - the touch-control overlay (only visible while the game wants a relative mouse, i.e. in a match);
 *  - smart keyboard handling: SDL never pops the keyboard up by itself (hint set in the engine);
 *    a tap while the game has a focused text field (chat, server address, name...) shows it, and it
 *    is hidden again when the game stops wanting text.
 */
class GameActivity : SDLActivity() {
    // Load order matters: C++ runtime, SDL2 (JNI glue lives there), SDL2_image, OpenAL (dlopen'ed by the engine), game.
    override fun getLibraries(): Array<String> = arrayOf("c++_shared", "SDL2", "SDL2_image", "openal", "main")

    private val handler = Handler(Looper.getMainLooper())
    private var overlay: ControlsView? = null
    private var kbShown = false
    private var overlayHidden = true

    private val sink = object : ControlsView.Sink {
        override fun key(code: Int, down: Boolean) {
            if (down) SDLActivity.onNativeKeyDown(code) else SDLActivity.onNativeKeyUp(code)
        }

        override fun look(dx: Int, dy: Int) {
            SDLActivity.onNativeMouse(0, MotionEvent.ACTION_MOVE, dx.toFloat(), dy.toFloat(), true)
        }

        override fun mouse(state: Int, down: Boolean) {
            SDLActivity.onNativeMouse(state, if (down) MotionEvent.ACTION_DOWN else MotionEvent.ACTION_UP, 0f, 0f, true)
        }
    }

    private val poll = object : Runnable {
        override fun run() {
            val f = NativeBridge.safeFlags()
            val absolute = (f and 2) != 0
            val wantsText = (f and 1) != 0
            val o = overlay
            if (o != null && absolute != overlayHidden) {
                overlayHidden = absolute
                if (absolute) o.releaseAll()
                o.visibility = if (absolute) View.GONE else View.VISIBLE
            }
            if (!wantsText && imeVisible()) hideKeyboard()
            handler.postDelayed(this, 100)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        try {
            applyDisplay()
        } catch (e: Exception) {
            android.util.Log.e("openspades", "applying the render resolution failed", e)
        }
        try {
            val layout = ControlStore(this).loadActive()
            val o = ControlsView(this, ControlsView.PLAY, layout, sink)
            o.visibility = View.GONE
            addContentView(o, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            overlay = o
        } catch (e: Exception) {
            // The game stays playable (touch -> mouse) even if the overlay cannot be created.
            android.util.Log.e("openspades", "touch overlay failed", e)
        }
        handler.post(poll)
    }

    private fun findSurface(v: View): SurfaceView? {
        if (v is SurfaceView) return v
        if (v is ViewGroup) {
            for (i in 0 until v.childCount) {
                val r = findSurface(v.getChildAt(i))
                if (r != null) return r
            }
        }
        return null
    }

    /**
     * Render resolution (launcher > Display): the engine renders into a fixed-size buffer which Android scales to
     * the screen. With "keep aspect" the surface is centred with black bars instead of being stretched.
     */
    private fun applyDisplay() {
        val w = DisplayPrefs.width(this)
        val h = DisplayPrefs.height(this)
        if (w < 320 || h < 240) return // native
        val sv = findSurface(window.decorView) ?: return
        sv.holder.setFixedSize(w, h)
        if (DisplayPrefs.keepAspect(this)) {
            val dm = android.util.DisplayMetrics()
            @Suppress("DEPRECATION")
            windowManager.defaultDisplay.getRealMetrics(dm)
            val sw = maxOf(dm.widthPixels, dm.heightPixels).toFloat()
            val sh = minOf(dm.widthPixels, dm.heightPixels).toFloat()
            val scale = minOf(sw / w, sh / h)
            val lp = RelativeLayout.LayoutParams((w * scale).toInt(), (h * scale).toInt())
            lp.addRule(RelativeLayout.CENTER_IN_PARENT)
            sv.layoutParams = lp
        }
    }

    override fun onDestroy() {
        handler.removeCallbacks(poll)
        overlay?.releaseAll()
        super.onDestroy()
    }

    override fun onPause() {
        overlay?.releaseAll()
        super.onPause()
    }

    /** Observe taps without consuming them: a tap on a text field in the game brings the keyboard up. */
    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        val handled = super.dispatchTouchEvent(ev)
        if (ev.actionMasked == MotionEvent.ACTION_UP) {
            val wantsText = (NativeBridge.safeFlags() and 1) != 0
            if (wantsText) {
                handler.postDelayed({ showKeyboard() }, 60)
            }
        }
        return handled
    }

    private fun imeVisible(): Boolean {
        if (Build.VERSION.SDK_INT >= 30) {
            return window.decorView.rootWindowInsets?.isVisible(WindowInsets.Type.ime()) == true
        }
        return kbShown
    }

    private fun showKeyboard() {
        if ((NativeBridge.safeFlags() and 1) == 0) return
        kbShown = true
        // SDL's own text-edit view receives the IME input and forwards it to the engine as text events.
        SDLActivity.showTextInput(0, 0, 1, 1)
    }

    private fun hideKeyboard() {
        kbShown = false
        try {
            val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
            imm.hideSoftInputFromWindow(window.decorView.windowToken, 0)
        } catch (e: Exception) {
        }
    }

    private var lastBack = 0L

    /**
     * Back hides the keyboard first. Otherwise it acts as Escape inside the game (opens/closes the pause
     * menu) so a stray Back press cannot kill a match; pressing Back twice quickly leaves the game.
     */
    override fun onBackPressed() {
        if (imeVisible()) {
            hideKeyboard()
            return
        }
        val now = android.os.SystemClock.uptimeMillis()
        if (now - lastBack < 700) {
            super.onBackPressed()
            return
        }
        lastBack = now
        SDLActivity.onNativeKeyDown(android.view.KeyEvent.KEYCODE_ESCAPE)
        SDLActivity.onNativeKeyUp(android.view.KeyEvent.KEYCODE_ESCAPE)
    }
}

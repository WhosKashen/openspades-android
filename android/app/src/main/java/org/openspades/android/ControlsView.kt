package org.openspades.android

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import kotlin.math.hypot

/**
 * Draws the touch controls and turns multi-touch input into game input.
 * Every finger is bound to exactly one control when it touches down (or to the free-look area),
 * and stays bound until it lifts. That is what keeps camera turning from ever pressing Fire.
 */
class ControlsView(ctx: Context, var mode: Int, var layout: Layout, var sink: ControlsView.Sink?) : View(ctx) {

    interface Sink {
        fun key(code: Int, down: Boolean)
        fun look(dx: Int, dy: Int)
        /** [state] is the complete set of held mouse buttons after the change (1 = left, 2 = right). */
        fun mouse(state: Int, down: Boolean)
    }

    companion object {
        const val PLAY = 0
        const val EDIT = 1
        const val TEST = 2
    }

    var onSelect: ((Ctl?) -> Unit)? = null
    var onChanged: (() -> Unit)? = null
    var selected: Ctl? = null
    var snap = false

    private class P(val id: Int) {
        var owner: Ctl? = null
        var free = false
        var x = 0f; var y = 0f
        var lx = 0f; var ly = 0f
        var vx = 0f; var vy = 0f
    }

    private val ptrs = LinkedHashMap<Int, P>()
    private val active = HashSet<String>()   // buttons currently held (or toggled on)
    private val moveKeyCodes = intArrayOf(KeyEvent.KEYCODE_W, KeyEvent.KEYCODE_A, KeyEvent.KEYCODE_S, KeyEvent.KEYCODE_D)
    private val moveDown = BooleanArray(4)
    private var mouseState = 0
    private var remX = 0f
    private var remY = 0f
    private var dragCtl: Ctl? = null
    private var dragOffX = 0f
    private var dragOffY = 0f

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 3f }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textAlign = Paint.Align.CENTER }

    private fun cx(c: Ctl) = c.x * width
    private fun cy(c: Ctl) = c.y * height
    private fun rad(c: Ctl) = c.size * height / 2f

    private fun hit(x: Float, y: Float, includeHidden: Boolean): Ctl? {
        var best: Ctl? = null
        var bestScore = 2f
        for (c in layout.ctls) {
            if (!c.visible && !includeHidden) continue
            val limit = rad(c) * (if (c.kind == KIND_BTN) 1.15f else 1.3f)
            val score = hypot(x - cx(c), y - cy(c)) / limit
            if (score <= 1f && score < bestScore) { best = c; bestScore = score }
        }
        return best
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (mode == EDIT) return editTouch(e)
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                val i = e.actionIndex
                pointerDown(e.getPointerId(i), e.getX(i), e.getY(i))
            }
            MotionEvent.ACTION_MOVE -> {
                for (i in 0 until e.pointerCount) pointerMove(e.getPointerId(i), e.getX(i), e.getY(i))
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> pointerUp(e.getPointerId(e.actionIndex))
            MotionEvent.ACTION_CANCEL -> releaseAll()
        }
        invalidate()
        return true
    }

    // ---- play / test -------------------------------------------------------------------------
    private fun pointerDown(id: Int, x: Float, y: Float) {
        val p = P(id)
        p.x = x; p.y = y; p.lx = x; p.ly = y
        val c = hit(x, y, false)
        if (c != null) {
            p.owner = c
            when (c.kind) {
                KIND_MOVE -> { stick(p, c); applyMove(p) }
                KIND_LOOK -> { stick(p, c); startTick() }
                else -> pressButton(c)
            }
        } else if (layout.freeLook) {
            p.free = true
        }
        ptrs[id] = p
    }

    private fun pointerMove(id: Int, x: Float, y: Float) {
        val p = ptrs[id] ?: return
        p.x = x; p.y = y
        val c = p.owner
        if (c != null) {
            when (c.kind) {
                KIND_MOVE -> { stick(p, c); applyMove(p) }
                KIND_LOOK -> stick(p, c)
            }
        } else if (p.free) {
            emitLook((x - p.lx) * layout.sensX, (y - p.ly) * layout.sensY)
        }
        p.lx = x; p.ly = y
    }

    private fun pointerUp(id: Int) {
        val p = ptrs.remove(id) ?: return
        val c = p.owner ?: return
        when (c.kind) {
            KIND_MOVE -> { p.vx = 0f; p.vy = 0f; applyMove(null) }
            KIND_BTN -> releaseButton(c)
        }
    }

    fun releaseAll() {
        ptrs.clear()
        active.clear()
        for (i in 0 until 4) setMoveKey(i, false)
        refreshMouse()
        // make sure no key stays down (buttons bound to keys)
        for (c in layout.ctls) if (c.kind == KIND_BTN && c.key > 0) sink?.key(c.key, false)
        invalidate()
    }

    private fun stick(p: P, c: Ctl) {
        val r = rad(c)
        var dx = (p.x - cx(c)) / r
        var dy = (p.y - cy(c)) / r
        val m = hypot(dx, dy)
        if (m > 1f) { dx /= m; dy /= m }
        p.vx = dx; p.vy = dy
    }

    private fun applyMove(p: P?) {
        val dz = layout.deadZone
        val vx = p?.vx ?: 0f
        val vy = p?.vy ?: 0f
        setMoveKey(0, vy < -dz)
        setMoveKey(1, vx < -dz)
        setMoveKey(2, vy > dz)
        setMoveKey(3, vx > dz)
    }

    private fun setMoveKey(i: Int, down: Boolean) {
        if (moveDown[i] == down) return
        moveDown[i] = down
        sink?.key(moveKeyCodes[i], down)
    }

    private fun pressButton(c: Ctl) {
        if (c.toggle) {
            if (!active.remove(c.id)) active.add(c.id)
        } else {
            active.add(c.id)
        }
        applyButton(c)
    }

    private fun releaseButton(c: Ctl) {
        if (c.toggle) return
        active.remove(c.id)
        applyButton(c)
    }

    private fun applyButton(c: Ctl) {
        val down = active.contains(c.id)
        if (c.key > 0) sink?.key(c.key, down) else refreshMouse()
    }

    private fun refreshMouse() {
        var want = 0
        for (c in layout.ctls) {
            if (c.kind == KIND_BTN && active.contains(c.id)) {
                if (c.key == K_MOUSE_L) want = want or 1
                if (c.key == K_MOUSE_R) want = want or 2
            }
        }
        if (want == mouseState) return
        val added = want and mouseState.inv()
        mouseState = want
        sink?.mouse(want, added != 0)
    }

    private fun emitLook(fx: Float, fy: Float) {
        remX += fx; remY += fy
        val ix = remX.toInt()
        val iy = remY.toInt()
        if (ix != 0 || iy != 0) {
            remX -= ix; remY -= iy
            sink?.look(ix, iy)
        }
    }

    private var ticking = false
    private val tick = object : Runnable {
        override fun run() {
            var any = false
            val dz = layout.deadZone
            for (p in ptrs.values) {
                val c = p.owner ?: continue
                if (c.kind != KIND_LOOK) continue
                any = true
                val m = hypot(p.vx, p.vy)
                if (m > dz) {
                    val s = (m - dz) / (1f - dz)
                    val k = 14f * layout.lookJoySpeed * s / m
                    emitLook(p.vx * k * layout.sensX, p.vy * k * layout.sensY)
                }
            }
            if (any) postOnAnimation(this) else ticking = false
        }
    }

    private fun startTick() {
        if (!ticking) { ticking = true; postOnAnimation(tick) }
    }

    // ---- editing -----------------------------------------------------------------------------
    private fun editTouch(e: MotionEvent): Boolean {
        val x = e.getX(0)
        val y = e.getY(0)
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val c = hit(x, y, true)
                selected = c
                dragCtl = c
                if (c != null) { dragOffX = cx(c) - x; dragOffY = cy(c) - y }
                onSelect?.invoke(c)
            }
            MotionEvent.ACTION_MOVE -> {
                val c = dragCtl
                if (c != null && width > 0 && height > 0) {
                    var nx = ((x + dragOffX) / width).coerceIn(0.02f, 0.98f)
                    var ny = ((y + dragOffY) / height).coerceIn(0.03f, 0.97f)
                    if (snap) { nx = Math.round(nx * 50f) / 50f; ny = Math.round(ny * 25f) / 25f }
                    c.x = nx; c.y = ny
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (dragCtl != null) onChanged?.invoke()
                dragCtl = null
            }
        }
        invalidate()
        return true
    }

    // ---- drawing -----------------------------------------------------------------------------
    override fun onDraw(canvas: Canvas) {
        val editing = mode == EDIT
        for (c in layout.ctls) {
            if (!c.visible && !editing) continue
            val faded = if (c.visible) 1f else 0.35f
            val a = (c.opacity * faded).coerceIn(0.05f, 1f)
            val r = rad(c)
            val x = cx(c)
            val y = cy(c)
            val on = active.contains(c.id)
            if (c.kind == KIND_BTN) {
                fill.color = if (on) Color.argb((255 * a).toInt().coerceAtMost(255), 80, 150, 255) else Color.argb((120 * a).toInt(), 255, 255, 255)
                canvas.drawCircle(x, y, r, fill)
                stroke.color = Color.argb((255 * a).toInt(), 255, 255, 255)
                canvas.drawCircle(x, y, r, stroke)
                drawLabel(canvas, c.label + (if (c.toggle) "*" else ""), x, y, r, a)
            } else {
                fill.color = Color.argb((90 * a).toInt(), 255, 255, 255)
                canvas.drawCircle(x, y, r, fill)
                stroke.color = Color.argb((255 * a).toInt(), 255, 255, 255)
                canvas.drawCircle(x, y, r, stroke)
                var kx = x
                var ky = y
                for (p in ptrs.values) if (p.owner === c) { kx = x + p.vx * r; ky = y + p.vy * r }
                fill.color = Color.argb((200 * a).toInt(), 255, 255, 255)
                canvas.drawCircle(kx, ky, r * 0.38f, fill)
                if (editing) drawLabel(canvas, c.label, x, y - r - 6f, r * 0.5f, a)
            }
            if (editing && c === selected) {
                stroke.color = Color.rgb(255, 200, 0)
                canvas.drawCircle(x, y, r + 8f, stroke)
            }
        }
        if (mode == TEST) drawDebug(canvas)
    }

    private fun drawLabel(canvas: Canvas, s: String, x: Float, y: Float, r: Float, a: Float) {
        var size = r * 0.5f
        text.textSize = size
        val maxW = r * 1.7f
        val w = text.measureText(s)
        if (w > maxW && w > 0f) { size *= maxW / w; text.textSize = size }
        text.alpha = (255 * a.coerceAtLeast(0.4f)).toInt()
        canvas.drawText(s, x, y + size * 0.35f, text)
    }

    private fun drawDebug(canvas: Canvas) {
        text.alpha = 255
        text.textSize = 30f
        text.textAlign = Paint.Align.LEFT
        var line = 40f
        canvas.drawText("Touch test: " + ptrs.size + " finger(s)", 20f, line, text)
        for (p in ptrs.values) {
            val who = p.owner?.label ?: (if (p.free) "free look (never fires)" else "nothing")
            val col = if (p.owner != null) Color.rgb(80, 220, 120) else if (p.free) Color.rgb(255, 200, 0) else Color.GRAY
            stroke.color = col
            canvas.drawCircle(p.x, p.y, 60f, stroke)
            line += 36f
            canvas.drawText("finger " + p.id + " -> " + who, 20f, line, text)
            canvas.drawText("" + p.id, p.x - 8f, p.y + 10f, text)
        }
        line += 36f
        canvas.drawText("mouse buttons held: " + mouseState, 20f, line, text)
        text.textAlign = Paint.Align.CENTER
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        removeCallbacks(tick)
        ticking = false
    }
}

package org.openspades.android

import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import org.json.JSONObject

/**
 * Touch Controls editor. Everything is saved the moment it changes.
 * Drag a control on the preview to move it; the panel on the right edits the selected control
 * and the layout-wide settings. "Test touches" turns the preview into a live multi-touch tester
 * that shows which control owns every finger.
 */
class ControlsEditorActivity : Activity() {
    private lateinit var store: ControlStore
    private lateinit var layout: Layout
    private lateinit var view: ControlsView
    private lateinit var titleView: TextView
    private lateinit var selLabel: TextView
    private lateinit var sizeBar: SeekBar
    private lateinit var opBar: SeekBar
    private lateinit var visBox: CheckBox
    private lateinit var toggleBox: CheckBox
    private lateinit var selBox: LinearLayout
    private val refreshers = ArrayList<() -> Unit>()
    private var selected: Ctl? = null

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = ControlStore(this)
        layout = store.loadActive()
        hideBars()

        val root = FrameLayout(this)
        root.setBackgroundColor(Color.parseColor("#1b2230"))
        view = ControlsView(this, ControlsView.EDIT, layout, null)
        view.onSelect = { c -> selected = c; bindSelected() }
        view.onChanged = { store.save(layout) }
        root.addView(view, FrameLayout.LayoutParams(-1, -1))

        val panel = buildPanel()
        val sv = ScrollView(this)
        sv.setBackgroundColor(Color.argb(225, 15, 17, 21))
        sv.addView(panel)
        val w = (resources.displayMetrics.widthPixels * 0.36f).toInt().coerceAtLeast(dp(260))
        root.addView(sv, FrameLayout.LayoutParams(w, -1, android.view.Gravity.END))
        setContentView(root)
        bindSelected()
    }

    @Suppress("DEPRECATION")
    private fun hideBars() {
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
            View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or View.SYSTEM_UI_FLAG_LAYOUT_STABLE
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideBars()
    }

    // ---- panel -------------------------------------------------------------------------------
    private fun label(t: String, size: Float = 13f, bold: Boolean = false) = TextView(this).apply {
        text = t; textSize = size; setTextColor(Color.parseColor("#c9d1d9"))
        if (bold) typeface = Typeface.DEFAULT_BOLD
        setPadding(0, dp(6), 0, dp(2))
    }

    private fun btn(t: String, onClick: () -> Unit) = Button(this).apply {
        text = t; isAllCaps = false; textSize = 13f; setTextColor(Color.WHITE)
        setBackgroundColor(Color.parseColor("#2a6df4"))
        minHeight = 0; minimumHeight = dp(40)
        layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { setMargins(dp(2), dp(2), dp(2), dp(2)) }
        setOnClickListener { onClick() }
    }

    private fun row(vararg b: View): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        for (x in b) addView(x)
    }

    /** Slider showing a real value in [min, max]. */
    private fun slider(name: String, min: Float, max: Float, get: () -> Float, set: (Float) -> Unit, parent: LinearLayout): SeekBar {
        val tv = label("", 12f)
        val bar = SeekBar(this)
        bar.max = 1000
        fun show(v: Float) { tv.text = name + ": " + String.format("%.2f", v) }
        fun sync() {
            val v = get()
            bar.progress = (((v - min) / (max - min)) * 1000f).toInt().coerceIn(0, 1000)
            show(v)
        }
        bar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                if (!fromUser) return
                val v = min + (max - min) * p / 1000f
                set(v); show(v); view.invalidate()
            }
            override fun onStartTrackingTouch(s: SeekBar?) {}
            override fun onStopTrackingTouch(s: SeekBar?) { store.save(layout) }
        })
        parent.addView(tv); parent.addView(bar)
        refreshers.add { sync() }
        sync()
        return bar
    }

    private fun buildPanel(): LinearLayout {
        val p = LinearLayout(this)
        p.orientation = LinearLayout.VERTICAL
        p.setPadding(dp(12), dp(12), dp(12), dp(12))

        titleView = label("", 16f, true)
        p.addView(titleView)
        p.addView(label("Drag controls on the left to move them. Changes save automatically.", 11f))
        p.addView(row(
            btn("Layouts…") { pickLayout() },
            btn("New from preset…") { newFromPreset() }
        ))
        p.addView(row(
            btn("Duplicate") { duplicate() },
            btn("Rename") { rename() },
            btn("Delete") { deleteLayout() }
        ))

        // selected control
        selBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        selLabel = label("Selected: none (tap a control)", 14f, true)
        selBox.addView(selLabel)
        val sizeTv = label("Size", 12f)
        sizeBar = SeekBar(this).apply { max = 1000 }
        sizeBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, pr: Int, fromUser: Boolean) {
                val c = selected ?: return
                if (!fromUser) return
                c.size = 0.06f + 0.44f * pr / 1000f
                sizeTv.text = "Size: " + String.format("%.2f", c.size)
                view.invalidate()
            }
            override fun onStartTrackingTouch(s: SeekBar?) {}
            override fun onStopTrackingTouch(s: SeekBar?) { store.save(layout) }
        })
        selBox.addView(sizeTv); selBox.addView(sizeBar)
        val opTv = label("Opacity", 12f)
        opBar = SeekBar(this).apply { max = 1000 }
        opBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, pr: Int, fromUser: Boolean) {
                val c = selected ?: return
                if (!fromUser) return
                c.opacity = 0.1f + 0.9f * pr / 1000f
                opTv.text = "Opacity: " + String.format("%.2f", c.opacity)
                view.invalidate()
            }
            override fun onStartTrackingTouch(s: SeekBar?) {}
            override fun onStopTrackingTouch(s: SeekBar?) { store.save(layout) }
        })
        selBox.addView(opTv); selBox.addView(opBar)
        visBox = CheckBox(this).apply { text = "Visible"; setTextColor(Color.WHITE) }
        visBox.setOnCheckedChangeListener { b, v ->
            if (b.isPressed) { selected?.visible = v; store.save(layout); view.invalidate() }
        }
        toggleBox = CheckBox(this).apply { text = "Toggle (tap on / tap off) instead of hold"; setTextColor(Color.WHITE) }
        toggleBox.setOnCheckedChangeListener { b, v ->
            if (b.isPressed) { selected?.toggle = v; store.save(layout); view.invalidate() }
        }
        selBox.addView(visBox); selBox.addView(toggleBox)
        selBox.addView(btn("Reset this button") {
            val c = selected
            val d = if (c != null) Presets.defaultFor(c.id) else null
            if (c != null && d != null) {
                c.x = d.x; c.y = d.y; c.size = d.size; c.opacity = d.opacity; c.visible = d.visible; c.toggle = false
                store.save(layout); bindSelected(); view.invalidate()
            }
        }.apply { layoutParams = LinearLayout.LayoutParams(-1, -2) })
        p.addView(selBox)

        // layout-wide settings
        p.addView(label("Layout settings", 14f, true))
        slider("Camera sensitivity (horizontal)", 0.2f, 5f, { layout.sensX }, { layout.sensX = it }, p)
        slider("Camera sensitivity (vertical)", 0.2f, 5f, { layout.sensY }, { layout.sensY = it }, p)
        slider("Joystick dead zone", 0f, 0.5f, { layout.deadZone }, { layout.deadZone = it }, p)
        slider("Look-joystick speed", 0.3f, 3f, { layout.lookJoySpeed }, { layout.lookJoySpeed = it }, p)
        val free = CheckBox(this).apply { text = "Free look: drag on empty screen to turn"; setTextColor(Color.WHITE); isChecked = this@ControlsEditorActivity.layout.freeLook }
        free.setOnCheckedChangeListener { b, v -> if (b.isPressed) { layout.freeLook = v; store.save(layout) } }
        refreshers.add { free.isChecked = layout.freeLook }
        p.addView(free)
        val snap = CheckBox(this).apply { text = "Snap to grid while dragging"; setTextColor(Color.WHITE) }
        snap.setOnCheckedChangeListener { _, v -> view.snap = v }
        p.addView(snap)

        p.addView(row(
            btn("Mirror left/right") { Presets.mirror(layout); store.save(layout); view.invalidate() },
            btn("Reset layout") { confirmResetLayout() }
        ))
        val testBtn = btn("Test touches (off)") {}
        testBtn.setOnClickListener {
            val on = view.mode == ControlsView.EDIT
            view.releaseAll()
            view.mode = if (on) ControlsView.TEST else ControlsView.EDIT
            testBtn.text = if (on) "Test touches (ON: try multi-touch)" else "Test touches (off)"
            view.invalidate()
        }
        p.addView(row(testBtn))
        p.addView(row(
            btn("Import (clipboard)") { importLayout() },
            btn("Export / share") { exportLayout() }
        ))
        p.addView(row(btn("Done") { finishEditing() }))
        refreshTitle()
        return p
    }

    private fun refreshTitle() { titleView.text = "Touch controls — layout: " + layout.name }

    private fun bindSelected() {
        val c = selected
        selBox.alpha = if (c == null) 0.4f else 1f
        if (c == null) { selLabel.text = "Selected: none (tap a control)"; return }
        selLabel.text = "Selected: " + c.label
        sizeBar.progress = (((c.size - 0.06f) / 0.44f) * 1000f).toInt().coerceIn(0, 1000)
        opBar.progress = (((c.opacity - 0.1f) / 0.9f) * 1000f).toInt().coerceIn(0, 1000)
        visBox.isChecked = c.visible
        toggleBox.isChecked = c.toggle
        toggleBox.isEnabled = c.kind == KIND_BTN
    }

    private fun setLayout(l: Layout) {
        layout = l
        store.active = l.name
        view.layout = l
        view.selected = null
        selected = null
        for (r in refreshers) r()
        refreshTitle(); bindSelected(); view.invalidate()
    }

    // ---- layout management -------------------------------------------------------------------
    private fun pickLayout() {
        val names = store.names().toTypedArray()
        AlertDialog.Builder(this).setTitle("Choose layout")
            .setItems(names) { _, i -> setLayout(store.load(names[i])) }.show()
    }

    private fun uniqueName(base: String): String {
        val n = store.names()
        if (!n.contains(base)) return base
        var i = 2
        while (n.contains(base + " " + i)) i++
        return base + " " + i
    }

    private fun newFromPreset() {
        val items = Presets.names.map { it } + listOf("Left-handed (mirrored Default)")
        AlertDialog.Builder(this).setTitle("New layout from preset")
            .setItems(items.toTypedArray()) { _, i ->
                val l: Layout
                if (i < Presets.names.size) {
                    l = Presets.make(Presets.names[i])
                    l.name = uniqueName(Presets.names[i])
                } else {
                    l = Presets.make("Default")
                    Presets.mirror(l)
                    l.name = uniqueName("Left-handed")
                }
                store.save(l); setLayout(l)
            }.show()
    }

    private fun duplicate() {
        val l = layout.copyAs(uniqueName(layout.name + " copy"))
        store.save(l); setLayout(l)
    }

    private fun rename() {
        val et = EditText(this); et.setText(layout.name)
        AlertDialog.Builder(this).setTitle("Rename layout").setView(et)
            .setPositiveButton("OK") { _, _ ->
                val n = et.text.toString().trim()
                if (store.rename(layout.name, n)) setLayout(store.load(n))
                else Toast.makeText(this, "Name empty or already used", Toast.LENGTH_SHORT).show()
            }.setNegativeButton("Cancel", null).show()
    }

    private fun deleteLayout() {
        if (store.names().size <= 1) { Toast.makeText(this, "Keep at least one layout", Toast.LENGTH_SHORT).show(); return }
        AlertDialog.Builder(this).setTitle("Delete \"" + layout.name + "\"?")
            .setPositiveButton("Delete") { _, _ ->
                store.delete(layout.name)
                setLayout(store.loadActive())
            }.setNegativeButton("Cancel", null).show()
    }

    private fun confirmResetLayout() {
        AlertDialog.Builder(this).setTitle("Reset this whole layout to the Default preset?")
            .setPositiveButton("Reset") { _, _ ->
                val d = Presets.make("Default")
                d.name = layout.name
                store.save(d); setLayout(d)
            }.setNegativeButton("Cancel", null).show()
    }

    private fun exportLayout() {
        val json = layout.toJson().toString()
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("OpenSpades layout", json))
        Toast.makeText(this, "Layout copied to clipboard", Toast.LENGTH_SHORT).show()
        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, json)
        try { startActivity(Intent.createChooser(send, "Share layout")) } catch (e: Exception) { }
    }

    private fun importLayout() {
        try {
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            val t = cm.primaryClip?.getItemAt(0)?.coerceToText(this)?.toString() ?: ""
            val l = Layout.fromJson(JSONObject(t))
            l.name = uniqueName(l.name)
            store.save(l); setLayout(l)
            Toast.makeText(this, "Imported \"" + l.name + "\"", Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            Toast.makeText(this, "Clipboard does not contain a layout", Toast.LENGTH_LONG).show()
        }
    }

    private fun finishEditing() {
        view.releaseAll()
        store.save(layout)
        store.active = layout.name
        finish()
    }

    override fun onPause() {
        super.onPause()
        view.releaseAll()
        store.save(layout)
        store.active = layout.name
    }
}

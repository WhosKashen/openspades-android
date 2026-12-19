package org.openspades.android

import android.content.Context
import android.view.KeyEvent
import org.json.JSONArray
import org.json.JSONObject

const val K_MOUSE_L = -1
const val K_MOUSE_R = -2
const val KIND_MOVE = 0
const val KIND_LOOK = 1
const val KIND_BTN = 2

/** One on-screen control. x/y are the centre as a fraction of the screen, size is a fraction of the screen height. */
class Ctl(
    val id: String, val kind: Int, var label: String, var key: Int,
    var x: Float, var y: Float, var size: Float,
    var opacity: Float = 0.6f, var visible: Boolean = true, var toggle: Boolean = false
) {
    fun copy() = Ctl(id, kind, label, key, x, y, size, opacity, visible, toggle)

    fun toJson(): JSONObject = JSONObject()
        .put("id", id).put("x", x.toDouble()).put("y", y.toDouble()).put("size", size.toDouble())
        .put("opacity", opacity.toDouble()).put("visible", visible).put("toggle", toggle)
}

class Layout(
    var name: String, val ctls: MutableList<Ctl>,
    var deadZone: Float = 0.15f, var sensX: Float = 1.5f, var sensY: Float = 1.5f,
    var lookJoySpeed: Float = 1.0f, var freeLook: Boolean = true
) {
    fun find(id: String): Ctl? = ctls.firstOrNull { it.id == id }

    fun copyAs(newName: String): Layout =
        Layout(newName, ctls.map { it.copy() }.toMutableList(), deadZone, sensX, sensY, lookJoySpeed, freeLook)

    fun toJson(): JSONObject {
        val arr = JSONArray()
        for (c in ctls) arr.put(c.toJson())
        return JSONObject().put("name", name).put("deadZone", deadZone.toDouble())
            .put("sensX", sensX.toDouble()).put("sensY", sensY.toDouble())
            .put("lookJoySpeed", lookJoySpeed.toDouble()).put("freeLook", freeLook).put("controls", arr)
    }

    companion object {
        /** Values missing from the JSON (older saves) come from the Default preset, so new controls still appear. */
        fun fromJson(o: JSONObject): Layout {
            val l = Presets.make("Default")
            l.name = o.optString("name", "Layout")
            l.deadZone = o.optDouble("deadZone", l.deadZone.toDouble()).toFloat()
            l.sensX = o.optDouble("sensX", l.sensX.toDouble()).toFloat()
            l.sensY = o.optDouble("sensY", l.sensY.toDouble()).toFloat()
            l.lookJoySpeed = o.optDouble("lookJoySpeed", l.lookJoySpeed.toDouble()).toFloat()
            l.freeLook = o.optBoolean("freeLook", true)
            val arr = o.optJSONArray("controls")
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val j = arr.optJSONObject(i) ?: continue
                    val c = l.find(j.optString("id")) ?: continue
                    c.x = j.optDouble("x", c.x.toDouble()).toFloat().coerceIn(0f, 1f)
                    c.y = j.optDouble("y", c.y.toDouble()).toFloat().coerceIn(0f, 1f)
                    c.size = j.optDouble("size", c.size.toDouble()).toFloat().coerceIn(0.05f, 0.6f)
                    c.opacity = j.optDouble("opacity", c.opacity.toDouble()).toFloat().coerceIn(0.1f, 1f)
                    c.visible = j.optBoolean("visible", c.visible)
                    c.toggle = j.optBoolean("toggle", c.toggle)
                }
            }
            return l
        }
    }
}

object Presets {
    val names = listOf("Default", "Beginner", "Compact", "Advanced")

    private class D(val id: String, val kind: Int, val label: String, val key: Int,
                    val x: Float, val y: Float, val size: Float, val vis: Boolean)

    private fun base(): List<D> = listOf(
        D("move", KIND_MOVE, "Move", 0, 0.14f, 0.68f, 0.40f, true),
        D("look", KIND_LOOK, "Look", 0, 0.62f, 0.68f, 0.30f, false),
        D("fire", KIND_BTN, "Fire", K_MOUSE_L, 0.90f, 0.60f, 0.22f, true),
        D("aim", KIND_BTN, "Aim", K_MOUSE_R, 0.77f, 0.46f, 0.16f, true),
        D("jump", KIND_BTN, "Jump", KeyEvent.KEYCODE_SPACE, 0.77f, 0.78f, 0.16f, true),
        D("crouch", KIND_BTN, "Crouch", KeyEvent.KEYCODE_CTRL_LEFT, 0.64f, 0.88f, 0.13f, true),
        D("reload", KIND_BTN, "Reload", KeyEvent.KEYCODE_R, 0.92f, 0.30f, 0.13f, true),
        D("sprint", KIND_BTN, "Sprint", KeyEvent.KEYCODE_SHIFT_LEFT, 0.14f, 0.36f, 0.13f, true),
        D("spade", KIND_BTN, "Spade", KeyEvent.KEYCODE_1, 0.36f, 0.09f, 0.10f, true),
        D("block", KIND_BTN, "Block", KeyEvent.KEYCODE_2, 0.45f, 0.09f, 0.10f, true),
        D("gun", KIND_BTN, "Gun", KeyEvent.KEYCODE_3, 0.54f, 0.09f, 0.10f, true),
        D("grenade", KIND_BTN, "Nade", KeyEvent.KEYCODE_4, 0.63f, 0.09f, 0.10f, true),
        D("chat", KIND_BTN, "Chat", KeyEvent.KEYCODE_T, 0.07f, 0.11f, 0.10f, true),
        D("scoreboard", KIND_BTN, "Score", KeyEvent.KEYCODE_TAB, 0.86f, 0.11f, 0.10f, true),
        D("menu", KIND_BTN, "Menu", KeyEvent.KEYCODE_ESCAPE, 0.95f, 0.11f, 0.10f, true),
        D("fire2", KIND_BTN, "Fire 2", K_MOUSE_L, 0.30f, 0.62f, 0.16f, false),
        D("teamchat", KIND_BTN, "Team", KeyEvent.KEYCODE_Y, 0.16f, 0.11f, 0.10f, false),
        D("map", KIND_BTN, "Map", KeyEvent.KEYCODE_M, 0.25f, 0.11f, 0.10f, false),
        D("flash", KIND_BTN, "Light", KeyEvent.KEYCODE_F, 0.30f, 0.26f, 0.10f, false),
        D("color", KIND_BTN, "Color", KeyEvent.KEYCODE_E, 0.70f, 0.30f, 0.10f, false),
        D("sneak", KIND_BTN, "Sneak", KeyEvent.KEYCODE_V, 0.30f, 0.80f, 0.11f, false),
        D("limbo", KIND_BTN, "Limbo", KeyEvent.KEYCODE_L, 0.40f, 0.26f, 0.10f, false)
    )

    fun make(preset: String): Layout {
        val scale = when (preset) { "Beginner" -> 1.25f; "Compact" -> 0.8f; else -> 1f }
        val opacity = if (preset == "Compact") 0.5f else 0.6f
        val beginnerOn = setOf("move", "fire", "aim", "jump", "crouch", "reload", "spade", "block", "gun", "chat", "scoreboard", "menu")
        val list = base().map { d ->
            val vis = when (preset) {
                "Beginner" -> d.id in beginnerOn
                "Advanced" -> d.id != "look"
                else -> d.vis
            }
            var x = d.x; var y = d.y
            if (preset == "Compact") {
                // pull everything a little towards the corners
                x = if (x < 0.5f) x * 0.85f else 1f - (1f - x) * 0.85f
                y = if (y < 0.5f) y * 0.9f else 1f - (1f - y) * 0.85f
            }
            Ctl(d.id, d.kind, d.label, d.key, x, y, (d.size * scale).coerceAtMost(0.6f), opacity, vis, false)
        }.toMutableList()
        val sens = if (preset == "Beginner") 1.2f else 1.5f
        return Layout(preset, list, 0.15f, sens, sens, 1.0f, true)
    }

    /** Fresh default values for one control (used by "reset this button"). */
    fun defaultFor(id: String): Ctl? = make("Default").find(id)

    fun mirror(l: Layout) { for (c in l.ctls) c.x = 1f - c.x }
}

/** Layouts are saved on every change (SharedPreferences writes are atomic and backed up by Android). */
class ControlStore(ctx: Context) {
    private val prefs = ctx.getSharedPreferences("controls", Context.MODE_PRIVATE)

    fun names(): List<String> {
        val raw = prefs.getString("names", null)
        val out = ArrayList<String>()
        if (raw != null) try {
            val a = JSONArray(raw)
            for (i in 0 until a.length()) out.add(a.getString(i))
        } catch (e: Exception) { }
        if (out.isEmpty()) {
            val d = Presets.make("Default")
            save(d)
            return listOf(d.name)
        }
        return out
    }

    var active: String
        get() = prefs.getString("active", "Default") ?: "Default"
        set(v) { prefs.edit().putString("active", v).apply() }

    fun load(name: String): Layout {
        val raw = prefs.getString("layout:" + name, null)
        if (raw != null) try { return Layout.fromJson(JSONObject(raw)).also { it.name = name } } catch (e: Exception) { }
        return Presets.make("Default").also { it.name = name }
    }

    fun loadActive(): Layout {
        val n = names()
        val a = if (n.contains(active)) active else n[0]
        return load(a)
    }

    fun save(l: Layout) {
        val n = ArrayList<String>()
        val raw = prefs.getString("names", null)
        if (raw != null) try {
            val a = JSONArray(raw)
            for (i in 0 until a.length()) n.add(a.getString(i))
        } catch (e: Exception) { }
        if (!n.contains(l.name)) n.add(l.name)
        val arr = JSONArray()
        for (s in n) arr.put(s)
        prefs.edit().putString("layout:" + l.name, l.toJson().toString()).putString("names", arr.toString()).apply()
    }

    fun delete(name: String) {
        val n = names().filter { it != name }
        val arr = JSONArray()
        for (s in n) arr.put(s)
        prefs.edit().remove("layout:" + name).putString("names", arr.toString()).apply()
        if (n.isEmpty()) save(Presets.make("Default"))
        if (active == name) active = names()[0]
    }

    fun rename(old: String, new: String): Boolean {
        if (new.isBlank() || names().contains(new)) return false
        val l = load(old)
        val arr = JSONArray()
        for (s in names()) arr.put(if (s == old) new else s)
        prefs.edit().remove("layout:" + old).putString("names", arr.toString()).apply()
        l.name = new
        save(l)
        if (active == old) active = new
        return true
    }
}

package org.openspades.android

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.io.File
import java.util.zip.ZipInputStream
import kotlin.concurrent.thread

/**
 * Dark launcher. Game data is NOT bundled (the Nonfree pak is not redistributable): the user imports
 * their own legally obtained OpenSpades-0.1.3-Windows.zip; we copy only the .pak files and PackageInfo.json from its Resources folder.
 */
class LauncherActivity : Activity() {
    private lateinit var status: TextView
    private lateinit var play: Button
    private val reqImport = 1

    private val resDir get() = File(filesDir, "Resources")
    private val userDir get() = File(filesDir, "UserResources")

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private lateinit var layoutInfo: TextView
    private val store by lazy { ControlStore(this) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(Color.parseColor("#0f1115"))
            setPadding(dp(24), dp(16), dp(24), dp(16))
        }
        // left: title, status, Play
        val left = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, -1, 1f).apply { rightMargin = dp(16) }
        }
        left.addView(TextView(this).apply {
            text = "OpenSpades"; textSize = 32f; setTextColor(Color.WHITE); typeface = Typeface.DEFAULT_BOLD
        })
        left.addView(TextView(this).apply {
            text = "v0.1.3 \u2022 native Android ARM64 port"; setTextColor(Color.parseColor("#8b93a1")); setPadding(0, 0, 0, dp(16))
        })
        status = TextView(this).apply { setTextColor(Color.parseColor("#c9d1d9")); textSize = 14f; setPadding(0, 0, 0, dp(6)) }
        layoutInfo = TextView(this).apply { setTextColor(Color.parseColor("#8b93a1")); textSize = 13f; setPadding(0, 0, 0, dp(16)) }
        left.addView(status)
        left.addView(layoutInfo)
        play = button("Play") { startGame() }
        play.textSize = 20f
        play.minimumHeight = dp(64)
        left.addView(play)
        root.addView(left)

        // right: sections
        val right = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        right.addView(button("Touch Controls") { startActivity(Intent(this, ControlsEditorActivity::class.java)) })
        right.addView(button("Game Files") { showGameFiles() })
        right.addView(button("Display / Resolution") { showDisplay() })
        right.addView(button("Diagnostics") { showDiagnostics() })
        right.addView(button("Share logs") { shareLogs() })
        right.addView(button("Exit") { exitApp() })
        root.addView(ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(0, -1, 1f)
            addView(right)
        })
        setContentView(root)
    }

    private fun startGame() {
        if (!dataOk()) {
            Toast.makeText(this, "Game files are missing. Open Game Files first.", Toast.LENGTH_LONG).show()
            showGameFiles()
            return
        }
        installOverridePak()
        startActivity(Intent(this, GameActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP))
    }

    /**
     * Our modified in-game Preferences screen (Graphics tab with motion blur and FPS counter, working Misc tab)
     * ships inside the APK as pak900-Android.pak. It is copied next to the game data; the engine gives the higher
     * pak number priority. Our own file, so it is simply refreshed whenever it differs.
     */
    private fun installOverridePak() {
        try {
            val bytes = assets.open("pak900-Android.pak").use { it.readBytes() }
            val dst = File(resDir, "pak900-Android.pak")
            if (dst.exists() && dst.length() == bytes.size.toLong() && dst.readBytes().contentEquals(bytes)) return
            resDir.mkdirs()
            val tmp = File(resDir, "pak900-Android.pak.tmp")
            tmp.writeBytes(bytes)
            if (!tmp.renameTo(dst)) { dst.writeBytes(bytes); tmp.delete() }
        } catch (e: Exception) {
            android.util.Log.e("openspades", "could not install pak900-Android.pak", e)
        }
    }

    override fun onResume() {
        super.onResume(); archiveLog(); refresh()
        if (fatalFile.exists() && (fatalDialog == null || fatalDialog?.isShowing != true)) showFatal()
    }

    override fun onDestroy() {
        try { fatalDialog?.dismiss() } catch (e: Exception) { }
        fatalDialog = null
        super.onDestroy()
    }

    // ---- fatal error screen ------------------------------------------------------------------
    // The native engine writes UserResources/fatal.txt and returns from SDL_main, so GameActivity
    // finishes and the launcher comes back to the front. The marker survives until the user exits,
    // so a fatal error is never swallowed, and the log is archived (not deleted) first.
    private val fatalFile get() = File(userDir, "fatal.txt")
    private var fatalDialog: android.app.AlertDialog? = null

    private fun failedStage(): String {
        return try {
            val log = File(userDir, "SystemMessages.log")
            if (!log.exists()) return "(no log)"
            val lines = log.readLines()
            val shader = lines.lastOrNull { it.contains("SHADER COMPILE FAILED") || it.contains("PROGRAM LINK FAILED") }
            if (shader != null) return shader
            val progress = Regex("(Starting|Initializ|Loading|Creating|Registering|Building|allocated|Created|compiled|linked)")
            val fatalIdx = lines.indexOfLast { it.contains("Terminating due to the fatal error") || it.contains("Unhandled exception") }
            val upTo = if (fatalIdx >= 0) lines.subList(0, fatalIdx) else lines
            upTo.lastOrNull { progress.containsMatchIn(it) } ?: "(unknown)"
        } catch (e: Exception) { "(unreadable)" }
    }

    private fun showFatal() {
        archiveLog()
        val msg = try { fatalFile.readText().trim() } catch (e: Exception) { "(unreadable)" }
        val tv = TextView(this).apply {
            text = "OpenSpades stopped because of a fatal error.\n\nError:\n" + msg +
                "\n\nStartup stage that failed:\n" + failedStage() +
                "\n\nThe full log is kept. Nothing restarts automatically."
            setTextIsSelectable(true); setPadding(40, 24, 40, 24); textSize = 13f
        }
        val sv = ScrollView(this)
        sv.addView(tv)
        fatalDialog = android.app.AlertDialog.Builder(this)
            .setTitle("Fatal error")
            .setView(sv)
            .setCancelable(true)
            .setOnCancelListener { exitToHome() } // Back button = Exit to Android launcher
            .setPositiveButton("Exit to Android Launcher", null)
            .setNeutralButton("View Diagnostics", null)
            .setNegativeButton("Export Diagnostic Report", null)
            .create()
        fatalDialog?.setOnShowListener { d ->
            val dlg = d as android.app.AlertDialog
            // Listeners set here so that View/Export do not dismiss the fatal screen.
            dlg.getButton(android.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener { dlg.setOnCancelListener(null); dlg.dismiss(); exitToHome() }
            dlg.getButton(android.app.AlertDialog.BUTTON_NEUTRAL).setOnClickListener { showDiagnostics() }
            dlg.getButton(android.app.AlertDialog.BUTTON_NEGATIVE).setOnClickListener { exportReportZip() }
        }
        fatalDialog?.show()
    }

    private fun archiveFatalMarker() {
        try {
            if (fatalFile.exists()) {
                reportsDir.mkdirs()
                fatalFile.copyTo(File(reportsDir, "fatal-" + System.currentTimeMillis() + ".txt"), true)
                fatalFile.delete()
            }
        } catch (e: Exception) { }
    }

    // Sends the user to the Android home screen and removes this task. Nothing is relaunched.
    private fun exitToHome() {
        archiveLog()
        archiveFatalMarker()
        try {
            startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: Exception) { }
        exitApp()
    }

    // Closes the launcher without leaving a game activity behind. The game runs in this same
    // process; once it has returned from SDL_main there is nothing left to stop.
    private fun exitApp() {
        archiveLog()
        try { fatalDialog?.dismiss() } catch (e: Exception) { }
        finishAndRemoveTask()
    }

    private fun button(label: String, onClick: () -> Unit) = Button(this).apply {
        text = label; setTextColor(Color.WHITE); setBackgroundColor(Color.parseColor("#2a6df4"))
        isAllCaps = false; gravity = Gravity.CENTER; textSize = 16f
        minimumHeight = dp(52)
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) }
        setOnClickListener { onClick() }
    }

    private fun dataOk() = GameFiles.allInstalled(resDir)

    private fun refresh() {
        val have = GameFiles.REQUIRED.count { File(resDir, it.name).exists() }
        status.text = if (dataOk())
            "Game files: installed (" + have + "/" + GameFiles.REQUIRED.size + ")"
        else
            "Game files: MISSING (" + have + "/" + GameFiles.REQUIRED.size + "). Open Game Files to download them."
        layoutInfo.text = "Touch layout: " + store.active + "\nResolution: " + DisplayPrefs.describe(this)
        play.isEnabled = dataOk(); play.alpha = if (dataOk()) 1f else 0.4f
    }

    private fun pickZip() {
        startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE); type = "*/*"
        }, reqImport)
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        val uri: Uri = data?.data ?: return
        if (requestCode != reqImport || resultCode != RESULT_OK) return
        status.text = "Importing\u2026"
        thread {
            val msg = try {
                contentResolver.openInputStream(uri)!!.use { GameFiles.install(it, resDir, File(filesDir, "Resources.backup")) { } }
            } catch (e: Exception) { "Import failed: " + e.message }
            runOnUiThread { Toast.makeText(this, msg, Toast.LENGTH_LONG).show(); refresh(); gfRefresh?.invoke() }
        }
    }

    // ---- Display / resolution -----------------------------------------------------------------
    private fun showDisplay() {
        val ll = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(8), dp(20), dp(4)) }
        val group = android.widget.RadioGroup(this)
        val curW = DisplayPrefs.width(this)
        val curH = DisplayPrefs.height(this)
        var matched = -1
        for ((i, p) in DisplayPrefs.PRESETS.withIndex()) {
            val rb = android.widget.RadioButton(this).apply { text = p.label; id = 1000 + i }
            group.addView(rb)
            if (p.w == curW && p.h == curH) matched = i
        }
        val customId = 2000
        group.addView(android.widget.RadioButton(this).apply { text = "Custom width x height"; id = customId })
        group.check(if (matched >= 0) 1000 + matched else customId)
        val wBox = EditText(this).apply { hint = "width"; inputType = android.text.InputType.TYPE_CLASS_NUMBER; setText(if (curW > 0) curW.toString() else "") }
        val hBox = EditText(this).apply { hint = "height"; inputType = android.text.InputType.TYPE_CLASS_NUMBER; setText(if (curH > 0) curH.toString() else "") }
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        row.addView(wBox, LinearLayout.LayoutParams(0, -2, 1f))
        row.addView(TextView(this).apply { text = " x " })
        row.addView(hBox, LinearLayout.LayoutParams(0, -2, 1f))
        val keep = android.widget.CheckBox(this).apply { text = "Keep aspect ratio (black bars instead of stretching)"; isChecked = DisplayPrefs.keepAspect(this@LauncherActivity) }
        val note = TextView(this).apply {
            textSize = 12f
            text = "Lower resolution = faster. Takes effect the next time you press Play. 1920 x 720 is an ultra-wide 8:3 shape; " +
                "a real 4:3 picture is 960 x 720. Allowed range 320 x 240 to 4096 x 4096."
        }
        ll.addView(group); ll.addView(row); ll.addView(keep); ll.addView(note)
        val sv = ScrollView(this); sv.addView(ll)
        android.app.AlertDialog.Builder(this).setTitle("Display / Resolution").setView(sv)
            .setPositiveButton("Save") { _, _ ->
                val id = group.checkedRadioButtonId
                var w = 0
                var h = 0
                if (id in 1000 until 1000 + DisplayPrefs.PRESETS.size) {
                    w = DisplayPrefs.PRESETS[id - 1000].w; h = DisplayPrefs.PRESETS[id - 1000].h
                } else {
                    w = wBox.text.toString().toIntOrNull() ?: 0
                    h = hBox.text.toString().toIntOrNull() ?: 0
                    if (w in 1..4096 && h in 1..4096 && (w < 320 || h < 240)) { w = 0; h = 0 }
                    if (w > 4096 || h > 4096) { w = 4096.coerceAtMost(w); h = 4096.coerceAtMost(h) }
                }
                DisplayPrefs.save(this, w, h, keep.isChecked)
                refresh()
                Toast.makeText(this, "Saved: " + DisplayPrefs.describe(this), Toast.LENGTH_SHORT).show()
            }.setNegativeButton("Cancel", null).show()
    }

    // ---- Game Files (download / import / verify) ----------------------------------------------
    private var gfRefresh: (() -> Unit)? = null
    @Volatile private var cancelDl = false
    @Volatile private var downloading = false

    private fun fmtMB(b: Long) = String.format("%.1f MB", b / 1048576.0)

    private fun showGameFiles() {
        val ll = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(12), dp(20), dp(4)) }
        val list = TextView(this).apply { textSize = 12f; typeface = Typeface.MONOSPACE; text = "Checking files\u2026" }
        val bar = android.widget.ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply { max = 1000 }
        val info = TextView(this).apply { textSize = 12f; text = "" }
        val sources = TextView(this).apply {
            textSize = 11f
            text = "Source: official OpenSpades 0.1.3 release archive (" + GameFiles.SOURCES[0] + "). " +
                "Only the .pak files and PackageInfo.json are extracted, then checked against the release SHA-256."
        }
        val dlBtn = Button(this).apply { isAllCaps = false; text = "Download" }
        val impBtn = Button(this).apply { isAllCaps = false; text = "Import zip\u2026" }
        val verBtn = Button(this).apply { isAllCaps = false; text = "Verify" }
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        for (b in listOf(dlBtn, impBtn, verBtn)) row.addView(b, LinearLayout.LayoutParams(0, -2, 1f))
        ll.addView(list); ll.addView(bar); ll.addView(info); ll.addView(row); ll.addView(sources)
        val sv = ScrollView(this); sv.addView(ll)

        fun verify() {
            list.text = "Checking files\u2026"
            thread {
                val st = try { GameFiles.check(resDir) } catch (e: Exception) { null }
                runOnUiThread {
                    if (st == null) { list.text = "Could not read files"; return@runOnUiThread }
                    val sb = StringBuilder()
                    for (x in st) {
                        val s = when (x.state) {
                            GameFiles.State.VERIFIED -> "OK (verified)"
                            GameFiles.State.MISSING -> "MISSING"
                            GameFiles.State.CORRUPT -> "DIFFERENT from v0.1.3 release"
                        }
                        sb.append(x.asset.name).append("\n   ").append(fmtMB(x.bytes)).append("  ").append(s).append("\n")
                    }
                    list.text = sb.toString()
                    refresh()
                }
            }
        }
        gfRefresh = { verify() }
        verify()

        dlBtn.setOnClickListener {
            if (downloading) { cancelDl = true; info.text = "Cancelling\u2026"; return@setOnClickListener }
            downloading = true; cancelDl = false
            dlBtn.text = "Cancel"
            thread { runDownload(bar, info) { runOnUiThread { downloading = false; dlBtn.text = "Download"; verify() } } }
        }
        impBtn.setOnClickListener { pickZip() }
        verBtn.setOnClickListener { verify() }

        android.app.AlertDialog.Builder(this).setTitle("Game Files").setView(sv)
            .setPositiveButton("Close", null)
            .setOnDismissListener { gfRefresh = null }
            .show()
    }

    private fun runDownload(bar: android.widget.ProgressBar, info: TextView, done: () -> Unit) {
        fun ui(f: () -> Unit) = runOnUiThread { f() }
        val part = File(cacheDir, "OpenSpades-0.1.3-Windows.zip.part")
        var ok = false
        var err = ""
        for (url in GameFiles.SOURCES) {
            var attempt = 0
            while (attempt < 3 && !ok && !cancelDl) {
                attempt++
                try {
                    GameFiles.download(url, part, { cancelDl }) { p ->
                        ui {
                            if (p.total > 0) bar.progress = (p.done * 1000 / p.total).toInt()
                            val pct = if (p.total > 0) (p.done * 100 / p.total).toString() + "%" else "?"
                            info.text = p.text + " " + pct + "  " + fmtMB(p.done) + " / " +
                                (if (p.total > 0) fmtMB(p.total) else "?") + "  " + String.format("%.2f MB/s", p.bytesPerSec / 1048576.0)
                        }
                    }
                    ok = true
                } catch (c: GameFiles.Cancelled) {
                    err = "Cancelled (partial download kept, it will resume)"
                    break
                } catch (e: Exception) {
                    err = e.message ?: e.toString()
                    ui { info.text = "Attempt " + attempt + " failed: " + err + (if (attempt < 3) " - retrying\u2026" else "") }
                    try { Thread.sleep(1500) } catch (x: InterruptedException) { }
                }
            }
            if (ok || cancelDl) break
            part.delete() // different server next: do not mix partial files
        }
        if (!ok) {
            ui { info.text = "Not downloaded: " + err + ". You can retry, or use Import zip with your own OpenSpades-0.1.3-Windows.zip." }
            done(); return
        }
        ui { info.text = "Verifying download\u2026" }
        val zipHash = try { GameFiles.sha256(part) } catch (e: Exception) { "" }
        if (zipHash != GameFiles.ZIP_SHA256) {
            part.delete()
            ui { info.text = "Downloaded file does not match the official v0.1.3 archive (SHA-256 differs). Nothing was installed. Retry, or use Import zip." }
            done(); return
        }
        ui { info.text = "Installing\u2026" }
        val msg = try {
            part.inputStream().use { ins: java.io.InputStream ->
                GameFiles.install(ins, resDir, File(filesDir, "Resources.backup")) { m: String -> ui { info.text = m } }
            }
        } catch (e: Exception) { "Install failed: " + e.message }
        part.delete()
        ui { info.text = msg; bar.progress = 1000 }
        done()
    }

    private val reportsDir get() = File(userDir, "reports")

    private fun archiveLog() {
        try {
            val log = File(userDir, "SystemMessages.log")
            if (!log.exists() || log.length() == 0L) return
            val prefs = getSharedPreferences("diag", MODE_PRIVATE)
            val stamp = log.lastModified()
            if (prefs.getLong("archived", 0L) == stamp) return
            reportsDir.mkdirs()
            log.copyTo(File(reportsDir, "SystemMessages-" + stamp + ".log"), true)
            prefs.edit().putLong("archived", stamp).apply()
            val all = reportsDir.listFiles()?.sortedBy { it.name } ?: emptyList()
            if (all.size > 10) for (f in all.take(all.size - 10)) f.delete()
        } catch (e: Exception) {
        }
    }

    private fun latestError(): String {
        val log = File(userDir, "SystemMessages.log")
        if (!log.exists()) return "(no log yet)"
        val lines = log.readLines()
        val fatal = lines.indexOfLast { it.contains("Terminating due to the fatal error") }
        if (fatal >= 0) return lines.subList(fatal, minOf(lines.size, fatal + 8)).joinToString("\n")
        val re = Regex("(ERR|Error|error|FATAL|Fatal|FAILED|GL ERROR)")
        return lines.lastOrNull { re.containsMatchIn(it) } ?: "(no error line in the latest log)"
    }

    private fun diagnosticsSummary(): String {
        val sb = StringBuilder()
        try {
            val pi = packageManager.getPackageInfo(packageName, 0)
            sb.append("APK installed/updated: ").append(java.util.Date(pi.lastUpdateTime).toString()).append("\n")
        } catch (e: Exception) {
        }
        sb.append("Android ${android.os.Build.VERSION.RELEASE} (API ${android.os.Build.VERSION.SDK_INT})\n")
        sb.append("Device: ${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}\n")
        sb.append("ABI: ${android.os.Build.SUPPORTED_ABIS.joinToString()}\n")
        val log = File(userDir, "SystemMessages.log")
        sb.append("Log size: ").append(if (log.exists()) log.length() else 0L).append(" bytes\n")
        val archived = reportsDir.listFiles()?.size ?: 0
        sb.append("Archived earlier runs: ").append(archived).append("\n\n")
        if (log.exists()) {
            val lines = log.readLines()
            val gpu = Regex("\\[SDLGLDevice\\.cpp:\\d+\\] (Vendor|Name|Version|Shading Language Version):")
            sb.append("GPU / OpenGL:\n")
            for (l in lines.filter { gpu.containsMatchIn(it) }.take(4)) sb.append("  ").append(l).append("\n")
            val progress = Regex("(Starting|Initializ|Loading|Creating|Registering|Building|allocated|Created|compiled|linked)")
            val last = lines.lastOrNull { progress.containsMatchIn(it) }
            sb.append("\nLast progress line:\n  ").append(last ?: "(none)").append("\n")
            sb.append("Last log line:\n  ").append(lines.lastOrNull { it.isNotBlank() } ?: "(none)").append("\n")
            val glErrs = lines.count { it.contains("GL ERROR") }
            sb.append("GL error lines logged: ").append(glErrs).append("\n")
        }
        sb.append("\nLatest error:\n").append(latestError()).append("\n")
        sb.append("\nPrevious process exit info:\n").append(exitReasons())
        return sb.toString()
    }

    private fun showDiagnostics() {
        archiveLog()
        val tv = TextView(this).apply {
            text = diagnosticsSummary()
            setTextIsSelectable(true)
            setPadding(40, 24, 40, 24)
            textSize = 12f
            typeface = Typeface.MONOSPACE
        }
        val sv = ScrollView(this)
        sv.addView(tv)
        android.app.AlertDialog.Builder(this)
            .setTitle("Diagnostics")
            .setView(sv)
            .setPositiveButton("Export report (ZIP)") { _, _ -> exportReportZip() }
            .setNeutralButton("Copy latest error") { _, _ -> copyLatestError() }
            .setNegativeButton("Clear old reports") { _, _ -> clearReports() }
            .show()
    }

    private fun copyLatestError() {
        val cm = getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
        cm.setPrimaryClip(android.content.ClipData.newPlainText("OpenSpades error", latestError()))
        Toast.makeText(this, "Latest error copied", Toast.LENGTH_SHORT).show()
    }

    private fun clearReports() {
        reportsDir.listFiles()?.forEach { it.delete() }
        getSharedPreferences("diag", MODE_PRIVATE).edit().remove("archived").apply()
        Toast.makeText(this, "Old reports cleared", Toast.LENGTH_SHORT).show()
    }

    // Writes a ZIP with everything needed to diagnose a problem into Downloads (no ADB / root).
    private fun exportReportZip() {
        try {
            archiveLog()
            val name = "OpenSpades-report-" + (System.currentTimeMillis() / 1000) + ".zip"
            val out: java.io.OutputStream
            val where: String
            if (android.os.Build.VERSION.SDK_INT >= 29) {
                val values = android.content.ContentValues()
                values.put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME, name)
                values.put(android.provider.MediaStore.MediaColumns.MIME_TYPE, "application/zip")
                values.put(android.provider.MediaStore.MediaColumns.RELATIVE_PATH, android.os.Environment.DIRECTORY_DOWNLOADS)
                val uri = contentResolver.insert(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                    ?: throw java.io.IOException("could not create file in Downloads")
                out = contentResolver.openOutputStream(uri) ?: throw java.io.IOException("could not open output")
                where = "Downloads/" + name
            } else {
                val f = File(getExternalFilesDir(null), name)
                out = f.outputStream()
                where = f.absolutePath
            }
            val log = File(userDir, "SystemMessages.log")
            val logLines = if (log.exists()) log.readLines() else emptyList<String>()
            java.util.zip.ZipOutputStream(out).use { zip ->
                fun add(entry: String, bytes: ByteArray) {
                    zip.putNextEntry(java.util.zip.ZipEntry(entry))
                    zip.write(bytes)
                    zip.closeEntry()
                }
                val sb = StringBuilder()
                sb.append(diagnosticsSummary()).append("\n== crash-related logcat ==\n").append(crashLogcat())
                add("report.txt", sb.toString().toByteArray())
                if (log.exists()) add("SystemMessages.log", log.readBytes())
                val stage = Regex("(Starting|Initializ|Loading|Creating|Registering|Building|starting|allocated|Created|compiled|linked|Terminating)")
                add("startup-stages.txt", logLines.filter { stage.containsMatchIn(it) }.joinToString("\n").toByteArray())
                val gl = Regex("(SDLGLDevice|GL ERROR|TexImage|GLRenderer|GLProgram|Shader|shader)")
                add("opengl.txt", logLines.filter { gl.containsMatchIn(it) }.joinToString("\n").toByteArray())
                val first = logLines.indexOfFirst { it.contains("SHADER COMPILE FAILED") || it.contains("PROGRAM LINK FAILED") }
                if (first >= 0) {
                    val tail = Regex("(SHADER|PROGRAM LINK FAILED|\\d+ (>>|  )\\| )")
                    val last = logLines.indexOfLast { tail.containsMatchIn(it) }
                    add("shader-failures.txt", logLines.subList(first, maxOf(first + 1, last + 1)).joinToString("\n").toByteArray())
                }
                if (fatalFile.exists()) add("fatal.txt", fatalFile.readBytes())
                reportsDir.listFiles()?.sortedBy { it.name }?.forEach { add("earlier-runs/" + it.name, it.readBytes()) }
            }
            Toast.makeText(this, "Saved to " + where, Toast.LENGTH_LONG).show()
        } catch (e: Exception) {
            Toast.makeText(this, "Export failed: " + e.toString(), Toast.LENGTH_LONG).show()
        }
    }

    private fun printableRuns(b: ByteArray, minLen: Int): List<String> {
        val out = ArrayList<String>()
        val cur = StringBuilder()
        for (x in b) {
            val c = x.toInt() and 0xff
            if (c in 32..126) {
                cur.append(c.toChar())
            } else {
                if (cur.length >= minLen) out.add(cur.toString())
                cur.setLength(0)
            }
        }
        if (cur.length >= minLen) out.add(cur.toString())
        return out
    }

    // Why did the previous process die? (Android 11+). For native crashes the system keeps a
    // tombstone; we print the reason, the signal and the readable strings (libs, function names).
    private fun exitReasons(): String {
        if (android.os.Build.VERSION.SDK_INT < 30) return "(needs Android 11+)\n"
        val sb = StringBuilder()
        try {
            val am = getSystemService(android.content.Context.ACTIVITY_SERVICE) as android.app.ActivityManager
            val list = am.getHistoricalProcessExitReasons(packageName, 0, 4)
            for (info in list) {
                sb.append("reason=").append(info.reason)
                    .append(" status=").append(info.status)
                    .append(" process=").append(info.processName)
                    .append(" time=").append(info.timestamp)
                    .append(" desc=").append(info.description).append("\n")
                // reason 5 = CRASH (Java), 4 = CRASH_NATIVE
                if (info.reason == 4) {
                    val ins = info.traceInputStream
                    if (ins != null) {
                        val bytes = ins.use { it.readBytes() }
                        sb.append("  native crash trace (readable strings):\n")
                        for (r in printableRuns(bytes, 6).take(120)) sb.append("    ").append(r).append("\n")
                    }
                }
            }
        } catch (e: Exception) {
            sb.append("exit info unavailable: ").append(e.toString()).append("\n")
        }
        return sb.toString()
    }

    private fun crashLogcat(): String {
        val keep = Regex("(Fatal signal|SIGSEGV|SIGABRT|SIGBUS|SIGILL|backtrace|Abort message|AndroidRuntime|FATAL EXCEPTION|libmain|libopenal|libSDL2|openspades|SDL|OpenAL|\\sF\\s|\\sE\\s)")
        val noise = Regex("(AppResolutionTuner|TranClassInfo|os\\.SingleLice|os\\.LiceInfo|Tran[A-Z]|mali_gralloc|CompatibilityChangeReporter)")
        return try {
            val pb = ProcessBuilder("logcat", "-d", "-b", "all", "-v", "threadtime")
            pb.redirectErrorStream(true)
            val p = pb.start()
            val lines = p.inputStream.bufferedReader().readLines()
            val picked = lines.filter { keep.containsMatchIn(it) && !noise.containsMatchIn(it) }
            picked.takeLast(500).joinToString("\n") + "\n"
        } catch (e: Exception) {
            "logcat unavailable: " + e.message + "\n"
        }
    }

    private fun shareLogs() {
        val sb = StringBuilder()
        sb.append("== OpenSpades Android diagnostics ==\n")
        try {
            val pi = packageManager.getPackageInfo(packageName, 0)
            sb.append("installed apk updated at: ").append(java.util.Date(pi.lastUpdateTime).toString()).append("\n")
        } catch (e: Exception) {
            sb.append("package info unavailable\n")
        }
        sb.append("device: ${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}, Android ${android.os.Build.VERSION.RELEASE} (API ${android.os.Build.VERSION.SDK_INT})\n")
        sb.append("abi: ${android.os.Build.SUPPORTED_ABIS.joinToString()}\n\n")
        sb.append("== previous process exit info ==\n").append(exitReasons()).append("\n")
        sb.append("== crash-related logcat ==\n").append(crashLogcat()).append("\n")
        val log = File(userDir, "SystemMessages.log")
        sb.append("== SystemMessages.log (complete) ==\n")
        sb.append(if (log.exists()) log.readText() else "(no log yet)\n")
        val text = sb.toString()

        var where = ""
        if (android.os.Build.VERSION.SDK_INT >= 29) {
            try {
                val name = "OpenSpades-diagnostics-" + (System.currentTimeMillis() / 1000) + ".txt"
                val values = android.content.ContentValues()
                values.put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME, name)
                values.put(android.provider.MediaStore.MediaColumns.MIME_TYPE, "text/plain")
                values.put(android.provider.MediaStore.MediaColumns.RELATIVE_PATH, android.os.Environment.DIRECTORY_DOWNLOADS)
                val uri = contentResolver.insert(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                if (uri != null) {
                    contentResolver.openOutputStream(uri)?.use { it.write(text.toByteArray()) }
                    where = "Saved to Downloads/" + name
                }
            } catch (e: Exception) {
                where = "Could not save to Downloads: " + e.message
            }
        }
        if (where.isNotEmpty()) Toast.makeText(this, where, Toast.LENGTH_LONG).show()

        val shareText = if (text.length > 150_000) text.substring(0, 150_000) else text
        startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"; putExtra(Intent.EXTRA_TEXT, shareText)
        }, "Share diagnostics"))
    }
}

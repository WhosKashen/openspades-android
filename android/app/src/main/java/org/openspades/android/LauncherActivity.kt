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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#0f1115"))
            setPadding(48, 96, 48, 48)
        }
        root.addView(TextView(this).apply {
            text = "OpenSpades"; textSize = 34f; setTextColor(Color.WHITE); typeface = Typeface.DEFAULT_BOLD
        })
        root.addView(TextView(this).apply {
            text = "v0.1.3 • native Android ARM64 port"; setTextColor(Color.parseColor("#8b93a1")); setPadding(0, 0, 0, 48)
        })
        status = TextView(this).apply { setTextColor(Color.parseColor("#c9d1d9")); textSize = 15f; setPadding(0, 0, 0, 32) }
        root.addView(status)
        root.addView(button("Import game data (.zip)") { pickZip() })
        play = button("Play") { startActivity(Intent(this, GameActivity::class.java)) }
        root.addView(play)
        root.addView(button("Share logs / diagnostics") { shareLogs() })
        setContentView(ScrollView(this).apply { setBackgroundColor(Color.parseColor("#0f1115")); addView(root) })
    }

    override fun onResume() { super.onResume(); refresh() }

    private fun button(label: String, onClick: () -> Unit) = Button(this).apply {
        text = label; setTextColor(Color.WHITE); setBackgroundColor(Color.parseColor("#2a6df4"))
        isAllCaps = false; gravity = Gravity.CENTER
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = 24 }
        setOnClickListener { onClick() }
    }

    private fun dataOk() = resDir.listFiles { f -> f.name.endsWith(".pak") }?.isNotEmpty() == true &&
        File(resDir, "PackageInfo.json").exists()

    private fun refresh() {
        val paks = resDir.listFiles { f -> f.name.endsWith(".pak") }?.sortedBy { it.name } ?: emptyList()
        status.text = if (dataOk())
            "Game data: OK (${paks.size} pak files, ${paks.sumOf { it.length() } / 1024 / 1024} MB)"
        else
            "Game data: MISSING\nTap “Import game data” and choose your OpenSpades-0.1.3-Windows.zip."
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
        status.text = "Importing…"
        thread {
            val msg = try { importZip(uri) } catch (e: Exception) { "Import failed: ${e.message}" }
            runOnUiThread { Toast.makeText(this, msg, Toast.LENGTH_LONG).show(); refresh() }
        }
    }

    /** Copies the .pak files and PackageInfo.json from the zip's Resources folder (any folder depth). */
    private fun importZip(uri: Uri): String {
        resDir.mkdirs()
        var n = 0
        contentResolver.openInputStream(uri)!!.use { raw ->
            ZipInputStream(raw).use { zip ->
                var e = zip.nextEntry
                while (e != null) {
                    val name = e.name.replace('\\', '/')
                    val base = name.substringAfterLast('/')
                    val inResources = name.contains("Resources/")
                    if (!e.isDirectory && inResources && (base.endsWith(".pak") || base == "PackageInfo.json")) {
                        File(resDir, base).outputStream().use { zip.copyTo(it) }; n++
                    }
                    e = zip.nextEntry
                }
            }
        }
        return if (n == 0) "No Resources/*.pak found in that zip" else "Imported $n files"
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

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

    private fun shareLogs() {
        val sb = StringBuilder()
        sb.append("== OpenSpades Android diagnostics ==\n")
        sb.append("device: ${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}, Android ${android.os.Build.VERSION.RELEASE} (API ${android.os.Build.VERSION.SDK_INT})\n")
        sb.append("abi: ${android.os.Build.SUPPORTED_ABIS.joinToString()}\n\n")
        val log = File(userDir, "SystemMessages.log")
        sb.append("== SystemMessages.log (tail) ==\n")
        sb.append(if (log.exists()) log.readText().takeLast(40_000) else "(no log yet)\n")
        sb.append("\n== logcat (this app) ==\n")
        try {
            val p = Runtime.getRuntime().exec(arrayOf("logcat", "-d", "-t", "800"))
            sb.append(p.inputStream.bufferedReader().readText().takeLast(40_000))
        } catch (e: Exception) { sb.append("logcat unavailable: ${e.message}\n") }
        startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"; putExtra(Intent.EXTRA_TEXT, sb.toString())
        }, "Share diagnostics"))
    }
}

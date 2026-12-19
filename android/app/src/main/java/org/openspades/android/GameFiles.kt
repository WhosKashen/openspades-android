package org.openspades.android

import java.io.File
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.zip.ZipInputStream

/**
 * Game data handling. The Nonfree pak is not ours to redistribute, so it is never inside the APK:
 * the app downloads the official OpenSpades 0.1.3 Windows release archive (or imports a copy the
 * user already has), extracts ONLY the pak files and PackageInfo.json from its Resources folder into app-private storage,
 * and verifies every file against the SHA-256 of the v0.1.3 release.
 */
object GameFiles {
    class Asset(val name: String, val size: Long, val sha256: String)

    val REQUIRED = listOf(
        Asset("pak000-Nonfree.pak", 1900457, "4c2daec4f853ffe09120ac5bf53a5fe76b30ecc967ec31b4e86710d405e7554b"),
        Asset("pak002-Base.pak", 5542013, "eccb91b99fca7715b0813e8bbc6c67c500762af5d137fe148e181370035457fd"),
        Asset("pak005-Models.pak", 616009, "d873a0ce855259ff95c56b25c5d6c3b6e2d06e4ffd868b4ed258dc360bc811d7"),
        Asset("pak010-BaseSkin.pak", 60266, "8d790a5f0cc30a1d8a91af3e04719a96ae30fe20a9215ba5e4f2615d5cef8aa4"),
        Asset("pak050-Locales.pak", 230919, "a4cca1c5325d43ae3c76af550e401c590f3326e25748f721cd35fed21e18db8c"),
        Asset("pak999-References.pak", 20111, "c0bf686575a12debc73f821629a026972c2a1325d5ebe38326600d1b9dde58d1"),
        Asset("font-unifont.pak", 2184703, "d2edbf8739ac946cc5f877b1eb85983da85de01a6d131599466feea5d3df4611"),
        Asset("PackageInfo.json", -1, "aebbdb9472573df88bed6e12a06e67070b9f398dde74d364409211587c3f7447")
    )

    /** SHA-256 of the official OpenSpades-0.1.3-Windows.zip (matches the archive supplied by the user). */
    const val ZIP_SHA256 = "c1e72ee70615cc750445c9f1cd2f8afa68b6867f148ffd52e50e927982f3a36e"

    /** Official release archive, tried in order. */
    val SOURCES = listOf(
        "https://github.com/yvt/openspades/releases/download/v0.1.3/OpenSpades-0.1.3-Windows.zip",
        "https://downloads.sourceforge.net/project/openspades.mirror/v0.1.3/OpenSpades-0.1.3-Windows.zip"
    )

    fun sha256(f: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        f.inputStream().use { i ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val n = i.read(buf)
                if (n < 0) break
                md.update(buf, 0, n)
            }
        }
        return md.digest().joinToString("") { String.format("%02x", it) }
    }

    enum class State { MISSING, VERIFIED, CORRUPT }

    class Status(val asset: Asset, val state: State, val bytes: Long)

    /** Hashes every installed file (about 11 MB in total; run off the UI thread). */
    fun check(resDir: File): List<Status> = REQUIRED.map { a ->
        val f = File(resDir, a.name)
        if (!f.exists()) Status(a, State.MISSING, 0)
        else if (sha256(f) == a.sha256) Status(a, State.VERIFIED, f.length())
        else Status(a, State.CORRUPT, f.length())
    }

    fun allInstalled(resDir: File): Boolean = REQUIRED.all { File(resDir, it.name).exists() }

    class Progress(val done: Long, val total: Long, val bytesPerSec: Long, val text: String)

    class Cancelled : Exception("cancelled")

    /**
     * Downloads [url] into [part] (resuming a previous partial file when the server supports ranges).
     * Returns normally when complete. [cancel] is polled; throws [Cancelled].
     */
    fun download(url: String, part: File, cancel: () -> Boolean, onProgress: (Progress) -> Unit) {
        var existing = if (part.exists()) part.length() else 0L
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 20000
        c.readTimeout = 30000
        c.instanceFollowRedirects = true
        c.setRequestProperty("User-Agent", "OpenSpades-Android/0.1.3")
        if (existing > 0) c.setRequestProperty("Range", "bytes=" + existing + "-")
        c.connect()
        val code = c.responseCode
        if (code != 200 && code != 206) { c.disconnect(); throw java.io.IOException("HTTP " + code + " from " + url) }
        val resumed = code == 206 && existing > 0
        if (!resumed) existing = 0L
        val len = c.contentLengthLong
        val total = if (len > 0) len + existing else -1L
        var done = existing
        var lastT = System.nanoTime()
        var lastB = done
        var speed = 0L
        c.inputStream.use { ins ->
            java.io.FileOutputStream(part, resumed).use { out ->
                val buf = ByteArray(64 * 1024)
                while (true) {
                    if (cancel()) throw Cancelled()
                    val n = ins.read(buf)
                    if (n < 0) break
                    out.write(buf, 0, n)
                    done += n
                    val now = System.nanoTime()
                    if (now - lastT > 500_000_000L) {
                        speed = ((done - lastB) * 1_000_000_000L) / (now - lastT)
                        lastT = now; lastB = done
                        onProgress(Progress(done, total, speed, "Downloading"))
                    }
                }
            }
        }
        c.disconnect()
        if (total > 0 && done != total) throw java.io.IOException("Download incomplete: " + done + " of " + total + " bytes")
        onProgress(Progress(done, total, speed, "Downloaded"))
    }

    /**
     * Extracts the pak files and PackageInfo.json (Resources folder) from the archive into a staging folder, verifies it,
     * and only then swaps the files into [resDir]; replaced files are kept in [backupDir].
     * Returns a human readable result. Throws on a corrupt archive.
     */
    fun install(input: InputStream, resDir: File, backupDir: File, onProgress: (String) -> Unit): String {
        val stage = File(resDir.parentFile, "Resources.staging")
        stage.deleteRecursively()
        stage.mkdirs()
        val wanted = REQUIRED.map { it.name }.toSet()
        var n = 0
        ZipInputStream(input).use { zip ->
            var e = zip.nextEntry
            while (e != null) {
                val name = e.name.replace('\\', '/')
                val base = name.substringAfterLast('/')
                if (!e.isDirectory && name.contains("Resources/") && base in wanted) {
                    onProgress("Extracting " + base)
                    File(stage, base).outputStream().use { zip.copyTo(it) }
                    n++
                }
                e = zip.nextEntry
            }
        }
        if (n == 0) { stage.deleteRecursively(); return "No OpenSpades Resources pak files found in that archive" }

        onProgress("Verifying")
        val bad = ArrayList<String>()
        val missing = ArrayList<String>()
        for (a in REQUIRED) {
            val f = File(stage, a.name)
            if (!f.exists()) { if (!File(resDir, a.name).exists()) missing.add(a.name); continue }
            if (sha256(f) != a.sha256) bad.add(a.name)
        }
        if (bad.isNotEmpty()) {
            // Not the v0.1.3 release data: keep whatever is installed, do not overwrite working files.
            stage.deleteRecursively()
            return "Verification FAILED for: " + bad.joinToString() + ". Nothing was installed."
        }
        resDir.mkdirs()
        backupDir.mkdirs()
        for (f in stage.listFiles() ?: emptyArray()) {
            val dst = File(resDir, f.name)
            if (dst.exists()) dst.copyTo(File(backupDir, f.name), true)
            if (!f.renameTo(dst)) { f.copyTo(dst, true); f.delete() }
        }
        stage.deleteRecursively()
        return if (missing.isEmpty()) "Installed " + n + " files, all verified (SHA-256)."
        else "Installed " + n + " files (verified). Still missing: " + missing.joinToString()
    }
}

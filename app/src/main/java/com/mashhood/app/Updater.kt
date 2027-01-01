package com.mashhood.app

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

data class Release(val build: Int, val name: String, val notes: String, val url: String, val sha256: String, val size: Long)

/**
 * التحديث من جوه التطبيق: كل إصدار على GitHub معه version.json، نقرؤه من الرابط الثابت لآخر إصدار
 * (مش من الـ API، لأن له حد طلبات لكل شبكة). بعد التنزيل نتأكد من بصمة الملف ثم نفتح مثبّت أندرويد.
 */
class Updater(private val context: Context) {
    /** [beta]: يشوف النسخة التجريبية كمان وياخد الأحدث (family.md §1-د) */
    suspend fun newer(beta: Boolean = false): Release? = withContext(Dispatchers.IO) {
        fun read(url: String) = runCatching { parse(source(url).first.use { String(it.readBytes(), Charsets.UTF_8) }) }
        val stable = read("$BASE/version.json")
        val found = listOfNotNull(stable.getOrNull(), if (beta) read(BETA).getOrNull() else null)
        if (found.isEmpty()) stable.getOrThrow()
        found.maxByOrNull { it.build }?.takeIf { it.build > BuildConfig.VERSION_CODE }
    }

    suspend fun download(r: Release, onProgress: (Float) -> Unit): File {
        val dir = File(context.cacheDir, "updates").apply { mkdirs(); listFiles()?.forEach { it.delete() } }
        return File(dir, "mashhood-${r.build}.apk").also { save(r.url, r.sha256, r.size, it, onProgress) }
    }

    /** ينزّل الملف ويتأكد من بصمته. لو أي حاجة غلط مايسيبش ملف وراه. ده نفسه اللي بينزّل تطبيقاتنا التانية. */
    suspend fun save(url: String, sha256: String, size: Long, out: File, onProgress: (Float) -> Unit): Unit = withContext(Dispatchers.IO) {
        val sha = MessageDigest.getInstance("SHA-256")
        var ok = false
        try {
            val (stream, length) = source(url)
            val total = length.takeIf { it > 0 } ?: size
            stream.use { input ->
                out.outputStream().use { o ->
                    val buf = ByteArray(64 * 1024); var done = 0L; var last = 0f
                    while (true) {
                        val n = input.read(buf); if (n < 0) break
                        o.write(buf, 0, n); sha.update(buf, 0, n); done += n
                        val p = if (total > 0) (done.toFloat() / total).coerceAtMost(1f) else 0f
                        if (p - last >= 0.01f) { last = p; onProgress(p) }
                    }
                }
            }
            if (!sha.digest().joinToString("") { "%02x".format(it) }.equals(sha256, ignoreCase = true)) throw IOException("bad file")
            ok = true
        } finally { if (!ok) out.delete() }
    }

    /** (الملف، حجمه). الاختبارات بتغيّره. */
    var source: (String) -> Pair<InputStream, Long> = { url -> open(url).let { c -> c.inputStream to c.contentLengthLong } }

    fun canInstall(): Boolean = context.packageManager.canRequestPackageInstalls()

    fun installIntent(apk: File): Intent = Intent(Intent.ACTION_VIEW)
        .setDataAndType(FileProvider.getUriForFile(context, context.packageName + ".files", apk), "application/vnd.android.package-archive")
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)

    fun permissionIntent(): Intent =
        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, "package:${context.packageName}".toUri()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    private fun open(url: String): HttpURLConnection {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 15_000; c.readTimeout = 30_000; c.useCaches = false
        c.setRequestProperty("User-Agent", "Mashhood-Android")
        if (c.responseCode !in 200..299) { val code = c.responseCode; c.disconnect(); throw IOException("HTTP $code") }
        return c
    }

    companion object {
        const val PAGE = "https://github.com/YahiaMohamad/mashhood/releases/latest"
        private const val BASE = "$PAGE/download"
        const val BETA = "https://github.com/YahiaMohamad/mashhood/releases/download/beta/version.json"

        fun parse(json: String): Release {
            val o = JSONObject(json)
            val url = o.getString("url")
            require(Uri.parse(url).run { scheme == "https" && host == "github.com" && path.orEmpty().startsWith("/YahiaMohamad/mashhood/") })
            return Release(o.getInt("build"), o.optString("name"), o.optString("notes"), url, o.getString("sha256"), o.optLong("size"))
        }
    }
}

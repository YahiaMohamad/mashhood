package com.mashhood.app

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.mutableStateMapOf
import androidx.core.content.pm.PackageInfoCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.File
import java.io.IOException

/** آخر إصدار منشور من تطبيق، من versions.json في android-apps */
data class AppVersion(val code: Long, val name: String, val url: String, val sha256: String, val size: Long)

enum class CardState { GET, UPDATE, OPEN }

/**
 * تنزيل وتحديث تطبيقاتنا التانية من جوه التطبيق (claude/family.md §1-ب).
 * التنزيل بيكمّل حتى لو المستخدم ساب الصفحة، وبعده يتفتح مثبّت أندرويد.
 */
object FamilyInstall {
    /** الحالة على الكارت: نسبة التنزيل، ولو فشل، ولو مستني إذن التثبيت */
    val progress = mutableStateMapOf<String, Float>()
    val failed = mutableStateMapOf<String, Boolean>()
    val waiting = mutableStateMapOf<String, File>()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    fun parse(text: String): Map<String, AppVersion> {
        val root = JSONObject(text)
        return root.keys().asSequence().mapNotNull { id ->
            runCatching {
                val o = root.getJSONObject(id); val url = o.getString("url")
                require(Uri.parse(url).run { scheme == "https" && host == "github.com" && path.orEmpty().startsWith("/YahiaMohamad/") && ".." !in path.orEmpty() })
                id to AppVersion(o.getLong("versionCode"), o.optString("versionName"), url, o.getString("sha256"), o.optLong("size"))
            }.getOrNull()
        }.toMap()
    }

    /** رقم المتثبّت، أو null لو مش متثبّت */
    fun installed(c: Context, id: String): Long? = runCatching { PackageInfoCompat.getLongVersionCode(c.packageManager.getPackageInfo(id, 0)) }.getOrNull()

    fun state(installed: Long?, latest: AppVersion?) = when {
        installed == null -> CardState.GET
        latest != null && installed < latest.code -> CardState.UPDATE
        else -> CardState.OPEN
    }

    /** اسم الحزمة اللي جوه الملف. الاختبارات بتغيّره. */
    var packageOf: (Context, File) -> String? = { c, f -> c.packageManager.getPackageArchiveInfo(f.path, 0)?.packageName }

    suspend fun fetch(c: Context, updater: Updater, id: String, v: AppVersion, onProgress: (Float) -> Unit): File {
        require(id.matches(Regex("[A-Za-z0-9_.]+")))
        val dir = File(c.cacheDir, "updates/family").apply { mkdirs() }
        val out = File(dir, "$id.apk")
        updater.save(v.url, v.sha256, v.size, out, onProgress)
        if (packageOf(c, out) != id) { out.delete(); throw IOException("wrong package") }
        return out
    }

    fun start(c: Context, id: String, v: AppVersion, updater: Updater = Updater(c.applicationContext)) {
        if (id in progress) return
        val app = c.applicationContext
        failed.remove(id); waiting.remove(id); progress[id] = 0f
        scope.launch {
            runCatching { fetch(app, updater, id, v) { p -> scope.launch { if (id in progress) progress[id] = p } } }
                .fold({ progress.remove(id); install(app, id, it) }) { progress.remove(id); failed[id] = true }
        }
    }

    private fun install(c: Context, id: String, apk: File) {
        val updater = Updater(c)
        runCatching {
            if (updater.canInstall()) { waiting.remove(id); c.startActivity(updater.installIntent(apk)) }
            else { waiting[id] = apk; c.startActivity(updater.permissionIntent()) }
        }.onFailure { failed[id] = true }
    }

    /** رجع للشاشة: لو سمح بالتثبيت، نكمّل */
    fun resume(c: Context) {
        if (!Updater(c).canInstall()) return
        waiting.entries.toList().forEach { (id, f) -> waiting.remove(id); if (f.exists()) install(c.applicationContext, id, f) }
    }
}

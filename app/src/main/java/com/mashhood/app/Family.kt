package com.mashhood.app

import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.testTag
import androidx.lifecycle.compose.LifecycleResumeEffect
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

data class FamilyApp(val id: String, val name: String, val tagline: String, val description: String, val icon: String, val screenshots: List<String>, val apk: String)

data class Catalog(val publisher: String, val about: String, val apps: List<FamilyApp>) {
    fun others(id: String) = apps.filter { it.id != id }
}

/**
 * الكتالوج المشترك لتطبيقاتنا، نفس شكله في «تثبيت» (Family.kt هناك) وclaude/family.md.
 * من النت لو متاح، ثم آخر نسخة نزلت، ثم النسخة اللي جوه التطبيق (assets/catalog).
 */
object Family {
    private const val BASE = "https://raw.githubusercontent.com/YahiaMohamad/android-apps/main/"
    private const val WEEK_MS = 7 * 24 * 3_600_000L
    /** الاختبارات بتقفله عشان ما تعتمدش على النت */
    var online = true

    private fun cached(c: Context, path: String) = File(c.cacheDir, "catalog/$path")

    fun parse(text: String): Catalog {
        val root = JSONObject(text); val pub = root.getJSONObject("publisher"); val a = root.getJSONArray("apps")
        return Catalog(pub.optString("name"), pub.optString("about"), (0 until a.length()).map { a.getJSONObject(it) }.filter { it.optBoolean("visible", true) }.map { o ->
            val s = o.optJSONArray("screenshots")
            FamilyApp(o.getString("id"), o.getString("name"), o.optString("tagline"), o.optString("description"), o.optString("icon"), (0 until (s?.length() ?: 0)).map { s!!.getString(it) }, o.getString("apk"))
        }.filter { it.apk.startsWith("https://") })
    }

    fun local(c: Context): Catalog? =
        runCatching { parse(cached(c, "apps.json").readText()) }.getOrNull() ?: runCatching { parse(c.assets.open("catalog/apps.json").bufferedReader().use { it.readText() }) }.getOrNull()

    private fun download(path: String): ByteArray {
        check(online)
        val c = URL(BASE + path).openConnection() as HttpURLConnection
        c.connectTimeout = 10_000; c.readTimeout = 15_000
        try { check(c.responseCode == 200) { "HTTP ${c.responseCode}" }; return c.inputStream.use { it.readBytes() } } finally { c.disconnect() }
    }

    private fun save(c: Context, path: String, b: ByteArray) { cached(c, path).apply { parentFile?.mkdirs(); writeBytes(b) } }

    suspend fun refresh(c: Context): Catalog? = withContext(Dispatchers.IO) { runCatching { val b = download("apps.json"); parse(String(b)).also { save(c, "apps.json", b) } }.getOrNull() }

    fun versionsLocal(c: Context): Map<String, AppVersion> = runCatching { FamilyInstall.parse(cached(c, "versions.json").readText()) }.getOrDefault(emptyMap())

    suspend fun versions(c: Context): Map<String, AppVersion>? = withContext(Dispatchers.IO) { runCatching { val b = download("versions.json"); FamilyInstall.parse(String(b)).also { save(c, "versions.json", b) } }.getOrNull() }

    suspend fun image(c: Context, path: String): ImageBitmap? = withContext(Dispatchers.IO) {
        if (path.isBlank() || ".." in path) return@withContext null
        val f = cached(c, path); val fresh = f.exists() && System.currentTimeMillis() - f.lastModified() < WEEK_MS
        fun bitmap(b: ByteArray?) = b?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }?.asImageBitmap()
        (if (fresh) bitmap(f.readBytes()) else null)
            ?: runCatching { download(path).let { b -> bitmap(b)?.also { save(c, path, b) } } }.getOrNull()
            ?: bitmap(runCatching { f.readBytes() }.getOrNull()) ?: bitmap(runCatching { c.assets.open("catalog/$path").use { it.readBytes() } }.getOrNull())
    }
}

@Composable
private fun CatalogImage(path: String, modifier: Modifier) {
    val c = LocalContext.current
    val b by produceState<ImageBitmap?>(null, path) { value = Family.image(c, path) }
    b?.let { Image(it, null, modifier, contentScale = ContentScale.Fit) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PublisherScreen(email: String = "", onClose: () -> Unit) {
    BackHandler(onBack = onClose)
    var feedback by rememberSaveable { mutableStateOf(false) }
    if (feedback) { FeedbackScreen(email) { feedback = false }; return }
    val ctx = LocalContext.current; val dim = MaterialTheme.colorScheme.onSurfaceVariant
    val catalog by produceState(Family.local(ctx)) { Family.refresh(ctx)?.let { value = it } }
    val versions by produceState(Family.versionsLocal(ctx)) { Family.versions(ctx)?.let { value = it } }
    // بعد التثبيت أو الإذن، حالة الزرار تتقري من جديد
    var resumed by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) { resumed++; FamilyInstall.resume(ctx); onPauseOrDispose {} }
    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing, containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar({ Text("عن الناشر", style = MaterialTheme.typography.titleLarge) }, navigationIcon = { IconButton(onClose) { Icon(Icons.Default.Close, "اقفل") } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background))
        },
    ) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad).consumeWindowInsets(pad), contentPadding = PaddingValues(16.dp, 4.dp, 16.dp, 32.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            val c = catalog ?: return@LazyColumn
            item { Panel { Text(c.publisher, style = MaterialTheme.typography.titleLarge); Text(c.about, Modifier.padding(top = 2.dp), color = dim, style = MaterialTheme.typography.bodyLarge) } }
            item {
                Button({ feedback = true }, Modifier.fillMaxWidth()) { Text("ابعت رأيك أو مشكلة") }
                Text("بنعدّ أرقام استخدام ونوع الموبايل من غير أسماء ولا محتوى، عشان نحسّن التطبيق.", Modifier.padding(top = 6.dp), color = dim, style = MaterialTheme.typography.bodySmall)
            }
            item { Text("تطبيقاتنا التانية", Modifier.padding(top = 8.dp), style = MaterialTheme.typography.titleMedium) }
            items(c.others(ctx.packageName), { it.id }) { app ->
                Panel {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(52.dp)) { CatalogImage(app.icon, Modifier.fillMaxSize().clip(MaterialTheme.shapes.small)) }; Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) { Text(app.name, style = MaterialTheme.typography.titleMedium); Text(app.tagline, color = dim, style = MaterialTheme.typography.bodyMedium) }
                    }
                    Text(app.description, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodyMedium)
                    if (app.screenshots.isNotEmpty()) Row(Modifier.padding(top = 10.dp).horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
                        for (s in app.screenshots) CatalogImage(s, Modifier.height(260.dp).clip(MaterialTheme.shapes.medium))
                    }
                    val installed = remember(app.id, resumed) { FamilyInstall.installed(ctx, app.id) }
                    FamilyButton(app, installed, versions[app.id])
                }
            }
        }
    }
}

@Composable
fun FamilyButton(app: FamilyApp, installed: Long?, latest: AppVersion?) {
    val ctx = LocalContext.current
    val progress = FamilyInstall.progress[app.id]
    val state = FamilyInstall.state(installed, latest)
    fun go(intent: Intent?) { runCatching { ctx.startActivity(intent!!.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
    fun open() { Insider.count("family_tap"); go(ctx.packageManager.getLaunchIntentForPackage(app.id)) }
    Button({
        when {
            state == CardState.OPEN -> open()
            latest != null -> { Insider.count("family_tap"); FamilyInstall.start(ctx, app.id, latest) }
            // لسه مافيش بصمة للتطبيق ده: الرابط زي الأول
            else -> { Insider.count("family_tap"); go(Intent(Intent.ACTION_VIEW, Uri.parse(app.apk))) }
        }
    }, Modifier.fillMaxWidth().padding(top = 10.dp).testTag("get/${app.id}"), enabled = progress == null) {
        Text(if (progress != null) "بينزل ${ar((progress * 100).toInt())}٪" else when (state) { CardState.GET -> "نزّل"; CardState.UPDATE -> "حدّث"; CardState.OPEN -> "افتح" })
    }
    if (progress != null) LinearProgressIndicator({ progress }, Modifier.fillMaxWidth().padding(top = 6.dp))
    else if (FamilyInstall.failed[app.id] == true) Text("التنزيل ماكملش. جرّب تاني", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
    else if (app.id in FamilyInstall.waiting) Text("اسمح لمشهود بتثبيت التطبيقات، وارجع هنا", style = MaterialTheme.typography.bodySmall)
    if (state == CardState.UPDATE && progress == null) TextButton({ open() }, Modifier.fillMaxWidth()) { Text("افتح") }
}

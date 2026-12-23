package com.mashhood.app

import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.core.content.FileProvider
import androidx.core.content.edit
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate

class MashhoodApp : Application() {
    val quran by lazy { Quran(assets.open("quran_meta.txt").bufferedReader().use { it.readText() }) }
    val cloud by lazy { Cloud(this) }
}

enum class ThemeMode(val label: String) { SYSTEM("زي الموبايل"), LIGHT("فاتح"), DARK("غامق") }

data class Notice(val text: String, val undo: Entry? = null, val id: Long = System.nanoTime())

data class UiState(
    val account: Account? = null,
    val cloud: CloudState = CloudState(),
    val today: LocalDate = LocalDate.now(),
    val theme: ThemeMode = ThemeMode.SYSTEM,
    val signingIn: Boolean = false,
    val signInError: String? = null,
    val deleting: Boolean = false,
    val notice: Notice? = null,
    val update: Release? = null,
    val updateProgress: Float? = null,
    val checkingUpdate: Boolean = false,
    val importing: List<Entry>? = null,
    val version: String = "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
) {
    val entries: List<Entry> get() = cloud.entries.orEmpty()
}

/** كل ما تطلبه الشاشات؛ مفصول عن التنفيذ حتى تُختبر الشاشات وحدها */
interface Actions {
    fun signIn(activity: Context) {}
    fun signOut(context: Context) {}
    fun deleteAccount(activity: Context) {}
    fun retry() {}
    fun save(e: Entry, message: String? = null) {}
    fun delete(e: Entry) {}
    fun undo(e: Entry) {}
    fun share(context: Context, e: Entry) {}
    fun export(context: Context) {}
    fun readImport(uri: Uri) {}
    fun confirmImport() {}
    fun cancelImport() {}
    fun setTheme(t: ThemeMode) {}
    fun setHijriShift(n: Int) {}
    fun checkUpdate() {}
    fun startUpdate() {}
    fun clearNotice() {}
}

class AppViewModel(app: Application) : AndroidViewModel(app), Actions {
    private val m = app as MashhoodApp
    val quran = m.quran
    private val cloud = m.cloud
    private val updater = Updater(app)
    private val prefs = app.getSharedPreferences("app", Context.MODE_PRIVATE)
    private val local = MutableStateFlow(
        UiState(theme = runCatching { ThemeMode.valueOf(prefs.getString("theme", "")!!) }.getOrDefault(ThemeMode.SYSTEM)),
    )
    val ui: StateFlow<UiState> = combine(local, cloud.account, cloud.state) { l, a, c -> l.copy(account = a, cloud = c) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, local.value.copy(account = cloud.account.value, cloud = cloud.state.value))

    private var waitingApk: File? = null

    init { cloud.onWriteRejected = { say("السيرفر رفض آخر حفظ. راجع الإعدادات وجرّب تاني.") } }

    private fun say(text: String, undo: Entry? = null) = local.update { it.copy(notice = Notice(text, undo)) }
    override fun clearNotice() = local.update { it.copy(notice = null) }

    /** كل ما التطبيق يرجع للشاشة: اليوم ممكن اتغيّر، والتثبيت ممكن بقى مسموح، ونشوف التحديث كل كام ساعة */
    fun onForeground() {
        local.update { it.copy(today = LocalDate.now()) }
        waitingApk?.let { if (it.exists() && updater.canInstall()) install(it) }
        if (System.currentTimeMillis() - prefs.getLong("updateCheck", 0) > 3 * 3_600_000L) check(manual = false)
    }

    // ---------- الحساب ----------
    override fun signIn(activity: Context) {
        if (local.value.signingIn) return
        local.update { it.copy(signingIn = true, signInError = null) }
        viewModelScope.launch {
            val err = cloud.signIn(activity)
            local.update { it.copy(signingIn = false, signInError = err?.ifEmpty { null }) }
        }
    }

    override fun signOut(context: Context) { viewModelScope.launch { cloud.signOut(context) } }

    override fun deleteAccount(activity: Context) {
        if (local.value.deleting) return
        local.update { it.copy(deleting = true) }
        viewModelScope.launch {
            runCatching { cloud.deleteAccount(activity) }.fold(
                { say("حسابك وبياناتك اتمسحوا") },
                { Log.e("Mashhood", "delete failed", it); say("المسح ما كملش. اتأكد من النت وجرّب تاني.") },
            )
            local.update { it.copy(deleting = false) }
        }
    }

    override fun retry() = cloud.retry()

    // ---------- المقاطع ----------
    override fun save(e: Entry, message: String?) {
        cloud.save(e.copy(updatedAt = System.currentTimeMillis()))
        message?.let { say(it) }
    }

    override fun delete(e: Entry) { cloud.delete(e.id); say("اتمسح", undo = e) }
    override fun undo(e: Entry) { cloud.save(e); clearNotice() }

    override fun share(context: Context, e: Entry) {
        val i = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, e.shareText(quran, ui.value.cloud.hijriShift))
        context.startActivity(Intent.createChooser(i, null))
    }

    override fun export(context: Context) {
        viewModelScope.launch {
            runCatching {
                val f = withContext(Dispatchers.IO) {
                    File(context.cacheDir, "exports").apply { mkdirs() }.let { File(it, "mashhood-${LocalDate.now()}.json") }
                        .apply { writeText(Codec.export(ui.value.entries)) }
                }
                val uri = FileProvider.getUriForFile(context, context.packageName + ".files", f)
                val i = Intent(Intent.ACTION_SEND).setType("application/json").putExtra(Intent.EXTRA_STREAM, uri)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                i.clipData = android.content.ClipData.newRawUri(null, uri)
                context.startActivity(Intent.createChooser(i, null))
            }.onFailure { say("التصدير ما تمّش") }
        }
    }

    override fun readImport(uri: Uri) {
        viewModelScope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    val bytes = m.contentResolver.openInputStream(uri)!!.use { it.readBytes() }
                    require(bytes.size < 5_000_000)
                    Codec.import(String(bytes, Charsets.UTF_8), quran)
                }
            }.fold(
                { list -> if (list.isEmpty()) say("الملف مفيهوش مقاطع") else local.update { it.copy(importing = list) } },
                { say("الملف ده مش من مشهود") },
            )
        }
    }

    override fun confirmImport() {
        val list = local.value.importing ?: return
        cloud.saveAll(list)
        local.update { it.copy(importing = null) }
        say("دخل ${counted(list.size, "مقطع واحد", "مقطعين", "مقاطع", "مقطع")}")
    }

    override fun cancelImport() = local.update { it.copy(importing = null) }

    // ---------- الإعدادات ----------
    override fun setTheme(t: ThemeMode) { prefs.edit { putString("theme", t.name) }; local.update { it.copy(theme = t) } }
    override fun setHijriShift(n: Int) = cloud.setHijriShift(n.coerceIn(-2, 2))

    // ---------- التحديث ----------
    override fun checkUpdate() = check(manual = true)

    private fun check(manual: Boolean) {
        if (local.value.checkingUpdate || local.value.updateProgress != null) return
        local.update { it.copy(checkingUpdate = true) }
        viewModelScope.launch {
            runCatching { updater.newer() }.fold(
                { r ->
                    prefs.edit { putLong("updateCheck", System.currentTimeMillis()) }
                    local.update { it.copy(update = r) }
                    if (manual && r == null) say("معاك آخر إصدار")
                },
                { if (manual) say("ما قدرتش أوصل للتحديثات. اتأكد من النت.") },
            )
            local.update { it.copy(checkingUpdate = false) }
        }
    }

    override fun startUpdate() {
        val r = local.value.update ?: return
        if (local.value.updateProgress != null) return
        local.update { it.copy(updateProgress = 0f) }
        viewModelScope.launch {
            runCatching { updater.download(r) { p -> local.update { it.copy(updateProgress = p) } } }
                .fold(::install) { say("التنزيل ما كملش. جرّب تاني.") }
            local.update { it.copy(updateProgress = null) }
        }
    }

    private fun install(apk: File) {
        if (updater.canInstall()) { waitingApk = null; m.startActivity(updater.installIntent(apk)) }
        else {
            waitingApk = apk
            say("اسمح لمشهود بتثبيت التحديثات، وارجع هنا")
            m.startActivity(updater.permissionIntent())
        }
    }
}

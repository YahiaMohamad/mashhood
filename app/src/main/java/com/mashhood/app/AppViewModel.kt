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
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime

class MashhoodApp : Application() {
    override fun onCreate() { super.onCreate(); Insider.init(this) }
    val fonts by lazy { PageFonts(this) }
    val quran by lazy { Quran(assets.open("quran_meta.txt").bufferedReader().use { it.readText() }) }
    val cloud by lazy { Cloud(this) }
    val tathbeet by lazy { TathbeetLink(this) }
}

enum class ThemeMode(val label: String) { SYSTEM("زي الموبايل"), LIGHT("فاتح"), DARK("غامق") }

data class Notice(val text: String, val undo: Entry? = null, val id: Long = System.nanoTime())

data class UiState(
    val account: Account? = null,
    val cloud: CloudState = CloudState(),
    val link: LinkState = LinkState(),
    val now: LocalDateTime = LocalDateTime.now(),
    val theme: ThemeMode = ThemeMode.SYSTEM,
    /** شاشات التعريف: أول فتح، أو من الإعدادات */
    val intro: Boolean = false,
    /** آخر صفحة مفتوحة في المصحف */
    val page: Int = 1,
    val hadiths: List<Hadith> = emptyList(),
    val hadithDay: HadithDay = HadithDay(),
    /** عدد صفحات المصحف اللي خطوطها على الجهاز */
    val fonts: Int = 0,
    val fontsLoading: Boolean = false,
    val downloadHintClosed: Boolean = false,
    val online: Boolean = true,
    val signingIn: Boolean = false,
    val signInError: String? = null,
    val deleting: Boolean = false,
    val notice: Notice? = null,
    val update: Release? = null,
    /** اشترك في النسخ التجريبية */
    val beta: Boolean = false,
    /** بيركّب التحديث دلوقتي، والتطبيق هيتقفل */
    val installing: Boolean = false,
    /** شباك «فيه إصدار جديد» أول ما التطبيق يفتح */
    val updateAsk: Boolean = false,
    val updateProgress: Float? = null,
    val checkingUpdate: Boolean = false,
    val importing: List<Entry>? = null,
    val version: String = "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
) {
    val guest: Boolean get() = account == null && cloud.guest
    val today: LocalDate get() = now.toLocalDate()
    val entries: List<Entry> get() = cloud.entries.orEmpty()
    val settings: Settings get() = cloud.settings
    /** خطة رمضان الحالي أو الجاي، أو null لو لسه ما اتعملتش */
    val ramadan: RamadanPlan? get() = Ramadan.year(today, settings.hijriShift).let { y -> cloud.plans.firstOrNull { it.year == y } }
}

/** كل ما تطلبه الشاشات؛ مفصول عن التنفيذ حتى تُختبر الشاشات وحدها */
interface Actions {
    fun signIn(activity: Context) {}
    fun skipSignIn() {}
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
    fun saveSettings(s: Settings) {}
    fun linkTathbeet(activity: Context) {}
    fun unlinkTathbeet() {}
    fun retryTathbeet() {}
    fun savePlan(p: RamadanPlan) {}
    fun saveMosque(m: Mosque) {}
    fun deleteMosque(m: Mosque) {}
    fun setPage(p: Int) {}
    fun downloadMushaf() {}
    fun stopDownload() {}
    fun closeDownloadHint() {}
    fun closeHadith() {}
    fun showIntro() {}
    fun closeIntro() {}
    fun checkUpdate() {}
    fun setBeta(on: Boolean) {}
    fun startUpdate() {}
    fun laterUpdate() {}
    fun clearNotice() {}
}

class AppViewModel(app: Application) : AndroidViewModel(app), Actions {
    private val m = app as MashhoodApp
    val quran = m.quran
    private val cloud = m.cloud
    private val updater = Updater(app)
    private val prefs = app.getSharedPreferences("app", Context.MODE_PRIVATE)
    private val local = MutableStateFlow(
        UiState(theme = runCatching { ThemeMode.valueOf(prefs.getString("theme", "")!!) }.getOrDefault(ThemeMode.SYSTEM),
            hadiths = Hadith.parse(app.assets.open("hadith.json").bufferedReader().use { it.readText() }),
            hadithDay = HadithDay(prefs.getInt("hadithIndex", -1), prefs.getLong("hadithDay", Long.MIN_VALUE), prefs.getBoolean("hadithClosed", false)),
            page = prefs.getInt("page", 1).coerceIn(1, MushafText.PAGES), downloadHintClosed = hintSnoozed(prefs.getLong("fontsHintAt", 0), System.currentTimeMillis()), beta = prefs.getBoolean("beta", false),
            intro = !prefs.getBoolean("introSeen", false) && cloud.account.value == null && !cloud.state.value.guest),
    )
    val ui: StateFlow<UiState> = combine(local, cloud.account, cloud.state, m.tathbeet.state) { l, a, c, t -> l.copy(account = a, cloud = c, link = t) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, local.value.copy(account = cloud.account.value, cloud = cloud.state.value))

    /** نص المصحف وتوزيعه؛ null لحد ما يتقرا من الملف أول ما التطبيق يفتح */
    val mushaf = MutableStateFlow<MushafSource?>(null)
    private var download: kotlinx.coroutines.Job? = null
    private var waitingApk: File? = null
    private var lastCheck = 0L
    /** عدد الصفحات الموجودة اتعدّ فعلًا، والشبكة الحالية مش محسوبة على الباقة */
    private var counted = false
    private var unmetered = false
    private var autoRunning = false

    init {
        viewModelScope.launch {
            val (src, n) = withContext(Dispatchers.IO) { MushafText(app.assets.open("mushaf.txt").bufferedReader().use { it.readLines() }, quran) to m.fonts.count() }
            local.update { it.copy(fonts = n) }
            counted = true; autoDownload()
            mushaf.value = MushafSource(src) { p -> m.fonts.face(p).also { f -> if (f != null && local.value.fonts < MushafText.PAGES && download == null) countFonts() } }
        }
        viewModelScope.launch { cloud.account.collect { Insider.user(it?.email.orEmpty()) } }
        // الربط تابع لحساب مشهود: خرج أو غيّره، يتفك
        viewModelScope.launch { cloud.account.collect { a -> val l = m.tathbeet.state.value; if (l.linked && !l.email.equals(a?.email, true)) m.tathbeet.unlink() } }
        // النت رجع: الصفحات اللي خطها ناقص تجيبه لوحدها
        runCatching {
            app.getSystemService(android.net.ConnectivityManager::class.java).registerDefaultNetworkCallback(object : android.net.ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: android.net.Network) { local.update { it.copy(online = true) } }
                override fun onLost(network: android.net.Network) { local.update { it.copy(online = false) }; viewModelScope.launch { setUnmetered(false) } }
                override fun onCapabilitiesChanged(network: android.net.Network, caps: android.net.NetworkCapabilities) {
                    val free = caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
                    viewModelScope.launch { setUnmetered(free) }
                }
            })
        }
        // الساعة تتحرك والتطبيق مفتوح: اليوم الجديد، والمغرب
        viewModelScope.launch { while (true) { kotlinx.coroutines.delay(60_000); local.update { it.copy(now = LocalDateTime.now()) } } }
    }

    init { cloud.onMoved = { n -> say("${counted(n, "المقطع اللي كان على الموبايل اتنقل", "المقطعين اللي كانوا على الموبايل اتنقلوا", "مقاطع كانت على الموبايل اتنقلت", "مقطع كانوا على الموبايل اتنقلوا")} لحسابك") }; cloud.onMoveFailed = { say("اللي سجلته من غير حساب لسه على الموبايل، وهيتنقل لحسابك لما النت يتحسن.") } }
    init { cloud.onWriteRejected = { say("آخر تعديل ما اتحفظش. جرّب تاني.") } }

    private fun say(text: String, undo: Entry? = null) = local.update { it.copy(notice = Notice(text, undo)) }
    override fun clearNotice() = local.update { it.copy(notice = null) }

    /** كل ما التطبيق يرجع للشاشة: اليوم ممكن اتغيّر، والتثبيت ممكن بقى مسموح، ونشوف التحديث كل كام ساعة */
    fun onForeground() {
        cloud.retryMove()
        autoDownload()
        local.update { it.copy(downloadHintClosed = hintSnoozed(prefs.getLong("fontsHintAt", 0), System.currentTimeMillis())) }
        local.update { it.copy(now = LocalDateTime.now()) }
        turnHadith()
        waitingApk?.let { if (it.exists() && updater.canInstall()) install(it) }
        // أول فتح دايمًا، وبعد كده كل ساعة لو التطبيق فضل شغال
        if (System.currentTimeMillis() - lastCheck > 3_600_000L) check(manual = false)
    }

    // ---------- الحساب ----------
    override fun signIn(activity: Context) {
        if (local.value.signingIn) return
        local.update { it.copy(signingIn = true, signInError = null) }
        viewModelScope.launch {
            val err = cloud.signIn(activity)
            // فاضي = المستخدم قفل نافذة جوجل بنفسه
            if (err == null) Insider.count("signin_ok") else if (err.isNotEmpty()) Insider.count("signin_failed")
            local.update { it.copy(signingIn = false, signInError = err?.ifEmpty { null }) }
        }
    }

    override fun skipSignIn() { Insider.count("signin_skipped"); local.update { it.copy(signInError = null) }; cloud.startGuest() }
    override fun signOut(context: Context) { viewModelScope.launch { cloud.signOut(context) } }

    override fun deleteAccount(activity: Context) {
        if (local.value.deleting) return
        local.update { it.copy(deleting = true) }
        viewModelScope.launch {
            runCatching { cloud.deleteAccount(activity) }.fold(
                { say("بياناتك اتمسحت") },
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
        val i = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, e.shareText(quran, ui.value.settings.hijriShift))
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
    private suspend fun countFonts() { val n = withContext(Dispatchers.IO) { m.fonts.count() }; local.update { it.copy(fonts = n) } }
    override fun setPage(p: Int) { prefs.edit { putInt("page", p) } }
    /** ينقل لحديث النهارده لو اليوم اتغيّر، ويفتكره */
    private fun turnHadith() {
        val old = local.value.hadithDay; val d = old.on(local.value.today.toEpochDay()); if (d == old) return
        prefs.edit { putInt("hadithIndex", d.index); putLong("hadithDay", d.day); putBoolean("hadithClosed", false) }
        local.update { it.copy(hadithDay = d) }
    }
    override fun closeHadith() { prefs.edit { putBoolean("hadithClosed", true) }; local.update { it.copy(hadithDay = it.hadithDay.copy(closed = true)) } }
    override fun closeDownloadHint() { prefs.edit { putLong("fontsHintAt", System.currentTimeMillis()) }; local.update { it.copy(downloadHintClosed = true) } }
    private fun setUnmetered(free: Boolean) {
        if (free == unmetered) return
        unmetered = free
        // الواي فاي راح والتنزيل كان من نفسه: نقف عشان ما يسحبش من الباقة
        if (free) autoDownload() else if (autoRunning) download?.cancel()
    }

    /** المصحف ينزل لوحده على الواي فاي، إلا لو المستخدم وقّفه بإيده */
    private fun autoDownload() {
        if (counted && autoMushaf(local.value.fonts, unmetered, prefs.getBoolean("fontsStopped", false))) startDownload(auto = true)
    }

    override fun stopDownload() { prefs.edit { putBoolean("fontsStopped", true) }; download?.cancel() }
    override fun downloadMushaf() { prefs.edit { putBoolean("fontsStopped", false) }; startDownload(auto = false) }

    private fun startDownload(auto: Boolean) {
        if (download != null) return
        autoRunning = auto
        local.update { it.copy(fontsLoading = true) }
        download = viewModelScope.launch {
            try {
                m.fonts.downloadAll { n -> local.update { it.copy(fonts = n) } }
                say("المصحف كله بقى على الموبايل")
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            // اللي بينزل من نفسه يسكت لو فشل، ويكمّل المرة الجاية
            catch (e: Exception) { if (!auto) say("محتاج نت عشان ينزل. جرّب لما يكون فيه، وهيكمّل من مكانه.") }
            finally { download = null; autoRunning = false; local.update { it.copy(fontsLoading = false) } }
        }
    }

    override fun showIntro() = local.update { it.copy(intro = true) }
    override fun closeIntro() { prefs.edit { putBoolean("introSeen", true) }; local.update { it.copy(intro = false) } }
    override fun saveSettings(s: Settings) = cloud.saveSettings(s)
    override fun linkTathbeet(activity: Context) {
        val a = cloud.account.value ?: return
        if (m.tathbeet.state.value.busy) return
        viewModelScope.launch {
            val err = m.tathbeet.link(a) {
                try { cloud.googleToken(activity).let { it.id to it.idToken } } catch (e: androidx.credentials.exceptions.GetCredentialCancellationException) { null }
            }
            if (err == null) say("اتربط بتثبيت") else if (err.isNotEmpty()) say("الربط ما تمّش. التفاصيل في الإعدادات.")
        }
    }
    override fun unlinkTathbeet() { m.tathbeet.unlink(); say("الربط اتفك. أخطاؤك في «تثبيت» زي ما هي.") }
    override fun retryTathbeet() = m.tathbeet.retry()
    override fun savePlan(p: RamadanPlan) = cloud.savePlan(p)
    override fun saveMosque(m: Mosque) = cloud.saveMosque(m)

    /** مقاطع المسجد الممسوح ترجع للأساسي، فلا يضيع شيء من السجل */
    override fun deleteMosque(m: Mosque) {
        ui.value.entries.filter { it.mosque == m.id }.map { it.copy(mosque = "", updatedAt = System.currentTimeMillis()) }.let { if (it.isNotEmpty()) cloud.saveAll(it) }
        cloud.deleteMosque(m.id); say("اتمسح ${m.name}")
    }

    init {
        viewModelScope.launch {
            SelfInstall.failures.drop(1).collect {
                Insider.count("update_failed"); say("التحديث ما اتثبتش. جرّب تاني.")
                local.update { s -> s.copy(installing = false, updateAsk = false) }
            }
        }
    }

    // ---------- التحديث ----------
    override fun checkUpdate() = check(manual = true)

    /** اللي كان معروف عن التحديث ما بقاش صح، فنسأل من جديد */
    override fun setBeta(on: Boolean) {
        prefs.edit { putBoolean("beta", on) }
        local.update { it.copy(beta = on, update = null, updateAsk = false) }
        check(manual = false)
    }

    private fun check(manual: Boolean) {
        if (local.value.checkingUpdate || local.value.updateProgress != null) return
        local.update { it.copy(checkingUpdate = true) }
        val beta = local.value.beta
        viewModelScope.launch {
            runCatching { updater.newer(beta) }.fold(
                { r ->
                    // المفتاح اتغيّر وإحنا بنسأل: نسأل تاني
                    if (beta != local.value.beta) { local.update { it.copy(checkingUpdate = false) }; check(manual); return@launch }
                    lastCheck = System.currentTimeMillis()
                    // لو قال «بعدين» على نفس الإصدار، نفكّره بعد يوم؛ والكارت في الرئيسية يفضل موجود
                    val told = prefs.getInt("laterBuild", 0) == r?.build && lastCheck - prefs.getLong("laterAt", 0) < 24 * 3_600_000L
                    if (r != null && (manual || !told)) Insider.count("update_shown")
                    local.update { it.copy(update = r, updateAsk = r != null && (manual || !told)) }
                    if (manual && r == null) say("انت على أحدث نسخة ✓")
                },
                { if (manual) say("ما قدرتش أوصل للتحديثات. اتأكد من النت.") },
            )
            local.update { it.copy(checkingUpdate = false) }
        }
    }

    override fun startUpdate() {
        val r = local.value.update ?: return
        if (local.value.updateProgress != null) return
        Insider.count("update_tapped")
        // النافذة بتفضل مفتوحة لحد التركيب، عشان مايبقاش فيه حاجة مكتوبة تضيع لما التطبيق يتقفل
        local.update { it.copy(updateProgress = 0f, updateAsk = true) }
        viewModelScope.launch {
            runCatching { updater.download(r) { p -> local.update { it.copy(updateProgress = p) } } }
                .fold({ Insider.count("update_downloaded"); local.update { s -> s.copy(updateProgress = null) }; install(it) }) {
                    Insider.count("update_failed"); say("التنزيل ما كملش. جرّب تاني.")
                    local.update { s -> s.copy(updateProgress = null, updateAsk = false) }
                }
        }
    }

    override fun laterUpdate() {
        local.value.update?.let { r -> prefs.edit { putInt("laterBuild", r.build); putLong("laterAt", System.currentTimeMillis()) } }
        local.update { it.copy(updateAsk = false, installing = false) }
    }

    private fun install(apk: File) {
        if (updater.canInstall()) {
            waitingApk = null
            local.update { it.copy(installing = true, updateAsk = true) }
            viewModelScope.launch {
                runCatching { withContext(Dispatchers.IO) { SelfInstall.commit(m, apk) } }.onFailure {
                    // لو الطريقة دي مانفعتش، نفتح مثبّت أندرويد العادي
                    local.update { it.copy(installing = false, updateAsk = false) }
                    m.startActivity(updater.installIntent(apk))
                }
            }
        } else {
            waitingApk = apk
            local.update { it.copy(updateAsk = false) }
            say("اسمح لمشهود بتثبيت التحديثات، وارجع هنا")
            m.startActivity(updater.permissionIntent())
        }
    }
}

/** ينزل المصحف من غير ما حد يطلب: لسه ناقص، والشبكة مش على الباقة، والمستخدم ما وقّفوش */
fun autoMushaf(fonts: Int, unmetered: Boolean, stopped: Boolean) = fonts < MushafText.PAGES && unmetered && !stopped

/** «بعدين» بتسكّت تنبيه تنزيل المصحف ٣ أيام، ويرجع لحد ما ينزل */
fun hintSnoozed(at: Long, now: Long) = now - at in 0 until 3 * 86_400_000L

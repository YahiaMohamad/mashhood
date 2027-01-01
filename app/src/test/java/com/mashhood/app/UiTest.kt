package com.mashhood.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import android.content.Context
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "ar-w400dp-h860dp-xhdpi", application = android.app.Application::class)
class UiTest {
    @get:Rule val rule = createComposeRule()
    private val q = Quran(File("src/main/assets/quran_meta.txt").readText())
    private val today = LocalDate.of(2026, 12, 23)

    // خطوط الصفحات بتتحط من برّه (MASHHOOD_FONTS) عشان الصور؛ ومن غيرها الاختبار يمشي بخط حفص
    private val source by lazy {
        MushafSource(MushafText(File("src/main/assets/mushaf.txt").readLines(), q)) { p -> File(System.getProperty("mashhood.fonts").orEmpty(), "p$p.ttf").takeIf { it.exists() }?.let { android.graphics.Typeface.createFromFile(it) } }
    }

    private class Fake : Actions {
        val saved = ArrayList<Entry>(); val deleted = ArrayList<Entry>(); var imported = 0; var signIns = 0
        override fun save(e: Entry, message: String?) { saved += e }
        override fun delete(e: Entry) { deleted += e }
        override fun confirmImport() { imported++ }
        val mosques = ArrayList<Mosque>(); val settings = ArrayList<Settings>(); var introClosed = 0; var updates = 0; var laters = 0
        override fun startUpdate() { updates++ }
        override fun laterUpdate() { laters++ }
        val plans = ArrayList<RamadanPlan>(); var links = 0; var unlinks = 0
        override fun linkTathbeet(activity: Context) { links++ }
        override fun unlinkTathbeet() { unlinks++ }
        override fun savePlan(p: RamadanPlan) { plans += p }
        override fun saveMosque(m: Mosque) { mosques += m }
        override fun saveSettings(s: Settings) { settings += s }
        override fun closeIntro() { introClosed++ }
        override fun signIn(activity: Context) { signIns++ }
        var hadithClosed = 0; override fun closeHadith() { hadithClosed++ }
        var skips = 0; override fun skipSignIn() { skips++ }
        val betas = ArrayList<Boolean>(); override fun setBeta(on: Boolean) { betas += on }
    }
    private val fake = Fake()
    @org.junit.Before fun offline() { Family.online = false }
    @org.junit.Before fun zone() = java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone("Africa/Cairo"))

    private fun x(id: String, p: Prayer, st: Status, d: String, s: Int, a: Int, b: Int, stop: Int = 0, r2: Int = 0, short: Int = 0, note: String = "", review: Boolean = false) =
        Entry(id, p, st, d, s, a, b, stop, r2, short, note = note, review = review, createdAt = id.hashCode().toLong(), updatedAt = 0)

    private val demo = listOf(
        x("a", Prayer.FAJR, Status.DONE, "2026-12-22", 71, 1, 28, 20), x("b", Prayer.FAJR, Status.DONE, "2026-12-20", 67, 1, 30, note = "كانت طويلة شوية"),
        x("c", Prayer.MAGHRIB, Status.DONE, "2026-12-21", 2, 255, 256, short = 112), x("d", Prayer.MAGHRIB, Status.DONE, "2026-12-19", 76, 0, 31, short = 108),
        x("e", Prayer.MAGHRIB, Status.PLANNED, "2026-12-23", 17, 18, 24, 22), x("f", Prayer.FAJR, Status.PLANNED, "2026-12-24", 75, 1, 40, 25, 22),
        x("g", Prayer.ISHA, Status.PLANNED, "2026-12-22", 70, 19, 44, 35),
        x("h", Prayer.FAJR, Status.BACKLOG, "", 28, 76, 88, note = "قصة قارون"), x("i", Prayer.FAJR, Status.BACKLOG, "", 3, 138, 163, review = true),
        x("j", Prayer.MAGHRIB, Status.BACKLOG, "", 6, 59, 65, 62), x("k", Prayer.FAJR, Status.BACKLOG, "", 42, 20, 0), x("l", Prayer.ANY, Status.SAVED, "", 9, 107, 112, 110),
    )
    private fun ui(list: List<Entry>? = demo, theme: ThemeMode = ThemeMode.LIGHT, more: UiState.() -> UiState = { this }) = UiState(
        account = Account("u", "إمام المسجد", "imam@example.com"), cloud = CloudState(list, fromCache = false), now = today.atTime(10, 0), theme = theme, version = "0.1 (1)",
    ).more()

    private fun show(s: UiState, tab: Tab = Tab.HOME, edit: Entry? = null) = rule.setContent { MashhoodRoot(s, q, fake, tab, edit, source) }
    private fun shot(name: String) { rule.waitForIdle(); rule.onAllNodes(isRoot()).onFirst().captureRoboImage("build/shots/$name.png") }

    @Test fun signIn() {
        show(UiState(theme = ThemeMode.LIGHT)); shot("1-signin")
        rule.onNodeWithText("ادخل بحساب جوجل").performClick(); assertEquals(1, fake.signIns)
    }

    @Test fun home() {
        show(ui { copy(update = Release(9, "0.2", "الكالندر والمساجد", "", "", 1)) }); shot("2-home")
        rule.onAllNodesWithText("صليت بيها").onFirst().performScrollTo().performClick()
        assertEquals("g", fake.saved.single().id); assertEquals(Status.DONE, fake.saved.single().status); assertEquals("2026-12-22", fake.saved.single().date)
    }
    @Test fun homeDark() { show(ui(theme = ThemeMode.DARK)); shot("3-home-dark") }
    @Test fun homeEmpty() { show(ui(emptyList())); shot("4-home-empty") }
    @Test fun denied() { show(ui(null) { copy(cloud = CloudState(error = CloudError.DENIED)) }); shot("5-denied") }

    @Test fun log() {
        show(ui(), Tab.LOG); shot("6-log")
        rule.onNodeWithText("المغرب ٢").performClick()
        rule.onAllNodesWithText("نوح كاملة").assertCountEquals(0); rule.onNodeWithText("خواتيم الإنسان").assertExists()
    }

    @Test fun backlog() {
        show(ui(), Tab.BACKLOG); shot("7-backlog")
        rule.onAllNodesWithText("صليت بيه النهارده").onFirst().performClick()
        fake.saved.single().run { assertEquals(Status.DONE, status); assertEquals(today, day) }
    }
    @Test fun settings() { show(ui(), Tab.SETTINGS); shot("8-settings") }

    /** تسجيل جديد من أول الزرار لحد الحفظ: السورة، والوقفة، وحفظ */
    @Test fun quickRecord() {
        show(ui(), Tab.LOG)
        rule.onNodeWithContentDescription("سجّل قراءة").performClick(); shot("9-picker")
        rule.onNode(hasSetTextAction()).performTextInput("القيامه"); rule.onNodeWithText("القيامة").performClick()
        rule.onNodeWithText("وقفت عند").performTextInput("25"); rule.onNodeWithText("والتانية من").performTextInput("٢٢")
        rule.onNodeWithText("هتعيد ٤ آيات في أول الركعة التانية").assertExists(); shot("10-editor")
        rule.onNodeWithText("احفظ").performClick()
        fake.saved.single().run {
            assertEquals(75, surah); assertEquals(1 to 40, from to to); assertEquals(25, stop); assertEquals(22, r2From)
            assertEquals(Status.DONE, status); assertEquals(today, day); assertNull(problem(q))
        }
    }

    @Test fun editorBlocksBadStop() {
        show(ui(), edit = Entry(prayer = Prayer.FAJR, surah = 71, from = 1, to = 28, date = today.toString(), status = Status.DONE))
        rule.onNodeWithText("وقفت عند").performTextInput("40"); rule.onNodeWithText("احفظ").assertIsNotEnabled(); shot("11-editor-error")
        rule.onNodeWithText("٢٠، آخر ركوع").performClick(); rule.onNodeWithText("احفظ").assertIsEnabled()
        rule.onNodeWithText("سورة تانية").performScrollTo().performClick(); rule.onAllNodesWithText("الإخلاص").onFirst().performScrollTo().performClick()
        rule.onNodeWithText("احفظ").performClick()
        fake.saved.single().run { assertEquals(112, short); assertEquals(0, stop) }
    }

    @Test fun planTomorrowThenBacklog() {
        show(ui(), Tab.BACKLOG, Entry(prayer = Prayer.ANY, surah = 28, from = 76, to = 88))
        rule.onNodeWithText("بكرة").performScrollTo().performClick(); rule.onNodeWithText("احفظ").performClick()
        fake.saved.single().run { assertEquals(Status.PLANNED, status); assertEquals("2026-12-24", date); assertNotEquals(Prayer.ANY, prayer) }
    }

    @Test fun importDialog() {
        show(ui { copy(importing = demo) }); rule.onNodeWithText("استورد").performClick(); assertEquals(1, fake.imported)
    }

    // ---------- المرحلة التانية ----------
    private fun slot(d: String, p: Prayer, m: String = Mosque.MAIN) = rule.onNodeWithTag("slot/$d/${p.id}/$m")

    @Test fun calendar() {
        show(ui(), Tab.CALENDAR); shot("20-calendar")
        rule.onNodeWithText("شهر").performClick(); shot("21-month")
    }
    @Test fun calendarDark() { show(ui(theme = ThemeMode.DARK), Tab.CALENDAR); shot("22-calendar-dark") }

    /** معيار النجاح: 3 أيام في كام دوسة. كل خانة: دوسة تفتح القايمة ودوسة تختار. */
    @Test fun tapToPlace() {
        show(ui(), Tab.CALENDAR)
        rule.onNodeWithTag("week").performScrollToKey("2026-12-24")
        slot("2026-12-24", Prayer.MAGHRIB).performClick(); rule.waitForIdle()
        rule.onAllNodes(isRoot()).onLast().captureRoboImage("build/shots/23-slot-sheet.png")
        // المناسب للمغرب يطلع الأول: الأنعام 59-65
        rule.onNodeWithText("الأنسب الأول").performClick(); rule.onNode(hasText("الأنعام من ٥٩ لـ ٦٥") and hasAnyAncestor(hasTestTag("slotSheet")), true).performClick()
        fake.saved.single().run { assertEquals("j", id); assertEquals("2026-12-24", date); assertEquals(Prayer.MAGHRIB, prayer); assertEquals(Status.PLANNED, status) }
    }

    @Test fun dragFromTray() {
        show(ui(), Tab.CALENDAR); rule.onNodeWithTag("week").performScrollToKey("2026-12-24"); rule.waitForIdle()
        val to = slot("2026-12-24", Prayer.ISHA).fetchSemanticsNode().boundsInRoot.center
        val tray = rule.onNodeWithTag("tray/j").performScrollTo(); rule.waitForIdle(); val from = tray.fetchSemanticsNode().boundsInRoot
        tray.performTouchInput { down(center); advanceEventTime(900); moveBy(androidx.compose.ui.geometry.Offset(0f, -20f)) }
        tray.performTouchInput { moveTo(androidx.compose.ui.geometry.Offset(to.x - from.left, to.y - from.top)) }
        shot("24-dragging"); tray.performTouchInput { up() }; rule.waitForIdle()
        fake.saved.single().run { assertEquals("j", id); assertEquals(Prayer.ISHA, prayer); assertEquals("2026-12-24", date) }
    }

    @Test fun dropOnBusySlotSwaps() {
        show(ui(), Tab.CALENDAR); rule.waitForIdle(); rule.onNodeWithTag("week").performScrollToKey("2026-12-23"); rule.waitForIdle()
        val to = slot("2026-12-23", Prayer.MAGHRIB).fetchSemanticsNode().boundsInRoot.center
        val tray = rule.onNodeWithTag("tray/j").performScrollTo(); rule.waitForIdle(); val from = tray.fetchSemanticsNode().boundsInRoot
        tray.performTouchInput { down(center); advanceEventTime(900); moveBy(androidx.compose.ui.geometry.Offset(0f, -20f)); moveTo(androidx.compose.ui.geometry.Offset(to.x - from.left, to.y - from.top)); up() }
        rule.waitForIdle(); assertTrue(fake.saved.isEmpty()); rule.onNodeWithText("حطه مكانه").performClick()
        assertEquals(listOf("e" to Status.BACKLOG, "j" to Status.PLANNED), fake.saved.map { it.id to it.status })
    }

    @Test fun mosqueEditor() {
        show(ui(), Tab.SETTINGS); rule.onNodeWithText("ضيف مسجد").performScrollTo().performClick()
        rule.onNodeWithText("احفظ").assertIsNotEnabled(); rule.onNodeWithText("اسم المسجد").performTextInput("مسجد النور")
        rule.onNodeWithText("الجمعة").performScrollTo().performClick(); shot("25-mosque"); rule.onNodeWithText("احفظ").performClick()
        fake.mosques.single().run { assertEquals("مسجد النور", name); assertEquals(setOf(java.time.DayOfWeek.FRIDAY), of(Prayer.FAJR).days); assertTrue(of(Prayer.ISHA).days.isEmpty()) }
    }

    @Test fun settingsOccasions() {
        show(ui(), Tab.SETTINGS); rule.onNodeWithTag("settings").performScrollToNode(hasText("المواسم والمناسبات والتاريخ الهجري")); rule.onNodeWithText("المواسم والمناسبات والتاريخ الهجري").performClick(); rule.waitForIdle(); rule.onNodeWithText("مقطع من الكهف").performClick(); shot("26-occasions")
        assertEquals(18, fake.settings.single().friday)
    }

    @Test fun twoMosquesAndOldRules() {
        val two = listOf(Mosque(name = "مسجد الرحمة", prefs = Mosque.defaults + (Prayer.ISHA to Mosque.defaults.getValue(Prayer.ISHA).copy(days = emptySet()))),
            Mosque("n", "مسجد النور", Mosque.defaults.mapValues { (p, x) -> x.copy(days = if (p == Prayer.ISHA) WEEK.toSet() else emptySet()) }))
        show(ui { copy(cloud = cloud.copy(mosques = two, oldRules = true)) }, Tab.CALENDAR); shot("27-two-mosques")
        slot("2026-12-23", Prayer.ISHA, "n").assertExists(); slot("2026-12-23", Prayer.ISHA).assertDoesNotExist()
    }

    @Test fun intro() {
        show(UiState(theme = ThemeMode.LIGHT, intro = true)); shot("30-intro1")
        for (i in 2..5) { rule.onNodeWithText("التالي").performClick(); shot("30-intro$i") }
        rule.onNodeWithText("السابق").performClick(); rule.onNodeWithText("التالي").performClick()
        rule.onNodeWithText("ابدأ").performClick(); assertEquals(1, fake.introClosed)
    }
    @Test @Config(qualifiers = "ar-w320dp-h560dp-hdpi") fun introSmall() { show(UiState(theme = ThemeMode.DARK, intro = true)); rule.onNodeWithText("التالي").performClick(); shot("31-intro-small") }

    private val rel = Release(9, "0.3", "المصحف جوه التطبيق، وتعليم المقاطع.\nتحديد البداية والوقفة بالدوس.", "", "", 1)
    @Test fun updateDialog() {
        show(ui { copy(update = rel, updateAsk = true) }); rule.waitForIdle()
        rule.onAllNodes(isRoot()).onLast().captureRoboImage("build/shots/32-update.png")
        rule.onNode(hasText("حدّث دلوقتي") and hasAnyAncestor(isDialog())).performClick(); rule.onNodeWithText("بعدين").performClick(); assertEquals(1 to 1, fake.updates to fake.laters)
    }
    @Test fun updateDialogBeforeSignIn() { show(UiState(theme = ThemeMode.LIGHT, update = rel, updateAsk = true, updateProgress = 0.4f)); rule.onNodeWithText("بينزل ٤٠٪").assertExists(); rule.onNodeWithText("بعدين").assertDoesNotExist() }

    // ---------- المصحف ----------
    private fun ayah(s: String, a: Int) = rule.onAllNodesWithContentDescription("$s آية ${ar(a)}", substring = true).onFirst()

    @Test fun mushafSelect() {
        show(ui { copy(page = 522, fonts = 20) }, Tab.MUSHAF); shot("40-mushaf")
        // الذاريات 47-60 بوقفة 55 وإعادتها، كلها بالدوس
        ayah("الذاريات", 47).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick); shot("41-first")
        rule.onNodeWithText("دوس على آخر آية، حتى لو في صفحة تانية").assertExists()
        rule.onNodeWithText("آخر السورة ٦٠").performScrollTo().performClick()
        ayah("الذاريات", 51).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick); shot("42-stop")
        rule.onNodeWithText("لقايمة الانتظار").performClick()
        fake.saved.single().run { assertEquals(listOf(51, 47, 60, 51), listOf(surah, from, to, stop)); assertEquals(Status.BACKLOG, status) }
    }

    @Test fun mushafMarks() { show(ui { copy(page = 134, fonts = 604) }, Tab.MUSHAF); shot("43-marks") }
    @Test fun mushafDark() { show(ui(theme = ThemeMode.DARK) { copy(page = 577, fonts = 604) }, Tab.MUSHAF); shot("44-mushaf-dark") }
    @Test fun mushafOpening() { show(ui { copy(page = 1, fonts = 604) }, Tab.MUSHAF); shot("45-fatiha") }
    @Test fun mushafLast() { show(ui { copy(page = 604, fonts = 604) }, Tab.MUSHAF); shot("46-last") }
    @Test fun mushafNoFont() { show(ui { copy(page = 283, fonts = 3, fontsLoading = true) }, Tab.MUSHAF); shot("47-nofont") }

    @Test fun mushafIndex() {
        show(ui { copy(fonts = 604) }, Tab.MUSHAF); rule.onNodeWithContentDescription("الفهرس").performClick(); rule.onNode(hasSetTextAction()).performTextInput("القيامه")
        rule.onNodeWithText("٧٥. القيامة").performClick(); rule.waitForIdle(); rule.onNodeWithText("صفحة ٥٧٧", substring = true).assertExists()
    }

    @Test fun editorToMushafAndBack() {
        show(ui { copy(fonts = 604) }, edit = Entry(prayer = Prayer.FAJR, surah = 75, from = 1, to = 40, date = "2026-12-23", status = Status.DONE))
        rule.onNodeWithText("حدد من المصحف").performScrollTo().performClick(); rule.waitForIdle()
        ayah("القيامة", 25).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        rule.onNodeWithText("التانية من ٢٦").performScrollTo().performClick(); ayah("القيامة", 22).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick); shot("48-qiyamah")
        rule.onNodeWithText("سجّله أو سكّنه").performClick(); rule.onNodeWithText("احفظ").performClick()
        fake.saved.single().run { assertEquals(25, stop); assertEquals(22, r2From); assertEquals("2026-12-23", date); assertEquals(Prayer.FAJR, prayer) }
    }

    @Test fun prayerView() { show(ui { copy(fonts = 604) }); rule.onNodeWithText("وضع الصلاة").performScrollTo().performClick(); shot("49-prayer"); rule.onNodeWithText("افتحه في المصحف").performClick(); rule.onNodeWithTag("view").assertExists() }

    @Test fun backlogInMushafOrder() {
        show(ui(), Tab.BACKLOG)
        val y = listOf("آل عمران من ١٣٨ لـ ١٦٣", "الأنعام من ٥٩ لـ ٦٥").map { rule.onNodeWithText(it).fetchSemanticsNode().positionInRoot.y }
        assertTrue(y[0] < y[1]); rule.onNodeWithText("الجزء ٤").assertExists()
    }

    // ---------- المواعيد والوقت ----------
    private val timed = Mosque(name = "مسجد الرحمة", prefs = Mosque.defaults + (Prayer.FAJR to Mosque.defaults.getValue(Prayer.FAJR).copy(iqama = 20, until = 360)) + (Prayer.MAGHRIB to Mosque.defaults.getValue(Prayer.MAGHRIB).copy(iqama = 10)))
    private val paced = Settings(sampleMin = 9f)
    private fun timedUi(list: List<Entry> = demo) = ui(list) { copy(cloud = cloud.copy(mosques = listOf(timed), settings = paced)) }

    @Test fun homeTimes() {
        show(timedUi(demo.filter { it.id != "g" } + x("z", Prayer.FAJR, Status.PLANNED, "2026-12-23", 3, 138, 163))); shot("50-home-times")
        rule.onNodeWithText("ومعاك ٢٥ دقيقة لحد ٦:٠٠", substring = true).assertExists(); rule.onNodeWithText("اكتب الإقامة، وأحسب لك معاك وقت قد إيه").assertDoesNotExist()
    }
    @Test fun homeAsksForIqama() { show(ui()); rule.onNodeWithText("اكتب الإقامة، وأحسب لك معاك وقت قد إيه").performScrollTo().performClick(); rule.onNodeWithText("الإقامة بعد الأذان بكام دقيقة").assertExists() }
    @Test fun slotTimes() {
        show(timedUi(demo.filter { it.id != "f" }), Tab.CALENDAR); rule.onNodeWithTag("week").performScrollToKey("2026-12-24"); shot("51-calendar-times"); slot("2026-12-24", Prayer.FAJR).performClick(); rule.waitForIdle()
        rule.onAllNodes(isRoot()).onLast().captureRoboImage("build/shots/52-slot-times.png")
        rule.onNodeWithText("يكفوا ٨ صفحات وربع", substring = true).assertExists(); rule.onNodeWithText("حوالي ٩ دقايق", substring = true).assertExists()
    }
    @Test fun mosqueTimes() {
        show(ui(), Tab.SETTINGS); rule.onNodeWithContentDescription("عدّل المسجد").performScrollTo().performClick()
        rule.onNodeWithText("الإقامة بعد الأذان بكام دقيقة").performScrollTo().performTextInput("20"); rule.onNodeWithText("أخلص قبل ساعة معينة").performScrollTo().performClick(); rule.waitForIdle()
        rule.onAllNodes(isRoot()).onLast().captureRoboImage("build/shots/53-clock.png")
        rule.onNodeWithText("تمام").performClick(); rule.onNodeWithText("أخلص قبل ٦:٠٠ ص").assertExists(); shot("54-mosque-times"); rule.onNodeWithText("احفظ").performClick()
        fake.mosques.single().of(Prayer.FAJR).run { assertEquals(20, iqama); assertEquals(360, until) }
    }
    @Test fun paceSettings() {
        show(ui(), Tab.SETTINGS); rule.onNodeWithText("الصلاة كلها (دقايق)").performScrollTo().performTextInput("9"); shot("55-pace")
        assertEquals(9f, fake.settings.last().sampleMin)
        rule.onNodeWithText("غيّر المدينة").performScrollTo().performClick(); rule.waitForIdle(); rule.onNodeWithText("الجيزة").performClick(); assertEquals("giza", fake.settings.last().city)
    }
    @Test fun recordMinutes() {
        show(timedUi(), edit = Entry(prayer = Prayer.FAJR, surah = 67, from = 1, to = 30, date = "2026-12-23", status = Status.DONE))
        rule.onNodeWithText("الصلاة خدت كام دقيقة؟").performScrollTo().performTextInput("١٣"); shot("56-minutes"); rule.onNodeWithText("احفظ").performClick(); assertEquals(13, fake.saved.single().minutes)
    }
    @Test @Config(qualifiers = "ar-w320dp-h640dp-hdpi") fun smallTabs() { show(timedUi(), Tab.BACKLOG); shot("57-small-tabs") }

    // ---------- رمضان ----------
    @Test fun ramadanSetup() {
        show(ui { copy(now = LocalDate.of(2027, 1, 10).atTime(10, 0)) }); rule.onNodeWithText("جهّز خطة التراويح والتهجد").performScrollTo().performClick(); shot("60-ramadan-setup")
        rule.onNodeWithText("هتختم ليلة ٣٠. لو الشهر طلع ٢٩ هيتبقى ورد ليلة.").assertExists()
        rule.onNodeWithText("أختم ليلة ٢٩").performClick(); assertEquals(29, fake.plans.last().finish)
        rule.onAllNodesWithText("٤").onFirst().performClick(); rule.onNodeWithText("يكمّل ختمة التراويح").performScrollTo().performClick(); assertTrue(fake.plans.last().joined); assertEquals(4, fake.plans.last().tahajjud)
    }
    private fun inRamadan(p: RamadanPlan, list: List<Entry> = demo) = ui(list) { copy(now = LocalDate.of(2027, 2, 11).atTime(20, 0), cloud = cloud.copy(plans = listOf(p), settings = paced)) }
    @Test fun ramadanNights() {
        show(inRamadan(RamadanPlan(1448))); shot("61-ramadan-home"); rule.onNodeWithText("ليلة ٥ رمضان").performClick(); rule.waitForIdle()
        rule.onNodeWithTag("nights").performScrollToNode(hasText("ليلة ٥"));
        rule.onNodeWithText("النساء من ٢٤ لـ ١٤٧").performClick(); shot("62-ramadan-night")
        rule.onNodeWithText("ما صلّيتش الليلة دي").performScrollTo().performClick(); assertEquals(mapOf("t5" to -1), fake.plans.last().actual)
    }
    @Test fun ramadanStop() {
        show(inRamadan(RamadanPlan(1448))); rule.onNodeWithText("ليلة ٥ رمضان").performClick(); rule.waitForIdle(); rule.onNodeWithText("النساء من ٢٤ لـ ١٤٧").performClick()
        rule.onNodeWithText("وقفت عند آية تانية").performScrollTo().performClick(); rule.onNode(hasText("٦") and hasClickAction() and hasAnyAncestor(hasTestTag("stop"))).performScrollTo().performClick(); shot("63-stop"); rule.onNodeWithText("سجّل").performScrollTo().performClick()
        val r = Ramadan(q, RamadanPlan(1448), 0); assertEquals(r.session(Prayer.TARAWEEH, 5)!!.rakahs[5].end, fake.plans.last().actual["t5"])
    }
    @Test fun ramadanOwn() {
        val p = RamadanPlan(1448, khatma = false, tahajjud = 4, from = 1)
        show(inRamadan(p, listOf(x("t1", Prayer.TARAWEEH, Status.PLANNED, "2027-02-11", 12, 1, 29, 18), x("t2", Prayer.TAHAJJUD, Status.PLANNED, "2027-02-11", 50, 1, 45, 30)))); shot("64-home-own")
        rule.onNodeWithText("ليلة ٥ رمضان").performClick(); rule.waitForIdle(); shot("65-own"); rule.onAllNodesWithText("ضيف مقطع").onLast().performScrollTo().performClick()
        rule.onNode(hasSetTextAction()).performTextInput("مريم"); rule.onNode(hasText("مريم") and !hasSetTextAction()).performClick(); rule.onNodeWithText("احفظ").performClick()
        fake.saved.single().run { assertTrue(prayer in Prayer.ramadan); assertTrue(date >= "2027-02-11"); assertEquals(19, surah) }
    }

    // ---------- أخطاء تثبيت ----------
    private fun mk(id: String, s: Int, a: Int, p: Int, t: MistakeType, note: String = "", group: String = "") = MushafText(File("src/main/assets/mushaf.txt").readLines(), q).ayah(s, a).let { Mistake(id, s, a, p, it[p - 1], t, note, group) }
    private val wrong by lazy { listOf(mk("1", 51, 49, 2, MistakeType.FORGOT_WORD, "بنسى كل", ""), mk("2", 51, 50, 1, MistakeType.TASHKEEL), mk("3", 51, 50, 2, MistakeType.STUCK_MIDWAY, "", "g"), mk("4", 51, 50, 3, MistakeType.STUCK_MIDWAY, "", "g"), mk("5", 51, 50, 3, MistakeType.SUBSTITUTED_WORD), mk("6", 17, 20, 3, MistakeType.FORGOT_WORD)) }
    private fun linked(more: UiState.() -> UiState = { this }) = ui { copy(page = 522, fonts = 604, link = LinkState("imam@example.com", loaded = true, list = wrong)).more() }

    @Test fun mistakesOnMushaf() {
        show(linked(), Tab.MUSHAF); shot("70-mistakes")
        // دوسة على كلمة عليها خطأ تفتح ملاحظتها، ومنها يبدأ التحديد
        val to = ayah("الذاريات", 50).fetchSemanticsNode().boundsInRoot.center; val at = rule.onNodeWithTag("mushaf").fetchSemanticsNode().positionInRoot
        rule.onNodeWithTag("mushaf").performTouchInput { click(androidx.compose.ui.geometry.Offset(to.x - at.x, to.y - at.y)) }
        rule.waitForIdle(); rule.onNodeWithText("الذاريات ٥٠، خطأ في التشكيل أو التجويد").assertExists(); rule.onNodeWithTag("panel").assertDoesNotExist()
        rule.onNodeWithText("ابدأ مقطع من الآية دي").performClick(); rule.waitForIdle(); rule.onNodeWithText("الذاريات من ٥٠").assertExists()
    }
    @Test fun mistakesDark() { show(linked { copy(theme = ThemeMode.DARK) }, Tab.MUSHAF); shot("71-mistakes-dark") }
    @Test fun mistakesInSelection() {
        show(linked(), Tab.MUSHAF); rule.onAllNodesWithContentDescription("الذاريات آية ٤٧").onFirst().performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        rule.onNodeWithText("آخر السورة ٦٠").performScrollTo().performClick(); rule.onNodeWithText("عندك فيه ٤ أخطاء", substring = true).assertExists(); shot("72-mistakes-selection")
    }
    @Test fun mistakesBeforePrayer() { show(linked()); rule.onNodeWithText("خطأ").assertExists(); rule.onNodeWithText("وضع الصلاة").performScrollTo().performClick(); rule.onNodeWithText("خد بالك: خطأ من «تثبيت»").assertExists(); shot("73-mistakes-prayer") }
    @Test fun linkSettings() {
        show(ui(), Tab.SETTINGS); rule.onNodeWithTag("settings").performScrollToNode(hasText("اربط تثبيت")); rule.waitForIdle(); rule.onNodeWithText("اربط تثبيت").performClick(); assertEquals(1, fake.links); shot("74-link")
        rule.onNodeWithTag("settings").performScrollToNode(hasText("الإسراء ٧٨")); shot("75-settings-end")
    }
    @Test fun linkedSettings() { show(linked(), Tab.SETTINGS); rule.onNodeWithTag("settings").performScrollToNode(hasText("فك الربط")); rule.onNodeWithText("مربوط، وعندك ٥ أخطاء").assertExists(); rule.onNodeWithText("فك الربط").performClick(); assertEquals(1, fake.unlinks) }

    /** خطأين شائعين في أماكنهم الصح: نسيان «عنده» في الأنعام ٢، وإبدال آخر الأنعام ٥ */
    @Test fun realMistakes() {
        val l = listOf(mk("a", 6, 2, 11, MistakeType.FORGOT_WORD), mk("b", 6, 5, 12, MistakeType.SUBSTITUTED_WORD, "قلت: يكذبون"))
        show(ui { copy(page = 128, fonts = 604, link = LinkState("a", loaded = true, list = l)) }, Tab.MUSHAF); shot("77-colors")
        rule.onNodeWithText("نسيان كلمة").assertExists(); rule.onNodeWithText("إبدال كلمة").assertExists(); rule.onNodeWithText("ترك الوقف اللازم").assertDoesNotExist()
    }

    // ---------- التخطّي وعن الناشر ----------
    @Test fun skipSignIn() { show(UiState(theme = ThemeMode.LIGHT)); shot("80-signin"); rule.onNodeWithText("تخطّي").performScrollTo().performClick(); assertEquals(1, fake.skips) }

    private fun guest(list: List<Entry> = demo) = UiState(cloud = CloudState(list, fromCache = false, guest = true), now = today.atTime(10, 0), theme = ThemeMode.LIGHT)
    /** كل التابات شغالة من غير حساب */
    @Test fun guestUsesEverything() {
        show(guest()); shot("81-guest-home"); rule.onNodeWithText("على الموبايل بس").assertDoesNotExist()
        for (t in listOf("الكالندر", "المصحف", "الانتظار", "السجل")) { rule.onAllNodesWithText(t).onLast().performClick(); rule.waitForIdle() }
        rule.onNodeWithContentDescription("سجّل قراءة").performClick(); rule.onNode(hasSetTextAction()).performTextInput("القيامه"); rule.onNodeWithText("القيامة").performClick(); rule.onNodeWithText("احفظ").performClick(); assertEquals(75, fake.saved.single().surah)
    }
    @Test fun guestSettings() {
        show(guest(), Tab.SETTINGS); shot("82-guest-settings"); rule.onNodeWithTag("settings").performScrollToNode(hasText("ادخل بحساب جوجل")); rule.onNodeWithText("ادخل بحساب جوجل").performClick(); assertEquals(1, fake.signIns)
        rule.onNodeWithTag("settings").performScrollToNode(hasText("محتاج تدخل بحساب جوجل الأول", substring = true)); rule.onNodeWithText("اربط تثبيت").assertDoesNotExist(); rule.onNodeWithText("اخرج من الحساب").assertDoesNotExist()
    }
    @Test fun publisher() {
        show(ui(), Tab.SETTINGS); rule.onNodeWithText("تطبيقاتنا").performClick()
        rule.waitUntil(5000) { rule.onAllNodesWithText("تثبيت").fetchSemanticsNodes().isNotEmpty() }; Thread.sleep(400); shot("83-publisher")
        rule.onNodeWithText("ميقات").assertExists(); rule.onNodeWithText("رفيق الإمام").assertDoesNotExist(); rule.onNodeWithContentDescription("رجوع").performClick(); rule.onNodeWithTag("settings").assertExists()
    }

    @Test fun familyButtons() {
        val app = org.robolectric.RuntimeEnvironment.getApplication(); Family.online = false
        File(app.cacheDir, "catalog").mkdirs()
        fun v(c: Int) = """{"versionCode":$c,"versionName":"1","url":"https://github.com/YahiaMohamad/x/releases/download/a/x.apk","sha256":"ab","size":1}"""
        File(app.cacheDir, "catalog/versions.json").writeText("""{"com.tathbeet.app":${v(9)},"com.salahpath.app.adhan":${v(2)},"com.salahpath.app.azkar":${v(3)}}""")
        for ((id, code) in listOf("com.tathbeet.app" to 1, "com.salahpath.app.adhan" to 2))
            org.robolectric.Shadows.shadowOf(app.packageManager).installPackage(android.content.pm.PackageInfo().apply { packageName = id; @Suppress("DEPRECATION") run { versionCode = code } })
        show(ui(), Tab.SETTINGS); rule.onNodeWithText("تطبيقاتنا").performClick()
        val list = rule.onNode(hasScrollToNodeAction())
        list.performScrollToNode(hasTestTag("get/com.tathbeet.app")); rule.onNodeWithTag("get/com.tathbeet.app").assertTextEquals("حدّث"); shot("84-update")
        list.performScrollToNode(hasTestTag("get/com.salahpath.app.adhan")); rule.onNodeWithTag("get/com.salahpath.app.adhan").assertTextEquals("افتح")
        list.performScrollToNode(hasTestTag("get/com.salahpath.app.azkar")); rule.onNodeWithTag("get/com.salahpath.app.azkar").assertTextEquals("نزّل")
    }

    // ---------- صور الكتالوج: بيانات عامة، مش بيانات حد ----------
    private val show = listOf(
        x("p1", Prayer.FAJR, Status.PLANNED, "2026-12-23", 50, 1, 45, 30), x("p2", Prayer.MAGHRIB, Status.PLANNED, "2026-12-23", 87, 1, 19, short = 112), x("p3", Prayer.ISHA, Status.PLANNED, "2026-12-23", 36, 1, 27, 17),
        x("p4", Prayer.FAJR, Status.PLANNED, "2026-12-24", 55, 1, 78, 45), x("p5", Prayer.MAGHRIB, Status.PLANNED, "2026-12-24", 2, 284, 286, 285), x("p6", Prayer.FAJR, Status.BACKLOG, "", 12, 1, 20, 14), x("p7", Prayer.ISHA, Status.BACKLOG, "", 24, 35, 46, 40), x("p8", Prayer.MAGHRIB, Status.BACKLOG, "", 59, 18, 24, 21),
    )
    private fun showcase(more: UiState.() -> UiState = { this }) = ui(show) { copy(fonts = 604, account = Account("", "", ""), cloud = cloud.copy(mosques = listOf(timed.copy(prefs = timed.prefs.mapValues { it.value.copy(winter = PageRange(0.5f, 3.5f)) })), settings = paced)).more() }
    @Test fun catalogHome() { show(showcase()); shot("90-catalog-home") }
    @Test fun catalogCalendar() { show(showcase(), Tab.CALENDAR); rule.onNodeWithTag("week").performScrollToKey("2026-12-23"); shot("91-catalog-calendar") }
    @Test fun catalogMushaf() {
        show(showcase { copy(page = 548, cloud = cloud.copy(entries = emptyList())) }, Tab.MUSHAF); ayah("الحشر", 18).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick); rule.onNodeWithText("آخر السورة ٢٤").performScrollTo().performClick()
        ayah("الحشر", 21).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick); shot("92-catalog-mushaf")
    }

    // ---------- أحاديث للإمام ----------
    private val allHadiths by lazy { Hadith.parse(File("src/main/assets/hadith.json").readText()) }
    @Test fun hadithOfTheDay() {
        show(ui { copy(hadiths = allHadiths, hadithDay = HadithDay(0, 1)) }); shot("95-hadith"); rule.onNodeWithText(allHadiths[0].text).assertExists(); rule.onNodeWithText(allHadiths[1].text).assertDoesNotExist()
        rule.onNodeWithContentDescription("اقفل حديث النهارده").performClick(); assertEquals(1, fake.hadithClosed)
        rule.onNodeWithText("كل الأحاديث").performClick(); shot("96-hadiths"); rule.onNodeWithText(allHadiths[1].text).assertExists()
    }
    @Test fun hadithsFinished() {
        show(ui { copy(hadiths = allHadiths, hadithDay = HadithDay(13, 1)) }); rule.onNodeWithText("للإمام").assertDoesNotExist()
        rule.onNodeWithContentDescription("الإعدادات").performClick(); rule.onNodeWithTag("settings").performScrollToNode(hasText("أحاديث للإمام")); rule.waitForIdle(); rule.onNodeWithText("أحاديث للإمام").performClick(); rule.onNodeWithText(allHadiths[0].text).assertExists()
    }

    // ---------- الرأي ----------
    @Test fun feedbackFromPublisher() {
        Family.online = false; Insider.live = false; Insider.init(org.robolectric.RuntimeEnvironment.getApplication())
        show(ui()); rule.onNodeWithContentDescription("الإعدادات").performClick()
        rule.onNodeWithText("تطبيقاتنا").performClick()
        rule.waitUntil(5000) { rule.onAllNodesWithText("تثبيت").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("العبد الفقير", substring = true).assertDoesNotExist(); shot("97-apps")
        rule.onNodeWithContentDescription("رجوع").performClick()
        rule.onNodeWithTag("settings").performScrollToNode(hasText("عن الناشر")); rule.onNodeWithText("عن الناشر").performClick()
        rule.waitUntil(5000) { rule.onAllNodesWithText("العبد الفقير", substring = true).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("بنعدّ أرقام", substring = true).assertDoesNotExist(); shot("97-publisher")
        rule.onNodeWithContentDescription("رجوع").performClick()
        rule.onNodeWithTag("settings").performScrollToNode(hasText("تطبيقاتنا")); rule.onNodeWithText("تطبيقاتنا").performClick()
        rule.onNodeWithContentDescription("ابعت رأيك أو مشكلة").performClick(); rule.onNodeWithText("ابعت").assertIsNotEnabled()
        rule.onNode(hasSetTextAction() and hasText("إيه اللي حصل؟")).performTextInput("الصفحة مش ظاهرة")
        rule.onNodeWithText("ضيف صورة الشاشة اللي كنت فيها").performScrollTo().performClick(); rule.onNodeWithContentDescription("شيل الصورة").assertExists(); shot("98-feedback")
        rule.onNodeWithText("ابعت").performScrollTo().performClick(); rule.waitForIdle()
        assertEquals("وصلنا، شكرًا", org.robolectric.shadows.ShadowToast.getTextOfLatestToast())
        // رجع لنفس الصفحة
        rule.onNodeWithText("إيه اللي حصل؟").assertDoesNotExist(); rule.onNodeWithText("تطبيقاتنا").assertExists()
    }

    // ---------- الواجهة الموحّدة (family-ui.md) ----------
    /** 💬 و⚙️ في الخمس أقسام، والإعدادات صفحة بترجع لنفس القسم */
    @Test fun barOnEverySection() {
        show(ui { copy(fonts = 604) })
        for ((i, t) in listOf("الرئيسية", "الكالندر", "المصحف", "الانتظار", "السجل").withIndex()) {
            rule.onAllNodesWithText(t).onLast().performClick(); rule.waitForIdle()
            rule.onNodeWithContentDescription("ابعت رأيك أو مشكلة").assertExists()
            shot("u$i-tab")
            rule.onNodeWithContentDescription("الإعدادات").performClick(); rule.waitForIdle()
            rule.onNodeWithTag("settings").assertExists(); rule.onNodeWithText("السجل").assertDoesNotExist()
            rule.onNodeWithText("ابعت رأيك").assertIsDisplayed(); rule.onNodeWithText("تطبيقاتنا").assertIsDisplayed()
            rule.onNodeWithContentDescription("الإعدادات").assertDoesNotExist()
            rule.onNodeWithContentDescription("رجوع").performClick(); rule.waitForIdle()
            rule.onNodeWithTag("settings").assertDoesNotExist()
        }
    }

    @Test fun downloadStates() {
        var s by androidx.compose.runtime.mutableStateOf(ui { copy(fonts = 0) })
        rule.setContent { MashhoodRoot(s, q, fake, Tab.SETTINGS, null, source) }
        fun at(text: String) = rule.onNodeWithTag("settings").performScrollToNode(hasText(text))
        at("نزّل المصحف كله")
        s = ui { copy(fonts = 420, fontsLoading = true) }; at("٤٢٠ من ٦٠٤"); rule.onNodeWithText("وقّف").assertExists()
        s = ui { copy(fonts = 420) }; at("نزل ٤٢٠ من ٦٠٤"); rule.onNodeWithText("كمّل").assertExists()
        s = ui { copy(fonts = 604) }; at("المصحف كله على موبايلك ✓"); rule.onNodeWithText("كمّل").assertDoesNotExist(); rule.onNodeWithText("نزّل المصحف كله").assertDoesNotExist()
    }

    @Test fun settingsLight() { show(ui { copy(fonts = 420) }, Tab.SETTINGS); shot("u5-settings"); rule.onNodeWithTag("settings").performScrollToNode(hasText("اشرح لي التطبيق")); shot("u6-settings-end") }
    @Test fun settingsDark() { show(ui(theme = ThemeMode.DARK), Tab.SETTINGS); shot("u7-settings-dark") }
    @Test @Config(qualifiers = "ar-w360dp-h740dp-xhdpi", fontScale = 2f) fun bigFontHome() { show(ui()); shot("v1-big-home") }
    @Test @Config(qualifiers = "ar-w360dp-h740dp-xhdpi", fontScale = 2f) fun bigFontSettings() { show(ui(), Tab.SETTINGS); shot("v2-big-settings") }
    @Test @Config(qualifiers = "ar-w360dp-h740dp-xhdpi", fontScale = 2f) fun bigFontMushaf() { show(ui(), Tab.MUSHAF); shot("v3-big-mushaf") }
    @Test @Config(qualifiers = "ar-w800dp-h600dp-mdpi") fun wideScreen() { show(ui()); shot("v4-wide") }

    // ---------- الدوسة تقرا، مش تعدّل ----------
    @Test fun tapReadsInMushaf() {
        show(ui { copy(fonts = 604) }, Tab.CALENDAR)
        rule.onNodeWithTag("tray/j").performScrollTo().performClick()
        rule.onNodeWithTag("view").assertExists(); rule.onNodeWithTag("panel").assertDoesNotExist(); shot("99-view")
        // «اقفل» يرجّع للكالندر
        rule.onNodeWithContentDescription("اقفل المقطع").performClick(); rule.onNodeWithTag("week").assertExists()
        rule.onNodeWithTag("tray/j").performScrollTo().performClick(); rule.onNodeWithText("عدّل").performClick(); rule.onNodeWithText("احفظ").assertExists()
    }
    @Test fun tapInBacklogListReads() {
        show(ui { copy(fonts = 604) }, Tab.BACKLOG)
        val e = ui().entries.filter { it.status == Status.BACKLOG && it.complete }.inMushafOrder(q).first()
        rule.onAllNodesWithText(e.title(q)).onFirst().performClick()
        rule.onNodeWithTag("view").assertExists(); rule.onNodeWithText("احفظ").assertDoesNotExist()
    }

    // ---------- ذيل الرئيسية (§1.9) ----------
    private fun installApp(id: String) {
        val pm = org.robolectric.Shadows.shadowOf(org.robolectric.RuntimeEnvironment.getApplication().packageManager)
        pm.installPackage(android.content.pm.PackageInfo().apply { packageName = id; @Suppress("DEPRECATION") versionCode = 1 })
    }

    @Test fun homeFooter() {
        installApp("com.tathbeet.app"); installApp("com.salahpath.app.adhan")
        show(ui())
        rule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("عن الناشر")); shot("f1-home-footer")
        rule.onNodeWithContentDescription("تثبيت، متثبّت، افتحه").assertExists()
        rule.onNodeWithContentDescription("مشهود", substring = true).assertDoesNotExist()
        // مش متثبّت: يودّي على كارته في «تطبيقاتنا»
        rule.onNodeWithContentDescription("مثقال، مش متثبّت، نزّله").performClick()
        rule.waitUntil(5000) { rule.onAllNodesWithText("مثقال").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("مثقال").assertIsDisplayed(); shot("f2-card")
        rule.onNodeWithContentDescription("رجوع").performClick()
        rule.onNodeWithText("عن الناشر").performClick()
        rule.waitUntil(5000) { rule.onAllNodesWithText("العبد الفقير", substring = true).fetchSemanticsNodes().isNotEmpty() }
    }
    @Test fun homeFooterDark() { show(ui(theme = ThemeMode.DARK)); rule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("عن الناشر")); shot("f3-footer-dark") }
    @Test @Config(qualifiers = "ar-w360dp-h740dp-xhdpi", fontScale = 2f) fun homeFooterBig() { show(ui()); rule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("عن الناشر")); shot("f4-footer-big") }

    // ---------- النسخ التجريبية والتحديث ----------
    @Test fun betaSwitch() {
        show(ui(), Tab.SETTINGS)
        rule.onNodeWithTag("settings").performScrollToNode(hasText("النسخ التجريبية")); shot("b1-beta")
        rule.onNodeWithText("النسخ التجريبية").assertIsOff().performClick(); assertEquals(listOf(true), fake.betas)
    }
    @Test fun installingDialog() {
        show(ui { copy(update = rel, updateAsk = true, installing = true) }); rule.waitForIdle()
        rule.onNodeWithText("بيتحدّث دلوقتي، هيتقفل. افتحه تاني بعد ثواني.").assertExists()
        rule.onAllNodes(isRoot()).onLast().captureRoboImage("build/shots/b2-installing.png")
    }
}

package com.mashhood.app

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

    private class Fake : Actions {
        val saved = ArrayList<Entry>(); val deleted = ArrayList<Entry>(); var imported = 0; var signIns = 0
        override fun save(e: Entry, message: String?) { saved += e }
        override fun delete(e: Entry) { deleted += e }
        override fun confirmImport() { imported++ }
        override fun signIn(activity: Context) { signIns++ }
    }
    private val fake = Fake()

    private fun x(id: String, p: Prayer, st: Status, d: String, s: Int, a: Int, b: Int, stop: Int = 0, r2: Int = 0, short: Int = 0, note: String = "", review: Boolean = false) =
        Entry(id, p, st, d, s, a, b, stop, r2, short, note, review, id.hashCode().toLong(), 0)

    private val demo = listOf(
        x("a", Prayer.FAJR, Status.DONE, "2026-12-22", 71, 1, 28, 20), x("b", Prayer.FAJR, Status.DONE, "2026-12-20", 67, 1, 30, note = "كانت طويلة شوية"),
        x("c", Prayer.MAGHRIB, Status.DONE, "2026-12-21", 2, 255, 256, short = 112), x("d", Prayer.MAGHRIB, Status.DONE, "2026-12-19", 76, 0, 31, short = 108),
        x("e", Prayer.MAGHRIB, Status.PLANNED, "2026-12-23", 17, 18, 24, 22), x("f", Prayer.FAJR, Status.PLANNED, "2026-12-24", 75, 1, 40, 25, 22),
        x("g", Prayer.ISHA, Status.PLANNED, "2026-12-22", 70, 19, 44, 35),
        x("h", Prayer.FAJR, Status.BACKLOG, "", 28, 76, 88, note = "قصة قارون"), x("i", Prayer.FAJR, Status.BACKLOG, "", 3, 138, 163, review = true),
        x("j", Prayer.MAGHRIB, Status.BACKLOG, "", 6, 59, 65, 62), x("k", Prayer.FAJR, Status.BACKLOG, "", 42, 20, 0), x("l", Prayer.ANY, Status.SAVED, "", 9, 107, 112, 110),
    )
    private fun ui(list: List<Entry>? = demo, theme: ThemeMode = ThemeMode.LIGHT, more: UiState.() -> UiState = { this }) = UiState(
        account = Account("u", "إمام المسجد", "imam@example.com"), cloud = CloudState(list, fromCache = false), today = today, theme = theme, version = "0.1 (1)",
    ).more()

    private fun show(s: UiState, tab: Tab = Tab.HOME, edit: Entry? = null) = rule.setContent { MashhoodRoot(s, q, fake, tab, edit) }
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
}

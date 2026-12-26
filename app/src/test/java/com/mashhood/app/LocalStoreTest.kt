package com.mashhood.app

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class) @org.robolectric.annotation.Config(sdk = [35], application = android.app.Application::class)
class LocalStoreTest {
    @get:Rule val tmp = TemporaryFolder()
    private val f by lazy { File(tmp.root, "guest.json") }
    private fun open() = LocalStore(f) { it() }
    private val e = Entry(id = "a", prayer = Prayer.FAJR, status = Status.DONE, date = "2026-12-20", surah = 75, from = 1, to = 40, stop = 25, r2From = 22, note = "ملاحظة \"بقوس\"", minutes = 12)
    private val mosque = Mosque("n", "مسجد النور", Mosque.defaults + (Prayer.FAJR to Mosque.defaults.getValue(Prayer.FAJR).copy(iqama = 20, until = 360, days = setOf(java.time.DayOfWeek.FRIDAY), kinds = setOf(Kind.RUB))))

    @Test fun survivesReopen() {
        val s = open(); assertTrue(s.data.empty); assertTrue(s.data.state().guest)
        s.update { it.copy(entries = mapOf("a" to e, "b" to e.copy(id = "b"))) }; s.update { it.copy(settings = Settings(city = "tanta", sampleMin = 9f), mosques = mapOf("n" to mosque), plans = mapOf("ramadan-1448" to RamadanPlan(1448, 20, actual = mapOf("t1" to -1)))) }
        s.update { it.copy(entries = it.entries - "b") }
        assertEquals(s.data, open().data); assertEquals(listOf(e), open().data.state().entries)
        s.clear(); assertFalse(f.exists()); assertTrue(open().data.empty)
    }

    @Test fun damagedFileIsKept() { f.writeText("{\"entries\": {"); assertTrue(open().data.empty); assertTrue(File(f.path + ".bad").exists()); open().update { it.copy(settings = Settings()) }; assertFalse(open().data.empty) }

    /** النقل للحساب ما يكتبش فوق اللي عليه */
    @Test fun movingKeepsWhatTheAccountHas() {
        val d = LocalStore.Data(mapOf("a" to e, "b" to e.copy(id = "b")), Settings(city = "tanta"), mapOf("main" to Mosque(), "n" to mosque), mapOf("ramadan-1448" to RamadanPlan(1448)))
        assertEquals(d, LocalStore.toUpload(d, emptySet(), false, emptySet(), emptySet()))
        LocalStore.toUpload(d, setOf("a"), true, setOf("main"), setOf("ramadan-1448")).run { assertEquals(setOf("b"), entries.keys); assertNull(settings); assertEquals(setOf("n"), mosques.keys); assertTrue(plans.isEmpty()) }
    }

    @Test fun catalog() {
        val c = Family.parse(File("src/main/assets/catalog/apps.json").readText()); assertEquals(4, c.apps.size); val o = c.others("com.mashhood.app"); assertEquals(3, o.size); assertTrue(o.none { it.name == "مشهود" })
        for (a in o) assertTrue(File("src/main/assets/catalog/${a.icon}").exists())
        val man = File("src/main/AndroidManifest.xml").readText(); for (a in o) assertTrue(a.id, "<package android:name=\"${a.id}\" />" in man)
    }
}

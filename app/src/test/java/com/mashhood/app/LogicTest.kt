package com.mashhood.app

import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class LogicTest {
    private val q = Quran(File("src/main/assets/quran_meta.txt").readText())
    private fun s(name: String) = q.surahs.first { it.name == name }.number
    private fun e(name: String, from: Int, to: Int, stop: Int = 0, r2: Int = 0, short: Int = 0) =
        Entry(surah = s(name), from = from, to = to, stop = stop, r2From = r2, short = short)
    private fun share(x: Entry) = Math.round(x.firstShare(q)!! * 100)

    @Test fun counts() {
        assertEquals(6236, q.surahs.sumOf { it.count })
        assertEquals(286, q.surah(2).count); assertEquals("الناس", q.surah(114).name)
        // المصحف كله حوالي 604 صفحة، والناقص هو أسطر أسماء السور والبسملة
        val all = q.surahs.sumOf { q.length(it.number, 1, it.count).toDouble() }
        assertTrue("$all", all in 575.0..604.0)
    }

    /** نفس أرقام جدول الوقفات في الخطة */
    @Test fun sharesMatchPlan() {
        fun near(want: Int, got: Int) = assertTrue("$want / $got", kotlin.math.abs(want - got) <= 1)
        near(64, share(e("الإسراء", 18, 24, 22)))
        near(55, share(e("المعارج", 19, 44, 35)))
        near(75, share(e("الإسراء", 61, 72, 69)))
        near(63, share(e("الأنعام", 59, 65, 62)))
        near(55, share(e("البقرة", 284, 286, 285)))
        near(59, share(e("الذاريات", 47, 60, 55, 55)))
        near(55, share(e("القيامة", 1, 40, 25, 22)))
    }

    @Test fun stopHints() {
        fun first(n: String, a: Int, b: Int) = q.stopHints(s(n), a, b).map { it.ayah }
        assertTrue(22 in first("الإسراء", 18, 24)); assertTrue(35 in first("المعارج", 19, 44)); assertTrue(69 in first("الإسراء", 61, 72))
        assertTrue(20 in first("نوح", 1, 28)); assertTrue(110 in first("التوبة", 107, 112))
        for (su in q.surahs) for (h in q.stopHints(su.number, 1, su.count)) assertTrue(h.ayah in 1 until su.count)
        assertTrue(q.stopHints(112, 1, 1).isEmpty())
    }

    @Test fun repeat() {
        val x = e("القيامة", 1, 40, 25, 22)
        assertNull(x.problem(q)); assertEquals(4, x.repeated); assertEquals(22, x.secondStart)
        assertEquals(1, e("الذاريات", 47, 60, 55, 55).repeated)
        assertEquals(0, e("الإسراء", 18, 24, 22).repeated); assertEquals(23, e("الإسراء", 18, 24, 22).secondStart)
    }

    @Test fun problems() {
        assertNull(e("الشورى", 20, 0).problem(q)); assertNull(e("الإنسان", 0, 31).problem(q))
        assertNotNull(e("الإنسان", 1, 32).problem(q)); assertNotNull(e("نوح", 9, 3).problem(q))
        assertNotNull(e("نوح", 1, 28, 28).problem(q)); assertNotNull(e("نوح", 5, 28, 4).problem(q))
        assertNotNull(e("نوح", 1, 28, 20, 22).problem(q)); assertNull(e("نوح", 1, 28, 20, 21).problem(q))
        assertNotNull(e("نوح", 5, 0, 10).problem(q))
    }

    @Test fun titles() {
        assertEquals("خواتيم الإنسان", e("الإنسان", 0, 31).title(q)); assertEquals("افتتاحية فاطر", e("فاطر", 1, 0).title(q))
        assertEquals("الملك كاملة", e("الملك", 1, 30).title(q)); assertEquals("الشورى من ٢٠", e("الشورى", 20, 0).title(q))
        assertEquals("الإسراء من ١٨ لـ ٢٤", e("الإسراء", 18, 24).title(q))
    }

    @Test fun text() {
        assertEquals("نص صفحة", pagesText(0.49f)); assertEquals("صفحة", pagesText(0.94f)); assertEquals("صفحة ونص", pagesText(1.53f))
        assertEquals("صفحتين إلا ربع", pagesText(1.84f)); assertEquals("٧ صفحات وربع", pagesText(7.2f)); assertEquals("١١ صفحة وربع", pagesText(11.27f))
        assertEquals(47, digits("٤٧")); assertEquals(47, digits("47")); assertEquals(0, digits(""))
        assertEquals("٣ آيات", ayat(3)); assertEquals("١١٠ آيات", ayat(110)); assertEquals("٢٨٦ آية", ayat(286))
    }

    @Test fun search() {
        fun find(t: String) = q.surahs.filter { Quran.fold(it.name).contains(Quran.fold(t)) }.map { it.name }
        assertTrue("الإسراء" in find("الاسراء")); assertTrue("الأنبياء" in find("انبيا")); assertTrue("القيامة" in find("القيامه"))
        assertTrue("إبراهيم" in find("سورة ابراهيم")); assertTrue("آل عمران" in find("ال عمران")); assertTrue("طه" in find("طه"))
    }

    @Test fun hijri() {
        assertEquals("١ رمضان ١٤٤٨", Dates.hijri(LocalDate.of(2027, 2, 8), 0, true))
        assertEquals("٢٧ رجب", Dates.hijri(LocalDate.of(2027, 1, 5), 0)); assertEquals("٢٦ رجب", Dates.hijri(LocalDate.of(2027, 1, 5), -1))
        assertEquals("الأربعاء ٢٣ ديسمبر", Dates.full(LocalDate.of(2026, 12, 23)))
    }

    @Test fun codecRoundTrip() {
        val x = e("القيامة", 1, 40, 25, 22).copy(prayer = Prayer.FAJR, status = Status.DONE, date = "2026-12-23", note = "ملاحظة \"خاصة\"", review = true)
        assertEquals(listOf(x), Codec.import(Codec.export(listOf(x)), q)); assertEquals(x, Codec.fromMap(x.id, Codec.toMap(x)))
        val bad = x.copy(id = "bad", to = 99); val undated = x.copy(id = "u", date = "")
        assertEquals(1, Codec.import(Codec.export(listOf(x, bad, undated)), q).size)
        assertThrows(Exception::class.java) { Codec.import("{\"app\":\"tathbeet\",\"entries\":[]}", q) }
    }

    @Test fun release() {
        fun j(u: String) = """{"build":7,"name":"0.1","notes":"","url":"$u","sha256":"ab","size":3}"""
        assertEquals(7, Updater.parse(j("https://github.com/YahiaMohamad/mashhood/releases/download/build-7/mashhood.apk")).build)
        for (u in listOf("https://evil.com/YahiaMohamad/mashhood/x.apk", "http://github.com/YahiaMohamad/mashhood/x.apk", "https://github.com/other/mashhood/x.apk"))
            assertThrows(Exception::class.java) { Updater.parse(j(u)) }
    }

    /** يعمل فقط لو فيه ملف خاص على الجهاز (MASHHOOD_IMPORT)، ولا يوجد في الريبو */
    @Test fun privateImport() {
        val p = System.getProperty("mashhood.import").orEmpty(); assumeTrue(p.isNotEmpty())
        val l = Codec.import(File(p).readText(), q)
        assertEquals(43, l.size); assertEquals(43, l.map { it.id }.toSet().size)
        for (x in l) println("SEED ${x.prayer.label} ${x.status.id} ${x.date} | ${x.title(q)} | ${x.rakahLine(q) ?: "-"} | ${if (x.complete) pagesText(x.totalLength(q)) else "ناقص"} | ${x.note}")
    }
}

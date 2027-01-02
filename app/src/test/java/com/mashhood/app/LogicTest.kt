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

    /** الطول محسوب بالأسطر، ومتراجع هنا على عدّ حروف كل ركعة من النص نفسه */
    @Test fun sharesMatchPlan() {
        fun near(want: Int, got: Int) = assertTrue("$want / $got", kotlin.math.abs(want - got) <= 3)
        near(62, share(e("الإسراء", 18, 24, 22)))
        near(56, share(e("المعارج", 19, 44, 35)))
        near(74, share(e("الإسراء", 61, 72, 69)))
        near(60, share(e("الأنعام", 59, 65, 62)))
        near(53, share(e("البقرة", 284, 286, 285)))
        near(59, share(e("الذاريات", 47, 60, 55, 55)))
        near(58, share(e("القيامة", 1, 40, 25, 22)))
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

    // ---------- المصحف ----------
    private val m = MushafText(File("src/main/assets/mushaf.txt").readLines(), q)

    @Test fun mushafIsComplete() {
        val ends = HashSet<Pair<Int, Int>>(); val starts = HashSet<Pair<Int, Int>>(); var last = 0 to 0; val headers = ArrayList<Int>(); var basmalas = 0
        for (p in 1..604) {
            for (w in m.page(p).words) {
                val k = w.surah to w.ayah
                if (k != last) { assertTrue("$p $last $k", (k.first == last.first && k.second == last.second + 1) || (k.first == last.first + 1 && k.second == 1)); last = k }
                if (w.end) assertTrue(ends.add(k)); if (w.ayahStart) assertTrue("$k", starts.add(k))
            }
            for (s in m.slots(p)) { if (s is Slot.Header) headers += s.surah; if (s is Slot.Basmala) basmalas++ }
        }
        assertEquals(6236, ends.size); assertEquals(6236, starts.size); assertEquals((1..114).toList(), headers); assertEquals(112, basmalas)
        assertEquals(q.surah(114).count, last.second)
    }

    @Test fun ayahText() {
        assertEquals(4, m.ayah(1, 1).size); assertEquals(m.ayah(1, 1), m.ayah(27, 30).takeLast(4))
        for (s in q.surahs) for (a in listOf(1, s.count)) assertTrue(m.ayah(s.number, a).isNotEmpty())
        // أطول آية، آية الدَّين، في صفحة واحدة: 128 كلمة
        assertEquals(128, m.ayah(2, 282).size)
    }

    @Test fun places() {
        assertEquals(1, q.juz(2, 141)); assertEquals(2, q.juz(2, 142)); assertEquals(30, q.juz(114, 1)); assertEquals(27, q.juz(51, 47)); assertEquals(604, q.page(112, 1)); assertEquals(2, q.page(2, 1))
        assertEquals(240, q.rub(114, 6)); assertEquals(1, q.rub(1, 1)); assertEquals(listOf(18, 77), q.sajdas(22, 1, 78)); assertEquals("سجدة تلاوة في السجدة ١٥", Entry(surah = 32, from = 1, to = 30, short = 76).sajdaText(q))
    }

    @Test fun tapping() {
        fun taps(vararg t: Pair<Int, Int>, start: Selection? = null) = t.fold(start) { s, (a, b) -> tapAyah(s, a, b) }!!
        taps(51 to 47, 51 to 60, 51 to 55).run { assertEquals(listOf(47, 60, 55, 0), entry.run { listOf(from, to, stop, r2From) }); assertNull(entry.problem(q)); assertTrue(isNew) }
        // إعادة 55 في التانية
        val s = taps(51 to 47, 51 to 60, 51 to 55); assertEquals(55, tapAyah(s.copy(pick = Pick.SECOND), 51, 55).entry.r2From); assertEquals(0, tapAyah(s.copy(pick = Pick.SECOND), 51, 56).entry.r2From); assertEquals(s.entry, tapAyah(s.copy(pick = Pick.SECOND), 51, 59).entry)
        // دوسة قبل البداية وإحنا مستنيين النهاية: بداية جديدة
        taps(2 to 10, 2 to 5).run { assertEquals(5, entry.from); assertEquals(Pick.TO, pick) }
        // مدّ المقطع، والوقفة تفضل لو لسه جواه
        taps(51 to 47, 51 to 58, 51 to 55, 51 to 60).run { assertEquals(60, entry.to); assertEquals(55, entry.stop) }
        taps(51 to 47, 51 to 60, 51 to 50, start = null).let { tapAyah(it.copy(pick = Pick.FROM), 51, 52) }.run { assertEquals(52, entry.from); assertEquals(0, entry.stop) }
        // سورة تانية: من الأول، ومع التعديل نفضل على نفس المقطع
        val e = Entry(id = "x", surah = 71, from = 1, to = 28, note = "ن"); tapAyah(Selection(e, Pick.STOP, false), 72, 3).run { assertEquals("x", entry.id); assertEquals("ن", entry.note); assertEquals(72 to 3, entry.surah to entry.from); assertEquals(0, entry.to); assertFalse(isNew) }
        tapAyah(tapAyah(null, 112, 1), 112, 1).run { assertEquals(1 to 1, entry.from to entry.to); assertNull(entry.problem(q)) }
    }

    @Test fun mushafOrder() {
        val l = listOf(e("الملك", 1, 30), e("إبراهيم", 0, 52), e("إبراهيم", 18, 27), e("البقرة", 255, 256, short = 112), e("آل عمران", 138, 163))
        assertEquals(listOf("البقرة", "آل عمران", "إبراهيم", "إبراهيم", "الملك"), l.inMushafOrder(q).map { q.surah(it.surah).name }); assertEquals(listOf(18, 0), l.inMushafOrder(q).filter { it.surah == 14 }.map { it.from })
    }

    @Test fun mushafDownloadsByItself() {
        assertTrue(autoMushaf(0, unmetered = true, stopped = false)); assertTrue(autoMushaf(603, true, false))
        assertFalse(autoMushaf(604, true, false)); assertFalse(autoMushaf(0, unmetered = false, stopped = false)); assertFalse(autoMushaf(0, true, stopped = true))
    }

    @Test fun mushafReminderComesBack() {
        val day = 86_400_000L; val now = 100 * day
        assertTrue(hintSnoozed(now, now)); assertTrue(hintSnoozed(now - 2 * day, now))
        assertFalse(hintSnoozed(now - 3 * day, now)); assertFalse(hintSnoozed(0, now))
    }
}

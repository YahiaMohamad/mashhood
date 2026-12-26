package com.mashhood.app

import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit

class TimesTest {
    private val q = Quran(File("src/main/assets/quran_meta.txt").readText())
    private val cairo = ZoneId.of("Africa/Cairo")
    private fun city(id: String) = Cities.all.first { it.id == id }

    /** متقارن بمكتبة adhan-js: ٦ مدن، ٣ أيام في كل شهر، ٣ صلوات */
    @Test fun matchesAdhanLibrary() {
        var n = 0
        for (l in File("src/test/resources/adhan-ref.csv").readLines().filter(String::isNotBlank)) {
            val (c, d, f, m, i) = l.split(",")
            for ((p, t) in listOf(Prayer.FAJR to f, Prayer.MAGHRIB to m, Prayer.ISHA to i)) {
                val got = Times.adhan(LocalDate.parse(d), p, city(c))!!; n++
                assertTrue("$c $d $p $t $got", kotlin.math.abs(ChronoUnit.MINUTES.between(LocalTime.parse(t), got)) <= 1)
            }
        }
        assertEquals(648, n)
    }

    /** مواعيد منشورة في الجرايد المصرية ٢٠٢٦ */
    @Test fun matchesPublished() {
        for ((c, d, l) in listOf(Triple("cairo", "2026-08-22", listOf("04:54", "19:29", "20:51")), Triple("alex", "2026-08-22", listOf("04:57", "19:36", "20:59")), Triple("aswan", "2026-08-22", listOf("05:00", "19:16", "20:33")), Triple("cairo", "2026-04-21", listOf("03:50", "18:26", "19:48"))))
            Prayer.daily.zip(l).forEach { (p, t) -> val got = Times.adhan(LocalDate.parse(d), p, city(c))!!; assertTrue("$c $d $p $t $got", kotlin.math.abs(ChronoUnit.MINUTES.between(LocalTime.parse(t), got)) <= 2) }
    }

    @Test fun cities() {
        assertEquals("cairo", Cities.of("", cairo)?.id); assertEquals("aswan", Cities.of("aswan", cairo)?.id); assertNull(Cities.of("", ZoneId.of("Europe/London"))); assertEquals(Cities.all.size, Cities.all.map { it.id }.toSet().size)
        for (c in Cities.all) for (m in 1..12) { val d = LocalDate.of(2027, m, 21); val (f, g, i) = Prayer.daily.map { Times.adhan(d, it, c)!! }; assertTrue("${c.id} $m $f $g $i", f.hour in 2..7 && g.hour in 16..21 && i > g && i.hour in 17..23) }
    }

    private val sample = Settings(sampleMin = 9f, samplePages = 2f, fixedMin = 4f, city = "cairo")
    @Test fun pace() {
        Pace.of(sample, emptyList(), q).run { assertEquals(150f, page, 0.1f); assertTrue(known); assertEquals(9, minutes(2f)); assertEquals(2f, pages(9), 0.01f); assertEquals(0f, pages(3), 0f) }
        assertFalse(Pace.of(Settings(), emptyList(), q).known)
        // وقت أقل من اللي غير القراءة: غلط، فنرجع للتقدير
        assertFalse(Pace.of(sample.copy(sampleMin = 3f), emptyList(), q).known)
        val done = Entry(surah = 67, from = 1, to = 30, status = Status.DONE, date = "2026-12-20", minutes = 12)
        Pace.of(Settings(), listOf(done), q).run { assertTrue(known); assertEquals(12, minutes(done.totalLength(q))) }
        assertEquals(2, Pace.of(sample, listOf(done, done.copy(minutes = 2), done.copy(status = Status.PLANNED)), q).samples)
    }

    private val fajr = Mosque.defaults.getValue(Prayer.FAJR).copy(iqama = 20, until = 360)
    private fun plan(p: PrayerPrefs = fajr) = Planner(q, emptyList(), listOf(Mosque(prefs = Mosque.defaults + (Prayer.FAJR to p))), sample, cairo)
    @Test fun window() {
        val p = plan(); val s = Planner.Slot(LocalDate.of(2026, 12, 27), Prayer.FAJR, p.main); val w = p.window(s)!!
        assertEquals(20, ChronoUnit.MINUTES.between(w.adhan, w.iqama)); assertEquals(ChronoUnit.MINUTES.between(w.iqama, LocalTime.of(6, 0)).toInt(), w.minutes)
        val fits = Entry(prayer = Prayer.FAJR, surah = 71, from = 1, to = 28, stop = 20); val long = Entry(prayer = Prayer.FAJR, surah = 3, from = 100, to = 163)
        assertEquals(0, p.late(fits, s)); assertTrue(p.late(long, s) > 0); assertTrue(p.warnings(long, s).any { it.startsWith("هتعدّي ٦:٠٠") }); assertTrue(p.score(fits, s) > p.score(long, s) + 5)
        assertNull(plan(fajr.copy(iqama = -1)).let { it.window(Planner.Slot(s.day, Prayer.FAJR, it.main)) }); assertNull(plan(fajr.copy(until = -1)).let { it.window(Planner.Slot(s.day, Prayer.FAJR, it.main)) }!!.minutes)
        // آخر أكتوبر قبل ما التوقيت الصيفي يخلص: الإقامة نفسها بتقرب من ٦
        val o = Planner.Slot(LocalDate.of(2026, 10, 28), Prayer.FAJR, p.main); assertTrue(p.window(o)!!.minutes!! < 10)
        assertTrue(plan(fajr.copy(iqama = 60)).let { it.windowText(Planner.Slot(o.day, Prayer.FAJR, it.main)) }!!.contains("بعد معادك"))
    }

    @Test fun savedAndLoaded() {
        val m = Mosque(prefs = Mosque.defaults + (Prayer.FAJR to fajr)); assertEquals(m, Codec.mosque(m.id, Codec.toMap(m)))
        val s = sample.copy(samplePages = 2.5f, sampleMin = 11f, city = "tanta"); assertEquals(s, Codec.settings(Codec.toMap(s)))
        val e = Entry(id = "a", surah = 67, from = 1, to = 30, minutes = 12); assertEquals(e, Codec.fromMap("a", Codec.toMap(e))); assertFalse("minutes" in Codec.toMap(e.copy(minutes = 0)))
        // بيانات من إصدار أقدم
        assertEquals(-1, Codec.mosque("main", mapOf("prefs" to mapOf("fajr" to mapOf("short" to "never")))).of(Prayer.FAJR).iqama)
    }
}

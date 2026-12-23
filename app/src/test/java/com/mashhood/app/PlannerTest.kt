package com.mashhood.app

import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.time.DayOfWeek.*
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

class PlannerTest {
    private val q = Quran(File("src/main/assets/quran_meta.txt").readText())
    private val cairo = ZoneId.of("Africa/Cairo")
    private val thu = LocalDate.of(2026, 12, 24)
    private fun e(id: String, s: Int, a: Int, b: Int, d: String = "", p: Prayer = Prayer.FAJR, st: Status = if (d.isEmpty()) Status.BACKLOG else Status.DONE, m: String = "") = Entry(id, p, st, d, s, a, b, mosque = m)
    private fun plan(vararg l: Entry, m: List<Mosque> = emptyList(), s: Settings = Settings(season = SeasonMode.WINTER)) = Planner(q, l.toList(), m, s)
    private fun slot(p: Planner, d: LocalDate = thu, pr: Prayer = Prayer.FAJR, m: Mosque = p.main) = Planner.Slot(d, pr, m)

    @Test fun week() { for (i in 0L..6L) assertEquals(LocalDate.of(2026, 12, 18), weekStart(LocalDate.of(2026, 12, 18).plusDays(i))) }

    @Test fun repeatsByAyahNotSurah() {
        val p = plan(e("a", 5, 20, 32, "2026-12-20"))
        assertNull(p.repeatOf(e("x", 5, 97, 108), slot(p))); assertEquals("a", p.repeatOf(e("x", 5, 30, 40), slot(p))?.id)
        assertNull(p.repeatOf(e("x", 5, 30, 40), slot(p, LocalDate.of(2027, 1, 3)))); assertNotNull(p.repeatOf(e("x", 5, 30, 40), slot(p, LocalDate.of(2027, 1, 2))))
        val off = plan(e("a", 5, 20, 32, "2026-12-20"), m = listOf(Mosque(repeatDays = 0))); assertNull(off.repeatOf(e("x", 5, 30, 40), slot(off)))
        // «خواتيم» من غير بداية تتحسب من آخر ركوع
        val k = plan(e("a", 14, 0, 52, "2026-12-20")); assertNotNull(k.repeatOf(e("x", 14, 45, 52), slot(k))); assertNull(k.repeatOf(e("x", 14, 18, 27), slot(k)))
    }

    @Test fun repeatPerMosque() {
        val a = Mosque(repeatAll = false); val b = Mosque("b", "ب", repeatAll = false)
        val p = plan(e("x1", 71, 1, 28, "2026-12-22", m = "b"), m = listOf(b, a))
        assertEquals(Mosque.MAIN, p.main.id); assertNull(p.repeatOf(e("x", 71, 1, 28), slot(p, m = a))); assertNotNull(p.repeatOf(e("x", 71, 1, 28), slot(p, m = b)))
    }

    @Test fun lengthWarnings() {
        val p = plan(); assertTrue(p.warnings(e("x", 67, 1, 30), slot(p, pr = Prayer.MAGHRIB)).single().startsWith("أطول")); assertTrue(p.warnings(e("x", 67, 1, 30), slot(p)).isEmpty())
        assertTrue(p.warnings(e("x", 112, 1, 4), slot(p)).single().startsWith("أقصر")); assertEquals(listOf("ناقص تحديد"), p.warnings(e("x", 42, 20, 0), slot(p)))
    }

    @Test fun rankingPrefersFit() {
        val p = plan(e("long", 18, 1, 110), e("seen", 71, 1, 28), e("fit", 28, 76, 88), e("mag", 6, 59, 65, p = Prayer.MAGHRIB), e("done", 71, 1, 28, "2026-12-22"))
        assertEquals("fit", p.ranked(slot(p)).first().id); assertEquals("mag", p.ranked(slot(p, pr = Prayer.MAGHRIB)).first().id); assertEquals(4, p.ranked(slot(p)).size)
    }

    @Test fun friday() {
        val fri = thu.plusDays(1)
        plan().let { p -> p.occasion(slot(p, fri))!!.entry.run { assertEquals(32, surah); assertEquals(76, short); assertNull(problem(q)) }; assertNull(p.occasion(slot(p))); assertNull(p.occasion(slot(p, fri, Prayer.MAGHRIB))) }
        assertNull(plan(s = Settings(friday = 0)).let { it.occasion(slot(it, fri)) }); assertNull(plan(s = Settings(occasions = false)).let { it.occasion(slot(it, fri)) })
        val s = Settings(friday = 18, season = SeasonMode.WINTER)
        val first = plan(s = s).let { it.occasion(slot(it, fri))!!.entry }; assertEquals(18, first.surah); assertTrue("${first.totalLength(q)}", first.totalLength(q) in 1.1f..2.4f)
        // الأسبوع اللي بعده يقترح حتة تانية من الكهف
        val next = plan(first.copy(status = Status.DONE, date = fri.toString()), s = s).let { it.occasion(slot(it, fri.plusDays(7)))!!.entry }
        assertTrue(next.from > first.to || next.to < first.from)
    }

    @Test fun isra() {
        val s = Settings(isra = true, season = SeasonMode.WINTER); val p = plan(s = s); val d = LocalDate.of(2027, 1, 4)
        assertEquals(17, p.occasion(slot(p, d, Prayer.MAGHRIB))!!.entry.surah); assertEquals(17, p.occasion(slot(p, d, Prayer.ISHA))!!.entry.surah); assertEquals(17, p.occasion(slot(p, d.plusDays(1)))!!.entry.surah)
        assertNull(p.occasion(slot(p, d))); assertNull(p.occasion(slot(p, d.plusDays(1), Prayer.MAGHRIB))); assertNull(plan().let { it.occasion(slot(it, d, Prayer.MAGHRIB)) })
    }

    @Test fun hijriTurnsAtSunset() {
        val s = Sun.sunset(LocalDate.of(2026, 12, 23), cairo); assertTrue("$s", s in java.time.LocalTime.of(16, 54)..java.time.LocalTime.of(17, 4))
        val j = Sun.sunset(LocalDate.of(2027, 6, 21), cairo); assertTrue("$j", j in java.time.LocalTime.of(19, 53)..java.time.LocalTime.of(20, 4))
        assertEquals("١٤ رجب ١٤٤٨", Dates.hijriNow(LocalDateTime.of(2026, 12, 23, 16, 30), 0, cairo)); assertEquals("ليلة ١٥ رجب ١٤٤٨", Dates.hijriNow(LocalDateTime.of(2026, 12, 23, 17, 10), 0, cairo))
        assertEquals(Prayer.FAJR, prayerNow(LocalDateTime.of(2026, 12, 23, 5, 30), cairo)); assertEquals(Prayer.MAGHRIB, prayerNow(LocalDateTime.of(2026, 12, 23, 17, 20), cairo)); assertEquals(Prayer.ISHA, prayerNow(LocalDateTime.of(2026, 12, 23, 18, 30), cairo))
        assertEquals("ليلة ١ رمضان", e("x", 1, 1, 7, "2027-02-07", Prayer.ISHA).hijri(0)); assertEquals("١ رمضان", e("x", 1, 1, 7, "2027-02-08").hijri(0))
    }

    @Test fun season() {
        val s = Settings(); assertTrue(s.winter(thu, cairo)); assertFalse(s.winter(LocalDate.of(2027, 7, 1), cairo))
        assertTrue(s.winter(thu, ZoneId.of("Asia/Riyadh"))); assertFalse(s.winter(LocalDate.of(2027, 7, 1), ZoneId.of("Asia/Riyadh"))); assertTrue(s.copy(season = SeasonMode.WINTER).winter(LocalDate.of(2027, 7, 1), cairo))
    }

    @Test fun slotsFollowMosqueDays() {
        val a = Mosque(prefs = Mosque.defaults + (Prayer.FAJR to Mosque.defaults.getValue(Prayer.FAJR).copy(days = setOf(FRIDAY)))); val b = Mosque("b", "ب", Mosque.defaults.mapValues { it.value.copy(days = setOf(THURSDAY)) })
        val p = plan(e("k", 71, 1, 28, "2026-12-26"), m = listOf(a, b))
        assertEquals(listOf("b"), p.slots(thu, Prayer.FAJR).map { it.mosque.id }); assertEquals(listOf("main"), p.slots(thu.plusDays(1), Prayer.FAJR).map { it.mosque.id }); assertEquals(2, p.slots(thu, Prayer.ISHA).size)
        assertEquals("متسجل في يوم مش بيأم فيه: يفضل ظاهر", listOf("main"), p.slots(LocalDate.of(2026, 12, 26), Prayer.FAJR).map { it.mosque.id })
        assertEquals("b", p.place(e("x", 71, 1, 28), slot(p, m = b), thu).mosque); assertEquals("", p.place(e("x", 71, 1, 28, m = "b"), slot(p), thu).mosque); assertEquals(Status.DONE, p.place(e("x", 71, 1, 28), slot(p, thu.minusDays(1)), thu).status)
    }

    @Test fun codec() {
        val m = Mosque("b", "النور", Mosque.defaults + (Prayer.FAJR to PrayerPrefs(PageRange(1f, 3f), PageRange(0.5f, 2f), setOf(FRIDAY, MONDAY), ShortMode.NEVER, setOf(Kind.RUB))), 21, false, true, false, 5)
        assertEquals(m, Codec.mosque("b", Codec.toMap(m))); assertEquals(Mosque(), Codec.mosque("main", emptyMap())); val s = Settings(-1, SeasonMode.SUMMER, false, 18, true); assertEquals(s, Codec.settings(Codec.toMap(s))); assertEquals(Settings(), Codec.settings(emptyMap()))
        assertFalse("mosque" in Codec.toMap(e("x", 1, 1, 7))); assertEquals("b", Codec.fromMap("x", Codec.toMap(e("x", 1, 1, 7, m = "b"))).mosque)
    }
}

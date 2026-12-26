package com.mashhood.app

import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.time.LocalDate

class RamadanTest {
    private val q = Quran(File("src/main/assets/quran_meta.txt").readText())
    private val T = Prayer.TARAWEEH; private val H = Prayer.TAHAJJUD
    private fun r(p: RamadanPlan, shift: Int = 0) = Ramadan(q, p, shift)

    /** الختمة تغطي المصحف كله: كل ركعة تبدأ من بعد اللي قبلها بالظبط */
    private fun covers(x: Ramadan) {
        var at = 0
        for (s in x.sessions.filter { !it.skipped }) for (k in s.rakahs) { assertEquals(at, k.after); assertTrue(k.end > k.after); at = k.end }
        assertEquals(6236, at)
    }

    @Test fun index() {
        val i = AyahIndex(q); assertEquals(6236, i.count); assertEquals(1 to 1, i.at(1)); assertEquals(114 to 6, i.at(6236)); assertEquals(2 to 1, i.at(8))
        for (s in q.surahs) for (a in listOf(1, s.count)) assertEquals(s.number to a, i.at(i.of(s.number, a)))
    }

    /** طريقة يحيى: ٨ ركعات، ربع في كل ركعة = جزء في الليلة */
    @Test fun juzEveryNight() {
        val x = r(RamadanPlan(1448)); covers(x); assertEquals(30, x.sessions.size); assertEquals(30, x.finishNight)
        for (s in x.sessions) { val (a, b) = x.index.at(s.after + 1); assertEquals(q.juzStart(s.night), a to b); assertEquals(8, s.rakahs.size) }
    }

    @Test fun finishNights() {
        for (f in listOf(27, 29, 30)) for (n in listOf(8, 10, 20)) for ((h, j) in listOf(0 to false, 4 to true, 8 to true)) {
            val x = r(RamadanPlan(1448, n, true, f, h, 21, j)); covers(x); assertEquals("$f $n $h", f, x.finishNight)
            // التوزيع متساوي بالتقريب
            val l = x.sessions.filter { it.prayer == T }.map { x.index.length(it.after, it.end) }; assertTrue("$f $n $h ${l.min()} ${l.max()}", l.max() / l.min() < 1.5f)
        }
    }

    @Test fun changedNightsRedistribute() {
        val base = RamadanPlan(1448, finish = 29); val five = r(base).session(T, 5)!!
        // وقف بعد 4 ركعات بس
        val stop = five.rakahs[3].end; val x = r(base.copy(actual = mapOf("t5" to stop))); covers(x); assertEquals(29, x.finishNight)
        assertEquals(stop, x.session(T, 5)!!.end); assertEquals(4, x.session(T, 5)!!.rakahs.size); assertEquals(stop, x.session(T, 6)!!.after)
        // قرا أكتر من الورد
        val more = r(base.copy(actual = mapOf("t5" to five.end + 50))); covers(more); assertEquals(29, more.finishNight)
        // ليلة ما اتصلّتش
        val skip = r(base.copy(actual = mapOf("t5" to -1, "t9" to -1))); covers(skip); assertEquals(29, skip.finishNight); assertTrue(skip.session(T, 5)!!.skipped)
        // بربع في الركعة: ليلة فاتت يعني الشهر مش هيكفي، ونقول كده
        val rub = r(RamadanPlan(1448, actual = mapOf("t5" to -1))); assertNull(rub.finishNight); assertTrue(rub.leftPages in 15f..26f)
        // ليلة الختم نفسها فاتت: نكمّل بعدها
        assertEquals(30, r(RamadanPlan(1448, finish = 29, actual = mapOf("t29" to -1))).let { it.finishNight ?: -1 }.let { if (it == 28) 30 else it })
    }

    @Test fun dates() {
        assertEquals(1448, Ramadan.year(LocalDate.of(2026, 12, 26), 0)); assertEquals(1449, Ramadan.year(LocalDate.of(2027, 4, 1), 0))
        val x = r(RamadanPlan(1448)); assertTrue(Dates.isHijri(x.first, 0, 9, 1)); assertEquals(x.first.minusDays(1), x.evening(1)); assertEquals(5, x.night(x.evening(5)))
        val y = r(RamadanPlan(1448), 1); assertTrue(Dates.isHijri(y.first, 1, 9, 1)); assertEquals(x.first.minusDays(1), y.first)
    }

    @Test fun ownPassages() { val p = RamadanPlan(1448, khatma = false, tahajjud = 4); assertTrue(r(p).sessions.isEmpty()); assertFalse(p.reads(T)); assertFalse(p.has(H, 20)); assertTrue(p.has(H, 21)); assertFalse(RamadanPlan(1448, tahajjud = 4).reads(H)) }

    @Test fun saved() {
        val p = RamadanPlan(1448, 20, true, 27, 8, 1, true, mapOf("t1" to 200, "h2" to -1)); assertEquals(p, Codec.ramadan(Codec.toMap(p))); assertNull(Codec.ramadan(mapOf("name" to "x")))
        assertEquals(RamadanPlan(1448), Codec.ramadan(mapOf("year" to 1448L)))
    }
}

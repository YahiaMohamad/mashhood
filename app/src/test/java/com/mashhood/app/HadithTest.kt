package com.mashhood.app

import org.junit.Assert.*
import org.junit.Test
import java.io.File

@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class) @org.robolectric.annotation.Config(sdk = [35], application = android.app.Application::class)
class HadithTest {
    private val all = Hadith.parse(File("src/main/assets/hadith.json").readText())

    /** اختيار صاحب التطبيق بالظبط، ومن الصحيحين بس */
    @Test fun chosen() {
        assertEquals(listOf(703, 707, 744, 743, 759, 891, 765, 769, 792, 807, 483, 592, 845), all.map { it.number })
        for (h in all) { assertTrue(h.source in listOf("صحيح البخاري", "صحيح مسلم")); assertTrue(h.text.length > 20 && '\"' !in h.text && '\uFFFD' !in h.text); assertEquals(h.id, h.text.count { it == '«' }, h.text.count { it == '»' }) }
    }

    @Test fun onePerDayThenStops() {
        var d = HadithDay(); val seen = ArrayList<String>()
        for (day in listOf(100L, 100, 101, 105, 104) + (106L..130L)) { d = d.on(day); d.of(all)?.let { if (seen.lastOrNull() != it.id) seen += it.id } }
        assertEquals(all.map { it.id }, seen); assertNull(d.of(all))
        // قفله: يختفي النهارده، وبكرة ييجي اللي بعده
        val c = HadithDay().on(5).copy(closed = true); assertNull(c.on(5).of(all)); assertEquals(all[1], c.on(6).of(all))
    }
}

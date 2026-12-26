package com.mashhood.app

import org.junit.Assert.*
import org.junit.Test
import java.io.File

class MistakesTest {
    private val q = Quran(File("src/main/assets/quran_meta.txt").readText())
    private val m = MushafText(File("src/main/assets/mushaf.txt").readLines(), q)
    private fun doc(word: String, type: String = "FORGOT_WORD", vararg more: Pair<String, Any?>) = mapOf("word" to word, "text" to "x", "page" to 1L, "type" to type, "note" to "", "group" to "", "at" to 5L, "resolved" to 0L, "updatedAt" to 9L, "deleted" to false) + more

    /** ترتيب الكلمة متصل من 1 لآخر الآية، حتى للآية اللي على صفحتين، ومطابق لنص الآية */
    @Test fun wordPositions() {
        val n = HashMap<Pair<Int, Int>, Int>(); var split = 0
        for (p in 1..604) for (w in m.page(p).words) { val k = w.surah to w.ayah; if (w.pos != 1 && w === m.page(p).words.first()) split++; assertEquals("$p $k", (n[k] ?: 0) + 1, w.pos); n[k] = w.pos; if (!w.end) assertEquals(m.ayah(w.surah, w.ayah)[w.pos - 1], w.text) }
        assertEquals(6236, n.size); println("split ayat $split")
        // نفس النتيجة لو الصفحة اتفتحت لوحدها
        val alone = MushafText(File("src/main/assets/mushaf.txt").readLines(), q); for (p in 604 downTo 1) assertEquals(m.page(p).words.first().pos, alone.page(p).words.first().pos)
    }

    @Test fun parsing() {
        Mistake.of("a", doc("6:2:5"))!!.run { assertEquals(listOf(6, 2, 5), listOf(surah, ayah, pos)); assertEquals(MistakeType.FORGOT_WORD, type) }
        assertNull(Mistake.of("a", doc("6:2:5", more = arrayOf("deleted" to true)))); assertNull(Mistake.of("a", doc("6:2:5", more = arrayOf("resolved" to 7L))))
        assertNull(Mistake.of("a", doc("6:2:5", "NEW_KIND"))); assertNull(Mistake.of("a", doc("6:2:5", "")))
        for (bad in listOf("", "6:2", "x:y:z", "115:1:1", "1:0:1")) assertNull(bad, Mistake.of("a", doc(bad)))
    }

    @Test fun grouping() {
        val l = Mistakes(listOf(Mistake("1", 75, 3, 2, "a", MistakeType.TASHKEEL, group = "g"), Mistake("2", 75, 3, 3, "b", MistakeType.TASHKEEL, group = "g"), Mistake("3", 75, 30, 1, "c", MistakeType.ADDED_WORD), Mistake("4", 112, 1, 1, "d", MistakeType.ADDED_WORD)))
        assertEquals(3, l.count); assertEquals(1, l.of(Entry(surah = 75, from = 1, to = 20), q).size); assertEquals("a b", l.of(Entry(surah = 75, from = 1, to = 20), q).single().words)
        assertEquals(3, l.of(Entry(surah = 75, from = 1, to = 40, short = 112), q).size); assertEquals(0, l.of(Entry(surah = 75, from = 4, to = 20), q).size); assertEquals(0, l.of(Entry(surah = 75, from = 3, to = 0), q).size)
        val w = m.page(577).words.first { it.surah == 75 && it.ayah == 3 && it.pos == 3 }; assertEquals("2", l.at(w).single().id); assertEquals(2, l.around(l.at(w)).single().items.size)
    }

    /** آية اسم التطبيق من ملف المصحف */
    @Test fun nameAyah() { val w = m.ayah(17, 78); assertEquals(14, w.size); assertTrue(w.takeLast(5).first().startsWith("إِ")); assertEquals('م', w.last().first()) }

    /** منقولة من Models.kt في «تثبيت»؛ لو اتغيّرت هناك تتغيّر هنا */
    @Test fun sameColorsAsTathbeet() {
        val want = mapOf("FORGOT_WORD" to 0xFFE53935, "SUBSTITUTED_WORD" to 0xFFFB8C00, "ADDED_WORD" to 0xFF1E88E5, "FORGOT_AYAH_START" to 0xFF8E24AA, "MISSED_WAQF" to 0xFF43A047, "TASHKEEL" to 0xFF795548, "STUCK_MIDWAY" to 0xFFD81B60)
        assertEquals(want.mapValues { androidx.compose.ui.graphics.Color(it.value) }, MistakeType.entries.associate { it.id to it.color })
    }
}

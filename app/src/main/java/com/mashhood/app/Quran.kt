package com.mashhood.app

/** بيانات السور: الأسماء، وعدد الآيات، وطول كل آية بالصفحات، وحدود الأرباع والركوعات. لا نص قرآني هنا. */
class Surah(val number: Int, val name: String, val lengths: FloatArray, val pages: IntArray) {
    val count: Int get() = lengths.size
}

class Quran(text: String) {
    val surahs: List<Surah>
    private val rukuStarts: Map<Int, List<Int>>
    private val rubStarts: Map<Int, List<Int>>

    private val juzStarts: List<Pair<Int, Int>>
    val rubs: List<Pair<Int, Int>>
    private val sajdas: Set<Pair<Int, Int>>

    init {
        var juz = emptyList<Pair<Int, Int>>(); var rubAll = emptyList<Pair<Int, Int>>(); var saj = emptySet<Pair<Int, Int>>()
        fun pairs(s: String) = s.split(',').map { x -> x.split(':').let { it[0].toInt() to it[1].toInt() } }
        val list = ArrayList<Surah>(114)
        var rub = emptyMap<Int, List<Int>>()
        var ruku = emptyMap<Int, List<Int>>()
        fun starts(s: String) = s.split(',').map { it.split(':') }.groupBy({ it[0].toInt() }, { it[1].toInt() })
        for (line in text.lineSequence()) {
            val p = line.split(';')
            when (p[0]) {
                "S" -> list += Surah(
                    p[1].toInt(), p[2],
                    p[4].split(',').map { it.toInt() / 1000f }.toFloatArray(),
                    p[5].split(',').map { it.toInt() }.toIntArray(),
                )
                "JUZ" -> juz = pairs(p[1])
                "SAJDA" -> saj = pairs(p[1]).toSet()
                "RUB" -> { rub = starts(p[1]); rubAll = pairs(p[1]) }
                "RUKU" -> ruku = starts(p[1])
            }
        }
        require(list.size == 114) { "quran_meta" }
        juzStarts = juz; rubs = rubAll; sajdas = saj
        surahs = list; rubStarts = rub; rukuStarts = ruku
    }

    fun surah(n: Int): Surah = surahs[n.coerceIn(1, 114) - 1]

    /** الطول بالصفحات من آية إلى آية، شاملًا الطرفين */
    fun length(surah: Int, from: Int, to: Int): Float {
        val s = surah(surah)
        if (from < 1 || to < from) return 0f
        var t = 0f
        for (a in from..minOf(to, s.count)) t += s.lengths[a - 1]
        return t
    }

    fun lastRukuStart(surah: Int): Int = rukuStarts[surah]?.lastOrNull { it > 1 } ?: 1
    fun firstRukuEnd(surah: Int): Int = rukuStarts[surah]?.firstOrNull { it > 1 }?.minus(1) ?: surah(surah).count

    fun rukus(surah: Int): List<Int> = rukuStarts[surah].orEmpty().let { if (it.firstOrNull() == 1) it else listOf(1) + it }
    /** آخر آية في الركوع اللي فيه الآية دي */
    fun rukuEnd(surah: Int, ayah: Int): Int = rukuStarts[surah]?.firstOrNull { it > ayah }?.minus(1) ?: surah(surah).count
    fun isRukuStart(surah: Int, ayah: Int): Boolean = ayah in rukuStarts[surah].orEmpty()
    fun rubEnd(surah: Int, ayah: Int): Int = rubStarts[surah]?.firstOrNull { it > ayah }?.minus(1) ?: surah(surah).count
    fun rubStartOf(surah: Int, ayah: Int): Int = rubStarts[surah]?.lastOrNull { it <= ayah } ?: 1
    fun rukuStartOf(surah: Int, ayah: Int): Int = rukuStarts[surah]?.lastOrNull { it <= ayah } ?: 1

    private fun index(l: List<Pair<Int, Int>>, s: Int, a: Int): Int = l.indexOfLast { (x, y) -> x < s || (x == s && y <= a) } + 1
    fun juz(surah: Int, ayah: Int): Int = index(juzStarts, surah, maxOf(1, ayah)).coerceAtLeast(1)
    fun rub(surah: Int, ayah: Int): Int = index(rubs, surah, maxOf(1, ayah)).coerceAtLeast(1)
    fun juzStart(n: Int): Pair<Int, Int> = juzStarts[n - 1]
    fun page(surah: Int, ayah: Int): Int = surah(surah).let { it.pages[ayah.coerceIn(1, it.count) - 1] }
    fun sajdas(surah: Int, from: Int, to: Int): List<Int> = sajdas.filter { it.first == surah && it.second in from..to }.map { it.second }.sorted()

    fun isRubStart(surah: Int, ayah: Int): Boolean = ayah > 0 && ayah in rubStarts[surah].orEmpty()

    data class StopHint(val ayah: Int, val share: Float, val why: String)

    /**
     * اقتراح مكان الركوع: وقفة تجعل نصيب الركعة الأولى بين نصف المقطع وثلاثة أرباعه.
     * نفضّل آخر ربع أو ركوع، ثم آخر صفحة، وإلا فأقرب آية إلى 60%.
     */
    fun stopHints(surah: Int, from: Int, to: Int, longFirst: Boolean = false): List<StopHint> {
        val s = surah(surah)
        if (from < 1 || to > s.count || to - from < 1) return emptyList()
        val total = length(surah, from, to)
        if (total <= 0f) return emptyList()
        val all = (from until to).map { a -> a to length(surah, from, a) / total }
        val fit = all.filter { it.second in 0.5f..0.755f }
        fun near(l: List<Pair<Int, Float>>) = l.sortedBy { kotlin.math.abs(it.second - if (longFirst) 0.68f else 0.6f) }
        val rub = rubStarts[surah].orEmpty(); val ruku = rukuStarts[surah].orEmpty()
        val out = LinkedHashMap<Int, StopHint>()
        for ((a, sh) in near(fit)) {
            val why = when { a + 1 in rub -> "آخر ربع"; a + 1 in ruku -> "آخر ركوع"; else -> null } ?: continue
            out[a] = StopHint(a, sh, why)
        }
        for ((a, sh) in near(fit)) if (a !in out && s.pages[a] != s.pages[a - 1]) out[a] = StopHint(a, sh, "آخر الصفحة")
        if (out.isEmpty()) near(all).firstOrNull()?.let { (a, sh) -> out[a] = StopHint(a, sh, "بالطول") }
        return out.values.take(2)
    }

    companion object {
        private val marks = Regex("[\\u064B-\\u065F\\u0670]")
        /** للبحث: توحيد الهمزات والتاء المربوطة والألف المقصورة، وتجاهل «ال» و«سورة» */
        fun fold(s: String): String = s.trim().replace(marks, "")
            .replace(Regex("[أإآٱ]"), "ا").replace('ة', 'ه').replace('ى', 'ي').replace('ؤ', 'و').replace('ئ', 'ي')
            .removePrefix("سوره ").removePrefix("ال")
    }
}

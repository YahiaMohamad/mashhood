package com.mashhood.app

import java.time.LocalDate
import java.time.chrono.HijrahDate
import java.time.temporal.ChronoField
import kotlin.math.abs

/** خطة رمضان لسنة هجرية واحدة. الجدول نفسه بيتحسب، واللي بيتحفظ الاختيارات واللي اتغيّر عن الخطة بس. */
data class RamadanPlan(
    val year: Int,
    /** ركعات التراويح في الليلة؛ صفر = من غير تراويح */
    val taraweeh: Int = 8,
    /** ختمة كاملة، أو مقاطع يختارها الإمام */
    val khatma: Boolean = true,
    /** ليلة الختم اللي نوزّع عليها بالتساوي؛ صفر = ربع في كل ركعة */
    val finish: Int = 0,
    /** ركعات التهجد؛ صفر = من غير تهجد */
    val tahajjud: Int = 0,
    /** أول ليلة تهجد: 21 = العشر الأواخر، 1 = الشهر كله */
    val from: Int = 21,
    /** التهجد يكمّل ختمة التراويح، أو له مقاطعه */
    val joined: Boolean = false,
    /** «t5» ← ترتيب آخر آية اتقرت فعلًا في تراويح ليلة 5؛ و SKIP = ما صلّاش الليلة دي */
    val actual: Map<String, Int> = emptyMap(),
) {
    val id: String get() = "ramadan-$year"
    fun has(p: Prayer, night: Int): Boolean = if (p == Prayer.TARAWEEH) taraweeh > 0 else tahajjud > 0 && night >= from
    fun rakahs(p: Prayer): Int = if (p == Prayer.TARAWEEH) taraweeh else tahajjud
    /** الصلاة دي ماشية مع الختمة */
    fun reads(p: Prayer): Boolean = khatma && (p == Prayer.TARAWEEH || (joined && taraweeh > 0))

    companion object {
        const val SKIP = -1
        fun key(p: Prayer, night: Int) = (if (p == Prayer.TARAWEEH) "t" else "h") + night
    }
}

/** ترتيب الآيات في المصحف كله من 1 لـ 6236، والطول المتراكم */
class AyahIndex(private val q: Quran) {
    private val starts = IntArray(116).also { a -> for (s in q.surahs) a[s.number + 1] = a[s.number] + s.count }
    val count: Int = starts[115]
    private val sum = FloatArray(count + 1).also { a -> var i = 0; for (s in q.surahs) for (l in s.lengths) { a[i + 1] = a[i] + l; i++ } }
    private val rubEnds: Set<Int> = (q.rubs.map { (s, a) -> of(s, a) - 1 }.filter { it > 0 } + count).toSet()
    private val rukuEnds: Set<Int> = (q.surahs.flatMap { s -> q.rukus(s.number).map { of(s.number, it) - 1 } }.filter { it > 0 } + count).toSet()
    private val rubList = rubEnds.sorted()

    fun of(surah: Int, ayah: Int): Int = starts[surah] + ayah
    fun at(i: Int): Pair<Int, Int> { val x = i.coerceIn(1, count); var s = 1; while (starts[s + 1] < x) s++; return s to x - starts[s] }
    /** الطول بالصفحات بعد الآية a لحد b */
    fun length(a: Int, b: Int): Float = sum[b] - sum[a]
    fun rubEnd(after: Int): Int = rubList.first { it > after }

    /** أنسب آية تخلص عندها ركعة طولها حوالي size: آخر ربع لو قريب، ثم آخر ركوع، ثم أقرب آية */
    fun cut(after: Int, size: Float): Int {
        var best = 0; var score = Float.MAX_VALUE; var i = after + 1
        while (i <= count) {
            val d = (length(after, i) - size) / size
            val x = abs(d) - when (i) { in rubEnds -> 0.30f; in rukuEnds -> 0.18f; else -> 0f }
            if (x < score) { score = x; best = i }
            if (d > 0.35f) break
            i++
        }
        return best.coerceAtLeast(after + 1).coerceAtMost(count)
    }
}

/** ركعة: من بعد الآية after لحد end (بترتيب المصحف كله) */
data class Rakah(val after: Int, val end: Int)

data class Session(val night: Int, val prayer: Prayer, val rakahs: List<Rakah>, val skipped: Boolean = false, val changed: Boolean = false) {
    val after: Int get() = rakahs.first().after
    val end: Int get() = rakahs.last().end
}

class Ramadan(private val q: Quran, val plan: RamadanPlan, shift: Int) {
    val index = AyahIndex(q)
    /** نهار 1 رمضان؛ وليلته هي اليوم اللي قبله */
    val first: LocalDate = LocalDate.from(HijrahDate.of(plan.year, 9, 1)).minusDays(shift.toLong())

    /** ليلة n بتبدأ من مغرب اليوم ده */
    fun evening(night: Int): LocalDate = first.plusDays(night - 2L)
    fun night(evening: LocalDate): Int = (evening.toEpochDay() - first.toEpochDay() + 2).toInt()

    /** كل صلوات الختمة بالترتيب. اللي ما اتسجّلش عليه حاجة محسوب إنه اتقرا زي الخطة. */
    val sessions: List<Session> = if (!plan.khatma || plan.taraweeh == 0) emptyList() else build()

    private fun build(): List<Session> {
        val slots = (1..NIGHTS).flatMap { n -> listOf(Prayer.TARAWEEH, Prayer.TAHAJJUD).filter { plan.has(it, n) && plan.reads(it) }.map { n to it } }
        val out = ArrayList<Session>(); var pos = 0
        // الركعات الباقية لحد ليلة الختم، من غير الليالي اللي ما اتصلّتش
        fun left(i: Int) = slots.drop(i).filter { (n, p) -> n <= plan.finish && plan.actual[RamadanPlan.key(p, n)] != RamadanPlan.SKIP }.sumOf { plan.rakahs(it.second) }
        for ((i, slot) in slots.withIndex()) {
            val (n, p) = slot
            if (pos >= index.count) break
            val real = plan.actual[RamadanPlan.key(p, n)]
            if (real == RamadanPlan.SKIP) { out += Session(n, p, listOf(Rakah(pos, pos)), skipped = true); continue }
            val r = plan.rakahs(p); val list = ArrayList<Rakah>(); val start = pos
            // بعد ليلة الختم (لو اتأخر) بنكمّل بربع في الركعة
            var k = if (plan.finish >= n) left(i) else 0
            for (x in 0 until r) {
                if (pos >= index.count) break
                val end = when { k == 1 -> index.count; k > 1 -> index.cut(pos, index.length(pos, index.count) / k); else -> index.rubEnd(pos) }
                list += Rakah(pos, end); pos = end; k--
            }
            if (real != null && real > start) {
                // وقف فعلًا عند آية تانية: نقسّم ركعات الليلة على اللي اتقرا
                val done = list.takeWhile { it.end <= real }.toMutableList()
                if (done.isEmpty() || done.last().end < real) done += Rakah(done.lastOrNull()?.end ?: start, minOf(real, index.count))
                pos = done.last().end; out += Session(n, p, done, changed = true)
            } else out += Session(n, p, list)
        }
        return out
    }

    fun session(p: Prayer, night: Int): Session? = sessions.firstOrNull { it.night == night && it.prayer == p }
    /** ليلة الختم حسب الخطة، أو null لو الشهر مش هيكفي */
    val finishNight: Int? get() = sessions.lastOrNull()?.takeIf { it.end >= index.count }?.night
    val leftPages: Float get() = index.length(sessions.lastOrNull()?.end ?: 0, index.count)

    fun point(i: Int): String = index.at(i).let { (s, a) -> "${q.surah(s).name} ${ar(a)}" }
    fun rangeText(after: Int, end: Int): String {
        val (s, a) = index.at(after + 1); val (t, b) = index.at(end); val n = q.surah(s).name
        return when { s != t -> "من $n ${ar(a)} لـ ${q.surah(t).name} ${ar(b)}"; a == 1 && b == q.surah(s).count -> "$n كاملة"; a == b -> "$n ${ar(a)}"; else -> "$n من ${ar(a)} لـ ${ar(b)}" }
    }

    fun minutes(s: Session, pace: Pace): Int = kotlin.math.ceil((index.length(s.after, s.end) * pace.page + pace.fixed * s.rakahs.size / 2) / 60 - 0.01).toInt()

    companion object {
        const val NIGHTS = 30
        /** رمضان الحالي، ولو خلص (بيوم العيد) فاللي بعده */
        fun year(today: LocalDate, shift: Int): Int {
            val h = HijrahDate.from(today.plusDays(shift.toLong())); val y = h.get(ChronoField.YEAR_OF_ERA)
            return if (h.get(ChronoField.MONTH_OF_YEAR) > 9) y + 1 else y
        }
    }
}

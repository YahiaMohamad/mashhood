package com.mashhood.app

import java.time.LocalDate
import java.util.UUID

enum class Prayer(val id: String, val label: String) {
    FAJR("fajr", "الفجر"), MAGHRIB("maghrib", "المغرب"), ISHA("isha", "العشاء"),
    TARAWEEH("taraweeh", "التراويح"), TAHAJJUD("tahajjud", "التهجد"), ANY("any", "أي صلاة");

    companion object {
        val daily = listOf(FAJR, MAGHRIB, ISHA)
        val ramadan = listOf(TARAWEEH, TAHAJJUD)
        fun of(id: String?) = entries.firstOrNull { it.id == id } ?: ANY
    }
}

enum class Status(val id: String) {
    /** قايمة الانتظار: من غير يوم */ BACKLOG("backlog"),
    /** متسكّن في يوم ولسه */ PLANNED("planned"),
    /** اتصلت */ DONE("done"),
    /** مفضلة */ SAVED("saved");

    companion object { fun of(id: String?) = entries.firstOrNull { it.id == id } ?: BACKLOG }
}

/**
 * مقطع لصلاة. صفر معناه «غير محدد»:
 * from = 0 مع to = آخر السورة: خواتيم لم تُحدَّد بدايتها. و to = 0: لم تُحدَّد النهاية.
 */
data class Entry(
    val id: String = newId(),
    val prayer: Prayer = Prayer.ANY,
    val status: Status = Status.BACKLOG,
    /** yyyy-MM-dd أو فارغ */
    val date: String = "",
    val surah: Int = 1,
    val from: Int = 0,
    val to: Int = 0,
    /** آخر آية في الركعة الأولى */
    val stop: Int = 0,
    /** بداية الركعة التانية إن أعاد آيات؛ صفر = الآية التي بعد الوقفة */
    val r2From: Int = 0,
    /** سورة أخرى في الركعة التانية، كاملة */
    val short: Int = 0,
    /** فارغ = المسجد الأساسي */
    val mosque: String = "",
    val note: String = "",
    val review: Boolean = false,
    /** الصلاة خدت كام دقيقة من التكبير للتسليم؛ صفر = ما اتسجلش */
    val minutes: Int = 0,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = createdAt,
) {
    val day: LocalDate? get() = runCatching { LocalDate.parse(date) }.getOrNull()
    val complete: Boolean get() = from > 0 && to > 0
    /** بداية الركعة التانية الفعلية من نفس السورة، أو صفر */
    val secondStart: Int get() = when { short > 0 || stop == 0 -> 0; r2From > 0 -> r2From; else -> stop + 1 }
    val repeated: Int get() = if (secondStart in 1..stop) stop - secondStart + 1 else 0

    companion object { fun newId(): String = UUID.randomUUID().toString().replace("-", "").take(20) }
}

fun Entry.title(q: Quran): String {
    val s = q.surah(surah)
    return when {
        from == 0 && to == 0 -> s.name
        from == 0 -> "خواتيم ${s.name}"
        from == 1 && to == 0 -> "افتتاحية ${s.name}"
        from == 1 && to == s.count -> "${s.name} كاملة"
        to == 0 -> "${s.name} من ${ar(from)}"
        from == to -> "${s.name} ${ar(from)}"
        to == s.count -> "${s.name} من ${ar(from)} للآخر"
        else -> "${s.name} من ${ar(from)} لـ ${ar(to)}"
    }
}

/** التاريخ الهجري للصلاة: المغرب والعشاء تبع ليلة اليوم اللي بعده */
fun Entry.hijri(shift: Int): String = day?.let {
    if (prayer != Prayer.FAJR && prayer != Prayer.ANY) "ليلة ${Dates.hijri(it.plusDays(1), shift)}" else Dates.hijri(it, shift)
}.orEmpty()

/** سطر تفصيل الركعتين، أو null لو لسه ما اتحددش */
fun Entry.rakahLine(q: Quran): String? = when {
    short > 0 -> "التانية: ${q.surah(short).name}"
    stop == 0 -> null
    status == Status.DONE -> "وقفت عند ${ar(stop)}" + repeatText()
    else -> "هتقف عند ${ar(stop)}" + repeatText()
}

private fun Entry.repeatText() = if (repeated > 0) "، والتانية من ${ar(secondStart)}" else ""

/** أول آية في الركعة الأولى؛ ولو «خواتيم» من غير بداية نقدّرها بآخر ركوع */
fun Entry.startAyah(q: Quran): Int = if (from > 0) from else if (to > 0) q.lastRukuStart(surah) else 1

/** ترتيب المصحف على حسب الركعة الأولى: السورة، ثم الآية */
fun List<Entry>.inMushafOrder(q: Quran): List<Entry> = sortedWith(compareBy({ it.surah }, { it.startAyah(q) }, { it.to }, { it.createdAt }))

/** سجدات التلاوة في الركعتين */
fun Entry.sajdaText(q: Quran): String? {
    val l = (if (complete) q.sajdas(surah, from, to).map { surah to it } else emptyList()) + if (short > 0) q.sajdas(short, 1, q.surah(short).count).map { short to it } else emptyList()
    return if (l.isEmpty()) null else "سجدة تلاوة في " + l.joinToString(" و") { (s, a) -> if (short > 0) "${q.surah(s).name} ${ar(a)}" else "آية ${ar(a)}" }
}

fun Entry.firstLength(q: Quran): Float = when {
    !complete -> 0f
    short > 0 || stop == 0 -> q.length(surah, from, to)
    else -> q.length(surah, from, stop)
}

fun Entry.secondLength(q: Quran): Float = when {
    !complete -> 0f
    short > 0 -> q.length(short, 1, q.surah(short).count)
    stop == 0 -> 0f
    else -> q.length(surah, secondStart, to)
}

fun Entry.totalLength(q: Quran): Float = firstLength(q) + secondLength(q)

/** نصيب الركعة الأولى، أو null لو الركعتين مش متحددين */
fun Entry.firstShare(q: Quran): Float? {
    val b = secondLength(q); val a = firstLength(q)
    return if (a <= 0f || b <= 0f) null else a / (a + b)
}

/** رسالة الخطأ، أو null لو المقطع سليم */
fun Entry.problem(q: Quran): String? {
    val s = q.surah(surah); val n = s.count
    return when {
        from > n || to > n -> "${s.name} ${ayat(n)}"
        from > 0 && to in 1 until from -> "النهاية قبل البداية"
        short > 0 -> null
        stop == 0 && r2From > 0 -> "اكتب هتقف فين الأول"
        stop == 0 -> null
        !complete -> "حدد البداية والنهاية قبل الوقفة"
        stop < from || stop >= to -> "الوقفة لازم تبقى من ${ar(from)} لـ ${ar(to - 1)}"
        r2From > 0 && (r2From < from || r2From > stop + 1) -> "بداية التانية لازم تبقى من ${ar(from)} لـ ${ar(stop + 1)}"
        else -> null
    }
}

// ---------- النصوص ----------
fun ar(n: Int): String = ar(n.toString())
fun ar(s: String): String = buildString { for (c in s) append(if (c in '0'..'9') '٠' + (c - '0') else c) }

/** أي أرقام عربية أو إنجليزية إلى رقم، أو صفر */
fun digits(s: String): Int = s.mapNotNull { c ->
    when (c) { in '0'..'9' -> c - '0'; in '٠'..'٩' -> c - '٠'; in '۰'..'۹' -> c - '۰'; else -> null }
}.take(3).fold(0) { a, d -> a * 10 + d }

fun counted(n: Int, one: String, two: String, few: String, many: String): String = when {
    n == 1 -> one; n == 2 -> two
    n % 100 in 3..10 -> "${ar(n)} $few"
    else -> "${ar(n)} $many"
}

fun ayat(n: Int) = counted(n, "آية واحدة", "آيتين", "آيات", "آية")

/** «صفحة ونص»، «صفحتين إلا ربع» ... مقرّبة لأقرب ربع */
fun pagesText(p: Float): String {
    val q = Math.round(p * 4)
    if (q == 0) return "أقل من ربع صفحة"
    if (q < 4) return listOf("", "ربع صفحة", "نص صفحة", "صفحة إلا ربع")[q]
    val whole = q / 4; val r = q % 4
    fun w(n: Int) = counted(n, "صفحة", "صفحتين", "صفحات", "صفحة")
    return when (r) { 0 -> w(whole); 1 -> w(whole) + " وربع"; 2 -> w(whole) + " ونص"; else -> w(whole + 1) + " إلا ربع" }
}

fun Entry.shareText(q: Quran, hijriShift: Int): String = buildString {
    val head = listOfNotNull(
        prayer.takeIf { it != Prayer.ANY }?.label,
        day?.let { "${Dates.full(it)} (${hijri(hijriShift)})" },
    ).joinToString("، ")
    if (head.isNotEmpty()) appendLine(head)
    appendLine(title(q))
    if (complete) appendLine("الطول: ${pagesText(totalLength(q))}")
    if (short > 0) {
        appendLine("الركعة الأولى: ${q.surah(surah).name}"); appendLine("الركعة التانية: ${q.surah(short).name}")
    } else if (stop > 0 && complete) {
        appendLine("الركعة الأولى: من ${ar(from)} لـ ${ar(stop)}")
        appendLine("الركعة التانية: من ${ar(secondStart)} لـ ${ar(to)}")
    }
    if (note.isNotBlank()) appendLine(note)
    append("من تطبيق مشهود")
}

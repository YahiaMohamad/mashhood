package com.mashhood.app

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.abs

/** الأسبوع في مشهود يبدأ بالجمعة */
val WEEK: List<DayOfWeek> = listOf(
    DayOfWeek.FRIDAY, DayOfWeek.SATURDAY, DayOfWeek.SUNDAY, DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY, DayOfWeek.THURSDAY,
)

fun weekStart(d: LocalDate): LocalDate = d.minusDays(((d.dayOfWeek.value - DayOfWeek.FRIDAY.value + 7) % 7).toLong())

data class PageRange(val min: Float, val max: Float)

enum class ShortMode(val id: String, val label: String) { ALWAYS("always", "دايمًا"), SOMETIMES("sometimes", "أحيانًا"), NEVER("never", "لأ") }

enum class Kind(val id: String, val label: String) {
    ENDING("ending", "خواتيم سور"), OPENING("opening", "افتتاحيات"), WHOLE("whole", "سور كاملة"), RUB("rub", "من أول ربع")
}

data class PrayerPrefs(
    val winter: PageRange,
    val summer: PageRange,
    val days: Set<DayOfWeek> = WEEK.toSet(),
    val short: ShortMode = ShortMode.SOMETIMES,
    val kinds: Set<Kind> = emptySet(),
    /** الإقامة بعد الأذان بكام دقيقة؛ -1 = لسه ما اتكتبش */
    val iqama: Int = -1,
    /** عايز يخلّص قبل الساعة كام، بالدقايق من أول اليوم؛ -1 = من غير معاد */
    val until: Int = -1,
)

data class Mosque(
    val id: String = MAIN,
    val name: String = "المسجد",
    val prefs: Map<Prayer, PrayerPrefs> = defaults,
    /** ما تتكررش الآيات قبل كام يوم؛ صفر = من غير منع */
    val repeatDays: Int = 14,
    /** نحسب التكرار على كل المساجد، أو على المسجد ده بس */
    val repeatAll: Boolean = true,
    /** الركعة الأولى أطول بوضوح (حوالي التلتين) بدل أطول شوية */
    val longFirst: Boolean = false,
    /** مسموح بإعادة آيات في أول الركعة التانية */
    val allowRepeat: Boolean = true,
    val order: Long = 0,
) {
    fun of(p: Prayer): PrayerPrefs = prefs[p] ?: defaults[p] ?: defaults.getValue(Prayer.ISHA)
    fun leads(p: Prayer, d: DayOfWeek): Boolean = d in of(p).days

    companion object {
        /** المقاطع القديمة من غير مسجد تابعة للأساسي */
        const val MAIN = "main"
        val defaults: Map<Prayer, PrayerPrefs> = mapOf(
            Prayer.FAJR to PrayerPrefs(PageRange(1.25f, 2.25f), PageRange(1.25f, 2.25f)),
            Prayer.MAGHRIB to PrayerPrefs(PageRange(0.5f, 1f), PageRange(0.5f, 1f)),
            Prayer.ISHA to PrayerPrefs(PageRange(1f, 1.5f), PageRange(1f, 2f)),
        )
    }
}

enum class SeasonMode(val id: String, val label: String) { AUTO("auto", "تلقائي"), WINTER("winter", "شتوي"), SUMMER("summer", "صيفي") }

/** إعدادات الحساب، تتزامن بين الأجهزة */
data class Settings(
    val hijriShift: Int = 0,
    val season: SeasonMode = SeasonMode.AUTO,
    /** المفتاح الواحد اللي يقفل كل المناسبات */
    val occasions: Boolean = true,
    /** فجر الجمعة: صفر = من غير اقتراح، 32 = السجدة والإنسان، وأي سورة تانية = مقطع منها */
    val friday: Int = SAJDAH,
    val isra: Boolean = false,
    /** مدينة المواعيد؛ فارغ = من المنطقة الزمنية */
    val city: String = "",
    /** عينة السرعة: ركعتين بمجموع كام صفحة خدوا كام دقيقة؛ صفر = لسه */
    val samplePages: Float = 2f,
    val sampleMin: Float = 0f,
    /** الفاتحة والركوع والسجود والتشهد في الركعتين */
    val fixedMin: Float = 4f,
) {
    fun winter(d: LocalDate, zone: ZoneId = ZoneId.systemDefault()): Boolean = when (season) {
        SeasonMode.WINTER -> true
        SeasonMode.SUMMER -> false
        SeasonMode.AUTO -> {
            val r = zone.rules; val noon = d.atTime(12, 0).atZone(zone).toInstant()
            // بلد فيها توقيت صيفي: نمشي معاه. وإلا من نوفمبر لأبريل شتوي.
            if (r.nextTransition(noon) != null) !r.isDaylightSavings(noon) else d.monthValue !in 5..10
        }
    }

    companion object { const val SAJDAH = 32; const val INSAN = 76; const val KAHF = 18; const val ISRA = 17 }
}

/** كل ما تحتاجه الشاشات لتحكم على مقطع في يوم وصلاة ومسجد */
class Planner(private val q: Quran, private val entries: List<Entry>, mosques: List<Mosque>, val settings: Settings, zone: ZoneId = ZoneId.systemDefault()) {
    val city: City? = Cities.of(settings.city, zone)
    val pace: Pace = Pace.of(settings, entries, q)
    val mosques: List<Mosque> = mosques.ifEmpty { listOf(Mosque()) }.sortedWith(compareBy({ it.id != Mosque.MAIN }, { it.order }))
    val main: Mosque get() = mosques.first()

    fun mosqueOf(e: Entry): Mosque = mosques.firstOrNull { it.id == e.mosque } ?: main

    data class Slot(val day: LocalDate, val prayer: Prayer, val mosque: Mosque)

    /** المساجد اللي الإمام بيصلي فيها الصلاة دي في اليوم ده، ومعاها أي مسجد له مقطع متسجل فعلًا */
    fun slots(day: LocalDate, prayer: Prayer): List<Slot> = mosques
        .filter { m -> m.leads(prayer, day.dayOfWeek) || inSlot(day, prayer, m).isNotEmpty() }
        .map { Slot(day, prayer, it) }

    fun inSlot(day: LocalDate, prayer: Prayer, m: Mosque): List<Entry> {
        val d = day.toString()
        return entries.filter { it.date == d && it.prayer == prayer && (it.status == Status.DONE || it.status == Status.PLANNED) && mosqueOf(it).id == m.id }
            .sortedBy { it.createdAt }
    }

    fun range(s: Slot): PageRange = s.mosque.of(s.prayer).let { if (settings.winter(s.day)) it.winter else it.summer }

    /** الآيات الفعلية؛ ولو «خواتيم» أو «افتتاحية» من غير حدود نقدّرها بالركوع */
    private fun span(e: Entry): IntRange {
        val n = q.surah(e.surah).count
        val from = if (e.from > 0) e.from else q.lastRukuStart(e.surah)
        val to = if (e.to > 0) e.to else if (e.from == 1) q.firstRukuEnd(e.surah) else minOf(n, maxOf(from, q.rukuEnd(e.surah, from)))
        return from..to
    }

    private fun overlaps(a: Entry, b: Entry): Boolean {
        if (a.surah != b.surah) return false
        val x = span(a); val y = span(b)
        return x.first <= y.last && y.first <= x.last
    }

    /** أقرب مرة اتقرت فيها آيات من المقطع حوالين اليوم ده (قبله أو متخططة بعده)، خلال مدة منع التكرار */
    fun repeatOf(e: Entry, s: Slot): Entry? {
        val days = s.mosque.repeatDays
        if (days == 0) return null
        return entries.filter { o ->
            o.id != e.id && (o.status == Status.DONE || o.status == Status.PLANNED) && o.day != null &&
                abs(o.day!!.toEpochDay() - s.day.toEpochDay()) < days &&
                (s.mosque.repeatAll || mosqueOf(o).id == s.mosque.id) && overlaps(e, o)
        }.minByOrNull { abs(it.day!!.toEpochDay() - s.day.toEpochDay()) }
    }

    fun adhan(day: LocalDate, p: Prayer) = city?.let { Times.adhan(day, p, it) }

    /** null لو الإقامة لسه ما اتكتبتش للصلاة دي في المسجد ده */
    fun window(s: Slot): Window? {
        val p = s.mosque.of(s.prayer); if (p.iqama < 0) return null
        val a = adhan(s.day, s.prayer) ?: return null
        return Window(a, a.plusMinutes(p.iqama.toLong()), if (p.until < 0) null else java.time.LocalTime.of(p.until / 60 % 24, p.until % 60))
    }

    /** الركعتين كلهم بالدقايق، أو null لو المقطع ناقص */
    fun minutes(e: Entry): Int? = if (e.complete) pace.minutes(e.totalLength(q)) else null

    /** هيعدّي المعاد بكام دقيقة، أو صفر */
    fun late(e: Entry, s: Slot): Int { val w = window(s)?.minutes ?: return 0; val m = minutes(e) ?: return 0; return (m - w).coerceAtLeast(0) }

    /** «الإقامة ٥:٣٦، ومعاك ٢٤ دقيقة لحد ٦:٠٠» */
    fun windowText(s: Slot): String? {
        val w = window(s) ?: return null; val n = w.minutes; val i = "الإقامة ${Times.text(w.iqama)}"
        return when { n == null -> i; n <= 0 -> "$i، بعد معادك ${Times.text(w.until!!)}"; else -> "$i، ومعاك ${minutes(n)} لحد ${Times.text(w.until!!)}" }
    }

    /** «حوالي ١٣ دقيقة، وتخلص ٥:٤٩» */
    fun timeText(e: Entry, s: Slot?): String? {
        val m = minutes(e) ?: return null; val w = s?.let(::window)
        return "حوالي ${minutes(m)}" + if (w != null) "، وتخلص ${Times.text(w.iqama.plusMinutes(m.toLong()))}" else ""
    }

    fun slotOf(e: Entry): Slot? = e.day?.takeIf { e.prayer != Prayer.ANY }?.let { Slot(it, e.prayer, mosqueOf(e)) }

    /** ملاحظات للتنبيه فقط، والقرار للإمام */
    fun warnings(e: Entry, s: Slot): List<String> = buildList {
        if (e.complete) {
            val r = range(s); val t = e.totalLength(q)
            // سماحية ثُمن صفحة، نفس دقة عرض الطول
            if (t > r.max + 0.125f) add("أطول من تفضيلك (${pagesText(t)})") else if (t < r.min - 0.125f) add("أقصر من تفضيلك (${pagesText(t)})")
        }
        late(e, s).let { if (it > 0) add("هتعدّي ${Times.text(window(s)!!.until!!)} بـ${minutes(it)}") }
        repeatOf(e, s)?.let { o ->
            val n = (s.day.toEpochDay() - o.day!!.toEpochDay()).toInt()
            add(when {
                n == 0 -> "فيه آيات في ${o.prayer.label} نفس اليوم"
                n > 0 -> "فيه آيات قبلها بـ${counted(n, "يوم", "يومين", "أيام", "يوم")}"
                else -> "فيه آيات متخططة بعدها بـ${counted(-n, "يوم", "يومين", "أيام", "يوم")}"
            })
        }
        if (e.review && e.status != Status.DONE) add("محتاج مراجعة حفظ")
        if (!e.complete) add("ناقص تحديد")
        if (e.short in 1 until e.surah) add("سورة التانية قبل الأولى في المصحف")
    }

    fun kinds(e: Entry): Set<Kind> = buildSet {
        val n = q.surah(e.surah).count
        if (e.from == 1 && e.to == n) add(Kind.WHOLE)
        else if (e.from == 0 || e.to == n) add(Kind.ENDING)
        else if (e.from == 1) add(Kind.OPENING)
        if (q.isRubStart(e.surah, e.from)) add(Kind.RUB)
    }

    /** ترتيب قايمة الانتظار لخانة: الصلاة، ثم الطول، ثم التكرار والمراجعة، ثم اللي بيفضله */
    fun score(e: Entry, s: Slot): Float {
        val p = s.mosque.of(s.prayer); val r = range(s); var x = 0f
        x += when (e.prayer) { s.prayer -> 6f; Prayer.ANY -> 5f; else -> 0f }
        if (e.complete) {
            val t = e.totalLength(q)
            x += if (t in (r.min - 0.125f)..(r.max + 0.125f)) 4f else -minOf(4f, if (t > r.max) t - r.max else r.min - t)
        }
        // اللي مش هيلحق المعاد ينزل تحت كل اللي بيلحق
        if (late(e, s) > 0) x -= 6f
        if (repeatOf(e, s) != null) x -= 5f
        if (e.review) x -= 3f
        if (!e.complete) x -= 1f
        if (kinds(e).any { it in p.kinds }) x += 1.5f
        if (e.short > 0) x += when (p.short) { ShortMode.ALWAYS -> 1.5f; ShortMode.SOMETIMES -> 0f; ShortMode.NEVER -> -1.5f }
        return x
    }

    fun ranked(s: Slot): List<Entry> = entries.filter { it.status == Status.BACKLOG }
        .sortedWith(compareByDescending<Entry> { score(it, s) }.thenBy { it.createdAt })

    fun place(e: Entry, s: Slot, today: LocalDate): Entry = e.copy(
        date = s.day.toString(), prayer = s.prayer, mosque = if (s.mosque.id == Mosque.MAIN) "" else s.mosque.id,
        status = if (s.day < today) Status.DONE else Status.PLANNED,
    )

    // ---------- المناسبات ----------
    data class Occasion(val label: String, val entry: Entry)

    /** اقتراح المناسبة لخانة فاضية، أو null */
    fun occasion(s: Slot): Occasion? {
        if (!settings.occasions) return null
        if (settings.isra) {
            // ليلة 27 رجب تبدأ من مغرب اليوم اللي قبله، ومعاها فجر اليوم نفسه
            val night = if (s.prayer == Prayer.FAJR) s.day else s.day.plusDays(1)
            if (Dates.isHijri(night, settings.hijriShift, 7, 27)) return Occasion("ليلة الإسراء والمعراج", piece(Settings.ISRA, s))
        }
        if (s.prayer == Prayer.FAJR && s.day.dayOfWeek == DayOfWeek.FRIDAY && settings.friday > 0) {
            val e = if (settings.friday == Settings.SAJDAH)
                Entry(prayer = Prayer.FAJR, surah = Settings.SAJDAH, from = 1, to = q.surah(Settings.SAJDAH).count, short = Settings.INSAN)
            else piece(settings.friday, s)
            return Occasion("فجر الجمعة", e)
        }
        return null
    }

    /** مقطع من سورة بطول مناسب للخانة، على حدود الركوعات، والأبعد عن آخر قراءة */
    fun piece(surah: Int, s: Slot): Entry {
        val n = q.surah(surah).count
        val starts = q.rukus(surah).ifEmpty { listOf(1) }
        val r = range(s); val mid = (r.min + r.max) / 2
        val all = starts.flatMapIndexed { i, a -> (i until starts.size).map { j -> a to (if (j + 1 < starts.size) starts[j + 1] - 1 else n) } }
        val best = all.minWith(compareBy<Pair<Int, Int>>(
            { (a, b) -> val t = q.length(surah, a, b); if (t in (r.min - 0.125f)..(r.max + 0.125f)) 0 else 1 },
            { (a, b) -> if (q.length(surah, a, b).let { it in (r.min - 0.125f)..(r.max + 0.125f) }) 0f else abs(q.length(surah, a, b) - mid) },
            { (a, b) ->
                val e = Entry(surah = surah, from = a, to = b)
                entries.filter { it.day != null && (it.status == Status.DONE || it.status == Status.PLANNED) && overlaps(e, it) }.maxOfOrNull { it.date }.orEmpty()
            },
            { (a, b) -> abs(q.length(surah, a, b) - mid) },
        ))
        val stop = q.stopHints(surah, best.first, best.second, s.mosque.longFirst).firstOrNull()?.ayah ?: 0
        return Entry(prayer = s.prayer, surah = surah, from = best.first, to = best.second, stop = stop)
    }

    /** عدد الأيام المتتالية من النهارده اللي كل خاناتها مليانة، بحد أقصى شهر */
    fun daysReady(today: LocalDate): Int {
        var n = 0
        while (n < 30) {
            val d = today.plusDays(n.toLong())
            val all = Prayer.daily.flatMap { slots(d, it) }
            if (all.isEmpty() || all.any { inSlot(it.day, it.prayer, it.mosque).isEmpty() }) break
            n++
        }
        return n
    }

    fun plannedDays(today: LocalDate): Int = entries.filter { it.status == Status.PLANNED && it.day != null && it.day!! >= today }.map { it.date }.distinct().size
}

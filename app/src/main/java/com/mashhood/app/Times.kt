package com.mashhood.app

import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlin.math.*

/** زاويتين الفجر والعشا. ولو isha بالسالب فهي دقايق بعد المغرب (أم القرى). */
enum class Method(val fajr: Double, val isha: Double) {
    EGYPT(19.5, 17.5), MAKKAH(18.5, -90.0), KUWAIT(18.0, 17.5), GULF(18.2, 18.2), QATAR(18.0, -90.0), MWL(18.0, 17.0), KARACHI(18.0, 18.0), MOROCCO(19.0, 17.0)
}

data class City(val id: String, val name: String, val lat: Double, val lon: Double, val zone: String, val method: Method)

object Cities {
    private fun eg(id: String, n: String, a: Double, o: Double) = City(id, n, a, o, "Africa/Cairo", Method.EGYPT)
    val all: List<City> = listOf(
        eg("cairo", "القاهرة", 30.0444, 31.2357), eg("giza", "الجيزة", 30.0131, 31.2089), eg("october", "٦ أكتوبر", 29.9381, 30.9139), eg("alex", "الإسكندرية", 31.2001, 29.9187),
        eg("banha", "القليوبية (بنها)", 30.4660, 31.1848), eg("shibin", "المنوفية (شبين الكوم)", 30.5526, 31.0090), eg("tanta", "الغربية (طنطا)", 30.7865, 31.0004),
        eg("mansoura", "الدقهلية (المنصورة)", 31.0409, 31.3785), eg("zagazig", "الشرقية (الزقازيق)", 30.5877, 31.5020), eg("damanhur", "البحيرة (دمنهور)", 31.0341, 30.4682),
        eg("kafr", "كفر الشيخ", 31.1107, 30.9388), eg("damietta", "دمياط", 31.4165, 31.8133), eg("portsaid", "بورسعيد", 31.2653, 32.3019), eg("ismailia", "الإسماعيلية", 30.5965, 32.2715),
        eg("suez", "السويس", 29.9668, 32.5498), eg("arish", "شمال سيناء (العريش)", 31.1313, 33.7984), eg("tor", "جنوب سيناء (الطور)", 28.2417, 33.6222), eg("matrouh", "مطروح", 31.3543, 27.2373),
        eg("fayoum", "الفيوم", 29.3084, 30.8428), eg("benisuef", "بني سويف", 29.0661, 31.0994), eg("minya", "المنيا", 28.1099, 30.7503), eg("assiut", "أسيوط", 27.1810, 31.1837),
        eg("newvalley", "الوادي الجديد (الخارجة)", 25.4390, 30.5586), eg("sohag", "سوهاج", 26.5591, 31.6957), eg("qena", "قنا", 26.1551, 32.7160), eg("luxor", "الأقصر", 25.6872, 32.6396),
        eg("aswan", "أسوان", 24.0889, 32.8998), eg("hurghada", "البحر الأحمر (الغردقة)", 27.2579, 33.8116),
        City("makkah", "مكة", 21.4225, 39.8262, "Asia/Riyadh", Method.MAKKAH), City("madinah", "المدينة", 24.4686, 39.6142, "Asia/Riyadh", Method.MAKKAH),
        City("riyadh", "الرياض", 24.7136, 46.6753, "Asia/Riyadh", Method.MAKKAH), City("jeddah", "جدة", 21.5433, 39.1728, "Asia/Riyadh", Method.MAKKAH), City("dammam", "الدمام", 26.4207, 50.0888, "Asia/Riyadh", Method.MAKKAH),
        City("kuwait", "الكويت", 29.3759, 47.9774, "Asia/Kuwait", Method.KUWAIT), City("dubai", "دبي", 25.2048, 55.2708, "Asia/Dubai", Method.GULF), City("abudhabi", "أبو ظبي", 24.4539, 54.3773, "Asia/Dubai", Method.GULF),
        City("doha", "الدوحة", 25.2854, 51.5310, "Asia/Qatar", Method.QATAR), City("manama", "المنامة", 26.2285, 50.5860, "Asia/Bahrain", Method.MAKKAH), City("muscat", "مسقط", 23.5880, 58.3829, "Asia/Muscat", Method.KARACHI),
        City("amman", "عمّان", 31.9539, 35.9106, "Asia/Amman", Method.KARACHI), City("jerusalem", "القدس", 31.7780, 35.2354, "Asia/Hebron", Method.EGYPT), City("gaza", "غزة", 31.5017, 34.4668, "Asia/Gaza", Method.EGYPT),
        City("damascus", "دمشق", 33.5138, 36.2765, "Asia/Damascus", Method.EGYPT), City("beirut", "بيروت", 33.8938, 35.5018, "Asia/Beirut", Method.EGYPT), City("baghdad", "بغداد", 33.3152, 44.3661, "Asia/Baghdad", Method.EGYPT),
        City("sanaa", "صنعاء", 15.3694, 44.1910, "Asia/Aden", Method.MAKKAH), City("khartoum", "الخرطوم", 15.5007, 32.5599, "Africa/Khartoum", Method.EGYPT), City("tripoli", "طرابلس", 32.8872, 13.1913, "Africa/Tripoli", Method.EGYPT),
        City("tunis", "تونس", 36.8065, 10.1815, "Africa/Tunis", Method.KARACHI), City("algiers", "الجزائر", 36.7538, 3.0588, "Africa/Algiers", Method.MWL), City("casablanca", "الدار البيضاء", 33.5731, -7.5898, "Africa/Casablanca", Method.MOROCCO),
    )

    /** اللي المستخدم اختاره، وإلا أول مدينة في منطقته الزمنية، وإلا null ونطلب منه يختار */
    fun of(id: String, zone: ZoneId = ZoneId.systemDefault()): City? = all.firstOrNull { it.id == id } ?: all.firstOrNull { it.zone == (if (zone.id == "Egypt") "Africa/Cairo" else zone.id) }
}

/** مواعيد الأذان بالحساب الفلكي، من غير نت */
object Times {
    fun adhan(d: LocalDate, p: Prayer, c: City): LocalTime? {
        val jd = d.toEpochDay() + 2440587.5 - c.lon / 360
        // تقريبين متتاليين: ميل الشمس في لحظة الصلاة نفسها، مش في نص اليوم
        fun solve(angle: Double, dir: Int, first: Double): Double? {
            var t = first
            repeat(3) {
                val (dec, eq) = sun(jd + t / 24); val noon = 12 - eq
                val x = (-sin(rad(angle)) - sin(rad(dec)) * sin(rad(c.lat))) / (cos(rad(dec)) * cos(rad(c.lat)))
                if (x !in -1.0..1.0) return null
                t = noon + dir * deg(acos(x)) / 15
            }
            return t
        }
        val local = when (p) {
            Prayer.FAJR -> solve(c.method.fajr, -1, 5.0)
            Prayer.MAGHRIB -> solve(0.833, 1, 18.0)
            Prayer.ISHA -> if (c.method.isha < 0) solve(0.833, 1, 18.0)?.let { it - c.method.isha / 60 } else solve(c.method.isha, 1, 19.5)
            Prayer.ANY -> null
        } ?: return null
        val off = ZoneId.of(c.zone).rules.getOffset(d.atTime(12, 0)).totalSeconds / 3600.0
        val min = ((local - c.lon / 15 + off) * 60).roundToInt()
        return LocalTime.of(Math.floorMod(min / 60, 24), Math.floorMod(min, 60))
    }

    private fun rad(x: Double) = Math.toRadians(x)
    private fun deg(x: Double) = Math.toDegrees(x)

    /** ميل الشمس بالدرجات، ومعادلة الزمن بالساعات */
    private fun sun(jd: Double): Pair<Double, Double> {
        val n = jd - 2451545.0
        val g = rad((357.529 + 0.98560028 * n).mod(360.0)); val l0 = (280.459 + 0.98564736 * n).mod(360.0)
        val l = rad(l0 + 1.915 * sin(g) + 0.020 * sin(2 * g)); val e = rad(23.439 - 0.00000036 * n)
        val ra = (deg(atan2(cos(e) * sin(l), cos(l))) / 15).mod(24.0)
        var eq = l0 / 15 - ra; if (eq > 12) eq -= 24; if (eq < -12) eq += 24
        return deg(asin(sin(e) * sin(l))) to eq
    }

    fun text(t: LocalTime): String = "${ar(if (t.hour % 12 == 0) 12 else t.hour % 12)}:${ar(t.minute.toString().padStart(2, '0'))}"
    fun textFull(t: LocalTime): String = text(t) + if (t.hour < 12) " ص" else " م"
}

fun minutes(n: Int) = counted(n, "دقيقة", "دقيقتين", "دقايق", "دقيقة")

/**
 * سرعة القراءة: ثواني الصفحة، وثواني كل اللي غير القراءة في الركعتين (الفاتحة والركوع والسجود والتشهد).
 * known = المستخدم كتب عينة أو سجّل وقت صلاة؛ وإلا فالرقم تقدير عام.
 */
data class Pace(val page: Float, val fixed: Float, val known: Boolean, val samples: Int = 0) {
    fun minutes(pages: Float): Int = ceil((pages * page + fixed) / 60 - 0.01).toInt()
    /** أكبر طول يدخل في الوقت ده */
    fun pages(minutes: Int): Float = ((minutes * 60 - fixed) / page).coerceAtLeast(0f)

    companion object {
        /** العينة العامة من الإعدادات، ومعاها آخر الصلوات اللي اتسجّل وقتها */
        fun of(s: Settings, entries: List<Entry>, q: Quran): Pace {
            val fixed = s.fixedMin * 60f
            val timed = entries.filter { it.status == Status.DONE && it.minutes > 0 && it.complete }.sortedByDescending { it.date }.take(10).map { it.totalLength(q) to it.minutes * 60f }
            val all = (if (s.sampleMin > 0) listOf(s.samplePages to s.sampleMin * 60f) else emptyList()) + timed
            // الصلاة اللي وقتها أقل من الثابت غلط في التسجيل، فما تدخلش
            val ok = all.filter { (p, t) -> p > 0.1f && t > fixed + 20 * p }
            if (ok.isEmpty()) return Pace(DEFAULT_PAGE, fixed, false)
            return Pace(ok.map { it.second - fixed }.sum() / ok.map { it.first }.sum(), fixed, true, ok.size)
        }

        const val DEFAULT_PAGE = 150f
    }
}

/** الوقت المتاح لصلاة: من الإقامة للمعاد اللي الإمام عايز يخلص قبله */
data class Window(val adhan: LocalTime, val iqama: LocalTime, val until: LocalTime?) {
    /** null = من غير معاد. وممكن يبقى سالب لو الإقامة بعد المعاد. */
    val minutes: Int? get() = until?.let { ChronoUnit.MINUTES.between(iqama, it).toInt() }
}

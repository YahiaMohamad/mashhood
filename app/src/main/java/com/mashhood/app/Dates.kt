package com.mashhood.app

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.chrono.HijrahDate
import java.time.temporal.ChronoField

object Dates {
    private val months = listOf("يناير", "فبراير", "مارس", "أبريل", "مايو", "يونيو", "يوليو", "أغسطس", "سبتمبر", "أكتوبر", "نوفمبر", "ديسمبر")
    private val hijriMonths = listOf("محرم", "صفر", "ربيع الأول", "ربيع الآخر", "جمادى الأولى", "جمادى الآخرة", "رجب", "شعبان", "رمضان", "شوال", "ذو القعدة", "ذو الحجة")
    private val days = listOf("الاثنين", "الثلاثاء", "الأربعاء", "الخميس", "الجمعة", "السبت", "الأحد")

    fun weekday(d: java.time.DayOfWeek): String = days[d.value - 1]
    fun weekday(d: LocalDate): String = weekday(d.dayOfWeek)
    fun month(d: LocalDate): String = months[d.monthValue - 1]
    fun dayMonth(d: LocalDate): String = "${ar(d.dayOfMonth)} ${month(d)}"
    fun full(d: LocalDate): String = "${weekday(d)} ${dayMonth(d)}"

    /** أم القرى، مع تعديل يوم بالزيادة أو النقص حسب الرؤية */
    fun hijri(d: LocalDate, shift: Int, withYear: Boolean = false): String {
        val h = HijrahDate.from(d.plusDays(shift.toLong()))
        val base = "${ar(h.get(ChronoField.DAY_OF_MONTH))} ${hijriMonths[h.get(ChronoField.MONTH_OF_YEAR) - 1]}"
        return if (withYear) "$base ${ar(h.get(ChronoField.YEAR_OF_ERA))}" else base
    }

    fun isHijri(d: LocalDate, shift: Int, month: Int, day: Int): Boolean = HijrahDate.from(d.plusDays(shift.toLong())).let {
        it.get(ChronoField.MONTH_OF_YEAR) == month && it.get(ChronoField.DAY_OF_MONTH) == day
    }

    fun hijriMonthYear(d: LocalDate, shift: Int): String = HijrahDate.from(d.plusDays(shift.toLong())).let {
        "${hijriMonths[it.get(ChronoField.MONTH_OF_YEAR) - 1]} ${ar(it.get(ChronoField.YEAR_OF_ERA))}"
    }

    fun monthYear(d: LocalDate): String = "${month(d)} ${ar(d.year)}"

    /** تاريخ اللحظة دي: اليوم الهجري الجديد يبدأ من المغرب */
    fun hijriNow(now: LocalDateTime, shift: Int, zone: ZoneId = ZoneId.systemDefault()): String =
        if (now.toLocalTime() >= Sun.sunset(now.toLocalDate(), zone)) "ليلة ${hijri(now.toLocalDate().plusDays(1), shift, true)}"
        else hijri(now.toLocalDate(), shift, true)

    fun relative(d: LocalDate, today: LocalDate): String = when (d.toEpochDay() - today.toEpochDay()) {
        0L -> "النهارده"; -1L -> "إمبارح"; 1L -> "بكرة"; 2L -> "بعد بكرة"; else -> full(d)
    }

    fun ago(d: LocalDate, today: LocalDate): String = when (val n = (today.toEpochDay() - d.toEpochDay()).toInt()) {
        0 -> "النهارده"; 1 -> "إمبارح"; else -> "من " + counted(n, "يوم", "يومين", "أيام", "يوم")
    }
}

/** غروب تقريبي من المنطقة الزمنية، من غير ما نطلب مكان المستخدم. الفرق داخل البلد كام دقيقة. */
object Sun {
    private val places = mapOf(
        "Africa/Cairo" to (30.05 to 31.24), "Asia/Riyadh" to (24.7 to 46.7), "Asia/Kuwait" to (29.4 to 48.0), "Asia/Dubai" to (25.2 to 55.3),
        "Asia/Qatar" to (25.3 to 51.5), "Asia/Bahrain" to (26.2 to 50.6), "Asia/Muscat" to (23.6 to 58.4), "Asia/Amman" to (31.95 to 35.9),
        "Asia/Baghdad" to (33.3 to 44.4), "Asia/Damascus" to (33.5 to 36.3), "Asia/Beirut" to (33.9 to 35.5), "Asia/Gaza" to (31.5 to 34.5),
        "Asia/Hebron" to (31.8 to 35.2), "Asia/Aden" to (15.4 to 44.2), "Africa/Khartoum" to (15.6 to 32.5), "Africa/Tripoli" to (32.9 to 13.2),
        "Africa/Tunis" to (36.8 to 10.2), "Africa/Algiers" to (36.75 to 3.05), "Africa/Casablanca" to (33.6 to -7.6), "Europe/Istanbul" to (41.0 to 29.0),
    )

    fun sunset(d: LocalDate, zone: ZoneId): LocalTime {
        val offset = zone.rules.getOffset(d.atTime(12, 0)).totalSeconds / 3600.0
        val (lat, lon) = places[zone.id] ?: (30.0 to zone.rules.getStandardOffset(d.atTime(12, 0).atZone(zone).toInstant()).totalSeconds / 240.0)
        val g = 2 * Math.PI / 365 * (d.dayOfYear - 1 + 0.25)
        val eq = 229.18 * (0.000075 + 0.001868 * Math.cos(g) - 0.032077 * Math.sin(g) - 0.014615 * Math.cos(2 * g) - 0.040849 * Math.sin(2 * g))
        val dec = 0.006918 - 0.399912 * Math.cos(g) + 0.070257 * Math.sin(g) - 0.006758 * Math.cos(2 * g) + 0.000907 * Math.sin(2 * g) - 0.002697 * Math.cos(3 * g) + 0.00148 * Math.sin(3 * g)
        val la = Math.toRadians(lat)
        val h = Math.toDegrees(Math.acos(((Math.cos(Math.toRadians(90.833)) - Math.sin(la) * Math.sin(dec)) / (Math.cos(la) * Math.cos(dec))).coerceIn(-1.0, 1.0)))
        val min = (720 - 4 * (lon - h) - eq + offset * 60).toInt().coerceIn(0, 1439)
        return LocalTime.of(min / 60, min % 60)
    }
}

/** تخمين الصلاة من الوقت، والمستخدم يغيّرها بدوسة */
fun prayerNow(now: LocalDateTime = LocalDateTime.now(), zone: ZoneId = ZoneId.systemDefault()): Prayer {
    val m = now.hour * 60 + now.minute; val sunset = Sun.sunset(now.toLocalDate(), zone).let { it.hour * 60 + it.minute }
    return when { m < 120 -> Prayer.ISHA; m < sunset -> Prayer.FAJR; m < sunset + 75 -> Prayer.MAGHRIB; else -> Prayer.ISHA }
}

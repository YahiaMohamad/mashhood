package com.mashhood.app

import java.time.LocalDate
import java.time.chrono.HijrahDate
import java.time.temporal.ChronoField

object Dates {
    private val months = listOf("يناير", "فبراير", "مارس", "أبريل", "مايو", "يونيو", "يوليو", "أغسطس", "سبتمبر", "أكتوبر", "نوفمبر", "ديسمبر")
    private val hijriMonths = listOf("محرم", "صفر", "ربيع الأول", "ربيع الآخر", "جمادى الأولى", "جمادى الآخرة", "رجب", "شعبان", "رمضان", "شوال", "ذو القعدة", "ذو الحجة")
    private val days = listOf("الاثنين", "الثلاثاء", "الأربعاء", "الخميس", "الجمعة", "السبت", "الأحد")

    fun weekday(d: LocalDate): String = days[d.dayOfWeek.value - 1]
    fun month(d: LocalDate): String = months[d.monthValue - 1]
    fun dayMonth(d: LocalDate): String = "${ar(d.dayOfMonth)} ${month(d)}"
    fun full(d: LocalDate): String = "${weekday(d)} ${dayMonth(d)}"

    /** أم القرى، مع تعديل يوم بالزيادة أو النقص حسب الرؤية */
    fun hijri(d: LocalDate, shift: Int, withYear: Boolean = false): String {
        val h = HijrahDate.from(d.plusDays(shift.toLong()))
        val base = "${ar(h.get(ChronoField.DAY_OF_MONTH))} ${hijriMonths[h.get(ChronoField.MONTH_OF_YEAR) - 1]}"
        return if (withYear) "$base ${ar(h.get(ChronoField.YEAR_OF_ERA))}" else base
    }

    fun relative(d: LocalDate, today: LocalDate): String = when (d.toEpochDay() - today.toEpochDay()) {
        0L -> "النهارده"; -1L -> "إمبارح"; 1L -> "بكرة"; 2L -> "بعد بكرة"; else -> full(d)
    }

    fun ago(d: LocalDate, today: LocalDate): String = when (val n = (today.toEpochDay() - d.toEpochDay()).toInt()) {
        0 -> "النهارده"; 1 -> "إمبارح"; else -> "من " + counted(n, "يوم", "يومين", "أيام", "يوم")
    }
}

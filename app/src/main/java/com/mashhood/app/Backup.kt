package com.mashhood.app

import org.json.JSONArray
import org.json.JSONObject

/** صيغة واحدة للحفظ على Firestore ولملف التصدير */
object Codec {
    fun toMap(e: Entry): Map<String, Any> = buildMap {
        putAll(base(e))
        // الحقل يظهر بس لو المسجد مش الأساسي
        if (e.mosque.isNotEmpty()) put("mosque", e.mosque)
        if (e.minutes > 0) put("minutes", e.minutes)
    }

    private fun base(e: Entry): Map<String, Any> = mapOf(
        "prayer" to e.prayer.id, "status" to e.status.id, "date" to e.date,
        "surah" to e.surah, "from" to e.from, "to" to e.to, "stop" to e.stop, "r2From" to e.r2From, "short" to e.short,
        "note" to e.note.take(MAX_NOTE), "review" to e.review, "createdAt" to e.createdAt, "updatedAt" to e.updatedAt,
    )

    fun fromMap(id: String, m: Map<String, Any?>): Entry {
        fun i(k: String) = (m[k] as? Number)?.toInt() ?: 0
        fun l(k: String) = (m[k] as? Number)?.toLong() ?: 0L
        return Entry(
            id = id, prayer = Prayer.of(m["prayer"] as? String), status = Status.of(m["status"] as? String),
            date = (m["date"] as? String).orEmpty(), surah = i("surah").coerceIn(1, 114),
            from = i("from"), to = i("to"), stop = i("stop"), r2From = i("r2From"), short = i("short").coerceIn(0, 114), mosque = (m["mosque"] as? String).orEmpty(),
            note = (m["note"] as? String).orEmpty(), review = m["review"] == true, minutes = i("minutes").coerceIn(0, 240),
            createdAt = l("createdAt"), updatedAt = l("updatedAt"),
        )
    }

    // ---------- المساجد ----------
    private fun rangeMap(r: PageRange) = mapOf("min" to r.min.toDouble(), "max" to r.max.toDouble())
    private fun rangeOf(m: Any?, d: PageRange): PageRange {
        val x = m as? Map<*, *> ?: return d
        val lo = (x["min"] as? Number)?.toFloat() ?: d.min; val hi = (x["max"] as? Number)?.toFloat() ?: d.max
        return if (lo > 0f && hi >= lo && hi <= 20f) PageRange(lo, hi) else d
    }

    fun toMap(m: Mosque): Map<String, Any> = mapOf(
        "name" to m.name.take(60), "repeatDays" to m.repeatDays, "repeatAll" to m.repeatAll, "longFirst" to m.longFirst,
        "allowRepeat" to m.allowRepeat, "order" to m.order,
        "prefs" to m.prefs.entries.associate { (p, x) ->
            p.id to mapOf(
                "winter" to rangeMap(x.winter), "summer" to rangeMap(x.summer), "days" to x.days.map { it.value }.sorted(),
                "short" to x.short.id, "kinds" to x.kinds.map { it.id }, "iqama" to x.iqama, "until" to x.until,
            )
        },
    )

    fun mosque(id: String, m: Map<String, Any?>): Mosque {
        val all = m["prefs"] as? Map<*, *>
        return Mosque(
            id = id, name = (m["name"] as? String)?.takeIf(String::isNotBlank) ?: "المسجد",
            prefs = Mosque.defaults.mapValues { (p, d) ->
                val x = all?.get(p.id) as? Map<*, *> ?: return@mapValues d
                PrayerPrefs(
                    rangeOf(x["winter"], d.winter), rangeOf(x["summer"], d.summer),
                    (x["days"] as? List<*>)?.mapNotNull { n -> (n as? Number)?.toInt()?.takeIf { it in 1..7 }?.let(java.time.DayOfWeek::of) }?.toSet() ?: d.days,
                    ShortMode.entries.firstOrNull { it.id == x["short"] } ?: d.short,
                    (x["kinds"] as? List<*>)?.mapNotNull { k -> Kind.entries.firstOrNull { it.id == k } }?.toSet().orEmpty(),
                    ((x["iqama"] as? Number)?.toInt() ?: -1).coerceIn(-1, 180), ((x["until"] as? Number)?.toInt() ?: -1).coerceIn(-1, 1439),
                )
            },
            repeatDays = ((m["repeatDays"] as? Number)?.toInt() ?: 14).coerceIn(0, 90), repeatAll = m["repeatAll"] != false,
            longFirst = m["longFirst"] == true, allowRepeat = m["allowRepeat"] != false, order = (m["order"] as? Number)?.toLong() ?: 0L,
        )
    }

    fun toMap(s: Settings): Map<String, Any> = mapOf(
        "hijriShift" to s.hijriShift, "season" to s.season.id, "occasions" to s.occasions, "friday" to s.friday, "isra" to s.isra,
        "city" to s.city, "samplePages" to s.samplePages.toDouble(), "sampleMin" to s.sampleMin.toDouble(), "fixedMin" to s.fixedMin.toDouble(),
    )

    fun settings(m: Map<String, Any?>): Settings = Settings(
        hijriShift = ((m["hijriShift"] as? Number)?.toInt() ?: 0).coerceIn(-2, 2),
        season = SeasonMode.entries.firstOrNull { it.id == m["season"] } ?: SeasonMode.AUTO,
        occasions = m["occasions"] != false, friday = ((m["friday"] as? Number)?.toInt() ?: Settings.SAJDAH).coerceIn(0, 114), isra = m["isra"] == true,
        city = (m["city"] as? String).orEmpty(),
        samplePages = ((m["samplePages"] as? Number)?.toFloat() ?: 2f).coerceIn(0.25f, 40f), sampleMin = ((m["sampleMin"] as? Number)?.toFloat() ?: 0f).coerceIn(0f, 240f), fixedMin = ((m["fixedMin"] as? Number)?.toFloat() ?: 4f).coerceIn(1f, 30f),
    )

    // ---------- رمضان ----------
    fun toMap(p: RamadanPlan): Map<String, Any> = mapOf(
        "year" to p.year, "taraweeh" to p.taraweeh, "khatma" to p.khatma, "finish" to p.finish, "tahajjud" to p.tahajjud, "from" to p.from, "joined" to p.joined, "actual" to p.actual,
    )

    fun ramadan(m: Map<String, Any?>): RamadanPlan? {
        fun i(k: String, d: Int) = (m[k] as? Number)?.toInt() ?: d
        val y = i("year", 0); if (y !in 1440..1500) return null
        return RamadanPlan(
            y, i("taraweeh", 8).coerceIn(0, 40), m["khatma"] != false, i("finish", 0).let { if (it in 10..30) it else 0 }, i("tahajjud", 0).coerceIn(0, 40), i("from", 21).coerceIn(1, 30), m["joined"] == true,
            (m["actual"] as? Map<*, *>).orEmpty().mapNotNull { (k, v) -> (k as? String)?.let { a -> (v as? Number)?.toInt()?.takeIf { it in -1..6236 }?.let { a to it } } }.toMap(),
        )
    }

    fun export(entries: List<Entry>): String = JSONObject()
        .put("app", "mashhood").put("v", 1)
        .put("entries", JSONArray(entries.map { JSONObject(toMap(it)).put("id", it.id) }))
        .toString(1)

    /** يقرأ ملف التصدير ويرفض أي مقطع غير سليم. يرمي استثناء لو الملف ليس لمشهود. */
    fun import(text: String, q: Quran): List<Entry> {
        val o = JSONObject(text)
        require(o.optString("app") == "mashhood") { "not mashhood" }
        val a = o.getJSONArray("entries")
        return (0 until a.length()).mapNotNull { n ->
            val j = a.getJSONObject(n)
            val id = j.optString("id").filter { it.isLetterOrDigit() || it == '-' || it == '_' }.take(40)
            val e = fromMap(id.ifEmpty { Entry.newId() }, j.keys().asSequence().associateWith { j.get(it) })
            val dated = e.status == Status.DONE || e.status == Status.PLANNED
            e.takeIf { it.problem(q) == null && (it.day != null) == dated }
        }
    }

    const val MAX_NOTE = 500
}

package com.mashhood.app

import org.json.JSONArray
import org.json.JSONObject

/** صيغة واحدة للحفظ على Firestore ولملف التصدير */
object Codec {
    fun toMap(e: Entry): Map<String, Any> = mapOf(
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
            from = i("from"), to = i("to"), stop = i("stop"), r2From = i("r2From"), short = i("short").coerceIn(0, 114),
            note = (m["note"] as? String).orEmpty(), review = m["review"] == true,
            createdAt = l("createdAt"), updatedAt = l("updatedAt"),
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

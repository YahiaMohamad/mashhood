package com.mashhood.app

import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * بيانات اللي اختار «تخطّي»: ملف على الموبايل بنفس صيغة Firestore، فكل الشاشات تشتغل من غير حساب ومن غير نت.
 * لما يدخل بحساب بعدين، Cloud بينقلها عليه، والملف ما يتمسحش غير بعد ما السيرفر يأكد.
 */
class LocalStore(private val file: File, private val write: (() -> Unit) -> Unit = { block -> scope.launch { block() } }) {
    data class Data(
        val entries: Map<String, Entry> = emptyMap(), val settings: Settings? = null,
        val mosques: Map<String, Mosque> = emptyMap(), val plans: Map<String, RamadanPlan> = emptyMap(),
    ) {
        val empty: Boolean get() = entries.isEmpty() && settings == null && mosques.isEmpty() && plans.isEmpty()
        fun state() = CloudState(entries.values.toList(), fromCache = false, settings = settings ?: Settings(), mosques = mosques.values.toList(), plans = plans.values.toList(), guest = true)
    }

    var data: Data = load(); private set

    fun update(f: (Data) -> Data) {
        data = f(data); val d = data
        write { runCatching { save(d) }.onFailure { Log.e("Mashhood", "local save failed", it) } }
    }

    fun clear() { data = Data(); write { file.delete() } }

    @Synchronized private fun save(d: Data) {
        // آخر نسخة بس هي اللي تتكتب، وبملف مؤقت عشان لو الموبايل فصل في النص
        if (d !== data) return
        if (d.empty) { file.delete(); return }
        fun <T> obj(m: Map<String, T>, f: (T) -> Map<String, Any>) = JSONObject().apply { for ((k, v) in m) put(k, JSONObject(f(v))) }
        val o = JSONObject().put("v", 1).put("entries", obj(d.entries, Codec::toMap)).put("mosques", obj(d.mosques, Codec::toMap)).put("plans", obj(d.plans, Codec::toMap))
        d.settings?.let { o.put("settings", JSONObject(Codec.toMap(it))) }
        val tmp = File(file.path + ".tmp"); tmp.writeText(o.toString())
        if (!tmp.renameTo(file)) { file.delete(); check(tmp.renameTo(file)) }
    }

    private fun load(): Data {
        if (!file.exists()) return Data()
        return runCatching {
            val o = JSONObject(file.readText())
            fun all(k: String): Map<String, Map<String, Any?>> = o.optJSONObject(k)?.let { x -> x.keys().asSequence().associateWith { map(x.getJSONObject(it)) } }.orEmpty()
            Data(
                all("entries").mapValues { (id, m) -> Codec.fromMap(id, m) }, o.optJSONObject("settings")?.let { Codec.settings(map(it)) },
                all("mosques").mapValues { (id, m) -> Codec.mosque(id, m) }, all("plans").mapNotNull { (id, m) -> Codec.ramadan(m)?.let { id to it } }.toMap(),
            )
        }.getOrElse {
            // ملف تالف: نحتفظ بيه على جنب بدل ما نكتب فوقه
            Log.e("Mashhood", "local load failed", it); file.renameTo(File(file.path + ".bad")); Data()
        }
    }

    private fun map(o: JSONObject): Map<String, Any?> = o.keys().asSequence().associateWith { plain(o.get(it)) }
    private fun plain(v: Any?): Any? = when (v) { is JSONObject -> map(v); is JSONArray -> (0 until v.length()).map { plain(v.get(it)) }; JSONObject.NULL -> null; else -> v }

    companion object {
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))

        /** اللي يتنقل للحساب: كل مقطع مش موجود عليه؛ والإعدادات والمسجد الأساسي والخطة بس لو الحساب مفيهوش، عشان ما نكتبش فوق شغله */
        fun toUpload(d: Data, entryIds: Set<String>, hasSettings: Boolean, mosqueIds: Set<String>, planIds: Set<String>) = Data(
            d.entries.filterKeys { it !in entryIds }, d.settings.takeIf { !hasSettings }, d.mosques.filterKeys { it !in mosqueIds }, d.plans.filterKeys { it !in planIds },
        )
    }
}

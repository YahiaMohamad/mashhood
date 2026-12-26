package com.mashhood.app

import android.content.Context
import android.graphics.Typeface
import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.atomic.AtomicInteger

/** كلمة في المصحف: glyph رمزها في خط صفحتها (مصحف المدينة)، وtext نصها العثماني من نفس المصدر */
class Word(val surah: Int, val ayah: Int, val line: Int, val glyph: String, val text: String, val end: Boolean, val ayahStart: Boolean, /** ترتيبها في الآية من 1، زي مفتاح الكلمة في «تثبيت» */ val pos: Int)

class PageData(val page: Int, val words: List<Word>)

/** سطر من أسطر الصفحة الخمستاشر */
sealed interface Slot {
    class Header(val surah: Int) : Slot
    data object Basmala : Slot
    class Line(val words: List<Word>) : Slot
    data object Empty : Slot
}

/** توزيع المصحف محفوظ جوه التطبيق (assets/mushaf.txt)، ولا يُكتب منه شيء باليد: انظر tools/gen_mushaf.py */
class MushafText(private val lines: List<String>, private val q: Quran) {
    private val cache = arrayOfNulls<PageData>(PAGES + 1)

    init { require(lines.size >= PAGES) { "mushaf" } }

    fun page(p: Int): PageData = cache[p] ?: parse(p).also { cache[p] = it }

    private fun parse(p: Int): PageData {
        var line = 0; var s = 0; var a = 0; var fresh = false; var pos = 0
        val out = ArrayList<Word>(170)
        for (t in lines[p - 1].split('\t')) when {
            t.startsWith('#') -> line = t.drop(1).toInt()
            t.startsWith('@') -> { val (x, y) = t.drop(1).split(':'); s = x.toInt(); a = y.toInt(); fresh = q.page(s, a) == p; pos = if (fresh) 0 else before(p, s, a) }
            else -> { val w = t.split('|'); out += Word(s, a, line, w[0], w[1], w.size > 2, fresh, ++pos); fresh = false }
        }
        return PageData(p, out)
    }

    /** كلمات الآية اللي في الصفحات اللي قبل دي، للآية الممتدة */
    private fun before(p: Int, s: Int, a: Int): Int = if (p <= 1) 0 else page(p - 1).words.lastOrNull { it.surah == s && it.ayah == a }?.pos ?: 0

    /** الأسطر الخالية من الكلمات هي مواضع أسماء السور والبسملة */
    fun slots(p: Int): List<Slot> {
        val d = page(p); val total = if (p <= 2) 8 else 15
        val slots = MutableList<Slot>(total) { Slot.Empty }
        d.words.groupBy { it.line }.forEach { (n, ws) -> slots[n - 1] = Slot.Line(ws) }
        val last = slots.indexOfLast { it is Slot.Line }
        fun basmala(s: Int) = s != 1 && s != 9
        for (i in 0 until total) {
            if (slots[i] !is Slot.Empty) continue
            val next = (i + 1 until total).firstOrNull { slots[it] is Slot.Line }
            if (next != null) {
                val f = (slots[next] as Slot.Line).words.first()
                if (f.ayah == 1 && f.ayahStart) slots[i] = if (i == next - 1 && basmala(f.surah)) Slot.Basmala else Slot.Header(f.surah)
            } else if (d.words.last().let { q.surah(it.surah).count == it.ayah && it.end } && d.words.last().surah < 114) {
                // اسم السورة الجاية في آخر الصفحة
                val s = d.words.last().surah + 1
                slots[i] = if (i == last + 1 || !basmala(s)) Slot.Header(s) else Slot.Basmala
            }
        }
        return slots
    }

    /** كلمات الآية بالرسم العثماني من غير رقمها، حتى لو ممتدة لصفحة تانية */
    fun ayah(surah: Int, ayah: Int): List<String> {
        val out = ArrayList<String>(); var p = q.page(surah, ayah)
        while (p <= PAGES) {
            val w = page(p).words.filter { it.surah == surah && it.ayah == ayah }
            if (w.isEmpty()) break
            w.filter { !it.end }.mapTo(out) { it.text }
            if (w.any { it.end }) break
            p++
        }
        return out
    }

    val basmala: String by lazy { ayah(1, 1).joinToString(" ") }

    companion object { const val PAGES = 604 }
}

/** خطوط الصفحات من مجمع الملك فهد. بتنزل مرة واحدة وتفضل على الجهاز، زي «تثبيت». */
class PageFonts(context: Context) {
    private val dir = File(context.filesDir, "mushaf_v1").apply { mkdirs() }
    private val faces = LruCache<Int, Typeface>(16)
    private val locks = Array(8) { Mutex() }

    private fun file(p: Int) = File(dir, "p$p.ttf")
    fun has(p: Int) = file(p).length() > MIN
    fun count(): Int = (1..MushafText.PAGES).count(::has)

    /** null لو الصفحة لسه ما نزلتش ومفيش نت؛ ساعتها النص يظهر بخط حفص العادي */
    suspend fun face(p: Int): Typeface? = withContext(Dispatchers.IO) {
        faces.get(p) ?: runCatching { fetch(p); Typeface.createFromFile(file(p)) }.getOrNull()?.also { faces.put(p, it) }
    }

    private suspend fun fetch(p: Int) = locks[p % locks.size].withLock {
        if (has(p)) return@withLock
        var err: Exception? = null
        for (u in URLS) try {
            val b = bytes(u.replace("{P}", "$p"))
            // ملف خط فعلًا، مش صفحة خطأ
            if (b.size <= MIN || b[0].toInt() != 0 || b[1].toInt() != 1) throw IOException("not a font")
            val tmp = File(dir, "p$p.tmp"); tmp.writeBytes(b)
            if (!tmp.renameTo(file(p))) throw IOException("rename")
            return@withLock
        } catch (e: IOException) { err = e }
        throw err ?: IOException()
    }

    /** ينزّل الناقص بس، فلو وقف في النص يكمّل من مكانه */
    suspend fun downloadAll(onCount: (Int) -> Unit) = coroutineScope {
        val todo = (1..MushafText.PAGES).filterNot(::has); val done = AtomicInteger(MushafText.PAGES - todo.size); val next = AtomicInteger(0)
        onCount(done.get())
        (1..4).map {
            async(Dispatchers.IO) {
                while (true) {
                    val i = next.getAndIncrement(); if (i >= todo.size) break
                    ensureActive(); fetch(todo[i]); onCount(done.incrementAndGet())
                }
            }
        }.forEach { it.await() }
    }

    private fun bytes(url: String): ByteArray {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 12_000; c.readTimeout = 25_000; c.setRequestProperty("User-Agent", "Mashhood-Android")
        try { if (c.responseCode !in 200..299) throw IOException("HTTP ${c.responseCode}"); return c.inputStream.use { it.readBytes() } } finally { c.disconnect() }
    }

    private companion object {
        const val MIN = 5_000L
        val URLS = listOf(
            "https://verses.quran.foundation/fonts/quran/hafs/v1/ttf/p{P}.ttf",
            "https://static-cdn.tarteel.ai/qul/fonts/quran_fonts/v1/ttf/p{P}.ttf",
            "https://static.qurancdn.com/fonts/quran/hafs/v1/ttf/p{P}.ttf",
        )
    }
}

// ---------- تحديد المقطع بالدوس ----------
enum class Pick { FROM, TO, STOP, SECOND }

/** المقطع اللي بيتحدد في المصحف. isNew: مقطع جديد، وإلا تعديل لموجود. */
data class Selection(val entry: Entry, val pick: Pick, val isNew: Boolean)

/** دوسة على آية: البداية، بعدها النهاية، بعدها الوقفة. ودوسة برّه المقطع تمدّه، أو تبدأ من جديد في سورة تانية. */
fun tapAyah(sel: Selection?, surah: Int, ayah: Int): Selection {
    fun fresh() = Selection((sel?.entry ?: Entry(prayer = Prayer.ANY)).copy(surah = surah, from = ayah, to = 0, stop = 0, r2From = 0), Pick.TO, sel?.isNew ?: true)
    val e = sel?.entry ?: return fresh()
    if (e.surah != surah) return fresh()
    fun fix(x: Entry): Entry = if (x.stop < x.from || x.stop >= x.to) x.copy(stop = 0, r2From = 0) else if (x.r2From != 0 && x.r2From !in x.from..x.stop) x.copy(r2From = 0) else x
    return when (sel.pick) {
        Pick.FROM -> if (e.to == 0 || ayah > e.to) fresh() else sel.copy(entry = fix(e.copy(from = ayah)), pick = if (e.short > 0) Pick.TO else Pick.STOP)
        Pick.TO -> if (e.from == 0 || ayah < e.from) fresh() else sel.copy(entry = fix(e.copy(to = ayah)), pick = if (e.short > 0 || ayah == e.from) Pick.TO else Pick.STOP)
        Pick.STOP -> when {
            !e.complete -> fresh()
            ayah < e.from -> sel.copy(entry = fix(e.copy(from = ayah)))
            ayah >= e.to -> sel.copy(entry = fix(e.copy(to = ayah)))
            else -> sel.copy(entry = e.copy(stop = ayah, r2From = 0))
        }
        Pick.SECOND -> if (e.stop > 0 && ayah in e.from..e.stop + 1) sel.copy(entry = e.copy(r2From = if (ayah == e.stop + 1) 0 else ayah)) else sel
    }
}

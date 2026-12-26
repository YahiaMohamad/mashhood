package com.mashhood.app

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.core.content.res.ResourcesCompat

/** كلمة ومكانها على الشاشة. الصندوق بارتفاع السطر كله، عشان الدوس والتظليل. */
class Placed(val word: Word, val box: Rect, val x: Float, val baseline: Float)

class PageLayout(val words: List<Placed>, val lineH: Float, val top: Float, val textSize: Float, val glyphs: Boolean) {
    fun at(o: Offset): Word? = words.firstOrNull { it.box.contains(o) }?.word
        ?: words.filter { o.y in it.box.top..it.box.bottom }.minByOrNull { minOf(kotlin.math.abs(it.box.left - o.x), kotlin.math.abs(it.box.right - o.x)) }?.word

    /** مستطيل لكل سطر من مدى آيات */
    fun rects(surah: Int, range: IntRange): List<Rect> = words.filter { it.word.surah == surah && it.word.ayah in range }.groupBy { it.word.line }.values
        .map { l -> Rect(l.minOf { it.box.left }, l.first().box.top, l.maxOf { it.box.right }, l.first().box.bottom) }
}

/** حجم خط واحد للصفحة يخلي أطول سطر يملا العرض، والأسطر الكاملة تتفرد من الطرف للطرف زي المطبوع */
fun layoutPage(slots: List<Slot>, page: Int, face: Typeface, glyphs: Boolean, left: Float, width: Float, lineH: Float, top: Float): PageLayout {
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = face; textSize = 100f }
    fun str(w: Word) = if (glyphs) w.glyph else w.text
    val lines = slots.map { s -> (s as? Slot.Line)?.words?.map { it to paint.measureText(str(it)) } }
    val gap = if (glyphs) 6f else 26f
    val widths = lines.map { l -> l?.let { x -> x.sumOf { it.second.toDouble() }.toFloat() + gap * (x.size - 1) } ?: 0f }
    val longest = widths.max().coerceAtLeast(1f); val opening = page <= 2
    val fm = paint.fontMetrics
    val size = minOf(100f * width / longest, 100f * lineH * (if (glyphs) 1.30f else 1.05f) / (fm.descent - fm.ascent)) * if (opening) 0.86f else 1f
    val k = size / 100f; val out = ArrayList<Placed>()
    lines.forEachIndexed { i, l ->
        l ?: return@forEachIndexed
        val natural = widths[i] * k
        val spread = !opening && widths[i] > longest * 0.72f && l.size > 1
        val g = if (spread) gap * k + (width - natural) / (l.size - 1) else gap * k
        var x = left + if (spread) width else (width + natural) / 2
        val y0 = top + i * lineH; val base = y0 + lineH / 2 - (fm.ascent + fm.descent) * k / 2
        for ((w, wd) in l) { val ww = wd * k; out += Placed(w, Rect(x - ww - g / 2, y0, x + g / 2, y0 + lineH), x - ww, base); x -= ww + g }
    }
    return PageLayout(out, lineH, top, size, glyphs)
}

/** مقطع معلَّم على الهامش */
class Mark(val entry: Entry, val color: Color, val lane: Int, val faded: Boolean)

/** توزيع المقاطع على مسارات في الهامش عشان ما تركبش على بعض */
fun marksOf(entries: List<Entry>, color: (Entry) -> Color, q: Quran): List<Mark> {
    val lanes = ArrayList<ArrayList<Entry>>()
    return entries.filter { it.complete }.inMushafOrder(q).map { e ->
        fun hit(o: Entry) = q.page(o.surah, o.from) <= q.page(e.surah, e.to) && q.page(e.surah, e.from) <= q.page(o.surah, o.to) &&
            o.surah == e.surah && o.from <= e.to && e.from <= o.to
        var i = lanes.indexOfFirst { l -> l.none(::hit) }
        if (i < 0) { lanes += ArrayList<Entry>(); i = lanes.size - 1 }
        lanes[i] += e
        Mark(e, color(e), minOf(i, 2), e.status == Status.DONE)
    }
}

@Composable
fun MushafPageView(
    page: Int, mushaf: MushafText, q: Quran, face: Typeface?, marks: List<Mark>, sel: Selection?, selColor: Color, bounds: Boolean, mistakes: Mistakes, onMistake: (Word, List<Mistake>) -> Unit,
    onAyah: (Int, Int) -> Unit, onMark: (Entry) -> Unit, onBound: (surah: Int, from: Int, to: Int) -> Unit, modifier: Modifier,
) {
    val ctx = LocalContext.current; val den = LocalDensity.current
    val hafs = remember { ResourcesCompat.getFont(ctx, R.font.hafs)!! }
    val slots = remember(page) { mushaf.slots(page) }
    val ink = MaterialTheme.colorScheme.onSurface; val accent = MaterialTheme.colorScheme.primary; val soft = MaterialTheme.colorScheme.onSurfaceVariant
    BoxWithConstraints(modifier) {
        val side = with(den) { 30.dp.toPx() }; val w = constraints.maxWidth.toFloat(); val textW = w - 2 * side
        // نسبة صفحة المصحف؛ ولو الشاشة أقصر من الصفحة تتحرك لفوق وتحت بدل ما الخط يصغر
        val natural = textW * 0.108f; val lineH = maxOf(natural, minOf(natural * 1.16f, constraints.maxHeight / 15.4f))
        val h = lineH * 15.4f; val top = if (page <= 2) lineH * 3.2f else lineH * 0.2f
        val layout = remember(page, face, w, lineH) { layoutPage(slots, page, face ?: hafs, face != null, side, textW, lineH, top) }
        val shown = marks.filter { m -> layout.words.any { it.word.surah == m.entry.surah && it.word.ayah in m.entry.from..m.entry.to } }
        val ticks = remember(layout, bounds) {
            if (!bounds) emptyList() else layout.words.filter { it.word.ayahStart && (q.isRubStart(it.word.surah, it.word.ayah) || q.isRukuStart(it.word.surah, it.word.ayah)) }
        }
        val laneW = with(den) { 9.dp.toPx() }
        fun laneX(l: Int) = w - side + with(den) { 7.dp.toPx() } + l * laneW
        val wrong = remember(layout, mistakes) { layout.words.mapNotNull { w -> mistakes.at(w.word).takeIf { it.isNotEmpty() }?.let { w to it } } }
        val dark = LocalDark.current; val wrongNow by rememberUpdatedState(wrong); val tapWrong by rememberUpdatedState(onMistake); val picking by rememberUpdatedState(sel != null)
        val tapAyah by rememberUpdatedState(onAyah); val tapMark by rememberUpdatedState(onMark); val tapBound by rememberUpdatedState(onBound); val now by rememberUpdatedState(shown)
        // لوحة التحديد بتقصّر المساحة: لو أول المقطع استخبى تحتها، الصفحة تطلع لحده
        val scroll = rememberScrollState(); val view = constraints.maxHeight
        LaunchedEffect(layout, view, sel?.entry?.surah, sel?.entry?.from) {
            val e = sel?.entry ?: return@LaunchedEffect
            val b = layout.words.firstOrNull { it.word.surah == e.surah && it.word.ayah == e.from && it.word.ayahStart }?.box ?: return@LaunchedEffect
            if (b.bottom + lineH * 3 > scroll.value + view || b.top < scroll.value) scroll.animateScrollTo((b.top - lineH).toInt().coerceAtLeast(0))
        }
        Box(Modifier.fillMaxWidth().fillMaxHeight().verticalScroll(scroll)) {
            Canvas(
                Modifier.fillMaxWidth().height(with(den) { h.toDp() }).pointerInput(layout) {
                    detectTapGestures { o ->
                        if (o.x > w - side) {
                            // الهامش اليمين: أقواس المقاطع
                            now.mapNotNull { m -> layout.rects(m.entry.surah, m.entry.from..m.entry.to).takeIf { r -> r.any { o.y in it.top..it.bottom } }?.let { m } }
                                .minByOrNull { kotlin.math.abs(laneX(it.lane) - o.x) }?.let { tapMark(it.entry) }
                        } else if (o.x < side) {
                            // الهامش الشمال: حدود الأرباع والركوعات
                            ticks.firstOrNull { o.y in it.box.top - lineH / 2..it.box.bottom + lineH / 2 }?.word?.let { t ->
                                if (q.isRubStart(t.surah, t.ayah)) tapBound(t.surah, t.ayah, q.rubEnd(t.surah, t.ayah)) else tapBound(t.surah, t.ayah, q.rukuEnd(t.surah, t.ayah))
                            }
                        } else layout.at(o)?.let { x ->
                            // وإحنا بنحدد مقطع، الدوسة للتحديد؛ وغير كده الكلمة اللي عليها خطأ تفتح ملاحظتها
                            val m = if (picking) null else wrongNow.firstOrNull { it.first.word === x }
                            if (m != null) tapWrong(x, m.second) else tapAyah(x.surah, x.ayah)
                        }
                    }
                }.semantics { contentDescription = "صفحة ${ar(page)}" },
            ) {
                // 1) التظليل تحت النص
                sel?.entry?.let { e -> selection(e, layout, selColor) }
                for ((w, l) in wrong) {
                    val b = w.box; val y = b.top + b.height * 0.08f; val hh = b.height * 0.84f; val types = l.map { it.type }.distinct(); val bar = 3.dp.toPx()
                    drawRect(l.last().type.fill, Offset(b.left, y), Size(b.width, hh))
                    types.forEachIndexed { i, t -> drawRect(t.color, Offset(b.left + i * b.width / types.size, y + hh - bar), Size(b.width / types.size, bar)) }
                }
                // 2) النص
                drawText(layout, slots, page, face ?: hafs, hafs, mushaf, q, ink, accent, side, textW, lineH, top, if (dark) wrong.mapTo(HashSet()) { it.first } else emptySet())
                // 3) الأقواس والعلامات
                for (m in shown) if (m.entry.id != sel?.entry?.id) bracket(m, layout, laneX(m.lane))
                val small = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = ResourcesCompat.getFont(ctx, R.font.plex_medium); textSize = 9.5.dp.toPx(); textAlign = Paint.Align.CENTER }
                for (t in ticks) {
                    val rub = q.isRubStart(t.word.surah, t.word.ayah)
                    small.color = (if (rub) accent else soft).toArgb()
                    drawContext.canvas.nativeCanvas.drawText(if (rub) "ربع" else "ركوع", side / 2, t.box.center.y + 3.dp.toPx(), small)
                }
            }
            // طبقة لقارئ الشاشة: كل آية عنصر يتداس عليه، ومن غير ما تمنع اللمس
            for ((k, l) in remember(layout) { layout.words.groupBy { it.word.surah to it.word.ayah } }) {
                val r = l.first().box
                Box(
                    Modifier.align(androidx.compose.ui.AbsoluteAlignment.TopLeft).absoluteOffset { IntOffset(r.left.toInt(), r.top.toInt()) }.size(with(den) { r.width.toDp() }, with(den) { r.height.toDp() })
                        .semantics { contentDescription = "${q.surah(k.first).name} آية ${ar(k.second)}" + if (mistakes.inAyah(k.first, k.second)) "، عليها خطأ" else ""; onClick { tapAyah(k.first, k.second); true } },
                )
            }
        }
    }
}

private fun DrawScope.selection(e: Entry, l: PageLayout, c: Color) {
    val r = CornerRadius(5.dp.toPx())
    fun fill(range: IntRange, alpha: Float) { for (b in l.rects(e.surah, range)) drawRoundRect(c.copy(alpha = alpha), Offset(b.left, b.top + b.height * 0.06f), Size(b.width, b.height * 0.88f), r) }
    val to = if (e.to > 0) e.to else e.from
    if (e.stop > 0) {
        fill(e.from..e.stop, 0.24f); fill(e.stop + 1..to, 0.10f)
        // الآيات اللي هتتعاد: خط تحتها
        if (e.repeated > 0) for (b in l.rects(e.surah, e.secondStart..e.stop)) drawLine(c, Offset(b.left, b.bottom - 3.dp.toPx()), Offset(b.right, b.bottom - 3.dp.toPx()), 2.5.dp.toPx())
        stopSign(e, l, c)
    } else fill(e.from..to, 0.18f)
    edges(e, l, c, 3.dp.toPx())
}

/** شرطة مايلة عند أول المقطع، وعكسها عند آخره، كأنهم حاضنينه */
private fun DrawScope.edges(e: Entry, l: PageLayout, c: Color, w: Float) {
    val a = l.words.firstOrNull { it.word.surah == e.surah && it.word.ayah == e.from && it.word.ayahStart }
    val z = l.words.firstOrNull { it.word.surah == e.surah && it.word.ayah == e.to && it.word.end }
    val lean = 3.5.dp.toPx()
    a?.box?.let { b -> val x = b.right + 1.dp.toPx(); drawLine(c, Offset(x - lean, b.top + b.height * 0.04f), Offset(x + lean, b.bottom - b.height * 0.04f), w, StrokeCap.Round) }
    z?.box?.let { b -> val x = b.left - 1.dp.toPx(); drawLine(c, Offset(x + lean, b.top + b.height * 0.04f), Offset(x - lean, b.bottom - b.height * 0.04f), w, StrokeCap.Round) }
}

/** علامة الركوع: مثلث صغير تحت آخر آية في الركعة الأولى */
private fun DrawScope.stopSign(e: Entry, l: PageLayout, c: Color) {
    val z = l.words.firstOrNull { it.word.surah == e.surah && it.word.ayah == e.stop && it.word.end }?.box ?: return
    val s = 5.dp.toPx(); val x = z.center.x; val y = z.bottom - 1.dp.toPx()
    drawPath(androidx.compose.ui.graphics.Path().apply { moveTo(x, y - s * 1.3f); lineTo(x - s, y); lineTo(x + s, y); close() }, c)
}

private fun DrawScope.bracket(m: Mark, l: PageLayout, x: Float) {
    val e = m.entry; val rs = l.rects(e.surah, e.from..e.to).ifEmpty { return }
    val c = m.color.copy(alpha = if (m.faded) 0.45f else 1f)
    val y0 = rs.minOf { it.top } + 4.dp.toPx(); val y1 = rs.maxOf { it.bottom } - 4.dp.toPx(); val t = 5.dp.toPx(); val w = 2.dp.toPx()
    val here = l.words.filter { it.word.surah == e.surah }
    val starts = here.any { it.word.ayah == e.from && it.word.ayahStart }; val ends = here.any { it.word.ayah == e.to && it.word.end }
    drawLine(c, Offset(x, y0 + if (starts) t else 0f), Offset(x, y1 - if (ends) t else 0f), w, StrokeCap.Round)
    // الطرف المايل ناحية النص يظهر بس لو المقطع بيبدأ أو بيخلص في الصفحة دي
    if (starts) drawLine(c, Offset(x, y0 + t), Offset(x - t, y0), w, StrokeCap.Round)
    if (ends) drawLine(c, Offset(x, y1 - t), Offset(x - t, y1), w, StrokeCap.Round)
    edges(e, l, c, 2.dp.toPx())
    if (e.stop > 0) stopSign(e, l, c)
}

private fun DrawScope.drawText(
    l: PageLayout, slots: List<Slot>, page: Int, face: Typeface, hafs: Typeface, mushaf: MushafText, q: Quran, ink: Color, accent: Color,
    left: Float, width: Float, lineH: Float, top: Float,
    /** كلمات على خلفية فاتحة في الوضع الغامق: حبرها غامق */ onLight: Set<Placed>,
) {
    val cv = drawContext.canvas.nativeCanvas
    val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply { typeface = face; textSize = l.textSize; color = ink.toArgb() }
    for (w in l.words) { p.color = (if (w in onLight) Color(0xFF1A1A1A) else ink).toArgb(); cv.drawText(if (l.glyphs) w.word.glyph else w.word.text, w.x, w.baseline, p) }
    val hp = Paint(p).apply { typeface = hafs; textAlign = Paint.Align.CENTER }
    slots.forEachIndexed { i, s ->
        val y = top + i * lineH; val cx = left + width / 2
        fun line(t: String, size: Float, c: Color) { hp.textSize = size; hp.color = c.toArgb(); val f = hp.fontMetrics; cv.drawText(t, cx, y + lineH / 2 - (f.ascent + f.descent) / 2, hp) }
        when (s) {
            is Slot.Header -> {
                val b = Rect(left, y + lineH * 0.1f, left + width, y + lineH * 0.9f); val r = CornerRadius(6.dp.toPx())
                drawRoundRect(accent.copy(alpha = 0.08f), b.topLeft, b.size, r); drawRoundRect(accent.copy(alpha = 0.5f), b.topLeft, b.size, r, style = Stroke(1.dp.toPx()))
                line("سورة ${q.surah(s.surah).name}", lineH * 0.52f, accent)
            }
            Slot.Basmala -> line(mushaf.basmala, lineH * 0.55f, ink)
            else -> Unit
        }
    }
}

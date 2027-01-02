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

/** لون الركعة التانية: رملي، عشان يتفرّق عن لون أي صلاة */
val SecondFill = Color(0xFFD9BC63)
private val SecondInk = Color(0xFF8A6D12)

/** الآيات اللي المقطع بيغطيها في كل سورة: سورته، ولو التانية سورة قصيرة فهي كمان */
fun Entry.ranges(q: Quran): List<Pair<Int, IntRange>> = listOfNotNull(surah to from..to, if (short > 0) short to 1..q.surah(short).count else null)

fun Entry.onPage(page: PageData, q: Quran): Boolean = complete && ranges(q).any { (s, r) -> page.words.any { it.surah == s && it.ayah in r } }

@Composable
fun MushafPageView(
    page: Int, mushaf: MushafText, q: Quran, face: Typeface?, sel: Selection?, selColor: Color, focus: Entry?, focusColor: Color, reveal: Entry?, bounds: Boolean, mistakes: Mistakes, onMistake: (Word, List<Mistake>) -> Unit,
    onAyah: (Int, Int) -> Unit, onBound: (surah: Int, from: Int, to: Int) -> Unit, modifier: Modifier,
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
        val ticks = remember(layout, bounds) {
            if (!bounds) emptyList() else layout.words.filter { it.word.ayahStart && (q.isRubStart(it.word.surah, it.word.ayah) || q.isRukuStart(it.word.surah, it.word.ayah)) }
        }
        val wrong = remember(layout, mistakes) { layout.words.mapNotNull { w -> mistakes.at(w.word).takeIf { it.isNotEmpty() }?.let { w to it } } }
        val dark = LocalDark.current; val wrongNow by rememberUpdatedState(wrong); val tapWrong by rememberUpdatedState(onMistake); val picking by rememberUpdatedState(sel != null)
        val tapAyah by rememberUpdatedState(onAyah); val tapBound by rememberUpdatedState(onBound)
        // الصفحة ما تتحركش من نفسها أبدًا وانت بتدوس. المرة الوحيدة: مقطع اتفتح من بره، والشاشة أقصر من الصفحة
        val scroll = rememberScrollState(); val view = constraints.maxHeight
        LaunchedEffect(layout, reveal?.id) {
            val e = reveal ?: return@LaunchedEffect
            val b = layout.words.firstOrNull { it.word.surah == e.surah && it.word.ayah == e.from && it.word.ayahStart }?.box ?: return@LaunchedEffect
            if (b.bottom > view) scroll.scrollTo((b.top - lineH).toInt().coerceAtLeast(0))
        }
        Box(Modifier.fillMaxWidth().fillMaxHeight().verticalScroll(scroll)) {
            Canvas(
                Modifier.fillMaxWidth().height(with(den) { h.toDp() }).pointerInput(layout) {
                    detectTapGestures { o ->
                        if (o.x < side) {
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
                sel?.entry?.let { e -> selection(e, layout, selColor) } ?: focus?.let { passage(it, layout, q, focusColor) }
                for ((w, l) in wrong) {
                    val b = w.box; val y = b.top + b.height * 0.08f; val hh = b.height * 0.84f; val types = l.map { it.type }.distinct(); val bar = 3.dp.toPx()
                    drawRect(l.last().type.fill, Offset(b.left, y), Size(b.width, hh))
                    types.forEachIndexed { i, t -> drawRect(t.color, Offset(b.left + i * b.width / types.size, y + hh - bar), Size(b.width / types.size, bar)) }
                }
                // 2) النص
                drawText(layout, slots, page, face ?: hafs, hafs, mushaf, q, ink, accent, side, textW, lineH, top, if (dark) wrong.mapTo(HashSet()) { it.first } else emptySet())
                // 3) الأقواس والعلامات
                val pinFace = ResourcesCompat.getFont(ctx, R.font.plex_bold)
                sel?.entry?.let { pins(it, layout, q, selColor, selColor, pinFace) } ?: focus?.let { pins(it, layout, q, focusColor, SecondInk, pinFace) }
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

private fun DrawScope.fill(l: PageLayout, surah: Int, range: IntRange, c: Color) {
    for (b in l.rects(surah, range)) drawRoundRect(c, Offset(b.left, b.top + b.height * 0.06f), Size(b.width, b.height * 0.88f), CornerRadius(5.dp.toPx()))
}

private fun DrawScope.repeatedLine(e: Entry, l: PageLayout, c: Color) {
    if (e.repeated > 0) for (b in l.rects(e.surah, e.secondStart..e.stop)) drawLine(c, Offset(b.left, b.bottom - 3.dp.toPx()), Offset(b.right, b.bottom - 3.dp.toPx()), 2.5.dp.toPx())
}

/** اللي بيتحدد دلوقتي: لون واحد، والركعة التانية أفتح */
private fun DrawScope.selection(e: Entry, l: PageLayout, c: Color) {
    val to = if (e.to > 0) e.to else e.from
    if (e.stop > 0) {
        fill(l, e.surah, e.from..e.stop, c.copy(alpha = 0.24f)); fill(l, e.surah, e.stop + 1..to, c.copy(alpha = 0.10f))
        repeatedLine(e, l, c)
    } else fill(l, e.surah, e.from..to, c.copy(alpha = 0.18f))
}

/** المقطع المختار من الشريط: الأولى بلون صلاته، والتانية رملي */
private fun DrawScope.passage(e: Entry, l: PageLayout, q: Quran, c: Color) {
    val first = c.copy(alpha = 0.2f); val second = SecondFill.copy(alpha = 0.4f)
    when {
        e.short > 0 -> { fill(l, e.surah, e.from..e.to, first); fill(l, e.short, 1..q.surah(e.short).count, second) }
        e.stop > 0 -> { fill(l, e.surah, e.from..e.stop, first); fill(l, e.surah, e.stop + 1..e.to, second); repeatedLine(e, l, c) }
        else -> fill(l, e.surah, e.from..e.to, first)
    }
}

/** «بداية» و«ركوع» و«نهاية» مكتوبين على الآية نفسها */
private fun DrawScope.pins(e: Entry, l: PageLayout, q: Quran, c: Color, secondInk: Color, face: Typeface?) {
    val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = face; textSize = 9.5.dp.toPx(); textAlign = Paint.Align.CENTER; color = android.graphics.Color.WHITE }
    val back = Paint(Paint.ANTI_ALIAS_FLAG)
    fun word(s: Int, a: Int, start: Boolean) = l.words.firstOrNull { it.word.surah == s && it.word.ayah == a && if (start) it.word.ayahStart else it.word.end }?.box
    fun pin(b: Rect?, start: Boolean, label: String, color: Color) {
        b ?: return
        val x = if (start) b.right else b.left; val y = if (start) b.top + 2.dp.toPx() else b.bottom - 2.dp.toPx()
        drawLine(color, Offset(x, b.top + 2.dp.toPx()), Offset(x, b.bottom - 2.dp.toPx()), 3.dp.toPx(), StrokeCap.Round)
        drawCircle(color, 4.5.dp.toPx(), Offset(x, y))
        val half = text.measureText(label) / 2 + 5.dp.toPx(); val h = 7.5.dp.toPx()
        val cx = (x + (if (start) -(half + 5.dp.toPx()) else half + 5.dp.toPx())).coerceIn(half, size.width - half)
        val cy = y.coerceAtLeast(h)
        back.color = color.toArgb()
        drawContext.canvas.nativeCanvas.drawRoundRect(cx - half, cy - h, cx + half, cy + h, h, h, back)
        drawContext.canvas.nativeCanvas.drawText(label, cx, cy - (text.fontMetrics.ascent + text.fontMetrics.descent) / 2, text)
    }
    pin(word(e.surah, e.from, true), true, "بداية", c)
    val two = e.short > 0 || e.stop > 0 && (e.stop < e.to || e.repeated > 0)
    val stopHere = two && e.short == 0 && word(e.surah, e.stop, false) != null
    if (stopHere) pin(word(e.surah, e.stop, false), false, "ركوع", c)
    // «ركعة ٢» لما الركوع مش باين في الصفحة، أو التانية بتعيد آيات أو سورة تانية
    if (e.short > 0) pin(word(e.short, 1, true), true, "ركعة ٢", secondInk)
    else if (two && (e.repeated > 0 || !stopHere)) pin(word(e.surah, e.secondStart, true), true, "ركعة ٢", secondInk)
    if (e.short > 0) pin(word(e.short, q.surah(e.short).count, false), false, "نهاية", secondInk)
    else if (e.to > 0) pin(word(e.surah, e.to, false), false, if (e.stop == e.to && e.repeated == 0) "ركوع" else "نهاية", c)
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

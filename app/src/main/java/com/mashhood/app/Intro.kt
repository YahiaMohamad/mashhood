package com.mashhood.app

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import java.time.LocalDate

private class Page(val title: String, val text: String, val points: List<String>, val preview: @Composable (Demo) -> Unit)

/** بيانات تجريبية ثابتة؛ المعاينات هي مكونات التطبيق نفسها، فتتغير معه */
private class Demo(val q: Quran) {
    val today: LocalDate = LocalDate.of(2026, 12, 24)
    private fun e(id: String, p: Prayer, s: Status, d: String, surah: Int, a: Int, b: Int, stop: Int = 0, r2: Int = 0, short: Int = 0) =
        Entry(id, p, s, d, surah, a, b, stop, r2, short, createdAt = id.hashCode().toLong(), updatedAt = 0)
    val list = listOf(
        e("1", Prayer.FAJR, Status.DONE, "2026-12-24", 71, 1, 28, 20), e("2", Prayer.MAGHRIB, Status.PLANNED, "2026-12-24", 17, 18, 24, 22),
        e("3", Prayer.FAJR, Status.DONE, "2026-12-23", 14, 35, 52, 43), e("4", Prayer.MAGHRIB, Status.DONE, "2026-12-22", 6, 41, 49, short = 102),
        e("5", Prayer.FAJR, Status.BACKLOG, "", 28, 76, 88, 82), e("6", Prayer.MAGHRIB, Status.BACKLOG, "", 70, 19, 44, 35),
    )
    val qiyamah = e("7", Prayer.FAJR, Status.PLANNED, "2026-12-25", 75, 1, 40, 25, 22)
    val ui = UiState(account = Account("", "", ""), cloud = CloudState(list, fromCache = false), now = today.atTime(10, 0))
    val planner = Planner(q, list, emptyList(), Settings())
}

private val pages = listOf(
    Page("مشهود", "رفيق الإمام في اختيار الآيات: تخطط هتصلي بإيه، وتعرف صليت بإيه.", emptyList()) {
        Image(painterResource(R.drawable.ic_logo), null, Modifier.size(150.dp, 171.dp))
    },
    Page("سجّل اللي صليت بيه", "سجل لكل صلاة لوحدها، بالهجري والميلادي.", listOf("تسجيل في ثواني", "تعرف آخر مرة قريت من كل سورة", "تنبيه لو الآيات قريتها قريب")) { d ->
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for (e in d.list.filter { it.id == "1" || it.id == "4" }) Framed {
                Text("${e.prayer.label}، ${Dates.full(e.day!!)}", color = e.prayer.color(), style = MaterialTheme.typography.labelMedium)
                EntryBody(e, d.q, tags = false)
            }
        }
    },
    Page("اعرف هتقف فين", "التطبيق بيحسب الطول، ويقترح مكان الركوع من الأرباع والركوعات.", listOf("الركعة الأولى أطول من التانية", "إعادة آيات في التانية لو السياق محتاج", "أو سورة قصيرة في التانية")) { d ->
        Framed {
            EntryBody(d.qiyamah, d.q)
            Spacer(Modifier.height(10.dp))
            for ((t, a, b) in listOf(Triple("الركعة الأولى", 1, 25), Triple("الركعة التانية", 22, 40))) {
                val len = d.q.length(75, a, b) / d.q.length(75, 1, 25)
                Text("$t: من ${ar(a)} لـ ${ar(b)}", Modifier.padding(top = 6.dp), style = MaterialTheme.typography.labelMedium)
                Box(Modifier.fillMaxWidth(len.coerceIn(0.1f, 1f)).height(10.dp).background(Prayer.FAJR.color().copy(alpha = if (a == 1) 1f else 0.55f), CircleShape))
            }
        }
    },
    Page("سكّن أيامك في الكالندر", "حط اللي ناوي تصلي بيه في قايمة الانتظار، ووزّعه على الأيام.", listOf("اسحب المقطع على الخانة", "يرشّح لك الأنسب لكل صلاة", "اقتراح لفجر الجمعة، ويتقفل من الإعدادات")) { d ->
        Column(Modifier.shadow(6.dp, MaterialTheme.shapes.medium)) { DayPreview(d.today, d.ui, d.q, d.planner) }
    },
    Page("على مقاس مسجدك", "كل مسجد له إعداداته، وكل صلاة لها طولها.", listOf("طول للشتا وطول للصيف", "الأيام اللي بتأم فيها", "أكتر من مسجد لو بتتنقل")) { d ->
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for (p in Prayer.daily) Framed {
                val r = d.planner.main.of(p).winter
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(p.label, Modifier.weight(1f), color = p.color(), style = MaterialTheme.typography.titleMedium)
                    Text("${pagesText(r.min)} لـ ${pagesText(r.max)}", style = MaterialTheme.typography.labelMedium)
                }
                Box(Modifier.padding(top = 6.dp).fillMaxWidth().height(8.dp).background(MaterialTheme.colorScheme.surfaceVariant, CircleShape)) {
                    Row { Spacer(Modifier.fillMaxWidth(r.min / 3f)); Box(Modifier.fillMaxWidth((r.max - r.min) / (3f - r.min)).height(8.dp).background(p.color(), CircleShape)) }
                }
            }
        }
    },
)

@Composable
private fun Framed(content: @Composable ColumnScope.() -> Unit) = Column(
    Modifier.fillMaxWidth().shadow(4.dp, MaterialTheme.shapes.medium).background(MaterialTheme.colorScheme.surfaceContainer).padding(12.dp), content = content,
)

/** محراب اللوجو كخلفية للمعاينة */
@Composable
private fun Mihrab(modifier: Modifier, content: @Composable BoxScope.() -> Unit) {
    val c = MaterialTheme.colorScheme.primary
    Box(modifier, Alignment.Center) {
        Canvas(Modifier.matchParentSize()) {
            val w = size.width; val h = size.height; val y = h * 0.36f
            val p = Path().apply {
                moveTo(2f, h); lineTo(2f, y)
                cubicTo(2f, h * 0.17f, w * 0.27f, h * 0.10f, w / 2, 2f); cubicTo(w * 0.73f, h * 0.10f, w - 2f, h * 0.17f, w - 2f, y)
                lineTo(w - 2f, h); close()
            }
            drawPath(p, c.copy(alpha = 0.10f)); drawPath(p, c.copy(alpha = 0.35f), style = Stroke(1.5.dp.toPx()))
        }
        content()
    }
}

@Composable
fun IntroScreen(q: Quran, signedIn: Boolean, onDone: () -> Unit, startPage: Int = 0, mushaf: MushafText? = null) {
    LaunchedEffect(Unit) { Insider.screen("onboarding") }
    val demo = remember { Demo(q) }
    val pager = rememberPagerState(startPage) { pages.size }
    val scope = rememberCoroutineScope()
    val last = pager.currentPage == pages.size - 1
    fun go(n: Int) { scope.launch { pager.animateScrollToPage(n) } }
    BackHandler(pager.currentPage > 0 || signedIn) { if (pager.currentPage > 0) go(pager.currentPage - 1) else onDone() }
    Column(Modifier.fillMaxSize().safeDrawingPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.fillMaxWidth().height(48.dp).padding(horizontal = 12.dp), Arrangement.End) {
            if (!last) TextButton(onDone) { Text("تخطّي") }
        }
        HorizontalPager(pager, Modifier.weight(1f)) { n ->
            val p = pages[n]
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 28.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
            ) {
                Mihrab(Modifier.widthIn(max = 380.dp).fillMaxWidth().height(330.dp)) {
                    // معاينة للفرجة بس: لا لمس ولا قراءة شاشة
                    Box(
                        Modifier.fillMaxWidth().padding(start = 18.dp, end = 18.dp, top = if (n == 0) 24.dp else 78.dp, bottom = 12.dp).clearAndSetSemantics {}
                            .pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent(PointerEventPass.Final) } },
                        Alignment.Center,
                    ) { p.preview(demo) }
                }
                Spacer(Modifier.height(22.dp))
                Text(p.title, style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
                if (n == 0) NameAyah(mushaf, Modifier.padding(top = 6.dp, bottom = 10.dp))
                Text(p.text, Modifier.padding(top = 6.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
                if (p.points.isNotEmpty()) Column(Modifier.padding(top = 14.dp).widthIn(max = 380.dp).fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
                    for (t in p.points) Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.CheckCircle, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary); Spacer(Modifier.width(10.dp))
                        Text(t, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 18.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { if (pager.currentPage > 0) OutlinedButton({ go(pager.currentPage - 1) }) { Text("السابق") } }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (i in pages.indices) {
                    val on = i == pager.currentPage; val w by animateDpAsState(if (on) 22.dp else 7.dp, label = "dot")
                    Box(Modifier.size(w, 7.dp).background(if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, CircleShape))
                }
            }
            Box(Modifier.weight(1f), Alignment.CenterEnd) { Button({ if (last) onDone() else go(pager.currentPage + 1) }) { Text(if (last) (if (signedIn) "تمام" else "ابدأ") else "التالي") } }
        }
    }
}

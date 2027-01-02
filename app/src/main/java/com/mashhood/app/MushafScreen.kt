package com.mashhood.app

import android.graphics.Typeface
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** اللي الشاشات محتاجاه من المصحف. face يرجع null لو خط الصفحة مش متاح دلوقتي. */
class MushafSource(val text: MushafText, val face: suspend (Int) -> Typeface?)

/** حالة المصحف بتفضل وانت بتتنقل بين التابات */
class MushafState(page: Int) {
    var page by mutableIntStateOf(page)
    /** انتقال مطلوب لصفحة */
    var jump by mutableStateOf<Int?>(null)
    var sel by mutableStateOf<Selection?>(null)
    /** مقطع مفتوح للقراية بس: متعلّم في الصفحة، والدوس على الآيات مايغيّرش حاجة */
    var view by mutableStateOf<Entry?>(null)
    /** يرجّع للشاشة اللي المقطع اتفتح منها */
    var back: () -> Unit = {}
    /** المقطع المختار من الشريط اللي تحت المصحف */
    var focus by mutableStateOf<String?>(null)
    /** ارتفاع شريط التابات، عشان التحديد ياخد مكانه بالمظبوط والصفحة ما تتحركش */
    var bar by mutableIntStateOf(0)
    val picking: Boolean get() = sel != null || view != null
    /** مقطع ناقص تحديد يتفتح للتحديد على طول */
    fun read(e: Entry, q: Quran, from: () -> Unit) {
        if (!e.complete) { open(e, q); return }
        sel = null; view = e; back = from
        jump = q.page(e.surah, e.startAyah(q))
    }
    fun close() { view = null; back() }
    fun open(e: Entry, q: Quran) {
        view = null
        sel = Selection(e, when { e.from == 0 -> Pick.FROM; e.to == 0 -> Pick.TO; e.short > 0 -> Pick.TO; else -> Pick.STOP }, false)
        jump = q.page(e.surah, e.startAyah(q))
    }
}

private enum class Show(val label: String) { BACKLOG("قايمة الانتظار"), PLANNED("المتسكّن"), DONE("اتصلى"), SAVED("المفضلة"), BOUNDS("الأرباع والركوعات"), MISTAKES("أخطائي من تثبيت") }

@Composable
fun MushafScreen(
    ui: UiState, q: Quran, src: MushafSource?, st: MushafState, planner: Planner, actions: Actions,
    onContinue: (Entry, Boolean) -> Unit, onEntry: (Entry) -> Unit, modifier: Modifier, onSettings: () -> Unit = {}, onPray: (Entry) -> Unit = {},
) {
    if (src == null) { Column(modifier) { AppBar(onSettings = onSettings) { BarTitle("المصحف") }; Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() } }; return }
    val pager = rememberPagerState(st.page - 1) { MushafText.PAGES }
    var noted by remember { mutableStateOf<Pair<Word, List<Mistake>>?>(null) }
    var index by remember { mutableStateOf(false) }; var menu by remember { mutableStateOf(false) }
    var hidden by rememberSaveable { mutableStateOf(listOf<String>()) }
    fun on(s: Show) = s.name !in hidden
    LaunchedEffect(pager.currentPage) { st.page = pager.currentPage + 1; actions.setPage(st.page) }
    LaunchedEffect(st.jump) { st.jump?.let { pager.scrollToPage(it - 1); st.jump = null } }

    // النسخة الأحدث من المقطع، عشان لو اتعدّل يبان
    val viewing = if (st.sel == null) st.view?.let { v -> ui.entries.firstOrNull { it.id == v.id } ?: v } else null
    if (viewing != null) androidx.activity.compose.BackHandler { st.close() }
    if (st.sel != null) androidx.activity.compose.BackHandler { st.sel = null }
    val data = remember(st.page) { src.text.page(st.page) }
    val first = data.words.first()
    // المقاطع اللي ينفع تبان، بالأقرب ليك الأول
    val passages = remember(ui.entries, hidden, ui.today) {
        ui.entries.filter { it.complete && on(when (it.status) { Status.BACKLOG -> Show.BACKLOG; Status.PLANNED -> Show.PLANNED; Status.DONE -> Show.DONE; Status.SAVED -> Show.SAVED }) }
            .sortedWith(compareBy<Entry> { nearness(it, ui.today) }.thenBy { it.day?.let { d -> kotlin.math.abs(d.toEpochDay() - ui.today.toEpochDay()) } ?: 0 }.thenBy { it.prayer.ordinal })
    }
    fun here(p: PageData) = passages.filter { it.onPage(p, q) }
    fun focused(p: PageData) = here(p).let { l -> l.firstOrNull { it.id == st.focus } ?: l.firstOrNull() }
    // المقطع اللي كنت باصص عليه يفضل مختار وانت بتقلّب، طول ما هو في الصفحة
    LaunchedEffect(data, passages) { focused(data)?.let { st.focus = it.id } }

    Column(modifier) {
        val r = q.rub(first.surah, first.ayah) - 1
        if (viewing != null) PickBar(viewing.title(q), listOfNotNull(viewing.prayer.label, viewing.day?.let { Dates.relative(it, ui.today) }, "صفحة ${ar(st.page)}").joinToString("، "), false, null, "اقفل المقطع") { st.close() }
        else st.sel?.let { sel -> val (sub, bad) = pickLine(sel, q, planner); PickBar(sel.entry.title(q), sub, bad, sel.entry.firstShare(q), "الغي التحديد") { st.sel = null } }
            ?: AppBar(onSettings = onSettings, action = { IconButton({ index = true }) { Icon(Icons.Default.Search, "الفهرس") } }, height = 52.dp) {
            Column(Modifier.fillMaxWidth().clickable { index = true }) {
                Text("سورة ${q.surah(first.surah).name}", style = MaterialTheme.typography.titleMedium)
                Text("صفحة ${ar(st.page)}، جزء ${ar(q.juz(first.surah, first.ayah))}، حزب ${ar(r / 4 + 1)}${listOf("", "، الربع التاني", "، الربع التالت", "، الربع الرابع")[r % 4]}",
                    color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
            }
        }
        DownloadStrip(ui, actions)
        HorizontalPager(pager, Modifier.weight(1f).testTag("mushaf"), beyondViewportPageCount = 1, key = { it }) { i ->
            val p = i + 1
            var face by remember { mutableStateOf<Typeface?>(null) }; var ready by remember { mutableStateOf(false) }
            LaunchedEffect(p, ui.online, ui.fontsLoading) { if (face == null) { face = src.face(p); ready = true } }
            // النت بطيء: النص يظهر بخط حفص، ولما خط الصفحة يوصل يتبدّل مكانه
            LaunchedEffect(p) { kotlinx.coroutines.delay(1200); ready = true }
            Box(Modifier.fillMaxSize(), Alignment.TopCenter) {
                if (!ready) CircularProgressIndicator(Modifier.align(Alignment.Center))
                else { val f = viewing ?: if (st.sel == null) focused(src.text.page(p)) else null; MushafPageView(p, src.text, q, face, st.sel, MaterialTheme.colorScheme.primary, f, f?.prayer?.color() ?: MaterialTheme.colorScheme.primary, viewing, on(Show.BOUNDS), if (on(Show.MISTAKES)) LocalMistakes.current else Mistakes.NONE, { w, l -> noted = w to l },
                    onAyah = { s, a -> if (viewing == null) st.sel = tapAyah(st.sel, s, a) },
                    onBound = { s, a, b -> if (viewing == null) st.sel = Selection((st.sel?.entry ?: Entry(prayer = Prayer.ANY)).copy(surah = s, from = a, to = b, stop = 0, r2From = 0), Pick.STOP, st.sel?.isNew ?: true) },
                    modifier = Modifier.widthIn(max = 620.dp).fillMaxSize()) }
            }
        }
        val sel = st.sel
        // دلالة ألوان الأخطاء، زي الشريط اللي تحت في «تثبيت»
        val types = if (on(Show.MISTAKES)) LocalMistakes.current.typesIn(data) else emptyList()
        // الارتفاع ثابت على طول، وفي التحديد بياخد كمان مكان التابات: فمساحة الصفحة ما تتغيرش أبدًا
        val wide = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp >= 600
        val tabs = with(androidx.compose.ui.platform.LocalDensity.current) { (st.bar.toDp() - WindowInsets.safeDrawing.asPaddingValues().calculateBottomPadding()).coerceAtLeast(0.dp) }
        val height = if (wide) WIDE_STRIP else if (st.picking) STRIP + (if (st.bar > 0) tabs else 80.dp) else STRIP
        Column(Modifier.fillMaxWidth().height(height).background(MaterialTheme.colorScheme.surfaceContainer).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.Center) {
            when {
                viewing != null -> ViewPanel(viewing, q, planner, { onPray(viewing) }, { onContinue(viewing, false) })
                sel != null -> SelectionPanel(sel, q, planner, { st.sel = it }, { p -> st.jump = p }, onSave = { e ->
                    actions.save(e, if (sel.isNew) "اتحفظ في قايمة الانتظار" else "اتحفظ"); st.sel = null
                }, onContinue = { onContinue(sel.entry, sel.isNew) })
                else -> {
                    val list = here(data); val f = focused(data)
                    Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (list.isEmpty()) Text("دوس على أول آية في المقطع", Modifier.weight(1f), textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
                        else Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
                            for (e in list) FilterChip(e.id == f?.id, { st.focus = e.id }, { Text(chipLabel(e, ui.today)) }, leadingIcon = { Box(Modifier.size(9.dp).background(e.prayer.color(), CircleShape)) })
                        }
                        Box {
                            IconButton({ menu = true }) { Icon(androidx.compose.ui.res.painterResource(R.drawable.ic_layers), "اعرض في المصحف") }
                            DropdownMenu(menu, { menu = false }) {
                                Text("اعرض في المصحف", Modifier.padding(horizontal = 14.dp, vertical = 4.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
                                for (s in Show.entries) if (s != Show.MISTAKES || ui.link.linked) DropdownMenuItem({ Text(s.label) }, { hidden = if (on(s)) hidden + s.name else hidden - s.name }, leadingIcon = { Checkbox(on(s), null) })
                                if (!ui.link.linked && !ui.guest) { val ctx = androidx.compose.ui.platform.LocalContext.current; DropdownMenuItem({ Text("اربط أخطائي من تثبيت") }, { menu = false; actions.linkTathbeet(ctx) }) }
                            }
                        }
                    }
                    if (f != null) Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(passageLine(f, data, q), Modifier.weight(1f).testTag("passage"), style = MaterialTheme.typography.titleSmall)
                        Text("تفاصيل", Modifier.clickable { onEntry(f) }.padding(horizontal = 12.dp, vertical = 8.dp), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
                    }
                    if (types.isNotEmpty()) FlowRow(Modifier.fillMaxWidth().padding(horizontal = 14.dp), Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally)) {
                        for (t in types) Row(verticalAlignment = Alignment.CenterVertically) { Box(Modifier.size(9.dp).background(t.color, CircleShape)); Spacer(Modifier.width(5.dp)); Text(t.label, style = MaterialTheme.typography.labelSmall) }
                    }
                }
            }
        }
    }
    noted?.let { (w, l) -> WordMistakes(l, q, { noted = null }) { noted = null; st.sel = tapAyah(null, w.surah, w.ayah) } }
    if (index) MushafIndex(q, { index = false }) { st.jump = it; index = false }
}

@Composable
private fun ViewPanel(e: Entry, q: Quran, planner: Planner, pray: () -> Unit, edit: () -> Unit) {
    val dim = MaterialTheme.colorScheme.onSurfaceVariant
    Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp).testTag("view")) {
        Text(listOfNotNull(e.rakahLine(q), pagesText(e.totalLength(q)), planner.minutes(e)?.let { "حوالي ${minutes(it)}" }, e.sajdaText(q)).joinToString("، "), color = dim, style = MaterialTheme.typography.bodySmall)
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
            if (e.from > 0) FilledTonalButton(pray, Modifier.weight(1f)) { Text("وضع الصلاة") }
            OutlinedButton(edit, Modifier.weight(1f)) { Text("عدّل") }
        }
    }
}

@Composable
private fun DownloadStrip(ui: UiState, actions: Actions) {
    if (ui.fonts >= MushafText.PAGES) return
    val dim = MaterialTheme.colorScheme.onSurfaceVariant
    if (ui.fontsLoading) Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 2.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("المصحف بينزل: ${ar(ui.fonts)} من ${ar(MushafText.PAGES)}", Modifier.weight(1f), color = dim, style = MaterialTheme.typography.labelSmall)
            Text("وقّف", Modifier.clickable { actions.stopDownload() }.padding(6.dp), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelMedium)
        }
        LinearProgressIndicator({ ui.fonts / MushafText.PAGES.toFloat() }, Modifier.fillMaxWidth())
    } else if (!ui.downloadHintClosed) Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.primaryContainer).padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("نزّل المصحف كله، ٨٥ ميجا", Modifier.weight(1f), color = MaterialTheme.colorScheme.onPrimaryContainer, style = MaterialTheme.typography.labelMedium)
        TextButton({ actions.closeDownloadHint(); actions.downloadMushaf() }) { Text("نزّل") }
        TextButton({ actions.closeDownloadHint() }) { Text("بعدين") }
    }
}

@Composable
private fun SelectionPanel(sel: Selection, q: Quran, planner: Planner, set: (Selection?) -> Unit, go: (Int) -> Unit, onSave: (Entry) -> Unit, onContinue: () -> Unit) {
    val e = sel.entry; val dim = MaterialTheme.colorScheme.onSurfaceVariant; val m = planner.mosqueOf(e)
    val problem = e.problem(q)
    Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp).testTag("panel")) {
        // الخانة المتعلّمة هي اللي الدوسة الجاية هتغيّرها
        Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(6.dp)) {
            fun jump(p: Pick, a: Int) { set(sel.copy(pick = p)); if (a > 0) go(q.page(e.surah, a)) }
            FilterChip(sel.pick == Pick.FROM, { jump(Pick.FROM, e.from) }, { Text("من ${if (e.from > 0) ar(e.from) else "؟"}") })
            FilterChip(sel.pick == Pick.TO, { jump(Pick.TO, e.to) }, { Text("لـ ${if (e.to > 0) ar(e.to) else "؟"}") })
            if (e.short > 0) InputChip(false, { set(sel.copy(entry = e.copy(short = 0), pick = Pick.STOP)) }, { Text("التانية: ${q.surah(e.short).name}") }, trailingIcon = { Icon(Icons.Default.Close, "شيلها", Modifier.size(16.dp)) })
            else if (e.complete && e.to > e.from) {
                FilterChip(sel.pick == Pick.STOP, { jump(Pick.STOP, e.stop) }, { Text("الوقفة ${if (e.stop > 0) ar(e.stop) else "؟"}") })
                if (e.stop > 0 && (m.allowRepeat || e.r2From > 0)) FilterChip(sel.pick == Pick.SECOND, { jump(Pick.SECOND, e.secondStart) }, { Text("التانية من ${ar(e.secondStart)}") })
            }
        }
        // اقتراحات الخطوة دي
        val tips: List<Pair<String, Entry>> = remember(e, sel.pick, m.longFirst) {
            when {
                e.from > 0 && (e.to == 0 || sel.pick == Pick.TO) -> listOf("آخر السورة" to q.surah(e.surah).count, "آخر الربع" to q.rubEnd(e.surah, e.from), "آخر الركوع" to q.rukuEnd(e.surah, e.from))
                    .distinctBy { it.second }.sortedBy { it.second }.filter { it.second != e.to }.map { (t, a) -> "$t ${ar(a)}" to e.copy(to = a, stop = 0, r2From = 0) }
                sel.pick == Pick.STOP && e.complete && e.short == 0 -> q.stopHints(e.surah, e.from, e.to, m.longFirst).filter { it.ayah != e.stop }.map { "${ar(it.ayah)}، ${it.why}" to e.copy(stop = it.ayah, r2From = 0) }
                else -> emptyList()
            }
        }
        if (tips.isNotEmpty()) Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
            Text("اقتراح:", color = dim, style = MaterialTheme.typography.labelMedium)
            for ((t, x) in tips) SuggestionChip({ set(sel.copy(entry = x, pick = if (x.short > 0) Pick.TO else Pick.STOP)) }, { Text(t) })
        }
        if (e.from > 0) Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
            Button({ if (sel.isNew) onContinue() else onSave(e) }, Modifier.weight(1f), enabled = problem == null) { Text(if (sel.isNew) "سجّله أو سكّنه" else "احفظ") }
            OutlinedButton({ if (sel.isNew) onSave(e.copy(status = Status.BACKLOG, date = "")) else onContinue() }, enabled = problem == null) { Text(if (sel.isNew) "لقايمة الانتظار" else "تفاصيل") }
        }
    }
}

/** شريط فوق وانت بتحدد: نفس ارتفاع شريط المصحف */
@Composable
private fun PickBar(title: String, sub: String, bad: Boolean, share: Float?, close: String, onClose: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.primaryContainer, contentColor = MaterialTheme.colorScheme.onPrimaryContainer) {
        Row(Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)).heightIn(min = 52.dp).padding(start = 4.dp, end = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClose) { Icon(Icons.Default.Close, close) }
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 1)
                Text(sub, color = if (bad) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onPrimaryContainer, style = MaterialTheme.typography.labelSmall, maxLines = 1)
            }
            share?.let { RakahBars(it, MaterialTheme.colorScheme.primary) }
        }
    }
}

/** سطر الحالة تحت العنوان، وهل فيه مشكلة */
@Composable
private fun pickLine(sel: Selection, q: Quran, planner: Planner): Pair<String, Boolean> {
    val e = sel.entry; val problem = e.problem(q)
    return when {
        sel.pick == Pick.FROM -> "دوس على أول آية" to false
        e.to == 0 -> "دوس على آخر آية، حتى لو في صفحة تانية" to false
        problem != null -> problem to true
        else -> listOfNotNull(pagesText(e.totalLength(q)), planner.minutes(e)?.let { "حوالي ${minutes(it)}" }, e.firstShare(q)?.let { "الأولى ${ar(Math.round(it * 100))}٪" }, if (e.repeated > 0) "هتعيد ${ayat(e.repeated)}" else null, LocalMistakes.current.of(e, q).size.let { if (it > 0) "عندك فيه ${mistakesText(it)}" else null }, e.sajdaText(q)).joinToString("، ") to false
    }
}

/** الجاي الأول، بعده قايمة الانتظار، بعده المفضلة، وآخر حاجة اللي فات */
private fun nearness(e: Entry, today: java.time.LocalDate) = when {
    e.status == Status.PLANNED && (e.day ?: today) >= today -> 0
    e.status == Status.BACKLOG -> 1
    e.status == Status.SAVED -> 2
    e.status == Status.PLANNED -> 3
    else -> 4
}

private fun chipLabel(e: Entry, today: java.time.LocalDate) = when (e.status) {
    Status.BACKLOG -> "انتظار" + if (e.prayer != Prayer.ANY) "، ${e.prayer.label}" else ""
    Status.SAVED -> "مفضلة" + if (e.prayer != Prayer.ANY) "، ${e.prayer.label}" else ""
    else -> listOfNotNull(e.prayer.label, e.day?.let { Dates.relative(it, today) }).joinToString(" ")
}

/** المقطع ده عامل إيه في الصفحة المفتوحة */
fun passageLine(e: Entry, page: PageData, q: Quran): String {
    fun on(s: Int, a: Int) = page.words.any { it.surah == s && it.ayah == a }
    fun span(r: IntRange) = if (r.first == r.last) ar(r.first) else "من ${ar(r.first)} لـ ${ar(r.last)}"
    if (e.short > 0) return "الأولى: ${q.surah(e.surah).name} ${span(e.from..e.to)} · التانية: ${q.surah(e.short).name}"
    if (e.stop == 0 || e.stop >= e.to && e.repeated == 0) return "${span(e.from..e.to)}، ركعة واحدة"
    fun touches(r: IntRange) = page.words.any { it.surah == e.surah && it.ayah in r }
    val a = touches(e.from..e.stop); val b = touches(e.secondStart..e.to)
    return when {
        a && b -> "الأولى ${span(e.from..e.stop)} · التانية ${span(e.secondStart..e.to)}"
        a -> "الركعة الأولى: ${span(e.from..e.stop)}" + if (on(e.surah, e.stop)) " · التانية بعد كده" else ""
        else -> "الركعة التانية: ${span(e.secondStart..e.to)}"
    }
}

private val STRIP = 96.dp
private val WIDE_STRIP = 150.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MushafIndex(q: Quran, onClose: () -> Unit, onGo: (Int) -> Unit) {
    var text by remember { mutableStateOf("") }; var juz by remember { mutableStateOf(false) }
    val f = Quran.fold(text); val n = digits(text)
    ModalBottomSheet(onClose, sheetState = rememberModalBottomSheetState(true), containerColor = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxHeight(0.92f).padding(horizontal = 16.dp)) {
            OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth(), placeholder = { Text("اسم السورة أو رقم الصفحة") }, leadingIcon = { Icon(Icons.Default.Search, null) }, singleLine = true)
            Row(Modifier.padding(vertical = 4.dp), Arrangement.spacedBy(8.dp)) { FilterChip(!juz, { juz = false }, { Text("السور") }); FilterChip(juz, { juz = true }, { Text("الأجزاء") }) }
            LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
                if (n in 1..MushafText.PAGES) item { IndexRow("صفحة ${ar(n)}", "", "") { onGo(n) } }
                if (juz) items((1..30).toList()) { j -> val (s, a) = q.juzStart(j); IndexRow("الجزء ${ar(j)}", "من ${q.surah(s).name} ${ar(a)}", ar(q.page(s, a))) { onGo(q.page(s, a)) } }
                else items(q.surahs.filter { f.isEmpty() || n > 0 || Quran.fold(it.name).contains(f) }, { it.number }) { s -> IndexRow("${ar(s.number)}. ${s.name}", ayat(s.count), ar(s.pages[0])) { onGo(s.pages[0]) } }
            }
        }
    }
}

@Composable
private fun IndexRow(a: String, b: String, c: String, go: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = go).padding(vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(a, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
        Text(b, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        Text(c, Modifier.width(48.dp), textAlign = TextAlign.End, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
}

// ---------- وضع الصلاة ----------
val HafsFamily = FontFamily(Font(R.font.hafs))

/** بصّة قبل الإقامة: أول كل ركعة، والآية اللي هتقف عندها، بخط كبير */
@Composable
fun PrayerView(e: Entry, q: Quran, mushaf: MushafText?, onClose: () -> Unit, onMushaf: () -> Unit) {
    val view = androidx.compose.ui.platform.LocalView.current
    DisposableEffect(Unit) { view.keepScreenOn = true; onDispose { view.keepScreenOn = false } }
    androidx.activity.compose.BackHandler { onClose() }
    val c = e.prayer.color()
    Column(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 20.dp)) {
        Row(Modifier.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) { Text(e.prayer.label, color = c, style = MaterialTheme.typography.titleLarge); Text(e.title(q), style = MaterialTheme.typography.titleMedium) }
            IconButton(onClose) { Icon(Icons.Default.Close, "اقفل") }
        }
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            val firstEnd = if (e.short > 0 || e.stop == 0) e.to else e.stop
            item { RakahCard("الركعة الأولى", e.surah, e.startAyah(q), firstEnd, q, mushaf, c) }
            if (e.short > 0) item { RakahCard("الركعة التانية", e.short, 1, q.surah(e.short).count, q, mushaf, c) }
            else if (e.stop > 0) item { RakahCard("الركعة التانية", e.surah, e.secondStart, e.to, q, mushaf, c) }
            e.sajdaText(q)?.let { t -> item { Text(t, Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center) } }
            item { EntryMistakes(e, q) }
            if (e.note.isNotBlank()) item { Text(e.note, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        Button(onMushaf, Modifier.fillMaxWidth().padding(vertical = 12.dp).height(50.dp)) { Text("افتحه في المصحف", style = MaterialTheme.typography.titleMedium) }
    }
}

@Composable
private fun RakahCard(title: String, surah: Int, from: Int, to: Int, q: Quran, mushaf: MushafText?, c: androidx.compose.ui.graphics.Color) {
    val big = MaterialTheme.typography.headlineMedium.copy(fontFamily = HafsFamily, fontSize = 27.sp, lineHeight = 48.sp)
    Panel {
        Text("$title: ${q.surah(surah).name}${if (from == 1 && to == q.surah(surah).count) "" else " من ${ar(from)}" + if (to > 0) " لـ ${ar(to)}" else ""}", color = c, style = MaterialTheme.typography.titleMedium)
        mushaf ?: return@Panel
        Text("تبدأ", Modifier.padding(top = 6.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
        val a = mushaf.ayah(surah, from).map { it.removePrefix("۞").trim() }.filter { it.isNotEmpty() }; Text(a.take(7).joinToString(" ") + if (a.size > 7) " …" else "", style = big)
        if (to > 0 && to != from) {
            Text("تقف عند آية ${ar(to)}", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
            val z = mushaf.ayah(surah, to); Text((if (z.size > 7) "… " else "") + z.takeLast(7).joinToString(" "), style = big)
        }
    }
}

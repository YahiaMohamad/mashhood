package com.mashhood.app

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp

/** كارت الرئيسية: قبل رمضان بشهر ونص لو مفيش خطة، وفي لياليه بورد الليلة */
@Composable
fun RamadanCard(ui: UiState, q: Quran, open: () -> Unit) {
    val shift = ui.settings.hijriShift; val year = Ramadan.year(ui.today, shift); val saved = ui.ramadan
    val r = remember(saved, year, shift) { Ramadan(q, saved ?: RamadanPlan(year), shift) }
    val night = r.night(ui.today); val before = 1 - night; val dim = MaterialTheme.colorScheme.onSurfaceVariant
    if (saved == null && before in 0..45) Panel(onClick = open) {
        Text(if (before == 0) "الليلة أول ليلة في رمضان" else "رمضان بعد ${counted(before, "يوم", "يومين", "أيام", "يوم")}", color = Prayer.TARAWEEH.color(), style = MaterialTheme.typography.titleMedium)
        Text("جهّز خطة التراويح والتهجد", color = dim, style = MaterialTheme.typography.bodyMedium)
    }
    else if (saved != null && night in 1..Ramadan.NIGHTS) Panel(onClick = open) {
        Text("ليلة ${ar(night)} رمضان", color = Prayer.TARAWEEH.color(), style = MaterialTheme.typography.titleLarge)
        for (p in Prayer.ramadan) if (saved.has(p, night)) {
            val s = r.session(p, night); val own = ui.entries.filter { it.prayer == p && it.day == ui.today }
            Text("${p.label}: " + when {
                s != null -> if (s.skipped) "ما اتصلّتش" else r.rangeText(s.after, s.end)
                saved.reads(p) -> "الختمة خلصت"
                own.isEmpty() -> "لسه ما اخترتش"
                else -> own.inMushafOrder(q).joinToString("، ") { it.title(q) }
            }, color = dim, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RamadanScreen(ui: UiState, q: Quran, planner: Planner, actions: Actions, list: androidx.compose.foundation.lazy.LazyListState, onClose: () -> Unit, onAdd: (Entry) -> Unit, onEdit: (Entry) -> Unit, onPage: (Int) -> Unit) {
    BackHandler(onBack = onClose)
    val shift = ui.settings.hijriShift; val year = Ramadan.year(ui.today, shift); val saved = ui.ramadan
    var plan by remember(saved, year) { mutableStateOf(saved ?: RamadanPlan(year)) }
    var setup by remember { mutableStateOf(saved == null) }
    fun set(p: RamadanPlan) { plan = p; actions.savePlan(p) }
    val r = remember(plan, shift) { Ramadan(q, plan, shift) }
    val now = r.night(ui.today)
    var opened by remember { mutableStateOf("") }
    val dim = MaterialTheme.colorScheme.onSurfaceVariant
    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing, containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar({ Text("رمضان ${ar(year)}", style = MaterialTheme.typography.titleLarge) }, navigationIcon = { IconButton(onClose) { Icon(Icons.Default.Close, "اقفل") } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background))
        },
    ) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad).consumeWindowInsets(pad).testTag("nights"), list, PaddingValues(16.dp, 4.dp, 16.dp, 32.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                Panel {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("خطتك", style = MaterialTheme.typography.titleMedium)
                            Text("أول ليلة تراويح ${Dates.full(r.evening(1))}، بتقويم أم القرى وتعديلك.", color = dim, style = MaterialTheme.typography.bodySmall)
                        }
                        if (!setup) TextButton({ setup = true }) { Text("عدّل") }
                    }
                    if (setup) PlanFields(plan, ::set) else Text(summary(plan), Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodyMedium)
                    if (plan.khatma && plan.taraweeh > 0) {
                        val f = r.finishNight; val late = f == null || f == 30
                        Text(
                            when { f == null -> "الشهر مش هيكفي: هيتبقى ${pagesText(r.leftPages)} بعد ليلة ٣٠"; f == 30 -> "هتختم ليلة ٣٠. لو الشهر طلع ٢٩ هيتبقى ورد ليلة."; else -> "هتختم ليلة ${ar(f)}، ${Dates.full(r.evening(f))}" },
                            Modifier.padding(top = 8.dp), color = if (late) Prayer.MAGHRIB.color() else MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleSmall,
                        )
                    }
                    if (saved == null) Button({ set(plan); setup = false }, Modifier.fillMaxWidth().padding(top = 10.dp)) { Text("اعتمد الخطة") }
                    else if (setup) TextButton({ setup = false }) { Text("تمام") }
                }
            }
            items((1..Ramadan.NIGHTS).filter { n -> Prayer.ramadan.any { plan.has(it, n) } }, { it }) { n ->
                val d = r.evening(n)
                Panel {
                    Row { Text("ليلة ${ar(n)}", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, color = if (n == now) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface); Text(if (n == now) "الليلة" else Dates.full(d), color = dim, style = MaterialTheme.typography.bodySmall) }
                    for (p in Prayer.ramadan) if (plan.has(p, n)) {
                        if (plan.reads(p)) SessionRow(r, p, n, planner.pace, q, opened == RamadanPlan.key(p, n), { opened = if (opened == RamadanPlan.key(p, n)) "" else RamadanPlan.key(p, n) }, onPage) { v ->
                            val k = RamadanPlan.key(p, n); set(plan.copy(actual = if (v == null) plan.actual - k else plan.actual + (k to v)))
                        } else OwnRow(p, plan.rakahs(p), ui.entries.filter { it.prayer == p && it.date == d.toString() && it.status != Status.BACKLOG && it.status != Status.SAVED }.sortedBy { it.createdAt }, q, planner.pace,
                            { onAdd(Entry(prayer = p, surah = 0, date = d.toString(), status = if (d < ui.today) Status.DONE else Status.PLANNED)) }, onEdit)
                    }
                }
            }
        }
    }
}

private fun rak(n: Int) = counted(n, "ركعة", "ركعتين", "ركعات", "ركعة")

private fun summary(p: RamadanPlan): String = listOfNotNull(
    if (p.taraweeh > 0) "التراويح ${rak(p.taraweeh)}، " + if (!p.khatma) "مقاطع" else if (p.finish == 0) "ربع في كل ركعة" else "وتختم ليلة ${ar(p.finish)}" else null,
    if (p.tahajjud > 0) "التهجد ${rak(p.tahajjud)} من ليلة ${ar(p.from)}، " + if (p.reads(Prayer.TAHAJJUD)) "بيكمّل الختمة" else "مقاطع" else null,
).joinToString("\n")

@Composable
private fun PlanFields(p: RamadanPlan, set: (RamadanPlan) -> Unit) {
    @Composable fun <T> Pick(title: String, l: List<Pair<T, String>>, v: T, f: (T) -> Unit) {
        Text(title, Modifier.padding(top = 10.dp), style = MaterialTheme.typography.titleSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { for ((x, t) in l) FilterChip(x == v, { f(x) }, { Text(t) }) }
    }
    fun counts(v: Int, l: List<Int>) = (l + v).distinct().sorted().map { it to if (it == 0) "من غير" else ar(it) }
    Pick("ركعات التراويح", counts(p.taraweeh, listOf(0, 8, 10, 12, 20)), p.taraweeh) { set(p.copy(taraweeh = it)) }
    if (p.taraweeh > 0) {
        Pick("هتقرا إيه؟", listOf(true to "ختمة كاملة", false to "مقاطع أختارها"), p.khatma) { set(p.copy(khatma = it)) }
        if (p.khatma) Pick("توزيع الختمة", listOf(0 to "ربع في كل ركعة", 27 to "أختم ليلة ٢٧", 29 to "أختم ليلة ٢٩", 30 to "أختم ليلة ٣٠"), p.finish) { set(p.copy(finish = it)) }
    }
    Pick("ركعات التهجد", counts(p.tahajjud, listOf(0, 2, 4, 6, 8)), p.tahajjud) { set(p.copy(tahajjud = it)) }
    if (p.tahajjud > 0) {
        Pick("التهجد من", listOf(21 to "العشر الأواخر", 1 to "أول الشهر"), p.from) { set(p.copy(from = it)) }
        if (p.khatma && p.taraweeh > 0) Pick("قراءة التهجد", listOf(true to "يكمّل ختمة التراويح", false to "مقاطع لوحده"), p.joined) { set(p.copy(joined = it)) }
    }
}

@Composable
private fun SessionRow(r: Ramadan, p: Prayer, n: Int, pace: Pace, q: Quran, open: Boolean, toggle: () -> Unit, onPage: (Int) -> Unit, setActual: (Int?) -> Unit) {
    var stopping by remember(open) { mutableStateOf(false) }
    val s = r.session(p, n); val dim = MaterialTheme.colorScheme.onSurfaceVariant
    if (s == null) { Text("${p.label}: الختمة خلصت", Modifier.padding(top = 6.dp), color = dim, style = MaterialTheme.typography.bodyMedium); return }
    Column(Modifier.fillMaxWidth().padding(top = 6.dp)) {
        Column(Modifier.fillMaxWidth().clickable(onClick = toggle)) {
        Text(p.label, color = p.color(), style = MaterialTheme.typography.labelLarge)
        if (s.skipped) Text("ما اتصلّتش، والورد اتنقل لبعدها", style = MaterialTheme.typography.bodyMedium)
        else {
            Text(r.rangeText(s.after, s.end), style = MaterialTheme.typography.titleSmall)
            Text(listOfNotNull(pagesText(r.index.length(s.after, s.end)), "حوالي ${minutes(r.minutes(s, pace))}", if (s.changed) "زي ما وقفت" else null).joinToString("، "), color = dim, style = MaterialTheme.typography.bodySmall)
        }
        }
        if (open) {
            if (!s.skipped) for ((i, x) in s.rakahs.withIndex()) Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                Text(ar(i + 1), Modifier.width(26.dp), color = p.color(), style = MaterialTheme.typography.labelLarge); Text(r.rangeText(x.after, x.end), style = MaterialTheme.typography.bodyMedium)
            }
            FlowRow(Modifier.padding(top = 4.dp), Arrangement.spacedBy(8.dp)) {
                if (s.skipped || s.changed) OutlinedButton({ setActual(null) }) { Text("رجّعها زي الخطة") }
                if (!s.skipped) {
                    FilledTonalButton({ r.index.at(s.after + 1).let { (a, b) -> onPage(q.page(a, b)) } }) { Text("في المصحف") }
                    OutlinedButton({ stopping = !stopping }) { Text("وقفت عند آية تانية") }
                    if (!s.changed) TextButton({ setActual(RamadanPlan.SKIP) }) { Text("ما صلّيتش الليلة دي") }
                }
            }
            if (stopping && !s.skipped) StopForm(r, s, q) { stopping = false; setActual(it) }
        }
    }
}

/** مقاطع بيختارها الإمام: كل مقطع ركعتين */
@Composable
private fun OwnRow(p: Prayer, rakahs: Int, list: List<Entry>, q: Quran, pace: Pace, add: () -> Unit, edit: (Entry) -> Unit) {
    val dim = MaterialTheme.colorScheme.onSurfaceVariant; val need = (rakahs + 1) / 2
    Column(Modifier.fillMaxWidth().padding(top = 6.dp)) {
        Text(p.label, color = p.color(), style = MaterialTheme.typography.labelLarge)
        for ((i, e) in list.withIndex()) Row(Modifier.fillMaxWidth().clickable { edit(e) }.padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("${ar(i * 2 + 1)} و${ar(i * 2 + 2)}", Modifier.width(48.dp), color = p.color(), style = MaterialTheme.typography.labelLarge)
            Column(Modifier.weight(1f)) { Text(e.title(q), style = MaterialTheme.typography.titleSmall); e.rakahLine(q)?.let { Text(it, color = dim, style = MaterialTheme.typography.bodySmall) } }
            e.firstShare(q)?.let { RakahBars(it, p.color()) }
        }
        val left = need - list.size
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(if (left > 0) "فاضل ${rak(left * 2)}" else "كل الركعات ليها مقاطع، حوالي ${minutes(list.sumOf { if (it.complete) pace.minutes(it.totalLength(q)) else 0 })}", Modifier.weight(1f), color = dim, style = MaterialTheme.typography.bodySmall)
            if (left > 0) TextButton(add) { Text("ضيف مقطع") }
        }
    }
}

/** وقف فين فعلًا: بعد ركعة معينة، أو عند أي آية */
@Composable
private fun StopForm(r: Ramadan, s: Session, q: Quran, onPick: (Int) -> Unit) {
    val (s0, a0) = r.index.at(s.end)
    var surah by remember { mutableIntStateOf(s0) }; var ayah by remember { mutableIntStateOf(a0) }; var picking by remember { mutableStateOf(false) }
    if (picking) androidx.compose.ui.window.Dialog({ picking = false }, androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) { SurahPicker(q, "وقفت في أنهي سورة؟", emptyList(), short = false, onClose = { picking = false }) { surah = it; ayah = 0; picking = false } }
    val i = if (ayah in 1..q.surah(surah).count) r.index.of(surah, ayah) else 0
    Column(Modifier.fillMaxWidth().padding(top = 6.dp).testTag("stop")) {
        Text("وقفت بعد الركعة", style = MaterialTheme.typography.titleSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) { for ((n, x) in s.rakahs.withIndex()) if (n % 2 == 1 && n < s.rakahs.size - 1) FilterChip(i == x.end, { r.index.at(x.end).let { surah = it.first; ayah = it.second } }, { Text(ar(n + 1)) }) }
        Text("أو عند آية", Modifier.padding(top = 4.dp), style = MaterialTheme.typography.titleSmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton({ picking = true }) { Text(q.surah(surah).name) }
            NumberField("آية", ayah, Modifier.weight(1f)) { ayah = it }
            Button({ onPick(i) }, enabled = i > s.after) { Text("سجّل") }
        }
        val bad = i <= s.after
        Text(if (i == 0) "اكتب رقم الآية" else if (bad) "لازم تبقى بعد ${r.point(maxOf(1, s.after))}" else if (r.plan.finish > 0) "الباقي هيتوزّع على الليالي الجاية لوحده." else "الليلة الجاية هتبدأ من بعدها.", Modifier.padding(top = 4.dp), color = if (bad) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
    }
}

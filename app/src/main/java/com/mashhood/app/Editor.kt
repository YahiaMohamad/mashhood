package com.mashhood.app

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

/** surah = 0 في المقطع الجديد معناه إن السورة لسه ما اتختارتش، فنفتح القايمة على طول */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditorScreen(start: Entry, isNew: Boolean, ui: UiState, q: Quran, planner: Planner, onMushaf: (Entry) -> Unit, onClose: () -> Unit, onSave: (Entry) -> Unit) {
    var e by remember { mutableStateOf(start) }
    var picking by remember { mutableStateOf(if (start.surah == 0) 1 else 0) }   // 1: السورة، 2: سورة الركعة التانية
    var calendar by remember { mutableStateOf(false) }
    var leaving by remember { mutableStateOf(false) }
    var rukuHint by remember { mutableStateOf(false) }
    val close = { if (e == start || e.surah == 0) onClose() else leaving = true }
    BackHandler { if (picking != 0 && !(picking == 1 && e.surah == 0)) picking = 0 else close() }

    if (picking != 0) {
        SurahPicker(q, if (picking == 1) "أنهي سورة؟" else "سورة الركعة التانية", recent(ui, picking == 2), short = picking == 2,
            onClose = { if (picking == 1 && e.surah == 0) onClose() else picking = 0 }) { n ->
            e = if (picking == 2) e.copy(short = n, stop = 0, r2From = 0)
            else if (n == e.surah) e
            else e.copy(surah = n, from = 1, to = q.surah(n).count, stop = 0, r2From = 0)
            rukuHint = false
            picking = 0
        }
        return
    }

    val s = q.surah(e.surah)
    val problem = e.problem(q)
    val mosque = planner.mosqueOf(e)
    val warnings = if (problem == null && e.status == Status.PLANNED && e.day != null) planner.warnings(e, Planner.Slot(e.day!!, e.prayer, mosque)) else emptyList()
    val dim = MaterialTheme.colorScheme.onSurfaceVariant
    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text(if (isNew) "مقطع جديد" else "تعديل المقطع", style = MaterialTheme.typography.titleLarge) },
                navigationIcon = { IconButton(close) { Icon(Icons.Default.Close, "اقفل") } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
        bottomBar = {
            Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
                Column(Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime)).padding(horizontal = 16.dp, vertical = 10.dp)) {
                    if (problem != null) Text(problem, Modifier.padding(bottom = 6.dp), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                    else if (e.complete) Row(Modifier.padding(bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("${pagesText(e.totalLength(q))}${e.firstShare(q)?.let { "، والأولى ${ar(Math.round(it * 100))}٪" }.orEmpty()}", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                        e.firstShare(q)?.let { RakahBars(it, e.prayer.color()) }
                    }
                    if (problem == null && e.complete) Text(listOfNotNull(if (e.status == Status.PLANNED) planner.slotOf(e)?.let(planner::windowText) else null, planner.timeText(e, if (e.status == Status.PLANNED) planner.slotOf(e) else null)).joinToString("\n"), Modifier.padding(bottom = 6.dp), color = dim, style = MaterialTheme.typography.bodySmall)
                    if (warnings.isNotEmpty()) Text(warnings.joinToString("، "), Modifier.padding(bottom = 6.dp), color = Prayer.MAGHRIB.color(), style = MaterialTheme.typography.bodySmall)
                    Button({ onSave(e) }, Modifier.fillMaxWidth().height(50.dp), enabled = problem == null) { Text("احفظ", style = MaterialTheme.typography.titleMedium) }
                }
            }
        },
    ) { pad ->
        Column(
            Modifier.fillMaxSize().padding(pad).consumeWindowInsets(pad).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Panel {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(s.name, style = MaterialTheme.typography.headlineSmall)
                        Text(ayat(s.count), color = dim, style = MaterialTheme.typography.bodyMedium)
                    }
                    OutlinedButton({ picking = 1 }) { Text("غيّر السورة") }
                }
                FlowRow(Modifier.padding(top = 4.dp), Arrangement.spacedBy(8.dp)) {
                    val lastStart = q.lastRukuStart(s.number); val firstEnd = q.firstRukuEnd(s.number)
                    fun set(a: Int, b: Int) { e = e.copy(from = a, to = b, stop = 0, r2From = 0); rukuHint = false }
                    FilterChip(e.from == 1 && e.to == s.count, { set(1, s.count) }, { Text("كاملة") })
                    if (lastStart > 1) {
                        FilterChip(e.to == s.count && e.from == lastStart, { set(lastStart, s.count); rukuHint = true }, { Text("خواتيم") })
                        FilterChip(e.from == 1 && e.to == firstEnd, { set(1, firstEnd); rukuHint = true }, { Text("افتتاحية") })
                    }
                }
                Row(Modifier.padding(top = 6.dp), Arrangement.spacedBy(10.dp)) {
                    NumberField("من آية", e.from, Modifier.weight(1f)) { e = e.copy(from = it); rukuHint = false }
                    NumberField("لآية", e.to, Modifier.weight(1f)) { e = e.copy(to = it); rukuHint = false }
                }
                FilledTonalButton({ onMushaf(if (e.problem(q) == null) e else e.copy(stop = 0, r2From = 0)) }, Modifier.fillMaxWidth().padding(top = 8.dp)) { Text("حدد من المصحف") }
                if (rukuHint) Text("الحدود دي اقتراح من الركوعات. عدّلها زي ما تحب.", Modifier.padding(top = 6.dp), color = dim, style = MaterialTheme.typography.bodySmall)
                if (!e.complete && problem == null) Text("تقدر تسيب خانة فاضية وتحددها بعدين.", Modifier.padding(top = 6.dp), color = dim, style = MaterialTheme.typography.bodySmall)
            }

            Panel {
                Text("الركعة التانية", style = MaterialTheme.typography.titleMedium)
                Row(Modifier.padding(vertical = 2.dp), Arrangement.spacedBy(8.dp)) {
                    FilterChip(e.short == 0, { e = e.copy(short = 0) }, { Text("تكمّل المقطع") })
                    FilterChip(e.short > 0, { picking = 2 }, { Text(if (e.short > 0) q.surah(e.short).name else "سورة تانية") })
                }
                if (e.short == 0) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        NumberField(if (e.status == Status.DONE) "وقفت عند" else "هتقف عند", e.stop, Modifier.weight(1f)) { e = e.copy(stop = it) }
                        if (mosque.allowRepeat || e.r2From > 0) NumberField("والتانية من", e.r2From, Modifier.weight(1f), if (e.stop > 0) ar(e.stop + 1) else "") { e = e.copy(r2From = it) }
                    }
                    if (problem == null && e.repeated > 0) Text("هتعيد ${ayat(e.repeated)} في أول الركعة التانية", Modifier.padding(top = 4.dp), color = e.prayer.color(), style = MaterialTheme.typography.bodyMedium)
                    if (e.complete && e.from <= e.to && e.to <= s.count) {
                        val hints = remember(e.surah, e.from, e.to, mosque.longFirst) { q.stopHints(e.surah, e.from, e.to, mosque.longFirst) }
                        if (hints.isNotEmpty()) FlowRow(Modifier.padding(top = 4.dp), Arrangement.spacedBy(8.dp)) {
                            for (h in hints) FilterChip(e.stop == h.ayah, { e = e.copy(stop = h.ayah, r2From = 0) }, { Text("${ar(h.ayah)}، ${h.why}") })
                        }
                    }
                }
            }

            Panel {
                Text("لأنهي صلاة؟", style = MaterialTheme.typography.titleMedium)
                val dated = e.status == Status.DONE || e.status == Status.PLANNED
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (p in if (!dated) Prayer.entries else if (start.prayer in Prayer.ramadan) Prayer.daily + start.prayer else Prayer.daily) FilterChip(e.prayer == p, { e = e.copy(prayer = p) }, { Text(p.label) })
                }
                if (planner.mosques.size > 1) {
                    Text("أنهي مسجد؟", Modifier.padding(top = 8.dp), style = MaterialTheme.typography.titleMedium)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (x in planner.mosques) FilterChip(mosque.id == x.id, { e = e.copy(mosque = if (x.id == Mosque.MAIN) "" else x.id) }, { Text(x.name) })
                    }
                }
                Text("إمتى؟", Modifier.padding(top = 8.dp), style = MaterialTheme.typography.titleMedium)
                fun on(d: java.time.LocalDate) {
                    val st = when { d < ui.today -> Status.DONE; d > ui.today -> Status.PLANNED; dated -> e.status; else -> Status.DONE }
                    e = e.copy(date = d.toString(), status = st, prayer = if (e.prayer == Prayer.ANY) prayerNow() else e.prayer)
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val quick = listOf(ui.today.minusDays(1), ui.today, ui.today.plusDays(1))
                    for (d in quick) FilterChip(dated && e.day == d, { on(d) }, { Text(Dates.relative(d, ui.today)) })
                    val other = dated && e.day !in quick
                    FilterChip(other, { calendar = true }, { Text(if (other) Dates.full(e.day!!) else "يوم تاني") })
                    FilterChip(e.status == Status.BACKLOG, { e = e.copy(date = "", status = Status.BACKLOG) }, { Text("قايمة الانتظار") })
                    FilterChip(e.status == Status.SAVED, { e = e.copy(date = "", status = Status.SAVED) }, { Text("مفضلة") })
                }
                if (dated && e.day == ui.today) Row(Modifier.padding(top = 2.dp), Arrangement.spacedBy(8.dp)) {
                    FilterChip(e.status == Status.DONE, { e = e.copy(status = Status.DONE) }, { Text("صليت بيها") })
                    FilterChip(e.status == Status.PLANNED, { e = e.copy(status = Status.PLANNED) }, { Text("لسه هصليها") })
                }
                if (calendar) DayPicker(e.day ?: ui.today, ::on) { calendar = false }
            }

            Panel {
                if (e.status != Status.DONE) Row(Modifier.fillMaxWidth().clickable { e = e.copy(review = !e.review) }, verticalAlignment = Alignment.CenterVertically) {
                    Text("محتاج مراجعة حفظ", Modifier.weight(1f)); Switch(e.review, { e = e.copy(review = it) })
                }
                if (e.status == Status.DONE) {
                    NumberField("الصلاة خدت كام دقيقة؟", e.minutes, Modifier.fillMaxWidth()) { e = e.copy(minutes = it.coerceAtMost(240)) }
                    Text("اختياري، من التكبير للتسليم. بيظبط حساب سرعتك.", Modifier.padding(top = 2.dp, bottom = 8.dp), color = dim, style = MaterialTheme.typography.bodySmall)
                }
                OutlinedTextField(e.note, { e = e.copy(note = it.take(Codec.MAX_NOTE)) }, Modifier.fillMaxWidth(), label = { Text("ملاحظة") }, minLines = 2)
            }
            Spacer(Modifier.height(12.dp))
        }
    }
    if (leaving) AlertDialog(
        onDismissRequest = { leaving = false },
        title = { Text("تقفل من غير حفظ؟") },
        confirmButton = { TextButton({ leaving = false; onClose() }) { Text("اقفل") } },
        dismissButton = { TextButton({ leaving = false }) { Text("كمّل تعديل") } },
    )
}

@Composable
fun NumberField(label: String, value: Int, modifier: Modifier, hint: String = "", onChange: (Int) -> Unit) {
    OutlinedTextField(
        if (value == 0) "" else ar(value), { onChange(digits(it)) }, modifier, label = { Text(label) }, singleLine = true,
        placeholder = { if (hint.isNotEmpty()) Text(hint) },
        textStyle = MaterialTheme.typography.titleMedium.copy(textAlign = TextAlign.Center),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Next),
    )
}

/** آخر السور المستخدمة؛ وللركعة التانية السور القصيرة اللي بعُدت عنها الأول */
private fun recent(ui: UiState, short: Boolean): List<Int> {
    if (!short) return ui.entries.sortedByDescending { it.updatedAt }.map { it.surah }.distinct().take(6)
    val last = HashMap<Int, String>()
    for (e in ui.entries) if (e.status == Status.DONE) for (n in listOf(e.surah, e.short)) if (n >= 93 && e.date > last[n].orEmpty()) last[n] = e.date
    return (93..112).sortedWith(compareBy({ last[it].orEmpty() }, { -it })).take(6)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SurahPicker(q: Quran, title: String, recent: List<Int>, short: Boolean, onClose: () -> Unit, onPick: (Int) -> Unit) {
    var text by remember { mutableStateOf("") }
    val f = Quran.fold(text)
    val n = digits(text)
    val list = q.surahs.filter { f.isEmpty() || Quran.fold(it.name).contains(f) || (n > 0 && it.number == n) }
        .sortedBy {
            when {
                f.isNotEmpty() -> if (Quran.fold(it.name) == f) 0 else 1
                short -> if (it.number >= 78) 114 - it.number else it.number + 114   // جزء عمّ الأول، من آخره
                else -> it.number
            }
        }
    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing, containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text(title, style = MaterialTheme.typography.titleLarge) },
                navigationIcon = { IconButton(onClose) { Icon(Icons.Default.Close, "اقفل") } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).consumeWindowInsets(pad).imePadding().padding(horizontal = 16.dp)) {
            OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth(), placeholder = { Text("اكتب اسم السورة أو رقمها") }, leadingIcon = { Icon(Icons.Default.Search, null) }, singleLine = true)
            LazyColumn(contentPadding = PaddingValues(vertical = 8.dp)) {
                if (f.isEmpty() && recent.isNotEmpty()) item {
                    FlowRow(Modifier.padding(bottom = 8.dp), Arrangement.spacedBy(8.dp)) {
                        for (r in recent) SuggestionChip({ onPick(r) }, { Text(q.surah(r).name) })
                    }
                }
                items(list, { it.number }) { s ->
                    Row(Modifier.fillMaxWidth().clickable { onPick(s.number) }.padding(vertical = 11.dp, horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(ar(s.number), Modifier.width(40.dp), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleSmall)
                        Text(s.name, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                        Text(ayat(s.count), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }
                if (list.isEmpty()) item { Text("مفيش سورة بالاسم ده", Modifier.fillMaxWidth().padding(32.dp), textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
        }
    }
}

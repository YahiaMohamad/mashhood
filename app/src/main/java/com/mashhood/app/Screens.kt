package com.mashhood.app

import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

private val listPad = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp)

@Composable
fun Panel(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    val m = modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).background(MaterialTheme.colorScheme.surfaceContainer)
        .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
    Column(m.padding(14.dp), content = content)
}

@Composable
private fun Section(text: String) =
    Text(text, Modifier.padding(top = 12.dp, bottom = 2.dp), style = MaterialTheme.typography.titleMedium)

/** جسم المقطع: العنوان والتفصيل والخطين */
@Composable
fun EntryBody(e: Entry, q: Quran, modifier: Modifier = Modifier, showPrayer: Boolean = false, tags: Boolean = true) {
    val dim = MaterialTheme.colorScheme.onSurfaceVariant
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(e.title(q), style = MaterialTheme.typography.titleMedium)
            e.rakahLine(q)?.let { Text(it, color = dim, style = MaterialTheme.typography.bodyMedium) }
            if (e.note.isNotBlank()) Text(e.note, color = dim, style = MaterialTheme.typography.bodySmall)
            val marks = buildList {
                if (showPrayer) add(e.prayer.label to e.prayer.color())
                if (!tags) return@buildList
                if (e.complete) add(pagesText(e.totalLength(q)) to dim)
                if (e.from == 0) add("حدد البداية" to MaterialTheme.colorScheme.primary) else if (e.to == 0) add("حدد النهاية" to MaterialTheme.colorScheme.primary)
                if (e.minutes > 0) add("خدت ${minutes(e.minutes)}" to dim)
                e.sajdaText(q)?.let { add(it to dim) }
                if (e.status != Status.DONE) LocalMistakes.current.of(e, q).size.let { if (it > 0) add(mistakesText(it) to MaterialTheme.colorScheme.error) }
                if (e.review) add("محتاج مراجعة حفظ" to MaterialTheme.colorScheme.error)
            }
            if (marks.isNotEmpty()) FlowRow(Modifier.padding(top = 5.dp), Arrangement.spacedBy(6.dp), Arrangement.spacedBy(4.dp)) {
                for ((t, c) in marks) Tag(t, c)
            }
        }
        e.firstShare(q)?.let { Spacer(Modifier.width(10.dp)); RakahBars(it, e.prayer.color()) }
    }
}

@Composable
private fun EntryMenu(e: Entry, actions: Actions, onEdit: () -> Unit, onDate: (() -> Unit)? = null, copy: ((Entry) -> Unit)? = null, onMushaf: (() -> Unit)? = null) {
    var open by remember { mutableStateOf(false) }
    val ctx = LocalContext.current
    Box {
        IconButton({ open = true }) { Icon(Icons.Default.MoreVert, "خيارات") }
        DropdownMenu(open, { open = false }) {
            fun close(f: () -> Unit): () -> Unit = { open = false; f() }
            onMushaf?.let { DropdownMenuItem({ Text("في المصحف") }, close(it), leadingIcon = { Icon(Icons.Default.Search, null) }) }
            DropdownMenuItem({ Text("عدّل") }, close(onEdit), leadingIcon = { Icon(Icons.Default.Edit, null) })
            onDate?.let { DropdownMenuItem({ Text("سكّنه في يوم") }, close(it), leadingIcon = { Icon(Icons.Default.DateRange, null) }) }
            copy?.let { DropdownMenuItem({ Text("ضيفه لقايمة الانتظار") }, close { it(e) }, leadingIcon = { Icon(Icons.Default.Add, null) }) }
            DropdownMenuItem({ Text("شارك") }, close { actions.share(ctx, e) }, leadingIcon = { Icon(Icons.Default.Share, null) })
            DropdownMenuItem({ Text("امسح") }, close { actions.delete(e) }, leadingIcon = { Icon(Icons.Default.Delete, null) })
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DayPicker(initial: LocalDate, onPick: (LocalDate) -> Unit, onDismiss: () -> Unit) {
    val s = rememberDatePickerState(initial.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton({ s.selectedDateMillis?.let { onPick(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()) }; onDismiss() }) { Text("تمام") } },
        dismissButton = { TextButton(onDismiss) { Text("إلغاء") } },
    ) { DatePicker(s) }
}

// ---------- الرئيسية ----------
@Composable
fun HomeScreen(ui: UiState, q: Quran, planner: Planner, actions: Actions, add: (Entry) -> Unit, edit: (Entry) -> Unit, openBacklog: () -> Unit, openCalendar: () -> Unit, pray: (Entry) -> Unit, onMushaf: (Entry) -> Unit, openMosque: (Mosque) -> Unit, openRamadan: () -> Unit, openHadiths: () -> Unit, modifier: Modifier, footer: @Composable () -> Unit = {}) {
    val t = ui.today
    val planned = ui.entries.filter { it.status == Status.PLANNED && it.day != null }.sortedWith(compareBy({ it.date }, { it.prayer.ordinal }))
    val late = planned.filter { it.day!! < t }
    val next = planned.filter { it.day!! > t }
    val backlog = ui.entries.filter { it.status == Status.BACKLOG }
    LazyColumn(modifier, contentPadding = listPad, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Column(Modifier.padding(top = 4.dp)) {
                Text(Dates.full(t), style = MaterialTheme.typography.headlineSmall)
                Text(Dates.hijriNow(ui.now, ui.settings.hijriShift), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
            }
        }
        ui.update?.let { r -> item { UpdateCard(r, ui.updateProgress, actions) } }
        ui.hadithDay.of(ui.hadiths)?.let { h -> item("hadith") { HadithCard(h, { actions.closeHadith() }, openHadiths) } }
        if (late.isNotEmpty()) {
            item { Section("اتصلت ولا لأ؟") }
            items(late, { it.id }) { e ->
                Panel {
                    Text("${e.prayer.label}، ${Dates.relative(e.day!!, t)}", color = e.prayer.color(), style = MaterialTheme.typography.labelLarge)
                    EntryBody(e, q)
                    FlowRow(Modifier.padding(top = 8.dp), Arrangement.spacedBy(8.dp)) {
                        Button({ actions.save(e.copy(status = Status.DONE), "اتسجّلت") }) { Text("صليت بيها") }
                        OutlinedButton({ actions.save(e.copy(status = Status.BACKLOG, date = ""), "رجعت لقايمة الانتظار") }) { Text("رجّعها لقايمة الانتظار") }
                    }
                }
            }
        }
        item { RamadanCard(ui, q, openRamadan) }
        for (p in Prayer.daily) {
            val list = ui.entries.filter { it.prayer == p && it.day == t && (it.status == Status.DONE || it.status == Status.PLANNED) }
            if (list.isEmpty() && planner.slots(t, p).isEmpty()) continue
            item(p.id) { PrayerPanel(p, list, ui, q, planner, actions, add, edit, pray, onMushaf, openMosque) }
        }
        if (next.isEmpty()) item {
            Panel(onClick = openCalendar) {
                Text("خطط للأيام الجاية", style = MaterialTheme.typography.titleMedium)
                Text("سكّن اللي في قايمة الانتظار في الكالندر.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            item { Row(verticalAlignment = Alignment.CenterVertically) { Box(Modifier.weight(1f)) { Section("الجاي") }; TextButton(openCalendar) { Text("افتح الكالندر") } } }
            items(next.take(9), { it.id }) { e ->
                Panel(onClick = { onMushaf(e) }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("${Dates.relative(e.day!!, t)}، ${e.prayer.label}", color = e.prayer.color(), style = MaterialTheme.typography.labelLarge)
                            EntryBody(e, q)
                        }
                        EntryMenu(e, actions, { edit(e) }, onMushaf = { onMushaf(e) })
                    }
                }
            }
        }
        item {
            Panel(Modifier.padding(top = 4.dp), onClick = openBacklog) {
                Text("في قايمة الانتظار ${counted(backlog.size, "مقطع واحد", "مقطعين", "مقاطع", "مقطع").let { if (backlog.isEmpty()) "ولا مقطع" else it }}", style = MaterialTheme.typography.titleMedium)
                val r = backlog.count { it.review }; val i = backlog.count { !it.complete }
                val parts = listOfNotNull(
                    if (r > 0) "${ar(r)} محتاج مراجعة حفظ" else null, if (i > 0) "${ar(i)} ناقص تحديد" else null,
                )
                if (parts.isNotEmpty()) Text(parts.joinToString("، و"), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        item("footer") { footer() }
    }
}

@Composable
private fun PrayerPanel(p: Prayer, list: List<Entry>, ui: UiState, q: Quran, planner: Planner, actions: Actions, add: (Entry) -> Unit, edit: (Entry) -> Unit, pray: (Entry) -> Unit, onMushaf: (Entry) -> Unit, openMosque: (Mosque) -> Unit) {
    val dim = MaterialTheme.colorScheme.onSurfaceVariant
    val last = ui.entries.filter { it.prayer == p && it.status == Status.DONE && it.day != null && it.day!! < ui.today }.maxByOrNull { it.date }
    Panel {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(p.label, color = p.color(), style = MaterialTheme.typography.titleLarge)
                planner.adhan(ui.today, p)?.let { a ->
                    val slots = planner.slots(ui.today, p)
                    Text("الأذان ${Times.text(a)}" + (slots.singleOrNull()?.let(planner::windowText)?.let { "، و$it" } ?: ""), color = dim, style = MaterialTheme.typography.bodyMedium)
                    if (slots.size > 1) for (s in slots) planner.windowText(s)?.let { Text("${s.mosque.name}: $it", color = dim, style = MaterialTheme.typography.bodySmall) }
                }
            }
            if (list.isEmpty()) FilledTonalButton({ add(Entry(prayer = p, surah = 0, date = ui.today.toString(), status = Status.DONE)) }) { Text("سجّل") }
        }
        for (e in list) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                EntryBody(e, q, Modifier.weight(1f).clip(MaterialTheme.shapes.small).clickable { onMushaf(e) }.padding(vertical = 4.dp))
                EntryMenu(e, actions, { edit(e) }, onMushaf = { onMushaf(e) })
            }
            if (e.status == Status.PLANNED) planner.slotOf(e)?.let { s ->
                val late = planner.late(e, s)
                planner.timeText(e, s)?.let { Text(it + if (late > 0) "، بعد معادك بـ${minutes(late)}" else "", color = if (late > 0) MaterialTheme.colorScheme.error else dim, style = MaterialTheme.typography.bodyMedium) }
            }
            if (e.status == Status.PLANNED) Row(Modifier.fillMaxWidth().padding(top = 6.dp), Arrangement.spacedBy(8.dp)) {
                Button({ actions.save(e.copy(status = Status.DONE), "اتسجّلت") }, Modifier.weight(1f)) { Icon(Icons.Default.Check, null); Spacer(Modifier.width(6.dp)); Text("صليت بيها") }
                if (e.from > 0) OutlinedButton({ pray(e) }) { Text("وضع الصلاة") }
            }
        }
        if (list.isEmpty()) Text(
            last?.let { "آخر مرة: ${it.title(q)}، ${Dates.ago(it.day!!, ui.today)}" } ?: "لسه مفيش حاجة متسجلة",
            color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium,
        )
        // مرة واحدة: لحد ما يكتب إقامة الفجر
        if (p == Prayer.FAJR && planner.adhan(ui.today, p) != null && planner.mosques.none { it.of(p).iqama >= 0 })
            TextButton({ openMosque(planner.slots(ui.today, p).firstOrNull()?.mosque ?: planner.main) }) { Text("اكتب الإقامة، وأحسب لك معاك وقت قد إيه") }
    }
}

@Composable
private fun UpdateCard(r: Release, progress: Float?, actions: Actions) {
    Column(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).background(MaterialTheme.colorScheme.primaryContainer).padding(14.dp)) {
        val on = MaterialTheme.colorScheme.onPrimaryContainer
        Text("فيه تحديث جديد" + if (r.name.isNotBlank()) ": \u2066${r.name}\u2069" else "", color = on, style = MaterialTheme.typography.titleMedium)
        if (r.notes.isNotBlank()) Text(r.notes, color = on, style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(8.dp))
        if (progress != null) {
            LinearProgressIndicator({ progress }, Modifier.fillMaxWidth())
            Text("بينزل ${ar((progress * 100).toInt())}٪", color = on, style = MaterialTheme.typography.bodySmall)
        } else Button({ actions.startUpdate() }) { Text("حدّث دلوقتي") }
    }
}

// ---------- السجل ----------
@Composable
private fun <T> Chips(options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 4.dp), Arrangement.spacedBy(8.dp)) {
        for ((v, l) in options) FilterChip(v == selected, { onSelect(v) }, { Text(l) })
    }
}

@Composable
fun LogScreen(ui: UiState, q: Quran, planner: Planner, actions: Actions, edit: (Entry) -> Unit, onMushaf: (Entry) -> Unit, modifier: Modifier) {
    var filter by rememberSaveable { mutableStateOf<Prayer?>(null) }
    val done = ui.entries.filter { it.status == Status.DONE && it.day != null }
    val list = done.filter { filter == null || it.prayer == filter }.sortedWith(compareByDescending<Entry> { it.date }.thenByDescending { it.prayer.ordinal }.thenByDescending { it.createdAt })
    LazyColumn(modifier, contentPadding = listPad, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { Chips(listOf<Pair<Prayer?, String>>(null to "الكل ${ar(done.size)}") + (Prayer.daily + Prayer.ramadan.filter { p -> done.any { it.prayer == p } }).map { p -> p to "${p.label} ${ar(done.count { it.prayer == p })}" }, filter) { filter = it } }
        if (list.isEmpty()) item { Empty("لسه مفيش قراءة متسجلة هنا. سجّل أول واحدة من الزرار اللي تحت.") }
        items(list, { it.id }) { e ->
            val d = e.day!!
            Panel(onClick = { onMushaf(e) }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.width(66.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(Dates.weekday(d), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(ar(d.dayOfMonth), style = MaterialTheme.typography.headlineSmall, color = e.prayer.color())
                        Text(Dates.month(d), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(e.hijri(ui.settings.hijriShift), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        if (planner.mosques.size > 1) Text(planner.mosqueOf(e).name, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
                        EntryBody(e, q, showPrayer = filter == null)
                    }
                    EntryMenu(e, actions, { edit(e) }, copy = { toBacklog(it, actions) }, onMushaf = { onMushaf(e) })
                }
            }
        }
    }
}

private fun toBacklog(e: Entry, actions: Actions) {
    val now = System.currentTimeMillis()
    actions.save(e.copy(id = Entry.newId(), status = Status.BACKLOG, date = "", createdAt = now), "اتضاف لقايمة الانتظار")
}

@Composable
private fun Empty(text: String) = Text(text, Modifier.fillMaxWidth().padding(vertical = 40.dp, horizontal = 24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)

// ---------- قايمة الانتظار ----------
@Composable
fun BacklogScreen(ui: UiState, q: Quran, actions: Actions, add: (Entry) -> Unit, edit: (Entry) -> Unit, onMushaf: (Entry) -> Unit, modifier: Modifier) {
    var filter by rememberSaveable { mutableStateOf("all") }
    val state = rememberLazyListState(); val scope = rememberCoroutineScope()
    var dating by remember { mutableStateOf<Entry?>(null) }
    val back = ui.entries.filter { it.status == Status.BACKLOG }
    val saved = ui.entries.filter { it.status == Status.SAVED }
    val list = (when (filter) { "all" -> back; "saved" -> saved; else -> back.filter { it.prayer.id == filter || it.prayer == Prayer.ANY } }).inMushafOrder(q)
    // الأجزاء بترتيب المصحف، على حسب أول آية في الركعة الأولى
    val groups = list.groupBy { q.juz(it.surah, it.startAyah(q)) }.toList()
    val rowOf = HashMap<Int, Int>().apply { var i = if (groups.size > 1) 3 else 2; for ((j, l) in groups) { put(j, i); i += l.size + 1 } }
    LazyColumn(modifier, state, contentPadding = listPad, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { Text("اللي ناوي تصلي بيه، بترتيب المصحف", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium) }
        item {
            Chips(listOf("all" to "الكل ${ar(back.size)}") + (Prayer.daily + Prayer.ramadan.filter { p -> back.any { it.prayer == p } }).map { p -> p.id to "${p.label} ${ar(back.count { it.prayer == p || it.prayer == Prayer.ANY })}" } + ("saved" to "المفضلة ${ar(saved.size)}"), filter) { filter = it }
        }
        if (list.isEmpty()) item { Empty(if (filter == "saved") "المفضلة فاضية. من شاشة التعديل اختار «مفضلة»." else "مفيش حاجة هنا. ضيف مقطع ناوي تصلي بيه.") }
        if (groups.size > 1) item {
            Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
                Text("الجزء", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
                for ((j, _) in groups) Box(
                    Modifier.size(38.dp).clip(androidx.compose.foundation.shape.CircleShape).background(MaterialTheme.colorScheme.primaryContainer).clickable { scope.launch { state.animateScrollToItem(rowOf.getValue(j)) } }, Alignment.Center,
                ) { Text(ar(j), color = MaterialTheme.colorScheme.onPrimaryContainer, style = MaterialTheme.typography.labelLarge) }
            }
        }
        for ((j, part) in groups) {
        item("juz$j") {
            Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("الجزء ${ar(j)}", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.width(8.dp)); HorizontalDivider(Modifier.weight(1f), color = MaterialTheme.colorScheme.outlineVariant)
            }
        }
        items(part, { it.id }) { e ->
            Panel(onClick = { onMushaf(e) }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    EntryBody(e, q, Modifier.weight(1f), showPrayer = filter == "all" || filter == "saved")
                    if (e.status == Status.SAVED) EntryMenu(e, actions, { edit(e) }, copy = { toBacklog(it, actions) }, onMushaf = { onMushaf(e) })
                    else EntryMenu(e, actions, { edit(e) }, onDate = { dating = e }, onMushaf = { onMushaf(e) })
                }
                if (e.status == Status.BACKLOG) FlowRow(Modifier.padding(top = 8.dp), Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton({ dating = e }) { Text("سكّنه في يوم") }
                    TextButton({
                        if (e.prayer == Prayer.ANY) add(e.copy(status = Status.DONE, date = ui.today.toString(), prayer = prayerNow()))
                        else actions.save(e.copy(status = Status.DONE, date = ui.today.toString()), "اتسجّل في ${e.prayer.label} النهارده")
                    }) { Text("صليت بيه النهارده") }
                }
            }
        }
        }
    }
    dating?.let { e ->
        DayPicker(ui.today, { d ->
            val st = if (d < ui.today) Status.DONE else Status.PLANNED
            if (e.prayer == Prayer.ANY) add(e.copy(status = st, date = d.toString(), prayer = Prayer.MAGHRIB))
            else actions.save(e.copy(status = st, date = d.toString()), if (st == Status.DONE) "اتسجّل ${Dates.full(d)}" else "اتسكّن ${Dates.relative(d, ui.today)}")
        }, { dating = null })
    }
}

// ---------- الإعدادات ----------
/** الترتيب الموحّد في كل تطبيقاتنا (claude/family-ui.md §1.3) */
@Composable
fun SettingsScreen(ui: UiState, q: Quran, planner: Planner, actions: Actions, openMosque: (Mosque, Boolean) -> Unit, openPublisher: () -> Unit, openAbout: () -> Unit, openHadiths: () -> Unit, openSeasons: () -> Unit, mushaf: MushafText?, modifier: Modifier) {
    val st = ui.settings
    val ctx = LocalContext.current
    val feedback = LocalFeedback.current
    var confirm by remember { mutableStateOf<String?>(null) }
    val picker = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.GetContent()) { it?.let(actions::readImport) }
    val dim = MaterialTheme.colorScheme.onSurfaceVariant
    LazyColumn(modifier.testTag("settings"), contentPadding = listPad, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Row(Modifier.height(IntrinsicSize.Max).padding(top = 4.dp), Arrangement.spacedBy(10.dp)) {
                Shortcut("ابعت رأيك", R.drawable.ic_chat, Modifier.weight(1f).fillMaxHeight(), feedback)
                Shortcut("تطبيقاتنا", R.drawable.ic_apps, Modifier.weight(1f).fillMaxHeight(), openPublisher)
            }
        }
        if (ui.cloud.oldRules) item { RulesCard() }
        item {
            Panel {
                Text("المساجد", style = MaterialTheme.typography.titleMedium)
                Text("أطوال كل صلاة وأيامها وتفضيلاتك فيها.", color = dim, style = MaterialTheme.typography.bodyMedium)
                for (x in planner.mosques) Row(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).clickable { openMosque(x, false) }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(x.name, style = MaterialTheme.typography.titleSmall)
                        Text(Prayer.daily.filter { x.of(it).days.isNotEmpty() }.joinToString("، ") { it.label }.ifEmpty { "من غير صلوات" }, color = dim, style = MaterialTheme.typography.bodySmall)
                    }
                    Icon(Icons.Default.Edit, "عدّل ${x.name}", tint = MaterialTheme.colorScheme.primary)
                }
                // المسجد الجديد يبدأ من غير أيام، عشان ما يزاحمش الأساسي في الكالندر
                OutlinedButton({
                    val now = System.currentTimeMillis()
                    openMosque(Mosque(id = Entry.newId(), name = "", prefs = planner.main.prefs.mapValues { it.value.copy(days = emptySet()) }, order = now), true)
                }) { Text("ضيف مسجد") }
            }
        }
        item { TimesPanel(st, planner, ui, actions) }
        item { MushafPanel(ui, actions) }
        item { LinkPanel(ui, actions) }
        item { GoRow("المواسم والمناسبات والتاريخ الهجري", null, openSeasons) }
        if (ui.hadiths.isNotEmpty()) item { GoRow("أحاديث للإمام", null, openHadiths) }
        item {
            Panel {
                Text("بياناتك", style = MaterialTheme.typography.titleMedium)
                Text(if (ui.guest) "محفوظة على الموبايل ده بس. صدّر نسخة كل فترة، أو ادخل بحسابك." else "محفوظة على حسابك. الملف ده نسخة زيادة عندك.", color = dim, style = MaterialTheme.typography.bodyMedium)
                Row(Modifier.padding(top = 6.dp), Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton({ picker.launch("*/*") }) { Text("استورد ملف") }
                    OutlinedButton({ actions.export(ctx) }) { Text("صدّر نسخة") }
                }
            }
        }
        item {
            Panel {
                Text("المظهر", style = MaterialTheme.typography.titleMedium)
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(top = 6.dp)) {
                    ThemeMode.entries.forEachIndexed { i, m ->
                        SegmentedButton(ui.theme == m, { actions.setTheme(m) }, SegmentedButtonDefaults.itemShape(i, ThemeMode.entries.size), icon = {}) { Text(m.label, maxLines = 1) }
                    }
                }
            }
        }
        item {
            Panel {
                Text("الحساب", style = MaterialTheme.typography.titleMedium)
                if (ui.guest) {
                    Text("لو دخلت، اللي سجلته هنا يتنقل لحسابك وتلاقيه على أي موبايل.", color = dim, style = MaterialTheme.typography.bodyMedium)
                    Button({ actions.signIn(ctx) }, Modifier.padding(top = 6.dp), enabled = !ui.signingIn) { Text(if (ui.signingIn) "بيدخل…" else "ادخل بحساب جوجل") }
                    ui.signInError?.let { Text(it, Modifier.padding(top = 4.dp), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }
                } else {
                    Text(ui.account?.email.orEmpty(), color = dim, style = MaterialTheme.typography.bodyMedium)
                    TextButton({ confirm = "out" }, contentPadding = PaddingValues(0.dp)) { Text("اخرج من الحساب") }
                }
            }
        }
        if (ui.update != null) item { UpdateCard(ui.update, ui.updateProgress, actions) }
        item {
            Panel {
                Text("التطبيق", style = MaterialTheme.typography.titleMedium)
                FilledTonalButton({ actions.checkUpdate() }, Modifier.padding(top = 6.dp), enabled = !ui.checkingUpdate) { Text(if (ui.checkingUpdate) "بيدوّر…" else "شوف لو فيه تحديث") }
                Text("الإصدار \u2066${ui.version}\u2069", color = dim, style = MaterialTheme.typography.bodySmall)
                Row(Modifier.fillMaxWidth().padding(top = 8.dp).toggleable(ui.beta, role = Role.Switch) { actions.setBeta(it) }, verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("النسخ التجريبية", style = MaterialTheme.typography.bodyLarge)
                        Text("تحديثات بتوصلك قبل الناس، وممكن يبقى فيها غلط.", color = dim, style = MaterialTheme.typography.bodySmall)
                    }
                    Switch(ui.beta, null)
                }
                TextButton({ actions.showIntro() }, contentPadding = PaddingValues(0.dp)) { Text("اشرح لي التطبيق") }
                TextButton(openAbout, contentPadding = PaddingValues(0.dp)) { Text("عن الناشر") }
                TextButton({
                    val i = android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain")
                        .putExtra(android.content.Intent.EXTRA_TEXT, "مشهود، رفيق الإمام في اختيار الآيات:\n${Updater.PAGE}")
                    ctx.startActivity(android.content.Intent.createChooser(i, null))
                }, contentPadding = PaddingValues(0.dp)) { Text("ابعت التطبيق لحد") }
            }
        }
        item {
            TextButton({ confirm = "delete" }, enabled = !ui.deleting, colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)) {
                Text(if (ui.deleting) "بيمسح…" else if (ui.guest) "امسح كل بياناتي" else "امسح حسابي وكل بياناتي")
            }
        }
        item {
            Column(Modifier.fillMaxWidth().padding(top = 18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                androidx.compose.foundation.Image(androidx.compose.ui.res.painterResource(R.drawable.ic_logo), null, Modifier.size(52.dp, 59.dp))
                NameAyah(mushaf, Modifier.padding(top = 8.dp))
            }
        }
    }
    confirm?.let { c ->
        val out = c == "out"
        AlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text(if (out) "تخرج من الحساب؟" else "تمسح كل حاجة؟") },
            text = {
                Text(when {
                    !out && ui.guest -> "السجل وقايمة الانتظار والمفضلة هيتمسحوا من على الموبايل، ومش هيرجعوا. لو عايز نسخة، صدّرها الأول."
                    !out -> "السجل وقايمة الانتظار والمفضلة هيتمسحوا من حسابك نهائي، ومش هيرجعوا. لو عايز نسخة، صدّرها الأول."
                    ui.cloud.pending > 0 -> "فيه ${counted(ui.cloud.pending, "حاجة واحدة", "حاجتين", "حاجات", "حاجة")} لسه ما وصلتش لحسابك. افتح النت دقيقة قبل ما تخرج."
                    else -> "بياناتك محفوظة على حسابك، وهترجع لما تدخل تاني."
                })
            },
            confirmButton = { TextButton({ confirm = null; if (out) actions.signOut(ctx) else actions.deleteAccount(ctx) }) { Text(if (out) "اخرج" else "امسح نهائي") } },
            dismissButton = { TextButton({ confirm = null }) { Text("إلغاء") } },
        )
    }
}

@Composable
private fun Shortcut(title: String, icon: Int, modifier: Modifier, onClick: () -> Unit) = Panel(modifier, onClick) {
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(androidx.compose.ui.res.painterResource(icon), null, tint = MaterialTheme.colorScheme.primary)
        Text(title, Modifier.padding(top = 4.dp), style = MaterialTheme.typography.titleSmall, textAlign = TextAlign.Center)
    }
}

/** حالة خطوط المصحف على الموبايل، محسوبة من الملفات نفسها (§1.6) */
@Composable
private fun MushafPanel(ui: UiState, actions: Actions) = Panel {
    val dim = MaterialTheme.colorScheme.onSurfaceVariant
    val n = ui.fonts; val all = MushafText.PAGES
    Text("المصحف", style = MaterialTheme.typography.titleMedium)
    when {
        n >= all -> Text("المصحف كله على موبايلك ✓", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodyMedium)
        ui.fontsLoading -> {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("${ar(n)} من ${ar(all)}", Modifier.weight(1f), color = dim, style = MaterialTheme.typography.bodyMedium)
                TextButton({ actions.stopDownload() }) { Text("وقّف") }
            }
            LinearProgressIndicator({ n / all.toFloat() }, Modifier.fillMaxWidth())
        }
        else -> {
            Text(if (n == 0) "نزّله مرة واحدة، ٨٥ ميجا، وتقرا فيه في أي وقت." else "نزل ${ar(n)} من ${ar(all)}", color = dim, style = MaterialTheme.typography.bodyMedium)
            FilledTonalButton({ actions.downloadMushaf() }, Modifier.padding(top = 6.dp)) { Text(if (n == 0) "نزّل المصحف كله" else "كمّل") }
        }
    }
}

/** المواسم والمناسبات والتاريخ الهجري في صفحة لوحدها */
@Composable
fun SeasonsScreen(ui: UiState, q: Quran, actions: Actions, onClose: () -> Unit) {
    androidx.activity.compose.BackHandler(onBack = onClose)
    val st = ui.settings; val dim = MaterialTheme.colorScheme.onSurfaceVariant
    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing, containerColor = MaterialTheme.colorScheme.background,
        topBar = { AppBar(onBack = onClose) { BarTitle("المواسم والمناسبات") } },
    ) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad).consumeWindowInsets(pad), contentPadding = PaddingValues(16.dp, 4.dp, 16.dp, 32.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                Panel {
                    Text("طول الصلاة في الموسم", style = MaterialTheme.typography.titleMedium)
                    Text("دلوقتي ${if (st.winter(ui.today)) "شتوي" else "صيفي"}. التلقائي بيمشي مع التوقيت الصيفي.", color = dim, style = MaterialTheme.typography.bodyMedium)
                    Chips(SeasonMode.entries.map { it to it.label }, st.season) { actions.saveSettings(st.copy(season = it)) }
                }
            }
            item { OccasionsPanel(st, q, actions) }
            item {
                Panel {
                    Text("التاريخ الهجري", style = MaterialTheme.typography.titleMedium)
                    Text("النهارده ${Dates.hijri(ui.today, ui.settings.hijriShift, true)}. لو الرؤية عندكم فرقت، عدّله.", color = dim, style = MaterialTheme.typography.bodyMedium)
                    Chips(listOf(-1 to "ناقص يوم", 0 to "أم القرى", 1 to "زايد يوم"), ui.settings.hijriShift) { actions.saveSettings(st.copy(hijriShift = it)) }
                }
            }
        }
    }
}

@Composable
private fun OccasionsPanel(st: Settings, q: Quran, actions: Actions) {
    var picking by remember { mutableStateOf(false) }
    val dim = MaterialTheme.colorScheme.onSurfaceVariant
    Panel {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("الجمعة والمناسبات", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            Switch(st.occasions, { actions.saveSettings(st.copy(occasions = it)) })
        }
        Text("اقتراحات تظهر في الكالندر في الخانة الفاضية، والاختيار ليك.", color = dim, style = MaterialTheme.typography.bodyMedium)
        if (st.occasions) {
            Text("فجر الجمعة", Modifier.padding(top = 8.dp), style = MaterialTheme.typography.titleSmall)
            val other = st.friday !in listOf(0, Settings.SAJDAH, Settings.KAHF)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(st.friday == Settings.SAJDAH, { actions.saveSettings(st.copy(friday = Settings.SAJDAH)) }, { Text("السجدة والإنسان") })
                FilterChip(st.friday == Settings.KAHF, { actions.saveSettings(st.copy(friday = Settings.KAHF)) }, { Text("مقطع من الكهف") })
                FilterChip(other, { picking = true }, { Text(if (other) "مقطع من ${q.surah(st.friday).name}" else "سورة تانية") })
                FilterChip(st.friday == 0, { actions.saveSettings(st.copy(friday = 0)) }, { Text("من غير اقتراح") })
            }
            Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("ليلة الإسراء والمعراج", style = MaterialTheme.typography.titleSmall)
                    Text("مقطع من سورة الإسراء ليلة ٢٧ رجب. تحديد الليلة وتخصيصها عليهم خلاف، فمقفولة لحد ما تفتحها.", color = dim, style = MaterialTheme.typography.bodySmall)
                }
                Switch(st.isra, { actions.saveSettings(st.copy(isra = it)) })
            }
        }
    }
    if (picking) androidx.compose.ui.window.Dialog({ picking = false }, androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
        SurahPicker(q, "سورة فجر الجمعة", emptyList(), short = false, onClose = { picking = false }) { actions.saveSettings(st.copy(friday = it)); picking = false }
    }
}

/** المدينة وسرعة القراءة: منهم بيتحسب كل مقطع هياخد قد إيه */
@Composable
private fun TimesPanel(st: Settings, planner: Planner, ui: UiState, actions: Actions) {
    var picking by remember { mutableStateOf(false) }
    val dim = MaterialTheme.colorScheme.onSurfaceVariant; val pace = planner.pace
    // نسخة محلية عشان الكتابة ما تستناش الرجوع من الحفظ
    var x by remember(st) { mutableStateOf(st) }
    fun set(n: Settings) { x = n; actions.saveSettings(n) }
    Panel {
        Text("المواعيد وسرعتك", style = MaterialTheme.typography.titleMedium)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(planner.city?.let { c -> "${c.name}: " + Prayer.daily.mapNotNull { p -> planner.adhan(ui.today, p)?.let { "${p.label} ${Times.text(it)}" } }.joinToString("، ") } ?: "اختار مدينتك عشان المواعيد", Modifier.weight(1f), color = dim, style = MaterialTheme.typography.bodyMedium)
            TextButton({ picking = true }) { Text("غيّر المدينة") }
        }
        Text("الإقامة والمعاد اللي تخلص قبله بيتكتبوا في إعدادات كل مسجد.", color = dim, style = MaterialTheme.typography.bodySmall)
        Text("لو صليت ركعتين قريت فيهم", Modifier.padding(top = 10.dp), style = MaterialTheme.typography.titleSmall)
        Chips((listOf(1f, 1.5f, 2f, 2.5f, 3f) + x.samplePages).distinct().sorted().map { it to pagesText(it) }, x.samplePages) { set(x.copy(samplePages = it)) }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            NumberField("الصلاة كلها (دقايق)", x.sampleMin.toInt(), Modifier.weight(1f)) { set(x.copy(sampleMin = it.coerceAtMost(240).toFloat())) }
            NumberField("منها غير القراءة", x.fixedMin.toInt(), Modifier.weight(1f)) { if (it in 1..30) set(x.copy(fixedMin = it.toFloat())) }
        }
        Text("«غير القراءة» يعني الفاتحة والركوع والسجود والتشهد في الركعتين.", Modifier.padding(top = 4.dp), color = dim, style = MaterialTheme.typography.bodySmall)
        val sec = Math.round(pace.page); val rate = "الصفحة في ${ar(sec / 60)}:${ar((sec % 60).toString().padStart(2, '0'))} دقيقة"
        val bad = x.sampleMin > 0 && x.sampleMin * 60 <= x.fixedMin * 60 + 20 * x.samplePages
        Text(
            when {
                bad -> "وقت الصلاة كلها لازم يبقى أكبر من اللي غير القراءة"
                pace.known -> "سرعتك: $rate" + if (pace.samples > 1) "، من ${counted(pace.samples, "صلاة", "صلاتين", "صلوات", "صلاة")}" else ""
                else -> "دلوقتي بحسب بتقدير عام: $rate. اكتب أرقامك عشان يبقى حسابك إنت."
            }, Modifier.padding(top = 6.dp), color = if (bad) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodyMedium,
        )
    }
    if (picking) androidx.compose.ui.window.Dialog({ picking = false }) {
        Column(Modifier.fillMaxWidth().heightIn(max = 560.dp).clip(MaterialTheme.shapes.large).background(MaterialTheme.colorScheme.surface).padding(16.dp)) {
            Text("مدينتك", style = MaterialTheme.typography.titleLarge)
            LazyColumn(Modifier.padding(top = 6.dp)) {
                items(Cities.all, { it.id }) { c ->
                    Row(Modifier.fillMaxWidth().clickable { set(x.copy(city = c.id)); picking = false }.padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(c.name, Modifier.weight(1f)); if (c.id == planner.city?.id) Icon(Icons.Default.Check, "المختارة", tint = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }
    }
}

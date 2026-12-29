package com.mashhood.app

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import java.time.LocalDate

/** سحب مقطع من قايمة الانتظار أو من خانة لخانة. المواقع كلها بالنسبة لجذر الشاشة. */
private class Drag {
    var entry by mutableStateOf<Entry?>(null)
    var at by mutableStateOf(Offset.Zero)
    val slots = mutableStateMapOf<String, Pair<Planner.Slot, Rect>>()
    val target: Planner.Slot? get() = if (entry == null) null else slots.values.firstOrNull { it.second.contains(at) }?.first
}

private fun Planner.Slot.key() = "$day/${prayer.id}/${mosque.id}"

@Composable
private fun Modifier.draggable(e: Entry, drag: Drag, onDrop: (Entry, Planner.Slot) -> Unit): Modifier {
    val haptic = LocalHapticFeedback.current
    var coords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val current by rememberUpdatedState(e); val drop by rememberUpdatedState(onDrop)
    return this.onGloballyPositioned { coords = it }.pointerInput(e.id) {
        detectDragGesturesAfterLongPress(
            onDragStart = { o ->
                coords?.takeIf { it.isAttached }?.let { drag.at = it.localToRoot(o); drag.entry = current; haptic.performHapticFeedback(HapticFeedbackType.LongPress) }
            },
            onDrag = { change, by -> change.consume(); drag.at += by },
            onDragEnd = { val t = drag.target; val x = drag.entry; drag.entry = null; if (t != null && x != null) drop(x, t) },
            onDragCancel = { drag.entry = null },
        )
    }
}

@Composable
fun CalendarScreen(ui: UiState, q: Quran, planner: Planner, actions: Actions, edit: (Entry, Boolean) -> Unit, onMushaf: (Entry) -> Unit, onPray: (Entry) -> Unit, onRamadan: () -> Unit, modifier: Modifier) {
    var weekDay by rememberSaveable { mutableStateOf(weekStart(ui.today).toString()) }
    val start = LocalDate.parse(weekDay)
    var month by rememberSaveable { mutableStateOf(false) }
    val drag = remember { Drag() }
    var choosing by remember { mutableStateOf<Planner.Slot?>(null) }
    var opened by remember { mutableStateOf<Pair<String, Planner.Slot>?>(null) }
    var clash by remember { mutableStateOf<Triple<Entry, Planner.Slot, Entry>?>(null) }
    var rootAt by remember { mutableStateOf(Offset.Zero) }
    val shift = ui.settings.hijriShift

    fun put(e: Entry, s: Planner.Slot) {
        val x = planner.place(e, s, ui.today)
        actions.save(x, if (x.status == Status.DONE) "اتسجّل في ${s.prayer.label} ${Dates.relative(s.day, ui.today)}" else "اتسكّن في ${s.prayer.label} ${Dates.relative(s.day, ui.today)}")
    }
    fun drop(e: Entry, s: Planner.Slot) {
        val there = planner.inSlot(s.day, s.prayer, s.mosque)
        if (there.any { it.id == e.id }) return
        val planned = there.firstOrNull { it.status == Status.PLANNED }
        if (planned != null) clash = Triple(e, s, planned) else put(e, s)
    }

    Box(modifier.onGloballyPositioned { rootAt = it.positionInRoot() }) {
        Column(Modifier.fillMaxSize()) {
            Column(Modifier.padding(horizontal = 16.dp)) {
                Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        val mid = start.plusDays(3)
                        Text(Dates.monthYear(mid), style = MaterialTheme.typography.headlineSmall)
                        Text(hijriTitle(if (month) mid.withDayOfMonth(1) else start, if (month) mid.withDayOfMonth(mid.lengthOfMonth()) else start.plusDays(6), shift),
                            color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                    }
                    fun move(n: Long) {
                        weekDay = (if (month) weekStart(start.plusDays(3).withDayOfMonth(15).plusMonths(n)) else start.plusDays(7 * n)).toString()
                    }
                    IconButton({ move(-1) }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, if (month) "الشهر اللي فات" else "الأسبوع اللي فات") }
                    IconButton({ move(1) }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, if (month) "الشهر الجاي" else "الأسبوع الجاي") }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    FilterChip(!month, { month = false }, { Text("أسبوع") })
                    FilterChip(month, { month = true }, { Text("شهر") })
                    AssistChip(onRamadan, { Text("خطة رمضان") })
                    if (start != weekStart(ui.today)) AssistChip({ weekDay = weekStart(ui.today).toString() }, { Text("ارجع للنهارده") })
                }
                Text(summary(ui, planner), Modifier.padding(vertical = 2.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            }
            if (ui.cloud.oldRules) RulesCard(actions, Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
            if (month) MonthGrid(start.plusDays(3), ui, planner, Modifier.weight(1f)) { d -> weekDay = weekStart(d).toString(); month = false }
            else {
                val list = rememberLazyListState(initialFirstVisibleItemIndex = if (start == weekStart(ui.today)) (ui.today.toEpochDay() - start.toEpochDay()).toInt() else 0)
                var listAt by remember { mutableStateOf(Rect.Zero) }
                LaunchedEffect(weekDay) { if (start != weekStart(ui.today)) list.scrollToItem(0) }
                // لما الصباع يقرب من الطرف واحنا ساحبين، القايمة تتحرك
                LaunchedEffect(drag.entry != null) {
                    while (drag.entry != null) {
                        val y = drag.at.y; val edge = 70f * 2
                        if (listAt.contains(drag.at)) when { y < listAt.top + edge -> list.scrollBy(-22f); y > listAt.bottom - edge -> list.scrollBy(22f) }
                        delay(16)
                    }
                }
                LazyColumn(
                    Modifier.weight(1f).onGloballyPositioned { listAt = it.boundsInRoot() }.testTag("week"), list,
                    PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items((0L..6L).map { start.plusDays(it) }, { it.toString() }) { d ->
                        DayCard(d, ui, q, planner, drag, onEmpty = { choosing = it }, onEntry = { e, s -> opened = e.id to s }, onDrop = ::drop, onOccasion = { o, s -> put(o.entry.copy(id = Entry.newId()), s) })
                    }
                }
            }
            if (!month) BacklogTray(ui, q, drag, ::drop, onMushaf)
        }
        drag.entry?.let { e ->
            val p = drag.at - rootAt
            Box(Modifier.align(AbsoluteAlignment.TopLeft).absoluteOffset { IntOffset((p.x - 90.dp.toPx()).toInt(), (p.y - 64.dp.toPx()).toInt()) }) {
                Text(
                    e.title(q),
                    Modifier.width(180.dp).shadow(8.dp, MaterialTheme.shapes.small).background(MaterialTheme.colorScheme.primary, MaterialTheme.shapes.small).padding(10.dp),
                    color = MaterialTheme.colorScheme.onPrimary, style = MaterialTheme.typography.titleSmall, textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }

    choosing?.let { s -> SlotSheet(s, ui, q, planner, onDismiss = { choosing = null }, onPick = { put(it, s); choosing = null }) { e -> choosing = null; edit(e, true) } }
    opened?.let { (id, s) ->
        val e = ui.entries.firstOrNull { it.id == id }
        if (e == null) opened = null
        else EntrySheet(e, s, ui, q, planner, actions, onDismiss = { opened = null }, onEdit = { opened = null; edit(e, false) }, onMushaf = { opened = null; onMushaf(e) }, onPray = { opened = null; onPray(e) })
    }
    clash?.let { (e, s, old) ->
        AlertDialog(
            onDismissRequest = { clash = null },
            title = { Text("الخانة فيها ${old.title(q)}") },
            text = { Text(if (e.status == Status.PLANNED) "تبدّلهم مع بعض، ولا تخلّي الاتنين في نفس الصلاة؟" else "ترجّعه لقايمة الانتظار وتحط ${e.title(q)} مكانه؟") },
            confirmButton = {
                TextButton({
                    val from = e.day
                    if (e.status == Status.PLANNED && from != null) actions.save(planner.place(old, Planner.Slot(from, e.prayer, planner.mosqueOf(e)), ui.today))
                    else actions.save(old.copy(status = Status.BACKLOG, date = ""))
                    put(e, s); clash = null
                }) { Text(if (e.status == Status.PLANNED) "بدّلهم" else "حطه مكانه") }
            },
            dismissButton = { Row { TextButton({ clash = null }) { Text("إلغاء") }; TextButton({ put(e, s); clash = null }) { Text("خلّي الاتنين") } } },
        )
    }
}

private fun hijriTitle(a: LocalDate, b: LocalDate, shift: Int): String {
    val x = Dates.hijriMonthYear(a, shift); val y = Dates.hijriMonthYear(b, shift)
    return if (x == y) x else "${x.substringBeforeLast(' ')} / $y"
}

private fun summary(ui: UiState, p: Planner): String {
    val back = ui.entries.filter { it.status == Status.BACKLOG }; val review = back.count { it.review }; val days = p.plannedDays(ui.today)
    return listOfNotNull(
        if (days == 0) "لسه مفيش أيام متخططة" else "متخطط ${counted(days, "يوم", "يومين", "أيام", "يوم")}",
        "في قايمة الانتظار ${ar(back.size)}" + if (review > 0) "، منهم ${ar(review)} محتاج مراجعة" else "",
    ).joinToString("، و").replace("، وفي", "، وفي")
}

@Composable
fun RulesCard(actions: Actions, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).background(MaterialTheme.colorScheme.errorContainer).padding(14.dp)) {
        Text("انشر قواعد الحماية الجديدة", color = MaterialTheme.colorScheme.onErrorContainer, style = MaterialTheme.typography.titleMedium)
        Text("السجل والتسكين شغالين. المساجد والإعدادات مش هتتحفظ غير لما القواعد تتنشر على Firestore.", color = MaterialTheme.colorScheme.onErrorContainer, style = MaterialTheme.typography.bodyMedium)
        TextButton({ actions.retry() }) { Text("نشرتها، جرّب تاني") }
    }
}

/** كارت يوم للعرض في شاشات التعريف */
@Composable
fun DayPreview(d: LocalDate, ui: UiState, q: Quran, planner: Planner) = DayCard(d, ui, q, planner, remember { Drag() }, {}, { _, _ -> }, { _, _ -> }, { _, _ -> })

@Composable
private fun DayCard(
    d: LocalDate, ui: UiState, q: Quran, planner: Planner, drag: Drag,
    onEmpty: (Planner.Slot) -> Unit, onEntry: (Entry, Planner.Slot) -> Unit, onDrop: (Entry, Planner.Slot) -> Unit, onOccasion: (Planner.Occasion, Planner.Slot) -> Unit,
) {
    val today = d == ui.today; val shift = ui.settings.hijriShift; val dim = MaterialTheme.colorScheme.onSurfaceVariant
    val shape = MaterialTheme.shapes.medium
    Row(
        Modifier.fillMaxWidth().clip(shape).background(MaterialTheme.colorScheme.surfaceContainer)
            .then(if (today) Modifier.border(2.dp, MaterialTheme.colorScheme.primary, shape) else Modifier).padding(10.dp),
    ) {
        Column(Modifier.width(62.dp).padding(top = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(Dates.weekday(d), style = MaterialTheme.typography.labelMedium, color = if (today) MaterialTheme.colorScheme.primary else dim)
            Text(ar(d.dayOfMonth), style = MaterialTheme.typography.headlineSmall, color = if (today) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
            Text(Dates.month(d), style = MaterialTheme.typography.labelSmall, color = dim)
            Text(Dates.hijri(d, shift), style = MaterialTheme.typography.labelSmall, color = dim, textAlign = TextAlign.Center)
        }
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            val all = Prayer.daily.map { it to planner.slots(d, it) }
            if (all.all { it.second.isEmpty() }) Text("مش بتأم في اليوم ده", Modifier.padding(vertical = 14.dp), color = dim, style = MaterialTheme.typography.bodyMedium)
            for ((p, slots) in all) {
                // من المغرب بنبقى في ليلة اليوم الهجري الجديد
                if (p == Prayer.MAGHRIB && (slots.isNotEmpty() || all.last().second.isNotEmpty()))
                    Text("ليلة ${Dates.hijri(d.plusDays(1), shift)}", Modifier.padding(start = 8.dp, top = 3.dp), style = MaterialTheme.typography.labelSmall, color = dim)
                for (s in slots) SlotRow(s, ui, q, planner, drag, onEmpty, onEntry, onDrop, onOccasion)
            }
        }
    }
}

@Composable
private fun SlotRow(
    s: Planner.Slot, ui: UiState, q: Quran, planner: Planner, drag: Drag,
    onEmpty: (Planner.Slot) -> Unit, onEntry: (Entry, Planner.Slot) -> Unit, onDrop: (Entry, Planner.Slot) -> Unit, onOccasion: (Planner.Occasion, Planner.Slot) -> Unit,
) {
    val key = s.key(); val list = planner.inSlot(s.day, s.prayer, s.mosque); val c = s.prayer.color()
    val hot = drag.target?.key() == key
    DisposableEffect(key) { onDispose { drag.slots.remove(key) } }
    val name = if (planner.mosques.size > 1) "${s.prayer.label}، ${s.mosque.name}" else s.prayer.label
    Column(
        Modifier.fillMaxWidth().padding(vertical = 2.dp).onGloballyPositioned { drag.slots[key] = s to it.boundsInRoot() }.testTag("slot/$key")
            .clip(MaterialTheme.shapes.small).background(c.copy(alpha = if (hot) 0.30f else if (list.isEmpty()) 0.05f else 0.10f)),
    ) {
        if (list.isEmpty()) {
            val past = s.day < ui.today
            Row(Modifier.fillMaxWidth().clickable { onEmpty(s) }.heightIn(min = 44.dp).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(name, color = c, style = MaterialTheme.typography.labelLarge)
                    if (!past && planner.window(s)?.until != null) Text(planner.windowText(s)!!, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
                }
                Icon(Icons.Default.Add, if (past) "سجّل $name" else "سكّن $name", tint = c.copy(alpha = 0.8f))
            }
            if (!past) planner.occasion(s)?.let { o ->
                Column(Modifier.fillMaxWidth().clickable { onOccasion(o, s) }.padding(horizontal = 8.dp, vertical = 6.dp)) {
                    Text("${o.label}: ${o.entry.title(q)}${if (o.entry.short > 0) " و${q.surah(o.entry.short).name}" else ""}", style = MaterialTheme.typography.bodyMedium)
                    Text("دوس عشان تسكّنه", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelSmall)
                }
            }
        }
        for (e in list) {
            val warn = if (e.status == Status.PLANNED) planner.warnings(e, s) else emptyList()
            Row(
                Modifier.fillMaxWidth().then(if (e.status == Status.PLANNED) Modifier.draggable(e, drag, onDrop) else Modifier)
                    .clickable { onEntry(e, s) }.heightIn(min = 44.dp).padding(horizontal = 8.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(name, color = c, style = MaterialTheme.typography.labelSmall)
                    Text(e.title(q), style = MaterialTheme.typography.titleSmall)
                    e.rakahLine(q)?.let { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall) }
                    if (e.status == Status.PLANNED && s.day < ui.today) Text("اتصلت ولا لأ؟", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelSmall)
                    else if (warn.isNotEmpty()) Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Warning, null, Modifier.size(13.dp), tint = Prayer.MAGHRIB.color()); Spacer(Modifier.width(4.dp))
                        Text(warn.joinToString("، "), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
                    }
                }
                if (e.status == Status.DONE) Icon(Icons.Default.Check, "اتصلت", tint = c)
                else e.firstShare(q)?.let { RakahBars(it, c) }
            }
        }
    }
}

@Composable
private fun BacklogTray(ui: UiState, q: Quran, drag: Drag, onDrop: (Entry, Planner.Slot) -> Unit, onRead: (Entry) -> Unit) {
    val back = ui.entries.filter { it.status == Status.BACKLOG }.inMushafOrder(q)
    if (back.isEmpty()) return
    Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainer).padding(vertical = 8.dp)) {
        Text("دوس تقرا المقطع في المصحف، ودوس مطوّل واسحبه للخانة", Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(back, { it.id }) { e ->
                val c = e.prayer.color(); val held = drag.entry?.id == e.id
                Column(
                    Modifier.testTag("tray/${e.id}").draggable(e, drag, onDrop).clip(MaterialTheme.shapes.small).clickable { onRead(e) }
                        .background(c.copy(alpha = if (held) 0.04f else 0.12f)).padding(horizontal = 12.dp, vertical = 7.dp),
                ) {
                    Text(e.title(q), style = MaterialTheme.typography.titleSmall, maxLines = 1)
                    Text(listOfNotNull("ج ${ar(q.juz(e.surah, e.startAyah(q)))}", e.prayer.label, if (e.complete) pagesText(e.totalLength(q)) else "ناقص تحديد", if (e.review) "مراجعة" else null).joinToString("، "), color = c, style = MaterialTheme.typography.labelSmall, maxLines = 1)
                }
            }
        }
    }
}

// ---------- شهر ----------
@Composable
private fun MonthGrid(any: LocalDate, ui: UiState, planner: Planner, modifier: Modifier, onDay: (LocalDate) -> Unit) {
    val first = any.withDayOfMonth(1); val from = weekStart(first); val weeks = ((first.toEpochDay() - from.toEpochDay() + first.lengthOfMonth() + 6) / 7).toInt()
    LazyColumn(modifier, contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        item {
            Row { for (w in 0L..6L) Text(Dates.weekday(from.plusDays(w)).removePrefix("ال"), Modifier.weight(1f), style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1) }
        }
        items(weeks) { w ->
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                for (i in 0L..6L) {
                    val d = from.plusDays(w * 7L + i); val out = d.month != first.month; val today = d == ui.today
                    Column(
                        Modifier.weight(1f).heightIn(min = 74.dp).clip(MaterialTheme.shapes.small)
                            .background(MaterialTheme.colorScheme.surfaceContainer.copy(alpha = if (out) 0.35f else 1f))
                            .then(if (today) Modifier.border(2.dp, MaterialTheme.colorScheme.primary, MaterialTheme.shapes.small) else Modifier)
                            .clickable { onDay(d) }.padding(vertical = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        val ink = MaterialTheme.colorScheme.onSurface.copy(alpha = if (out) 0.5f else 1f)
                        Text(ar(d.dayOfMonth), style = MaterialTheme.typography.titleMedium, color = ink)
                        Text(Dates.hijri(d, ui.settings.hijriShift).substringBefore(' '), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Row(Modifier.padding(top = 3.dp), Arrangement.spacedBy(3.dp)) {
                            for (p in Prayer.daily) {
                                val l = planner.slots(d, p).flatMap { planner.inSlot(d, p, it.mosque) }; val c = p.color()
                                val m = Modifier.size(7.dp)
                                Box(when { l.isEmpty() -> m; l.any { it.status == Status.DONE } -> m.background(c, CircleShape); else -> m.border(1.5.dp, c, CircleShape) })
                            }
                        }
                    }
                }
            }
        }
        item {
            FlowRow(Modifier.padding(top = 6.dp), Arrangement.spacedBy(14.dp)) {
                for (p in Prayer.daily) Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(8.dp).background(p.color(), CircleShape)); Spacer(Modifier.width(5.dp)); Text(p.label, style = MaterialTheme.typography.labelSmall)
                }
                Text("المليان اتصلى، والفاضي متخطط", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

// ---------- اللوحات ----------
@Composable
private fun slotTitle(s: Planner.Slot, ui: UiState, planner: Planner) =
    "${s.prayer.label} ${Dates.relative(s.day, ui.today)}" + if (planner.mosques.size > 1) "، ${s.mosque.name}" else ""

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SlotSheet(s: Planner.Slot, ui: UiState, q: Quran, planner: Planner, onDismiss: () -> Unit, onPick: (Entry) -> Unit, onNew: (Entry) -> Unit) {
    var saved by remember { mutableStateOf(false) }; var best by rememberSaveable { mutableStateOf(false) }
    val r = planner.range(s)
    ModalBottomSheet(onDismiss, sheetState = rememberModalBottomSheetState(true), containerColor = MaterialTheme.colorScheme.background) {
        val list = if (saved) remember(ui.entries) { ui.entries.filter { it.status == Status.SAVED }.inMushafOrder(q).map { it.copy(id = Entry.newId()) } } else planner.ranked(s).let { if (best) it else it.inMushafOrder(q) }
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 620.dp).testTag("slotSheet"), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                Text(slotTitle(s, ui, planner), style = MaterialTheme.typography.titleLarge, color = s.prayer.color())
                Text("الطول اللي بتفضّله: من ${pagesText(r.min)} لـ ${pagesText(r.max)}", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                planner.windowText(s)?.let { w ->
                    val n = planner.window(s)?.minutes; val fit = if (n == null) 0f else kotlin.math.floor(planner.pace.pages(n) * 4) / 4
                    Text(w + if (n == null || n <= 0) "" else if (fit < 0.25f) "، والوقت ضيق جدًا" else "، يكفوا ${pagesText(fit)}", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodyMedium)
                }
                Row(Modifier.padding(top = 6.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                    FilterChip(!saved, { saved = false }, { Text("قايمة الانتظار") }); FilterChip(saved, { saved = true }, { Text("المفضلة") })
                    Spacer(Modifier.weight(1f))
                    FilledTonalButton({ onNew(planner.place(Entry(surah = 0), s, ui.today)) }) { Text("مقطع جديد") }
                }
            }
            if (!saved && list.size > 1) item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { FilterChip(!best, { best = false }, { Text("بترتيب المصحف") }); FilterChip(best, { best = true }, { Text("الأنسب الأول") }) }
            }
            planner.occasion(s)?.let { o ->
                item {
                    Panel(onClick = { onPick(o.entry) }) { Text(o.label, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge); EntryBody(o.entry, q) }
                }
            }
            if (list.isEmpty()) item { Text(if (saved) "المفضلة فاضية." else "قايمة الانتظار فاضية. اختار «مقطع جديد».", Modifier.padding(24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
            items(list, { it.id }) { e ->
                Panel(onClick = { onPick(e) }) {
                    EntryBody(e, q, showPrayer = e.prayer != s.prayer, tags = false)
                    val w = planner.warnings(e, s) + LocalMistakes.current.of(e, q).size.let { if (it > 0) listOf("عندك فيه ${mistakesText(it)}") else emptyList() }
                    Text((if (w.isEmpty()) "مناسب، ${pagesText(e.totalLength(q))}" else w.joinToString("، ")) + (planner.minutes(e)?.let { "، حوالي ${minutes(it)}" } ?: ""), Modifier.padding(top = 3.dp),
                        color = if (w.isEmpty()) MaterialTheme.colorScheme.primary else Prayer.MAGHRIB.color(), style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EntrySheet(e: Entry, s: Planner.Slot, ui: UiState, q: Quran, planner: Planner, actions: Actions, onDismiss: () -> Unit, onEdit: () -> Unit, onMushaf: () -> Unit, onPray: () -> Unit) {
    var moving by remember { mutableStateOf(false) }
    val ctx = LocalContext.current
    ModalBottomSheet(onDismiss, sheetState = rememberModalBottomSheetState(true), containerColor = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(when (e.status) { Status.BACKLOG -> "في قايمة الانتظار، ${e.prayer.label}"; Status.SAVED -> "في المفضلة"; else -> slotTitle(s, ui, planner) }, style = MaterialTheme.typography.titleLarge, color = e.prayer.color())
            Panel {
                EntryBody(e, q)
                if (e.status != Status.DONE) planner.timeText(e, planner.slotOf(e))?.let { Text(it, Modifier.padding(top = 3.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium) }
                if (e.status == Status.PLANNED) for (w in planner.warnings(e, s)) if (w != "محتاج مراجعة حفظ" && w != "ناقص تحديد") Text(w, Modifier.padding(top = 3.dp), color = Prayer.MAGHRIB.color(), style = MaterialTheme.typography.labelMedium)
            }
            if (e.status == Status.PLANNED && s.day <= ui.today) Button({ actions.save(e.copy(status = Status.DONE), "اتسجّلت"); onDismiss() }, Modifier.fillMaxWidth()) { Text("صليت بيها") }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(onMushaf) { Text("في المصحف") }
                if (e.from > 0) FilledTonalButton(onPray) { Text("وضع الصلاة") }
                OutlinedButton(onEdit) { Text("عدّل") }
                if (e.status == Status.PLANNED) {
                    FilledTonalButton({ moving = true }) { Text("انقله ليوم تاني") }
                    OutlinedButton({ actions.save(e.copy(status = Status.BACKLOG, date = ""), "رجع لقايمة الانتظار"); onDismiss() }) { Text("رجّعه لقايمة الانتظار") }
                }
                OutlinedButton({ actions.share(ctx, e) }) { Text("شارك") }
                TextButton({ actions.delete(e); onDismiss() }, colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)) { Text("امسح") }
            }
            EntryMistakes(e, q)
        }
    }
    if (moving) DayPicker(s.day, { d ->
        actions.save(planner.place(e, s.copy(day = d), ui.today), "اتنقل لـ${Dates.full(d)}"); onDismiss()
    }) { moving = false }
}

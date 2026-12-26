package com.mashhood.app

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MosqueEditor(start: Mosque, isNew: Boolean, planner: Planner, today: java.time.LocalDate, winterNow: Boolean, canDelete: Boolean, onClose: () -> Unit, onSave: (Mosque) -> Unit, onDelete: () -> Unit) {
    var m by remember { mutableStateOf(start) }
    var p by remember { mutableStateOf(Prayer.FAJR) }
    var winter by remember { mutableStateOf(winterNow) }
    var clock by remember { mutableStateOf(false) }
    var ask by remember { mutableStateOf("") }
    val close = { if (m == start) onClose() else ask = "close" }
    BackHandler { close() }
    val dim = MaterialTheme.colorScheme.onSurfaceVariant
    val x = m.of(p)
    fun set(n: PrayerPrefs) { m = m.copy(prefs = m.prefs + (p to n)) }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing, containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                { Text(if (isNew) "مسجد جديد" else m.name, style = MaterialTheme.typography.titleLarge) },
                navigationIcon = { IconButton(close) { Icon(Icons.Default.Close, "اقفل") } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
        bottomBar = {
            Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
                Button({ onSave(m.copy(name = m.name.trim())) }, Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime)).padding(16.dp, 10.dp).height(50.dp), enabled = m.name.isNotBlank()) {
                    Text("احفظ", style = MaterialTheme.typography.titleMedium)
                }
            }
        },
    ) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).consumeWindowInsets(pad).verticalScroll(rememberScrollState()).padding(16.dp, 4.dp), Arrangement.spacedBy(10.dp)) {
            Panel { OutlinedTextField(m.name, { m = m.copy(name = it.take(60)) }, Modifier.fillMaxWidth(), label = { Text("اسم المسجد") }, singleLine = true) }
            Panel {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (t in Prayer.daily) FilterChip(p == t, { p = t }, { Text(t.label) })
                }
                Text("بتأم فيها أنهي أيام؟", Modifier.padding(top = 8.dp), style = MaterialTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(x.days.size == 7, { set(x.copy(days = if (x.days.size == 7) emptySet() else WEEK.toSet())) }, { Text("كل الأيام") })
                    for (d in WEEK) FilterChip(d in x.days, { set(x.copy(days = if (d in x.days) x.days - d else x.days + d)) }, { Text(Dates.weekday(d)) })
                }
                Text("الإقامة والوقت", Modifier.padding(top = 10.dp), style = MaterialTheme.typography.titleSmall)
                NumberField("الإقامة بعد الأذان بكام دقيقة", x.iqama.coerceAtLeast(0), Modifier.fillMaxWidth()) { set(x.copy(iqama = if (it == 0) -1 else it.coerceAtMost(180))) }
                Row(Modifier.padding(top = 4.dp), Arrangement.spacedBy(8.dp)) {
                    FilterChip(x.until < 0, { set(x.copy(until = -1)) }, { Text("من غير معاد") })
                    FilterChip(x.until >= 0, { clock = true }, { Text(if (x.until < 0) "أخلص قبل ساعة معينة" else "أخلص قبل ${Times.textFull(java.time.LocalTime.of(x.until / 60, x.until % 60))}") })
                }
                planner.adhan(today, p)?.let { a ->
                    val w = planner.windowText(Planner.Slot(today, p, m)); val n = planner.window(Planner.Slot(today, p, m))?.minutes
                    Text("النهارده: الأذان ${Times.text(a)}" + (w?.let { "، و$it" } ?: "") + if (n != null && n > 0) "، يكفوا ${pagesText(kotlin.math.floor(planner.pace.pages(n) * 4) / 4)}" else "", Modifier.padding(top = 4.dp), color = dim, style = MaterialTheme.typography.bodySmall)
                }
                val r = if (winter) x.winter else x.summer
                Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("طول القراءة", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                    FilterChip(winter, { winter = true }, { Text("شتوي") }); Spacer(Modifier.width(8.dp)); FilterChip(!winter, { winter = false }, { Text("صيفي") })
                }
                Text("من ${pagesText(r.min)} لـ ${pagesText(r.max)} في الركعتين", color = p.color(), style = MaterialTheme.typography.titleMedium)
                RangeSlider(
                    r.min..r.max.coerceAtMost(6f),
                    { v ->
                        val a = Math.round(v.start * 4) / 4f; val n = PageRange(a.coerceAtLeast(0.25f), (Math.round(v.endInclusive * 4) / 4f).coerceAtLeast(a.coerceAtLeast(0.25f)))
                        set(if (winter) x.copy(winter = n) else x.copy(summer = n))
                    },
                    Modifier.testTag("range"), valueRange = 0.25f..6f, steps = 22,
                )
                Text("سورة قصيرة في الركعة التانية", style = MaterialTheme.typography.titleSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { for (s in ShortMode.entries) FilterChip(x.short == s, { set(x.copy(short = s)) }, { Text(s.label) }) }
                Text("بتفضّل", Modifier.padding(top = 8.dp), style = MaterialTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { for (k in Kind.entries) FilterChip(k in x.kinds, { set(x.copy(kinds = if (k in x.kinds) x.kinds - k else x.kinds + k)) }, { Text(k.label) }) }
                Text("اللي بتفضّله يطلع الأول وانت بتسكّن.", color = dim, style = MaterialTheme.typography.bodySmall)
            }
            Panel {
                Text("في كل الصلوات", style = MaterialTheme.typography.titleMedium)
                Text("ما تتكررش الآيات قبل", Modifier.padding(top = 6.dp), style = MaterialTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (n in (listOf(0, 7, 14, 21, 30) + m.repeatDays).distinct().sorted()) FilterChip(m.repeatDays == n, { m = m.copy(repeatDays = n) }, { Text(if (n == 0) "من غير منع" else counted(n, "يوم", "يومين", "أيام", "يوم")) })
                }
                Text("بنحسب التكرار على", Modifier.padding(top = 6.dp), style = MaterialTheme.typography.titleSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(m.repeatAll, { m = m.copy(repeatAll = true) }, { Text("كل المساجد") }); FilterChip(!m.repeatAll, { m = m.copy(repeatAll = false) }, { Text("المسجد ده بس") })
                }
                Text("الركعة الأولى", Modifier.padding(top = 6.dp), style = MaterialTheme.typography.titleSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(!m.longFirst, { m = m.copy(longFirst = false) }, { Text("أطول شوية") }); FilterChip(m.longFirst, { m = m.copy(longFirst = true) }, { Text("أطول بوضوح") })
                }
                Row(Modifier.fillMaxWidth().clickable { m = m.copy(allowRepeat = !m.allowRepeat) }.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("إعادة آيات في أول التانية", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall); Switch(m.allowRepeat, { m = m.copy(allowRepeat = it) })
                }
            }
            if (canDelete) TextButton({ ask = "delete" }, colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)) { Text("امسح المسجد ده") }
        }
    }
    if (clock) {
        val first = if (x.until >= 0) x.until else if (p == Prayer.FAJR) 6 * 60 else planner.adhan(today, p)?.let { it.hour * 60 + it.minute + x.iqama.coerceAtLeast(10) + 20 } ?: (18 * 60)
        val t = rememberTimePickerState(first / 60 % 24, first % 60, is24Hour = false)
        AlertDialog(
            onDismissRequest = { clock = false }, title = { Text("أخلص ${p.label} قبل") },
            // الساعة قبل الدقايق حتى في الواجهة العربي
            text = { CompositionLocalProvider(androidx.compose.ui.platform.LocalLayoutDirection provides androidx.compose.ui.unit.LayoutDirection.Ltr) { TimePicker(t) } },
            confirmButton = { TextButton({ set(x.copy(until = t.hour * 60 + t.minute)); clock = false }) { Text("تمام") } },
            dismissButton = { TextButton({ clock = false }) { Text("إلغاء") } },
        )
    }
    if (ask.isNotEmpty()) AlertDialog(
        onDismissRequest = { ask = "" },
        title = { Text(if (ask == "delete") "تمسح ${start.name}؟" else "تقفل من غير حفظ؟") },
        text = if (ask == "delete") ({ Text("اللي متسجل فيه هيفضل عندك، ويتنقل للمسجد الأساسي.") }) else null,
        confirmButton = { TextButton({ if (ask == "delete") onDelete() else onClose() }) { Text(if (ask == "delete") "امسح" else "اقفل") } },
        dismissButton = { TextButton({ ask = "" }) { Text("إلغاء") } },
    )
}

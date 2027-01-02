package com.mashhood.app

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.background
import androidx.compose.ui.platform.LocalView

/** الأيقونة مليانة للقسم المختار، ومفرّغة للباقي */
enum class Tab(val label: String, private val on: Int, private val off: Int) {
    HOME("الرئيسية", R.drawable.ic_home, R.drawable.ic_home_outline), CALENDAR("الكالندر", R.drawable.ic_calendar, R.drawable.ic_calendar_outline),
    MUSHAF("المصحف", R.drawable.ic_book, R.drawable.ic_book_outline), BACKLOG("قايمة الانتظار", R.drawable.ic_list, R.drawable.ic_list),
    LOG("السجل", R.drawable.ic_check, R.drawable.ic_check_outline), SETTINGS("الإعدادات", R.drawable.ic_check, R.drawable.ic_check);
    fun icon(selected: Boolean) = if (selected) on else off
}

@Composable
fun MashhoodRoot(ui: UiState, q: Quran, actions: Actions, startTab: Tab = Tab.HOME, startEdit: Entry? = null, mushaf: MushafSource? = null) {
    MashhoodTheme(ui.theme) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            when {
                ui.intro -> IntroScreen(q, ui.account != null || ui.guest, { actions.closeIntro() }, mushaf = mushaf?.text)
                ui.account == null && !ui.guest -> SignInScreen(ui, actions)
                ui.cloud.error != null -> WithFeedback(ui.account?.email.orEmpty()) { ErrorScreen(ui, actions) }
                ui.cloud.entries == null -> Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
                else -> WithFeedback(ui.account?.email.orEmpty()) {
                    CompositionLocalProvider(LocalMistakes provides remember(ui.link.list) { Mistakes(ui.link.list) }) { MainScreen(ui, q, actions, startTab, startEdit, mushaf) }
                }
            }
            if (ui.updateAsk && !ui.intro) ui.update?.let { UpdateDialog(it, ui.updateProgress, ui.installing, actions) }
        }
    }
}

/** صفحة الرأي بتتفتح فوق الشاشة الحالية، وتسيبها زي ما هي لما تتقفل */
@Composable
private fun WithFeedback(email: String, content: @Composable () -> Unit) {
    val view = LocalView.current
    var open by rememberSaveable { mutableStateOf(false) }
    var shot by remember { mutableStateOf<android.graphics.Bitmap?>(null) }
    CompositionLocalProvider(LocalFeedback provides { shot = capture(view); open = true }) {
        Box(Modifier.fillMaxSize()) {
            content()
            if (open) FeedbackScreen(email, shot) { open = false; shot = null }
        }
    }
}

@Composable
private fun SignInScreen(ui: UiState, actions: Actions) {
    val ctx = LocalContext.current
    LaunchedEffect(Unit) { Insider.screen("signin") }
    Column(
        Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(28.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
    ) {
        Image(painterResource(R.drawable.ic_logo), null, Modifier.size(104.dp, 119.dp))
        Spacer(Modifier.height(20.dp))
        Text("مشهود", style = MaterialTheme.typography.displaySmall)
        Text("رفيق الإمام في اختيار الآيات", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyLarge)
        Spacer(Modifier.height(44.dp))
        Button({ actions.signIn(ctx) }, Modifier.fillMaxWidth().widthIn(max = 420.dp).height(54.dp), enabled = !ui.signingIn) {
            if (ui.signingIn) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
            else Text("ادخل بحساب جوجل", style = MaterialTheme.typography.titleMedium)
        }
        Spacer(Modifier.height(6.dp))
        TextButton({ actions.skipSignIn() }, enabled = !ui.signingIn) { Text("تخطّي", style = MaterialTheme.typography.titleMedium) }
        Spacer(Modifier.height(10.dp))
        Text(
            "لو دخلت، سجلك يتحفظ على حسابك وتلاقيه على أي موبايل، ومحدش غيرك يشوفه.\nولو تخطّيت، التطبيق كله هيشتغل، والبيانات تفضل على الموبايل ده بس. وتقدر تدخل في أي وقت من الإعدادات.\nولو دخلت، تقدر تبعتلنا رأيك أو مشكلة بإيميلك ونرد عليك. ولو مش عايز، ابعت من غير ما نعرف انت مين.",
            color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center,
        )
        ui.signInError?.let {
            Spacer(Modifier.height(16.dp))
            Text(it, color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun UpdateDialog(r: Release, progress: Float?, installing: Boolean, actions: Actions) {
    AlertDialog(
        // وهو بينزل ما يتقفلش بدوسة غلط
        onDismissRequest = { if (progress == null) actions.laterUpdate() },
        icon = { Image(painterResource(R.drawable.ic_logo), null, Modifier.size(44.dp, 50.dp)) },
        title = { Text("فيه إصدار جديد" + if (r.name.isNotBlank()) ": \u2066${r.name}\u2069" else "", textAlign = TextAlign.Center) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (r.notes.isNotBlank()) Text(r.notes)
                if (installing) Text("بيتحدّث دلوقتي، هيتقفل. افتحه تاني بعد ثواني.", Modifier.padding(top = 10.dp))
                if (progress != null) {
                    Spacer(Modifier.height(14.dp)); LinearProgressIndicator({ progress }, Modifier.fillMaxWidth())
                    Text("بينزل ${ar((progress * 100).toInt())}٪", Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = { if (progress == null && !installing) Button({ actions.startUpdate() }) { Text("حدّث دلوقتي") } },
        dismissButton = { if (progress == null) TextButton({ actions.laterUpdate() }) { Text(if (installing) "إلغاء" else "بعدين") } },
    )
}

@Composable
private fun ErrorScreen(ui: UiState, actions: Actions) {
    val ctx = LocalContext.current
    val feedback = LocalFeedback.current
    Column(Modifier.fillMaxSize().safeDrawingPadding().padding(28.dp), Arrangement.Center, Alignment.CenterHorizontally) {
        IconButton(feedback, Modifier.align(Alignment.End)) { Icon(painterResource(R.drawable.ic_chat), "ابعت رأيك أو مشكلة") }
        Text("ما قدرناش نفتح بياناتك", style = MaterialTheme.typography.headlineSmall)
        Spacer(Modifier.height(8.dp))
        Text(
            "جرّب تاني بعد شوية.",
            textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(20.dp))
        Button({ actions.retry() }) { Text("جرّب تاني") }
        TextButton({ actions.signOut(ctx) }) { Text("اخرج من الحساب") }
    }
}

@Composable
private fun MainScreen(ui: UiState, q: Quran, actions: Actions, startTab: Tab, startEdit: Entry?, mushaf: MushafSource?) {
    var tab by rememberSaveable { mutableStateOf(startTab) }
    var from by rememberSaveable { mutableStateOf(Tab.HOME) }
    var seasons by rememberSaveable { mutableStateOf(false) }
    // المقطع المفتوح للتعديل، مع هل هو جديد
    var editing by remember { mutableStateOf(startEdit?.let { it to true }) }
    val ms = remember { MushafState(ui.page) }
    var praying by remember { mutableStateOf<Entry?>(null) }
    var looking by remember { mutableStateOf<Entry?>(null) }
    // القراية من المصحف، و«اقفل» أو الرجوع يرجّعك للشاشة اللي كنت فيها
    fun toMushaf(e: Entry) { val from = if (tab == Tab.MUSHAF) Tab.HOME else tab; ms.read(e, q) { tab = from }; praying = null; tab = Tab.MUSHAF }
    // كل تاب يفتكر مكانه (الأسبوع، ومكان التمرير) لما ترجعله
    val saved = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
    var hadiths by rememberSaveable { mutableStateOf(false) }
    var publisher by rememberSaveable { mutableStateOf(false) }
    var about by rememberSaveable { mutableStateOf(false) }
    var focus by rememberSaveable { mutableStateOf("") }
    var ramadan by rememberSaveable { mutableStateOf(false) }
    // يفضل مكانه لما الإمام يضيف مقطع ويرجع؛ ويفتح على الليلة
    val nights = remember(ui.today, ui.ramadan == null) { androidx.compose.foundation.lazy.LazyListState(ui.ramadan?.let { Ramadan(q, it, ui.settings.hijriShift).night(ui.today) }?.takeIf { it in 1..Ramadan.NIGHTS } ?: 0) }
    var mosque by remember { mutableStateOf<Pair<Mosque, Boolean>?>(null) }
    val planner = remember(ui.cloud.entries, ui.cloud.mosques, ui.settings) { Planner(q, ui.entries, ui.cloud.mosques, ui.settings) }
    val snack = remember { SnackbarHostState() }
    LaunchedEffect(ui.notice?.id) {
        ui.notice?.let { n ->
            val r = snack.showSnackbar(n.text, if (n.undo != null) "رجّعه" else null, duration = if (n.undo != null) SnackbarDuration.Long else SnackbarDuration.Short)
            if (r == SnackbarResult.ActionPerformed && n.undo != null) actions.undo(n.undo) else actions.clearNotice()
        }
    }
    editing?.let { (e, isNew) ->
        LaunchedEffect(Unit) { Insider.screen("main") }
        EditorScreen(e, isNew, ui, q, planner, onMushaf = { x -> ms.open(x, q); ms.sel = ms.sel?.copy(isNew = isNew); editing = null; tab = Tab.MUSHAF }, onClose = { editing = null }, onSave = { actions.save(it, savedText(it, ui)); if (ms.sel?.entry?.id == it.id) ms.sel = null; editing = null })
        return
    }
    mosque?.let { (x, isNew) ->
        LaunchedEffect(Unit) { Insider.screen("settings") }
        MosqueEditor(x, isNew, planner, ui.today, ui.settings.winter(ui.today), canDelete = !isNew && x.id != Mosque.MAIN, onClose = { mosque = null },
            onSave = { actions.saveMosque(it); mosque = null }, onDelete = { actions.deleteMosque(x); mosque = null })
        return
    }
    // أسماء الشاشات في الأرقام (claude/family.md §2-ب)
    val screen = when {
        hadiths -> "hadiths"
        publisher -> "publisher"
        ramadan -> "ramadan"
        seasons -> "settings"
        praying != null -> "prayer"
        else -> when (tab) { Tab.HOME -> "main"; Tab.CALENDAR -> "calendar"; Tab.MUSHAF -> "mushaf"; Tab.LOG -> "log"; Tab.BACKLOG -> "backlog"; Tab.SETTINGS -> "settings" }
    }
    LaunchedEffect(screen) { Insider.screen(screen) }
    if (hadiths) { HadithScreen(ui.hadiths) { hadiths = false }; return }
    if (publisher) { PublisherScreen(about, focus) { publisher = false }; return }
    if (seasons) { SeasonsScreen(ui, q, actions) { seasons = false }; return }
    if (ramadan) { RamadanScreen(ui, q, planner, actions, nights, onClose = { ramadan = false }, onAdd = { editing = it to true }, onEdit = { editing = it to false }, onPage = { ms.jump = it; ramadan = false; tab = Tab.MUSHAF }); return }
    praying?.let { PrayerView(it, q, mushaf?.text, { praying = null }) { toMushaf(it) }; return }
    // الإعدادات صفحة فوق القسم اللي كنت فيه، والرجوع منها يرجّعك له
    val openSettings = { from = tab; tab = Tab.SETTINGS }
    val closeSettings = { tab = from }
    BackHandler(tab != Tab.HOME) { if (tab == Tab.SETTINGS) tab = from else tab = Tab.HOME }
    val add: (Entry) -> Unit = { editing = it to true }
    val edit: (Entry) -> Unit = { editing = it to false }
    val sections = Tab.entries - Tab.SETTINGS
    fun go(t: Tab) { ms.view = null; tab = t }
    val icon: @Composable (Tab) -> Unit = { t -> Icon(painterResource(t.icon(tab == t)), null) }
    // خمس أقسام في عرض موبايل: اسم القسم يكبر مع خط الموبايل لحد ١٫٢، وبعدها كان هيتقص
    val label: @Composable (Tab) -> Unit = { t ->
        val d = androidx.compose.ui.platform.LocalDensity.current
        CompositionLocalProvider(androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(d.density, minOf(d.fontScale, 1.2f))) {
            Text(if (t == Tab.BACKLOG) "الانتظار" else t.label, maxLines = 1, softWrap = false, style = MaterialTheme.typography.labelSmall)
        }
    }
    // على الشاشة العريضة الأقسام على الجنب (§1.2)
    val wide = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp >= 600
    Row(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        if (wide && tab != Tab.SETTINGS) NavigationRail(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
            for (t in sections) NavigationRailItem(tab == t, { go(t) }, { icon(t) }, label = { label(t) })
        }
        Scaffold(
            Modifier.weight(1f),
            contentWindowInsets = WindowInsets.safeDrawing,
            containerColor = MaterialTheme.colorScheme.background,
            snackbarHost = { SnackbarHost(snack) },
            topBar = {
                when (tab) {
                    Tab.MUSHAF -> Unit // شريط المصحف فيه اسم السورة، وجوه الشاشة نفسها
                    Tab.SETTINGS -> AppBar(onBack = closeSettings) { BarTitle("الإعدادات") }
                    Tab.HOME -> AppBar(onSettings = openSettings) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Image(painterResource(R.drawable.ic_logo), null, Modifier.size(24.dp, 28.dp))
                            Spacer(Modifier.width(8.dp)); BarTitle("مشهود")
                        }
                    }
                    else -> AppBar(onSettings = openSettings) { BarTitle(tab.label) }
                }
            },
            floatingActionButton = {
                val label = if (tab == Tab.BACKLOG) "ضيف لقايمة الانتظار" else "سجّل قراءة"
                // في الرئيسية كل صلاة ليها زرارها
                if (tab == Tab.LOG || tab == Tab.BACKLOG) ExtendedFloatingActionButton(
                    text = { Text(label) },
                    icon = { Icon(Icons.Default.Add, label) },
                    onClick = {
                        add(if (tab == Tab.BACKLOG) Entry(prayer = Prayer.MAGHRIB, surah = 0)
                        else Entry(prayer = prayerNow(), surah = 0, date = ui.today.toString(), status = Status.DONE))
                    },
                    containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary,
                )
            },
            bottomBar = {
                if (!wide && tab != Tab.SETTINGS && !(tab == Tab.MUSHAF && ms.picking)) NavigationBar(Modifier.onSizeChanged { ms.bar = it.height }, containerColor = MaterialTheme.colorScheme.surfaceContainer) {
                    for (t in sections) NavigationBarItem(tab == t, { go(t) }, { icon(t) }, label = { label(t) })
                }
            },
        ) { pad ->
            // المصحف شريطه جواه، فهو اللي بياخد المساحة بتاعة شريط الحالة
            val p = if (tab == Tab.MUSHAF) PaddingValues(bottom = pad.calculateBottomPadding()) else pad
            Box(Modifier.fillMaxSize().padding(p).consumeWindowInsets(p), Alignment.TopCenter) {
                val w = Modifier.widthIn(max = 640.dp).fillMaxSize()
                saved.SaveableStateProvider(tab) { when (tab) {
                Tab.HOME -> HomeScreen(ui, q, planner, actions, add, edit, { tab = Tab.BACKLOG }, { tab = Tab.CALENDAR }, { praying = it }, ::toMushaf, { mosque = it to false }, { ramadan = true }, { hadiths = true }, w) {
                        HomeFooter(mushaf?.text, { id -> publisher = true; about = false; focus = id }, { publisher = true; about = true; focus = "" })
                    }
                Tab.CALENDAR -> CalendarScreen(ui, q, planner, actions, { e, n -> editing = e to n }, ::toMushaf, { praying = it }, { ramadan = true }, w)
                Tab.MUSHAF -> MushafScreen(ui, q, mushaf, ms, planner, actions, onContinue = { e, n -> editing = (if (n && e.status == Status.BACKLOG && e.prayer == Prayer.ANY) e.copy(prayer = prayerNow(), date = ui.today.toString(), status = Status.DONE) else e) to n }, onEntry = { looking = it }, w, onSettings = openSettings, onPray = { praying = it })
                Tab.LOG -> LogScreen(ui, q, planner, actions, edit, ::toMushaf, w)
                Tab.BACKLOG -> BacklogScreen(ui, q, actions, add, edit, ::toMushaf, w)
                Tab.SETTINGS -> SettingsScreen(ui, q, planner, actions, { x, n -> mosque = x to n }, { publisher = true; about = false; focus = "" }, { publisher = true; about = true; focus = "" }, { hadiths = true }, { seasons = true }, mushaf?.text, w)
                } }
            }
        }
    }
    looking?.let { x ->
        val e = ui.entries.firstOrNull { it.id == x.id }
        if (e == null) looking = null
        else EntrySheet(e, Planner.Slot(e.day ?: ui.today, if (e.prayer == Prayer.ANY) Prayer.FAJR else e.prayer, planner.mosqueOf(e)), ui, q, planner, actions, onDismiss = { looking = null }, onEdit = { looking = null; edit(e) }, onMushaf = { looking = null; toMushaf(e) }, onPray = { looking = null; praying = e })
    }
    ui.importing?.let { list ->
        val old = ui.entries.map { it.id }.toSet(); val again = list.count { it.id in old }
        AlertDialog(
            onDismissRequest = { actions.cancelImport() },
            title = { Text("تستورد ${counted(list.size, "مقطع واحد", "مقطعين", "مقاطع", "مقطع")}؟") },
            text = {
                Text(buildString {
                    append("السجل ${ar(list.count { it.status == Status.DONE })}، وقايمة الانتظار ${ar(list.count { it.status == Status.BACKLOG })}، والمفضلة ${ar(list.count { it.status == Status.SAVED })}.")
                    if (again > 0) append("\nمنهم ${ar(again)} موجودين عندك، وهيرجعوا زي ما هم في الملف.")
                })
            },
            confirmButton = { TextButton({ actions.confirmImport() }) { Text("استورد") } },
            dismissButton = { TextButton({ actions.cancelImport() }) { Text("إلغاء") } },
        )
    }
}

private fun savedText(e: Entry, ui: UiState): String = when (e.status) {
    Status.BACKLOG -> "اتحفظ في قايمة الانتظار"
    Status.SAVED -> "اتحفظ في المفضلة"
    Status.PLANNED -> "اتسكّن ${e.day?.let { Dates.relative(it, ui.today) }.orEmpty()}"
    Status.DONE -> "اتسجّل"
}

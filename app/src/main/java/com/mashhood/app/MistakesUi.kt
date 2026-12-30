package com.mashhood.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun MistakeRow(g: MistakeGroup, q: Quran) {
    val m = g.first; val dim = MaterialTheme.colorScheme.onSurfaceVariant
    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
        Box(Modifier.padding(top = 9.dp).size(10.dp).background(m.type.color, CircleShape)); Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            if (g.words.isNotEmpty()) Text(g.words, fontFamily = HafsFamily, fontSize = 20.sp, lineHeight = 34.sp)
            Text("${q.surah(m.surah).name} ${ar(m.ayah)}، ${m.type.label}", color = dim, style = MaterialTheme.typography.labelMedium)
            if (m.note.isNotEmpty()) Text(m.note, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

/** أخطاء المقطع، أو لا شيء */
@Composable
fun EntryMistakes(e: Entry, q: Quran) {
    val l = LocalMistakes.current.of(e, q); if (l.isEmpty()) return
    Panel {
        Text("خد بالك: ${mistakesText(l.size)} من «تثبيت»", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.titleSmall)
        for (g in l) MistakeRow(g, q)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WordMistakes(l: List<Mistake>, q: Quran, onDismiss: () -> Unit, onSelect: () -> Unit) {
    ModalBottomSheet(onDismiss, containerColor = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 24.dp)) {
            for (g in LocalMistakes.current.around(l)) MistakeRow(g, q)
            FilledTonalButton(onSelect, Modifier.fillMaxWidth().padding(top = 10.dp)) { Text("ابدأ مقطع من الآية دي") }
        }
    }
}

@Composable
fun LinkPanel(ui: UiState, actions: Actions) {
    val ctx = androidx.compose.ui.platform.LocalContext.current; val l = ui.link; val dim = MaterialTheme.colorScheme.onSurfaceVariant
    Panel {
        Text("أخطاؤك من «تثبيت»", style = MaterialTheme.typography.titleMedium)
        Text(
            when {
                ui.guest -> "لو بتسجّل أخطاءك في تطبيق «تثبيت»، تقدر تشوفها على المصحف هنا. محتاج تدخل بحساب جوجل الأول، من أول الإعدادات."
                !l.linked -> "لو بتسجّل أخطاءك في تطبيق «تثبيت»، اربطه بنفس حساب جوجل وتظهر لك على المصحف وانت بتراجع. قراءة بس، ومفيش حاجة بتتغيّر هناك."
                !l.loaded && l.error == null -> "بيجيب أخطاءك…"
                l.list.isEmpty() && l.error == null -> "مربوط، ومفيش أخطاء قايمة على حسابك. لو عندك أخطاء هناك، افتح «تثبيت» مرة وانت داخل بحسابك."
                l.list.isEmpty() -> "مربوط"
                else -> "مربوط، وعندك ${mistakesText(Mistakes(l.list).count)}"
            }, color = dim, style = MaterialTheme.typography.bodyMedium,
        )
        l.error?.let { Text(it, Modifier.padding(top = 4.dp), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }
        if (!ui.guest) Row(Modifier.padding(top = 6.dp), Arrangement.spacedBy(8.dp)) {
            if (!l.linked) FilledTonalButton({ actions.linkTathbeet(ctx) }, enabled = !l.busy) { Text(if (l.busy) "بيربط…" else "اربط تثبيت") }
            else { if (l.error != null) FilledTonalButton({ actions.retryTathbeet() }) { Text("جرّب تاني") }; OutlinedButton({ actions.unlinkTathbeet() }) { Text("فك الربط") } }
        }
    }
}

/** الآية اللي منها اسم التطبيق. نصها من ملف المصحف نفسه، وكلمة الاسم بس بلون اللوجو. */
@Composable
fun NameAyah(text: MushafText?, modifier: Modifier = Modifier) {
    val w = text?.ayah(17, 78)?.takeLast(5)
    val nameColor = MaterialTheme.colorScheme.primary
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(buildAnnotatedString {
            w ?: return@buildAnnotatedString
            append("﴿"); append(w.dropLast(1).joinToString(" ")); append(" "); withStyle(SpanStyle(color = nameColor)) { append(w.last()) }; append("﴾")
        }, fontFamily = HafsFamily, fontSize = 25.sp, lineHeight = 44.sp, textAlign = TextAlign.Center)
        Text("الإسراء ${ar(78)}", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
    }
}

package com.mashhood.app

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONArray

/**
 * أحاديث فيها تعليمات للإمام نفسه، اختارها صاحب التطبيق من البخاري ومسلم. النص من assets/hadith.json منقول من المصدر زي ما هو:
 * مفيش شرح ولا تعليق من عندنا، وممنوع أي نص يتكتب بالإيد. التفاصيل في claude/mashhood-salah-cards.md.
 */
data class Hadith(val id: String, val narrator: String, val text: String, val source: String, val number: Int) {
    companion object {
        fun parse(json: String): List<Hadith> = JSONArray(json).let { a -> (0 until a.length()).map { a.getJSONObject(it) } }.map { Hadith(it.getString("id"), it.getString("narrator"), it.getString("hadith"), it.getString("source"), it.getString("number").toInt()) }
    }
}

/**
 * حديث جديد في كل يوم التطبيق بيتفتح فيه، ومن غير تكرار. يوم ما اتفتحش ما بيضيّعش حديث، ولما يخلصوا next يعدّي العدد ومفيش حاجة تظهر.
 * index = ترتيب حديث اليوم، day = اليوم اللي ظهر فيه (epoch day)، closed = قفله النهارده.
 */
data class HadithDay(val index: Int = -1, val day: Long = Long.MIN_VALUE, val closed: Boolean = false) {
    // لو ساعة الموبايل رجعت لورا، نفضل على نفس الحديث
    fun on(today: Long): HadithDay = if (today > day) HadithDay(index + 1, today) else this
    fun of(all: List<Hadith>): Hadith? = if (closed) null else all.getOrNull(index)
}

@Composable
private fun HadithText(h: Hadith) {
    Text(h.text, fontSize = 17.sp, lineHeight = 32.sp)
    Text("عن ${h.narrator}، ${h.source} ${ar(h.number)}", Modifier.padding(top = 4.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
}

@Composable
fun HadithCard(h: Hadith, onClose: () -> Unit, onAll: () -> Unit) = Panel {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("للإمام", Modifier.weight(1f), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleSmall)
        IconButton(onClose, Modifier.size(32.dp)) { Icon(Icons.Default.Close, "اقفل حديث النهارده", Modifier.size(18.dp)) }
    }
    HadithText(h)
    TextButton(onAll, contentPadding = PaddingValues(0.dp)) { Text("كل الأحاديث") }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HadithScreen(all: List<Hadith>, onClose: () -> Unit) {
    BackHandler(onBack = onClose)
    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing, containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar({ Text("أحاديث للإمام", style = MaterialTheme.typography.titleLarge) }, navigationIcon = { IconButton(onClose) { Icon(Icons.Default.Close, "اقفل") } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background))
        },
    ) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad).consumeWindowInsets(pad), contentPadding = PaddingValues(16.dp, 4.dp, 16.dp, 32.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(all, { it.id }) { h -> Panel { HadithText(h) } }
        }
    }
}

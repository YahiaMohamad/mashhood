package com.mashhood.app

import android.graphics.Bitmap
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.view.drawToBitmap

/** يفتح صفحة الرأي من أي شاشة (claude/family-ui.md §1.4) */
val LocalFeedback = staticCompositionLocalOf<() -> Unit> { {} }

/** صورة للشاشة الحالية، تفضل في الذاكرة لحد ما صفحة الرأي تتقفل. ما بتتبعتش غير لو المستخدم ضافها. */
fun capture(view: android.view.View): Bitmap? = runCatching {
    val b = view.drawToBitmap()
    val side = maxOf(b.width, b.height)
    if (side <= 1280) b else Bitmap.createScaledBitmap(b, b.width * 1280 / side, b.height * 1280 / side, true)
}.getOrNull()

/** الشريط اللي فوق، واحد لكل الشاشات: سهم أو اسم، وبعدين زرار الشاشة، و💬، و⚙️ آخر واحد */
@Composable
fun AppBar(onBack: (() -> Unit)? = null, onSettings: (() -> Unit)? = null, action: @Composable () -> Unit = {}, height: Dp = 64.dp, title: @Composable () -> Unit) {
    val feedback = LocalFeedback.current
    Surface(color = MaterialTheme.colorScheme.background) {
        Row(
            Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                .heightIn(min = height).padding(start = if (onBack == null) 16.dp else 4.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            onBack?.let { IconButton(it) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "رجوع") } }
            Box(Modifier.weight(1f).padding(vertical = 4.dp)) { title() }
            action()
            IconButton(feedback) { Icon(painterResource(R.drawable.ic_chat), "ابعت رأيك أو مشكلة") }
            onSettings?.let { IconButton(it) { Icon(Icons.Outlined.Settings, "الإعدادات") } }
        }
    }
}

@Composable
fun BarTitle(text: String) = Text(text, style = MaterialTheme.typography.titleLarge)

/** سطر بيفتح صفحة: العنوان، وسهم لقدّام */
@Composable
fun GoRow(title: String, sub: String? = null, onClick: () -> Unit) = Panel(onClick = onClick) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            sub?.let { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium) }
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

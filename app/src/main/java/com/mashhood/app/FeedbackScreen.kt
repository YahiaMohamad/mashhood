package com.mashhood.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

/** تصغير الصورة لحد ما تدخل جوه مستند Firestore */
private fun shrink(context: Context, uri: Uri): Pair<Bitmap, String>? = runCatching {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    context.contentResolver.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it, null, bounds) }
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= 1280) sample *= 2
    val options = BitmapFactory.Options().apply { inSampleSize = sample }
    var bitmap = context.contentResolver.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it, null, options) }!!
    encode(bitmap)
}.getOrNull()

private fun encode(start: Bitmap): Pair<Bitmap, String>? {
    var bitmap = start
    var quality = 75
    while (true) {
        val out = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out)
        val text = Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
        if (text.length <= 700_000) return bitmap to text
        if (quality > 45) quality -= 15
        else bitmap = Bitmap.createScaledBitmap(bitmap, bitmap.width * 3 / 4, bitmap.height * 3 / 4, true)
    }
}

/** صفحة كاملة مش نافذة: الكيبورد والكلام الطويل بيبقوا أريح */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FeedbackScreen(accountEmail: String, screen: Bitmap? = null, onClose: () -> Unit) {
    BackHandler(onBack = onClose)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val dim = MaterialTheme.colorScheme.onSurfaceVariant
    var type by rememberSaveable { mutableStateOf("problem") }
    var text by rememberSaveable { mutableStateOf("") }
    var withEmail by rememberSaveable { mutableStateOf(false) }
    var typedEmail by rememberSaveable { mutableStateOf("") }
    var picture by remember { mutableStateOf<Pair<Bitmap, String>?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch { picture = withContext(Dispatchers.IO) { shrink(context, uri) } }
    }
    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing, containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            Row(Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)).heightIn(min = 64.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClose) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "رجوع") }
                Text("ابعت رأيك أو مشكلة", style = MaterialTheme.typography.titleLarge)
            }
        },
    ) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).consumeWindowInsets(pad).imePadding().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(type == "problem", { type = "problem" }, { Text("مشكلة") })
                FilterChip(type == "idea", { type = "idea" }, { Text("اقتراح") })
            }
            OutlinedTextField(
                text, { text = it.take(4000) }, Modifier.fillMaxWidth(), minLines = 5,
                placeholder = { Text(if (type == "problem") "إيه اللي حصل؟" else "نفسك في إيه؟") },
            )
            picture?.let { (bitmap, _) ->
                Box {
                    Image(bitmap.asImageBitmap(), "صورة الشاشة", Modifier.heightIn(max = 260.dp))
                    FilledTonalIconButton({ picture = null }, Modifier.align(Alignment.TopEnd)) { Icon(Icons.Default.Close, "شيل الصورة") }
                }
            }
            if (picture == null) {
                screen?.let { b -> TextButton({ picture = encode(b) }) { Text("ضيف صورة الشاشة اللي كنت فيها") } }
                TextButton({ picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) { Text("ضيف صورة من الموبايل") }
            }
            if (accountEmail.isNotEmpty()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(withEmail, { withEmail = it })
                    Text("ابعتها بإيميلي ($accountEmail) عشان تردّوا عليا", style = MaterialTheme.typography.bodyMedium)
                }
                if (!withEmail) Text("من غير العلامة هتوصلنا من غير ما نعرف انت مين.", color = dim, style = MaterialTheme.typography.bodySmall)
            } else {
                OutlinedTextField(typedEmail, { typedEmail = it.take(200) }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("إيميلك لو عايز نرد (اختياري)") })
            }
            Button(enabled = text.isNotBlank(), modifier = Modifier.fillMaxWidth(), onClick = {
                val email = if (accountEmail.isEmpty()) typedEmail.trim() else if (withEmail) accountEmail else ""
                Insider.feedback(type, text.trim(), email, picture?.second.orEmpty())
                android.widget.Toast.makeText(context, "وصلنا، شكرًا", android.widget.Toast.LENGTH_LONG).show()
                onClose()
            }) { Text("ابعت") }
        }
    }
}

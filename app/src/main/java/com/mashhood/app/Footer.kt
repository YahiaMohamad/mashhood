package com.mashhood.app

import android.content.Intent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect

/** ذيل الرئيسية (claude/family-ui.md §1.9): اللوجو وآية الاسم، وأيقونات تطبيقاتنا، و«عن الناشر» */
@Composable
fun HomeFooter(mushaf: MushafText?, openCard: (String) -> Unit, openAbout: () -> Unit) {
    val ctx = LocalContext.current
    val catalog by produceState(Family.local(ctx)) { Family.refresh(ctx)?.let { value = it } }
    var resumed by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) { resumed++; onPauseOrDispose {} }
    Column(Modifier.fillMaxWidth().padding(top = 28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Image(painterResource(R.drawable.ic_logo), null, Modifier.size(52.dp, 59.dp))
        Text("مشهود", Modifier.padding(top = 4.dp), style = MaterialTheme.typography.titleLarge)
        NameAyah(mushaf, Modifier.padding(top = 4.dp))
        val apps = catalog?.others(ctx.packageName).orEmpty()
        if (apps.isNotEmpty()) Row(Modifier.fillMaxWidth().padding(top = 18.dp), Arrangement.SpaceEvenly) {
            for (app in apps) {
                val installed = remember(app.id, resumed) { FamilyInstall.installed(ctx, app.id) != null }
                val open = {
                    Insider.count("family_tap")
                    val i = if (installed) ctx.packageManager.getLaunchIntentForPackage(app.id) else null
                    if (i != null) runCatching { ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } else openCard(app.id)
                    Unit
                }
                Column(
                    Modifier.weight(1f).clip(MaterialTheme.shapes.medium).clickable(onClick = open).padding(vertical = 6.dp)
                        .clearAndSetSemantics { contentDescription = app.name + if (installed) "، متثبّت، افتحه" else "، مش متثبّت، نزّله"; role = Role.Button; onClick { open(); true } },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(Modifier.size(52.dp)) {
                        CatalogImage(
                            app.icon, Modifier.fillMaxSize().clip(MaterialTheme.shapes.small).alpha(if (installed) 1f else .45f),
                            if (installed) null else ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f) }),
                        )
                        if (!installed) Box(Modifier.align(Alignment.BottomEnd).offset((-4).dp, 4.dp).size(20.dp).background(MaterialTheme.colorScheme.primary, CircleShape), Alignment.Center) {
                            Icon(painterResource(R.drawable.ic_download), null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onPrimary)
                        }
                    }
                    Text(app.name, Modifier.padding(top = 6.dp), maxLines = 1, softWrap = false, textAlign = TextAlign.Center, style = MaterialTheme.typography.labelMedium)
                }
            }
        }
        TextButton(openAbout, Modifier.padding(top = 6.dp)) { Text("عن الناشر") }
    }
}

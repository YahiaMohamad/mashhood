package com.mashhood.app

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.core.content.IntentCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.util.Locale

class MainActivity : ComponentActivity() {
    private val vm: AppViewModel by viewModels()

    /** التطبيق عربي حتى لو الموبايل بلغة تانية (التقويم والاتجاه) */
    override fun attachBaseContext(base: Context) {
        val c = android.content.res.Configuration(base.resources.configuration)
        c.setLocale(Locale.forLanguageTag("ar-EG"))
        super.attachBaseContext(base.createConfigurationContext(c))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) handle(intent)
        setContent {
            val ui by vm.ui.collectAsStateWithLifecycle()
            val mushaf by vm.mushaf.collectAsStateWithLifecycle()
            MashhoodRoot(ui, vm.quran, vm, mushaf = mushaf)
        }
    }

    override fun onStart() { super.onStart(); vm.onForeground(); Insider.start() }
    override fun onStop() { Insider.stop(); super.onStop() }
    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); handle(intent) }

    private fun handle(i: Intent?) {
        val uri: Uri? = when (i?.action) {
            Intent.ACTION_VIEW -> i.data
            Intent.ACTION_SEND -> IntentCompat.getParcelableExtra(i, Intent.EXTRA_STREAM, Uri::class.java)
            else -> null
        }
        uri?.let(vm::readImport)
    }
}

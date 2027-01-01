package com.mashhood.app

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import androidx.core.content.IntentCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import java.io.File

/**
 * تحديث التطبيق لنفسه من غير شاشة تأكيد (claude/family.md §1-ج): أندرويد 12 فيما فوق بيسمح بده،
 * ولو طلب تأكيد برضه (أول مرة، أو موبايل أقدم) الـ receiver بيفتح شاشته.
 */
object SelfInstall {
    /** بيزيد كل ما التركيب يفشل أو يتلغي */
    val failures = MutableStateFlow(0)
    fun failed() = failures.update { it + 1 }

    fun params() = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
        if (Build.VERSION.SDK_INT >= 31) setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
    }

    fun commit(context: Context, apk: File) {
        val installer = context.packageManager.packageInstaller
        val id = installer.createSession(params().apply { setAppPackageName(context.packageName) })
        try {
            installer.openSession(id).use { s ->
                s.openWrite("app.apk", 0, apk.length()).use { out -> apk.inputStream().use { it.copyTo(out) }; s.fsync(out) }
                // لازم MUTABLE عشان أندرويد يحط فيه حالة التركيب
                val flags = PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
                s.commit(PendingIntent.getBroadcast(context, id, Intent(context, InstallReceiver::class.java), flags).intentSender)
            }
        } catch (e: Exception) {
            runCatching { installer.abandonSession(id) }
            throw e
        }
    }
}

class InstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_SUCCESS -> Unit
            PackageInstaller.STATUS_PENDING_USER_ACTION -> runCatching {
                val confirm = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_INTENT, Intent::class.java)!!
                context.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }.onFailure { SelfInstall.failed() }
            else -> SelfInstall.failed()
        }
    }
}

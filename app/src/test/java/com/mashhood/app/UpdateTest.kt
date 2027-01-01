package com.mashhood.app

import android.content.pm.PackageInstaller
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class UpdateTest {
    private fun json(build: Int) = """{"build":$build,"name":"x","url":"https://github.com/YahiaMohamad/mashhood/releases/download/b/mashhood.apk","sha256":"aa","size":1}"""

    /** null = الملف مش موجود */
    private fun updater(stable: Int?, trial: Int?) = Updater(ApplicationProvider.getApplicationContext()).apply {
        source = { url -> val b = (if (url == Updater.BETA) trial else stable) ?: throw IOException("404"); json(b).byteInputStream() to 0L }
    }

    private fun newer(stable: Int?, trial: Int?, beta: Boolean) = runBlocking { updater(stable, trial).newer(beta)?.build }

    @Test fun trialOnlyForThoseWhoAsked() {
        val now = BuildConfig.VERSION_CODE
        assertNull(newer(now, now + 5, beta = false))
        assertEquals(now + 5, newer(now, now + 5, beta = true))
        assertEquals(now + 7, newer(now + 7, now + 5, beta = true))
        // مفيش تجريبية لسه
        assertEquals(now + 1, newer(now + 1, null, beta = true))
        assertNull(newer(now, null, beta = true))
    }

    @Test(expected = IOException::class) fun offline() { newer(null, null, beta = true) }

    @Test fun silentInstallAsksForNoConfirmation() {
        val p = SelfInstall.params()
        assertEquals(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED, PackageInstaller.SessionParams::class.java.getDeclaredField("requireUserAction").apply { isAccessible = true }.getInt(p))
    }

    @Test fun failureIsReported() {
        val before = SelfInstall.failures.value
        InstallReceiver().onReceive(ApplicationProvider.getApplicationContext(), android.content.Intent().putExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE_ABORTED))
        assertEquals(before + 1, SelfInstall.failures.value)
    }
}

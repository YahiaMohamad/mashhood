package com.mashhood.app

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.io.ByteArrayInputStream
import java.security.MessageDigest

@RunWith(RobolectricTestRunner::class)
@org.robolectric.annotation.Config(sdk = [35], application = android.app.Application::class)
class FamilyInstallTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private val bytes = "apk".toByteArray()
    private val sha = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
    private fun v(hash: String = sha, code: Long = 5) = AppVersion(code, "1", "https://github.com/YahiaMohamad/x/releases/download/a/x.apk", hash, 3)
    private val updater get() = Updater(app).apply { source = { ByteArrayInputStream(bytes) to 3L } }

    @Test fun buttonStates() {
        assertEquals(CardState.GET, FamilyInstall.state(null, v()))
        assertEquals(CardState.GET, FamilyInstall.state(null, null))
        assertEquals(CardState.UPDATE, FamilyInstall.state(4, v()))
        assertEquals(CardState.OPEN, FamilyInstall.state(5, v()))
        assertEquals(CardState.OPEN, FamilyInstall.state(9, v()))
        assertEquals(CardState.OPEN, FamilyInstall.state(1, null))
    }

    @Test fun onlyOurLinks() {
        fun j(u: String) = """{"com.tathbeet.app":{"versionCode":2,"versionName":"1","url":"$u","sha256":"ab","size":1}}"""
        assertEquals(2L, FamilyInstall.parse(j("https://github.com/YahiaMohamad/tathbeet/releases/download/b/t.apk"))["com.tathbeet.app"]!!.code)
        for (u in listOf("https://evil.com/YahiaMohamad/t.apk", "http://github.com/YahiaMohamad/t.apk", "https://github.com/other/t.apk", "https://github.com/YahiaMohamad/../other/t.apk"))
            assertTrue(u, FamilyInstall.parse(j(u)).isEmpty())
    }

    @Test fun rejectsWrongFile() = runBlocking {
        val real = FamilyInstall.packageOf
        try {
            val out = java.io.File(app.cacheDir, "updates/family/com.a.apk")
            FamilyInstall.packageOf = { _, _ -> "com.a" }
            assertTrue(FamilyInstall.fetch(app, updater, "com.a", v()) {}.exists())
            assertTrue(runCatching { FamilyInstall.fetch(app, updater, "com.a", v("00")) {} }.isFailure); assertFalse(out.exists())
            FamilyInstall.packageOf = { _, _ -> "com.other" }
            assertTrue(runCatching { FamilyInstall.fetch(app, updater, "com.a", v()) {} }.isFailure); assertFalse(out.exists())
        } finally { FamilyInstall.packageOf = real }
    }
}

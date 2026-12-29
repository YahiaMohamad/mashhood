package com.mashhood.app

import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.robolectric.RuntimeEnvironment
import java.io.File

@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class) @org.robolectric.annotation.Config(sdk = [35], application = android.app.Application::class)
class InsiderTest {
    private val sent = ArrayList<Triple<String, String, String>>()
    private var answer = 200
    private val ctx get() = RuntimeEnvironment.getApplication()

    @Before fun fake() {
        Insider.live = false
        Insider.init(ctx)
        Insider.transport = { method, url, body, _, _ ->
            if ("accounts:signUp" in url) 200 to "{\"idToken\":\"t\",\"refreshToken\":\"r\",\"localId\":\"u1\"}"
            else { sent.add(Triple(method, url, body)); answer to "" }
        }
    }

    private fun fields(body: String) = JSONObject(body).getJSONObject("fields")

    /** نفس الحقول اللي القواعد بتقبلها بالظبط */
    @Test fun usageDocument() = runBlocking {
        Insider.user(" Imam@Example.com "); Insider.screen("mushaf"); Insider.start(); Insider.count("family_tap")
        Insider.sendNow()
        val (method, url, body) = sent.single()
        assertEquals("PATCH", method); assertTrue(url, Regex(".*/documents/usage/mashhood_\\d{4}-\\d{2}-\\d{2}_u1$").matches(url))
        val f = fields(body)
        assertEquals(setOf("app", "date", "uid", "user", "version", "seconds", "active", "screens", "counts", "updatedAt", "did", "device"), f.keys().asSequence().toSet())
        assertEquals("mashhood", f.getJSONObject("app").getString("stringValue"))
        assertTrue(f.getJSONObject("active").getBoolean("booleanValue"))
        val hash = java.security.MessageDigest.getInstance("SHA-256").digest("yahia-insider:imam@example.com".toByteArray()).joinToString("") { "%02x".format(it) }
        assertEquals(hash, f.getJSONObject("user").getString("stringValue"))
        assertFalse(body, "Example" in body || "@" in body)
        Insider.sendNow(); assertEquals("مفيش جديد، مايتبعتش تاني", 1, sent.size)
        Insider.stop()
    }

    /** القواعد القديمة بترفض الحقول الجديدة، والأرقام لازم توصل برضه */
    @Test fun oldRulesStillGetTheNumbers() = runBlocking {
        Insider.count("family_tap"); answer = 403; Insider.sendNow()
        assertEquals(2, sent.size)
        assertTrue(fields(sent[0].third).has("did")); assertFalse(fields(sent[1].third).has("did")); assertFalse(fields(sent[1].third).has("device"))
    }

    @Test fun phoneIdStaysTheSame() {
        val id = FamilyId.get(ctx)
        assertTrue(id, Regex("[0-9a-f]{32}").matches(id)); assertEquals(id, FamilyId.get(ctx))
    }

    @Test fun feedbackWaitsForTheNet() = runBlocking {
        val dir = File(ctx.filesDir, "feedback")
        Insider.feedback("problem", "مشكلة في الصفحة", "", "")
        answer = 403; Insider.sendNow(); assertEquals(1, dir.listFiles()!!.size)
        answer = 200; sent.clear(); Insider.sendNow(); assertEquals(0, dir.listFiles()!!.size)
        val f = fields(sent.first { "/feedback?documentId=" in it.second }.third)
        assertEquals(setOf("app", "version", "type", "text", "email", "image", "device", "createdAt"), f.keys().asSequence().toSet())
        assertEquals("", f.getJSONObject("email").getString("stringValue"))
    }
}

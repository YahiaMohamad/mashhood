package com.mashhood.app

import android.content.Context
import android.util.Log
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.ListenerRegistration
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.tasks.await

/** أنواع أخطاء «تثبيت الحفظ»: نفس الأسماء والدلالات والألوان هناك بالحرف. أي تغيير هناك يتنقل هنا زي ما هو. */
enum class MistakeType(val id: String, val label: String, val color: Color) {
    FORGOT_WORD("FORGOT_WORD", "نسيان كلمة", Color(0xFFE53935)),
    SUBSTITUTED_WORD("SUBSTITUTED_WORD", "إبدال كلمة", Color(0xFFFB8C00)),
    ADDED_WORD("ADDED_WORD", "زيادة كلمة", Color(0xFF1E88E5)),
    FORGOT_AYAH_START("FORGOT_AYAH_START", "نسيان بداية الآية", Color(0xFF8E24AA)),
    MISSED_WAQF("MISSED_WAQF", "ترك الوقف اللازم", Color(0xFF43A047)),
    TASHKEEL("TASHKEEL", "خطأ في التشكيل أو التجويد", Color(0xFF795548)),
    STUCK_MIDWAY("STUCK_MIDWAY", "التعثّر في وسط الآية", Color(0xFFD81B60));

    /** لون الكلمة على الصفحة زي ما بيطلع في «تثبيت» بالظبط: 30٪ فوق ورقه الأصفر، من غير ما يختلط بلون صفحتنا */
    val fill: Color get() = color.copy(alpha = 0.30f).compositeOver(PAPER)

    companion object {
        val PAPER = Color(0xFFF8EBC8)
        /** نوع مش معروف: null، فما يظهرش بلون من عندنا. «تثبيت» نفسه بيعمل كده في إصداراته القديمة. */
        fun of(id: String?) = entries.firstOrNull { it.id == id }
    }
}

/** خطأ واحد على كلمة. للقراءة بس في مشهود. */
data class Mistake(val id: String, val surah: Int, val ayah: Int, val pos: Int, val text: String, val type: MistakeType, val note: String = "", val group: String = "", val at: Long = 0) {
    companion object {
        /** null لو ممسوح أو متصحّح أو مفتاح الكلمة مش مفهوم */
        fun of(id: String, m: Map<String, Any?>): Mistake? {
            if (m["deleted"] == true || ((m["resolved"] as? Number)?.toLong() ?: 0L) != 0L) return null
            val k = (m["word"] as? String)?.split(':')?.map { it.toIntOrNull() ?: 0 } ?: return null
            if (k.size != 3 || k[0] !in 1..114 || k[1] < 1 || k[2] < 1) return null
            val type = MistakeType.of(m["type"] as? String) ?: return null
            return Mistake(id, k[0], k[1], k[2], (m["text"] as? String).orEmpty(), type, (m["note"] as? String).orEmpty().trim(), (m["group"] as? String).orEmpty(), (m["at"] as? Number)?.toLong() ?: 0L)
        }
    }
}

/** أخطاء متسجّلة مرة واحدة: كلمة أو أكتر بنفس النوع والملاحظة */
data class MistakeGroup(val items: List<Mistake>) {
    val first: Mistake get() = items.first()
    val words: String get() = items.map { it.text }.filter { it.isNotBlank() }.joinToString(" ")
}

class Mistakes(list: List<Mistake>) {
    private val sorted = list.sortedWith(compareBy({ it.surah }, { it.ayah }, { it.pos }, { it.at }))
    private val byAyah = sorted.groupBy { it.surah to it.ayah }
    val count: Int = groups(sorted).size

    fun at(w: Word): List<Mistake> = byAyah[w.surah to w.ayah]?.filter { it.pos == w.pos }.orEmpty()
    /** الأنواع الموجودة في الصفحة، بترتيبها في «تثبيت» */
    fun typesIn(p: PageData): List<MistakeType> = p.words.flatMap(::at).map { it.type }.distinct().sorted()
    fun inAyah(surah: Int, ayah: Int): Boolean = byAyah.containsKey(surah to ayah)
    /** كل كلمات التسجيل الواحد اللي الكلمة دي منه */
    fun around(l: List<Mistake>): List<MistakeGroup> = groups(l.flatMap { m -> if (m.group.isEmpty()) listOf(m) else sorted.filter { it.group == m.group } }.distinctBy { it.id })
    fun of(e: Entry, q: Quran): List<MistakeGroup> = groups(
        sorted.filter { (it.surah == e.surah && e.complete && it.ayah in e.from..e.to) || (e.short > 0 && it.surah == e.short) },
    )

    private fun groups(l: List<Mistake>) = l.groupBy { it.group.ifEmpty { it.id } }.values.map(::MistakeGroup)

    companion object { val NONE = Mistakes(emptyList()) }
}

fun mistakesText(n: Int) = counted(n, "خطأ", "خطأين", "أخطاء", "خطأ")

val LocalMistakes = staticCompositionLocalOf { Mistakes.NONE }

data class LinkState(val email: String? = null, val busy: Boolean = false, val loaded: Boolean = false, val error: String? = null, val list: List<Mistake> = emptyList()) {
    val linked: Boolean get() = email != null
}

/**
 * قراءة أخطاء «مصحفي» من مشروع Firebase بتاع «تثبيت»، بنفس حساب جوجل. شكل البيانات متفق عليه في claude/tathbeet-mashhood-sync.md.
 * الربط بطلب المستخدم بس، ومفيش أي كتابة من هنا.
 */
class TathbeetLink(context: Context) {
    private val app: FirebaseApp = FirebaseApp.getApps(context).firstOrNull { it.name == NAME } ?: FirebaseApp.initializeApp(
        context,
        FirebaseOptions.Builder().setApiKey(BuildConfig.TATHBEET_API_KEY).setApplicationId(BuildConfig.TATHBEET_APP_ID).setProjectId(BuildConfig.TATHBEET_PROJECT_ID).build(), NAME,
    )
    private val auth = FirebaseAuth.getInstance(app)
    private val db = FirebaseFirestore.getInstance(app)
    private var listener: ListenerRegistration? = null
    private val _state = MutableStateFlow(LinkState())
    val state: StateFlow<LinkState> = _state

    init { listen() }

    /** يرجع رسالة خطأ، أو null لو تمام */
    suspend fun link(account: Account, token: suspend () -> Pair<String, String>?): String? {
        _state.value = _state.value.copy(busy = true, error = null)
        val err = try {
            val t = token()
            when {
                t == null -> ""
                // نتأكد قبل الدخول، عشان ما نعملش حساب غلط في «تثبيت»
                !t.first.equals(account.email, true) -> "اختار نفس حسابك هنا: ${account.email}"
                else -> { auth.signInWithCredential(GoogleAuthProvider.getCredential(t.second, null)).await(); null }
            }
        } catch (e: FirebaseAuthException) {
            Log.e(TAG, "link failed", e)
            "«تثبيت» لسه مش سامح لمشهود بالدخول. ضيف رقم مشهود في Safelist client IDs في Firebase بتاع «تثبيت»، وجرّب تاني."
        } catch (e: Exception) {
            Log.e(TAG, "link failed", e); "الربط ما تمّش. اتأكد من النت وجرّب تاني.\n(${e.javaClass.simpleName})"
        }
        _state.value = _state.value.copy(busy = false, error = err?.ifEmpty { null })
        if (err == null) listen()
        return err
    }

    fun unlink() { auth.signOut(); listen() }

    fun retry() = listen()

    /** اللي قايم بس. ومن غير نت بتظهر آخر نسخة على الموبايل. */
    private fun listen() {
        listener?.remove(); listener = null
        val u = auth.currentUser
        _state.value = LinkState(u?.email?.ifEmpty { null } ?: u?.uid)
        u ?: return
        listener = db.collection("users").document(u.uid).collection("mistakes").whereEqualTo("deleted", false).whereEqualTo("resolved", 0)
            .addSnapshotListener { snap, e ->
                if (auth.currentUser?.uid != u.uid) return@addSnapshotListener
                if (e != null) {
                    Log.e(TAG, "mistakes listen failed", e)
                    _state.value = _state.value.copy(error = if (e.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) "«تثبيت» رفض القراءة. اتأكد إن قواعده الجديدة اتنشرت." else "ما قدرتش أجيب أخطاءك من «تثبيت».")
                    return@addSnapshotListener
                }
                snap ?: return@addSnapshotListener
                _state.value = _state.value.copy(loaded = !snap.metadata.isFromCache || snap.size() > 0, error = null, list = snap.documents.mapNotNull { d -> d.data?.let { Mistake.of(d.id, it) } })
            }
    }

    private companion object { const val NAME = "tathbeet"; const val TAG = "Mashhood" }
}

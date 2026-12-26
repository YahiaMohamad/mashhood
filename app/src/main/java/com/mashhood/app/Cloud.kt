package com.mashhood.app

import android.content.Context
import android.util.Log
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.Credential
import androidx.credentials.CredentialManager
import androidx.credentials.CredentialOption
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.NoCredentialException
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.auth.AuthCredential
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthRecentLoginRequiredException
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.MetadataChanges
import com.google.firebase.firestore.SetOptions
import com.google.firebase.firestore.Source
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout

data class Account(val uid: String, val name: String, val email: String)

data class CloudState(
    /** null = لسه بيتحمّل */
    val entries: List<Entry>? = null,
    val pending: Int = 0,
    /** البيانات المعروضة من الجهاز ولم تُؤكَّد من السيرفر بعد */
    val fromCache: Boolean = true,
    val settings: Settings = Settings(),
    val mosques: List<Mosque> = emptyList(),
    val plans: List<RamadanPlan> = emptyList(),
    /** القواعد المنشورة أقدم من التطبيق: السجل شغال، والمساجد والإعدادات لأ */
    val oldRules: Boolean = false,
    val error: CloudError? = null,
    /** شغال من غير حساب، والبيانات على الموبايل بس */
    val guest: Boolean = false,
)

enum class CloudError { DENIED, OTHER }

/**
 * كل البيانات على Firestore، ونسختها المحفوظة على الجهاز هي ما يعمل به التطبيق من غير نت:
 * الكتابة تظهر فورًا وتقف في الطابور، وتُرفع وحدها لما الشبكة ترجع. لذلك لا ننتظر (await) أي كتابة عادية.
 */
class Cloud(context: Context) {
    private val app: FirebaseApp = FirebaseApp.getApps(context).firstOrNull { it.name == FirebaseApp.DEFAULT_APP_NAME } ?: FirebaseApp.initializeApp(
        context,
        FirebaseOptions.Builder()
            .setApiKey(BuildConfig.FIREBASE_API_KEY)
            .setApplicationId(BuildConfig.FIREBASE_APP_ID)
            .setProjectId(BuildConfig.FIREBASE_PROJECT_ID)
            .build(),
    )
    private val auth = FirebaseAuth.getInstance(app)
    private val db = FirebaseFirestore.getInstance(app)

    private val _account = MutableStateFlow(current())
    val account: StateFlow<Account?> = _account
    private val _state = MutableStateFlow(CloudState())
    val state: StateFlow<CloudState> = _state

    /** كتابة رفضها السيرفر بعد ما ظهرت على الشاشة */
    var onWriteRejected: () -> Unit = {}
    /** بيانات الموبايل اتنقلت للحساب */
    var onMoved: (Int) -> Unit = {}
    var onMoveFailed: () -> Unit = {}

    fun retryMove() { listeningTo?.let(::move) }

    private val prefs = context.getSharedPreferences("app", Context.MODE_PRIVATE)
    private val store = LocalStore(java.io.File(context.filesDir, "guest.json"))
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var moving = false
    private var guest: Boolean
        get() = prefs.getBoolean("guest", false)
        set(v) = prefs.edit().putBoolean("guest", v).apply()

    /** «تخطّي» في شاشة الدخول */
    fun startGuest() { guest = true; listen(null) }

    private fun local(f: (LocalStore.Data) -> LocalStore.Data) {
        if (!_state.value.guest) return
        store.update(f); _state.value = store.data.state()
    }

    /** ينقل بيانات الموبايل للحساب بعد الدخول. لو ما كملش، الملف بيفضل ويتجرب تاني في الفتحة الجاية. */
    private fun move(uid: String) {
        if (moving || store.data.empty) { if (store.data.empty) guest = false; return }
        moving = true
        scope.launch {
            try {
                withTimeout(60_000) {
                    val has = entries(uid).get(Source.SERVER).await().documents.map { it.id }.toSet()
                    val user = userDoc(uid).get(Source.SERVER).await().exists()
                    val m = mosques(uid).get(Source.SERVER).await().documents.map { it.id }.toSet(); val p = plans(uid).get(Source.SERVER).await().documents.map { it.id }.toSet()
                    if (auth.currentUser?.uid != uid) return@withTimeout
                    val up = LocalStore.toUpload(store.data, has, user, m, p)
                    val writes = up.entries.map { (id, e) -> entries(uid).document(id) to Codec.toMap(e) } + up.mosques.map { (id, x) -> mosques(uid).document(id) to Codec.toMap(x) } +
                        up.plans.map { (id, x) -> plans(uid).document(id) to Codec.toMap(x) } + listOfNotNull(up.settings?.let { userDoc(uid) to Codec.toMap(it) })
                    for (part in writes.chunked(400)) { val b = db.batch(); for ((d, x) in part) b.set(d, x, SetOptions.merge()); b.commit().await() }
                    val n = store.data.entries.size
                    store.clear(); guest = false
                    if (n > 0) onMoved(n)
                }
            } catch (e: Exception) { Log.e(TAG, "move failed", e); onMoveFailed() } finally { moving = false }
        }
    }

    private var listeners = listOf<ListenerRegistration>()
    private var listeningTo: String? = null

    init {
        auth.addAuthStateListener {
            val a = current()
            _account.value = a
            if (a?.uid != listeningTo) listen(a?.uid)
        }
        if (auth.currentUser == null && guest) listen(null)
    }

    private fun current(): Account? = auth.currentUser?.let {
        val mail = it.email.orEmpty()
        Account(it.uid, it.displayName?.takeIf(String::isNotBlank) ?: mail.substringBefore('@'), mail)
    }

    private fun userDoc(uid: String) = db.collection("users").document(uid)
    private fun mosques(uid: String) = userDoc(uid).collection("mosques")
    private fun plans(uid: String) = userDoc(uid).collection("plans")
    private fun entries(uid: String) = userDoc(uid).collection("entries")

    fun retry() = listen(auth.currentUser?.uid)

    private fun listen(uid: String?) {
        listeners.forEach { it.remove() }
        listeners = emptyList()
        listeningTo = uid
        _state.value = CloudState()
        if (uid == null) { if (guest) _state.value = store.data.state(); return }
        move(uid)
        listeners = listOf(
            entries(uid).addSnapshotListener(MetadataChanges.INCLUDE) { snap, e ->
                if (listeningTo != uid) return@addSnapshotListener
                if (e != null) { fail(e); return@addSnapshotListener }
                snap ?: return@addSnapshotListener
                val list = snap.documents.mapNotNull { d -> d.data?.let { Codec.fromMap(d.id, it) } }
                _state.value = _state.value.copy(
                    entries = list,
                    pending = snap.documents.count { it.metadata.hasPendingWrites() }
                        .coerceAtLeast(if (snap.metadata.hasPendingWrites()) 1 else 0),
                    fromCache = snap.metadata.isFromCache,
                    error = null,
                )
            },
            userDoc(uid).addSnapshotListener { snap, e ->
                if (listeningTo != uid || e != null || snap == null) return@addSnapshotListener
                _state.value = _state.value.copy(settings = Codec.settings(snap.data.orEmpty()))
            },
            plans(uid).addSnapshotListener { snap, e ->
                if (listeningTo != uid || e != null || snap == null) return@addSnapshotListener
                _state.value = _state.value.copy(plans = snap.documents.mapNotNull { d -> d.data?.let(Codec::ramadan) })
            },
            mosques(uid).addSnapshotListener { snap, e ->
                if (listeningTo != uid) return@addSnapshotListener
                if (e != null) {
                    Log.e(TAG, "mosques listen failed", e)
                    if (e.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) _state.value = _state.value.copy(oldRules = true)
                    return@addSnapshotListener
                }
                _state.value = _state.value.copy(mosques = snap?.documents.orEmpty().mapNotNull { d -> d.data?.let { Codec.mosque(d.id, it) } }, oldRules = false)
            },
        )
    }

    private fun fail(e: Exception) {
        Log.e(TAG, "listen failed", e)
        val denied = (e as? FirebaseFirestoreException)?.code == FirebaseFirestoreException.Code.PERMISSION_DENIED
        _state.value = _state.value.copy(error = if (denied) CloudError.DENIED else CloudError.OTHER)
    }

    private fun rejected(e: Exception) { Log.e(TAG, "write rejected", e); onWriteRejected() }

    fun save(e: Entry) {
        val uid = listeningTo ?: return local { it.copy(entries = it.entries + (e.id to e)) }
        entries(uid).document(e.id).set(Codec.toMap(e)).addOnFailureListener(::rejected)
    }

    fun saveAll(list: List<Entry>) {
        val uid = listeningTo ?: return local { it.copy(entries = it.entries + list.associateBy { e -> e.id }) }
        for (part in list.chunked(400)) {
            val b = db.batch()
            for (e in part) b.set(entries(uid).document(e.id), Codec.toMap(e))
            b.commit().addOnFailureListener(::rejected)
        }
    }

    fun delete(id: String) {
        val uid = listeningTo ?: return local { it.copy(entries = it.entries - id) }
        entries(uid).document(id).delete().addOnFailureListener(::rejected)
    }

    fun saveSettings(s: Settings) {
        val uid = listeningTo ?: return local { it.copy(settings = s) }
        userDoc(uid).set(Codec.toMap(s), SetOptions.merge()).addOnFailureListener(::rejected)
    }

    fun saveMosque(m: Mosque) {
        val uid = listeningTo ?: return local { it.copy(mosques = it.mosques + (m.id to m)) }
        mosques(uid).document(m.id).set(Codec.toMap(m)).addOnFailureListener(::rejected)
    }

    fun savePlan(p: RamadanPlan) {
        val uid = listeningTo ?: return local { it.copy(plans = it.plans + (p.id to p)) }
        plans(uid).document(p.id).set(Codec.toMap(p)).addOnFailureListener(::rejected)
    }

    fun deleteMosque(id: String) {
        val uid = listeningTo ?: return local { it.copy(mosques = it.mosques - id) }
        mosques(uid).document(id).delete().addOnFailureListener(::rejected)
    }

    // ---------- الهوية ----------
    /** null عند النجاح، أو رسالة تظهر للمستخدم؛ ونص فارغ لو المستخدم نفسه قفل الشاشة */
    suspend fun signIn(activity: Context): String? = try {
        auth.signInWithCredential(googleCredential(activity)).await()
        null
    } catch (e: GetCredentialCancellationException) {
        ""
    } catch (e: NoCredentialException) {
        Log.e(TAG, "no credential", e)
        "مفيش حساب جوجل متاح على الموبايل. ضيف حساب من إعدادات الموبايل وجرّب تاني."
    } catch (e: Exception) {
        Log.e(TAG, "sign-in failed", e)
        "الدخول ما تمّش. اتأكد من النت وجرّب تاني.\n(${e.javaClass.simpleName})"
    }

    private suspend fun googleCredential(activity: Context): AuthCredential = GoogleAuthProvider.getCredential(googleToken(activity).idToken, null)

    suspend fun googleToken(activity: Context): GoogleIdTokenCredential {
        val manager = CredentialManager.create(activity)
        suspend fun attempt(o: CredentialOption): Credential =
            manager.getCredential(activity, GetCredentialRequest.Builder().addCredentialOption(o).build()).credential
        val web = BuildConfig.FIREBASE_WEB_CLIENT_ID
        val cred = try {
            attempt(GetGoogleIdOption.Builder().setFilterByAuthorizedAccounts(false).setServerClientId(web).build())
        } catch (e: NoCredentialException) {
            // يحدث على بعض الأجهزة: نفتح قائمة الحسابات الكاملة
            attempt(GetSignInWithGoogleOption.Builder(web).build())
        }
        require(cred is CustomCredential && cred.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL)
        return GoogleIdTokenCredential.createFrom(cred.data)
    }

    suspend fun signOut(context: Context) {
        auth.signOut()
        runCatching { CredentialManager.create(context).clearCredentialState(ClearCredentialStateRequest()) }
    }

    /** يمسح كل بيانات المستخدم من السيرفر ثم الحساب نفسه. محتاج نت، ويرمي استثناء لو لم يكتمل. */
    suspend fun deleteAccount(activity: Context) {
        val user = auth.currentUser ?: run { store.clear(); guest = false; listen(null); return }
        // نثبت الهوية أولًا حتى لا تُمسح البيانات ويفشل مسح الحساب
        val credential = googleCredential(activity)
        user.reauthenticate(credential).await()
        withTimeout(60_000) {
            val docs = entries(user.uid).get(Source.SERVER).await().documents +
                runCatching { plans(user.uid).get(Source.SERVER).await().documents }.getOrDefault(emptyList()) +
                runCatching { mosques(user.uid).get(Source.SERVER).await().documents }.getOrDefault(emptyList())
            for (part in docs.chunked(400)) {
                val b = db.batch(); part.forEach { b.delete(it.reference) }; b.commit().await()
            }
            userDoc(user.uid).delete().await()
            try { user.delete().await() } catch (e: FirebaseAuthRecentLoginRequiredException) {
                user.reauthenticate(credential).await(); user.delete().await()
            }
        }
        runCatching { CredentialManager.create(activity).clearCredentialState(ClearCredentialStateRequest()) }
    }

    private companion object { const val TAG = "Mashhood" }
}

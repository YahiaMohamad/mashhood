# مشهود

رفيق الإمام في اختيار الآيات: سجل للي اتصلّى بيه في الفجر والمغرب والعشاء، وباكلوج للي ناوي تصلي بيه، ومكان الوقفة بين الركعتين.

**نزّل آخر إصدار:** [mashhood.apk](https://github.com/YahiaMohamad/mashhood/releases/latest/download/mashhood.apk)، وبعد كده بيتحدّث من جوه التطبيق.

## للمطوّر

- Kotlin وCompose. الشاشات في `Screens.kt` و`CalendarScreen.kt` و`Editor.kt` و`MosqueScreen.kt` و`Intro.kt`، والمنطق في `Model.kt` و`Mosque.kt` (الخانات والتنبيهات والمناسبات) و`Quran.kt`، وFirestore في `Cloud.kt`.
- `firestore.rules` بتتنشر يدوي من Firebase Console. اختبارها: `cd tools/rules-test && npm ci && npm test`.
- اختبارات التطبيق: `gradle :app:testDebugUnitTest`. ولصور الشاشات ضيف `-Proborazzi.test.record=true` وهتطلع في `app/build/shots`.
- أي push على `main` بيختبر ويبني APK موقّع. والنشر للناس بيحصل بس لو رسالة الـ commit بدأت بـ `release:`، والكلام اللي بيظهر في التحديث من `release-notes.txt`.
- الأسرار المطلوبة في الريبو: `KEYSTORE_BASE64` و`KEYSTORE_PASSWORD`.
- `quran_meta.txt` فيه أطوال الآيات وحدود الأرباع والركوعات بس، ومتولّد من `tools/gen_quran_meta.mjs` من حزمتي [quran-qcf4](https://www.npmjs.com/package/quran-qcf4) و[quran-meta](https://www.npmjs.com/package/quran-meta) (رخصة MIT).
- الخط IBM Plex Sans Arabic (رخصة OFL).

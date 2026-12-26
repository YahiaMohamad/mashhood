# مشهود

رفيق الإمام في اختيار الآيات: سجل للي اتصلّى بيه في الفجر والمغرب والعشاء، وقايمة انتظار للي ناوي تصلي بيه، ومكان الوقفة بين الركعتين، ومصحف المدينة تحدد منه المقطع بالدوس.

**نزّل آخر إصدار:** [mashhood.apk](https://github.com/YahiaMohamad/mashhood/releases/latest/download/mashhood.apk)، وبعد كده بيتحدّث من جوه التطبيق.

## للمطوّر

- Kotlin وCompose. الشاشات في `Screens.kt` و`CalendarScreen.kt` و`Editor.kt` و`MosqueScreen.kt` و`Intro.kt`، والمنطق في `Model.kt` و`Mosque.kt` (الخانات والتنبيهات والمناسبات) و`Quran.kt`، وFirestore في `Cloud.kt`.
- `firestore.rules` بتتنشر يدوي من Firebase Console. اختبارها: `cd tools/rules-test && npm ci && npm test`.
- اختبارات التطبيق: `gradle :app:testDebugUnitTest`. ولصور الشاشات ضيف `-Proborazzi.test.record=true` وهتطلع في `app/build/shots`.
- أي push على `main` بيختبر ويبني APK موقّع. والنشر للناس بيحصل بس لو رسالة الـ commit بدأت بـ `release:`، والكلام اللي بيظهر في التحديث من `release-notes.txt`.
- الأسرار المطلوبة في الريبو: `KEYSTORE_BASE64` و`KEYSTORE_PASSWORD`.
- الأرقام وزرار الرأي (`Insider.kt`، `FeedbackScreen.kt`) بتروح لمشروع `yahia-insider` بالشكل اللي في claude/family.md §2-ب. منقولين من تثبيت، ونسخ التجربة مابتبعتش.
- «أحاديث للإمام» في `Hadith.kt` و`assets/hadith.json`: تعليمات للإمام نفسه من البخاري ومسلم، نص ومصدر بس. ممنوع أي شرح أو نص مكتوب بالإيد، والإضافة بموافقة صاحب التطبيق.
- من غير حساب («تخطّي»): البيانات في ملف على الموبايل (`LocalStore.kt`) بنفس صيغة Firestore، و`Cloud.kt` بينقلها للحساب بعد الدخول من غير ما يكتب فوق اللي عليه.
- «عن الناشر» وتطبيقاتنا التانية في `Family.kt`، من الكتالوج المشترك (ريبو tathbeet، فولدر `catalog/`)، ونسخة احتياطية في `assets/catalog`. صور مشهود للكتالوج في `catalog/shots`، ومتولّدة من `UiTest` ببيانات عامة.
- أخطاء المستخدم من «تثبيت الحفظ» في `Mistakes.kt`: قراءة بس من مشروع Firebase بتاعه (`app/tathbeet.properties`)، وبطلب المستخدم. محتاجة رقم عميل الويب بتاع مشهود في Safelist عند Google provider هناك.
- المواعيد وسرعة القراءة في `Times.kt`: حساب فلكي من غير نت، ومتقارن في الاختبار بمكتبة adhan-js. وخطة رمضان في `Ramadan.kt` (الختمة والتوزيع) و`RamadanScreen.kt`.
- المصحف في `Mushaf.kt` (النص والخطوط والتحديد) و`MushafPage.kt` (رسم الصفحة والأقواس) و`MushafScreen.kt`. التوزيع هو مصحف المدينة (QCF V1)، وخطوط الصفحات من مجمع الملك فهد بتنزل على الموبايل وقت الحاجة.
- `mushaf.txt` و`quran_meta.txt` متولّدين من [Quran.com API](https://api-docs.quran.foundation) بـ `tools/get_mushaf_pages.py` وبعده `tools/gen_mushaf.py`. النص من المصدر زي ما هو، وممنوع يتعدّل باليد.
- لصور الشاشات بخط المصحف الأصلي: حط خطوط الصفحات (`p1.ttf`…) في مجلد، ومرّر مساره في `MASHHOOD_FONTS`.
- خط الواجهة IBM Plex Sans Arabic (رخصة OFL)، وخط حفص من مجمع الملك فهد لطباعة المصحف الشريف.

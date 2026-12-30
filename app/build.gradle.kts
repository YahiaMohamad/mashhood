import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("io.github.takahirom.roborazzi")
}

android {
    namespace = "com.mashhood.app"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.mashhood.app"
        minSdk = 26
        targetSdk = 36
        // رقم الإصدار = رقم تشغيل البناء على GitHub، فيعرف التطبيق أن هناك أحدث
        versionCode = System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull() ?: 1
        versionName = "0.10.1"

        val fb = Properties().apply { file("firebase.properties").inputStream().use { load(it) } }
        for ((field, key) in listOf(
            "FIREBASE_API_KEY" to "apiKey", "FIREBASE_APP_ID" to "appId",
            "FIREBASE_PROJECT_ID" to "projectId", "FIREBASE_WEB_CLIENT_ID" to "webClientId",
        )) buildConfigField("String", field, "\"${fb.getProperty(key)}\"")
        // مشروع «تثبيت الحفظ»، لقراءة أخطاء المستخدم منه لو ربطه
        val tb = Properties().apply { file("tathbeet.properties").inputStream().use { load(it) } }
        for ((field, key) in listOf("TATHBEET_API_KEY" to "apiKey", "TATHBEET_APP_ID" to "appId", "TATHBEET_PROJECT_ID" to "projectId"))
            buildConfigField("String", field, "\"${tb.getProperty(key)}\"")
    }
    signingConfigs {
        // المفتاح وكلمة سره من أسرار GitHub، ولا يوجد أي منهما في الكود
        val ks = System.getenv("KEYSTORE_FILE").orEmpty()
        val pw = System.getenv("KEYSTORE_PASSWORD").orEmpty()
        if (ks.isNotEmpty() && pw.isNotEmpty()) create("app") {
            storeFile = file(ks)
            storePassword = pw
            keyAlias = "mashhood"
            keyPassword = pw
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // بدون المفتاح يخرج الملف غير موقَّع، ولا نوقّعه بمفتاح تجريبي أبدًا
            signingConfig = signingConfigs.findByName("app")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    testOptions.unitTests {
        isIncludeAndroidResources = true
        all {
            it.systemProperty("robolectric.graphicsMode", "NATIVE")
            it.systemProperty("mashhood.import", System.getenv("MASHHOOD_IMPORT") ?: "")
            it.systemProperty("mashhood.fonts", System.getenv("MASHHOOD_FONTS") ?: "")
            it.maxHeapSize = "2g"
        }
    }
    lint { abortOnError = true; checkReleaseBuilds = false; disable += setOf("GradleDependency", "NewerVersionAvailable", "AndroidGradlePluginVersion") }
}

kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }

dependencies {
    val bom = platform("androidx.compose:compose-bom:2025.09.00")
    implementation(bom)
    implementation("androidx.core:core-ktx:1.17.0")
    implementation("androidx.activity:activity-compose:1.11.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.3")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.10.2")
    implementation(platform("com.google.firebase:firebase-bom:33.16.0"))
    implementation("com.google.firebase:firebase-firestore")
    implementation("com.google.firebase:firebase-auth")
    implementation("androidx.credentials:credentials:1.5.0")
    implementation("androidx.credentials:credentials-play-services-auth:1.5.0")
    implementation("com.google.android.libraries.identity.googleid:googleid:1.1.1")

    testImplementation(bom)
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.16")
    testImplementation("androidx.compose.ui:ui-test-junit4")
    testImplementation("io.github.takahirom.roborazzi:roborazzi:1.50.0")
    testImplementation("io.github.takahirom.roborazzi:roborazzi-compose:1.50.0")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}

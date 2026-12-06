import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

// ---- Backend settings ------------------------------------------------------------------------
// Set these in local.properties (project root, not committed), e.g.
//   bs.apiBaseUrl=https://api.yourdomain.in/v1/
//   bs.useFakeBackend=false
// See docs/API_SETUP.md. The defaults below keep the app in demo mode.
val localProps = Properties().apply {
    rootProject.file("local.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) }
}
fun setting(key: String, default: String): String =
    localProps.getProperty(key)?.trim() ?: providers.gradleProperty(key).orNull ?: default

android {
    namespace = "com.bolosahayak.app"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.bolosahayak.app"
        minSdk = 26
        targetSdk = 36
        versionCode = 2
        versionName = "2.0.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        // ---- Backend integration switches (values come from local.properties, see top) ----
        val apiBaseUrl = setting("bs.apiBaseUrl", "https://api.bolosahayak.example/v1/").let { if (it.endsWith("/")) it else "$it/" }
        buildConfigField("String", "API_BASE_URL", "\"$apiBaseUrl\"")
        buildConfigField("boolean", "USE_FAKE_BACKEND", setting("bs.useFakeBackend", "true").toBoolean().toString())
        // Public pages linked from Profile › Privacy and the delete-account screen (Play policy).
        buildConfigField("String", "PRIVACY_URL", "\"${setting("bs.privacyUrl", "https://bolosahayak.example/privacy")}\"")
        buildConfigField("String", "TERMS_URL", "\"${setting("bs.termsUrl", "https://bolosahayak.example/terms")}\"")
        // ML-DSA-65 public key (base64) that signs the server's post-quantum keys. Printed by deploy.sh.
        buildConfigField("String", "PQ_SIGNING_KEY", "\"${setting("bs.pqSigningKey", "")}\"")
        buildConfigField("String", "GRIEVANCE_EMAIL", "\"${setting("bs.grievanceEmail", "grievance@bolosahayak.example")}\"")
    }

    signingConfigs {
        // Shared debug key (app/debug.keystore, standard "android" passwords) so every machine builds
        // APKs that install over each other. Replace with a private upload key before Play Store.
        getByName("debug") {
            storeFile = file("debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
        // Play Store upload key. Put these four lines in local.properties (never commit them):
        //   bs.release.storeFile=/path/to/upload.jks  bs.release.storePassword=…  bs.release.keyAlias=upload  bs.release.keyPassword=…
        if (setting("bs.release.storeFile", "").isNotBlank()) {
            create("release") {
                storeFile = file(setting("bs.release.storeFile", ""))
                storePassword = setting("bs.release.storePassword", "")
                keyAlias = setting("bs.release.keyAlias", "upload")
                keyPassword = setting("bs.release.keyPassword", "")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // Play rejects debug-signed bundles; the debug key is only a fallback for local test builds.
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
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
    // One template library for the app and the server: backend/app/agent/templates/templates.json.
    sourceSets {
        getByName("main") { assets.srcDir(rootProject.file("backend/app/agent/templates")) }
    }

    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            isReturnDefaultValues = true
            all {
                it.maxHeapSize = "3g"
                it.systemProperty("robolectric.graphicsMode", "NATIVE")
                it.systemProperty("roborazzi.test.record", System.getProperty("roborazzi.test.record") ?: "false")
            }
        }
    }
    packaging {
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

// Robolectric brings a newer Bouncy Castle onto the unit-test classpath, where the ML-KEM/ML-DSA classes moved
// package. Tests must run the same Bouncy Castle the app ships.
configurations.configureEach {
    if (name.contains("UnitTest", ignoreCase = true)) {
        resolutionStrategy.force("org.bouncycastle:bcprov-jdk18on:${libs.versions.bouncycastle.get()}")
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.animation)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.core.splashscreen)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.retrofit)
    implementation(libs.retrofit.kotlinx.serialization)
    implementation(libs.okhttp.logging)
    implementation(libs.androidx.work.runtime)
    implementation(libs.androidx.browser)
    // ML-KEM-768 (FIPS 203), ML-DSA-65 (FIPS 204) and X25519 for the post-quantum envelope (PqEnvelope.kt).
    implementation(libs.bouncycastle)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.runner)
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.robolectric)
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.compose.ui.test.junit4)
    testImplementation(libs.roborazzi)
    testImplementation(libs.roborazzi.compose)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
}

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.zentrix.security"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.zentrix.security"
        minSdk = 26 // Android 8.0 Oreo
        targetSdk = 35
        versionCode = 1
        versionName = "1.0.0"

        // Default production HTTPS ZENTRIX backend URL (override via ZENTRIX_API_BASE_URL)
        val apiBaseUrl = (project.findProperty("ZENTRIX_API_BASE_URL") as String?)
            ?: System.getenv("ZENTRIX_API_BASE_URL")
            ?: "https://ais-pre-3kxol3jzne5dfjmijvlceb-469009705144.asia-east1.run.app/"
        buildConfigField("String", "ZENTRIX_API_BASE_URL", "\"$apiBaseUrl\"")

        // Expected SHA-256 fingerprint of your release signing certificate for APK update verification
        val signingCertSha256 = (project.findProperty("ZENTRIX_SIGNING_CERT_SHA256") as String?) ?: ""
        buildConfigField("String", "EXPECTED_SIGNING_CERT_SHA256", "\"$signingCertSha256\"")

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        create("release") {
            val ksPath = (project.findProperty("ZENTRIX_KEYSTORE_PATH") as String?)
                ?: System.getenv("ZENTRIX_KEYSTORE_PATH")
            if (!ksPath.isNullOrBlank() && file(ksPath).exists()) {
                storeFile = file(ksPath)
                storePassword = (project.findProperty("ZENTRIX_KEYSTORE_PASSWORD") as String?)
                    ?: System.getenv("ZENTRIX_KEYSTORE_PASSWORD")
                keyAlias = (project.findProperty("ZENTRIX_KEY_ALIAS") as String?)
                    ?: System.getenv("ZENTRIX_KEY_ALIAS")
                keyPassword = (project.findProperty("ZENTRIX_KEY_PASSWORD") as String?)
                    ?: System.getenv("ZENTRIX_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            isDebuggable = false
            val relKsPath = (project.findProperty("ZENTRIX_KEYSTORE_PATH") as String?)
                ?: System.getenv("ZENTRIX_KEYSTORE_PATH")
            if (!relKsPath.isNullOrBlank() && file(relKsPath).exists()) {
                signingConfig = signingConfigs.getByName("release")
            }
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
        debug {
            isMinifyEnabled = false
            val debugApiUrl = (project.findProperty("ZENTRIX_DEBUG_API_BASE_URL") as String?)
                ?: System.getenv("ZENTRIX_DEBUG_API_BASE_URL")
                ?: "https://ais-pre-3kxol3jzne5dfjmijvlceb-469009705144.asia-east1.run.app/"
            buildConfigField("String", "ZENTRIX_API_BASE_URL", "\"$debugApiUrl\"")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.10.01")
    implementation(composeBom)

    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.navigation:navigation-compose:2.8.4")

    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")

    // Encrypted local storage for user session token & device salt (never stores banking PIN/OTP)
    implementation("androidx.security:security-crypto:1.1.0-alpha06")

    // Networking (HTTPS REST API)
    implementation("com.squareup.retrofit2:retrofit:2.11.0")
    implementation("com.squareup.retrofit2:converter-gson:2.11.0")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("com.squareup.okhttp3:logging-interceptor:4.12.0")

    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")

    debugImplementation("androidx.compose.ui:ui-tooling")
}

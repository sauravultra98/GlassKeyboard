import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

// keystore/ is private (not in git). CI writes it from the repository secrets.
// Without it, builds fall back to the debug key.
// Note: CI reads the version with a grep on this file, so the word for it appears only once below.
val keyFile = rootProject.file("keystore/key.properties")
val keyProps = Properties().apply { if (keyFile.exists()) keyFile.inputStream().use { load(it) } }
val hasKey = keyFile.exists()

android {
    namespace = "com.glasskeyboard.app"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.glasskeyboard.app"
        minSdk = 26
        targetSdk = 36
        versionCode = 23
        versionName = "1.20.0"
    }

    signingConfigs {
        if (hasKey) create("releaseKey") {
            storeFile = rootProject.file("keystore/" + keyProps.getProperty("storeFile"))
            storePassword = keyProps.getProperty("storePassword")
            keyAlias = keyProps.getProperty("keyAlias")
            keyPassword = keyProps.getProperty("keyPassword")
        }
    }

    buildTypes {
        debug {
            if (hasKey) signingConfig = signingConfigs.getByName("releaseKey")
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = if (hasKey) signingConfigs.getByName("releaseKey") else signingConfigs.getByName("debug")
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

    testOptions {
        unitTests.isIncludeAndroidResources = true
        unitTests.all {
            it.maxHeapSize = "3g"
            it.systemProperty("robolectric.graphicsMode", "NATIVE")
            it.systemProperty("shots", rootProject.file("build/shots").path)
            // Robolectric's Android jar from Google's copy of Maven Central, which does not turn build machines away (429)
            it.systemProperty("robolectric.dependency.repo.url", "https://maven-central.storage-download.googleapis.com/maven2")
            it.systemProperty("robolectric.dependency.repo.id", "google-maven-central")
            it.testLogging { showStandardStreams = true }
            // A test that hangs fails the build instead of holding it for hours
            it.timeout.set(java.time.Duration.ofMinutes(20))
        }
    }

    packaging {
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.18.0")
    implementation("androidx.customview:customview:1.2.0")
    // Saved passwords from the phone's password app, shown in the bar (Android 11 and newer)
    implementation("androidx.autofill:autofill:1.1.0")
    implementation("androidx.activity:activity-compose:1.12.4")
    implementation(platform("androidx.compose:compose-bom:2026.09.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended:1.7.8")
    // Builds the app's own colours from one seed colour
    implementation("com.materialkolor:material-kolor:4.1.1")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.10.0")

    testImplementation("junit:junit:4.13.2")
    // Runs the real keyboard view and typing code on the PC, and draws pictures of it
    testImplementation("org.robolectric:robolectric:4.16")
}

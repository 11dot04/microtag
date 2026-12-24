plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.microtag"
    // The precise 37.1 minor API level (same as B-72)
    compileSdk {
        version = release(37) {
            minorApiLevel = 1
        }
    }

    defaultConfig {
        applicationId = "com.microtag"
        minSdk = 26
        targetSdk = 36
        versionCode = 3
        versionName = "1.1.1"
        manifestPlaceholders["appLabel"] = "Microtag"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    // 1. signingConfigs MUST come BEFORE buildTypes
    signingConfigs {
        getByName("debug") {
            val localKeystore = rootProject.file("keystore/signing.jks")
            if (localKeystore.exists()) {
                storeFile = localKeystore
                storePassword = "android"
                keyAlias = "androiddebugkey"
                keyPassword = "android"
            }
        }

        // The release key is private: it never lives in the repository. The release workflow rebuilds the file from
        // a GitHub secret and passes these four values in. Without them the release build comes out unsigned.
        create("releaseKey") {
            val path = System.getenv("TAG_KEYSTORE_FILE")
            if (!path.isNullOrBlank() && file(path).exists()) {
                storeFile = file(path)
                storePassword = System.getenv("TAG_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("TAG_KEY_ALIAS")
                keyPassword = System.getenv("TAG_KEY_PASSWORD")
            }
        }
    }

    // 2. buildTypes comes AFTER signingConfigs
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            // Only attach the key when there is one, so a plain local assembleRelease still builds (unsigned).
            signingConfigs.getByName("releaseKey").takeIf { it.storeFile != null }?.let { signingConfig = it }
        }
        debug {
            // A debug build installs beside the release one, under its own name.
            applicationIdSuffix = ".debug"
            manifestPlaceholders["appLabel"] = "Microtag Debug"
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    lint {
        checkReleaseBuilds = false
        abortOnError = false
    }

    // aidl is for Shizuku; the two blocks that used to be separate are one now
    buildFeatures {
        compose = true
        aidl = true
    }

    // AGP 9 compiles Kotlin itself: no kotlin-android plugin, no kotlinOptions, no composeOptions.
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

// CHANGELOG.md rides along in the APK's assets, for the "what's new" sheet after an update. The copy task fills the folder,
// and the variant API (the supported way) adds it as an assets directory.
androidComponents {
    onVariants { variant ->
        variant.sources.assets?.addStaticSourceDirectory(layout.buildDirectory.dir("generated/changelog").get().asFile.path)
    }
}

val copyChangelog = tasks.register<Copy>("copyChangelog") {
    from(rootProject.file("CHANGELOG.md"))
    into(layout.buildDirectory.dir("generated/changelog"))
}
tasks.matching { it.name.startsWith("merge") && it.name.endsWith("Assets") }.configureEach { dependsOn(copyChangelog) }

dependencies {
    val compose = "1.13.0-beta02"
    implementation("androidx.activity:activity-compose:1.11.0")
    implementation("androidx.core:core-ktx:1.17.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.9.2")
    // LocalLifecycleOwner now lives here (see ui/Permissions.kt)
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.2")

    // Jetpack Compose, explicit versions (no BOM), matching B-72
    implementation("androidx.compose.ui:ui:$compose")
    implementation("androidx.compose.ui:ui-graphics:$compose")
    implementation("androidx.compose.foundation:foundation:$compose")
    implementation("androidx.compose.animation:animation:$compose")
    implementation("androidx.compose.material3:material3:1.5.0-beta02")
    implementation("androidx.graphics:graphics-shapes:1.1.0")

    // Shizuku Privileged API
    implementation("dev.rikka.shizuku:api:13.1.5")
    implementation("dev.rikka.shizuku:provider:13.1.5")

    // ML Kit, the unbundled flavour: the models are fetched by Google Play services the first time they are used, so
    // nothing ships in the APK. Only the screenshot scanner calls them, and that entry point is switched off for v1.
    implementation("com.google.android.gms:play-services-mlkit-text-recognition:19.0.1")
    implementation("com.google.android.gms:play-services-mlkit-barcode-scanning:18.3.1")

    // Gemini Nano through Android's AICore: the on-device option in the AI settings. The model is fetched by AICore, not shipped here.
    implementation("com.google.mlkit:genai-prompt:1.0.0-beta4")
}

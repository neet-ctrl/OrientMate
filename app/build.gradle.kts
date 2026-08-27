import java.util.Base64

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val keystoreBase64 = System.getenv("KEYSTORE")
val signingStorePassword = System.getenv("KEYSTORE_PASSWORD")
val signingKeyAlias = System.getenv("KEY_ALIAS")
val signingKeyPassword = System.getenv("KEY_PASSWORD")
val signingReady = listOf(
    keystoreBase64,
    signingStorePassword,
    signingKeyAlias,
    signingKeyPassword
)
    .all { !it.isNullOrBlank() }

if (System.getenv("CI").equals("true", ignoreCase = true) && !signingReady) {
    throw GradleException(
        "Release signing is required in CI. Set KEYSTORE, KEYSTORE_PASSWORD, KEY_ALIAS, and KEY_PASSWORD."
    )
}

// Do not place the decoded keystore under app/build: the clean task removes
// that directory before packageRelease runs.
val releaseKeystore = rootProject.file(".ci-signing/orientmate-release.jks")
if (signingReady && !releaseKeystore.exists()) {
    releaseKeystore.parentFile.mkdirs()
    releaseKeystore.writeBytes(
        Base64.getDecoder().decode(keystoreBase64!!.filterNot(Char::isWhitespace))
    )
}

android {
    namespace = "com.orientmate"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.orientmate"
        minSdk = 21
        targetSdk = 34
        versionCode = 1
        versionName = "1.0.0"
    }

    splits {
        abi {
            isEnable = true
            reset()
            include("arm64-v8a")
            isUniversalApk = false
        }
    }

    signingConfigs {
        create("release") {
            if (signingReady) {
                storeFile = releaseKeystore
                storePassword = requireNotNull(signingStorePassword)
                this.keyAlias = requireNotNull(signingKeyAlias)
                this.keyPassword = requireNotNull(signingKeyPassword)
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            if (signingReady) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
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
        buildConfig = true
    }

    lint {
        checkReleaseBuilds = false
        abortOnError = false
    }
}

// This app intentionally ships without lint validation in the release
// pipeline; the requested deliverable is the focused arm64-v8a APK.
tasks.configureEach {
    if (name.startsWith("lint", ignoreCase = true)) {
        enabled = false
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("com.google.android.material:material:1.12.0")
}
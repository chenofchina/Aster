plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "dev.aster.app"
    compileSdk = 36

    defaultConfig {
        applicationId = "dev.aster.app"
        minSdk = 26
        targetSdk = 36
        versionCode = 11
        versionName = "1.0.8"
    }

    splits {
        abi {
            isEnable = true
            reset()
            include("arm64-v8a", "x86_64")
            isUniversalApk = false
        }
    }

    signingConfigs {
        // Release signing is supplied from the environment so the keystore never
        // lives in the repository. Without these variables, local builds fall
        // back to the Android debug key.
        val storePath = System.getenv("ASTER_KEYSTORE")
        val storePassword = System.getenv("ASTER_STORE_PASSWORD")
        if (!storePath.isNullOrBlank() && !storePassword.isNullOrBlank()) {
            create("release") {
                storeFile = file(storePath)
                this.storePassword = storePassword
                keyAlias = System.getenv("ASTER_KEY_ALIAS")?.takeIf { it.isNotBlank() } ?: "aster"
                keyPassword = System.getenv("ASTER_KEY_PASSWORD")?.takeIf { it.isNotBlank() }
                    ?: storePassword
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            signingConfig = signingConfigs.findByName("release")
                ?: signingConfigs.getByName("debug")
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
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

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
        jniLibs {
            // Compress native libraries inside the APK. Android extracts them on
            // install; the download size drops a lot while runtime mapping is the same.
            useLegacyPackaging = true
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2025.10.00")
    implementation(composeBom)

    implementation(files("libs/libclash.aar"))
    implementation("org.yaml:snakeyaml:2.3")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")

    implementation("androidx.core:core-ktx:1.17.0")
    implementation("androidx.activity:activity-compose:1.11.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.10.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.10.0")

    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")

    debugImplementation("androidx.compose.ui:ui-tooling")
}
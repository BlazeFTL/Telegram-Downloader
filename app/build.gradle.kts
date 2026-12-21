import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

fun cfg(name: String): String =
    System.getenv(name)?.takeIf { it.isNotBlank() }
        ?: (project.findProperty(name) as String?)?.takeIf { it.isNotBlank() }
        ?: ""

val appVersion = Properties().apply {
    rootProject.file("version.properties").inputStream().use { load(it) }
}
val shrink = cfg("SHRINK") != "false"

android {
    namespace = "com.blazeftl.tgdownloader"
    compileSdk {
        version = release(37) { minorApiLevel = 1 }
    }

    defaultConfig {
        applicationId = "com.blazeftl.tgdownloader"
        minSdk = 29
        targetSdk = 34
        versionCode = appVersion.getProperty("VERSION_CODE").trim().toInt()
        versionName = appVersion.getProperty("VERSION_NAME").trim()

        val apiId = cfg("TG_API_ID").toIntOrNull() ?: 0
        val apiHash = cfg("TG_API_HASH")
        buildConfigField("int", "TG_API_ID", apiId.toString())
        buildConfigField("String", "TG_API_HASH", "\"$apiHash\"")
    }

    val abiList = cfg("ABIS").split(" ").filter { it.isNotBlank() }
        .ifEmpty { listOf("arm64-v8a", "armeabi-v7a") }

    splits {
        abi {
            isEnable = true
            reset()
            include(*abiList.toTypedArray())
            isUniversalApk = abiList.size > 1
        }
    }

    signingConfigs {
        create("release") {
            storeFile = file("ci.keystore")
            storePassword = "tgdownloader"
            keyAlias = "tgdownloader"
            keyPassword = "tgdownloader"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = shrink
            isShrinkResources = shrink
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.getByName("release")
        }
        debug {
            signingConfig = signingConfigs.getByName("release")
        }
    }

    if (shrink) {
        androidResources.localeFilters += "en"
    }

    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    packaging {
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
        jniLibs.useLegacyPackaging = shrink
        if (shrink) {
            resources.excludes += listOf(
                "DebugProbesKt.bin", "kotlin-tooling-metadata.json", "kotlin/**", "META-INF/*.version",
            )
        }
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2026.11.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3:1.5.0")
    implementation("androidx.compose.material:material-icons-extended:1.7.8")
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.graphics:graphics-shapes:1.0.1")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.annotation:annotation:1.9.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
}

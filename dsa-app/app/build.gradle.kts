import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// Every cloud build gets a higher version number so the APK installs as an update.
val buildNumber: Int = System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull() ?: 1
val keyFile = file("algodojo-release.jks")

android {
    namespace = "com.algodojo.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.algodojo.app"
        minSdk = 26
        targetSdk = 35
        versionCode = buildNumber
        versionName = "1.0.$buildNumber"
    }

    signingConfigs {
        create("release") {
            storeFile = keyFile
            storePassword = System.getenv("KS_PASS") ?: "algodojo123"
            keyAlias = "algodojo"
            keyPassword = System.getenv("KS_PASS") ?: "algodojo123"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            // Without the CI key (local builds) fall back to the debug key.
            signingConfig = if (keyFile.exists()) signingConfigs.getByName("release")
                            else signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    lint {
        checkReleaseBuilds = false
        abortOnError = false
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("androidx.activity:activity-ktx:1.9.3")
    implementation("androidx.webkit:webkit:1.12.1")
}

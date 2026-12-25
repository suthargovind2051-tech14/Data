plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
    id("com.google.devtools.ksp")
}

// Set by the build machine. Nothing secret is ever compiled into the app.
fun setting(name: String, fallback: String = ""): String =
    (findProperty(name) as String?) ?: System.getenv(name) ?: fallback

val build = setting("CRICFY_BUILD", "1").toInt()
val keystore = setting("CRICFY_KEYSTORE")

android {
    namespace = "app.cricfy"
    compileSdk { version = release(37) { minorApiLevel = 2 } }

    defaultConfig {
        applicationId = "app.cricfy"
        minSdk = 26
        targetSdk = 37
        versionCode = build
        versionName = "1.0.$build"
        // The public address of the server. Leave it empty and the app asks for it on first start.
        buildConfigField("String", "SERVER_URL", "\"${setting("CRICFY_SERVER_URL")}\"")
        // Test builds may talk to a server on the same computer, without HTTPS.
        buildConfigField("boolean", "LOCAL_SERVER", "false")
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        if (keystore.isNotEmpty()) create("release") {
            storeFile = file(keystore)
            storePassword = setting("CRICFY_KEYSTORE_PASSWORD")
            keyAlias = setting("CRICFY_KEY_ALIAS", "cricfy")
            keyPassword = setting("CRICFY_KEYSTORE_PASSWORD")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            if (keystore.isNotEmpty()) signingConfig = signingConfigs.getByName("release")
            ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a") }
        }
        debug { applicationIdSuffix = ".debug"; buildConfigField("boolean", "LOCAL_SERVER", "true") }
        // The release build, as it is, for the automatic run on an emulator. Never shared.
        create("smoke") {
            initWith(getByName("release"))
            ndk { abiFilters.clear(); abiFilters += "x86_64" }
            signingConfig = signingConfigs.getByName("debug")
            buildConfigField("boolean", "LOCAL_SERVER", "true")
            matchingFallbacks += "release"
        }
    }

    sourceSets.getByName("smoke").res.srcDir("src/debug/res")

    buildFeatures {
        compose = true
        buildConfig = true
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            all {
                it.maxHeapSize = "2500m"
                it.systemProperty("robolectric.pixelCopyRenderMode", "hardware")
                // Where the test server is, and where pictures of the screens go. Without a server only the rules are tested.
                for (k in listOf("CRICFY_TEST_SERVER", "CRICFY_TEST_DATA", "CRICFY_SHOTS")) System.getenv(k)?.let { v -> it.systemProperty(k, v) }
                System.getenv("ROBOLECTRIC_REPO")?.let { v -> it.systemProperty("robolectric.dependency.repo.url", v); it.systemProperty("robolectric.dependency.repo.id", "mirror") }
                it.maxParallelForks = (System.getenv("CRICFY_TEST_FORKS") ?: "1").toInt()
            }
        }
    }
    packaging { resources.excludes += setOf("META-INF/{AL2.0,LGPL2.1}") }
    lint {
        abortOnError = true
        checkReleaseBuilds = false
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2026.12.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.animation:animation")
    implementation("androidx.compose.material3:material3")

    implementation("androidx.core:core-ktx:1.20.0")
    implementation("androidx.core:core-splashscreen:1.2.0")
    implementation("androidx.activity:activity-compose:1.13.1")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.11.1")
    implementation("androidx.navigation:navigation-compose:2.10.2")
    implementation("androidx.room:room-ktx:2.8.5")
    ksp("androidx.room:room-compiler:2.8.5")
    implementation("androidx.datastore:datastore-preferences:1.3.0")
    implementation("androidx.work:work-runtime-ktx:2.12.0")
    implementation("androidx.exifinterface:exifinterface:1.4.2")

    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.13.0")
    implementation("com.squareup.retrofit2:retrofit:3.0.0")
    implementation("com.squareup.retrofit2:converter-kotlinx-serialization:3.0.0")
    implementation("com.squareup.okhttp3:okhttp:5.5.1")
    implementation("com.google.firebase:firebase-messaging:26.0.3")
    implementation("com.google.zxing:core:3.6.0")
    implementation("io.coil-kt.coil3:coil-compose:3.7.0")
    implementation("io.coil-kt.coil3:coil-network-okhttp:3.7.0")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.18.1")
    testImplementation("androidx.test:core-ktx:1.7.0")
    testImplementation("androidx.test.ext:junit:1.3.0")
    testImplementation(platform("androidx.compose:compose-bom:2026.12.00"))
    testImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}

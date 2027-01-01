import java.util.Properties
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

/** The watch app counts its own versions (WEAR_BUILD). */
val wearBuild = (System.getenv("WEAR_BUILD") ?: "1").toIntOrNull() ?: 1
val secrets = Properties().apply { rootProject.file("secrets.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) } }
fun secret(name: String): String? = System.getenv(name) ?: secrets.getProperty(name)
val signingFile = rootProject.file(secret("SIGNING_KEY_FILE") ?: "keystore/keval.jks")

android {
    namespace = "com.keval.vids.wear"
    compileSdk = 35

    defaultConfig {
        // The phone app's package, on purpose: Google's link between watch and phone only joins two
        // apps with the same package and the same signing key.
        applicationId = "com.keval.vids"
        minSdk = 30
        targetSdk = 35
        versionCode = wearBuild
        versionName = "1.0.$wearBuild"
        resValue("string", "app_name", providers.gradleProperty("appName").get())
    }

    signingConfigs {
        create("shared") {
            storeFile = signingFile
            storePassword = secret("SIGNING_STORE_PASSWORD")
            keyAlias = secret("SIGNING_KEY_ALIAS") ?: "keval"
            keyPassword = secret("SIGNING_KEY_PASSWORD")
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "../vids/proguard-rules.pro", "proguard-rules.pro")
            signingConfig = signingConfigs.getByName(if (signingFile.exists()) "shared" else "debug")
        }
        debug { signingConfig = signingConfigs.getByName(if (signingFile.exists()) "shared" else "debug") }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
        isCoreLibraryDesugaringEnabled = true
    }
    buildFeatures { compose = true; resValues = true }
    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            all {
                it.systemProperty("robolectric.graphicsMode", "NATIVE")
                it.systemProperty("roborazzi.test.record", "true")
                it.maxHeapSize = "3g"
                System.getenv("ROBOLECTRIC_REPO")?.let { url -> it.systemProperty("robolectric.dependency.repo.url", url) }
                it.testLogging { events("passed", "failed", "skipped"); exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL }
            }
        }
    }
    lint {
        checkReleaseBuilds = false
        abortOnError = false
        disable += setOf("NullSafeMutableLiveData", "RememberInComposition", "FrequentlyChangingValue", "AutoboxingStateCreation")
    }
    packaging { resources { excludes += setOf("/META-INF/{AL2.0,LGPL2.1}", "/META-INF/INDEX.LIST", "/META-INF/DEPENDENCIES", "/META-INF/versions/9/previous-compilation-data.bin", "/META-INF/LICENSE*", "/META-INF/NOTICE*", "/META-INF/*.md") } }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
        freeCompilerArgs.addAll("-opt-in=androidx.compose.foundation.ExperimentalFoundationApi", "-opt-in=androidx.media3.common.util.UnstableApi")
    }
}

dependencies {
    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs_nio:2.1.4")
    implementation("com.keval.music:core:1.0.0")

    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.animation:animation")
    implementation("androidx.compose.material:material-icons-extended")
    // Round lists that shrink at the edges, the rim, and the swipe that goes back.
    implementation("androidx.wear.compose:compose-foundation:1.4.1")
    implementation("androidx.wear:wear:1.3.0")
    compileOnly("com.google.android.wearable:wearable:2.9.0")
    implementation("com.google.android.gms:play-services-wearable:18.2.0")
    // The tile, and the song on the watch face.
    implementation("androidx.wear.tiles:tiles:1.4.1")
    implementation("androidx.wear.protolayout:protolayout:1.2.1")
    implementation("androidx.wear.watchface:watchface-complications-data-source-ktx:1.2.1")
    implementation("androidx.concurrent:concurrent-futures:1.2.0")
    implementation("com.google.guava:guava:33.3.1-android")

    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.4")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    implementation("io.coil-kt.coil3:coil-compose:3.1.0")
    implementation("io.coil-kt.coil3:coil-network-okhttp:3.1.0")
    implementation("androidx.media3:media3-exoplayer:1.5.1")
    implementation("androidx.media3:media3-exoplayer-hls:1.5.1")
    implementation("androidx.media3:media3-session:1.5.1")

    testImplementation(composeBom)
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.14.1")
    testImplementation("androidx.test.ext:junit:1.2.1")
    testImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
    // Only to draw the tile in the tests; its resources come along only this way.
    debugImplementation("androidx.wear.tiles:tiles-renderer:1.4.1")
    testImplementation("io.github.takahirom.roborazzi:roborazzi:1.32.0")
    testImplementation("io.github.takahirom.roborazzi:roborazzi-compose:1.32.0")
}

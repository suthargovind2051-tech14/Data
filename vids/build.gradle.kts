import java.util.Properties
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

/** Vids has its own version numbers (VIDS_BUILD), separate from Vibe Music's. */
val vidsBuild = (System.getenv("VIDS_BUILD") ?: "1").toIntOrNull() ?: 1

/** Signing secrets come from the environment or from secrets.properties, which git ignores. */
val secrets = Properties().apply { rootProject.file("secrets.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) } }
fun secret(name: String): String? = System.getenv(name) ?: secrets.getProperty(name)
val signingFile = rootProject.file(secret("SIGNING_KEY_FILE") ?: "keystore/keval.jks")

android {
    namespace = "com.keval.vids"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.keval.vids"
        minSdk = 26
        targetSdk = 35
        versionCode = vidsBuild
        versionName = "1.0.$vidsBuild"
        // The app's name, in one place (gradle.properties): the launcher, the car and every screen use it.
        val appName = providers.gradleProperty("appName").get()
        resValue("string", "app_name", appName)
        buildConfigField("String", "APP_NAME", "\"$appName\"")
        // The public Google Drive folder new versions are read from (HANDOFF.md, "Publish a version").
        buildConfigField("String", "UPDATES_FOLDER", "\"${providers.gradleProperty("updatesFolder").get()}\"")
    }

    signingConfigs {
        // The same key as Vibe Music, so every new Vids APK installs as an update.
        create("shared") {
            // The key and its passwords are never in this repo. HANDOFF.md, "Signing key", says where they go.
            storeFile = signingFile
            storePassword = secret("SIGNING_STORE_PASSWORD")
            keyAlias = secret("SIGNING_KEY_ALIAS") ?: "keval"
            keyPassword = secret("SIGNING_KEY_PASSWORD")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.getByName(if (signingFile.exists()) "shared" else "debug")
        }
        debug {
            signingConfig = signingConfigs.getByName(if (signingFile.exists()) "shared" else "debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
        // NewPipeExtractor uses newer Java APIs that Android 8 to 10 lack.
        isCoreLibraryDesugaringEnabled = true
    }

    buildFeatures {
        compose = true
        resValues = true
        buildConfig = true
    }

    testOptions {
        unitTests {
            // TV and phone screen checks run on Robolectric with real drawing, saving screenshots.
            isIncludeAndroidResources = true
            all {
                it.systemProperty("robolectric.graphicsMode", "NATIVE")
                it.systemProperty("roborazzi.test.record", "true")
                it.maxHeapSize = "3g"
                it.maxParallelForks = 2
                // Optional: where Robolectric downloads Android itself from (a Maven Central mirror).
                System.getenv("ROBOLECTRIC_REPO")?.let { url -> it.systemProperty("robolectric.dependency.repo.url", url) }
                it.testLogging { events("passed", "failed", "skipped"); showStandardStreams = true }
            }
        }
    }

    lint {
        checkReleaseBuilds = false
        abortOnError = false
        // These checks crash the checker itself with this Kotlin version.
        disable += setOf("NullSafeMutableLiveData", "RememberInComposition", "FrequentlyChangingValue", "AutoboxingStateCreation")
    }

    packaging {
        resources {
            excludes += setOf(
                "/META-INF/{AL2.0,LGPL2.1}",
                "/META-INF/INDEX.LIST",
                "/META-INF/DEPENDENCIES",
                "/META-INF/versions/9/previous-compilation-data.bin",
                "/META-INF/LICENSE*",
                "/META-INF/NOTICE*",
                "/META-INF/*.md",
            )
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
        freeCompilerArgs.addAll(
            "-opt-in=androidx.compose.material3.ExperimentalMaterial3Api",
            "-opt-in=androidx.compose.foundation.ExperimentalFoundationApi",
            "-opt-in=androidx.compose.foundation.layout.ExperimentalLayoutApi",
            "-opt-in=androidx.media3.common.util.UnstableApi",
        )
    }
}

dependencies {
    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs_nio:2.1.4")

    implementation("com.keval.music:core:1.0.0")

    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.animation:animation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")

    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.4")
    implementation("androidx.lifecycle:lifecycle-process:2.9.4")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")

    implementation("io.coil-kt.coil3:coil-compose:3.1.0")
    implementation("io.coil-kt.coil3:coil-network-okhttp:3.1.0")

    // The player: separate 4K picture and sound played together, live streams, background play.
    implementation("androidx.media3:media3-exoplayer:1.5.1")
    implementation("androidx.media3:media3-exoplayer-hls:1.5.1")
    implementation("androidx.media3:media3-session:1.5.1")
    // The way to the watch app.
    implementation("com.google.android.gms:play-services-wearable:18.2.0")
    implementation("androidx.media3:media3-ui:1.5.1")

    // Screen checks (not in the app): Robolectric + Compose tests + Roborazzi screenshots.
    testImplementation(composeBom)
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.14.1")
    testImplementation("androidx.test.ext:junit:1.2.1")
    testImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
    testImplementation("io.github.takahirom.roborazzi:roborazzi:1.32.0")
    testImplementation("io.github.takahirom.roborazzi:roborazzi-compose:1.32.0")
}

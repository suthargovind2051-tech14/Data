pluginManagement {
    repositories {
        google()
        // Google's copy of Maven Central first: Maven Central itself often answers 429 on cloud machines.
        maven("https://maven-central.storage-download.googleapis.com/maven2/")
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        // Google's copy of Maven Central first: Maven Central itself often answers 429 on cloud machines.
        maven("https://maven-central.storage-download.googleapis.com/maven2/")
        mavenCentral()
        maven("https://jitpack.io") { content { includeGroup("com.github.TeamNewPipe") } }
    }
}

rootProject.name = "PlayPro"

// Duet (was Vidzy, Vidzee, Unskip and Play Pro before that): the phone, rear seat screen, Android Auto and Android TV app (package com.keval.vids).
include(":vids")
// The watch app (Wear OS): same package and signing key as the phone app, which is how the two may talk.
include(":wear")
// Pure-Kotlin YouTube engine, shared with Vibe Music. Builds and tests without the Android SDK:
//   gradle -p core test
includeBuild("core")

plugins {
    kotlin("multiplatform")
    kotlin("plugin.compose")
    kotlin("plugin.serialization")
    id("org.jetbrains.compose")
    id("com.android.kotlin.multiplatform.library")
}

kotlin {
    android {
        namespace = "com.techomato.dailyboard.shared"
        compileSdk = 37
        minSdk = 24
        androidResources { enable = true } // without this the fonts are left out of the Android build
    }
    @OptIn(org.jetbrains.kotlin.gradle.ExperimentalWasmDsl::class)
    wasmJs { browser() }
    jvm() // unit tests run here

    sourceSets {
        commonMain.dependencies {
            implementation("org.jetbrains.compose.runtime:runtime:1.12.2")
            implementation("org.jetbrains.compose.foundation:foundation:1.12.2")
            implementation("org.jetbrains.compose.ui:ui:1.12.2")
            implementation("org.jetbrains.compose.components:components-resources:1.12.2")
            api("org.jetbrains.kotlinx:kotlinx-serialization-json:1.13.0")
            api("org.jetbrains.kotlinx:kotlinx-datetime:0.8.0")
            implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.11.0")
        }
        commonTest.dependencies { implementation(kotlin("test")); implementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.11.0") }
    }
}

compose.resources { packageOfResClass = "com.techomato.dailyboard.res" }

// Settings baked into the app, read from .env (or the environment on a build machine). Public identifiers only, never secrets.
val genConfig = tasks.register("genConfig") {
    val env = rootProject.file(".env").takeIf { it.exists() }?.readLines().orEmpty()
        .filter { "=" in it && !it.startsWith("#") }
        .associate { it.substringBefore("=").trim() to it.substringAfter("=").trim().removeSurrounding("\"") }
    val values = listOf("FIREBASE_API_KEY", "GOOGLE_WEB_CLIENT_ID", "API_URL", "SITE_URL", "PRIVACY_URL")
        .associateWith { System.getenv("DAILYBOARD_$it") ?: env["DAILYBOARD_$it"] ?: "" }
    val out = layout.buildDirectory.dir("generated/config")
    inputs.property("values", values)
    outputs.dir(out)
    doLast {
        val fields = values.entries.joinToString("\n") { (k, v) ->
            "    const val $k = \"" + v.replace("\\", "\\\\").replace("\"", "\\\"").replace("$", "\\$") + "\""
        }
        out.get().file("Config.kt").asFile.writeText("package com.techomato.dailyboard.app\n\nobject Config {\n$fields\n}\n")
    }
}
kotlin.sourceSets.commonMain { kotlin.srcDir(genConfig) }

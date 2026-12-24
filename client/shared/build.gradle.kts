plugins {
    kotlin("multiplatform")
    kotlin("plugin.serialization")
    kotlin("plugin.compose")
    id("org.jetbrains.compose")
    id("com.android.kotlin.multiplatform.library")
}

kotlin {
    android {
        namespace = "ru.shpakova.marketplace.shared"
        compileSdk { version = release(37) { minorApiLevel = 1 } }
        minSdk = 26
    }
    listOf(iosArm64(), iosSimulatorArm64()).forEach { target ->
        target.binaries.framework {
            baseName = "Shared"
            isStatic = true
        }
    }

    sourceSets {
        val ktor = "3.6.3"
        commonMain.dependencies {
            implementation("org.jetbrains.compose.material3:material3:1.13.0")
            implementation("org.jetbrains.compose.material:material-icons-core:1.7.3")
            implementation("org.jetbrains.androidx.lifecycle:lifecycle-viewmodel-compose:2.10.0")
            implementation("io.ktor:ktor-client-core:$ktor")
            implementation("io.ktor:ktor-client-content-negotiation:$ktor")
            implementation("io.ktor:ktor-serialization-kotlinx-json:$ktor")
            implementation("com.squareup.okio:okio:3.16.4")
        }
        androidMain.dependencies {
            implementation("io.ktor:ktor-client-android:$ktor")
        }
        iosMain.dependencies {
            implementation("io.ktor:ktor-client-darwin:$ktor")
        }
    }
}

// Используется только адрес сервера. Пароли из .env в приложение не попадают.
val serverHost = rootProject.file("../server/.env").takeIf { it.exists() }
    ?.readLines()?.firstOrNull { it.startsWith("MARKETPLACE_HOST=") }
    ?.substringAfter('=')?.trim() ?: "localhost"

val serverConfig = tasks.register("serverConfig") {
    val dir = layout.buildDirectory.dir("generated/server")
    inputs.property("host", serverHost)
    outputs.dir(dir)
    doLast {
        require(serverHost.matches(Regex("[a-zA-Z0-9.-]+")))
        val file = dir.get().file("Server.kt").asFile
        file.parentFile.mkdirs()
        file.writeText("package ru.shpakova.marketplace\n\nconst val SERVER_HOST = \"$serverHost\"\n")
    }
}
kotlin.sourceSets.commonMain { kotlin.srcDir(serverConfig) }

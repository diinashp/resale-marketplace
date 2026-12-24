plugins {
    id("com.android.application")
    kotlin("plugin.compose")
}

android {
    namespace = "ru.shpakova.marketplace"
    compileSdk { version = release(37) { minorApiLevel = 1 } }
    defaultConfig {
        minSdk = 26
        targetSdk = 36
    }
    buildFeatures { compose = true }
}

dependencies {
    implementation(project(":shared"))
    implementation("androidx.activity:activity-compose:1.12.4")
}

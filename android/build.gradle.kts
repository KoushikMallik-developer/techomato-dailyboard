import java.util.Properties

plugins {
    id("com.android.application")
    kotlin("plugin.compose")
}

// The release signing key, from a file that is never committed. Without it a release build comes out unsigned.
val signing = rootProject.file("keystore.properties").takeIf { it.exists() }?.let { f -> Properties().apply { f.inputStream().use(::load) } }

android {
    namespace = "com.techomato.dailyboard"
    compileSdk = 37
    defaultConfig {
        applicationId = "com.techomato.dailyboard"
        minSdk = 24
        targetSdk = 37
        versionCode = 100 // must be higher than any build already shipped, the Expo ones included
        versionName = "1.0.0"
    }
    if (signing != null) {
        signingConfigs.create("release") {
            storeFile = rootProject.file(signing.getProperty("storeFile"))
            storePassword = signing.getProperty("storePassword")
            keyAlias = signing.getProperty("keyAlias")
            keyPassword = signing.getProperty("keyPassword")
        }
        buildTypes.getByName("release").signingConfig = signingConfigs.getByName("release")
    }
}

dependencies {
    implementation(project(":shared"))
    implementation("androidx.activity:activity-compose:1.13.1")
    implementation("androidx.credentials:credentials:1.6.0")
    implementation("androidx.credentials:credentials-play-services-auth:1.6.0")
    implementation("com.google.android.libraries.identity.googleid:googleid:1.2.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0")
}

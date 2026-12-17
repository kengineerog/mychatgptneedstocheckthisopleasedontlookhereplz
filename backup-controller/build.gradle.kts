plugins {
    id("com.android.application")
}

android {
    namespace = "com.tankrobot.backup"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.tankrobot.backup"
        minSdk = 23
        // Android 6.0 / API 23 target for Moto G 2nd generation.
        targetSdk = 28
        versionCode = 105
        versionName = "1.01.5"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
}

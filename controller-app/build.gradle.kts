plugins {
    id("com.android.application")
}

android {
    namespace = "com.tankrobot.controller"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.tankrobot.controller"
        minSdk = 21
        // Kept deliberately low for Android 5.0.1 / API 21 compatibility.
        targetSdk = 28
        versionCode = 106
        versionName = "1.01.6"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
}

buildscript {
    repositories {
        google()
        mavenCentral()
    }
    dependencies {
        // Pin the Kotlin compiler used by AGP built-in Kotlin support.
        // LiteRT 2.3.0 / LiteRT-LM 0.18.0 ship Kotlin 2.4.0 metadata.
        classpath("org.jetbrains.kotlin:kotlin-gradle-plugin:2.4.0")
    }
}

plugins {
    id("com.android.application") version "9.1.0" apply false
}

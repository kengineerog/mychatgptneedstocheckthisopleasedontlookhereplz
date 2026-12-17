plugins {
    id("com.android.application")
}

android {
    namespace = "com.tankrobot.brain"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.tankrobot.brain"
        minSdk = 29
        targetSdk = 35
        versionCode = 105
        versionName = "1.01.5"
        if (providers.gradleProperty("withWhisperNative").orNull == "true") {
            externalNativeBuild {
                cmake {
                    arguments += listOf("-DWHISPER_CPP_DIR=${rootProject.projectDir}/third_party/whisper.cpp")
                }
            }
        }
    }

    if (providers.gradleProperty("withWhisperNative").orNull == "true") {
        ndkVersion = "27.2.12479018"
        externalNativeBuild {
            cmake {
                path = file("src/main/cpp/CMakeLists.txt")
                version = "3.22.1"
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    // LiteRT runtime for YOLO26n; GPU is attempted with CPU fallback.
    implementation("com.google.ai.edge.litert:litert:2.3.0")
    implementation("com.google.ai.edge.litert:litert-gpu:2.3.0")
    // LiteRT-LM runtime for FunctionGemma 270M (model stored externally).
    implementation("com.google.ai.edge.litertlm:litertlm-android:0.18.0")
}

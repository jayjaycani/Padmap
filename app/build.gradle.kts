plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.padmap"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.padmap"
        minSdk = 26
        targetSdk = 35
        // Mỗi lần GitHub build tự tăng số phiên bản để Shizuku nạp lại code mới
        val run = (System.getenv("GITHUB_RUN_NUMBER") ?: "1").toInt()
        versionCode = 100 + run
        versionName = "0.$run"
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a") }
    }

    signingConfigs {
        getByName("debug") {
            storeFile = file("padmap.keystore")
            storePassword = "padmap123"
            keyAlias = "padmap"
            keyPassword = "padmap123"
        }
    }

    buildFeatures {
        aidl = true
        buildConfig = true
    }

    externalNativeBuild {
        cmake { path = file("src/main/cpp/CMakeLists.txt") }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }

    // Giải nén .so ra đĩa để Shizuku UserService load được
    packaging { jniLibs { useLegacyPackaging = true } }
}

dependencies {
    implementation("dev.rikka.shizuku:api:13.1.5")
    implementation("dev.rikka.shizuku:provider:13.1.5")
    implementation("org.lsposed.hiddenapibypass:hiddenapibypass:4.3")
}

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
        ndk {
            abiFilters += listOf("arm64-v8a", "armeabi-v7a")
            // Bản chụp màn hình trên máy ảo (workflow shots): thêm x86_64
            if (System.getenv("SHOTS") == "1") abiFilters += "x86_64"
        }
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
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
    packaging {
        jniLibs { useLegacyPackaging = true }
        // BouncyCastle mang theo vài file trùng tên
        resources { pickFirsts += setOf("META-INF/versions/9/OSGI-INF/MANIFEST.MF", "META-INF/DEPENDENCIES") }
    }
}

dependencies {
    implementation("dev.rikka.shizuku:api:13.1.5")
    implementation("dev.rikka.shizuku:provider:13.1.5")
    implementation("org.lsposed.hiddenapibypass:hiddenapibypass:4.3")
    // Tự kích hoạt qua Gỡ lỗi không dây (ghép nối + chạy lệnh adb ngay trên máy)
    implementation("com.github.MuntashirAkon:libadb-android:3.1.1")
    implementation("org.conscrypt:conscrypt-android:2.5.3")
    implementation("org.bouncycastle:bcpkix-jdk15to18:1.81")
    // Đọc chữ trên màn game cho Đá AI (chạy trong máy, không cần mạng)
    implementation("com.google.mlkit:text-recognition:16.0.1")
    // Chụp màn hình tự động để soi giao diện (không vào APK)
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test:core:1.6.1")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
}

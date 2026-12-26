plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// ----- Hai app từ một bộ mã -----
//  khach: PadMap khách dùng (vn.padmap.app), ký bằng khóa riêng, CI chỉ có khi đã mở gói khóa (xem khoa/README.md)
//  thu:   PadMap Test để chủ app thử trước (vn.padmap.test), ký bằng khóa thử có sẵn trong kho
val moKhoa = rootProject.file("khoa/mo")
val khoaKhach = File(moKhoa, "padmap-khach.keystore")
val matKhau = File(moKhoa, "mat-khau.txt").takeIf { it.exists() }?.readText()?.trim() ?: ""
fun tep(name: String) = rootProject.file(name).takeIf { it.exists() }?.readText()?.trim() ?: ""
/** Địa chỉ máy chủ (nhiều địa chỉ thì cách nhau bằng dấu phẩy). Trống = app chạy không cần máy chủ, mọi thứ miễn phí. */
val mayChu = System.getenv("PADMAP_MAY_CHU") ?: tep("khoa/may-chu.txt")
/** Khóa công khai để kiểm tra vé do máy chủ ký. */
val khoaVe = System.getenv("PADMAP_KHOA_VE") ?: tep("khoa/ve-cong-khai.txt")

android {
    namespace = "com.padmap"
    compileSdk = 35

    defaultConfig {
        minSdk = 26
        targetSdk = 35
        // Mỗi lần GitHub build tự tăng số phiên bản để phần chạy nền nạp lại mã mới
        val run = (System.getenv("PADMAP_SO") ?: System.getenv("GITHUB_RUN_NUMBER") ?: "1").toInt()
        versionCode = 100 + run
        versionName = "0.$run"
        ndk {
            abiFilters += listOf("arm64-v8a", "armeabi-v7a")
            // Bản chạy trên máy ảo (workflow shots): thêm x86_64
            if (System.getenv("SHOTS") == "1") abiFilters += "x86_64"
        }
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        buildConfigField("String", "MAY_CHU", "\"$mayChu\"")
        buildConfigField("String", "KHOA_VE", "\"$khoaVe\"")
        // Chỉ cho phép http khi chạy thử với máy chủ tại chỗ
        manifestPlaceholders["http"] = mayChu.startsWith("http://").toString()
    }

    signingConfigs {
        getByName("debug") {
            storeFile = file("padmap.keystore")
            storePassword = "padmap123"
            keyAlias = "padmap"
            keyPassword = "padmap123"
        }
        if (khoaKhach.exists()) create("khach") {
            storeFile = khoaKhach
            storePassword = matKhau
            keyAlias = "padmap"
            keyPassword = matKhau
        }
    }

    flavorDimensions += "kenh"
    productFlavors {
        create("khach") {
            dimension = "kenh"
            // PADMAP_ID_KHACH=com.padmap: bản chính thức khi chưa mở bán, cài đè lên app khách đang có nên dùng khóa cũ
            val cu = System.getenv("PADMAP_ID_KHACH")
            applicationId = cu ?: "vn.padmap.app"
            manifestPlaceholders["ten"] = "PadMap"
            buildConfigField("String", "KENH", "\"main\"")
            signingConfig = if (cu != null) signingConfigs.getByName("debug") else signingConfigs.findByName("khach")
        }
        create("thu") {
            dimension = "kenh"
            // PADMAP_ID_THU chỉ dùng trong bài thử, để dựng một app giả làm PadMap bản cũ
            applicationId = System.getenv("PADMAP_ID_THU") ?: "vn.padmap.test"
            manifestPlaceholders["ten"] = "PadMap Test"
            buildConfigField("String", "KENH", "\"test\"")
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    buildTypes {
        release {
            // Gọn hơn, chạy nhanh hơn và khó đọc mã hơn
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }
    // KIEM=release: chạy bài thử trên đúng bản đã rút gọn (bài SmokeTest)
    testBuildType = if (System.getenv("KIEM") == "release") "release" else "debug"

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

    lint { checkReleaseBuilds = false }

    // Giải nén .so ra đĩa để phần chạy nền nạp được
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
    // Vẽ mã QR chuyển khoản
    implementation("com.google.zxing:core:3.5.3")
    // Chụp màn hình tự động để soi giao diện (không vào APK)
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test:core:1.6.1")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
}

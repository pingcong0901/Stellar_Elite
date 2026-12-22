plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose.compiler)
}

val stellarBuild = rootProject.extra["stellarBuild"] as Int

android {
    namespace = "com.transitpulse.passenger"
    compileSdk = libs.versions.android.compileSdk.get().toInt()
    compileSdkMinor = libs.versions.android.compileSdkMinor.get().toInt()

    defaultConfig {
        applicationId = "com.transitpulse.passenger"
        minSdk = libs.versions.android.minSdk.get().toInt()
        targetSdk = libs.versions.android.targetSdk.get().toInt()
        // 只打包手机用的 ARM 原生库（腾讯云 TRTC 的 x86 库只用于模拟器，去掉可减小约一半体积）
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a") }
        versionCode = stellarBuild
        versionName = "0.1.$stellarBuild"
        manifestPlaceholders["appLabel"] = "途脉"
        // 乘客端暂不推送
        manifestPlaceholders["firebaseAppId"] = ""
        manifestPlaceholders["firebaseApiKey"] = ""
        manifestPlaceholders["firebaseProjectId"] = ""
        manifestPlaceholders["firebaseSenderId"] = ""
        // App 内更新检查用：在下载站 version.json 中对应的键
        buildConfigField("String", "UPDATE_KEY", "\"passenger\"")
    }

    signingConfigs {
        // 固定的测试签名（见 distribution/signing/README.md），保证测试版可以覆盖安装
        create("beta") {
            storeFile = rootProject.file("distribution/signing/beta.keystore")
            storePassword = "stellar-beta"
            keyAlias = "stellar-beta"
            keyPassword = "stellar-beta"
        }
    }

    buildTypes {
        // 测试版：发到下载站给内部测试，包名带 .beta，可与正式版同时安装
        create("beta") {
            initWith(getByName("release"))
            applicationIdSuffix = ".beta"
            versionNameSuffix = "-beta"
            manifestPlaceholders["appLabel"] = "途脉 Beta"
            signingConfig = signingConfigs.getByName("beta")
            isMinifyEnabled = false
            matchingFallbacks += "release"
        }
        release {
            isMinifyEnabled = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // 正式签名待配置：密钥由负责人保管，打包时通过环境变量提供
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    implementation(project(":apps:passenger:app"))
    implementation(libs.androidx.activity.compose)
}

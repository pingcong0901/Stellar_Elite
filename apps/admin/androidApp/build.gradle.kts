plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose.compiler)
}

val stellarBuild = rootProject.extra["stellarBuild"] as Int

android {
    namespace = "com.transitpulse.admin"
    compileSdk = libs.versions.android.compileSdk.get().toInt()
    compileSdkMinor = libs.versions.android.compileSdkMinor.get().toInt()

    defaultConfig {
        applicationId = "com.transitpulse.admin"
        minSdk = libs.versions.android.minSdk.get().toInt()
        targetSdk = libs.versions.android.targetSdk.get().toInt()
        // 只打包手机用的 ARM 原生库（腾讯云 TRTC 的 x86 库只用于模拟器，去掉可减小约一半体积）
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a") }
        versionCode = stellarBuild
        versionName = "0.1.$stellarBuild"
        manifestPlaceholders["appLabel"] = "途脉后台"
        // 推送（Firebase Cloud Messaging）：都是公开标识（不是密钥），CI 从 GitHub 仓库变量读取；为空时不启用推送
        fun env(name: String) = System.getenv(name)?.trim().orEmpty()
        manifestPlaceholders["firebaseAppId"] = env("FIREBASE_ADMIN_APP_ID")
        manifestPlaceholders["firebaseApiKey"] = env("FIREBASE_API_KEY")
        manifestPlaceholders["firebaseProjectId"] = env("FIREBASE_PROJECT_ID")
        manifestPlaceholders["firebaseSenderId"] = env("FIREBASE_SENDER_ID")
        // Google 地图 Key（只限本 App 包名 + 签名指纹使用）：CI 从 GitHub Secret MAPS_API_KEY_ANDROID 读取，
        // 本机调试可写在 local.properties 的 maps.androidKey；为空时定位页只显示列表
        manifestPlaceholders["mapsApiKey"] = System.getenv("MAPS_API_KEY_ANDROID")?.takeIf { it.isNotBlank() }
            ?: rootProject.file("local.properties").takeIf { it.exists() }?.readLines()
                ?.firstOrNull { it.startsWith("maps.androidKey=") }?.substringAfter('=')?.trim().orEmpty()
        // App 内更新检查用：在下载站 version.json 中对应的键
        buildConfigField("String", "UPDATE_KEY", "\"admin\"")
    }

    signingConfigs {
        // 固定的测试签名（见 distribution/signing/README.md），保证测试版可以覆盖安装
        create("beta") {
            storeFile = rootProject.file("distribution/signing/beta.keystore")
            storePassword = "stellar-beta"
            keyAlias = "stellar-beta"
            keyPassword = "stellar-beta"
        }
        // 正式（Google Play 上传）签名：密钥只放 GitHub Secrets，打包时由 release.yml 解码到临时文件并通过环境变量传入；
        // 没有提供时正式版不签名（只打测试版）
        System.getenv("UPLOAD_KEYSTORE_FILE")?.takeIf { it.isNotBlank() && file(it).exists() }?.let { path ->
            create("upload") {
                storeFile = file(path)
                storePassword = System.getenv("UPLOAD_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("UPLOAD_KEY_ALIAS")
                keyPassword = System.getenv("UPLOAD_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        // 测试版：发到下载站给内部测试，包名带 .beta，可与正式版同时安装
        create("beta") {
            initWith(getByName("release"))
            applicationIdSuffix = ".beta"
            versionNameSuffix = "-beta"
            manifestPlaceholders["appLabel"] = "途脉后台 Beta"
            signingConfig = signingConfigs.getByName("beta")
            buildConfigField("String", "UPDATE_KEY", "\"admin\"")
            isMinifyEnabled = false
            matchingFallbacks += "release"
        }
        release {
            // 与测试版一致不做混淆（测试版已在真机验证）；以后要开启 R8 需先在真机完整测一遍
            isMinifyEnabled = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfigs.findByName("upload")?.let { signingConfig = it }
            // Google Play 版只能由商店更新：不检查下载站新版本（UPDATE_KEY 为空即不提示）
            buildConfigField("String", "UPDATE_KEY", "\"\"")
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
    implementation(project(":apps:admin:app"))
    implementation(libs.androidx.activity.compose)
}

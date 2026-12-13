import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.android.kmp.library)
}

kotlin {
    android {
        namespace = "com.transitpulse.designsystem"
        compileSdk {
            version = release(libs.versions.android.compileSdk.get().toInt()) {
                minorApiLevel = libs.versions.android.compileSdkMinor.get().toInt()
            }
        }
        minSdk = libs.versions.android.minSdk.get().toInt()
        compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
        // Compose 资源（品牌 LOGO 等图片）在 Android 上需要开启资源打包
        androidResources { enable = true }
    }
    jvm {
        compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
    }
    iosArm64()
    iosSimulatorArm64()

    sourceSets {
        commonMain.dependencies {
            api(project(":shared:core"))
            api(libs.koin.compose)
            api(compose.runtime)
            api(compose.foundation)
            api(compose.material3)
            api(compose.ui)
            implementation(compose.components.resources)
            // 拍照 / 相册 / 文件选择（证件上传）
            implementation(libs.filekit.dialogs.compose)
            // 标题栏毛玻璃
            implementation(libs.haze)
            implementation(libs.haze.blur)
        }
        androidMain.dependencies {
            // 定位权限请求
            implementation(libs.androidx.activity.compose)
            // 聊天内置相机（拍照 + 小视频）
            implementation(libs.androidx.camera.camera2)
            implementation(libs.androidx.camera.lifecycle)
            implementation(libs.androidx.camera.video)
            implementation(libs.androidx.camera.view)
            // 通话音视频（腾讯云 TRTC）
            implementation(libs.tencent.trtc)
            // 推送（Firebase Cloud Messaging）
            implementation(libs.firebase.messaging)
        }
    }
}

// 图片资源放在 src/commonMain/composeResources/drawable/，由 scripts/generate-brand-assets.py 生成
compose.resources {
    packageOfResClass = "com.transitpulse.designsystem.resources"
}

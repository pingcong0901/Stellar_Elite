import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.android.kmp.library)
}

// 发布平台：Android（../androidApp）、iOS（framework，由 Xcode 工程引用）、Windows / macOS（桌面安装包）
kotlin {
    android {
        namespace = "com.transitpulse.admin.app"
        compileSdk {
            version = release(libs.versions.android.compileSdk.get().toInt()) {
                minorApiLevel = libs.versions.android.compileSdkMinor.get().toInt()
            }
        }
        minSdk = libs.versions.android.minSdk.get().toInt()
        compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
    }
    // 桌面：./gradlew :apps:admin:app:run 调试；packageMsi / packageDmg 打安装包
    jvm {
        compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
    }
    listOf(iosArm64(), iosSimulatorArm64()).forEach { target ->
        target.binaries.framework {
            baseName = "AdminApp"
            isStatic = true
        }
    }

    sourceSets {
        commonMain.dependencies {
            api(project(":shared:designsystem"))
        }
        // 通话音视频的 Swift 桥接（TrtcEngine / TrtcBridge），两端共用同一份源码
        iosMain.configure { kotlin.srcDir(rootProject.file("shared/ios-bridge/kotlin")) }
        androidMain.dependencies {
            // 定位页内嵌 Google 地图（Key 由 androidApp 的 manifest 提供）
            implementation(libs.google.maps.compose)
            implementation(libs.google.play.services.maps)
        }
        jvmMain.dependencies {
            implementation(compose.desktop.currentOs)
            implementation(libs.kotlinx.coroutines.swing)
        }
    }
}

compose.desktop {
    application {
        mainClass = "com.transitpulse.admin.MainKt"
        // .msi 只能在 Windows 上打、.dmg 只能在 macOS 上打（由 GitHub Actions 完成）；.deb 仅供 Linux 上自测
        nativeDistributions {
            targetFormats(TargetFormat.Msi, TargetFormat.Dmg, TargetFormat.Deb)
            packageName = "TransitPulseAdmin"
            packageVersion = "1.0.${rootProject.extra["stellarBuild"]}"
            // 安装包元数据只能用 ASCII：MSI 默认代码页 1252，含中文会导致 WiX light.exe 报错 LGHT0311
            description = "Transit Pulse Console"
            vendor = "Transit Pulse"
            modules("java.net.http", "java.sql", "jdk.unsupported")
            // 图标由 scripts/generate-brand-assets.py 从品牌原图生成
            val brand = rootProject.file("distribution/brand/desktop")
            linux { iconFile.set(brand.resolve("icon.png")) }
            windows {
                menuGroup = "Transit Pulse"
                shortcut = true
                dirChooser = true
                // 固定的升级码，保证新版本安装时覆盖旧版本（不可更改）
                iconFile.set(brand.resolve("icon.ico"))
                upgradeUuid = "5b3f2c1e-8a47-4d1b-9c6e-2f7a1d0e4b83"
            }
            macOS {
                iconFile.set(brand.resolve("icon.icns"))
                bundleID = "com.transitpulse.admin.desktop"
                dockName = "途脉后台"
            }
        }
    }
}

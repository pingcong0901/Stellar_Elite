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
        namespace = "com.transitpulse.passenger.app"
        compileSdk {
            version = release(libs.versions.android.compileSdk.get().toInt()) {
                minorApiLevel = libs.versions.android.compileSdkMinor.get().toInt()
            }
        }
        minSdk = libs.versions.android.minSdk.get().toInt()
        compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
    }
    // 桌面：./gradlew :apps:passenger:app:run 调试；packageMsi / packageDmg 打安装包
    jvm {
        compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
    }
    listOf(iosArm64(), iosSimulatorArm64()).forEach { target ->
        target.binaries.framework {
            baseName = "PassengerApp"
            isStatic = true
        }
    }

    sourceSets {
        commonMain.dependencies {
            api(project(":shared:designsystem"))
        }
        jvmMain.dependencies {
            implementation(compose.desktop.currentOs)
            implementation(libs.kotlinx.coroutines.swing)
        }
    }
}

compose.desktop {
    application {
        mainClass = "com.transitpulse.passenger.MainKt"
        // .msi 只能在 Windows 上打、.dmg 只能在 macOS 上打（由 GitHub Actions 完成）；.deb 仅供 Linux 上自测
        nativeDistributions {
            targetFormats(TargetFormat.Msi, TargetFormat.Dmg, TargetFormat.Deb)
            packageName = "TransitPulse"
            packageVersion = "1.0.${rootProject.extra["stellarBuild"]}"
            // 安装包元数据只能用 ASCII：MSI 默认代码页 1252，含中文会导致 WiX light.exe 报错 LGHT0311
            description = "Transit Pulse"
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
                upgradeUuid = "9d1c6e2a-4b7f-4e3a-8c51-6a0f2e9b7d14"
            }
            macOS {
                iconFile.set(brand.resolve("icon.icns"))
                bundleID = "com.transitpulse.passenger.desktop"
                dockName = "途脉"
            }
        }
    }
}

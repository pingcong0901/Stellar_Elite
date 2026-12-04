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
        namespace = "com.stellarelite.driver.app"
        compileSdk {
            version = release(libs.versions.android.compileSdk.get().toInt()) {
                minorApiLevel = libs.versions.android.compileSdkMinor.get().toInt()
            }
        }
        minSdk = libs.versions.android.minSdk.get().toInt()
        compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
    }
    // 桌面：./gradlew :apps:driver:app:run 调试；packageMsi / packageDmg 打安装包
    jvm {
        compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
    }
    listOf(iosArm64(), iosSimulatorArm64()).forEach { target ->
        target.binaries.framework {
            baseName = "DriverApp"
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
        mainClass = "com.stellarelite.driver.MainKt"
        // .msi 只能在 Windows 上打、.dmg 只能在 macOS 上打（由 GitHub Actions 完成）；.deb 仅供 Linux 上自测
        nativeDistributions {
            targetFormats(TargetFormat.Msi, TargetFormat.Dmg, TargetFormat.Deb)
            packageName = "StellarEliteDriver"
            packageVersion = "1.0.${rootProject.extra["stellarBuild"]}"
            description = "星域臻旅司机端"
            vendor = "Stellar Elite"
            modules("java.net.http", "java.sql", "jdk.unsupported")
            windows {
                menuGroup = "Stellar Elite"
                shortcut = true
                dirChooser = true
                // 固定的升级码，保证新版本安装时覆盖旧版本（不可更改）
                upgradeUuid = "3e8b5f71-2c9d-4a06-b4e8-71d5c3a9f260"
            }
            macOS {
                bundleID = "com.stellarelite.driver.desktop"
                dockName = "星域臻旅司机"
            }
        }
    }
}

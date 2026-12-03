import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.compose.multiplatform)
}

kotlin {
    // 桌面版：./gradlew :apps:admin:run
    jvm {
        compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
    }
    // Web 版：./gradlew :apps:admin:wasmJsBrowserDevelopmentRun
    @OptIn(org.jetbrains.kotlin.gradle.ExperimentalWasmDsl::class)
    wasmJs {
        browser {
            commonWebpackConfig { outputFileName = "admin.js" }
        }
        binaries.executable()
    }

    sourceSets {
        commonMain.dependencies {
            implementation(project(":shared:designsystem"))
        }
        jvmMain.dependencies {
            implementation(compose.desktop.currentOs)
            implementation(libs.kotlinx.coroutines.swing)
        }
    }
}

compose.desktop {
    application {
        mainClass = "com.stellarelite.admin.MainKt"
        // 安装包：Windows (.msi) 在 Windows 上打，macOS (.dmg) 在 Mac 上打；由 CI 的 admin-desktop 工作流完成
        nativeDistributions {
            targetFormats(TargetFormat.Msi, TargetFormat.Dmg, TargetFormat.Deb)
            packageName = "StellarEliteAdmin"
            packageVersion = "1.0.${rootProject.extra["stellarBuild"]}"
            description = "星域臻旅运营后台"
            vendor = "Stellar Elite"
            modules("java.net.http", "java.sql", "jdk.unsupported")
            windows {
                menuGroup = "Stellar Elite"
                shortcut = true
                dirChooser = true
                // 固定的升级码，保证新版本安装时覆盖旧版本
                upgradeUuid = "5b3f2c1e-8a47-4d1b-9c6e-2f7a1d0e4b83"
            }
            macOS {
                bundleID = "com.stellarelite.admin"
                dockName = "星域臻旅后台"
            }
        }
    }
}

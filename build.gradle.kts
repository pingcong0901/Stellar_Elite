plugins {
    alias(libs.plugins.kotlin.multiplatform) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.compose.compiler) apply false
    alias(libs.plugins.compose.multiplatform) apply false
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.kmp.library) apply false
}

// 构建号：每次打包自动递增，用作 Android versionCode 与后台安装包的修订号。
// 优先取 -Pstellar.build=N，否则用 git 提交数；App 内更新检查靠它判断是否有新版。
val stellarBuild: Int = providers.gradleProperty("stellar.build").orNull?.toIntOrNull()
    ?: runCatching {
        providers.exec { commandLine("git", "rev-list", "--count", "HEAD") }
            .standardOutput.asText.get().trim().toInt()
    }.getOrDefault(1)
extra["stellarBuild"] = stellarBuild

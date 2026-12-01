import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import java.util.Properties

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.android.kmp.library)
}

// ---- Supabase 配置：从根目录 local.properties（不入库）或环境变量读取，生成到 commonMain ----
val localProps = Properties().apply {
    val f = rootProject.file("local.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
fun configValue(key: String): String =
    localProps.getProperty(key) ?: System.getenv(key.uppercase().replace('.', '_')) ?: ""

val supabaseUrl = configValue("supabase.url")
val supabaseAnonKey = configValue("supabase.anonKey")

val generateBuildConfig by tasks.registering {
    val outDir = layout.buildDirectory.dir("generated/buildConfig/commonMain/kotlin")
    // 拷成局部变量，避免 doLast 捕获脚本对象（配置缓存不支持）
    val url = supabaseUrl
    val anonKey = supabaseAnonKey
    inputs.property("supabaseUrl", url)
    inputs.property("supabaseAnonKey", anonKey)
    outputs.dir(outDir)
    doLast {
        val file = outDir.get().file("com/stellarelite/core/config/BuildConfig.kt").asFile
        file.parentFile.mkdirs()
        file.writeText(
            """
            |// 自动生成，请勿手改。值来自 local.properties 的 supabase.url / supabase.anonKey。
            |package com.stellarelite.core.config
            |
            |internal object BuildConfig {
            |    const val SUPABASE_URL: String = "$url"
            |    const val SUPABASE_ANON_KEY: String = "$anonKey"
            |}
            |""".trimMargin(),
        )
    }
}

kotlin {
    android {
        namespace = "com.stellarelite.core"
        compileSdk {
            version = release(libs.versions.android.compileSdk.get().toInt()) {
                minorApiLevel = libs.versions.android.compileSdkMinor.get().toInt()
            }
        }
        minSdk = libs.versions.android.minSdk.get().toInt()
        compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
    }
    jvm {
        compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
    }
    iosArm64()
    iosSimulatorArm64()
    @OptIn(org.jetbrains.kotlin.gradle.ExperimentalWasmDsl::class)
    wasmJs { browser() }

    sourceSets {
        commonMain {
            kotlin.srcDir(generateBuildConfig)
            dependencies {
                api(libs.kotlinx.coroutines.core)
                api(libs.kotlinx.serialization.json)
                api(libs.kotlinx.datetime)
                api(project.dependencies.platform(libs.supabase.bom))
                api(libs.supabase.auth)
                api(libs.supabase.postgrest)
                api(libs.supabase.realtime)
                api(libs.supabase.storage)
                api(libs.koin.core)
            }
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
            implementation(libs.kotlinx.coroutines.test)
        }
        androidMain.dependencies { implementation(libs.ktor.client.okhttp) }
        jvmMain.dependencies { implementation(libs.ktor.client.okhttp) }
        iosMain.dependencies { implementation(libs.ktor.client.darwin) }
        wasmJsMain.dependencies { implementation(libs.ktor.client.js) }
    }
}

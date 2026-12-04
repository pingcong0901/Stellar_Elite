rootProject.name = "TransitPulse"

enableFeaturePreview("TYPESAFE_PROJECT_ACCESSORS")

pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
    }
}

// 共享模块（三端共用）
include(":shared:core")                  // 领域模型、订单状态机、Supabase 仓库层、登录态（无 UI）
include(":shared:designsystem")          // 品牌主题、通用 Compose 组件（含订单卡片等业务组件）

// 客户端（乘客）
include(":apps:passenger:app")           // Compose Multiplatform 界面：Android / iOS / Windows / macOS
include(":apps:passenger:androidApp")    // Android 应用外壳（AGP 9 要求与 KMP 模块分离）

// 司机端
include(":apps:driver:app")
include(":apps:driver:androidApp")

// 后台端
include(":apps:admin:app")
include(":apps:admin:androidApp")

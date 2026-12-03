# 星域臻旅 Stellar Elite

高端专车出行平台，包含三端：

| 端 | 模块 | 平台 |
|---|---|---|
| 客户端（乘客） | `apps/passenger` | Android、iOS |
| 司机端 | `apps/driver` | Android、iOS |
| 后台端（运营管理） | `apps/admin` | Web（Kotlin/Wasm）、桌面（JVM） |

技术栈：**Kotlin Multiplatform + Compose Multiplatform**，后端为 **Supabase**（Postgres + Auth + Realtime + Storage），通过 [supabase-kt](https://github.com/supabase-community/supabase-kt) 直连。

架构、数据模型、订单状态机和权限设计见 [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md)。

## 环境要求

- JDK 17+（推荐 21，Android Studio 自带的 JBR 即可）
- Android Studio（最新稳定版）+ Android SDK Platform **37.2**
- Xcode（仅 iOS，需要 macOS）
- 一个 Supabase 项目

## 快速开始

### 1. 初始化数据库

在 Supabase 控制台 SQL Editor 中执行 `supabase/migrations/` 下的迁移文件，或使用 Supabase CLI：

```bash
supabase link --project-ref <你的项目 ref>
supabase db push
```

### 2. 配置本地密钥

```bash
cp local.properties.example local.properties
# 填写 sdk.dir、supabase.url、supabase.anonKey
```

### 3. 创建第一个管理员

管理员不能自助注册。先用任意端注册一个账号，然后在 Supabase SQL Editor 中执行：

```sql
update public.profiles set role = 'admin'
where id = (select id from auth.users where email = '你的邮箱');
```

### 4. 运行

```bash
# 乘客端 / 司机端：Android
./gradlew :apps:passenger:androidApp:installDebug
./gradlew :apps:driver:androidApp:installDebug

# 乘客端 / 司机端：桌面预览（开发调试界面用）
./gradlew :apps:passenger:app:run
./gradlew :apps:driver:app:run

# 后台端
./gradlew :apps:admin:wasmJsBrowserDevelopmentRun   # 浏览器
./gradlew :apps:admin:run                           # 桌面
```

iOS：在 Xcode 中新建 iOS App 工程（放在 `apps/passenger/iosApp`、`apps/driver/iosApp`），添加 Run Script 构建阶段调用
`./gradlew :apps:passenger:app:embedAndSignAppleFrameworkForXcode`，然后在 SwiftUI 中通过 `UIViewControllerRepresentable` 调用 `MainViewControllerKt.MainViewController()`。

## 测试

```bash
# Kotlin 单元测试（订单状态机等）
./gradlew :shared:core:jvmTest

# 数据库：迁移 + 订单全流程 + 权限测试（任意空的 Postgres 16）
psql -v ON_ERROR_STOP=1 \
  -f supabase/tests/supabase_stub.sql \
  -f supabase/migrations/20261201000000_init_schema.sql \
  -f supabase/tests/order_flow_test.sql

# 连真实 Supabase 的端到端联调（会注册临时的 qa.*@stellarelite.test 测试账号，需要一个管理员账号）
STELLAR_LIVE_TEST=1 STELLAR_ADMIN_EMAIL=你的管理员邮箱 STELLAR_ADMIN_PASSWORD=密码 \
  ./gradlew :shared:core:jvmTest --tests '*LiveFlowTest*'
```

联调测试跑完后可在 SQL Editor 中清理测试数据：

```sql
delete from public.orders where passenger_id in (select id from auth.users where email like 'qa.%@stellarelite.test');
delete from auth.users where email like 'qa.%@stellarelite.test';
```

CI（`.github/workflows/ci.yml`）会在每次推送时跑数据库测试、三端编译和 iOS 框架编译（不跑联调测试）。

# 途脉 Transit Pulse

高端专车出行平台，包含三端：

| 端 | 模块 | 平台 |
|---|---|---|
| 客户端（乘客） | `apps/passenger` | iOS、Android、Windows、macOS |
| 司机端 | `apps/driver` | iOS、Android、Windows、macOS |
| 后台端（运营管理） | `apps/admin` | iOS、Android、Windows、macOS |

三端都是原生 App，不做网页版。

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

./gradlew :apps:admin:androidApp:installDebug

# 桌面版（Windows / macOS / Linux 上直接运行调试）
./gradlew :apps:passenger:app:run
./gradlew :apps:driver:app:run
./gradlew :apps:admin:app:run

# 桌面安装包：.msi 需在 Windows 上、.dmg 需在 macOS 上执行（GitHub Actions 自动完成）
./gradlew :apps:passenger:app:packageMsi   # 或 packageDmg
```

iOS：工程在 `apps/<端>/iosApp`（XcodeGen 定义，`xcodegen generate --spec apps/<端>/iosApp/project.yml` 生成后用 Xcode 打开）。
推送后由 `.github/workflows/ios.yml` 自动上传 TestFlight，一次性配置见 `distribution/ios/README.md`。

## 测试

```bash
# Kotlin 单元测试（订单状态机等）
./gradlew :shared:core:jvmTest

# 数据库：迁移 + 订单全流程 + 权限测试（任意空的 Postgres 16）
psql -v ON_ERROR_STOP=1 \
  -f supabase/tests/supabase_stub.sql \
  -f supabase/migrations/20261201000000_init_schema.sql \
  -f supabase/migrations/20261203000000_cities_currency_i18n.sql \
  -f supabase/migrations/20261205000000_multi_company.sql \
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

## 下载站与发布

`www.app.stellarelite-xingyuzhenlv.com`：根路径跳转到 `/client/`，另有 `/driver/`、`/admin/` 三个下载页（源文件在 `distribution/download-site/`），
每页提供 iPhone / Android / Windows / macOS 四个平台，访问者当前设备的平台排第一。

推送到开发分支后，GitHub Actions（`.github/workflows/release.yml`）自动打包三端的 APK、.msi、.dmg，
生成下载站并强制推送到 `downloads` 分支（只保留最新一版）；服务器每分钟同步一次，App 启动时弹窗提示更新。
需要先在仓库 Settings → Secrets and variables → Actions → Variables 设置 `SUPABASE_URL`、`SUPABASE_ANONKEY`。
服务器配置见 [distribution/README-DEPLOY.md](distribution/README-DEPLOY.md)。

本地预览下载站（只含 Android 安装包）：

```bash
scripts/build-download-site.sh    # 生成 build/download-site/
```

# 途脉 Transit Pulse

旅游运输·车队数字化 SaaS 管理工具（A Digital SaaS Management Tool for Fleet & Transport）：
订单台账、企业自主调度、司机人事、车辆车队、行程台账、营运报表。途脉只提供软件，不提供客运服务、不参与派单履约、不代收车费。

| 端 | 模块 | 平台 | 第一阶段 |
|---|---|---|---|
| 后台端（运输公司 / 平台） | `apps/admin` | iOS、Android、Windows、macOS | 发布：公司自助入驻、台账、派车、车队、人事、报表 |
| 司机端 | `apps/driver` | iOS、Android、Windows、macOS | 发布：查看指派任务、推进行程、填写行程记录 |
| 客户端（乘客） | `apps/passenger` | iOS、Android、Windows、macOS | 暂不发布（代码保留） |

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
  -f supabase/tests/order_flow_test.sql \
  -f supabase/migrations/20261206000000_fleet_saas.sql \
  -f supabase/tests/fleet_saas_test.sql \
  -f supabase/migrations/20261207000000_compliance.sql \
  -f supabase/migrations/20261207000100_legal_documents_v1.sql \
  -f supabase/tests/compliance_test.sql \
  -f supabase/migrations/20261208000000_legal_i18n_theme.sql \
  -f supabase/tests/legal_i18n_test.sql \
  -f supabase/migrations/20261209000000_company_roles.sql \
  -f supabase/tests/company_roles_test.sql \
  -f supabase/migrations/20261210000000_verification.sql \
  -f supabase/tests/verification_test.sql \
  -f supabase/migrations/20261211000000_plans_messages_location.sql \
  -f supabase/tests/plans_messages_location_test.sql \
  -f supabase/migrations/20261212000000_addon_scope.sql \
  -f supabase/tests/addon_scope_test.sql \
  -f supabase/migrations/20261213000000_schedule_expenses.sql \
  -f supabase/tests/schedule_expenses_test.sql \
  -f supabase/migrations/20261214000000_advanced_modules.sql \
  -f supabase/tests/advanced_modules_test.sql \
  -f supabase/migrations/20261215000000_chat.sql \
  -f supabase/tests/chat_test.sql \
  -f supabase/migrations/20261216000000_chat_open.sql \
  -f supabase/tests/chat_open_test.sql \
  -f supabase/migrations/20261217000000_pdpa_compliance.sql \
  -f supabase/migrations/20261217000100_legal_pdpa_v1_1.sql \
  -f supabase/tests/pdpa_compliance_test.sql \
  -f supabase/migrations/20261218000000_legal_v1_2.sql \
  -f supabase/tests/legal_v1_2_test.sql \
  -f supabase/migrations/20261219000000_push_notifications.sql \
  -f supabase/tests/push_notifications_test.sql \
  -f supabase/migrations/20261219000100_legal_v1_3.sql \
  -f supabase/tests/legal_v1_3_test.sql \
  -f supabase/migrations/20261220000000_custom_user_code.sql \
  -f supabase/tests/custom_user_code_test.sql \
  -f supabase/migrations/20261221000000_profile_details_trip_progress.sql \
  -f supabase/tests/profile_trip_progress_test.sql \
  -f supabase/migrations/20261222000000_sync_single_device.sql \
  -f supabase/tests/sync_single_device_test.sql \
  -f supabase/migrations/20261222000100_legal_v1_4.sql \
  -f supabase/tests/legal_v1_4_test.sql \
  -f supabase/migrations/20261223000000_document_authenticity.sql \
  -f supabase/tests/document_authenticity_test.sql \
  -f supabase/migrations/20261224000000_driver_vehicle_profiles.sql \
  -f supabase/tests/driver_vehicle_profiles_test.sql \
  -f supabase/migrations/20261224000100_legal_v1_5.sql \
  -f supabase/tests/legal_v1_5_test.sql \
  -f supabase/migrations/20261225000000_order_customer_contacts.sql \
  -f supabase/tests/order_customer_contacts_test.sql \
  -f supabase/migrations/20261226000000_fk_indexes.sql \
  -f supabase/tests/fk_indexes_test.sql

# 连真实 Supabase 的端到端联调（会注册临时的 qa.*@stellarelite.test 公司与司机，需要一个平台管理员账号；跑完自动删除测试公司）
STELLAR_LIVE_TEST=1 STELLAR_ADMIN_EMAIL=你的管理员邮箱 STELLAR_ADMIN_PASSWORD=密码 \
  ./gradlew :shared:core:jvmTest --tests '*LiveFlowTest*'
```

联调测试跑完后可在 SQL Editor 中清理测试数据：

```sql
delete from public.companies where applicant_id in (select id from auth.users where email like 'qa.%@stellarelite.test');
delete from auth.users where email like 'qa.%@stellarelite.test';
```

CI（`.github/workflows/ci.yml`）会在每次推送时跑数据库测试、三端编译和 iOS 框架编译（不跑联调测试）。

## 下载站与发布

`www.app.stellarelite-xingyuzhenlv.com`：根路径跳转到后台端 `/admin/`，另有 `/driver/` 下载页（`/client/` 第一阶段显示“即将提供”；源文件在 `distribution/download-site/`），
每页提供 iPhone / Android / Windows / macOS 四个平台，访问者当前设备的平台排第一。

推送到开发分支后，GitHub Actions（`.github/workflows/release.yml`）自动打包司机端与后台端的 APK、.msi、.dmg（需要客户端时在 release.yml / ios.yml 加回 passenger，并设 `RELEASE_APPS`），
生成下载站并强制推送到 `downloads` 分支（只保留最新一版）；服务器每分钟同步一次，App 启动时弹窗提示更新。
需要先在仓库 Settings → Secrets and variables → Actions → Variables 设置 `SUPABASE_URL`、`SUPABASE_ANONKEY`。
服务器配置见 [distribution/README-DEPLOY.md](distribution/README-DEPLOY.md)。

本地预览下载站（只含 Android 安装包）：

```bash
scripts/build-download-site.sh    # 生成 build/download-site/
```

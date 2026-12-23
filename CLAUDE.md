# 途脉 Transit Pulse 开发约定

旅游运输·车队数字化 SaaS（订单台账、自主调度、司机人事、车辆车队、行程台账、营运报表）：途脉只提供软件并按月 / 年收服务费，不提供客运、不派单、不代收车费；运输公司在后台端自助入驻、平台审核后试用。第一阶段只发布司机端与后台端（客户端暂不发布）；每端都发布 iOS / Android / Windows / macOS 原生 App（不做网页版），Kotlin Multiplatform + Compose Multiplatform，后端 Supabase。架构详见 `docs/ARCHITECTURE.md`。

## 规则

- 与用户交流、代码注释、界面文案使用中文。
- 业务规则放 `shared/core`，通用 UI 放 `shared/designsystem`，各端界面放 `apps/*`。
- 多公司隔离（订单、司机、价格按 `company_id`）全部靠 RLS / RPC；平台管理员 = `role = 'admin'` 且 `company_id` 为空。
- 客户端只用 anon key；任何权限都由 RLS / RPC 保证，不要在客户端做“安全检查”来代替数据库约束。
- 角色：后台端 = 企业老板（`company_role = 'owner'`，入驻申请人，全部权限）与管理者（`'manager'`，凭老板生成的一次性邀请码注册，除订阅、员工管理外全部功能）；司机端 = 司机。老板专属操作必须在数据库里用 `is_company_owner()` 限制。
- 派车只能由公司在后台通过 `assign_booking()` 完成，司机端没有抢单池；平台管理员对订单只读。
- 修改订单状态机时同时改 `OrderStatus.kt` 与迁移中的 `order_transition_allowed()`，并更新两边的测试。
- 数据库变更一律新增迁移文件（`supabase/migrations/<时间戳>_<描述>.sql`），不要修改已发布的迁移。
- 平台政策与协议全文在 `legal_documents` 表（中 / 英 / 马来三语：`body_zh` / `body_en` / `body_ms`，App 按系统语言显示）；改文字时新增迁移同时更新三种语言并升级 `version`，需同意的文件改版后用户会被要求重新同意。官网源码在 `official-site/`，政策中心由 `tools/official-site/gen_policies.py` 从同一张表生成（编号 1–21、网址不变），推送后 `.github/workflows/official-site.yml` 自动部署到服务器，不要在官网手写政策文字；正文只用 App 支持的简单 Markdown（`###` 标题、`-` / `1.` 列表、`**粗体**`，不支持表格）。
- 界面语言与主题默认跟随系统（登录 / 注册页没有语言切换）；用户可在设置里手动选择语言、浅色 / 深色主题（存在 `profiles.preferred_language` / `preferred_theme`，为空即跟随系统）。
- 客户端（乘客端）只能以“企业专属入口”（`companies.customer_channel = 'invite_only'`，平台开通）方式开放：不得做公开的企业列表、推荐或撮合，以免被认定为需要牌照的中介平台。
- 认证：老板的企业资料（含 K_BIS_INFO）、所有人的 KYC、车辆认证由数据库函数自动检测（`company_profile_issues` / `kyc_issues` / `vehicle_issues`），证件存私有 bucket `verification`；KYC 证件由 `ocr-document` 在服务器端核对真伪（`record_document_check`，只有 service_role 能写；`kyc_issues` 检查未核对 / 非真实 / 号码不一致）；过期或未通过即冻结（`company_verification_ok`、`actor_frozen()`、`assign_booking` 校验）。证件识别与地图搜索走 Edge Functions（`supabase/functions`，密钥 `GOOGLE_CLOUD_API_KEY` 只放在 Supabase Secrets）。
- 套餐：`companies.tier`（starter / business / professional / enterprise）+ 增购配额 + 加购模块（`addons`）；配额与模块由数据库强制（`company_limits`、`company_has_feature`、配额触发器），价格、功能表与可加购范围在迁移 `tier_quota` / `tier_features` / `tier_addon_options` 与 `Plans.kt` 两处同步修改；付款线下，平台用 `apply_subscription()` 开通。
- 站内讯息由触发器写入 `notifications`（客户端只读，讯息页右上角铃铛查看）；聊天面向全平台用户（含将来的客户端）：本公司同事直接列出，其他人只能凭用户号（`profiles.user_code`）或手机号精确查找（`find_chat_user`，每天 30 次，可关闭手机号查找），不得做可浏览的用户 / 企业目录；每位用户置顶“途脉官方客服”会话（`support_chat`，平台管理员回复）；拉黑 `chat_blocks`、举报 `chat_reports`（平台处理）；平台管理员只能看客服会话与举报快照，看不到用户之间的聊天。表：`conversations` / `conversation_members` / `chat_messages`（回执靠成员的 `last_delivered_at` / `last_read_at`），附件在私有 bucket `chat`（50MB），通话信令在 `calls`，音视频走腾讯云 TRTC（Edge Function `trtc-usersig` 签发凭证，密钥 `TRTC_SDK_APP_ID` / `TRTC_SECRET_KEY` 只放 Supabase Secrets；iOS 的 Swift 实现在 `shared/ios-bridge`，两端共用）；司机位置只在上班时通过 `report_location()` 上报，下班清除，平台管理员不看司机位置。推送通知：设备令牌在 `push_devices`（`register_push_device`），`notifications` / `chat_messages` / `calls` 的触发器经 pg_net 调用 Edge Function `push-dispatch`（`x-push-secret` 与 `push_config` 比对，密钥 `FCM_SERVICE_ACCOUNT` / `APNS_*` 只放 Supabase Secrets），推送文字不得包含聊天正文。
- **同步与单设备**：同步讯息 / 同步数据是账号设置（`profiles.sync_messages` / `sync_data`，默认关）。关闭同步讯息时服务器只中转（送达 24 小时后删除），记录存本机（`ChatLocalCache`）；开启时 3 个月压缩、6 个月软删除、9 个月永久删除（`purge_chat_lifecycle()` 每小时执行）。同步数据只管通知与个人设置，订单等营业记录照常保存 7 年。一个账号只能在一台设备登录（`claim_device()` / `is_active_session()`）。
- **马来西亚 PDPA 合规**（详见 `docs/PDPA_COMPLIANCE.md`）：新增的 `public` 函数默认不给 `anon` 执行（只有确需未登录调用的才单独 `grant ... to anon`），一律 `security definer` 时写 `set search_path`，新表一律开 RLS；新增个人资料字段或表时同步更新 `export_my_data()`（导出）、`process_account_deletion()`（注销）、`data_retention_policies`（保存期限）与 `purge_expired_data()`（到期清理）；资料当事人请求 21 天内答复（`privacy_requests`）；外泄事件登记在 `data_breach_incidents`（72 小时内通报专员，不能删除）；DPO 联系方式在 `platform_settings`（`privacy_contact()`）；新的第三方处理者或跨境存放地要同时更新隐私政策（三语）与合规文档。
- **完整功能清单 `docs/FEATURES.md`**：平台全部功能毫无遗漏记录在此（含套餐 / 加购 / 配额、数据库强制点、各端功能地图、已知限制），新增、修改、删除任何功能或调整套餐时，必须在同一次提交里同步更新，方便落地后调整订阅套餐。
- 依赖版本统一在 `gradle/libs.versions.toml` 中管理。
- iOS 工程在 `apps/*/iosApp`（XcodeGen 的 `project.yml`，`.xcodeproj` 不入库）；推送后 `.github/workflows/ios.yml` 上传 TestFlight。
- 安装包不提交到开发分支：推送后由 `.github/workflows/release.yml` 打包三端四平台并强制推送到 `downloads` 分支（只保留最新一版），服务器自动同步上线。

## 常用命令

```bash
./gradlew :shared:core:jvmTest                         # 单元测试
./gradlew :apps:passenger:androidApp:assembleDebug     # 乘客端 APK
./gradlew :apps:driver:androidApp:assembleDebug        # 司机端 APK
./gradlew :apps:admin:androidApp:assembleDebug         # 后台端 APK
./gradlew :apps:admin:app:run                          # 桌面版调试（任一端：:apps:<端>:app:run）
psql -v ON_ERROR_STOP=1 -f supabase/tests/supabase_stub.sql \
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
  -f supabase/tests/fk_indexes_test.sql   # 数据库测试（空 Postgres 16）
```

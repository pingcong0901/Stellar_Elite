# 架构说明

## 1. 模块划分

```
TransitPulse/
├── shared/
│   ├── core/            领域模型、订单状态机、Supabase 仓库层、登录态控制（无 UI，三端共用）
│   └── designsystem/    品牌主题、通用组件、三端统一的应用外壳（配置检查 → 登录 → 角色校验）
├── apps/
│   ├── passenger/
│   │   ├── app/         乘客端 Compose 界面（Android / iOS / Windows / macOS 共用）
│   │   └── androidApp/  Android 应用外壳（AGP 9 要求 application 与 KMP 模块分离）
│   ├── driver/
│   │   ├── app/
│   │   └── androidApp/
│   └── admin/
│       ├── app/         运营后台界面
│       └── androidApp/
└── supabase/
    ├── migrations/      数据库结构、RLS、业务函数
    └── tests/           在纯 Postgres 上跑的端到端测试
```

依赖方向：`apps/* → shared/designsystem → shared/core → supabase-kt`。业务规则写在 `core`，界面写在各 `app`，不要反向依赖。

三端（passenger / driver / admin）结构相同，每端都发布四个平台的原生 App，不做网页版：

| 目标平台 | 产物 | 构建位置 |
|---|---|---|
| Android | APK（测试版 `.beta`，固定测试签名） | 任意机器 |
| iOS（arm64 + 模拟器 arm64） | framework → Xcode 工程 → TestFlight / App Store | macOS |
| Windows | `.msi`（固定 upgradeUuid，可覆盖安装） | Windows |
| macOS | `.dmg` | macOS |

## 2. 业务模式：旅游运输·车队数字化 SaaS

定位：**A Digital SaaS Management Tool for Fleet & Transport**。对象是旅游巴士公司、机场接送、私人 / 跨境包车、
车队与司机管理公司、旅行社运输部门。途脉只按月 / 年收取固定的软件与维护费。

> 途脉 Transit Pulse 为纯软件技术工具。本平台不提供客运服务、不参与派单履约、不代收车费。所有运输资质、派单决策、
> 定价收款、安全责任及跨境合规，均由使用本软件的运输企业独立承担。

| 角色 | 识别方式 | 能做什么 |
|---|---|---|
| 平台管理员（途脉） | `role = 'admin'` 且 `company_id` 为空 | 审核入驻、续费 / 暂停、指定公司管理员；订单只读，不派单 |
| 公司管理员 / 调度 | `role = 'admin'` 且 `company_id` = 该公司 | 订单台账、派车、司机人事、车辆车队、行程台账、营运报表 |
| 司机 | `role = 'driver'`，用邀请码加入公司 | 只看到公司指派给自己的任务；推进行程、填写里程与费用 |
| 乘客（客户端） | `role = 'passenger'` | 第一阶段不发布（安装包与 TestFlight 都不含客户端） |

**第一阶段功能**（迁移 `20261206000000_fleet_saas.sql`）：

1. **公司自助入驻**：后台 App 的“运输公司入驻注册”（metadata `role = 'company'`）同时建一家 `status = 'pending'` 的公司，
   申请人成为该公司管理员。平台 `review_company_application()` 通过后开始 14 天试用（`plan = 'trial'`），退回需写原因，
   申请人可 `resubmit_company_application()`。未通过的公司 `company_service_active() = false`，不能录单、派车。
2. **订单台账 + 企业自主调度**：`save_booking()` 录入 / 整单修改（客户、人数、行李、航班、服务类型、包车时长、跨境、约定价格）；
   `assign_booking()` 派给本公司已审核且在职的司机 + 本公司可用车辆，可改派；`unassign_booking()` 撤回（assigned → pending）。
   抢单池已取消（`accept_order` 不再对登录用户开放）。
3. **司机人事**：`drivers` 新增工号、在职状态、证件号、驾照类别 / 到期日、职业驾照到期日、入职日期、紧急联系人、备注，只有本公司管理员能改。
4. **车辆车队**：车辆归公司（`vehicles.company_id`），`driver_id` 改为“常用司机”；路税 / 保险 / 准证 / 验车到期日、里程、状态；
   `vehicle_maintenance` 保养维修记录。30 天内到期的证件在后台与司机端标黄，过期标红。
5. **行程台账**：实际开始 / 结束时间（推进状态时自动记录）、出发 / 结束里程、过路费 / 油费 / 停车费 / 其他、备注（`save_trip_record()`），
   结束里程同步到车辆。`set_booking_payment()` 只记录公司自己收到的款。
6. **营运报表**：`company_report(company, from, to)` 按总计 / 司机 / 车辆 / 服务类型汇总，金额按币种分开。

订阅：`subscription_ends_at + grace_days`（默认 7 天宽限期）之后，或被平台暂停，该公司不能录单、派车（进行中的行程可走完）。
平台删除公司会一并删除其订单、车辆、保养记录，其管理员降为普通账号（不会变成平台管理员），司机账号保留。

### 合规与运营支持（迁移 20261207）

对应《21 份政策与协议》V1.0（全文在 `legal_documents`，中文 / 英文 / 马来文三语，按系统语言显示；App 内“设置 → 协议与联系我们”可看，未登录也可读）：

- **同意记录**：注册页必须勾选“我已阅读并同意”（企业：第 1、2、7、9、16 号；司机 / 乘客：第 15、16 号），触发器按身份写入 `legal_consents`（文件 + 版本 + 时间）。
  登录后 `pending_legal_documents()` 不为空（未同意或文件改版）时，先显示确认页，同意才能继续。
- **企业文件** `company_documents`：企业自己填写乘客协议、乘客隐私政策、乘车规则、司机协议、保险说明；司机可看司机相关的三份，平台只读。
- **取消订阅** `set_subscription_cancellation()`：企业随时取消 / 恢复，服务持续到当期结束（`cancel_at_period_end`）。
- **企业联系方式** `update_company_contact()`；司机端“紧急求助”通过 `my_company_contact()` 拨打公司电话，或 999。
- **操作日志** `audit_log`：订单、司机、车辆、保养、价格、公司、企业文件、账号的增删改由触发器记录变化字段与操作人；任何人不能改删；
  企业管理员看本公司（`audit_entries()`），平台看全部；公司删除后日志保留。
- **导出**：后台订单台账、营运报表导出 CSV（桌面存“下载”，Android 10+ 存“下载/TransitPulse”，iOS 存 App 文稿目录，可在“文件”App 中看到）。
- **客户端预留**：`companies.customer_channel` 只有 `off`（默认）与 `invite_only` 两种，只有平台能改。将来乘客端只做“企业专属入口”：
  乘客通过企业给的链接 / 企业代码进入该企业，平台不公开列出、推荐或撮合企业，尽量避免被认定为需要牌照的中介平台（开放前请律师确认）。

## 3. 后端：Supabase

三端都只用 **anon key** 直连 Supabase，没有自建服务器。安全完全依赖数据库层：

1. **RLS（行级安全）**：每张表都开启 RLS，乘客只能看到自己的订单，司机只能看到派给自己的订单和匹配车型的待接单，管理员可看全部。
2. **写操作走 RPC**：客户端对 `orders` 表没有 INSERT/UPDATE 权限。下单、接单、推进状态、取消都调用 `security definer` 函数，在函数内校验身份与状态。
3. **触发器守护敏感字段**：账号角色、司机审核状态和评分只有管理员能改；注册时无法申请 admin。

> **service_role key 绝不能出现在任何一端。** 以后需要服务端逻辑（支付回调、短信、派单算法）时，用 Supabase Edge Functions。

### 数据表

| 表 | 说明 |
|---|---|
| `companies` | 运营公司：执照号、客服电话、司机邀请码、订阅到期日、宽限期、是否暂停。乘客只能通过 `public_companies()` 看公开信息 |
| `profiles` | 所有账号的基础资料，`role` 为 passenger / driver / admin，`company_id` 为所属公司。注册时由触发器自动创建 |
| `drivers` | 司机扩展资料：审核状态、在线状态、位置、评分 |
| `vehicles` | 司机名下车辆，带车型等级 |
| `orders` | 用车订单，`company_id` 为承运公司 |
| `fare_rules` | 价格：按公司 + 城市 + 车型 |
| `order_status_logs` | 订单状态变更日志（触发器自动写入） |
| `legal_documents` / `legal_consents` | 平台政策全文；每个账号同意的文件、版本与时间 |
| `company_documents` | 企业自有的乘客 / 司机文件（企业负责内容） |
| `audit_log` | 操作日志（只读、不可删改） |

### 业务函数（RPC）

| 函数 | 调用方 | 作用 |
|---|---|---|
| `create_order` | 乘客 | 下单，服务端计算预估价并生成订单号 |
| `accept_order` | 司机 | 抢单；以 `status = 'pending'` 为条件更新，保证并发下只有一人成功 |
| `advance_order_status` | 司机 | 出发 → 到达 → 开始行程 → 完成 |
| `cancel_order` | 乘客 / 管理员 | 上车前取消 |
| `set_driver_verification` | 平台 / 公司管理员 | 审核、驳回、停用司机（公司管理员只能审本公司） |
| `public_companies` | 所有登录用户 | 公司公开信息、是否在服务期、开通城市 |
| `join_company` | 司机 | 用邀请码加入 / 更换公司（换公司需重新审核） |
| `extend_company_subscription` | 平台管理员 | 续费 N 个月（从到期日或今天起算） |
| `assign_company_admin` / `remove_company_admin` | 平台管理员 | 按邮箱指定 / 撤销公司管理员 |

## 4. 订单状态机

```
pending ──接单──▶ assigned ──出发──▶ driver_arriving ──到达──▶ driver_arrived ──上车──▶ in_progress ──▶ completed
   │                 │                    │                         │
   └─────────────────┴────────────────────┴─────────────────────────┴──▶ cancelled（仅限上车前）
```

状态机在两处定义，**修改时必须同步**：

- 服务端（权威）：`supabase/migrations/*` 中的 `order_transition_allowed()`，并由触发器对所有更新强制执行
- 客户端（用于界面判断）：`shared/core/.../model/OrderStatus.kt`

司机状态：接单时自动变为 `busy`，完单或订单被取消后恢复 `online`；司机只能手动在 `offline` / `online` 之间切换，且需审核通过。

## 5. 实时推送

`orders` 与 `drivers` 已加入 `supabase_realtime` 发布，推送同样受 RLS 约束。`OrderRepository.observeOrder()` 订阅单个订单变化：乘客端用它看到司机接单与行程进度，司机端用它得知乘客取消。

## 6. 版本基线（2026-12）

Kotlin 2.4.21 · Compose Multiplatform 1.13.0 · AGP 9.5.3 · Gradle 9.9.3 · supabase-kt 3.9.0 · Ktor 3.6.2 · Koin 4.2.2 · compileSdk 37.2 · minSdk 26。统一在 `gradle/libs.versions.toml` 管理。

## 7. 尚未实现（后续迭代）

- **地图与定位**：目前用预设地点代替选点，需要接入地图 SDK（国内建议高德），以及司机端定时上报位置（`DriverRepository.reportLocation` 已就绪）
- **计价**：`estimate_fare()` 是占位规则（起步价 + 里程费，直线距离），需替换为正式计价规则与路线距离
- **登录方式**：目前是邮箱 + 密码，国内上线需要手机号 + 短信验证码（Supabase Phone Auth + 短信服务商）
- **支付**：微信 / 支付宝，回调放在 Edge Functions
- **派单**：目前是司机抢单池（10 秒轮询），后续可做系统按距离自动派单
- **评价、发票、预约单调度、客服工单、后台数据报表**
- **推送通知**：FCM / APNs

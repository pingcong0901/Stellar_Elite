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

## 2. 后端：Supabase

三端都只用 **anon key** 直连 Supabase，没有自建服务器。安全完全依赖数据库层：

1. **RLS（行级安全）**：每张表都开启 RLS，乘客只能看到自己的订单，司机只能看到派给自己的订单和匹配车型的待接单，管理员可看全部。
2. **写操作走 RPC**：客户端对 `orders` 表没有 INSERT/UPDATE 权限。下单、接单、推进状态、取消都调用 `security definer` 函数，在函数内校验身份与状态。
3. **触发器守护敏感字段**：账号角色、司机审核状态和评分只有管理员能改；注册时无法申请 admin。

> **service_role key 绝不能出现在任何一端。** 以后需要服务端逻辑（支付回调、短信、派单算法）时，用 Supabase Edge Functions。

### 数据表

| 表 | 说明 |
|---|---|
| `profiles` | 所有账号的基础资料，`role` 为 passenger / driver / admin。注册时由触发器自动创建 |
| `drivers` | 司机扩展资料：审核状态、在线状态、位置、评分 |
| `vehicles` | 司机名下车辆，带车型等级 |
| `orders` | 用车订单 |
| `order_status_logs` | 订单状态变更日志（触发器自动写入） |

### 业务函数（RPC）

| 函数 | 调用方 | 作用 |
|---|---|---|
| `create_order` | 乘客 | 下单，服务端计算预估价并生成订单号 |
| `accept_order` | 司机 | 抢单；以 `status = 'pending'` 为条件更新，保证并发下只有一人成功 |
| `advance_order_status` | 司机 | 出发 → 到达 → 开始行程 → 完成 |
| `cancel_order` | 乘客 / 管理员 | 上车前取消 |
| `set_driver_verification` | 管理员 | 审核、驳回、停用司机 |

## 3. 订单状态机

```
pending ──接单──▶ assigned ──出发──▶ driver_arriving ──到达──▶ driver_arrived ──上车──▶ in_progress ──▶ completed
   │                 │                    │                         │
   └─────────────────┴────────────────────┴─────────────────────────┴──▶ cancelled（仅限上车前）
```

状态机在两处定义，**修改时必须同步**：

- 服务端（权威）：`supabase/migrations/*` 中的 `order_transition_allowed()`，并由触发器对所有更新强制执行
- 客户端（用于界面判断）：`shared/core/.../model/OrderStatus.kt`

司机状态：接单时自动变为 `busy`，完单或订单被取消后恢复 `online`；司机只能手动在 `offline` / `online` 之间切换，且需审核通过。

## 4. 实时推送

`orders` 与 `drivers` 已加入 `supabase_realtime` 发布，推送同样受 RLS 约束。`OrderRepository.observeOrder()` 订阅单个订单变化：乘客端用它看到司机接单与行程进度，司机端用它得知乘客取消。

## 5. 版本基线（2026-12）

Kotlin 2.4.21 · Compose Multiplatform 1.13.0 · AGP 9.5.3 · Gradle 9.9.3 · supabase-kt 3.9.0 · Ktor 3.6.2 · Koin 4.2.2 · compileSdk 37.2 · minSdk 26。统一在 `gradle/libs.versions.toml` 管理。

## 6. 尚未实现（后续迭代）

- **地图与定位**：目前用预设地点代替选点，需要接入地图 SDK（国内建议高德），以及司机端定时上报位置（`DriverRepository.reportLocation` 已就绪）
- **计价**：`estimate_fare()` 是占位规则（起步价 + 里程费，直线距离），需替换为正式计价规则与路线距离
- **登录方式**：目前是邮箱 + 密码，国内上线需要手机号 + 短信验证码（Supabase Phone Auth + 短信服务商）
- **支付**：微信 / 支付宝，回调放在 Edge Functions
- **派单**：目前是司机抢单池（10 秒轮询），后续可做系统按距离自动派单
- **评价、发票、预约单调度、客服工单、后台数据报表**
- **iOS Xcode 工程**：需在 macOS 上创建（见 README）
- **推送通知**：FCM / APNs

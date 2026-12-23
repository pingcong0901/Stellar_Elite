# 途脉 Transit Pulse 完整功能清单

> 本文件记录平台**全部**已开发功能，从 0 开发到落地持续更新，用于落地后调整订阅套餐（哪些功能放进哪个套餐、哪些可加购、哪些要另外收费）。
> **规则**：每新增 / 修改 / 删除一项功能，都要在同一次提交里更新本文件（见 `CLAUDE.md`）。
>
> 标记说明：
> - **🔒DB** = 由数据库强制（RLS / RPC / 触发器），改客户端也绕不过；
> - **🔒UI** = 目前只在界面上限制，如要严格收费，需补数据库限制；
> - **全部套餐** = 现在不受套餐限制，所有已开通的公司都能用。将来可以考虑把它们放进套餐或加购（见第 9 节）。

最后更新：2026-12-23（交付整理：iOS 标题固定居中、安卓 / 桌面纯色标题栏、外键索引迁移、交付文档）

---

## 1. 套餐与价格（现行）

价格单位为马币 RM / 月。年付 = 月费 × 10（付 10 个月，用 12 个月）。

| 套餐 | 代码 | 月费 | 车辆 | 管理者 | 司机 | 自带模块 |
|---|---|---|---|---|---|---|
| 入门版 | `starter` | 129 | 3 | 2 | 3 | 无（只有基础功能） |
| 商务版 | `business` | 249 | 10 | 5 | 10 | Excel 导出、进阶报表、保养维修、财务台账、司机排班 |
| 专业版 | `professional` | 449 | 30 | 10 | 30 | 商务版全部 + 部门管理、进阶权限、进阶财务、多维报表、优先支持 |
| 企业定制版 | `enterprise` | 899 起 | 50* | 20* | 50* | 专业版全部 + 多分行、开放 API |

\* 企业定制版的配额与月费可以按合同由平台填写（`custom_monthly_fee` 与增购数量）。

**增购配额**（每月单价）：车辆 +1 = RM8；管理者 +1 = RM12；司机 +1 = RM4。

**可加购模块**（每月单价；套餐已含的模块不能加购）：

| 模块 | 单价 | 入门版可加购 | 商务版可加购 | 专业版可加购 |
|---|---|---|---|---|
| 财务台账 `finance_ledger` | 49 | ✅ | 已含 | 已含 |
| 保养维修 `maintenance` | 29 | ✅ | 已含 | 已含 |
| 进阶报表 `advanced_reports` | 39 | ✅ | 已含 | 已含 |
| 进阶财务 `advanced_finance` | 49 | — | ✅ | 已含 |
| 多分行 `branches` | 99 | — | ✅ | ✅ |

企业定制版已包含全部模块，没有可加购的模块。

**试用与宽限**：
- 入驻审核通过后试用 14 天（平台可设 0–90 天）。试用期按 `companies.tier` 计算，默认 `business`。
- 功能入口拦截（`AccessGate`，只是界面引导，限制在数据库）：没完成认证 → 弹“尚未完成认证 / 去认证”；企业资料与老板 KYC 都已通过、只差平台入驻审核 → 弹“等待平台审核”（不再叫用户去认证）；套餐不含该功能 → 弹套餐说明。
- 订阅到期后有宽限期 `grace_days`，默认 7 天。
- 超过宽限期或被平台暂停后，不能录单、派车；进行中的行程可以走完。

**付款**：线下付款。老板在 App 里提交「变更申请」（`request_subscription_change`），平台确认收款后用 `apply_subscription()` 开通，或用 `reject_subscription_request()` 退回。老板可以撤回申请（`cancel_subscription_request`）。平台不在 App 内收款。

### 调整套餐时要改的地方（必须同步）

1. 新增一个迁移，重新定义以下函数：
   - `tier_quota`：配额与月费；
   - `tier_features`：自带模块；
   - `tier_addon_options`：可加购范围；
   - `addon_price`：加购单价；
   - `subscription_monthly_fee`：计价。
2. 客户端 `shared/core/.../model/Plans.kt`：`Tier`、`Feature`、`ExtraPrice`。
3. 如果新增模块：
   - 在需要限制的 RPC / 触发器里加 `company_has_feature(cid, '<key>')`；
   - 在界面入口加 `gate.run(Feature.X)`；
   - 补字符串 `featureName`。
4. 更新本文件第 1、2 节，以及对应的数据库测试（`plans_messages_location_test.sql`、`addon_scope_test.sql`）。

---

## 2. 收费模块与强制点

| 模块（Feature） | 包含功能 | 最低套餐 | 加购 | 数据库强制点 | 界面入口 |
|---|---|---|---|---|---|
| `excel_export` Excel 导出 | 订单台账、营运报表导出 .xlsx | 商务版 | — | 🔒UI（导出在本机生成） | 订单页右上角「导出」、报表页 |
| `advanced_reports` 进阶报表 | 趋势图、按日 / 周 / 月统计（`report_trend`） | 商务版 | RM39 | 🔒DB `require_analytics('reports','advanced_reports')` | 我的 → 营运报表 |
| `maintenance` 保养维修 | 车辆保养维修记录 `vehicle_maintenance` | 商务版 | RM29 | 🔒DB `guard_maintenance_feature` | 车辆详情 |
| `finance_ledger` 财务台账 | 费用报销及成本：司机报销、公司支出、审核（`company_expenses`、`review_expense`、`expense_summary`） | 商务版 | RM49 | 🔒DB `guard_company_expense` | 我的 → 费用报销 |
| `driver_schedule` 司机排班 | 排班表（后台为“日历 + Excel”日视图：第一列每行司机姓名 + 车牌，右侧 00–23 每小时一格，班次时段着色，格内显示该小时订单的时间、订单号、起点 → 目的地；可切换日期、回到今天，点司机行新增 / 编辑当天班次）、按周复制（`driver_shifts`、`copy_week_shifts`）；司机端看自己的班表 | 商务版 | — | 🔒DB `guard_driver_shift` | 我的 → 司机排班 |
| `departments` 部门管理 | 部门、把司机 / 车辆 / 管理者分到部门 | 专业版 | — | 🔒DB `guard_org_structure` | 我的 → 部门 |
| `advanced_permissions` 进阶权限 | 老板按模块限制管理者（订单 / 派车 / 财务 / 司机 / 车队 / 排班 / 报表 / 价格），可限定分行（`set_manager_access`） | 专业版 | — | 🔒DB `has_company_permission`、`guard_manager_scope` | 我的 → 员工 → 权限 |
| `advanced_finance` 进阶财务 | 应收账龄（`receivables_aging`）、批量收款（`record_payments`）、单车利润（`vehicle_profit`） | 专业版 | RM49（商务版可加购） | 🔒DB `require_analytics('finance','advanced_finance')` | 我的 → 进阶财务 |
| `multi_reports` 多维报表 | 交叉透视：司机 × 车辆 × 服务类型 × 时间（`report_pivot`） | 专业版 | — | 🔒DB `require_analytics('reports','multi_reports')` | 营运报表 → 多维 |
| `priority_support` 优先支持 | 「我的」页显示优先客服联系方式；平台列表标记优先处理 | 专业版 | — | 🔒UI（服务承诺） | 我的 |
| `branches` 多分行 | 分行、订单 / 司机 / 车辆归属分行、分行管理者只看本分行（`branch_visible`、`set_booking_branch`） | 企业定制版 | RM99（商务版、专业版可加购） | 🔒DB `guard_org_structure`、`guard_org_refs` | 我的 → 分行 |
| `api` 开放 API | API 密钥（只显示一次、哈希保存）、读取订单 / 司机 / 车辆 / 报表、创建订单；每分钟 120 次；用量记录 | 企业定制版 | — | 🔒DB `api_authenticate` + Edge Function `company-api` | 我的 → API 对接（仅老板） |

**配额**（车辆 / 管理者 / 司机人数）：🔒DB，由 `guard_vehicle_quota`、`guard_profile_quota`、`guard_invite_quota` 强制，超出会提示升级或增购。

---

## 3. 基础功能（全部套餐都有）

### 3.1 入驻、账号与登录
- 运输公司自助入驻注册（后台端），状态为待审核；平台审核通过 / 退回（写原因）；被退回后可修改资料重新提交。
- 邮箱 + 密码登录与注册；邮件确认、忘记密码。
- 昵称、手机号（马来西亚格式）、邮箱格式校验。
- 管理者注册：老板生成一次性邀请码（`create_manager_invite`），可撤销邀请码（`revoke_manager_invite`）或移除管理者（`remove_manager`），这些都只限老板。
- 司机注册：凭公司的司机邀请码加入（`join_company`）；换公司需要重新审核。
- 注册时必须同意平台协议；协议改版后要重新同意（`pending_legal_documents`、`accept_legal_documents`）。
- App 内版本更新提示。
- **单设备登录** 🔒DB：一个账号只能在一台设备登录。登录 / 注册成功后 App 调用 `signOut(OTHERS)` 让其他设备的刷新令牌失效，并 `claim_device()` 把本机会话（JWT `session_id`）记为 `profiles.active_session_id`，同时删除其他设备的推送令牌；旧设备启动时与每分钟调用 `is_active_session()`，发现已在其他设备登录即退出并提示。被踢出的设备不能再登记推送令牌（`push_devices_active_only` 触发器）。
- **启动动画**：App 启动时显示品牌动画（LOGO + 旋转光环），同时在下面完成登录检查并加载首页数据；首页第一次加载完成（`StartupGate.markReady()`）且动画至少播放 1.1 秒后淡出，最长 3.5 秒。

### 3.2 认证（🔒DB 自动检测 + 冻结）
- **企业资料**（老板）：公司名称、注册号、地址、SSM 证件 K_BIS_INFO 扫描识别（OCR），自动检测问题（`company_profile_issues`），平台审核（`review_company_profile`）。
- **KYC**（所有人）：MyKad / 护照拍照识别、出生日期推算，自动检测（`kyc_issues`），平台审核（`review_kyc`）。MyKad 正面识别（`DocumentParsers.parseMyKad`）容错：号码里 O/I/L/S/B 误认自动纠正并优先选出生日期有效的号码；卡面字样（MyKad / KAD PENGENALAN / MALAYSIA）、国籍、性别、宗教在任何位置都去掉；长名字可折两行（BIN / BINTI / A/L / A/P 接续），不会把地址并进姓名；地址到邮编行（加单独一行的州名）为止，W.PERSEKUTUAN(KL) 换成 KUALA LUMPUR。
- **证件一键填充与真伪核对**：身份证正面只按 MyKad 版式填（号码、姓名、门牌 / 街道 / 花园 / 邮编 / 市 / 州，卡面底纹细字自动去掉）；护照资料页按机读码 + 印刷区填（护照号、姓名、出生日期、到期日、性别、国籍；出生地是马来西亚州名时预填州）；身份证背面不填表。每份 KYC 证件上传后由 Edge Function `ocr-document` 在服务器端核对并记录（`verification_documents.ocr_checked_at` / `ocr_genuine` / `ocr_number`，只能由 service_role 经 `record_document_check` 写入，换文件自动清空）：正面要有卡面字样和出生日期有效的身份证号，背面要有身份证号，护照机读码校验位要全对；`kyc_issues` 新增 `doc_unchecked`、`doc_not_genuine`、`doc_number_mismatch`（证件上读到的号码与填写的不一致），有这些问题就不会自动通过。
- **认证草稿**：企业资料与 KYC 填到一半退出，表单内容存在本机（`VerificationDraft`，App 私有设置，不上传），下次打开自动恢复；已上传的证件文件本来就在服务器上，不用重新上传。点“保存”提交后或认证通过后清除草稿。
- **车辆认证**：行驶证、路税、保险等证件识别，自动检测（`vehicle_issues`），审核（`review_vehicle`）。
- 证件存在私有 bucket `verification`。
- 证件过期或认证未通过即冻结：`actor_frozen`、`company_verification_ok`，`assign_booking` 也会校验；有宽限期 `in_verification_grace`。
- OCR 每人每天最多 30 次（`consume_ocr_quota`）。

### 3.3 订单台账与调度（后台端）
- 新建 / 整单修改订单（`save_booking`，全屏页面，不是弹窗），字段包括：客户、电话、WhatsApp 号码、微信号、人数、行李、航班、服务类型（接送机 / 包车 / 跨境等）、包车时长、跨境、约定价格与币种、备注。
- 派车：选司机 + 车辆（`assign_booking`），可以改派、撤回（`unassign_booking`）、取消。
- 订单页：
  - 右上角日期区间菜单与导出菜单（Excel / CSV）；
  - 搜索框（与筛选栏一起放在列表顶部，随列表滚到玻璃标题栏下）；
  - 原生筛选栏：全部 / 待派车 / 进行中 / 已完成 / 已取消；
  - 无卡片列表、订单详情；
  - 底部栏右上方圆形 + 按钮新建订单。
- 收款记录（`set_booking_payment`），只记录公司自己收到的款。
- CSV 导出（全部套餐都有；Excel 见 `excel_export`）。
- 订单状态机（`order_transition_allowed`）：待派车 → 已派车 → 前往 → 到达 → 行程中 → 完成；上车前可以取消。

### 3.4 司机人事（后台端）
- 页面布局：顶部搜索栏（姓名、工号、电话、驾照号、常用车牌）→ 筛选栏（全部 / 各审核状态）→ 司机列表（下拉刷新）。
- **司机卡片**只显示：姓名、工号、手机号、本月出勤天数 / 排班天数、完成任务数、履约失当数、在职状态、审核状态；点卡片进入司机档案。统计来自 `company_driver_stats(from, to)`（本月）：出勤 = `driver_attendance`（每天第一次上班时记录，最后上报时间随 `report_location` 更新，保存 7 年）；排班 = `driver_shifts` 天数；完成任务 = 已完成订单；**履约失当** = 开始时间比预约晚 15 分钟以上的已完成订单 + 预约时间已过 1 小时仍未开始的已派车订单。
- **司机档案页**：工号、身份证号 / 护照号与护照到期日（来自 KYC，`company_driver_identity`）、驾照编号、驾照类型、驾照到期日、入职日期、部门、分行、紧急联系人号码、紧急联系人关系、人事备注、在职 / 休假 / 停职、保存；右上角停用（审核状态改为停用，可恢复启用；待审核时显示通过 / 驳回）。
  - 后台**只能改**工号、部门、分行、人事备注、在职状态（🔒DB 触发器 `drivers_guard_profile`：驾照、证件、入职日期、紧急联系人一律不能由后台修改）。
  - 驾照编号 / 类型 / 到期日、职业驾照到期日、紧急联系人号码（含国家区号）与关系由**司机本人**在司机端「我的 → 认证 → 驾照与紧急联系人」填写（`update_my_driver_details`）。
  - 入职日期 = 加入公司当天（自动）。
  - 在职状态新增“停职”（`suspended`）；休假、停职不能上班，改成休假 / 停职时自动下班并清除位置。
- 司机资料：工号、在职状态、证件号、驾照类别与到期日、职业驾照（GDL / PSV）到期日、入职日期、紧急联系人、备注。
- 审核、驳回、停用司机（`set_driver_verification`）。
- 证件 30 天内到期标黄，过期标红。

### 3.5 车辆车队（后台端）
- **车辆卡片**只显示：车牌、品牌、型号、颜色、车型、公里数、当前司机（进行中订单的司机，否则常用司机）、状态、路税与保险到期日、下次保养公里数与距保养公里数（不足 1,000 km 标红）；点卡片进入车辆档案。
- **车辆档案页**：车牌、品牌、型号、颜色、路税与保险到期日**只读**（跟随车辆认证，老板可点“重新认证”修改）；可改座位数、车型、状态（营运中 / 保养中 / 已停用）、部门、分行、当前公里数、下次保养公里数（`vehicles.next_service_km`）、备注；下方保养记录（加购 `maintenance`）与保存。🔒DB 触发器 `vehicles_guard_certified`：车牌、品牌、型号、颜色、路税、保险只能经 `submit_vehicle_verification` 修改；**新增车辆也只能经车辆认证**（只有老板；车辆认证新增“颜色”）。
- 页面布局：右上角圆形“+”按钮添加车辆（老板打开车辆认证；管理者提示只有老板可以）；顶部搜索栏（车牌、品牌、车款、颜色、常用司机）→ 筛选栏（全部 / 营运中 / 保养中 / 已停用）与证件到期提醒 → 车辆列表（下拉刷新）。
- 车辆：车牌、车型等级、座位、常用司机、路税 / 保险 / 准证 / 验车到期日、里程、状态。
- 到期提醒（30 天内标黄，过期标红）。
- 保养维修记录见 `maintenance` 模块。

### 3.6 行程台账（司机端填写，后台查看）
- 司机端首页「当前任务」卡片（在“我的排班”上面；任务中的订单优先，否则最早一单未上车的）：
  - 客户名称；WhatsApp 号码 + 打开 WhatsApp（`wa.me`；订单没填 WhatsApp 时用客户电话）；微信号 + 复制 + 打开微信（微信不支持按微信号直接打开对话，打开前自动复制，到微信里搜索）；
  - 上车地址、目的地，各带 Google Maps / Apple Maps / Waze 导航按钮（有坐标用坐标，否则用地址）；
  - 横条滑块：未上车（已派车 / 出发 / 到达）右滑 → 任务中（`driver_start_trip()` 按状态机一步推进，任何一步不允许就整体回滚）；任务中右滑 → 已下车（完成）。
- 客户 WhatsApp 号码、微信号在后台录单 / 改单时填写（`orders.customer_whatsapp` / `customer_wechat`，`save_booking` 校验格式），属于订单资料，随订单保存 7 年。
- 推进行程状态时，实际开始 / 结束时间自动记录。
- 出发 / 结束里程（结束里程同步到车辆）。
- 过路费、油费、停车费、其他费用、备注（`save_trip_record`）。

### 3.7 营运报表（基础）
- 按总计、司机、车辆、服务类型汇总（`company_report`），金额按币种分开。
- 原生筛选栏两行：视图（营运报表 / 趋势 / 多维报表）与日期区间（今天 / 近 7 天 / 本月 / 上月 / 今年）；导出（Excel / CSV）合并为右上角圆形菜单按钮（Excel 需 `excel_export`）。
- 进阶 / 多维报表见第 2 节。

### 3.8 价格（运价）
- 按公司 + 城市 + 车型设置运价（`fare_rules`），支持多币种与多城市。

### 3.9 实时地图（后台端「定位」页）
- 全屏 Google 地图，默认定位到当前管理员的位置。
- 显示上班中司机的位置（`company_driver_locations`），司机车辆卡片浮在地图底部（横向滑动）。
- 司机显示为**三角箭头**（按行驶方向 `location_heading` 旋转；绿色 = 上班中、蓝色 = 行程中），箭头下方显示**车牌**（进行中订单的车 → 今天班次的车 → 常用车辆）。Android 用位图图标、iOS 在 `GoogleDriverMap.swift` 画图标。
- **点击司机箭头（或下方卡片）**：选中该司机并画出**今天的行驶轨迹**（`driver_track(driver, day)`，蓝色折线，每 20 秒随位置刷新；底部显示“今日路线 · N 个点”，可收起）。桌面静态地图不能点击，在卡片上选中，由 Edge Function `static-map` 的 `track_driver` 参数画轨迹。
- 轨迹：上班期间 `report_location` 每 15 秒最多记一点到 `driver_location_points`（RLS 开、客户端不能直接读），**最长保存 3 天**（pg_cron `purge-location-track` 每小时清理）；只有本公司后台（有司机权限、分行可见）能读，平台管理员看不到。
- 司机位置只在上班时上报（`report_location`），下班清除（`clear_location_off_duty`）。
- **平台管理员看不到司机位置**。

### 3.10 讯息与通知
- **站内通知**（`notifications`，由触发器写入，客户端只读）：订单变化、审核结果、成员加入、排班 / 报销变化、订阅变化等。讯息页与首页右上角铃铛查看（`NotificationBell`：铃铛右上角红色角标显示未读通知数，超过 99 显示 99+，每 20 秒刷新；iOS 角标是原生按钮里的 UILabel），可标记已读。每条官方通知以途脉 Logo 为头像（`BrandAvatar`），未读时头像右上角有小红点；“途脉官方客服”会话同样用 Logo 头像。
- 底部栏「讯息」角标 = 未读通知 + 未读聊天。

### 3.11 聊天（全平台用户，含将来的客户端）🔒DB
- 讯息页：
  - 右上角铃铛查看通知；
  - 搜索框；
  - 原生筛选栏：全部 / 已读 / 未读；
  - 「途脉官方客服」固定置顶；
  - 无卡片聊天列表；
  - 底部栏右上方圆形 + 按钮：新建聊天 / 新建群聊。
- 找人：
  - 本公司同事直接列出；
  - 其他用户（其他公司、乘客）只能凭**用户号**或**手机号**精确查找（`find_chat_user`），没有可浏览的目录或模糊搜索，以符合「不做公开企业列表 / 撮合」的规定；
  - 每人每天最多查 30 次；
  - 查到的人才能发起聊天（`chat_lookups`）。
- 用户号（ID）：默认每人一个 8 位用户号（`profiles.user_code`，去掉易混字符），在「我的」页顶部卡片显示，点击复制；可自定义（`set_user_code`：6–20 位、字母开头、字母 / 数字 / 下划线，全平台唯一，不能含平台 / 官方 / 客服等字样，每 30 天改一次，旧 ID 立即释放）。
- 「允许别人用手机号找到我」开关（`set_phone_discoverable`，默认开）。
- 单聊（`start_direct_chat`）：不属于公司，换公司后仍保留。
- 群聊：建群、加人、改名、退群（`create_group_chat`、`add_group_members`、`rename_group_chat`、`leave_group_chat`）。
  - 全是同事的群 = 公司群：离职自动退出，只能加同事；
  - 含外部成员的群 = 普通群。
- 聊天信息页（点聊天窗标题）：
  - 单聊：对方身份 / 公司、拉黑 / 解除拉黑、举报；
  - 群聊：成员名单（显示外部成员的公司）、举报成员或群、退出群聊。
- 拉黑（`chat_blocks`）：双方都不能再发单聊讯息、不能通话、不能再发起聊天；对方查找不到我。「我的 → 黑名单」可以解除。
- 举报（`report_chat`）：
  - 选择原因（骚扰、诈骗、色情暴力、垃圾广告、其他）；
  - 保存讯息内容快照；
  - 通知全部平台管理员；
  - 每人每天最多 20 次。
- **官方客服**：
  - 每位用户一个客服会话（`support_chat`）；
  - 全部平台管理员都能查看和回复（后台端平台「客服」页）；
  - 客服会话不能通话。
- 平台管理员只能看到客服会话和举报快照，**看不到用户之间的聊天**。
- 讯息类型：文字、图片、视频、语音、文件、位置、实时位置、通话记录。
- 回执状态：
  - 1 个时钟 = 本机未发出；
  - 1 个勾 = 已发送，对方未收到；
  - 2 个勾 = 对方已收到未读；
  - 2 个蓝勾 = 已读。
  - 实现靠成员的 `last_delivered_at` / `last_read_at`。
- 没网时先排队，恢复后自动重发；失败的可以点重试。
- 语音：按麦克风后输入框变成录音条，显示实时波形，最长 5 分钟。
- 自带相机：轻点拍照，长按录小视频（最长 1 分钟）；拍完显示画面，底部「取消 / 发送」。
- 自带相册：
  - 一次最多选 10 项照片 / 视频；
  - 顶部可切换相簿（最近项目、个人收藏、视频、各相簿），用原生下拉菜单（iOS UIMenu、Android 系统 PopupMenu，当前相簿打勾）；
  - 选中后左下角编辑（旋转、正方形裁切）、中间输入配文、右下角发送。
- 文件：打开系统文件选择器；单个文件上限 50MB（存储 bucket `chat` 限制）；可输入配文后发送。
- 位置：
  - 显示当前位置地图；
  - 发送当前位置；
  - 共享实时位置（30 分钟 / 1 小时 / 8 小时，可提前停止）；
  - 周边地点，点一下直接发送（Places `searchNearby`）。
- 附件存在私有 bucket `chat`，只有会话成员能读写（`chat_path_allowed`）。
- 成员离开公司后，自动退出原公司的公司群（单聊和普通群保留）。

### 3.12 语音 / 视频通话（单聊）
- 信令表 `calls`：
  - 状态：呼叫中 → 接通 / 拒绝 / 未接（45 秒）/ 取消 / 结束 / 忙线；
  - 相关函数：`start_call`、`answer_call`、`end_call`、`my_incoming_call`；
  - 结束后自动写一条通话记录讯息。
- 语音未接通：头像、名字，底部「挂断 / 接听」。
- 语音已接通：头像、名字、时长（时:分:秒），底部「静音 / 挂断 / 扬声器」。
- 视频未接通：全屏我方前置画面，底部「挂断 / 接听」。
- 视频已接通：
  - 全屏对方画面，右上角小窗显示我方画面；
  - 点小窗对调画面，双击全屏画面切换镜头；
  - 底部「静音 / 挂断 / 关闭镜头」。
- 音视频：腾讯云 TRTC（Android `LiteAVSDK_TRTC`、iOS Swift Package `TRTC_SwiftPM`，版本 13.6）。
  - 去电方发起后即进房，来电方点「接听」后才进房（未接听前对方听不到 / 看不到你）；
  - 进房凭证由 Edge Function `trtc-usersig` 签发：只给通话双方、且通话仍在响铃 / 已接通；UserSig 有效 6 小时；
  - 房间号由服务器用密钥对通话 ID 做 HMAC 得出（32 位十六进制），别人猜不到，不用递增的 `calls.room_id`；
  - 对方关闭镜头时显示头像；对方未进房显示「正在连接…」，失败提示检查网络；
  - iOS 通话中切到后台声音不断（`UIBackgroundModes: audio`）；
  - 桌面版（Windows / macOS）没有 TRTC，可以呼叫 / 接听，但提示改用手机通话。
- 群聊暂不支持通话。

### 3.13 合规与运营支持
- 平台政策与协议（21 份，编号 1–21，中 / 英 / 马来三语，`legal_documents`），App 内「协议与联系我们」，未登录也能看；现行版本见迁移 `20261218000000_legal_v1_2.sql`（整篇重写）与 `20261219000100_legal_v1_3.sql`（推送服务商、后台定位：第三方、DPA、两份隐私政策、司机手册升为 V1.3）。
- 官网（`official-site/`）：首页与 Cookie 提示入库；政策中心由 `tools/official-site/gen_policies.py` 从 `legal_documents` 生成三语页面，与 App 内容一致；推送后工作流「部署官网」用 rsync 自动部署（Secrets：`OFFICIAL_SITE_SSH_KEY` / `OFFICIAL_SITE_HOST` / `OFFICIAL_SITE_USER`）。
- 企业自有文件（`company_documents`）：乘客协议、乘客隐私政策、乘车规则、司机协议、保险说明；司机可以看司机相关文件。
- 企业联系方式（`update_company_contact`）。
- 司机端「紧急求助 SOS」：拨打公司电话（`my_company_contact`）或 999。
- 操作日志 `audit_log`：所有增删改都记录，任何人都不能改删；企业看本公司，平台看全部。
- 取消订阅 / 恢复（`set_subscription_cancellation`，只限老板），服务持续到当期结束；入口在「订阅与套餐」页（不再放在企业管理）。
- 「订阅与套餐」页：顶部可按压的套餐卡片（按下朝触点轻微倾斜并缩小、背后光斑向触点聚拢、松手弹性复原）——第一行套餐名称；第二行每月费用 / 有效日期；第三行配额使用 / 变更套餐（增购、续费）圆形按钮（卡片上的按钮各平台都用 Compose 画的半透明圆钮，iOS 原生按钮跟不上卡片倾斜且周围会露出黑框）；卡片下方列出已开通功能，再下方为订阅状态（取消 / 恢复）与变更申请记录。

### 3.13a 马来西亚 PDPA 合规（全部用户）🔒DB（详见 `docs/PDPA_COMPLIANCE.md`）
- 「我的 → 隐私与个人资料」（后台端、司机端）：
  - 资料使用者与 DPO 联系方式、资料存放地点（`privacy_contact()`，未登录也可调用）；
  - 资料保存期限表（`data_retention_policies`，中 / 英 / 马来三语）；
  - 导出我的资料（`export_my_data()`，JSON 文件：账号、资料、KYC、同意记录、订单 / 行程、排班、报销、发送的讯息、通知、请求记录）；
  - 提交权利请求：查阅、更正、资料携带、撤回同意、其他（`submit_privacy_request`，同类请求未完成前不能重复提交；21 天答复期限）；撤回待处理的请求；
  - 申请注销账号（删除请求）。
- 注销（平台执行 `process_account_deletion`）：
  - 删除 KYC 资料与证件照片、发送的聊天讯息与附件、客服会话、会话成员、黑名单、查找记录、通知；结束进行中的通话；
  - 个人资料匿名化（姓名「已注销用户」、清空手机号与头像、退出企业），司机档案清空证件号与紧急联系人并设为离职；
  - Edge Function `privacy-purge` 删除排队的存储文件并停用登录账号（邮箱改为不可用地址、永久封禁）；
  - 法定记录（订单、财务、同意记录、操作日志）保留 7 年；仍在营运的企业老板不能直接注销。
- 安全加固（迁移 `20261217000000_pdpa_compliance.sql`）：全部函数固定 `search_path`；未登录（`anon`）不能调用任何函数（`privacy_contact` 除外）；触发器函数不能被直接调用；以后新建的函数默认不给 `anon`；全部表开启 RLS。
- 到期自动清理（`purge_expired_data()`，pg_cron 每天 03:17 UTC）：90 天前的聊天查找记录、30 天前的查找 / 识别计数、一年前已读或两年前的通知、两年前的通话记录、400 天前的 API 计数、超过一天未更新的司机位置、7 年前已结案的权利请求。
- 平台政策 V1.2（2026-12-06）：DPA、租户隔离、导出与删除、内容审核、可接受使用、服务商隐私、Cookie、安全事件、第三方、终端隐私政策与两本手册整篇重写，PDPA 2024 修订内容并入正文（三语），需同意的文件用户要重新同意。
- 平台政策 V1.3（2026-12-06）：第三方披露新增 Firebase Cloud Messaging 与 Apple APNs、TRTC 去掉“开通后”；隐私政策写明推送令牌与“始终”位置（上班期间后台上报）；司机手册同步。
- 终端隐私政策 V1.5（2026-12-08，`20261224000100_legal_v1_5.sql`）：司机上班期间的行驶轨迹（所属企业看当天路线，最长 3 天）、出勤记录（7 年）、司机自行填写的紧急联系人；改版后用户需重新同意。

### 3.14 设置
- 语言（中文 / 英文 / 马来文；默认跟随系统）。
- 浅色 / 深色主题（默认跟随系统）。手动选的主题也应用到系统窗口（iOS 第一帧画完后设置窗口 `overrideUserInterfaceStyle`，跟随系统时恢复为未指定，`SyncNativeAppearance`；不能给窗口或外层视图刷底色，iOS 上 Compose 画面在视图下层，会被盖住成黑屏），否则系统深色、App 浅色时原生控件（按钮、筛选栏、搜索框、选择栏）透明处会露出黑色方块。
- 设置保存在 `profiles.preferred_language` / `preferred_theme`。
- 文字大小：小 / 中（默认）/ 大，在系统字体大小基础上再缩放（0.88 / 1 / 1.15）；存在本机（`AppPrefs.kt` / `LocalFlags`），开启同步数据时一并保存到服务器。
- **同步讯息**（账号设置 `profiles.sync_messages`，默认关）🔒DB：
  - 关闭（像 WhatsApp）：服务器只做中转——所有收件人送达满 24 小时后删除讯息与附件（30 天未送达也删除），聊天记录与附件保存在本机（`ChatLocalCache`：每会话一个 JSON 文件，附件按存储路径另存）。App 启动时先把每个会话最近 200 条讯息与附件存到本机再回报“已送达”；实时收到的讯息立即存本机并下载附件；自己发出的讯息与附件发送时即存本机。会话列表的最后一条正文被删除后用本机记录补上。
  - 开启：保存在服务器，换设备登录可看到；满 3 个月压缩（照片由 `privacy-purge` 缩到长边 1280、JPEG 质量 60，其他类型只标记归档），满 6 个月软删除（用户看不到；平台管理员可用 `restore_user_history()` 恢复，恢复后保留 30 天供备份），软删除满 3 个月永久删除（含附件）。
  - 会话中任何一位成员开启同步，或客服会话，整个会话按“开启”处理（`conversation_synced()`）。
  - 关闭前先确认，并把服务器上的全部讯息与附件保存到本机（`saveAllToDevice`）后再关闭。
  - 上线过渡：中转删除从 `platform_settings.chat_relay_since` 起生效（迁移时设为上线后 14 天，让旧版 App 用户先更新），只删这之后发出的讯息。
  - 执行：pg_cron 每小时 `purge_chat_lifecycle()` + `call_privacy_purge()`（经 pg_net 调用 Edge Function `privacy-purge` 删除排队文件、压缩照片）。
- **同步数据**（账号设置 `profiles.sync_data`，默认关）🔒DB：只管个人数据——站内通知与个人设置（文字大小、备份设置，存 `profiles.app_settings`，换设备登录后自动套用）。关闭时服务器只保存 30 天通知（较早的保存在本机 `NotificationLocalCache`）、不保存个人设置；开启时通知满 6 个月软删除（可恢复）、再满 3 个月永久删除。订单、行程、费用等公司营业记录不受影响（法定保存 7 年）。
- 页面数据照常自动刷新（首页 15 / 30 秒、订单 30 秒、定位 20 秒、司机任务 30 秒、讯息列表与角标 20 秒、聊天实时连接）；首页（两端）与讯息列表另支持下拉刷新（`RefreshableBox`）。
- 聊天备份（像 WhatsApp，默认关）：把本人参与的全部会话导出为文字文件（每会话最多 5000 条；附件只记类型与文件名），只存在本机 App 私有目录（Android `files/chat_backup`、iOS `Documents/ChatBackup`、桌面 `~/.transitpulse/backup`），不上传；每个账号一个文件，每次覆盖。开启后可选自动备份频率：每天 / 每周（默认）/ 每月，登录后到期即在后台备份；也可「立即备份」与「查看 / 分享备份」（系统查看器 / 分享）。
- 当前设备：显示登录设备名称与单设备登录说明（见 3.1）。

### 3.15 系统权限（司机端、后台端）
- 首次登录显示「权限管理」页（每台设备一次，记在本机 `LocalFlags`），之后从「我 → 设置与帮助 → 权限管理」进入。
- 每项写明用途与当前状态（已允许 / 部分允许 / 未允许 / 未设置 / 无需授权），可单项「允许」或「去设置」，也可「逐项允许」依次弹出系统授权框；系统设置里改了，回到 App 自动刷新。
- 权限项：
  - 位置（使用 App 期间）；
  - 位置（始终允许）——**只有司机端**，附 Google Play 要求的后台位置显著披露（上班期间、App 在后台或未使用时也收集，用于共享给所属企业调度，下班即停）；
  - 通知、麦克风、相机、照片；
  - 文件（系统文件选择器，无需授权，只作说明）；
  - 后台 App 刷新（iOS 只能在系统设置里开；Android 对应「电池不受限制」，打开应用详情页）。
- 后台能力：
  - 司机上班期间 App 切到后台继续定位上报：Android 前台服务 `DutyLocationService`（通知栏「上班中 · 正在共享位置」），iOS 后台定位（`UIBackgroundModes: location`，状态栏定位标志）；下班或退出 App 即停止；
  - 通话中切到后台不断：Android 前台服务 `CallService`（麦克风 / 镜头类型），iOS `UIBackgroundModes: audio`；
  - iOS 另声明 `fetch`、`remote-notification`（后台刷新、推送）。
- 腾讯云 TRTC 自带的屏幕共享服务与厂商权限已在清单中移除（不用屏幕共享）。

### 3.17 界面规范（两端共用）
- 操作日志：顶部搜索框（操作者、对象、修改内容），下面筛选栏（全部 / 新增 / 修改 / 删除），每条记录一张卡片——左上日期时间、右上动作，日期下方操作者，中间修改内容。
- 订单页、讯息页右下角“+”：iOS 26 起为系统透明液态玻璃圆钮（clear glass），更早为系统灰色半透明圆钮；页面右上角多个按钮之间留间距，不再重叠。
- 标题栏：**iOS 用系统原生 `UINavigationBar`**（原生返回键、右上角 `UIBarButtonItem` 与 `UIMenu` 都由系统绘制；背景为系统材质，iOS 26 起按钮为系统液态玻璃；标题自己画在标题栏正中（按实际量出的返回键与右侧按钮位置限定左右边界：放得下就严格居中，右侧按钮太多放不下时才略往左让，不会压到按钮，过长时末尾省略）），浮在内容上方，内容滚到标题栏下由系统模糊；页面放进标题栏的 `PlatformIconButton` / `PlatformMenuButton` / `HeaderTextButton` 会自动变成原生条目（`BarCollector`），通知铃铛角标为原生视图；被全屏页面盖住时收起。Android / 桌面为与页面同色的纯色标题栏（界面规范不自绘毛玻璃），标题同样居中。下拉刷新圈从标题栏下方出现。已套用：两端首页、订单、讯息、「我」、司机财务、后台各子页面、司机 / 车辆档案、设置、通知、订阅、隐私中心、权限、协议、个人资料、聊天信息、黑名单、所有全屏页面。后台子页面的面板各自滚动，暂从标题栏下方开始（不滚到标题栏下）。
- **iOS 原生优先**：凡是 iOS 有原生控件的都用原生——
  - 表单类弹窗全部改为全屏页面（`FullScreenDialog`，原生标题栏，保存 / 确认等按钮在右上角 `HeaderTextButton`）：订单详情、派车、收款、行程记录、取消订单、排班、费用 / 报销、驳回报销、部门 / 分行、管理者权限、批量收款、API 密钥、保养记录、企业文件、操作日志、SOS、忘记密码、协议全文等；
  - 纯确认 / 提示用原生 `UIAlertController`（`PlatformAlert`）：移除管理者、关闭同步讯息、更新提示、只有老板可添加车辆、性别选择；
  - 下拉选择（`ChoiceField`、手机区号、派车选司机 / 车辆、订单状态、车型、隐私请求类型）用原生选项表（`PlatformActionSheet`，iPad 以浮窗显示）；
  - 少量选项（期间、月付 / 年付、语言、注册身份、指标、燃油、付款状态等）用原生分段筛选栏；平台端页签用原生标题菜单（`PlatformTitleMenu`）；
  - 开关类（跨境、重大外泄、加购模块、同意条款）用原生开关；列表多选（群成员、批量收款订单、管理者权限）用 iOS 列表圆形勾选（`PlatformCheck`，iOS 没有复选框控件）；
  - 聊天窗口顶部用原生标题栏（语音、视频、聊天信息按钮）。
  - 仍由 Compose 绘制：普通按钮、输入框、加载圈、卡片——原生视图放在卡片上会露出白 / 黑方块（与之前开关的问题相同），暂不替换。
- 全屏页面（不是弹窗）：变更套餐 / 增购、企业资料、KYC、车辆认证、成员 KYC 重审、新建 / 编辑订单等都用 `FullScreenDialog`——在底部五页框架内（`FullScreenHostBox`）盖在当前页面上并隐藏底部栏，标题居中、返回在左上角。
- 子页面右上角按钮：面板通过 `HeaderActions { ... }` 把按钮放进标题栏右上角——部门 / 分行「新增」为原生圆形 + 按钮（只有老板）；费用与报销、营运报表、趋势、进阶财务（应收账款 / 单车利润）的导出合并为一个圆形菜单按钮（Excel / CSV，`ExportMenuButton`）；进阶财务的应收账款 / 单车利润切换与期间也用原生筛选栏。司机档案的停用 / 恢复启用 / 通过 / 驳回放在右上角。
- 卡片里的分段筛选栏（司机档案在职状态、车辆档案车型与状态等）在 iOS 用 Compose 画的 iOS 样式分段控件（`PlatformSegmented(onCard = true)` → `IosStyleSegmented`），浅色 / 深色都不会露出白 / 黑方块。
- 子页面（从「我」或首页进入的二级页面、设置、权限管理、协议、隐私、黑名单、修改 ID、认证等）不显示底部栏；标题居中，返回按钮在左上角（iOS 为原生按钮，iOS 26 起为玻璃圆钮）。实现：带返回的 `PageHeader` 自动调用 `HideTabBar()`。
- 「我」页：只有顶部个人卡片用卡片，其余分组直接排列，同组之间用分隔线。
- 设置是子页面（不是弹窗）：语言、主题用原生分段控件（iOS `UISegmentedControl`）；各分组之间、同组的开关之间用分隔线分开。
- 输入框统一胶囊形（`CapsuleTextField`，多行为大圆角）。
- 原生优先：iOS 用 UIKit 控件（底部栏 `UITabBar`、分段筛选、开关 `UISwitch`（放在彩色 / 半透明卡片上的开关，如司机端上下班开关，改用 Compose 画的 iOS 样式开关 `IosStyleSwitch`，避免露出黑 / 白方块）、搜索栏 `UISearchBar`、菜单 `UIMenu`、按钮、日期 / 时间选择、提示框）；Android 用 Material 3（Google 官方原生设计）与系统 `PopupMenu`；桌面用 Material。

### 3.18 首页订单进度（后台端）
- RPC `company_trip_progress()`：本公司已派车、进行中（与完成 3 分钟内）的订单；受限管理者只看本分行（`branch_visible`）；平台管理员不看（不看司机位置）。
- 一个订单一张长条卡片：第一行 下单时间 · 车牌 · 剩余 / 总公里；第二行 接人时间 · 起点市 · 目的地市。
- 卡片背景的填充宽度 = 完成比例（1 − 剩余 / 总公里），每 15 秒刷新、平滑前推；完成时整张卡片轻微提亮、打勾并往左滑走。
- 总公里 = 起点到终点直线距离（或预估里程）；剩余公里 = 乘客上车后司机当前位置（上班时 `report_location` 上报）到终点的直线距离，上车前 = 总公里。
- 坐标与城市：后台录单 / 改单后 App 调用 Edge Function `places` 的 `geocode`（Google Places 文字搜索）解析起点、终点，经 `set_booking_geo()` 写入 `orders.pickup_lat/lng/city`、`dropoff_lat/lng/city`；改地址时旧坐标自动清除（触发器 `orders_clear_stale_geo`）；旧订单缺坐标时首页补做一次解析。
- 已知限制：按直线距离估算，不是导航路线里程；地址解析不到时只显示“—”，进度停在 0。

### 3.19 个人资料（两端共用）
- 「我」页顶部卡片 → 个人资料子页：头像、昵称、ID、微信号、手机号、邮箱。昵称属于个人，不属于企业资料。
- RPC `update_my_profile(p)`：昵称 1–40 字、微信号 5–40 位字母 / 数字 / `_` / `-`（可清空）、手机号需含国家区号（`+` 开头 8–15 位）、头像路径只能是自己文件夹。
- 头像：系统原生选图（iOS PHPicker / Android 照片选择器 / 桌面文件对话框）或系统相机 → 居中裁正方形、缩到 512 像素 JPEG → 私有 bucket `avatars`（5MB，登录用户可读，只能写自己的文件夹）；换头像或注销时旧文件进删除队列（触发器 `profile_avatar_cleanup` → `pending_file_deletions`）。聊天列表暂仍显示首字头像。
- ID：沿用 `set_user_code`（见 3.10）。
- 邮箱：改登录邮箱经 Supabase 发确认邮件到新邮箱，点链接后生效。
- PDPA：导出含微信号与头像路径；注销清除微信号与头像；保存期限 `data_retention_policies.avatar`。

### 3.16 推送通知（司机端、后台端 Android / iOS）
- 登录后 App 把设备推送令牌登记到 `push_devices`（`register_push_device`，每人最多 10 台；同一台设备换人登录时令牌归新用户），退出登录时注销（`unregister_push_device`）。
- 触发：新站内通知（`notifications`）→ 本人；新聊天讯息 → 会话其他成员（客服会话里用户发的讯息 → 平台管理员）；来电（`calls` 响铃）→ 被叫。通话记录讯息不另推送。
- 流程：数据库触发器经 `pg_net` 调用 Edge Function `push-dispatch`，只传「类型 + 记录 ID」，请求头 `x-push-secret` 与 `push_config.secret` 比对；函数用 service_role 读取后组装推送并发给 FCM（Android）/ APNs（iOS），失效令牌自动删除。
- 推送文字按收件人的 App 语言（中 / 英 / 马来）；**不含聊天正文**（只写“发来一条讯息”“[图片]”等）。
- Android 通知渠道：聊天讯息、来电（铃声）、站内通知、上班中、通话中；App 在前台时不弹系统通知（界面里已有实时讯息与来电页）。
- 未配置 Firebase / APNs 或 `push_config` 为空时不推送，原有写入不受影响。
- PDPA：导出只含令牌后 8 位；注销账号时删除；270 天未更新自动清理（`data_retention_policies` 的 `push_devices`）。
- 配置：Supabase Secrets `FCM_SERVICE_ACCOUNT`、`APNS_KEY_ID`、`APNS_TEAM_ID`、`APNS_PRIVATE_KEY`；GitHub 仓库变量 `FIREBASE_API_KEY`、`FIREBASE_PROJECT_ID`、`FIREBASE_SENDER_ID`、`FIREBASE_DRIVER_APP_ID`、`FIREBASE_ADMIN_APP_ID`（公开标识）、`IOS_PUSH_ENABLED=true`（App ID 打开 Push Notifications 后再设）。

---

## 4. 后台端（企业）功能地图

底部五页：首页 / 讯息 / 订单 / 定位 / 我的（iOS 用原生底部栏）。

| 页面 | 内容 |
|---|---|
| 首页 | 右上角铃铛（通知，与讯息页相同）、今日订单与待派车、本月营收与在班司机、**订单进度**（见 3.18）、到期提醒、即将出发的订单（套餐卡片与快捷入口已取消，套餐在「我 → 订阅与套餐」） |
| 讯息 | 见 3.10–3.12 |
| 订单 | 见 3.3 |
| 定位 | 见 3.9 |
| 我的 | 顶部卡片（圆形头像、昵称、所属公司、ID；点卡片进入个人资料，见 3.19）、隐私（手机号查找开关 / 黑名单）、企业资料、订阅（老板）、部门、分行、API 对接（老板）、操作日志、司机、车辆、营运报表、运价、司机排班、费用报销、进阶财务、认证入口、设置、协议与联系我们、隐私与个人资料、优先支持 |

### 角色权限

| 能力 | 老板 `owner` | 管理者 `manager` | 受限管理者（进阶权限） |
|---|---|---|---|
| 订阅、套餐变更、取消订阅 | ✅ 🔒DB `is_company_owner` | ❌ | ❌ |
| 员工管理（邀请码、移除管理者、设置权限） | ✅ 🔒DB | ❌ | ❌ |
| API 密钥 | ✅ | ❌ | ❌ |
| 其他全部业务功能 | ✅ | ✅ | 只限被授权的模块：`bookings`、`dispatch`、`finance`、`drivers`、`fleet`、`schedule`、`reports`、`fares`；以及被指定的分行 |

---

## 5. 司机端功能地图

底部五页：首页 / 讯息 / 订单 / 财务 / 我的。

- **首页**：右上角铃铛（通知）、上下班开关（上班时上报位置，App 在后台也继续）、认证提醒、SOS 紧急求助、**当前任务卡片**（见 3.6）、我的排班、今天的任务。
- **讯息**：通知、聊天、通话（同 3.10–3.12，只限本公司成员）。
- **订单**：
  - 只看到公司派给自己的任务，没有抢单池；
  - 推进行程状态；
  - 填写里程与费用（行程台账）。
- **财务**：自己的行程收入统计；提交费用报销（需要公司有 `finance_ledger`）。
- **我的**：顶部卡片（圆形头像、昵称、所属公司、ID，可修改 ID；点卡片进入个人资料）、认证（KYC、驾照与紧急联系人）、企业（加入 / 更换公司）、排班表（需要公司有 `driver_schedule`）、隐私（手机号查找开关 / 黑名单）、设置、权限管理、协议与联系我们、隐私与个人资料。

---

## 6. 平台管理员（途脉）功能

平台管理员 = `role = 'admin'` 且 `company_id` 为空。使用后台端 App。

- 入驻审核：通过 / 退回；设置试用天数（`review_company_application`）。
- 公司列表：续费（`extend_company_subscription`）、暂停、删除公司；手动新建公司；指定 / 撤销公司管理员。
- 订阅：处理变更申请，`apply_subscription`（套餐、年付 / 月付、增购、加购、定制月费）或 `reject_subscription_request`。
- 认证审核：企业资料、KYC、车辆。
- 订单：**只读**，不派单。
- 客服：「客服」页回复全部用户的官方客服会话；右上角「举报」处理聊天举报（已处理 / 驳回）。
- 合规（「合规」页）：
  - 资料当事人请求：按到期日排序，显示逾期；标记处理中 / 完成 / 驳回（驳回必须写原因，用户收到通知）；删除请求「执行注销」；
  - 资料外泄事件登记（`save_breach_incident`）：发现时间、涉及资料、人数、重大伤害、72 小时通报期限、通报专员 / 通知用户时间、处置措施、状态；记录不能删除；
  - 资料使用者与 DPO 设置（`update_privacy_contact`）；
  - 立即执行到期清理、处理待删除文件 / 账号队列。
- 运价查看。
- 全平台操作日志。
- 开通客户端「企业专属入口」：`customer_channel = 'invite_only'`，只有平台能改。
- 看不到司机位置。

---

## 7. 基础设施与第三方

| 项目 | 用途 | 位置 / 密钥 |
|---|---|---|
| Supabase（Postgres + Auth + Storage + Realtime） | 全部数据与权限 | 客户端只用 anon key |
| Edge Function `ocr-document` | 证件识别（Google Cloud Vision） | `GOOGLE_CLOUD_API_KEY`（Supabase Secrets） |
| Edge Function `places` | 地点搜索、周边地点 | 同上 |
| Edge Function `static-map` | 静态地图图片（聊天位置、桌面版定位页与司机轨迹） | 同上 |
| Edge Function `company-api` | 企业开放 API | 只校验 API 密钥哈希 |
| Edge Function `privacy-purge` | 注销收尾：删除存储文件、停用登录账号（只限平台管理员调用） | 函数内部用 service_role（不下发客户端） |
| pg_cron `purge-expired-data` | 每天清理超过保存期限的资料 | — |
| Google Maps SDK | 后台端实时地图（Android / iOS），桌面版用静态图 | App 内 Maps Key |
| Edge Function `trtc-usersig` | 通话进房凭证（UserSig + 不可猜的房间号），只给通话双方 | `TRTC_SDK_APP_ID` / `TRTC_SECRET_KEY`（Supabase Secrets） |
| 腾讯云 TRTC | 语音 / 视频通话的音视频传输（Android / iOS SDK 13.6） | 凭证由 `trtc-usersig` 签发，App 内无密钥 |
| Edge Function `push-dispatch` | 推送通知（FCM HTTP v1 / APNs），由数据库触发器经 pg_net 调用 | `FCM_SERVICE_ACCOUNT`、`APNS_*`（Supabase Secrets）；`x-push-secret` 存 `push_config` |
| Firebase Cloud Messaging / Apple APNs | Android / iOS 推送通道 | App 内只有 Firebase 公开标识 |
| Storage `verification` | 认证证件（私有） | — |
| Storage `chat` | 聊天附件（私有，单个 50MB） | — |
| GitHub Actions | CI 测试、iOS TestFlight、三端四平台安装包发布到 `downloads` 分支、官网部署（rsync） | 官网部署用 `OFFICIAL_SITE_*` Secrets |

支持的平台：iOS、Android、Windows、macOS（不做网页版）。第一阶段只发布后台端与司机端，客户端不发布。

---

## 8. 已知限制与待办

- 通话音视频只支持 Android / iOS；桌面版没有声音和画面。
- 上架注意：Google Play 对「后台位置」（`ACCESS_BACKGROUND_LOCATION`）和前台服务类型（位置、麦克风、相机）要求在 Play Console 填写申报并附演示视频；App Store 审核会看「始终允许位置」与后台模式的用途说明。
- 如需更严格的房间控制，可在腾讯云 TRTC 控制台开启「进房权限」并改为签发 PrivateMapKey（目前靠不可猜的房间号）。
- 聊天的位置页用静态地图图片，不能拖动（司机端没有地图 SDK）。
- 相册编辑只支持照片（旋转、正方形裁切），不支持视频编辑。
- 聊天文件上限暂定 50MB（原计划 2GB，需要更高的存储方案）。
- 离线待发讯息保存在本机（`ChatOutboxStore`），App 被关闭后重新打开会继续补发；附件内容读不回来的那条会被丢弃。
- 交付文件：根目录 `PLAN.md`、`DECISIONS.md`、`QA_REPORT.md`、`HANDOFF.md`、`project-brief.md`；`docs/` 另有隐私政策、用户协议、使用手册（正文从数据库导出）、部署说明、环境配置说明。
- 数据库：所有外键都有索引（迁移 `20261226000000_fk_indexes.sql`，测试 `fk_indexes_test.sql` 防止遗漏）。
- **上架准备**：
  - iOS 两端已有隐私清单 `PrivacyInfo.xcprivacy`（不跟踪；收集的资料只用于 App 功能），系统权限说明与 App 名称有中 / 英 / 马来三语（`en.lproj`、`ms.lproj` 的 `InfoPlist.strings`）；App Store Connect 的「App 隐私」问卷要按隐私清单填写。
  - Android 正式版（Google Play）：`release.yml` 在设置了上传密钥 Secrets 后打 `.aab`（见 `distribution/signing/README.md`），不混淆（与已真机验证的测试版一致）；Play 版不检查下载站新版本。
  - 桌面版 `.msi` / `.dmg` 还没有代码签名与苹果公证：Windows 会出现 SmartScreen 提示，macOS 需右键打开；正式发布需要购买 Windows 代码签名证书与 Apple Developer ID 证书。
- 腾讯云人脸核身（KYC 活体）：等腾讯云申请批准后接入。
- 生产环境已同步到迁移 `20261225000000_order_customer_contacts.sql`（2026-12-08），Edge Functions（`ocr-document`、`places`、`static-map`、`company-api`、`privacy-purge`、`trtc-usersig`、`push-dispatch`）已部署，pg_cron `purge-expired-data`、`purge-location-track`、`purge_chat_lifecycle` 已排程；推送后工作流「部署 Edge Functions」自动部署函数。
- 客户端（乘客端）：已有下单功能，但第一阶段不发布；以后只能做「企业专属入口」。
- 推送已在生产环境配置（2026-12-06：`push_config`、Edge Function `push-dispatch`、Supabase Secrets `FCM_SERVICE_ACCOUNT` / `APNS_*`、GitHub 变量 Firebase 标识与 `IOS_PUSH_ENABLED`）；旧安装包没有推送，需更新到之后的版本。来电推送是普通通知（未接 iOS CallKit / VoIP 推送），App 被系统杀掉时点通知进入 App 后再接听。
- 登录只有邮箱 + 密码，没有手机短信验证码。
- 聊天本机备份只是导出的文字记录，不能导回 App；卸载 App 会删除备份。
- 关闭同步讯息时，聊天记录只在本机：换手机、卸载或在另一台设备登录后，旧记录不会出现（与 WhatsApp 相同）。本机记录用 JSON 文件保存，单个会话非常大时读取会变慢。
- 视频、文件、语音满 3 个月只标记归档，不重新压缩（Edge Function 无法转码视频）；照片超过 12MB 或不是 JPEG / PNG 时保留原图。
- 单设备登录：被踢出的设备最多 1 分钟内退出（已签发的访问令牌在 1 小时内到期前仍可用于读取）。
- PDPA：政策 V1.3 需马来西亚律师审阅；DPO 需正式委任并向个人资料保护专员登记；与 Supabase / Google / 腾讯云的资料处理协议需存档（见 `docs/PDPA_COMPLIANCE.md` 第 4 节）。

---

## 9. 调整套餐时可以考虑的项目

以下功能目前**全部套餐都有**。如果落地后想差异化定价，可以考虑把它们移进套餐或做成加购（需要按第 1 节补数据库限制）：

- 聊天（单聊 / 群聊 / 跨公司联系）、附件容量上限、语音 / 视频通话时长；
- 后台实时地图 / 司机位置；
- CSV 导出；
- 操作日志保留时长；
- OCR 证件识别每日次数（现为每人每天 30 次）；
- 运价多城市 / 多币种；
- 企业自有文件（乘客 / 司机协议）。

另外，`excel_export` 与 `priority_support` 目前只在界面限制（🔒UI）。如果要严格收费，需要补数据库或服务端限制。

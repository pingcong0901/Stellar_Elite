# 途脉 Transit Pulse · 马来西亚 PDPA 合规说明

> 适用法律：《2010 年个人资料保护法》（Personal Data Protection Act 2010，PDPA）及《2024 年修订法》（Act A1727）。
> 修订分三批生效：2025-01-01、2025-04-01（跨境传输 s.129 等）、2025-06-01（DPO、外泄通报 s.12B、资料携带 s.43A）。
> 本文件是开发侧的对照表，**不构成法律意见**。上线前请马来西亚执业律师审阅第 4 节的事项和政策 V1.1 的补充条款。

## 1. 角色

| 角色 | 谁 | 说明 |
|---|---|---|
| 资料使用者（Data Controller） | Stellar Elite Enterprise（途脉平台） | 平台账号、KYC、聊天、平台自身运营的资料 |
| 资料使用者 | 各入驻运输公司 | 自己的司机、乘客、订单资料；途脉只提供软件 |
| 资料处理者（Data Processor） | 途脉（代运输公司处理）、Supabase（AWS 新加坡）、Google Cloud、腾讯云 TRTC、Google Firebase Cloud Messaging、Apple 推送通知服务（APNs） | 2024 修订后处理者也要遵守保安原则（s.9） |

## 2. 七项原则与修订条文 → 实现对照

| 要求 | 实现 | 位置 |
|---|---|---|
| 一般原则 / 同意（s.6） | 注册时勾选同意；政策改版后强制重新同意；同意记录保留 7 年不能改删 | `legal_documents`、`legal_consents`、`pending_legal_documents()` |
| 通知与选择原则（s.7） | 三语隐私政策（终端用户 / 后台）V1.3：资料项目与用途、谁能找到你、披露对象、跨境、保存期限、权利、外泄、DPO；官网由同一张表生成 | 迁移 `20261218000000_legal_v1_2.sql` / `20261219000100_legal_v1_3.sql`、`tools/official-site/gen_policies.py` |
| 披露原则（s.8） | 多公司隔离全靠 RLS；平台管理员看不到司机位置和用户之间的聊天；不做公开用户 / 企业目录 | 各迁移 RLS、`find_chat_user` |
| 保安原则（s.9） | 全部表 RLS；全部函数固定 `search_path`；`anon` 不能调用任何函数（`privacy_contact` 除外）；触发器函数不能直接调用；新函数默认不给 `anon`；证件 / 聊天附件放私有 bucket；service_role 只在 Edge Functions 内部；操作日志不可篡改 | `20261217000000_pdpa_compliance.sql` 第 1 节、`audit_log` |
| 保存原则（s.10） | 保存期限表（三语，公开可读）；每天自动清理到期资料；注销时删除非法定资料 | `data_retention_policies`、`purge_expired_data()`、pg_cron `purge-expired-data` |
| 资料完整原则（s.11） | 用户可自行修改资料；可提交更正请求 | `submit_privacy_request('correction')` |
| 查阅原则（s.12、s.30、s.34） | App 内导出本人全部资料（JSON）；查阅请求 21 天答复 | `export_my_data()`、`privacy_requests.due_at` |
| 撤回同意（s.38） | 撤回同意请求；注销账号 | `withdraw_consent`、`deletion` |
| 资料携带（s.43A，2025-06-01） | 机器可读的 JSON 导出；携带请求 | `export_my_data()`、`portability` |
| 外泄通报（s.12B，2025-06-01） | 外泄事件登记簿：发现时间、72 小时通报期限、通报专员 / 通知当事人时间、处置；不能删除 | `data_breach_incidents`、`save_breach_incident()`、后台「合规」页 |
| DPO（s.12A，2025-06-01） | DPO 联系方式在 App 内与政策内公开、可由平台更新 | `platform_settings`、`privacy_contact()`、`update_privacy_contact()` |
| 跨境传输（s.129，2025-04-01） | 政策中披露存放地（AWS 新加坡 ap-southeast-1）与第三方；依据：同意 + 履行合同所需 + 接收方有同等保护 | 政策 V1.1、`platform_settings.data_location` |
| 敏感资料 | 不收集生物特征（人脸核身未接入；接入前需更新政策并取得明确同意）；MyKad 号码只用于 KYC，放 RLS 保护表与私有 bucket | `kyc_profiles`、bucket `verification` |

## 3. 资料保存期限（摘要，完整见 `data_retention_policies`）

| 资料 | 期限 | 依据 |
|---|---|---|
| 订单 / 行程 / 财务 | 7 年 | 1967 年所得税法 s.82（公共裁决 4/2000）、2016 年公司法 s.245 |
| 操作日志、同意记录、权利请求 | 7 年 | 举证与合规记录 |
| 账号资料、KYC | 账号存续期间；注销后匿名化 / 删除 | PDPA s.10 |
| 头像与微信号 | 账号存续期间；换头像时旧图删除，注销时一并删除 | PDPA s.10 |
| 聊天讯息与附件（关闭同步讯息，默认） | 服务器只中转：送达满 24 小时删除，30 天未送达也删除；记录只存在用户设备 | 最少保存（PDPA s.10） |
| 聊天讯息与附件（开启同步讯息 / 客服会话） | 3 个月后压缩，6 个月软删除（可申请恢复），9 个月永久删除；注销时删除本人发送的 | PDPA s.10 |
| 通知 | 关闭同步数据：30 天；开启：6 个月软删除，9 个月永久删除 | 最少保存 |
| 登录设备与个人设置 | 账号存续期间；换设备时覆盖，关闭同步数据时删除设置，注销时删除 | PDPA s.10 |
| 本机聊天记录与聊天备份 | 只存在用户本人设备的 App 私有目录，不上传、平台无法读取；卸载 App 时随之删除 | 用户自行控制 |
| 司机实时位置 | 只在上班时；下班清除，超过 1 天自动清除 | 最少收集 |
| 司机行驶轨迹（`driver_location_points`） | 只在上班时记录（每 15 秒最多一点），最长 3 天，每小时清理；注销时删除；只有所属企业后台可读 | 最少收集；政策 V1.5 |
| 司机出勤记录（`driver_attendance`） | 7 年（注销后匿名保留） | Employment Act 1955 s.61；Companies Act 2016 s.245 |
| 司机紧急联系人（号码、关系） | 司机本人填写；注销时删除 | 用工所需；政策 V1.5 |
| 通话记录 | 2 年 | 争议处理 |
| 聊天查找记录 / 计数 | 90 天 / 30 天 | 防滥用 |

## 4. 需要人工完成的事项（代码做不到）

1. **律师审阅**：政策 V1.3（V1.2 的 12 份，其中 5 份已升 V1.3）（中 / 英 / 马来）与本对照表，特别是控制者 / 处理者划分、跨境依据、保存期限。
2. **委任 DPO**：按个人资料保护专员（JPDP）的 DPO 指引正式委任，并在规定期限内向专员登记 DPO 联系方式；然后在后台「合规 → 资料使用者与 DPO」填入 DPO 姓名、邮箱、电话。
3. **资料处理协议（DPA）存档**：Supabase DPA、Google Cloud DPA、腾讯云 TRTC（已接入）、Google Firebase（推送，适用 Google Cloud / Firebase 数据处理条款）、Apple（APNs，适用 Apple Developer Program License Agreement）——下载签署版本并存档。
4. **外泄应对流程**：指定负责人；发现后 72 小时内通报专员，可能造成重大伤害时尽快通知当事人；全部记录在「合规 → 资料外泄事件登记」。
5. **与入驻企业的协议**：确认企业服务协议中写明企业是其司机 / 乘客资料的资料使用者、途脉是处理者，并约定处理者义务（已在平台政策中，需律师确认）。
6. **Supabase 设置**：考虑开启 Auth「泄露密码保护」（需付费方案）；定期查看 Security Advisor。
7. **每年复查**：保存期限、第三方清单、政策版本。

## 5. 运维

- 平台管理员处理删除请求：后台「合规 → 资料当事人请求 → 执行注销」，先核实申请人身份（列表显示邮箱、手机号、用户号）。执行后会自动调用 `privacy-purge` 删除文件并停用账号；失败的留在队列，可在「资料使用者与 DPO」页点「处理待删除文件 / 账号」重试。
- 到期清理每天 03:17（UTC）自动执行；也可以手动执行。
- 新增个人资料字段或表时：同步更新 `export_my_data()`、`process_account_deletion()`、`data_retention_policies`、`purge_expired_data()`（CLAUDE.md 规则）。

## 6. 参考来源

- Lexology：Malaysia PDPA 2024 修订概述 — https://www.lexology.com/library/detail.aspx?g=8cec8a2a-
- Mayer Brown：From legislative reform to practical implementation（2025-07）— https://www.mayerbrown.com
- Data Protection Report：New horizons for Malaysia's PDPA（2025-01）— https://www.dataprotectionreport.com/2025/01/
- Linklaters Data Protected：Malaysia — https://www.linklaters.com/insights/data-protected/data-protected---malaysia
- LHDN 公共裁决 4/2000（记录保存）— https://www.hasil.gov.my/wp-content/uploads/PR4_2000_Rev.pdf
- 2016 年公司法 s.245（会计记录保存）

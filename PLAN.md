# 项目计划（PLAN）

## 目标
为马来西亚旅游运输公司提供车队数字化 SaaS：订单台账、自主调度、司机人事、车辆车队、行程台账、营运报表。途脉只卖软件（按月 / 年收服务费），不提供客运、不派单、不代收车费。

## 平台与范围
- 第一阶段发布：**后台端**（企业老板、管理者、平台管理员）与**司机端**；客户端（乘客）代码保留、暂不发布。
- 每端都是原生 App：iOS、Android、Windows、macOS（不做网页版）。

## 技术选型
| 层 | 选择 | 原因 |
|---|---|---|
| App | Kotlin Multiplatform + Compose Multiplatform | 一套代码出四个平台的原生 App；iOS 关键控件用 UIKit 原生 |
| 后端 | Supabase（Postgres + Auth + Storage + Realtime + Edge Functions） | 权限全部用 RLS / RPC 在数据库强制，客户端只拿 anon key |
| 音视频 | 腾讯云 TRTC | 马来西亚与中国用户都可用 |
| 推送 | FCM / APNs，经 Edge Function `push-dispatch` | 推送文字不含聊天正文 |
| 发布 | GitHub Actions → TestFlight、下载站（`downloads` 分支）、Google Play AAB | 推送即发布 |

## 数据模型（概要）
45 张表，核心为：`companies`（租户、套餐）→ `profiles`（用户与角色）→ `drivers` / `vehicles` → `orders`（订单与状态机）→ `order_status_logs`；另有认证（`kyc_profiles`、`verification_documents`）、聊天（`conversations`、`chat_messages`、`calls`）、合规（`legal_documents`、`privacy_requests`、`data_breach_incidents`）。字段清单见 `docs/FEATURES.md` 与迁移文件。

## 页面
约 90 个界面，清单与功能地图见 `docs/FEATURES.md` 第 4–6 节。

## 主要流程
1. 企业入驻 → 资料与 KYC 自动检测 → 平台审核 → 14 天试用 → 线下付款开通套餐
2. 录单 → 派车（`assign_booking`）→ 司机执行（出发 / 到达 / 上车 / 送达）→ 行程台账 → 收款 → 报表
3. 聊天 / 通话 / 通知；隐私请求、注销、资料到期清理（PDPA）

## 里程碑
| 阶段 | 内容 | 状态 |
|---|---|---|
| 1 | 多公司、订单、车队、人事、报表 | ✅ |
| 2 | 认证、套餐与配额、排班、报销 | ✅ |
| 3 | 进阶报表、部门、权限、进阶财务、多分行、开放 API | ✅ |
| 4 | 聊天、通话、推送、PDPA 合规、单设备登录 | ✅ |
| 5 | iOS 原生界面、上架准备、交付文档 | ✅（本次） |
| 6 | 商店上架、律师审阅、人脸核身、短信登录 | 待负责人提供资源 |

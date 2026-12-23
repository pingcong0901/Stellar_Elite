# 交付说明（HANDOFF）

最后更新 2026-12-23。

## 交付了什么、在哪里
| 内容 | 位置 |
|---|---|
| 全部源代码（三端 App、共用业务、界面组件） | `apps/`、`shared/` |
| 数据库迁移与测试 | `supabase/migrations/`（29 个）、`supabase/tests/`（25 个） |
| 服务器端函数 | `supabase/functions/`（7 个 Edge Functions） |
| 自动发布 | `.github/workflows/`（TestFlight、安装包、Play 上架包、官网、函数部署、CI） |
| 文档 | `docs/`：功能清单 `FEATURES.md`、架构 `ARCHITECTURE.md`、合规 `PDPA_COMPLIANCE.md`、隐私政策、用户协议、使用手册、部署说明、环境配置说明 |
| 交付文件 | `PLAN.md`、`DECISIONS.md`、`QA_REPORT.md`、`project-brief.md`、本文件 |
| 安装包 | 下载站（`downloads` 分支自动同步）与 TestFlight |

## 怎么运行
- 本机：见 `README.md`「快速开始」（复制 `local.properties.example` → 填 Supabase 地址与公开密钥 → `./gradlew :apps:admin:app:run`）。
- 测试版：iPhone 用 TestFlight；Android / Windows / Mac 从下载站安装。
- 没有演示账号：正式库不建演示账号；需要试用时注册一家测试公司，或由平台管理员在后台查看。

## 完成情况
- **已完成**：后台端与司机端全部功能（约 90 个界面，见 `docs/FEATURES.md`）、四个套餐与加购 / 配额、认证与冻结、聊天 / 通话 / 推送、PDPA 合规、单设备登录、iOS 原生界面、上架准备（隐私清单、三语权限说明、Play 上架包流程）。
- **部分完成**：客户端（乘客端）有下单功能但第一阶段不发布；桌面版通话没有声音和画面。
- **不在范围**：网页版、App 内收款、公开的企业目录或撮合。

## 待负责人决定 / 提供
| # | 事项 | 为什么需要 | 是否阻塞 |
|---|---|---|---|
| 1 | 同意在正式数据库执行 `20261226000000_fk_indexes.sql` | 补外键索引（只建索引，不改数据） | 否 |
| 2 | Google Play 开发者账号 + 上传密钥（填 GitHub Secrets） | Android 上架 | 阻塞 Play 上架 |
| 3 | App Store Connect 商店资料、截图、隐私问卷 | iOS 上架 | 阻塞 App Store 上架 |
| 4 | Windows 代码签名证书、Apple Developer ID 证书 | 桌面版去掉安全警告 | 否 |
| 5 | 马来西亚律师审阅政策；正式委任 DPO 并登记 | PDPA 合规 | 否（正式运营前需完成） |
| 6 | 腾讯云人脸核身审批 | KYC 活体检测 | 否 |
| 7 | 短信服务商 | 手机验证码登录 | 否 |

## 自测结果
详见 `QA_REPORT.md`：编译、75 个单元测试、全部数据库测试、干净副本构建、密钥扫描、RLS 检查都通过；界面流程未在真机逐项走查（环境限制），建议按 `docs/user-manual.md` 的步骤表在测试版上走一遍。

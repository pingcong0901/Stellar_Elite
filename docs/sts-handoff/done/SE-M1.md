# SE-M1 完成记录

PR: https://github.com/pingcong0901/Stellar_Elite/pull/2
分支: claude/gracious-dijkstra-1yquyi
需求来源: Issue #1（无任务单文件）

## 做了什么
- 数据库：4 个迁移（`supabase/migrations/20261222000001~4`），12 张 `se_` 表全部开 RLS；订单状态机（含后台用的 `pending`）、派单 / 改派 / 撤回 / 取消 / 收款 / 报销审核 / 司机状态推进 / 打卡 / 位置上报 RPC；审计日志；私有凭证 bucket `se_receipts`。没有删除类操作，没有引用 `sts_*` / `so_*`。
- Edge Function `se-admin-users`：开通 / 停用 / 重置账号。
- 共用包 `packages/shared`：状态机、联系与导航链接、MYR、到期提醒、计价估算、财务汇总、司机收入、CSV、三语文案。
- 运营后台 `apps/admin`：订单与调度、时间轴、司机 / 车辆档案与到期提醒、排班与在岗看板、财务台账与 CSV、计价规则、后台账号、审计日志；三语；角色由 RLS 强校验。
- 司机端 `apps/driver`：登录（仅后台开通账号）、我的派单与当前行程卡片、拨号 / WhatsApp、Google / Apple / Waze 导航、状态推进、上下班打卡与前台位置上报、费用上报与凭证、历史行程与收入；三语、MYR。
- iOS：Team `77LZWATM28` 自动签名、默认 Bundle ID（可用环境变量覆盖）、`PrivacyInfo.xcprivacy`、`ExportOptions.plist`、`ios-testflight.yml`（Secrets 缺失时跳过上传）；另加通用 `ci.yml`。

## 怎么验证
- `npm ci && npx tsc -p tsconfig.json && npx vitest run`
- `scripts/db-test.sh`（需要本机 Postgres 15+）
- `cd apps/admin && npm ci && npx tsc --noEmit && npx next build`
- `cd apps/driver && npm ci && npx tsc --noEmit && npx expo export --platform ios`
- 测试结果：
  - 单元测试 21/21 通过
  - 数据库与 RLS 测试 94/94 断言通过
  - 后台类型检查通过、静态构建成功、登录页在浏览器中渲染与三语切换正常
  - 司机端类型检查通过、iOS JS 打包成功、`expo prebuild` 生成的工程签名与隐私清单正确
  - **未测试**：连真实 Supabase 的端到端流程（目标项目待确认，开发阶段不写线上）；司机端真机 / 模拟器运行、Xcode 编译、TestFlight 上传（本环境无 macOS）；Edge Function 在 Deno 上运行；GitHub Actions 工作流（随 PR 首次运行）

## 新增依赖
- 见 PR #2「新增依赖」表（supabase-js 2.119.2、next 15.5.29、react 19.2.9、tailwindcss 4.1.18、expo 58.0.24、react-native 0.88.1、expo-location 58.0.21、expo-image-picker 58.0.10、expo-localization 58.0.5、expo-status-bar 58.0.5、react-native-safe-area-context 5.11.1、async-storage 2.2.0、react-native-url-polyfill 2.0.0、vitest 3.2.7、typescript 5.9.3 及类型包）

## 遗留问题
- **Supabase 目标项目待老板确认**（Issue #1 与 CLAUDE.md / 项目笔记的写法冲突），确认前不能走 `待上线`。
- 司机端目前能看到订单金额；若司机不应看到客户报价，需要另加司机结算字段。
- 位置上报只在 App 前台且在班时进行；后台持续定位留到后续里程碑。
- 后台列表没有接 Supabase Realtime，看板每 30 秒轮询；订单页需手动刷新。
- 第一个管理员账号需要老板在 Supabase 控制台建 auth 用户后，手工插入一条 `se_profiles`（role = admin）；之后的账号都可在后台开通。
- Android 只做了配置与 JS 打包层面的兼容，没有构建 / 发布流水线。

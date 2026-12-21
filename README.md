# Stellar_Elite · 星域臻旅

星域科技（STELLAR TECH STUDIO）**自营专属**的旅游与包车调度系统：司机端 + 运营后台 + Supabase 后端。

| 目录 | 内容 |
|---|---|
| `supabase/migrations/` | 数据库迁移（全部 `se_` 前缀，100% RLS） |
| `supabase/functions/se-admin-users/` | Edge Function：后台开通 / 停用 / 重置账号 |
| `supabase/tests/` | 数据库与 RLS 测试（本地临时 Postgres） |
| `packages/shared/` | 共用 TypeScript：类型、订单状态机、三语文案、财务汇总、CSV |
| `apps/admin/` | 运营后台（Next.js 静态站 + Tailwind） |
| `apps/driver/` | 司机端（Expo / React Native，iOS 优先，兼顾 Android） |

## 本地开发

```bash
npm ci && npx vitest run          # 共用包、Edge Function 规则单元测试
scripts/db-test.sh                # 迁移 + RLS 测试（需要本机 Postgres 15+）

cd apps/admin && npm ci           # 运营后台：复制 .env.example 为 .env.local 后
npx next dev

cd apps/driver && npm ci          # 司机端：复制 .env.example 为 .env 后
npx expo start
```

配置一律走环境变量 / GitHub Secrets，仓库里不放任何密钥。开发流程见 `CLAUDE.md` 与 `docs/sts-handoff/`。

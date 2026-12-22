# 途脉官网（首页 + 政策中心）

线上：https://www.app.stellarelite-xingyuzhenlv.com （服务器目录 `/var/www/app.stellarelite-xingyuzhenlv.com`）

| 文件 | 线上路径 | 说明 |
|---|---|---|
| `index.html` | `/index.html` | 首页（中 / 英 / 马来三语，内置切换） |
| `official/consent.js` | `/official/consent.js` | Cookie 提示（只用必要 Cookie） |
| `policies/cookie-policy.html`、`policies/platform-privacy.html` | 同名 | 旧网址跳转页 |
| `policies/**` 其余页面 | `/policies/` | **不入库**，部署时由 `tools/official-site/gen_policies.py` 从数据库 `legal_documents` 生成 |

`/official/` 里的图片（logo、favicon）和 `/client/ /driver/ /admin/ /files/ /assets/` 只在服务器上，部署不会动它们。

## 部署

推送到开发分支（改到 `official-site/`、`tools/official-site/` 或 `supabase/migrations/`）后，`.github/workflows/official-site.yml` 会自动：
1. 从线上数据库生成三语政策中心；
2. 用 rsync 同步 `index.html`、`official/consent.js`、`policies/` 到服务器；
3. 把旧备份、旧占位政策等移到服务器的 `~/official-site-archive/`（不删除）。

也可以在 GitHub 的 Actions 页面手动运行「部署官网」。需要的 Secrets 见工作流文件开头。

## 改政策

不要直接改 HTML：新增迁移修改 `legal_documents`（三语、升级 `version`）→ 上线生产库 → 推送，官网会自动更新。

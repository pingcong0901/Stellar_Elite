# 部署说明

最后更新 2026-12-23。途脉由四部分组成：Supabase 后端（数据库 + Auth + Storage + Edge Functions）、原生 App（iOS / Android / Windows / macOS）、下载站、官网。全部配置项见 `docs/env-setup.md`。

## 1. 前置条件

| 项目 | 版本 / 说明 |
|---|---|
| JDK | 17 以上（推荐 21） |
| Android SDK | Platform 37.2 |
| Xcode | 26（只在打 iOS 时需要，GitHub Actions 已自动处理） |
| Supabase CLI | 最新版（部署数据库与函数） |
| Postgres | 16（本地跑数据库测试） |
| 账号 | Supabase、GitHub、Apple Developer、Google Cloud（Vision / Maps）、腾讯云 TRTC、Firebase；上架 Android 另需 Google Play 开发者账号 |

## 2. 部署步骤（按顺序）

### 2.1 数据库
1. 新建 Supabase 项目，区域建议新加坡（与隐私政策的跨境说明一致）。
2. 本地先跑一遍数据库测试（命令见 `README.md`「测试」），全部 `PASSED` 再上线。
3. 执行迁移：
   ```bash
   supabase link --project-ref <项目 ref>
   supabase db push          # 按文件名顺序执行 supabase/migrations/ 下尚未执行的迁移
   ```
4. 存储桶 `verification`、`chat`、`avatars` 由迁移自动创建（全部私有），不要在控制台手动建。
5. 迁移会自动启用 `pg_cron`、`pg_net` 并排程定时清理（`purge-expired-data`、`purge-chat-lifecycle`、`purge-location-track`）；执行时如果出现「pg_cron / pg_net 不可用」的提示，先在 Supabase → Database → Extensions 启用，再重新执行提示所在的那段排程语句。可用 `select jobname, schedule from cron.job;` 确认。
6. 创建第一个平台管理员：见 `README.md` 第 3 步。**正式环境不要创建演示账号**。

> 本项目**没有演示种子数据**：所有测试数据都在 `supabase/tests/*.sql` 的事务里临时建立、跑完回滚，不会进入正式库。

### 2.2 Edge Functions
1. 在 Supabase → Edge Functions → Secrets 设置第 4 节的密钥。
2. 部署（推送到 GitHub 后 `supabase-functions.yml` 自动部署；手动部署如下）：
   ```bash
   for f in ocr-document places static-map company-api privacy-purge push-dispatch trtc-usersig; do
     supabase functions deploy $f --project-ref <项目 ref>
   done
   ```
3. 推送：在 `push_config` 写入 push-dispatch 的地址与随机校验串（见 `docs/env-setup.md` 第 5 节）。

### 2.3 App
1. 在 GitHub 仓库设置 Variables / Secrets（`docs/env-setup.md` 第 2、3 节）。
2. 推送到开发分支 `claude/gifted-johnson-vxaodn` 后自动执行：
   - `ios.yml`：打包司机端、后台端并上传 TestFlight；
   - `release.yml`：打包 Android APK（测试版）、Windows `.msi`、macOS `.dmg`，发布到 `downloads` 分支；设置了上传密钥时另打 Google Play `.aab`（在该次运行的 Artifacts 下载）。
3. App Store / Google Play 上架：在各自后台填写商店资料与隐私问卷后提交审核（见 `docs/FEATURES.md` 第 8 节「上架准备」）。

### 2.4 下载站与官网
- 下载站：服务器一次性配置见 `distribution/README-DEPLOY.md`，之后每分钟自动同步 `downloads` 分支。
- 官网：`official-site/` 推送后由 `official-site.yml` 自动 rsync 到服务器；政策页由 `tools/official-site/gen_policies.py` 从数据库生成。

## 3. 验证部署

| 检查 | 方法 | 预期 |
|---|---|---|
| 迁移已全部执行 | Supabase → Database → Migrations，与 `supabase/migrations/` 对比 | 最新一条为仓库里最新的迁移文件 |
| 安全建议 | Supabase → Advisors → Security | 没有新的错误级问题 |
| 函数正常 | Supabase → Edge Functions → Logs | 调用返回 2xx，无启动错误 |
| App 能登录 | 安装最新版，用平台管理员账号登录 | 进入后台首页，能看到公司分页 |
| 推送 | 给测试账号发一条讯息 | 手机收到推送（文字不含讯息正文） |
| 下载站 | 打开下载站 `version.json` | 构建号等于最新提交数 |

## 4. 回滚

- **App**：下载站只保留最新一版。回滚时在 GitHub Actions 对旧提交重新运行「发布安装包」，或 `git revert` 有问题的提交后推送；TestFlight 可在 App Store Connect 停止测试有问题的构建。
- **Edge Functions**：`git revert` 后推送会自动重新部署，或手动 `supabase functions deploy` 旧版本代码。
- **数据库**：迁移不能直接撤销。新增一个反向迁移修正（不要修改已执行的迁移）；涉及删除数据的操作必须先备份（Supabase → Database → Backups）并经负责人批准。

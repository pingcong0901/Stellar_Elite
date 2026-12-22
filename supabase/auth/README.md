# Supabase 登录与邮件配置

这些设置不在数据库迁移里，而是通过 Supabase Management API（`PATCH /v1/projects/{ref}/config/auth`）或控制台修改。

| 项目 | 值 |
| --- | --- |
| Site URL | `https://www.app.stellarelite-xingyuzhenlv.com` |
| Redirect URLs | `/reset-password`、`/email-confirm`（含末尾 `/` 的写法） |
| 发件人 | `noreply@stellarelite-xingyuzhenlv.com`，名称“途脉 Transit Pulse”（Maileroo SMTP） |

- `email_templates.json`：确认邮箱、重置密码、更换邮箱三种邮件的标题与正文（中 / 英 / 马来三语同一封）。
  Supabase 免费版必须先配置自定义 SMTP 才允许改模板，配置好 SMTP 后再 PATCH 这个文件。
- 落地页源码在 `distribution/download-site/reset-password/`、`email-confirm/`，随下载站一起发布。
- App 里的回跳地址常量在 `shared/core/.../data/AuthRepository.kt`（`RESET_PASSWORD_URL`、`EMAIL_CONFIRM_URL`）。
- SMTP 正常后再打开邮箱确认（`mailer_autoconfirm = false`）并调高 `rate_limit_email_sent`。
- SMTP 密码只在 Supabase 控制台填写，不入库。

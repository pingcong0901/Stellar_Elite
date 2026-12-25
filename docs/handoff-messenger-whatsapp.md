# 交接说明：Messenger 与 WhatsApp（新会话用）

更新日期：2026-12-25
适用主页：Stellar Tech Studio（Facebook 公共主页 ID：1354223407770977）

## 分工

- **本会话（当前）**：负责 Facebook 主页、Instagram 的内容发布与数据查看。
- **新会话**：负责 Messenger 与 WhatsApp 的接入、消息查看与回复。

## 凭证与环境

- Meta Graph API 凭证已保存在环境 `STELLAR_TECH_STUDIO` 中（域名 `graph.facebook.com`，系统用户令牌）。
  - 同一环境下的新会话会自动使用这份凭证，**不需要重新粘贴令牌**。
  - 令牌值不写在本文件中，也不要贴到聊天里。
- 网络白名单已加入 `www.facebook.com`（仅用于打开公开页面）。
- 访问主页令牌的方式：用系统用户令牌请求 `GET /1354223407770977?fields=access_token`，返回的即为主页令牌。只在当次操作中使用，不要保存到文件。

## 当前状态（已验证）

| 渠道 | 状态 | 验证方式 |
|---|---|---|
| Facebook 主页 | 可读取 | 读取页面信息、帖子、近 28 天页面级数据 |
| Instagram | 已关联，可读取 | 页面字段 `instagram_business_account` 返回 `@stellar_tech_studio` |
| Messenger | 收件箱可读取 | `GET /1354223407770977/conversations` 返回会话列表（仅列表，未读取内容） |
| WhatsApp | **未连通** | `GET /me/businesses` 返回空，没有可访问的 Business 账号 |

## 待办：Messenger

1. 确认令牌具备 `pages_messaging` 权限（发送与读取会话需要）。
   - 查询方式：在 Graph API Explorer 或 Meta 后台的「应用 → 权限」中确认。
2. 读取会话内容前，先与用户确认范围（例如只看最近 24 小时未回复的会话）。
3. 回复消息前必须经用户审核，不要自动回复。
4. 注意：客户消息属于个人信息，不在文件或日志中保存内容，只保存处理结果。

会话 ID 参考（来自列表，仅作定位用）：
- `t_881539538385738`（今天有更新）
- `t_1434824475162104`（2026-12-08）

## 待办：WhatsApp

1. 在 Meta Business Suite（business.facebook.com）确认 WhatsApp Business 账号是否已创建，并添加到 **Stellar Elite Holdings Group**。
2. 为系统用户添加 WhatsApp 资产，并授予 `whatsapp_business_management`、`whatsapp_business_messaging` 权限。
3. 重新生成系统用户令牌，确认包含上述权限，然后更新到环境凭证中（通过安全表单，不在聊天中粘贴）。
4. 验证方式：`GET /me/businesses` 应返回至少一个 Business ID，再请求 `GET /{business_id}/owned_whatsapp_business_accounts`。
5. WhatsApp 对外发送消息有模板和 24 小时窗口限制，发送前先确认规则。

## 注意事项

- 所有对外操作（发送消息、回复、删除、隐藏）必须先给用户看内容，确认后再执行。
- 不要在本文件、代码或聊天中写入任何令牌、密钥或密码。
- 遇到权限错误（如 `(#100)` 或 `OAuthException`）时，先确认权限范围，不要尝试绕过。
- 这份文件仅记录状态和步骤，不包含客户数据。

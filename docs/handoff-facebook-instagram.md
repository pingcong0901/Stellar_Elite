# 交接说明：Facebook 主页与 Instagram（新会话用）

更新日期：2026-12-25
账号：Stellar Tech Studio

## 你的职责范围

- Facebook 公共主页（Stellar Tech Studio）的内容发布、帖子数据查看、评论互动。
- Instagram 账号 @stellar_tech_studio 的内容发布与数据查看。
- **不负责** Messenger 与 WhatsApp，这两项见 `docs/handoff-messenger-whatsapp.md`。
- **不负责** TikTok（通过 Windsor 连接器，当前为试用版，见下文）。

## 基本信息（非机密）

| 项目 | 值 |
|---|---|
| Facebook 主页 ID | 1354223407770977 |
| Facebook 主页名称 | Stellar Tech Studio |
| Instagram 业务账号 ID | 17841411523685703 |
| Instagram 用户名 | @stellar_tech_studio |
| Meta 业务账号 | Stellar Elite Holdings Group |

## 凭证与环境

- Meta Graph API 凭证（系统用户令牌）已保存在环境 `STELLAR_TECH_STUDIO` 中，域名 `graph.facebook.com`。新会话在同一环境下会自动使用，**不需要重新粘贴**。
- 令牌值不写入任何文件、代码或聊天。
- 需要主页令牌时：用系统用户令牌请求 `GET /1354223407770977?fields=access_token`。只在当次操作中使用，不保存。
- 网络白名单已包含 `www.facebook.com`（仅用于打开公开页面）。

## 当前状态

| 能力 | 状态 | 说明 |
|---|---|---|
| 读取 Facebook 主页信息 | ✅ 已验证 | 最近一次显示 22 位粉丝 |
| 读取主页帖子 | ✅ 已验证 | 能取到最近帖子列表 |
| 读取主页页面级数据 | ✅ 已验证 | 近 28 天的浏览量、触达、互动、关注 |
| 读取单条帖子互动 | ⚠️ 异常 | 单帖的反应、评论、分享均显示 0，与页面级数据不一致，原因未查清 |
| Instagram 关联与基本信息 | ✅ 已验证 | 1 位粉丝 |
| **发帖（Facebook）** | ❌ 未验证 | 还没有调用过写入接口，不确定令牌是否包含 `pages_manage_posts` |
| **发帖（Instagram）** | ❌ 未验证 | 需要 `instagram_content_publish` 权限，图片或视频需要公开可访问的网址 |
| Windsor 的 Facebook 连接器（facebook_organic） | ❌ 未连接 | 目前只连了 TikTok，Facebook 暂走直接 API |

## 待办（按顺序）

1. **测试 Facebook 发帖权限**
   - 先发私密测试内容（或只调用权限检查接口），不公开发布。
   - 发布前把内容给用户看，用户确认后再执行。
   - 如果报权限错误，记录错误信息，不要尝试绕过。
2. **查清单条帖子互动为 0 的原因**
   - 检查令牌的读取权限范围，确认是否缺少相关读取权限。
3. **测试 Instagram 发帖权限**
   - 确认是否已授予 `instagram_content_publish`。
   - 图片或视频需要先放在公开网址上，再发布。
4. **（可选）决定是否把 Facebook 接入 Windsor**
   - Windsor 目前是试用版，只能读取最近 30 天数据。是否付费需要用户决定。

## 发布规则

- **所有对外发布（帖子、评论回复、隐藏或删除评论）必须先经用户审核**，用户确认后再执行。
- 发布内容不得包含客户个人信息、报价金额、合同条款、账号密码或 API 密钥。
- 若要发布视频或促销内容，先确认是否涉及商业推广披露要求，以及音乐和素材的版权。
- 文案语言：中文为主，视受众加入英文或马来文。
- 不做刷量、虚假互动、批量自动私信或群发评论，不批量注册账号，不用爬虫抓取平台数据。

## 注意事项

- 遇到 `(#100)` 或 `OAuthException` 类错误，先确认权限范围，不要尝试绕过。
- 如果需要切换到其他主页，先确认与用户一致。
- 本文件只记录状态和步骤，不包含任何令牌、密钥、密码或客户数据。

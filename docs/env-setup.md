# 环境配置说明

最后更新 2026-12-23。途脉是 Kotlin Multiplatform 原生 App，没有网页服务器，所以本机用 `local.properties`（模板 `local.properties.example`）代替常见的 `.env`；发布时的配置放在 GitHub 仓库的 Variables / Secrets，服务器端密钥放在 Supabase Edge Function Secrets。

**原则**：App 里只能有公开值（Supabase anon key、Firebase 公开标识、限定包名的地图 Key）。任何密钥（service_role、Google Cloud API Key、TRTC 密钥、推送证书、签名密钥）都**不能**进代码、`local.properties` 或安装包。

## 1. 本机开发（`local.properties`，已被 git 忽略）

| 名称 | 用途 | 示例 | 密钥？ | 从哪里拿 |
|---|---|---|---|---|
| `sdk.dir` | Android SDK 路径 | `/Users/me/Library/Android/sdk` | 否 | Android Studio 自动写入 |
| `supabase.url` | Supabase 项目地址 | `https://abcd.supabase.co` | 否（公开） | Supabase 控制台 → Project Settings → API |
| `supabase.anonKey` | Supabase 公开密钥（anon / publishable） | `eyJ...`（示例省略） | 否（公开，权限靠 RLS） | 同上 |
| `maps.androidKey` | 后台端 Android 定位页的 Google 地图 Key（可选） | `AIza...`（示例省略） | 半公开（必须在 Google 控制台限定包名 + 签名指纹） | Google Cloud 控制台 → Maps SDK for Android |

```bash
cp local.properties.example local.properties   # 再填上面的值
```

## 2. GitHub 仓库 Variables（公开值，Settings → Secrets and variables → Actions → Variables）

| 名称 | 用途 | 使用的工作流 |
|---|---|---|
| `SUPABASE_URL` / `SUPABASE_ANONKEY` | 打包进 App 的 Supabase 地址与公开密钥（**必填**，缺了发布直接失败） | release.yml、ios.yml、ci.yml |
| `APPLE_TEAM_ID` | 苹果开发者团队 ID | ios.yml |
| `IOS_PUSH_ENABLED` | 设为 `true` 时 iOS 打开推送权限（需要 APNs 已配置） | ios.yml |
| `FIREBASE_API_KEY` / `FIREBASE_PROJECT_ID` / `FIREBASE_SENDER_ID` / `FIREBASE_DRIVER_APP_ID` / `FIREBASE_ADMIN_APP_ID` | Android 推送（Firebase 公开标识；不设置则不启用推送） | release.yml |
| `IOS_URL_DRIVER` / `IOS_URL_ADMIN` / `IOS_URL_PASSENGER` | 下载站 iPhone 按钮跳转的 TestFlight / App Store 链接（可选） | release.yml |

## 3. GitHub 仓库 Secrets（密钥，Settings → Secrets and variables → Actions → Secrets）

| 名称 | 用途 | 使用的工作流 | 说明 |
|---|---|---|---|
| `APP_STORE_CONNECT_KEY_ID` / `APP_STORE_CONNECT_ISSUER_ID` / `APP_STORE_CONNECT_API_KEY` | 上传 TestFlight | ios.yml | 见 `distribution/ios/README.md`；缺少时只做编译检查 |
| `MAPS_API_KEY_ANDROID` / `MAPS_API_KEY_IOS` | 后台端定位页 Google 地图 | release.yml、ios.yml | 在 Google 控制台限定包名 / Bundle ID |
| `SUPABASE_ACCESS_TOKEN` | 自动部署 Edge Functions | supabase-functions.yml | Supabase → Account → Access Tokens；缺少时跳过 |
| `UPLOAD_KEYSTORE_BASE64` / `UPLOAD_KEYSTORE_PASSWORD` / `UPLOAD_KEY_ALIAS` / `UPLOAD_KEY_PASSWORD` | Google Play 上架包签名 | release.yml | 见 `distribution/signing/README.md`；缺少时跳过 |
| `OFFICIAL_SITE_HOST` / `_PORT` / `_USER` / `_PATH` / `_SSH_KEY` | 官网自动部署（rsync） | official-site.yml | 服务器部署用户的 SSH 私钥 |

## 4. Supabase Edge Function Secrets（Supabase 控制台 → Edge Functions → Secrets）

| 名称 | 用途 | 使用的函数 |
|---|---|---|
| `GOOGLE_CLOUD_API_KEY` | 证件识别（Vision）、地点搜索、静态地图 | ocr-document、places、static-map |
| `TRTC_SDK_APP_ID` / `TRTC_SECRET_KEY` | 腾讯云音视频通话凭证 | trtc-usersig |
| `FCM_SERVICE_ACCOUNT` | Android 推送（Firebase 服务账号 JSON） | push-dispatch |
| `APNS_KEY_ID` / `APNS_TEAM_ID` / `APNS_PRIVATE_KEY` | iOS 推送（`.p8` 内容） | push-dispatch |
| `SUPABASE_URL` / `SUPABASE_ANON_KEY` / `SUPABASE_SERVICE_ROLE_KEY` | Supabase 自动注入，不用手动设置；service_role 只在函数内部使用 | 各函数 |

## 5. 数据库内的配置（只有平台管理员 / 服务端能改）

| 位置 | 内容 | 怎么改 |
|---|---|---|
| `push_config` | 推送 Edge Function 地址与 `x-push-secret` 校验串（任何客户端都读不到） | SQL Editor 执行 `update public.push_config ...` |
| `platform_settings` | DPO 联系方式、试用天数、宽限期等 | 后台端平台管理员 → 合规 / 设置 |

## 6. 测试签名（公开，不是密钥）

`distribution/signing/beta.keystore`（密码 `stellar-beta`）只用于 `.beta` 包名的测试版，故意公开以便覆盖安装；正式版签名见第 3 节。

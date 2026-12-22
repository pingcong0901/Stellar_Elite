# iOS 发布（TestFlight / App Store）

三端各有一个 iOS 工程：`apps/<passenger|driver|admin>/iosApp/`。界面全部由 Kotlin（Compose Multiplatform）实现，Swift 只负责启动。

| 端 | Bundle ID | 主屏名称 |
|---|---|---|
| 乘客端 | `com.transitpulse.passenger` | 途脉 |
| 司机端 | `com.transitpulse.driver` | 途脉司机 |
| 后台端 | `com.transitpulse.admin` | 途脉后台 |

开发分支每次推送后，`.github/workflows/ios.yml` 在 GitHub 的 Mac 机器上打包三端并上传到 App Store Connect。
上传完成约 10～30 分钟后，新构建出现在 TestFlight 里，测试人员的 TestFlight App 会提示更新。
没有配置下面的密钥时，工作流只做模拟器编译检查，不上传。

## 一次性配置（负责人操作，约 15 分钟）

### 1. 查团队 ID
[developer.apple.com/account](https://developer.apple.com/account) → 会员资格详细信息（Membership details）→ 团队 ID（Team ID），10 位字母数字。

### 2. 注册三个 Bundle ID
[Certificates, Identifiers & Profiles](https://developer.apple.com/account/resources/identifiers/list) → Identifiers → ＋ → App IDs → App →
Bundle ID 选 Explicit，依次填 `com.transitpulse.passenger`、`com.transitpulse.driver`、`com.transitpulse.admin`（描述随意，如 Transit Pulse Passenger）。功能（Capabilities）暂时都不用勾。

### 3. 在 App Store Connect 建三个 App
[App Store Connect](https://appstoreconnect.apple.com/apps) → App → ＋ → 新建 App：

- 平台：iOS
- 名称：App Store 上的名称必须全球唯一，例如“途脉 Transit Pulse”“途脉司机”“途脉后台”（被占用就换个写法；手机主屏显示的名字不受影响）
- 主要语言：简体中文
- Bundle ID：选第 2 步注册的对应项
- SKU：随意，如 `transitpulse-passenger`
- 用户访问权限：完全访问

### 4. 生成 App Store Connect API 密钥
App Store Connect → 用户和访问（Users and Access）→ 集成（Integrations）→ App Store Connect API → 团队密钥 → ＋：

- 名称：GitHub Actions
- 访问权限：**管理（Admin）**。签名证书由 Xcode 云端自动创建，需要管理权限
- 生成后记下 **密钥 ID（Key ID）**、页面上方的 **Issuer ID**，并下载 `.p8` 文件。**只能下载一次**，请妥善保管

### 5. 填到 GitHub 仓库
仓库 Settings → Secrets and variables → Actions：

| 类型 | 名称 | 值 |
|---|---|---|
| Variables | `APPLE_TEAM_ID` | 第 1 步的团队 ID |
| Secrets | `APP_STORE_CONNECT_KEY_ID` | 第 4 步的密钥 ID |
| Secrets | `APP_STORE_CONNECT_ISSUER_ID` | 第 4 步的 Issuer ID |
| Secrets | `APP_STORE_CONNECT_API_KEY` | 用文本编辑器打开 `.p8`，复制**全部内容**（含 BEGIN / END 两行）|

密钥只放 GitHub Secrets，不要发到聊天、不要提交到仓库。

### 6. 触发第一次上传
仓库 Actions → iOS TestFlight → Run workflow（分支选 `claude/gifted-johnson-vxaodn`）。之后每次推送都会自动上传。

## 让测试人员安装

- **内部测试（无需审核，最快）：** App Store Connect → 用户和访问，把测试人员加为团队成员；
  然后在对应 App 的 TestFlight → 内部测试 → ＋ 新建群组，把他们加进去，并勾选自动分发新构建。他们在 iPhone 上装 TestFlight App 即可安装。
- **外部测试 / 公开链接（需苹果做一次测试版审核，一般一天内）：** TestFlight → 外部测试 → 新建群组 → 启用公开链接。
  把链接填到仓库 Variables：`IOS_URL_PASSENGER`、`IOS_URL_DRIVER`、`IOS_URL_ADMIN`，下次发布后下载页的 iPhone / iPad 按钮就会跳到该链接。
  外部测试和正式上架审核都需要提供测试账号（司机端、后台端尤其需要），在“App 审核信息”中填写。

## 本地用 Xcode 调试（需要 Mac）

```bash
brew install xcodegen
xcodegen generate --spec apps/passenger/iosApp/project.yml
open apps/passenger/iosApp/iosApp.xcodeproj
```

在 Xcode 的 Signing & Capabilities 里选择你的团队即可在真机运行。`.xcodeproj` 是生成的，不入库。根目录需要有 `local.properties`（Supabase 配置），见 `local.properties.example`。

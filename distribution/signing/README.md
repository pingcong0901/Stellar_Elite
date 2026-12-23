# 测试版签名（beta.keystore）

**仅用于测试渠道**，所有测试版安装包（applicationId 带 `.beta` 后缀）都用这把固定的签名，
这样新版本可以直接覆盖安装，不用卸载旧版。

- 密码：`stellar-beta`，别名：`stellar-beta`
- 这把密钥是公开的，因此测试版与正式版使用**不同的包名**（`.beta` 后缀），正式版 App 不受影响。
- **正式版签名密钥绝不能放进仓库**：生成后由负责人离线保管，打包时通过环境变量提供。

# 正式版（Google Play 上传）签名

正式版包名不带 `.beta`（`com.transitpulse.driver` / `com.transitpulse.admin`），由 `.github/workflows/release.yml` 的「Google Play 上架包（AAB）」任务打包。

1. 负责人在自己电脑上生成上传密钥（只做一次，离线备份好，丢了要向 Google 申请重置）：
   ```bash
   keytool -genkeypair -v -keystore upload.jks -alias upload -keyalg RSA -keysize 2048 -validity 10000
   ```
2. 在仓库 Settings → Secrets and variables → Actions → Secrets 添加：
   - `UPLOAD_KEYSTORE_BASE64`：`base64 -w0 upload.jks` 的输出（macOS 用 `base64 -i upload.jks`）
   - `UPLOAD_KEYSTORE_PASSWORD`、`UPLOAD_KEY_ALIAS`（如 `upload`）、`UPLOAD_KEY_PASSWORD`
3. 推送后在该次运行的 Artifacts 下载 `google-play`（两个 `.aab`），手动上传到 Play Console；首次上传时选择「由 Google 管理应用签名」。
4. Play 版不会检查下载站的新版本（只能由商店更新），后台定位、前台服务类型需在 Play Console 填写申报（见 `docs/FEATURES.md` 第 8 节）。

没有设置这些 Secrets 时该任务自动跳过，只打测试版。

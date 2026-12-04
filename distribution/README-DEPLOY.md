# 下载站发布与服务器同步

## 发布流程（全自动）

1. 开发分支 `claude/gifted-johnson-vxaodn` 有新提交。
2. GitHub Actions（`.github/workflows/release.yml`）自动打包三端：
   - Android APK（Linux）
   - Windows `.msi`（Windows）
   - macOS `.dmg`（macOS，Apple 芯片）
3. 生成下载站（页面、安装包、`version.json`），**强制推送到 `downloads` 分支**。
   该分支每次覆盖、只保留最新一版，仓库不会因安装包变大。
4. 服务器每分钟检查 `downloads` 分支，有新版本就同步到网站根目录。
5. 用户打开 App 时读取 `version.json`，发现新构建号就弹窗提示更新，覆盖安装即可。

iOS 不在下载站放安装包，走 App Store / TestFlight（见 `distribution/ios/README.md`）。在仓库 Variables 设置
`IOS_URL_PASSENGER` / `IOS_URL_DRIVER` / `IOS_URL_ADMIN`（TestFlight 公开链接或 App Store 链接）后，下载页 iPhone 按钮自动启用。

## 服务器一次性配置

以 root 执行；`deploy` 换成持有部署密钥、且能写网站目录的用户：

```bash
# 1. 只克隆 downloads 分支的最新一版
sudo -u deploy git clone --depth 1 -b downloads git@github.com:pingcong0901/Stellar_Elite.git /srv/stellar-elite-downloads

# 2. 安装同步脚本和定时器（脚本放在仓库的开发分支 distribution/deploy/ 下）
curl -fsSL https://raw.githubusercontent.com/pingcong0901/Stellar_Elite/claude/gifted-johnson-vxaodn/distribution/deploy/sync-site.sh -o /usr/local/bin/stellar-sync-site
chmod 755 /usr/local/bin/stellar-sync-site
for f in stellar-site-sync.service stellar-site-sync.timer; do
  curl -fsSL https://raw.githubusercontent.com/pingcong0901/Stellar_Elite/claude/gifted-johnson-vxaodn/distribution/deploy/$f -o /etc/systemd/system/$f
done
# 如用户 / 目录不同，先编辑 /etc/systemd/system/stellar-site-sync.service
chown -R deploy: /var/www/app.stellarelite-xingyuzhenlv.com
systemctl daemon-reload && systemctl enable --now stellar-site-sync.timer

# 3. 立即同步一次并查看结果
systemctl start stellar-site-sync.service && journalctl -u stellar-site-sync -n 20 --no-pager
```

（仓库改为 Private 后，raw.githubusercontent.com 链接需要登录；届时从任意一份开发分支克隆里复制这三个文件即可。）

不用 systemd 时也可以用 cron：

```cron
* * * * * REPO_DIR=/srv/stellar-elite-downloads WEB_ROOT=/var/www/app.stellarelite-xingyuzhenlv.com /usr/local/bin/stellar-sync-site >> /var/log/stellar-site-sync.log 2>&1
```

同步脚本的保护措施：

- 只拉最新一个提交，上线后清理旧版本，服务器上的仓库只占一版安装包的空间。
- 缺少页面、`version.json` 异常，或它引用的安装包不存在时，不上线，网站保持旧版本。
- 先上传安装包，再更新 `version.json`：App 弹出更新提示时，新安装包一定已经能下载。
- 网站上已不再发布的旧文件会被清理。
- `flock` 防止两次同步同时运行；`FORCE=1 stellar-sync-site` 可强制重新同步一次。

## Nginx

```nginx
types { application/vnd.android.package-archive apk; }
location ~ \.(apk|msi|dmg)$ { add_header Content-Disposition attachment; }
location = /version.json { add_header Cache-Control "no-cache"; }
```

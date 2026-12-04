# 下载站发布目录

本目录由 `scripts/build-download-site.sh` 生成，**内容即服务器网站根目录**
（www.app.stellarelite-xingyuzhenlv.com）。请勿手改，重新运行脚本生成。

## 自动上线（推荐）

仓库 `distribution/deploy/` 里有现成的同步脚本和 systemd 定时器：每分钟检查一次分支
`claude/gifted-johnson-vxaodn`，有新提交就把 `site/` 同步到网站根目录，没有就什么都不做。

一次性安装（以 root 执行；`deploy` 换成持有部署密钥、且能写网站目录的用户）：

```bash
REPO=/srv/stellar-elite-repo
install -m 755 $REPO/distribution/deploy/sync-site.sh /usr/local/bin/stellar-sync-site
install -m 644 $REPO/distribution/deploy/stellar-site-sync.service /etc/systemd/system/
install -m 644 $REPO/distribution/deploy/stellar-site-sync.timer   /etc/systemd/system/
# 如用户 / 目录不同，先编辑 /etc/systemd/system/stellar-site-sync.service
chown -R deploy: $REPO /var/www/app.stellarelite-xingyuzhenlv.com
systemctl daemon-reload && systemctl enable --now stellar-site-sync.timer

# 立即同步一次并查看结果
systemctl start stellar-site-sync.service && journalctl -u stellar-site-sync -n 20 --no-pager
```

脚本复制到 `/usr/local/bin` 后运行，不直接执行仓库里的版本：仓库更新不会自动改变服务器上运行的脚本。
脚本本身更新时，重新执行上面的 `install` 那一行即可。

不用 systemd 时也可以用 cron：

```cron
* * * * * REPO_DIR=/srv/stellar-elite-repo WEB_ROOT=/var/www/app.stellarelite-xingyuzhenlv.com /usr/local/bin/stellar-sync-site >> /var/log/stellar-site-sync.log 2>&1
```

同步脚本做了这些保护：

- 服务器上的仓库只做镜像，每次直接对齐远端，不会因本地改动卡住。
- 缺少页面、`version.json` 异常，或 `version.json` 引用的安装包不存在时，不上线，网站保持旧版本。
- 先上传安装包，再更新 `version.json`：App 弹出更新提示时，新安装包一定已经能下载。
- 用 `flock` 防止两次同步同时运行；`FORCE=1 stellar-sync-site` 可强制重新同步一次。

## Nginx

需要让 .apk 以下载方式返回，`version.json` 不缓存：

```nginx
types { application/vnd.android.package-archive apk; }
location ~ \.(apk|msi|dmg)$ { add_header Content-Disposition attachment; }
location = /version.json { add_header Cache-Control "no-cache"; }
```

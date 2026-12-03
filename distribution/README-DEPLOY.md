# 下载站发布目录

本目录由 `scripts/build-download-site.sh` 生成，**内容即服务器网站根目录**
（www.app.stellarelite-xingyuzhenlv.com）。请勿手改，重新运行脚本生成。

服务器同步示例（OpenClaw 定时执行）：

```bash
cd /srv/stellar-elite-repo && git pull --ff-only
rsync -a --delete --exclude README-DEPLOY.md site/ /var/www/app.stellarelite-xingyuzhenlv.com/
```

Nginx 需要让 .apk 以下载方式返回：

```nginx
types { application/vnd.android.package-archive apk; }
location ~ \.(apk|msi|dmg)$ { add_header Content-Disposition attachment; }
location = /version.json { add_header Cache-Control "no-cache"; }
```

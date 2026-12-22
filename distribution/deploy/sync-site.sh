#!/usr/bin/env bash
# 下载站自动上线：拉取 downloads 分支（GitHub Actions 自动生成，只保留最新一版），把 site/ 同步到网站根目录。
# 由 systemd 定时器（stellar-site-sync.timer）或 cron 每分钟执行；没有新版本时什么都不做。
# 只拉最新一个提交（--depth 1），上线后清理旧版本，服务器上的仓库不会越变越大。
#
# 可用环境变量覆盖默认值：
#   REPO_DIR  仓库所在目录          默认 /srv/stellar-elite-downloads
#   BRANCH    跟踪的分支            默认 downloads
#   WEB_ROOT  网站根目录            默认 /var/www/app.stellarelite-xingyuzhenlv.com
#   FORCE=1   即使没有新提交也重新同步一次
set -euo pipefail

REPO_DIR="${REPO_DIR:-/srv/stellar-elite-downloads}"
BRANCH="${BRANCH:-downloads}"
WEB_ROOT="${WEB_ROOT:-/var/www/app.stellarelite-xingyuzhenlv.com}"
STATE_FILE="$REPO_DIR/.git/stellar-deployed-commit"
log() { echo "[$(date '+%F %T')] $*"; }

# 防止上一次还没跑完又启动一次
exec 9>"$REPO_DIR/.git/stellar-site-sync.lock"
flock -n 9 || { log "上一次同步仍在进行，跳过"; exit 0; }

cd "$REPO_DIR"
# downloads 分支每次被强制覆盖，只取最新一个提交即可
git fetch --quiet --depth 1 origin "$BRANCH"
NEW=$(git rev-parse FETCH_HEAD)
OLD=$(cat "$STATE_FILE" 2>/dev/null || true)
if [ "$NEW" = "$OLD" ] && [ "${FORCE:-0}" != 1 ]; then exit 0; fi

# 服务器上的仓库只做镜像：直接对齐远端，避免本地改动导致 pull 冲突
git checkout --quiet -B "$BRANCH" FETCH_HEAD
git reset --quiet --hard FETCH_HEAD

# 基本检查：缺关键文件时不上线，保留旧版本
for f in site/version.json site/index.html site/client/index.html site/driver/index.html site/admin/index.html; do
  [ -f "$f" ] || { log "缺少 $f，取消本次上线（提交 ${NEW:0:7}）"; exit 1; }
done
grep -q '"passenger"' site/version.json || { log "version.json 内容异常，取消本次上线"; exit 1; }
# version.json 引用的安装包必须都在
for file in $(grep -o '"file": *"[^"]*"' site/version.json | sed 's/.*"\([^"]*\)"$/\1/'); do
  [ -f "site/files/$file" ] || { log "version.json 引用的 files/$file 不存在，取消本次上线"; exit 1; }
done

mkdir -p "$WEB_ROOT"
EXCLUDES=(--exclude README-DEPLOY.md)
# 1) 先传安装包和页面（不含 version.json），--delay-updates 让每个文件整体替换，不会被下载到一半
rsync -a --delay-updates "${EXCLUDES[@]}" --exclude version.json site/ "$WEB_ROOT/"
# 2) 安装包就位后再更新 version.json，App 收到更新提示时新安装包一定已经能下载
rsync -a site/version.json "$WEB_ROOT/version.json"
# 3) 最后清理网站上已不存在于 site/ 的旧文件
rsync -a --delete "${EXCLUDES[@]}" site/ "$WEB_ROOT/"

echo "$NEW" > "$STATE_FILE"
# 删除其他本地分支与旧版本对象，仓库只保留当前这一版
git for-each-ref --format='%(refname:short)' refs/heads | grep -vxF "$BRANCH" | xargs -r git branch -q -D
git reflog expire --expire=now --all && git gc --quiet --prune=now
log "已上线提交 ${NEW:0:7}：$(git log -1 --format=%s "$NEW")"

#!/usr/bin/env bash
# 打包下载站，输出到 build/download-site/，结构与服务器网站根目录一致：
#
#   index.html            根路径 → 跳转到 /client/
#   client/  driver/  admin/   三个下载页
#   assets/               公共样式与脚本
#   files/                安装包（三端的 APK、.msi、.dmg）
#   version.json          各安装包的版本、大小、更新日期（下载页自动读取）
#
# 用法：
#   scripts/build-download-site.sh            # 测试版（beta：固定测试签名、包名带 .beta，可覆盖安装）
#   scripts/build-download-site.sh release    # 正式版（需先配置正式签名）
#
# 桌面安装包需在 Windows / macOS 上打包（由 GitHub Actions 完成）。
# 把 .msi / .dmg 按端放进 build/desktop-installers/<passenger|driver|admin>/ 后再运行本脚本，即会一并收录。
# iOS 走 App Store / TestFlight，不在下载站放安装包。
set -euo pipefail

cd "$(dirname "$0")/.."
MODE="${1:-beta}"
OUT=build/download-site
DESKTOP_IN=build/desktop-installers
TASK_SUFFIX=$([ "$MODE" = release ] && echo Release || echo Beta)
APK_DIR=$([ "$MODE" = release ] && echo release || echo beta)
# 构建号 = git 提交数；App 靠它判断是否有新版本，必须与打包时用的一致
BUILD=$(git rev-list --count HEAD)
BETA=$([ "$MODE" = release ] && echo false || echo true)
TODAY=$(date +%Y-%m-%d)

APPS=(passenger driver admin)
./gradlew -Pstellar.build="$BUILD" $(for a in "${APPS[@]}"; do echo ":apps:$a:androidApp:assemble$TASK_SUFFIX"; done)

rm -rf "$OUT" && mkdir -p "$OUT/files"
cp -r distribution/download-site/. "$OUT/"

apk_path() { ls "apps/$1/androidApp/build/outputs/apk/$APK_DIR/"*.apk | head -n 1; }
android_version() { echo "0.1.$BUILD"; }
desktop_version() { basename "$1" | grep -oE '[0-9]+\.[0-9]+\.[0-9]+' | head -n 1; }
size_of() { awk -v b="$(wc -c < "$1")" 'BEGIN { printf "%.1f MB", b / 1048576 }'; }
entry() { # key file version
  printf '  "%s": { "file": "%s", "version": "%s", "build": %s, "beta": %s, "size": "%s", "updated": "%s" }' \
    "$1" "$2" "$3" "${3##*.}" "$BETA" "$(size_of "$OUT/files/$2")" "$TODAY"
}

entries=()
DESKTOP_FOUND=""
for a in "${APPS[@]}"; do
  cp "$(apk_path "$a")" "$OUT/files/stellar-elite-$a.apk"
  entries+=("$(entry "$a" "stellar-elite-$a.apk" "$(android_version "$a")")")
  MSI=$(ls "$DESKTOP_IN/$a"/*.msi 2>/dev/null | head -n 1 || true)
  DMG=$(ls "$DESKTOP_IN/$a"/*.dmg 2>/dev/null | head -n 1 || true)
  if [ -n "$MSI" ]; then cp "$MSI" "$OUT/files/stellar-elite-$a.msi"; entries+=("$(entry "${a}_windows" "stellar-elite-$a.msi" "$(desktop_version "$MSI")")"); DESKTOP_FOUND=1; fi
  if [ -n "$DMG" ]; then cp "$DMG" "$OUT/files/stellar-elite-$a.dmg"; entries+=("$(entry "${a}_mac" "stellar-elite-$a.dmg" "$(desktop_version "$DMG")")"); DESKTOP_FOUND=1; fi
done

{ echo "{"; (IFS=$'\n'; echo "${entries[*]}" | sed '$!s/$/,/'); echo "}"; } > "$OUT/version.json"

# 同步到仓库的 site/ 目录（服务器上的 OpenClaw 拉取仓库后把它同步到网站根目录）
rm -rf site && cp -r "$OUT" site && cp distribution/README-DEPLOY.md site/

echo "下载站已生成：$OUT，并已同步到 site/（提交并推送后服务器即可拉取）"
[ -z "$DESKTOP_FOUND" ] && echo "提示：未找到桌面安装包（$DESKTOP_IN/<端>/*.msi|*.dmg），Windows / macOS 按钮会显示“即将提供”。"
find "$OUT" -type f | sort

#!/usr/bin/env bash
# 打包下载站，输出到 build/download-site/，结构与服务器网站根目录一致：
#
#   index.html            根路径 → 跳转到 /client/
#   client/  driver/  admin/   三个下载页
#   assets/               公共样式与脚本
#   files/                安装包（APK、后台 .msi / .dmg）
#   version.json          各安装包的版本、大小、更新日期（下载页自动读取）
#
# 用法：
#   scripts/build-download-site.sh            # 测试版（beta：固定测试签名、包名带 .beta，可覆盖安装）
#   scripts/build-download-site.sh release    # 正式版（需先配置正式签名）
#
# 后台端安装包需在 Windows / macOS 上打包（由 GitHub Actions 的 admin-desktop 工作流完成）。
# 把下载到的 .msi、.dmg 放进 build/admin-installers/ 后再运行本脚本，即会一并收录。
set -euo pipefail

cd "$(dirname "$0")/.."
MODE="${1:-beta}"
OUT=build/download-site
ADMIN_IN=build/admin-installers
TASK_SUFFIX=$([ "$MODE" = release ] && echo Release || echo Beta)
APK_DIR=$([ "$MODE" = release ] && echo release || echo beta)
# 构建号 = git 提交数；App 靠它判断是否有新版本，必须与打包时用的一致
BUILD=$(git rev-list --count HEAD)
BETA=$([ "$MODE" = release ] && echo false || echo true)
TODAY=$(date +%Y-%m-%d)

./gradlew -Pstellar.build="$BUILD" ":apps:passenger:androidApp:assemble$TASK_SUFFIX" ":apps:driver:androidApp:assemble$TASK_SUFFIX"

rm -rf "$OUT" && mkdir -p "$OUT/files"
cp -r distribution/download-site/. "$OUT/"

apk_path() { ls "apps/$1/androidApp/build/outputs/apk/$APK_DIR/"*.apk | head -n 1; }
android_version() { echo "0.1.$BUILD"; }
admin_version() { basename "$1" | grep -oE '[0-9]+\.[0-9]+\.[0-9]+' | head -n 1; }
size_of() { awk -v b="$(wc -c < "$1")" 'BEGIN { printf "%.1f MB", b / 1048576 }'; }
entry() { # key file version
  printf '  "%s": { "file": "%s", "version": "%s", "build": %s, "beta": %s, "size": "%s", "updated": "%s" }' \
    "$1" "$2" "$3" "${3##*.}" "$BETA" "$(size_of "$OUT/files/$2")" "$TODAY"
}

cp "$(apk_path passenger)" "$OUT/files/stellar-elite-passenger.apk"
cp "$(apk_path driver)" "$OUT/files/stellar-elite-driver.apk"

entries=("$(entry passenger stellar-elite-passenger.apk "$(android_version passenger)")"
         "$(entry driver stellar-elite-driver.apk "$(android_version driver)")")

MSI=$(ls "$ADMIN_IN"/*.msi 2>/dev/null | head -n 1 || true)
DMG=$(ls "$ADMIN_IN"/*.dmg 2>/dev/null | head -n 1 || true)
if [ -n "$MSI" ]; then cp "$MSI" "$OUT/files/StellarEliteAdmin.msi"; entries+=("$(entry admin_windows StellarEliteAdmin.msi "$(admin_version "$MSI")")"); fi
if [ -n "$DMG" ]; then cp "$DMG" "$OUT/files/StellarEliteAdmin.dmg"; entries+=("$(entry admin_mac StellarEliteAdmin.dmg "$(admin_version "$DMG")")"); fi

{ echo "{"; (IFS=$'\n'; echo "${entries[*]}" | sed '$!s/$/,/'); echo "}"; } > "$OUT/version.json"

# 同步到仓库的 site/ 目录（服务器上的 OpenClaw 拉取仓库后把它同步到网站根目录）
rm -rf site && cp -r "$OUT" site && cp distribution/README-DEPLOY.md site/

echo "下载站已生成：$OUT，并已同步到 site/（提交并推送后服务器即可拉取）"
[ -z "$MSI$DMG" ] && echo "提示：未找到后台安装包（$ADMIN_IN/*.msi|*.dmg），后台下载页会显示“即将提供”。"
find "$OUT" -type f | sort

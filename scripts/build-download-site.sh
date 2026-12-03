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
#   scripts/build-download-site.sh            # 测试版（debug 签名）
#   scripts/build-download-site.sh release    # 正式版（需先配置签名）
#
# 后台端安装包需在 Windows / macOS 上打包（由 GitHub Actions 的 admin-desktop 工作流完成）。
# 把下载到的 .msi、.dmg 放进 build/admin-installers/ 后再运行本脚本，即会一并收录。
set -euo pipefail

cd "$(dirname "$0")/.."
MODE="${1:-debug}"
OUT=build/download-site
ADMIN_IN=build/admin-installers
TASK_SUFFIX=$([ "$MODE" = release ] && echo Release || echo Debug)
APK_DIR=$([ "$MODE" = release ] && echo release || echo debug)
BETA=$([ "$MODE" = release ] && echo false || echo true)
TODAY=$(date +%Y-%m-%d)

./gradlew ":apps:passenger:androidApp:assemble$TASK_SUFFIX" ":apps:driver:androidApp:assemble$TASK_SUFFIX"

rm -rf "$OUT" && mkdir -p "$OUT/files"
cp -r distribution/download-site/. "$OUT/"

apk_path() { ls "apps/$1/androidApp/build/outputs/apk/$APK_DIR/"*.apk | head -n 1; }
android_version() { sed -n 's/.*versionName = "\(.*\)".*/\1/p' "apps/$1/androidApp/build.gradle.kts"; }
admin_version() { sed -n 's/.*packageVersion = "\(.*\)".*/\1/p' apps/admin/build.gradle.kts; }
size_of() { awk -v b="$(wc -c < "$1")" 'BEGIN { printf "%.1f MB", b / 1048576 }'; }
entry() { # key file version
  printf '  "%s": { "file": "%s", "version": "%s", "beta": %s, "size": "%s", "updated": "%s" }' \
    "$1" "$2" "$3" "$BETA" "$(size_of "$OUT/files/$2")" "$TODAY"
}

cp "$(apk_path passenger)" "$OUT/files/stellar-elite-passenger.apk"
cp "$(apk_path driver)" "$OUT/files/stellar-elite-driver.apk"

entries=("$(entry passenger stellar-elite-passenger.apk "$(android_version passenger)")"
         "$(entry driver stellar-elite-driver.apk "$(android_version driver)")")

MSI=$(ls "$ADMIN_IN"/*.msi 2>/dev/null | head -n 1 || true)
DMG=$(ls "$ADMIN_IN"/*.dmg 2>/dev/null | head -n 1 || true)
if [ -n "$MSI" ]; then cp "$MSI" "$OUT/files/StellarEliteAdmin.msi"; entries+=("$(entry admin_windows StellarEliteAdmin.msi "$(admin_version)")"); fi
if [ -n "$DMG" ]; then cp "$DMG" "$OUT/files/StellarEliteAdmin.dmg"; entries+=("$(entry admin_mac StellarEliteAdmin.dmg "$(admin_version)")"); fi

{ echo "{"; (IFS=$'\n'; echo "${entries[*]}" | sed '$!s/$/,/'); echo "}"; } > "$OUT/version.json"

echo "下载站已生成：$OUT"
[ -z "$MSI$DMG" ] && echo "提示：未找到后台安装包（$ADMIN_IN/*.msi|*.dmg），后台下载页会显示“即将提供”。"
find "$OUT" -type f | sort

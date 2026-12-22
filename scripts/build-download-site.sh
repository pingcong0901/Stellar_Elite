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
#   APK_IN=dir scripts/build-download-site.sh # 使用已打好的 APK（dir/<端>.apk），不再调用 Gradle（CI 用）
#
# 正式发布由 GitHub Actions（.github/workflows/release.yml）完成：生成的目录放在 downloads 分支的 site/ 下，
# 该分支每次覆盖、只保留最新一版，服务器同步脚本跟踪它。开发分支不再提交安装包。
#
# 桌面安装包需在 Windows / macOS 上打包（由 GitHub Actions 完成）。
# 把 .msi / .dmg 按端放进 build/desktop-installers/<passenger|driver|admin>/ 后再运行本脚本，即会一并收录。
# iOS 走 App Store / TestFlight，不在下载站放安装包；设置环境变量 IOS_URL_PASSENGER / IOS_URL_DRIVER / IOS_URL_ADMIN
# （TestFlight 公开链接或 App Store 链接）后，下载页的 iPhone / iPad 按钮会跳到该链接。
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

# 第一阶段只发布司机端与后台端；需要客户端时设 RELEASE_APPS="passenger driver admin"
read -r -a APPS <<< "${RELEASE_APPS:-driver admin}"
if [ -z "${APK_IN:-}" ]; then
  ./gradlew -Pstellar.build="$BUILD" $(for a in "${APPS[@]}"; do echo ":apps:$a:androidApp:assemble$TASK_SUFFIX"; done)
fi

rm -rf "$OUT" && mkdir -p "$OUT/files"
cp -r distribution/download-site/. "$OUT/"

apk_path() {
  if [ -n "${APK_IN:-}" ]; then echo "$APK_IN/$1.apk"; else ls "apps/$1/androidApp/build/outputs/apk/$APK_DIR/"*.apk | head -n 1; fi
}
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
  cp "$(apk_path "$a")" "$OUT/files/transit-pulse-$a.apk"
  entries+=("$(entry "$a" "transit-pulse-$a.apk" "$(android_version "$a")")")
  MSI=$(ls "$DESKTOP_IN/$a"/*.msi 2>/dev/null | head -n 1 || true)
  DMG=$(ls "$DESKTOP_IN/$a"/*.dmg 2>/dev/null | head -n 1 || true)
  if [ -n "$MSI" ]; then cp "$MSI" "$OUT/files/transit-pulse-$a.msi"; entries+=("$(entry "${a}_windows" "transit-pulse-$a.msi" "$(desktop_version "$MSI")")"); DESKTOP_FOUND=1; fi
  IOS_VAR="IOS_URL_$(printf %s "$a" | tr "[:lower:]" "[:upper:]")"; IOS_URL="${!IOS_VAR:-}"
  if [ -n "$IOS_URL" ]; then
    entries+=("$(printf '  "%s": { "url": "%s", "version": "1.0.%s", "build": %s, "beta": %s, "updated": "%s" }' "${a}_ios" "$IOS_URL" "$BUILD" "$BUILD" "$BETA" "$TODAY")")
  fi
  if [ -n "$DMG" ]; then cp "$DMG" "$OUT/files/transit-pulse-$a.dmg"; entries+=("$(entry "${a}_mac" "transit-pulse-$a.dmg" "$(desktop_version "$DMG")")"); DESKTOP_FOUND=1; fi
done

{ echo "{"; (IFS=$'\n'; echo "${entries[*]}" | sed '$!s/$/,/'); echo "}"; } > "$OUT/version.json"

cp distribution/README-DEPLOY.md "$OUT/"
echo "下载站已生成：$OUT"
[ -z "$DESKTOP_FOUND" ] && echo "提示：未找到桌面安装包（$DESKTOP_IN/<端>/*.msi|*.dmg），Windows / macOS 按钮会显示“即将提供”。"
find "$OUT" -type f | sort

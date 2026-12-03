#!/usr/bin/env bash
# 打包下载站：编译乘客端、司机端 APK，与下载页一起输出到 build/download-site/。
# 生成后把该目录里的全部文件上传到服务器网站根目录（www.app.stellarelite-xingyuzhenlv.com）即可。
#
# 用法：scripts/build-download-site.sh            # 测试版（debug 签名）
#      scripts/build-download-site.sh release    # 正式版（需先配置签名，见 docs/RELEASE.md）
set -euo pipefail

cd "$(dirname "$0")/.."
MODE="${1:-debug}"
OUT=build/download-site
TASK_SUFFIX=$([ "$MODE" = release ] && echo Release || echo Debug)
APK_DIR=$([ "$MODE" = release ] && echo release || echo debug)

./gradlew ":apps:passenger:androidApp:assemble$TASK_SUFFIX" ":apps:driver:androidApp:assemble$TASK_SUFFIX"

rm -rf "$OUT" && mkdir -p "$OUT"
cp distribution/download-site/index.html distribution/download-site/qr.svg "$OUT/"

apk_path() { ls "apps/$1/androidApp/build/outputs/apk/$APK_DIR/"*.apk | head -n 1; }
version_of() { sed -n 's/.*versionName = "\(.*\)".*/\1/p' "apps/$1/androidApp/build.gradle.kts"; }
size_of() { awk -v b="$(wc -c < "$1")" 'BEGIN { printf "%.1f MB", b / 1048576 }'; }

cp "$(apk_path passenger)" "$OUT/stellar-elite-passenger.apk"
cp "$(apk_path driver)" "$OUT/stellar-elite-driver.apk"

BETA=$([ "$MODE" = release ] && echo false || echo true)
cat > "$OUT/version.json" <<EOF
{
  "updated": "$(date +%Y-%m-%d)",
  "passenger": { "version": "$(version_of passenger)", "beta": $BETA, "file": "stellar-elite-passenger.apk", "size": "$(size_of "$OUT/stellar-elite-passenger.apk")" },
  "driver":    { "version": "$(version_of driver)", "beta": $BETA, "file": "stellar-elite-driver.apk", "size": "$(size_of "$OUT/stellar-elite-driver.apk")" }
}
EOF

echo "下载站已生成：$OUT"
ls -la "$OUT"

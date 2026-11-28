#!/usr/bin/env bash
# 用生产 keystore 出**正式签名**的 release 包，并核验签名指纹。
#
#   FE_KS_PASS='口令' [FE_KEY_ALIAS='别名'] [FE_KEY_PASS='密钥口令'] \
#       ./tools/build-release-signed.sh [--install]
#
# 需要：FE_KS_PASS（keystore 口令）。别名可留空 —— 脚本会用口令列出别名，
#       只有一个时自动采用。
# 产出：app/build/outputs/apk/release/app-release.apk（生产签名）
# 顺带：
#   1. keystore 复制到 ASCII 临时路径 —— 路径含中文时 keytool 在本机会报
#      "Invalid file path"（实测），复制后规避；
#   2. 构建后打印签名证书 SHA-256；若调用方通过 FE_PROD_SHA256 传入了
#      自己的 keystore 指纹，则校验是否一致，未传入则只打印不比对；
#   3. 传 --install 时自动 adb install -r。
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
KS_SRC="${FE_KS_PATH:-$ROOT/../Fe签名/Fe}"
PROD_SHA="${FE_PROD_SHA256:-}"
: "${FE_KS_PASS:?请通过 FE_KS_PASS 提供 keystore 口令}"
KEYTOOL="${KEYTOOL:-$(command -v keytool)}"
[ -f "$KS_SRC" ] || { echo "找不到 keystore: $KS_SRC"; exit 1; }

WORK="$(mktemp -d)"; KS="$WORK/fe_prod.p12"
cp "$KS_SRC" "$KS"

ALIAS="${FE_KEY_ALIAS:-}"
if [ -z "$ALIAS" ]; then
  ALIASES=$(LANG=C "$KEYTOOL" -list -keystore "$KS" -storetype PKCS12 -storepass "$FE_KS_PASS" 2>/dev/null \
            | sed -n 's/^\(.*\),[^,]*$/\1/p' | sed 's/^[[:space:]]*//;s/[[:space:]]*$//' | grep -v '^$' || true)
  COUNT=$(echo "$ALIASES" | grep -c . || true)
  if [ "$COUNT" != "1" ]; then echo "别名需要显式指定（候选：$(echo $ALIASES | tr '\n' ' ')）"; exit 1; fi
  ALIAS="$ALIASES"
fi
echo "① keystore: $KS_SRC（已复制到 ASCII 临时路径）  别名: $ALIAS"

GRADLE_ENV=(
  "ANDROID_KEYSTORE_PATH=$KS"
  "ANDROID_KEYSTORE_PASSWORD=$FE_KS_PASS"
  "ANDROID_KEY_ALIAS=$ALIAS"
  "ANDROID_KEY_PASSWORD=${FE_KEY_PASS:-$FE_KS_PASS}"
)
[ -n "$PROD_SHA" ] && GRADLE_ENV+=("EXPECTED_SIGNATURE_SHA256=$PROD_SHA")
env "${GRADLE_ENV[@]}" "$ROOT/gradlew" -p "$ROOT" :app:assembleRelease

APK="$ROOT/app/build/outputs/apk/release/app-release.apk"
APKSIGNER="$(ls "${ANDROID_HOME:-$HOME/Android/Sdk}"/build-tools/*/apksigner 2>/dev/null | tail -1)"
echo "② 产物: $APK"
if [ -n "$APKSIGNER" ]; then
  SHA=$("$APKSIGNER" verify --print-certs "$APK" 2>/dev/null | sed -n 's/.*SHA-256 digest: *//p' | head -1 | tr -d '\r')
  echo "   签名证书 SHA-256: $SHA"
  if [ -n "$PROD_SHA" ]; then
    if [ "$(echo "$SHA" | tr 'A-Z' 'a-z')" = "$PROD_SHA" ]; then echo "   ✅ 与生产签名一致"; else echo "   ❌ 与生产签名不一致（期望 $PROD_SHA）"; exit 1; fi
  else
    echo "   （未传入 FE_PROD_SHA256，跳过指纹比对；如需校验，请用该 keystore 的 SHA-256 传入）"
  fi
fi
if [ "${1:-}" = "--install" ]; then
  adb install -r -d "$APK"
fi

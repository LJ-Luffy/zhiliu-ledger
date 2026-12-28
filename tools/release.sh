#!/usr/bin/env bash
# Build from this repository only. Never create, import or replace any signing material.
set -euo pipefail
cd "$(dirname "$0")/.."
if [[ -z "${JAVA_HOME:-}" && -x "$HOME/.local/opt/jdk-17/bin/java" ]]; then
    export JAVA_HOME="$HOME/.local/opt/jdk-17"
fi
if [[ -n "${JAVA_HOME:-}" ]]; then export PATH="$JAVA_HOME/bin:$PATH"; fi
sdk="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
if [[ -z "$sdk" && -r local.properties ]]; then
    sdk=$(sed -n 's/^sdk.dir=//p' local.properties | head -n1)
fi
sdk="${sdk:-$HOME/.local/opt/android-sdk}"
[[ -d "$sdk/build-tools" ]] || { echo '请配置 Android SDK 和 Build Tools' >&2; exit 1; }
export ANDROID_HOME="$sdk"
tools=$(find "$sdk/build-tools" -maxdepth 1 -type d -name '[0-9]*' | sort -V | tail -n1)
for name in aapt apksigner zipalign; do
    [[ -x "$tools/$name" ]] || { echo "缺少构建工具 $name" >&2; exit 1; }
done
flags=()
if [[ "${OFFLINE:-0}" == 1 ]]; then flags+=(--offline); fi
./gradlew --no-daemon --console=plain "${flags[@]}" :app:verifyReleaseIdentity :app:testDebugUnitTest :app:testStandaloneUnitTest :app:testReleaseUnitTest :app:lintDebug :app:lintRelease :app:assembleRelease
apk=app/build/outputs/apk/release/app-release.apk
contents=$(jar tf "$apk")
if grep -Eq '(^|/)receipts\.tsv$' <<<"$contents"; then
    echo '正式包里出现了通知测试样例' >&2
    exit 1
fi
report=$("$tools/apksigner" verify --print-certs "$apk")
expected='6156b6379af98519e1d4d24d820bff282946d20f4a02c889c28dcfe4e23b3948'
grep -Fq "certificate SHA-256 digest: $expected" <<<"$report" || { echo '签名不匹配' >&2; exit 1; }
"$tools/zipalign" -c -P 16 4 "$apk"
manifest=$("$tools/aapt" dump badging "$apk")
grep -q "^package: name='dev.shisui.ledger'" <<<"$manifest" || { echo '应用标识不匹配' >&2; exit 1; }
if grep -Eq "uses-permission[^']*'android.permission.(INTERNET|ACCESS_NETWORK_STATE|READ_SMS|RECEIVE_SMS|MANAGE_EXTERNAL_STORAGE|QUERY_ALL_PACKAGES)'" <<<"$manifest"; then
    echo '安装包出现不应有的权限，请先核查清单和第三方依赖' >&2
    exit 1
fi
grep -Fq "application-label:'知流记账'" <<<"$manifest" || { echo '桌面名称不匹配' >&2; exit 1; }
# Keep the real launcher and the existing notification grant addressable after updates.
compiled=$("$tools/aapt" dump xmltree "$apk" AndroidManifest.xml)
grep -Fq "launchable-activity: name='dev.shisui.ledger.MainActivity'" <<<"$manifest" || { echo '原桌面入口已改变' >&2; exit 1; }
if [[ $(grep -c '="android.intent.category.LAUNCHER"' <<<"$compiled") -ne 1 ]] ||
    grep -q 'E: activity-alias ' <<<"$compiled"; then
    echo '桌面应只有一个直接启动入口' >&2
    exit 1
fi
grep -Fq '="dev.shisui.ledger.PaymentListener"' <<<"$compiled" || { echo '监听服务组件发生变化' >&2; exit 1; }
version=$(sed -n "s/^package: .*versionName='\([^']*\)'.*/\1/p" <<<"$manifest")
code=$(sed -n "s/^package: .*versionCode='\([^']*\)'.*/\1/p" <<<"$manifest")
[[ "$version" =~ ^[0-9]+\.[0-9]+\.[0-9]+$ && "$code" =~ ^[0-9]+$ && "$code" -ge 2 ]] || { echo '不能发布测试版本' >&2; exit 1; }
mkdir -p dist
name="知流记账-$version.apk"
shopt -s nullglob
for prior in dist/余白-*.apk dist/知流记账-*.apk; do
    [[ -e "$prior" ]] || continue
    priorCode=$("$tools/aapt" dump badging "$prior" | sed -n "s/^package: .*versionCode='\([^']*\)'.*/\1/p")
    if ((code<=priorCode)) && ! cmp -s "$prior" "$apk"; then
        echo '目标版本号没有递增。请保留已发布的安装包，并同时提高 versionCode 和 versionName。' >&2
        exit 1
    fi
done
if [[ -e "dist/$name" ]] && ! cmp -s "dist/$name" "$apk"; then
    echo "已存在不同内容的 $name。请先核对版本号。" >&2
    exit 1
fi
cp "$apk" "dist/$name"
(cd dist && sha256sum 余白-*.apk 知流记账-*.apk > SHA256SUMS.txt && sha256sum -c SHA256SUMS.txt)
printf '安装包已核验 %s/dist/%s\n' "$PWD" "$name"

#!/usr/bin/env bash
# From this checkout, replay its fictional corpus against an already compiled
# debug build. An optional argument points at a second trusted checkout.
set -euo pipefail
root="$(cd "$(dirname "$0")/.." && pwd)"
target="${1:-$root}"
classes="$target/app/build/tmp/kotlin-classes/debug"
if [[ ! -f "$classes/dev/shisui/ledger/SourcesKt.class" ]]; then
    echo "请先在待比较的工作区运行 ./gradlew :app:compileDebugKotlin" >&2
    exit 2
fi
if [[ -n "${JAVA_HOME:-}" ]]; then export PATH="$JAVA_HOME/bin:$PATH"; fi
version=$(sed -n "s/.*'org.jetbrains.kotlin.android' version '\([^']*\)'.*/\1/p" "$target/build.gradle")
cache="${GRADLE_USER_HOME:-$HOME/.gradle}/caches/modules-2/files-2.1/org.jetbrains.kotlin/kotlin-stdlib"
jar=$(find "$cache/$version" -name "kotlin-stdlib-$version.jar" -print -quit)
[[ -n "$jar" ]] || { echo "未找到 Kotlin 标准库" >&2; exit 2; }
exec java -Xmx256m -Dfile.encoding=UTF-8 --class-path "$classes:$jar" \
    "$root/tools/ReceiptReplay.java" "$root/app/src/test/resources/receipts.tsv"

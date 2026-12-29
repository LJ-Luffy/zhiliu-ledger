#!/usr/bin/env bash
# Run only on a disposable emulator with the authorized debug & test APKs.
# All dumps are filtered on the emulator. Do not store or print notifications.
set -euo pipefail
if [[ "$#" != 1 || ! "$1" =~ ^emulator-[0-9]+$ ]]; then
    echo '请指定单独的测试模拟器，例如 tools/check-connection.sh emulator-5554' >&2
    exit 2
fi
serial="$1"
pkg=dev.shisui.ledger.debug
component="$pkg/dev.shisui.ledger.PaymentListener"
device() { adb -s "$serial" shell "$@" | tr -d '\r'; }
[[ "$(device getprop ro.kernel.qemu)" == 1 ]] || { echo '仅支持安卓模拟器' >&2; exit 2; }
bound() {
    device "dumpsys notification | grep -F '$component} (user 0): android.service.notification.INotificationListener' >/dev/null"
}
jobs() {
    device "dumpsys jobscheduler | grep -F '$pkg/dev.shisui.ledger.ConnectionCheckJob' | grep -E '^  JOB #.*/2470[12]:' || true"
}
if ! bound; then
    echo '请在模拟器的主用户下给开发版授权，启用自动记账，选择至少一个来源，并保持重连补记关闭。' >&2
    exit 2
fi
check_listener() {
    local output
    output=$(device am instrument -w -r -e checkConnection "$1" "$pkg.test/dev.shisui.ledger.LedgerBench")
    if ! grep -q '^INSTRUMENTATION_CODE: -1$' <<<"$output" ||
       ! grep -Fq "verified listener $1" <<<"$output"; then
        echo "未通过 $1，请单独运行这项开发包测试。" >&2
        exit 1
    fi
    echo "PASS $1"
}

check_listener audit
check_listener rebind
check_listener interrupted
# Finishing instrumentation ends its target process. Observe only. Do not
# force the scheduler, relaunch an activity, toggle a grant or send a receipt.
start=$SECONDS
saw_gap=false
while (( SECONDS - start < 180 )); do
    if ! bound; then
        saw_gap=true
    elif [[ "$saw_gap" == true ]]; then
        active=$(jobs)
        if [[ "$active" == *"/24701:"* && "$active" != *"/24702:"* ]]; then
            echo "PASS 在约 $((SECONDS - start)) 秒后观察到连接，周期任务保留，临时任务已移除。"
            exit 0
        fi
    fi
    sleep 0.5
done
echo '观察期内没有确认完整的断开、重新绑定及临时任务清理过程。系统可能先于采样恢复，也可能推迟调度。' >&2
exit 1

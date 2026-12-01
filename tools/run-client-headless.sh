#!/usr/bin/env bash
# 万业有日涅槃无枝 —— 稳定无头实机（AutoShot）运行入口。
# 用法: tools/run-client-headless.sh [场景] [超时秒]
set -euo pipefail

REPO="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
SCENARIO="${1:-wanYeArtShot}"
TIMEOUT="${2:-600}"
LOG="${LOG:-/tmp/wanyeyouri-headless-$(date +%Y%m%d-%H%M%S).log}"
EXTRA_GRADLE_ARGS="${EXTRA_GRADLE_ARGS:-}"

die() { printf '\033[31m[headless] %s\033[0m\n' "$*" >&2; exit 1; }
say() { printf '\033[36m[headless] %s\033[0m\n' "$*"; }

command -v Xvfb >/dev/null 2>&1 || die "本机没有 Xvfb"

export JAVA_HOME="${JAVA_HOME:-/usr/lib/jvm/graalvm-21}"
[ -x "$JAVA_HOME/bin/java" ] || die "JAVA_HOME 不可用: $JAVA_HOME"

unset DISPLAY
unset WAYLAND_DISPLAY

DISP=""
for n in $(seq 90 120); do
    if [ ! -e "/tmp/.X11-unix/X$n" ]; then DISP="$n"; break; fi
done
[ -n "$DISP" ] || die "找不到空闲显示号（:90-:120 都被占用）"

mkdir -p "$REPO/run/validation"
rm -f "$REPO/run/validation/$SCENARIO.json"

say "场景=$SCENARIO 显示=:$DISP 超时=${TIMEOUT}s 日志=$LOG"
cd "$REPO"

Xvfb ":$DISP" -screen 0 1600x900x24 +extension GLX -nolisten tcp </dev/null >/tmp/xvfb-"$DISP".log 2>&1 &
XVFB_PID=$!
trap 'kill "$XVFB_PID" 2>/dev/null || true' EXIT
sleep 1

set +e
DISPLAY=":$DISP" LIBGL_ALWAYS_SOFTWARE=1 timeout --kill-after=30 "$TIMEOUT" \
    ./gradlew runClient --offline -Dwanyeyouri.artShot=true $EXTRA_GRADLE_ARGS --console=plain --no-configuration-cache </dev/null \
    > "$LOG" 2>&1
EXIT=$?
set -e

RESULT="$REPO/run/validation/$SCENARIO.json"
if [ -f "$RESULT" ]; then
    jq -r '"判定=" + .status + " completion=" + (.completion|tostring) + " checks=" + (.checks|length|tostring)' "$RESULT"
    jq -r '.checks[] | "  " + (if .passed then "PASS " else "FAIL " end) + .name + " — " + .detail' "$RESULT"
    STATUS="$(jq -r .status "$RESULT")"
    [ "$STATUS" = "PASS" ] && exit 0
    exit 1
fi
say "没有产出结果 JSON（gradle 退出码 $EXIT）；日志尾部："
tail -40 "$LOG"
exit 2

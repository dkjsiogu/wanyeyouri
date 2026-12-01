#!/usr/bin/env bash
# 证据包：把这一轮的实机截图 / 判定 JSON / 离线对照 / 客户端日志 / 文档快照收进 run/validation-evidence/<标签>/
#
# 用法：tools/collect-evidence.sh [标签]     （缺省 v4-burning-trunk）
set -euo pipefail

REPO="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
TAG="${1:-v4-burning-trunk}"
OUT="$REPO/run/validation-evidence/$TAG"
LOG="${LOG:-}"

cd "$REPO"
[ -f run/validation/wanYeArtShot.json ] || { echo "缺少 run/validation/wanYeArtShot.json（先跑实机）" >&2; exit 1; }
[ "$(jq -r .status run/validation/wanYeArtShot.json)" = "PASS" ] || { echo "判定不是 PASS，拒绝收证据" >&2; exit 1; }

rm -rf "$OUT"
mkdir -p "$OUT/screenshots" "$OUT/offline" "$OUT/logs"

cp run/screenshots/*.png "$OUT/screenshots/"
cp run/validation/wanYeArtShot.json "$OUT/wanYeArtShot.json"
# v56：实例探针 / 矩阵诊断 / 机位守卫基线（基线随证据包走）
cp run/validation/wanYeArtShot-probes.json "$OUT/" 2>/dev/null || true
cp run/validation/wanYeArtShot-diagnostics.json "$OUT/" 2>/dev/null || true
cp tools/art/v57-shot-pose-baseline.json "$OUT/" 2>/dev/null || true
cp tools/art/v56-shot-pose-baseline.json "$OUT/" 2>/dev/null || true

# 离线对照与数值
node tools/art/selfcheck.cjs > "$OUT/offline/selfcheck.txt" 2>&1 || true
node tools/render-model.cjs sheet=build/art/blade-sheet-v4.png zoom=0.75 > "$OUT/offline/sheet-metrics.json" 2>&1 || true
cp build/art/model-metrics.json build/art/silhouette-report.json "$OUT/offline/" 2>/dev/null || true
cp build/art/blade-sheet-v4.png build/art/blade-front-hi.png "$OUT/offline/" 2>/dev/null || true
# v54 三条新判据的机器可读输出
node tools/art/crown-arc.cjs > "$OUT/offline/crown-arc.txt" 2>&1 || true
cp build/art/crown-arc.json "$OUT/offline/" 2>/dev/null || true
cp build/art/crown-arc.png "$OUT/offline/" 2>/dev/null || true
cp build/art/crown-arc-game.png "$OUT/offline/" 2>/dev/null || true
node tools/art/face-cover.cjs > "$OUT/offline/face-cover.txt" 2>&1 || true
cp build/art/v54-face-cover.json "$OUT/offline/" 2>/dev/null || true
cp build/art/v54-face-cover.png "$OUT/offline/" 2>/dev/null || true
node tools/art/sun-probe.cjs > "$OUT/offline/sun-probe.txt" 2>&1 || true
# ★ v61：描摹链（贴图/轮廓/元数据）+ 细节图册 + 新增判据的机器可读输出
mkdir -p "$OUT/offline/traced" "$OUT/offline/detail-atlas"
cp tools/art/traced/*.json "$OUT/offline/traced/" 2>/dev/null || true
cp src/main/resources/assets/wanyeyouri/textures/item/blade/traced_*.png "$OUT/offline/traced/" 2>/dev/null || true
node tools/art/detail-atlas.cjs > "$OUT/offline/detail-atlas.txt" 2>&1 || true
cp build/art/v61-detail/*.png build/art/v61-detail/index.json "$OUT/offline/detail-atlas/" 2>/dev/null || true
cp build/art/v61-detail-coverage.json "$OUT/offline/" 2>/dev/null || true
node tools/art/envelope-profile.cjs > "$OUT/offline/envelope-profile.txt" 2>&1 || true
cp build/art/v60-envelope.json "$OUT/offline/" 2>/dev/null || true
node tools/art/mass-profile.cjs > "$OUT/offline/mass-profile.txt" 2>&1 || true
cp build/art/v59-mass-profile.json "$OUT/offline/" 2>/dev/null || true
node tools/art/ref-criteria.cjs > "$OUT/offline/ref-criteria.txt" 2>&1 || true
cp build/art/v57-ref-criteria.json "$OUT/offline/" 2>/dev/null || true
cp build/art/v61-run14.json build/art/v61-run15.json "$OUT/offline/" 2>/dev/null || true
node tools/art/trace-reference.cjs > "$OUT/offline/trace-reference.txt" 2>&1 || true
cp build/art/v54-sun-probe.json "$OUT/offline/" 2>/dev/null || true
cp build/art/v51-color-probe.json "$OUT/offline/color-probe.json" 2>/dev/null || true
# v55 四判据（parity / 冠部白热 / 椭圆 rim / 盘面完整性）+ 归属工具 + A/B 隔离
node tools/art/pose-parity.cjs > "$OUT/offline/pose-parity.txt" 2>&1 || true
cp build/art/v55-pose-parity.json "$OUT/offline/" 2>/dev/null || true
cp build/art/v55-parity-*.png "$OUT/offline/" 2>/dev/null || true
node tools/art/disc-occluder.cjs > "$OUT/offline/disc-occluder.txt" 2>&1 || true
cp build/art/v55-disc-occluder.json build/art/v55-disc-occluder.png "$OUT/offline/" 2>/dev/null || true
cp build/art/v55-ab-diff.json "$OUT/offline/" 2>/dev/null || true
cp build/art/v55-baseline-v53.json build/art/v55-baseline-v54.json \
   build/art/v55-R3-legacy.json build/art/v55-R2-allunlit.json build/art/v55-R6-allunlit-geomfix.json "$OUT/offline/" 2>/dev/null || true
# v57：区域对齐（①a）+ 10 条参考 crop 判据（①b/②）+ 参考并排图（⑤）
node tools/art/align-ref.cjs > "$OUT/offline/align-ref.txt" 2>&1 || true
cp build/art/v57-align-*.png build/art/v57-align-*.json "$OUT/offline/" 2>/dev/null || true
node tools/art/ref-criteria.cjs > "$OUT/offline/ref-criteria.txt" 2>&1 || true
cp build/art/v57-ref-criteria.json build/art/v57-ref-hist.json "$OUT/offline/" 2>/dev/null || true
node tools/art/ref-side-by-side.cjs > "$OUT/offline/ref-side-by-side.txt" 2>&1 || true
mkdir -p "$OUT/reference-vs"
cp build/art/v57-ref-vs/*.png "$OUT/reference-vs/" 2>/dev/null || true
cp build/art/v57-ref-vs.json "$OUT/offline/" 2>/dev/null || true
cp build/art/v57-column-hi.png build/art/v57-column-novein.png build/art/v57-grip-hi.png "$OUT/offline/" 2>/dev/null || true
node tools/art/criteria-lib.cjs --selftest > "$OUT/offline/criteria-lib-selftest.txt" 2>&1 || true

# v58：体量判据（envelope_profile）+ 红基线 + 本轮离线总表
node tools/art/envelope-profile.cjs --selftest > "$OUT/offline/envelope-profile-selftest.txt" 2>&1 || true
node tools/art/envelope-profile.cjs > "$OUT/offline/envelope-profile.txt" 2>&1 || true
cp build/art/envelope-profile.json build/art/envelope-profile.png build/art/envelope-ours.png "$OUT/offline/" 2>/dev/null || true
cp build/art/v58-baseline-red.txt build/art/v58-offline-final.txt "$OUT/offline/" 2>/dev/null || true
cp build/art/v58-run1.json "$OUT/" 2>/dev/null || true

# v59：绝对比例（ref-scale）+ 形状（mass-profile）+ 特写机位 + 联络表 + 红基线
node tools/art/ref-scale.cjs --selftest > "$OUT/offline/ref-scale-selftest.txt" 2>&1 || true
node tools/art/ref-scale.cjs > "$OUT/offline/ref-scale.txt" 2>&1 || true
cp build/art/ref-scale.json build/art/ref-scale.png "$OUT/offline/" 2>/dev/null || true
node tools/art/mass-profile.cjs --selftest > "$OUT/offline/mass-profile-selftest.txt" 2>&1 || true
node tools/art/mass-profile.cjs > "$OUT/offline/mass-profile.txt" 2>&1 || true
cp build/art/mass-profile.json build/art/mass-profile.png build/art/mass-ours.png "$OUT/offline/" 2>/dev/null || true
cp build/art/v59-baseline-red.txt build/art/v59-contact-sheet.png "$OUT/offline/" 2>/dev/null || true
cp build/art/v59-run1.log build/art/v59-run11.log "$OUT/logs/" 2>/dev/null || true
cp docs/v59-scale-baseline.md docs/review-v59-shots.md "$OUT/" 2>/dev/null || true

node tools/art/compare.cjs out="$OUT/offline/compare-vs-reference.png" \
    ref=reference/derived/ref-vertical-8bit.png rx0=30 ry0=12 rx1=200 ry1=855 \
    render=build/art/blade-front-hi.png > "$OUT/offline/compare.json" 2>&1 || true

# 客户端日志（最近一份无头日志）
if [ -z "$LOG" ]; then LOG="$(ls -t /tmp/wanyeyouri-headless-*.log 2>/dev/null | head -1 || true)"; fi
[ -n "$LOG" ] && [ -f "$LOG" ] && cp "$LOG" "$OUT/logs/client-final.log" || echo "（未找到客户端日志）" > "$OUT/logs/client-final.log.missing"
grep -E '\[wanYeArtShot\] (图层几何|图标几何|阶段)' "${LOG:-/dev/null}" > "$OUT/logs/layer-geometry.txt" 2>/dev/null || true

# 文档快照
cp docs/art-direction.md docs/evidence-log.md docs/handoff.md docs/review-v57-shots.md "$OUT/" 2>/dev/null || true
cp docs/review-v58-shots.md "$OUT/" 2>/dev/null || true
cp docs/review-21-shots.md "$OUT/review-21-shots-v56.md" 2>/dev/null || true
# ★ v62：本轮看图清单 + 清渣的 solo 层 A/B（形态学证据）+ 侧视长边逐元素归属
cp docs/review-v62-shots.md "$OUT/" 2>/dev/null || true
cp build/art/v62-solo-trunk-before.png build/art/v62-solo-trunk-after.png \
   build/art/v62-solo-trunk-before-side.png build/art/v62-solo-trunk-after-side.png "$OUT/offline/" 2>/dev/null || true
cp build/art/v62-trunk-now.png build/art/v62-trunk-v61.png build/art/v62-side-now.png build/art/v62-side-v61.png "$OUT/offline/" 2>/dev/null || true
cp build/art/side-quad-audit.json "$OUT/offline/" 2>/dev/null || true
cp build/art/v62-crown-v4b.png "$OUT/offline/" 2>/dev/null || true

{
    echo "# 证据包：$TAG"
    echo
    echo "- 实机判定：\`$(jq -r .status "$OUT/wanYeArtShot.json")\` / completion=$(jq -r .completion "$OUT/wanYeArtShot.json") / 断言 $(jq '.checks|length' "$OUT/wanYeArtShot.json") 条"
    jq -r '.checks[] | "  - " + (if .passed then "PASS" else "FAIL" end) + " `" + .name + "` — " + .detail' "$OUT/wanYeArtShot.json"
    echo "- 截图：$(ls "$OUT/screenshots" | wc -l) 张（\`screenshots/\`，全部经 read_image 逐张复核）"
    echo "- 离线：\`offline/selfcheck.txt\`（几何硬约束 + 比例数值）、\`offline/compare-vs-reference.png\`（与漫画原图同高对照）"
    echo "- v58 体量判据：\`offline/envelope-profile.json\`（12 段包络 + 冠部高/宽 + 4 条红线）、\`offline/envelope-profile.png\`（判读板）、\`offline/v58-baseline-red.txt\`（改几何前的红基线）"
    echo "- 复核记录：\`review-v58-shots.md\`（本轮亲自看图的 7 张 + 遗留）；参考并排：\`reference-vs/\`"
    echo "- 日志：\`logs/client-final.log\`（无头客户端完整日志）、\`logs/layer-geometry.txt\`（各图层实机包围盒）"
    echo "- 文档快照：\`art-direction.md\`（v4 还原基准）、\`evidence-log.md\`（逐轮迭代记录）"
    echo
    echo "## 数值断言（实机）"
    jq -r '.checks[] | select(.name|startswith("proportion")) | "- `" + .name + "`：" + .detail' "$OUT/wanYeArtShot.json"
} > "$OUT/README.md"

echo "证据包已生成：$OUT"
ls -la "$OUT" "$OUT/screenshots" | head -30

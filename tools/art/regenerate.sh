#!/usr/bin/env bash
# v61 ①：**描摹链一步跑** —— 参考原图 → 描摹贴图/轮廓 → 参数化贴图 → 图层模型 → 离线自检。
#
# 为什么需要它：v60 的链是"trace-reference 把轮廓写进 build/（会被清掉），gen-model 读不到就静默
# 回落成编的直边盒" —— 换台机器/清一次 build，模型就悄悄换了形状而没有任何人报错。
# 现在：轮廓落仓库内路径 tools/art/traced/，缺文件 = 非零退出；本脚本把整条链串成一步，
# 并在最后**自证**一次"抽掉轮廓 → gen-model 必须失败"（防止以后有人再把兜底加回来）。
#
# 用法：
#   tools/art/regenerate.sh            # trace → gen-textures → gen-model → selfcheck
#   tools/art/regenerate.sh --no-selftest   # 跳过自证（CI 里赶时间时用；本地别跳）
set -euo pipefail
cd "$(dirname "$0")/../.."

SELFTEST=1
for a in "$@"; do [ "$a" = "--no-selftest" ] && SELFTEST=0; done

step() { printf '\n=== %s\n' "$*"; }

step "① 描摹参考原图（trace-reference：5 个 job，缺参考/掩膜退化即失败）"
node tools/art/trace-reference.cjs

if [ "$SELFTEST" = 1 ]; then
    step "①-b 自证：抽掉轮廓 → gen-model 必须非零退出（禁止静默回落）"
    OUT=tools/art/traced/column-outline.json
    mv "$OUT" "$OUT.hidden"
    trap 'mv -f "$OUT.hidden" "$OUT" 2>/dev/null || true' EXIT
    if node tools/art/gen-model.cjs >/dev/null 2>&1; then
        echo "FAIL：缺轮廓时 gen-model 仍然成功 —— 静默回落又回来了" >&2
        exit 1
    fi
    mv -f "$OUT.hidden" "$OUT"
    trap - EXIT
    echo "PASS：缺轮廓 → gen-model 非零退出"
fi

step "② 参数化贴图（gen-textures）"
node tools/art/gen-textures.cjs

step "③ 图层模型（gen-model：轮廓来自 tools/art/traced/column-outline.json）"
node tools/art/gen-model.cjs

step "④ 离线自检（selfcheck，含描摹链一致性 4 条）"
node tools/art/selfcheck.cjs

printf '\n描摹链全绿：参考 → 贴图/轮廓 → 模型 可复现。\n'
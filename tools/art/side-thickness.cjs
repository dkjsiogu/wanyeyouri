'use strict';
/**
 * ★ v79（handoff §28.9）：**侧视"体干族"厚度比** —— 从实机迁到**离线**。
 *
 * <p>为什么迁：实机 art-02 的背景是**暖色**（沙/雾），与"暖黑墨枝"同族 ⇒ 体干族掩膜里
 * 背景与武器**连成一片**（最大连通域 40898 px，而武器本体只有 ~8000 px）⇒ 实机这条量
 * **量不出武器本体**（v78e 三次稳定在 0.42~0.44 = 稳定的错值）。离线渲染**背景透明**，
 * 同一个"最大连通域"就是纯武器 ⇒ 口径成立。</p>
 *
 * <p>口径（两侧逐字相同）：体干族谓词（赤 h≥330||h<16 s>0.45 v>0.25 / 品红 290..345 s>0.30 v>0.45 /
 * 暖黑 v<0.30 s>0.18）→ 最大连通域 → PCA 主轴 σ → L = 2√3·σ → 比值 = N / L²。
 * 红线锚在参考侧同口径实测（crop-09 最大连通域 = 0.2703），容差 ±0.13（相对带 48%）。</p>
 */
const path = require('path');
const fs = require('fs');
const ROOT = path.join(__dirname, '..', '..');
const L = require(path.join(ROOT, 'tools/art/criteria-lib.cjs'));
const { renderLayers, loadRenderSet } = require(path.join(ROOT, 'tools/render-model.cjs'));

const REF = 0.2703, TOL = 0.13;

const isBody = (r, g, b) => {
    const { h, s, v } = L.hsv(r, g, b);
    const ink = v < 0.30 && s > 0.18;
    const red = (h >= 330 || h < 16) && s > 0.45 && v > 0.25;
    const mag = h >= 290 && h < 345 && s > 0.30 && v > 0.45;
    return ink || red || mag;
};

/** 最大连通域 → area/L²（与 Java 侧同一条数学）。 */
function ratioOf(img, pred) {
    const W = img.width, H = img.height;
    const m = new Uint8Array(W * H);
    for (let y = 0; y < H; y++) for (let x = 0; x < W; x++) {
        const p = L.gp(img, x, y);
        if (p[3] >= 128 && pred(p[0], p[1], p[2])) m[y * W + x] = 1;
    }
    const best = L.largestComponent({ m, w: W, h: H, n: m.reduce((a, v) => a + v, 0) });
    if (best.n < 200) return { ratio: null, n: best.n };
    let sx = 0, sy = 0;
    for (let i = 0; i < m.length; i++) if (best.m[i]) { sx += i % W; sy += Math.floor(i / W); }
    const mx = sx / best.n, my = sy / best.n;
    let sxx = 0, syy = 0, sxy = 0;
    for (let i = 0; i < m.length; i++) if (best.m[i]) {
        const dx = (i % W) - mx, dy = Math.floor(i / W) - my;
        sxx += dx * dx; syy += dy * dy; sxy += dx * dy;
    }
    sxx /= best.n; syy /= best.n; sxy /= best.n;
    const tr = sxx + syy, det = sxx * syy - sxy * sxy;
    const l1 = tr / 2 + Math.sqrt(Math.max(0, (tr / 2) * (tr / 2) - det));
    const len = 2 * Math.sqrt(3) * Math.sqrt(l1);
    return { ratio: best.n / (len * len), n: best.n, len };
}

// 参考侧（crop-09 最大连通域）
const refImg = L.loadRef('crop-09-blade-side.png');
const ref = ratioOf(refImg, isBody);

// 我方侧：侧视（yaw=90）只取**体干层**（core/ink/trunk/vein），背景透明
const set = loadRenderSet(path.join(ROOT, 'tools/art/render-set.json'));
const bodyLayers = set.layers.filter((l) => ['core', 'ink', 'trunk', 'vein'].includes(l.name));
const view = { label: 'SIDE', yaw: 90, pitch: 0, width: 520, height: 900, scale: 16, pivot: [0, 16, 0], background: [0, 0, 0, 0] };
const oursImg = renderLayers(bodyLayers, view, set.assetRoot).canvas.img;
const ours = ratioOf(oursImg, isBody);

const d = Math.abs(ours.ratio - REF);
const ok = ours.ratio !== null && d <= TOL;
L.savePNG(path.join(ROOT, 'build/art/v79-side-body.png'), oursImg);
console.log(`参考 crop-09 最大连通域：${ref.ratio.toFixed(4)}（样本 ${ref.n}）`);
console.log(`我方 侧视体干层：${ours.ratio === null ? 'NULL' : ours.ratio.toFixed(4)}（样本 ${ours.n}）`);
console.log(`判定：${ok ? 'PASS' : 'FAIL'}  |Δ|=${d.toFixed(4)} ≤${TOL}（红线锚在参考同口径 ${REF}）`);
fs.writeFileSync(path.join(ROOT, 'build/art/v79-side-thickness.json'),
    JSON.stringify({ ref, ours, tol: TOL, ok, view, layers: bodyLayers.map((l) => l.name) }, null, 2));
process.exit(ok ? 0 : 1);

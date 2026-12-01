'use strict';
/**
 * ★ v80（handoff §29）：**盘缘白焰覆盖率** —— 从实机迁到**离线固定机位**。
 *
 * <p>为什么迁：实机 `sun_rim_ellipse` 在 art-07 的**单帧**里**自己拟合盘面椭圆**，而展台上的武器逐帧在转
 * ⇒ 拟合出的长短轴/角度每次都不同（实测 θ 从 −32.4° 到 67.5°、a×b 27.3×16.7 ↔ 23.2×21.2），
 * 取样环带跟着动 ⇒ 覆盖率在 0.86~0.99 之间跳（同几何三次：0.861 / 0.986 / 0.958）。</p>
 *
 * <p>离线口径：**固定正视机位** + 盘心由**模型坐标**投影得到（不拟合）⇒ 逐轮可比、可复现。
 * 环带 = 1.05R..1.35R（R = 盘半径 2.5 模型单位），72 个方向，每方向取该扇形内的白焰像素占比 ≥50% 记命中。</p>
 */
const path = require('path');
const fs = require('fs');
const ROOT = path.join(__dirname, '..', '..');
const L = require(path.join(ROOT, 'tools/art/criteria-lib.cjs'));
const { renderLayers, loadRenderSet } = require(path.join(ROOT, 'tools/render-model.cjs'));

const R = 2.5, SUN_Y = 29.4, PIVOT_Y = 29.0, SCALE = 26, W = 700, H = 520;
const view = { label: 'CROWN', yaw: 0, pitch: 0, width: W, height: H, scale: SCALE, pivot: [0, PIVOT_Y, 0], background: [0, 0, 0, 0] };

const set = loadRenderSet(path.join(ROOT, 'tools/art/render-set.json'));
const layers = [...set.layers];   // 含 crownstatic/goldflame/flame/sun（= 实机同源）
// ★ 必须并入**程序化焰**（`build/art/procedural-flame.json`，由 model-metrics 从 BladeFlameEffect 的表生成）
//   —— 实机盘缘的白焰主要来自它（BODY 焰瓣），离线不并进来就会低到 0.29（量错对象）。
const procPath = path.join(ROOT, 'build/art/procedural-flame.json');
if (fs.existsSync(procPath)) {
    layers.push({ name: 'procflame', model: path.relative(ROOT, procPath), shading: 'emissive', alpha: 'cutout' });
} else {
    console.error('缺 build/art/procedural-flame.json（先跑 model-metrics.cjs）');
    process.exit(2);
}
const img = renderLayers(layers, view, set.assetRoot).canvas.img;

// 模型坐标 → 像素（正视：x_px = W/2 + x*scale，y_px = H/2 - (y-pivot)*scale）
const px = (x) => W / 2 + x * SCALE;
const py = (y) => H / 2 - (y - PIVOT_Y) * SCALE;
const cx = px(0), cy = py(SUN_Y), rp = R * SCALE;

const isWhite = (r, g, b) => { const { s, v } = L.hsv(r, g, b); return v >= 0.86 && s <= 0.24; };
let hit = 0, tot = 0, whiteAll = 0;
const DIRS = 72;
for (let d = 0; d < DIRS; d++) {
    const a0 = (2 * Math.PI * d) / DIRS - Math.PI / 2;
    let n = 0, w = 0;
    for (let rr = 1.05 * rp; rr <= 1.35 * rp; rr += 1) {
        for (let da = -Math.PI / DIRS; da <= Math.PI / DIRS; da += 0.004) {
            const x = Math.round(cx + rr * Math.cos(a0 + da)), y = Math.round(cy + rr * Math.sin(a0 + da));
            if (x < 0 || y < 0 || x >= W || y >= H) continue;
            const p = L.gp(img, x, y);
            n++;
            if (p[3] >= 128 && isWhite(p[0], p[1], p[2])) w++;
        }
    }
    tot++;
    if (n && w / n >= 0.5) hit++;
    whiteAll += n ? w / n : 0;
}
const cover = hit / tot;
L.savePNG(path.join(ROOT, 'build/art/v80-sun-rim.png'), img);
// ★ 探索态（**不要**并进 battery.sh、也不要当红线）：实测离线固定机位量到 0.31，而实机同几何是 0.95 ——
//   原因是 `build/art/procedural-flame.json` 是**近似**（model-metrics 从 Java 表生成的旋转矩形，
//   与实机逐片贴图/alpha 的光栅化不一致；盘面上下的环带在离线近似里是**透明**）。
//   结论：这条量**不能**这样迁离线；要么给 model-metrics 的近似补到与实机一致，要么在实机侧做 N 帧中位。
const ok = cover >= 0.90;
console.log(`盘心(模型 0,${SUN_Y}) → px(${cx.toFixed(0)},${cy.toFixed(0)})，R=${rp.toFixed(0)}px，环带 1.05~1.35R，${DIRS} 方向`);
console.log(`盘缘白焰覆盖率 = ${cover.toFixed(3)}（每方向占比均值 ${(whiteAll / tot).toFixed(3)}）`);
console.log(`判定：${ok ? 'PASS' : 'FAIL'}（红线 ≥0.90，与实机原红线同值；机位固定 ⇒ 逐轮可比）`);
fs.writeFileSync(path.join(ROOT, 'build/art/v80-sun-rim.json'), JSON.stringify({ cover, whiteMean: whiteAll / tot, dirs: DIRS, R, SUN_Y, view }, null, 2));
console.log('（探索态：判定不作为门禁）');
process.exit(0);

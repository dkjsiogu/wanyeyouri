'use strict';
/**
 * 离线"手→顶尖"视图（v50）—— 与漫画参考同结构的对照图。
 *
 * 参考侧（tools/art/ref-weapon-profile.cjs）量的是"手（y=0）→ 视觉顶尖（程序化焰丝 43）"这一段；
 * 而 blade-front-hi.png 画的是整把武器（含根部 -8.05），两张图同高缩放时我的那段会被压小 16%，
 * 视觉对照会失真。这里用固定 pivot/scale 渲染后，按模型坐标精确裁到 y ∈ [0, 43]，
 * 再按剪影 bbox 收边 —— 得到与参考同口径的对照图。
 *
 * 用法：node tools/art/render-hand-to-tip.cjs [out=build/art/blade-hand-to-tip.png] [top=43]
 */
const fs = require('fs');
const path = require('path');
const { renderLayers, loadRenderSet } = require('../render-model.cjs');
const { getPixel, newImage, setPixel, savePNG } = require('../png.cjs');

const ROOT = path.resolve(__dirname, '../..');
const args = {};
for (const a of process.argv.slice(2)) { const i = a.indexOf('='); if (i > 0) args[a.slice(0, i)] = a.slice(i + 1); }

const SCALE = 10;
const W = 460;
const H = 640;
const PIVOT_Y = 21.5;

function main() {
    const set = loadRenderSet(path.join(ROOT, 'tools/art/render-set.json'));
    const procPath = path.join(ROOT, 'build/art/procedural-flame.json');
    const layers = [...set.layers];
    if (fs.existsSync(procPath)) {
        layers.push({ name: 'procflame', model: path.relative(ROOT, procPath), shading: 'emissive', alpha: 'blend' });
    }
    const view = { label: 'HANDTIP', yaw: 0, pitch: 0, width: W, height: H, scale: SCALE, pivot: [0, PIVOT_Y, 0], background: [0, 0, 0, 0] };
    const { canvas } = renderLayers(layers, view, set.assetRoot);
    const pyOf = (y) => Math.round(H / 2 - (y - PIVOT_Y) * SCALE);
    const top = Number(args.top || 43);
    const rTop = pyOf(top), rBottom = pyOf(0);

    // 行区间内按 alpha 取 bbox，横向收边
    let minX = 1e9, maxX = -1e9;
    for (let y = Math.max(0, rTop); y <= Math.min(H - 1, rBottom); y++) {
        for (let x = 0; x < W; x++) if (getPixel(canvas.img, x, y)[3] > 24) { if (x < minX) minX = x; if (x > maxX) maxX = x; }
    }
    if (minX > maxX) { minX = 0; maxX = W - 1; }
    const pad = 6;
    minX = Math.max(0, minX - pad); maxX = Math.min(W - 1, maxX + pad);
    const cw = maxX - minX + 1, chh = rBottom - rTop + 1;
    const out = newImage(cw, chh);
    for (let y = 0; y < chh; y++) for (let x = 0; x < cw; x++) setPixel(out, x, y, getPixel(canvas.img, x + minX, y + rTop));
    const outPath = path.resolve(ROOT, args.out || 'build/art/blade-hand-to-tip.png');
    savePNG(outPath, out);
    console.log(JSON.stringify({ out: path.relative(ROOT, outPath), size: `${cw}x${chh}`, modelRange: `${top}..0`, pxPerUnit: SCALE }));
}

main();

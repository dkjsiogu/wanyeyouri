'use strict';
/**
 * v60 ⑨：**细节瓦片图册**（detail atlas）—— 把整把刀切成"模型能看清细节"的高分辨率瓦片，
 * 每一片左边是参考、右边是我方，**同 px/模型单位**（不缩放到同高、不做归一化）。
 *
 * 为什么要它（用户 2026-09-26 的指正）：此前全靠统计量（12 段包络 / 填充率 / 直方图）判"大体像"，
 * 那些量对"枝桠有没有还原、脉网连不连"完全不敏感 —— 细节从来没进过复核者的眼睛。
 * 这个工具的输出**就是给人/给模型逐片 read_image 看的**，不是判据（判据仍走各自的工具）。
 *
 * 用法：
 *   node tools/art/detail-atlas.cjs [scale=22] [out=build/art/v61-detail]
 * 输出：build/art/v61-detail/<序号>-<区域>.png（每片 ≤1024 宽）+ 索引 JSON
 */
const fs = require('fs');
const path = require('path');
const L = require('./criteria-lib.cjs');
const { getPixel, newImage, setPixel, savePNG, decodePNG } = require('../png.cjs');
const { renderLayers, loadRenderSet, Canvas, drawText } = require('../render-model.cjs');
const crownArc = require('./crown-arc.cjs');

const ROOT = L.ROOT;
const args = {};
for (const a of process.argv.slice(2)) { const i = a.indexOf('='); if (i > 0) args[a.slice(0, i)] = a.slice(i + 1); }
const OUTDIR = path.join(ROOT, args.out || 'build/art/v61-detail');

/** 区域表：{ 名称, 模型窗口(y0..y1, halfW), 视角 yaw, 参考 crop, 参考的模型窗口映射(参考 crop 覆盖的模型范围) }。 */
const REGIONS = [
    { name: '01-整把-正面', y0: -9.0, y1: 43.0, halfW: 8.0, yaw: 0, scale: 20, ref: 'crop-04-weapon-vertical', refSpan: { y0: 0, y1: 42.6 } },
    { name: '02-整把-侧面', y0: -9.0, y1: 43.0, halfW: 8.0, yaw: 90, scale: 20, ref: 'crop-09-blade-side', refSpan: { y0: 0, y1: 42.6 } },
    { name: '03-火冠', y0: 20.0, y1: 43.0, halfW: 7.5, yaw: 0, scale: 38, ref: 'crop-05-flame-crown', refSpan: { y0: 22, y1: 43 } },
    { name: '04-日轮螺旋', y0: 23.0, y1: 36.0, halfW: 5.5, yaw: 0, scale: 38, ref: 'crop-06-sun-spiral', refSpan: { y0: 23.5, y1: 35.5 } },
    { name: '05-熔柱（日轮下）', y0: 2.0, y1: 28.0, halfW: 5.5, yaw: 0, scale: 36, ref: 'crop-07-molten-column', refSpan: { y0: 2, y1: 27 } },
    { name: '06-握把', y0: -9.0, y1: 7.0, halfW: 5.0, yaw: 0, scale: 38, ref: 'crop-08-trunk-grip', refSpan: { y0: -9, y1: 6 } },
    { name: '07-握把藤纹', y0: -6.0, y1: 5.0, halfW: 4.0, yaw: 30, scale: 38, ref: 'crop-10-grip-veins', refSpan: { y0: -6, y1: 4 } },
    { name: '08-刃尖焰', y0: 17.0, y1: 44.0, halfW: 6.0, yaw: 0, scale: 36, ref: 'crop-02-blade-tip-flame', refSpan: { y0: 18, y1: 44 } },
    // ★ v61 ⑤：补侧面细节瓦片 —— 熔芯东西面现在贴的是 crop-09 描摹贴图，
    //   只有从侧面（yaw 90）才看得到；用户："实机侧保留 art-18..23 并补侧面细节机位"。
    { name: '09-侧面-熔柱近', y0: 4.0, y1: 27.0, halfW: 2.6, yaw: 90, scale: 44, ref: 'crop-09-blade-side', refSpan: { y0: 4, y1: 27 } },
    { name: '10-侧面-冠部近', y0: 20.0, y1: 43.0, halfW: 6.0, yaw: 90, scale: 40, ref: 'crop-09-blade-side', refSpan: { y0: 20, y1: 43 } },
    { name: '11-握把-近', y0: -9.0, y1: 6.0, halfW: 3.4, yaw: 90, scale: 44, ref: 'crop-08-trunk-grip', refSpan: { y0: -9, y1: 6 } },
];

/** ★ v61 ⑤：整刀覆盖表 —— 模型 y[-9,43] 每 4 单位一段，每段至少被 1 片（≥36 px/单位）覆盖。 */
function coverageReport(regions, minScale = 36) {
    const lo = -9, hi = 43, n = Math.round((hi - lo) / 4);
    const bands = [];
    for (let i = 0; i < n; i++) {
        const ya = lo + 4 * i, yb = ya + 4;
        const hit = regions.filter((r) => r.scale >= minScale && r.y0 <= ya + 0.01 && r.y1 >= yb - 0.01).map((r) => r.name);
        bands.push({ ya, yb, tiles: hit, ok: hit.length > 0 });
    }
    return { minScale, bands, covered: bands.filter((b) => b.ok).length, total: bands.length };
}

function resizeNN(img, w2, h2) {
    const out = newImage(w2, h2);
    for (let y = 0; y < h2; y++) for (let x = 0; x < w2; x++) {
        setPixel(out, x, y, getPixel(img, Math.min(img.width - 1, Math.floor((x * img.width) / w2)), Math.min(img.height - 1, Math.floor((y * img.height) / h2))));
    }
    return out;
}

function main() {
    const SCALE = Number(args.scale || 22);
    const set = loadRenderSet(path.join(ROOT, 'tools/art/render-set.json'));
    const tables = crownArc.parseTables();
    const proc = crownArc.layeredProcedural(tables, () => true, 'build/art/atlas-procflame.json');
    const sunLayer = set.layers.find((l) => l.name === 'sun');
    const layers = [...set.layers.filter((l) => l.name !== 'sun'), proc, sunLayer];

    fs.mkdirSync(OUTDIR, { recursive: true });
    const index = [];
    for (const r of REGIONS) {
        const SC = r.scale || SCALE;
        const hUnits = r.y1 - r.y0, wUnits = 2 * r.halfW;
        const H = Math.min(1024, Math.round(hUnits * SC)), W = Math.min(1024, Math.round(wUnits * SC));
        const pivotY = (r.y0 + r.y1) / 2;
        // 我方：直接按"该区域"渲染（pivot 放在区域中心 ⇒ 渲染画布就是这片瓦片）
        const view = { label: r.name, yaw: r.yaw, pitch: 0, width: W, height: H, scale: SC, pivot: [0, pivotY, 0], background: [0, 0, 0, 0] };
        const ours = renderLayers(layers, view, set.assetRoot).canvas.img;
        // 参考：整幅 crop 缩放到"同一 px/模型单位"，再按该 crop 覆盖的模型范围裁出本区域
        const refImg = L.loadRef(r.ref + '.png');
        const refSpanH = r.refSpan.y1 - r.refSpan.y0;
        const refScale = Math.round(refImg.height / refSpanH);            // 参考自身的 px/单位（取整）
        const y0px = Math.round((refImg.height / refSpanH) * (r.y1 - r.refSpan.y1));   // 上方超出的像素为负
        const cxpx = refImg.width / 2;
        const halfPx = Math.round(r.halfW * (refImg.height / refSpanH));
        const refCrop = newImage(W, H, [16, 16, 20, 255]);
        for (let y = 0; y < H; y++) for (let x = 0; x < W; x++) {
            const sy = Math.round(y0px + (y / SC) * (refImg.height / refSpanH));
            const sx = Math.round(cxpx - halfPx + (x / SC) * (refImg.height / refSpanH));
            if (sy >= 0 && sy < refImg.height && sx >= 0 && sx < refImg.width) setPixel(refCrop, x, y, getPixel(refImg, sx, sy));
        }
        const gap = 8;
        const out = newImage(W * 2 + gap, H + 16, [14, 14, 18, 255]);
        for (let y = 0; y < H; y++) for (let x = 0; x < W; x++) {
            setPixel(out, x, y + 16, getPixel(refCrop, x, y));
            setPixel(out, W + gap + x, y + 16, getPixel(ours, x, y));
        }
        drawText(out, `REF ${r.ref} (${refScale} px/u)`, 2, 3, [220, 220, 230, 255], 1);
        drawText(out, `OURS  ${r.name}  ${SC} px/u  y${r.y0}..${r.y1}`, W + gap + 2, 3, [255, 230, 180, 255], 1);
        const file = path.join(OUTDIR, r.name + '.png');
        savePNG(file, out);
        index.push({ name: r.name, file: path.relative(ROOT, file), size: { w: out.width, h: out.height }, scale: SC, window: { y0: r.y0, y1: r.y1, halfW: r.halfW }, yaw: r.yaw, ref: r.ref });
        console.log(`  ${r.name}: ${out.width}x${out.height}  (ours ${SC} px/u vs ${r.ref} ${refScale} px/u)`);
    }
    fs.writeFileSync(path.join(OUTDIR, 'index.json'), JSON.stringify({ generated: new Date().toISOString(), scale: SCALE, tiles: index }, null, 2));
    const cov = coverageReport(REGIONS);
    fs.writeFileSync(path.join(ROOT, 'build/art/v61-detail-coverage.json'),
        JSON.stringify({ generated: new Date().toISOString(), note: '整刀 4 单位分段 × 瓦片覆盖（≥36 px/单位）', ...cov }, null, 2));
    console.log(`细节图册 ${index.length} 片 → ${path.relative(ROOT, OUTDIR)}/（逐片 read_image 复核）`);
    console.log(`整刀覆盖：${cov.covered}/${cov.total} 段（≥${cov.minScale} px/单位）` +
        (cov.covered < cov.total ? '；缺 ' + cov.bands.filter((b) => !b.ok).map((b) => `[${b.ya},${b.yb}]`).join(',') : ''));
}

if (require.main === module) main();
module.exports = { REGIONS };

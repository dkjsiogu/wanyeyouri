'use strict';
/**
 * v53 观感对比（**先做正确分割**）—— 回答「要不要动调色板」这个必须先量后决的问题。
 *
 * ## 为什么需要重做分割
 * docs/evidence-log §9.2 记着：参考图（93CE 竖持）背景是亮粉白天，上一轮用「亮度 > 0.62 / 白热」
 * 当武器掩膜 ⇒ 天空被算成武器像素 ⇒ 参考侧量到 亮度 0.711、暗占比 5.7%（明显偏高），
 * 拿它当目标就会得出"我太暗、要提亮"的错误结论。本轮把参考侧换成**按构造排除背景**的口径。
 *
 * ## 三个试过、失败的口径（别再走）
 * 1. `skyDiff ∪ warm`（ref-weapon-profile 的合并掩膜）：亮粉白天满足"暖色"（h≥300 且 s>0.22），
 *    整片天空被算成武器 —— 保留 95% 像素（与本文件第一版实测一致）。
 * 2. 「像天空 = v≥0.86 且 s≤0.34」的边界泛洪：天空其实是白→粉→灰的渐变
 *    （实测 v 0.74~0.99、s 0.04~0.43），单一阈值只吃掉一部分 —— 保留 73%。
 * 3. 「局部梯度泛洪」（RGB 步长 ≤12）：天空吃干净了，但**熔柱特写那张的柱体内部太平滑**，
 *    泛洪顺着柱体长进去 —— crop-07 只剩 3.5%。
 *
 * ## 最终口径（两把尺子，各管一件事）
 * · **竖持全图（比例/整体观感）**：用 `ref-weapon-profile` 已审计的**逐行 lo/hi 几何掩膜**
 *   （`build/art/scratch/ref-weapon-rows.json`，由 `ref-weapon-profile.cjs rowsout=` 导出）。
 *   跨度本身就是审计过的基准 ⇒ 背景按构造排除，不依赖任何颜色阈值。
 * · **熔柱特写（材质基准）**：底就是白纸 ⇒ `纸白排除`（sat<0.18 且 lum>185）是**有效**掩膜。
 *
 * ## 我方口径
 * · 离线：渲染图 alpha 掩膜（含程序化焰瓣）——与参考侧同统计量、同 12 段分段；
 * · 实机（可选 `ingame=`）：截图色域掩膜（赤橙金/品红/极暗 ∪ 白热，再取最大连通域）。
 *
 * ## 决策规则
 * 「本体口径」（排除近白焰像素，只看材质色阶）下：
 *   |Δ亮度| ≤ 0.06 且 |Δ暗占比| ≤ 8pp  ⇒ **不动调色板**（差距来自白焰面积/渲染光照，不是色阶）
 *   否则按差值调 `gen-textures.cjs` 的 CORE_STOPS，并复测 selfcheck + color-probe + 实机贴图断言。
 *
 * 用法：
 *   node tools/art/crown-ref-brightness.cjs
 *   node tools/art/crown-ref-brightness.cjs ingame=run/screenshots/art-01-front.png icrop=600,140,760,600
 */
const fs = require('fs');
const path = require('path');
const { decodePNG, getPixel, newImage, setPixel, savePNG } = require('../png.cjs');
const { makeMask } = require('./ref-weapon-profile.cjs');
const { renderLayers, loadRenderSet } = require('../render-model.cjs');

const ROOT = path.resolve(__dirname, '../..');
const args = {};
for (const a of process.argv.slice(2)) { const i = a.indexOf('='); if (i > 0) args[a.slice(0, i)] = a.slice(i + 1); }

const lum = (r, g, b) => 0.299 * r + 0.587 * g + 0.114 * b;
const sat = (r, g, b) => { const mx = Math.max(r, g, b), mn = Math.min(r, g, b); return mx === 0 ? 0 : (mx - mn) / mx; };
const isWhiteHot = (r, g, b) => { const mx = Math.max(r, g, b), mn = Math.min(r, g, b); return mx > 216 && (mx - mn) / mx < 0.16; };

/** 全图统计（mask 内像素）：excludeWhite=true 时排除近白焰像素 =「本体口径」。 */
function stats(img, mask, W, H, excludeWhite) {
    let n = 0, sr = 0, sg = 0, sb = 0, sl = 0, ssat = 0, dark = 0, red = 0, white = 0, total = 0;
    for (let y = 0; y < H; y++) {
        for (let x = 0; x < W; x++) {
            const p = y * W + x;
            if (!mask[p]) continue;
            total++;
            const [r, g, b, a] = getPixel(img, x, y);
            if (a < 32) continue;
            if (excludeWhite && isWhiteHot(r, g, b)) { white++; continue; }
            const L = lum(r, g, b);
            n++; sr += r; sg += g; sb += b; sl += L; ssat += sat(r, g, b);
            if (L < 60) dark++;
            if (r > g * 1.6 && r > b * 1.6 && r > 120) red++;
        }
    }
    if (!n) return { n: 0, maskPx: total };
    return {
        n, maskPx: total,
        meanHex: '#' + [sr / n, sg / n, sb / n].map((v) => Math.round(v).toString(16).padStart(2, '0')).join('').toUpperCase(),
        lum: +(sl / n).toFixed(3), sat: +(ssat / n).toFixed(3),
        darkPct: +(dark / n * 100).toFixed(1), redDomPct: +(red / n * 100).toFixed(1),
        whitePct: +(white / total * 100).toFixed(1),
    };
}

/** 12 段（按掩膜高度归一化）的 亮度/饱和/暗占比 —— 与剪影口径同一套分段，便于逐段对齐。 */
function bands12(img, mask, W, H, excludeWhite) {
    let minY = 1e9, maxY = -1e9;
    for (let y = 0; y < H; y++) {
        for (let x = 0; x < W; x++) if (mask[y * W + x]) { minY = Math.min(minY, y); maxY = Math.max(maxY, y); break; }
    }
    if (minY > maxY) return [];
    const span = maxY - minY + 1;
    const out = [];
    for (let b = 0; b < 12; b++) {
        const y0 = minY + Math.round((b * span) / 12), y1 = minY + Math.round(((b + 1) * span) / 12) - 1;
        let n = 0, sl = 0, ss = 0, dark = 0;
        for (let y = y0; y <= y1; y++) {
            for (let x = 0; x < W; x++) {
                if (!mask[y * W + x]) continue;
                const [r, g, bl, a] = getPixel(img, x, y);
                if (a < 32) continue;
                if (excludeWhite && isWhiteHot(r, g, bl)) continue;
                const L = lum(r, g, bl);
                n++; sl += L; ss += sat(r, g, bl);
                if (L < 60) dark++;
            }
        }
        out.push(n ? { n, lum: +(sl / n).toFixed(1), sat: +(ss / n).toFixed(3), darkPct: +(dark / n * 100).toFixed(1) } : { n: 0 });
    }
    return out;
}

/** 参考侧主口径：已审计的逐行几何掩膜（ref-weapon-profile.cjs rowsout= 导出）。 */
function rowsMask(rowsJson, W, H) {
    const m = new Uint8Array(W * H);
    for (const r of rowsJson.rows) {
        if (r.y < 0 || r.y >= H) continue;
        for (let x = Math.max(0, r.lo); x <= Math.min(W - 1, r.hi); x++) m[r.y * W + x] = 1;
    }
    return m;
}

/** 参考侧材质口径：纸白底排除（crop-07 的底就是白纸）。 */
function paperMask(img, W, H) {
    const m = new Uint8Array(W * H);
    for (let y = 0; y < H; y++) {
        for (let x = 0; x < W; x++) {
            const [r, g, b, a] = getPixel(img, x, y);
            if (a < 128) continue;
            m[y * W + x] = (!(sat(r, g, b) < 0.18 && lum(r, g, b) > 185)) ? 1 : 0;
        }
    }
    return m;
}

/** 实机侧：赤橙金/品红/极暗 ∪ 白热（与参考侧同统计量；不取连通域 —— 展台上武器是主体，取连通域会把它切碎）。 */
function ingameMask(img, W, H) {
    const color = makeMask(img, 'redink');
    const white = makeMask(img, 'white');
    const m = new Uint8Array(W * H);
    for (let i = 0; i < W * H; i++) m[i] = color[i] || white[i] ? 1 : 0;
    return { mask: m };
}

function cropImg(img0, x0, y0, x1, y1) {
    const w = Math.min(img0.width, x1) - x0, h = Math.min(img0.height, y1) - y0;
    const img = newImage(w, h);
    for (let y = 0; y < h; y++) for (let x = 0; x < w; x++) setPixel(img, x, y, getPixel(img0, x + x0, y + y0));
    return { img, w, h, x0, y0 };
}

function vis(img, mask, W, H, out) {
    const o = newImage(W, H, [18, 18, 22, 255]);
    for (let y = 0; y < H; y++) {
        for (let x = 0; x < W; x++) {
            const p = y * W + x;
            if (mask[p]) setPixel(o, x, y, [235, 45, 45, 255]);
            else {
                const [r, g, b, a] = getPixel(img, x, y);
                if (a > 32) setPixel(o, x, y, [Math.round(r * 0.22), Math.round(g * 0.22), Math.round(b * 0.22), 255]);
            }
        }
    }
    fs.mkdirSync(path.dirname(out), { recursive: true });
    savePNG(out, o);
    return out;
}

function main() {
    const out = { generated: new Date().toISOString(), pipeline: '参考=逐行几何掩膜(审计跨度) / 材质=纸白排除；我方=alpha 掩膜' };

    // ① 参考·竖持（几何掩膜）
    const rowsPath = path.resolve(ROOT, args.rows || 'build/art/scratch/ref-weapon-rows.json');
    const rowsJson = JSON.parse(fs.readFileSync(rowsPath, 'utf8'));
    const [rx0, ry0] = rowsJson.crop.split(',').map(Number);
    const ref0 = decodePNG(path.join(ROOT, rowsJson.file));
    const refCrop = cropImg(ref0, rx0, ry0, ref0.width, ref0.height);
    const vMask = rowsMask(rowsJson, refCrop.w, refCrop.h);
    out.ref_vertical = {
        file: rowsJson.file, crop: rowsJson.crop, maskKind: 'rows(geometry)',
        maskPct: +(vMask.reduce((s, v) => s + v, 0) / (refCrop.w * refCrop.h) * 100).toFixed(1),
        maskPng: path.relative(ROOT, vis(refCrop.img, vMask, refCrop.w, refCrop.h, path.resolve(ROOT, 'build/art/v53-mask-ref-vertical.png'))),
        all: stats(refCrop.img, vMask, refCrop.w, refCrop.h, false),
        body: stats(refCrop.img, vMask, refCrop.w, refCrop.h, true),
        bandsBody: bands12(refCrop.img, vMask, refCrop.w, refCrop.h, true),
    };

    // ② 参考·熔柱（纸白排除，材质基准）
    const col0 = decodePNG(path.join(ROOT, 'reference/derived/crop-07-molten-column.png'));
    const cW = col0.width, cH = col0.height;
    const pMask = paperMask(col0, cW, cH);
    out.ref_column = {
        file: 'reference/derived/crop-07-molten-column.png', maskKind: 'paper-exclude',
        maskPct: +(pMask.reduce((s, v) => s + v, 0) / (cW * cH) * 100).toFixed(1),
        maskPng: path.relative(ROOT, vis(col0, pMask, cW, cH, path.resolve(ROOT, 'build/art/v53-mask-ref-column.png'))),
        all: stats(col0, pMask, cW, cH, false),
        body: stats(col0, pMask, cW, cH, true),
    };

    // ③ 我方·离线（alpha 掩膜，含程序化焰瓣）
    const set = loadRenderSet(path.join(ROOT, 'tools/art/render-set.json'));
    const proc = { name: 'procflame', model: 'build/art/procedural-flame.json', shading: 'emissive', alpha: 'cutout' };
    const view = set.views.find((v) => v.label === 'FRONT');
    const { canvas } = renderLayers([...set.layers, proc], view, set.assetRoot);
    const W = canvas.img.width, H = canvas.img.height;
    const aMask = new Uint8Array(W * H);
    for (let y = 0; y < H; y++) for (let x = 0; x < W; x++) aMask[y * W + x] = getPixel(canvas.img, x, y)[3] > 24 ? 1 : 0;
    out.mine_offline = {
        file: 'render:FRONT(+procflame)', maskKind: 'render-alpha',
        maskPct: +(aMask.reduce((s, v) => s + v, 0) / (W * H) * 100).toFixed(1),
        maskPng: path.relative(ROOT, vis(canvas.img, aMask, W, H, path.resolve(ROOT, 'build/art/v53-mask-mine.png'))),
        all: stats(canvas.img, aMask, W, H, false),
        body: stats(canvas.img, aMask, W, H, true),
        bandsBody: bands12(canvas.img, aMask, W, H, true),
    };

    // ④ 我方·实机（可选）
    if (args.ingame) {
        const img0 = decodePNG(path.resolve(ROOT, args.ingame));
        const [ix0, iy0, ix1, iy1] = (args.icrop || `0,0,${img0.width},${img0.height}`).split(',').map(Number);
        const ic = cropImg(img0, ix0, iy0, Math.min(ix1, img0.width), Math.min(iy1, img0.height));
        const { mask } = ingameMask(ic.img, ic.w, ic.h);
        out.mine_ingame = {
            file: args.ingame, crop: `${ix0},${iy0},${ix1},${iy1}`, maskKind: 'color-domain',
            maskPct: +(mask.reduce((s, v) => s + v, 0) / (ic.w * ic.h) * 100).toFixed(1),
            maskPng: path.relative(ROOT, vis(ic.img, mask, ic.w, ic.h, path.resolve(ROOT, 'build/art/v53-mask-ingame.png'))),
            all: stats(ic.img, mask, ic.w, ic.h, false),
            body: stats(ic.img, mask, ic.w, ic.h, true),
        };
    }

    // ⑤-a 材质同口径（**主判据**）：crop-07 熔柱（纸白掩膜，背景是白纸 ⇒ 掩膜有效） vs 我 core 贴图
    const corePath = path.resolve(ROOT, 'src/main/resources/assets/wanyeyouri/textures/item/blade/core.png');
    const coreImg = decodePNG(corePath);
    const coreMask = new Uint8Array(coreImg.width * coreImg.height);
    for (let y = 0; y < coreImg.height; y++) for (let x = 0; x < coreImg.width; x++) coreMask[y * coreImg.width + x] = getPixel(coreImg, x, y)[3] >= 128 ? 1 : 0;
    const refColBands = bands12(col0, pMask, cW, cH, false);
    const coreBands = bands12(coreImg, coreMask, coreImg.width, coreImg.height, false);
    const matCmp = refColBands.map((r, i) => {
        const m = coreBands[i] || { n: 0 };
        return r.n && m.n ? {
            band: i, refLum: r.lum, myLum: m.lum, dLum: +(m.lum - r.lum).toFixed(1),
            refSat: r.sat, mySat: m.sat, dSat: +(m.sat - r.sat).toFixed(3),
            refDark: r.darkPct, myDark: m.darkPct,
        } : { band: i, empty: true };
    }).filter((c) => !c.empty);
    const mMean = (k) => matCmp.reduce((s, c) => s + c[k], 0) / Math.max(1, matCmp.length);
    out.materialBands = {
        refFile: 'reference/derived/crop-07-molten-column.png(paper mask)',
        mineFile: 'src/main/resources/assets/wanyeyouri/textures/item/blade/core.png',
        bands: matCmp,
        mean_dLum: +mMean('dLum').toFixed(1), mean_dSat: +mMean('dSat').toFixed(3),
        mean_refLum: +mMean('refLum').toFixed(1), mean_myLum: +mMean('myLum').toFixed(1),
    };

    // ⑤-b 整武器逐带（**诊断**）：参考侧下半段仍会混进背景（武器是黑木柄却量到 95~126 亮度 / 18~30% 暗占比
    //     ⇒ 明显不可信），所以只用作方向性参考，不作为决策依据。
    const mineSide = out.mine_ingame || out.mine_offline;
    const cmp = out.ref_vertical.bandsBody.map((r, i) => {
        const m = mineSide.bandsBody[i] || { n: 0 };
        return r.n && m.n ? {
            band: i, refLum: r.lum, myLum: m.lum, dLum: +(m.lum - r.lum).toFixed(1),
            refDark: r.darkPct, myDark: m.darkPct, dDarkPct: +(m.darkPct - r.darkPct).toFixed(1),
            refSat: r.sat, mySat: m.sat, dSat: +(m.sat - r.sat).toFixed(3),
        } : { band: i, empty: true };
    });
    const valid = cmp.filter((c) => !c.empty);
    const mean = (k) => valid.reduce((s, c) => s + c[k], 0) / Math.max(1, valid.length);
    out.bandCompareWeapon = {
        caveat: '诊断口径：参考侧下半段（带 8~11）几何掩膜仍混入背景，其"黑木柄"被量成 95~126 亮度 —— 仅作方向参考',
        bands: cmp, mean_dLum_255: +mean('dLum').toFixed(1), mean_dDarkPct: +mean('dDarkPct').toFixed(1), mean_dSat: +mean('dSat').toFixed(3),
    };

    // ⑥ 决策（主判据 = 材质同口径）
    out.decision = {
        primary: 'material(crop-07 熔柱 vs core 贴图) 12 带',
        side: out.mine_ingame ? 'ingame' : 'offline',
        mean_dLum: out.materialBands.mean_dLum,
        mean_dSat: out.materialBands.mean_dSat,
        rule: '|材质 12 带平均 Δ亮度| ≤ 15（≈0.06）且 |Δ饱和| ≤ 0.08 ⇒ 不再动调色板',
        paletteChangeFurther: Math.abs(out.materialBands.mean_dLum) > 15 || Math.abs(out.materialBands.mean_dSat) > 0.08,
        note: '本轮已按上一版（Δ亮度 -4.2 / Δ饱和 +0.054）做了一次 CORE_STOPS 下移；本字段回答"还要不要再动"。',
    };
    const jsonPath = path.resolve(ROOT, args.out || 'build/art/v53-brightness.json');
    fs.mkdirSync(path.dirname(jsonPath), { recursive: true });
    fs.writeFileSync(jsonPath, JSON.stringify(out, null, 2));

    const fmt = (s) => s.n ? `${s.meanHex} lum=${s.lum} sat=${s.sat} dark=${s.darkPct}% red=${s.redDomPct}% 白热=${s.whitePct}% (n=${s.n})` : '(空)';
    console.log(`参考·竖持[几何掩膜 ${out.ref_vertical.maskPct}%] 全口径 ${fmt(out.ref_vertical.all)}`);
    console.log(`参考·竖持[几何掩膜] 本体口径 ${fmt(out.ref_vertical.body)}`);
    console.log(`参考·熔柱[纸白掩膜 ${out.ref_column.maskPct}%] 本体口径 ${fmt(out.ref_column.body)}`);
    console.log(`我方·离线[alpha ${out.mine_offline.maskPct}%] 全口径 ${fmt(out.mine_offline.all)}`);
    console.log(`我方·离线[alpha] 本体口径 ${fmt(out.mine_offline.body)}`);
    if (out.mine_ingame) console.log(`我方·实机[色域 ${out.mine_ingame.maskPct}%] 本体口径 ${fmt(out.mine_ingame.body)}`);
    console.log('整武器逐带（诊断口径，带 8~11 参考侧混背景、不可信）：');
    console.log('  band  refLum myLum  ΔLum   refDark myDark ΔDark  refSat mySat  ΔSat');
    for (const c of cmp) {
        if (c.empty) { console.log(`  ${String(c.band).padEnd(4)} (空)`); continue; }
        console.log(`  ${String(c.band).padEnd(5)} ${String(c.refLum).padEnd(6)} ${String(c.myLum).padEnd(6)} ${String(c.dLum).padEnd(6)} ${String(c.refDark).padEnd(7)} ${String(c.myDark).padEnd(6)} ${String(c.dDarkPct).padEnd(6)} ${String(c.refSat).padEnd(6)} ${String(c.mySat).padEnd(5)} ${c.dSat}`);
    }
    console.log('材质同口径逐带（**主判据**：crop-07 熔柱 vs core 贴图）：');
    console.log('  band  refLum myLum  ΔLum   refSat mySat  ΔSat   refDark myDark');
    for (const c of matCmp) {
        console.log(`  ${String(c.band).padEnd(5)} ${String(c.refLum).padEnd(6)} ${String(c.myLum).padEnd(6)} ${String(c.dLum).padEnd(6)} ${String(c.refSat).padEnd(6)} ${String(c.mySat).padEnd(5)} ${String(c.dSat).padEnd(6)} ${String(c.refDark).padEnd(7)} ${c.myDark}`);
    }
    console.log(`决策(${out.decision.side})：材质 12 带 平均 Δ亮度=${out.materialBands.mean_dLum}（均亮 参考 ${out.materialBands.mean_refLum} / 我 ${out.materialBands.mean_myLum}）`
        + ` Δ饱和=${out.materialBands.mean_dSat} ⇒ ${out.decision.paletteChangeFurther ? '还需要再动调色板' : '不再动调色板'}`);
    console.log(`mask: ${out.ref_vertical.maskPng} / ${out.ref_column.maskPng} / ${out.mine_offline.maskPng}`);
}

if (require.main === module) main();

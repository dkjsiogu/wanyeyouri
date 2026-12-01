'use strict';
/**
 * v51 观感数值探针 —— 把「木干偏炭黑 / 日轮偏奶油白 / 侧视枝量薄 / 图标偏暗」
 * 这四个"凭眼睛说"的遗留项，变成每次改完都能复测的数字。
 *
 * 参考侧口径：`reference/derived/crop-07-molten-column.png`（漫画熔柱特写）先按
 * "非纸白"掩膜（sat < 0.18 且 lum > 185 视为纸底）去掉背景，再统计柱体。
 * 注意它含白热顶端，所以只作**方向上界**参考，不与中段逐值对齐 —— 中段另有阈值。
 *
 * 用法：node tools/art/color-probe.cjs [--json]
 */
const fs = require('fs');
const path = require('path');
const { decodePNG, getPixel } = require('../png.cjs');

const ROOT = path.resolve(__dirname, '../..');
const BLADE = path.join(ROOT, 'src/main/resources/assets/wanyeyouri/textures/item/blade');
const lum = (r, g, b) => 0.299 * r + 0.587 * g + 0.114 * b;
const sat = (r, g, b) => {
    const mx = Math.max(r, g, b), mn = Math.min(r, g, b);
    return mx === 0 ? 0 : (mx - mn) / mx;
};
const hex = (r, g, b) => '#' + [r, g, b].map((v) => Math.round(v).toString(16).padStart(2, '0')).join('').toUpperCase();

/** 通用区域统计：region = {x0,y0,x1,y1}（含端点），keep 可选像素过滤器。 */
function regionStats(img, x0, y0, x1, y1, keep) {
    let n = 0, sr = 0, sg = 0, sb = 0, sumL = 0, dark = 0, redDom = 0, brightRed = 0;
    for (let y = y0; y <= y1; y++) {
        for (let x = x0; x <= x1; x++) {
            const [r, g, b, a] = getPixel(img, x, y);
            if (a < 128) continue;
            if (keep && !keep(r, g, b)) continue;
            n++; sr += r; sg += g; sb += b;
            const L = lum(r, g, b);
            sumL += L;
            if (L < 60) dark++;
            if (r > g * 1.6 && r > b * 1.6 && r > 120) redDom++;
            if (L > 95 && r > g * 1.5 && r > b * 1.5) brightRed++;
        }
    }
    return n === 0 ? { n: 0 } : {
        n,
        mean: [sr / n, sg / n, sb / n],
        meanHex: hex(sr / n, sg / n, sb / n),
        lum: sumL / n,
        darkPct: (dark / n) * 100,
        redDomPct: (redDom / n) * 100,
        brightRedPct: (brightRed / n) * 100,
    };
}

/** 参考熔柱：去掉纸白底后的柱体统计（整张 crop-07，方向上界）。 */
function refColumn() {
    const img = decodePNG(path.join(ROOT, 'reference/derived/crop-07-molten-column.png'));
    return regionStats(img, 0, 0, img.width - 1, img.height - 1, (r, g, b) => !(sat(r, g, b) < 0.18 && lum(r, g, b) > 185));
}

/** 日轮贴图的配方占比：白热 / 奶油 / 金 / 橙红。 */
function sunShares() {
    const img = decodePNG(path.join(BLADE, 'sun.png'));
    let tot = 0, white = 0, cream = 0, gold = 0, orange = 0, sumR = 0, sumG = 0, sumB = 0;
    for (let y = 0; y < img.height; y++) {
        for (let x = 0; x < img.width; x++) {
            const [r, g, b, a] = getPixel(img, x, y);
            if (a < 128) continue;
            tot++; sumR += r; sumG += g; sumB += b;
            const s = sat(r, g, b), v = Math.max(r, g, b) / 255;
            if (v > 0.9 && s < 0.14) white++;
            else if (v > 0.8 && s < 0.42) cream++;
            else if (v > 0.8 && s < 0.72) gold++;
            else if (v > 0.7) orange++;
        }
    }
    const pct = (v) => +((v / tot) * 100).toFixed(1);
    return {
        px: tot, meanHex: hex(sumR / tot, sumG / tot, sumB / tot),
        whitePct: pct(white), creamPct: pct(cream), goldPct: pct(gold), orangePct: pct(orange),
    };
}

/** 物品栏图标：非透明像素的亮度 / 暗占比。 */
function iconStats() {
    const img = decodePNG(path.join(ROOT, 'src/main/resources/assets/wanyeyouri/textures/item/wan_ye_you_ri.png'));
    let n = 0, sumL = 0, mx = 0, dark = 0;
    for (let y = 0; y < img.height; y++) {
        for (let x = 0; x < img.width; x++) {
            const [r, g, b, a] = getPixel(img, x, y);
            if (a < 128) continue;
            n++;
            const L = lum(r, g, b);
            sumL += L; mx = Math.max(mx, L);
            if (L < 60) dark++;
        }
    }
    return { n, lum: sumL / n, maxLum: mx, darkPct: (dark / n) * 100 };
}

/** 侧视体量：trunk 图层里"沿 z 伸出"的长构件数量 + 图层最大 z 半展（模型单位）。 */
function sideDepth() {
    const trunk = JSON.parse(fs.readFileSync(path.join(ROOT, 'src/main/resources/assets/wanyeyouri/models/item/blade/trunk.json'), 'utf8'));
    let zMembers = 0, longZ = 0, maxAbsZ = 0;
    for (const el of trunk.elements) {
        const zs = Math.abs(el.to[2] - el.from[2]);
        const xs = Math.abs(el.to[0] - el.from[0]);
        maxAbsZ = Math.max(maxAbsZ, Math.abs(el.from[2]), Math.abs(el.to[2]));
        if (zs > xs && zs > 0.5) zMembers++;
        if (zs > xs && zs >= 1.5) longZ++;
    }
    return { zMembers, longZBranches: longZ, maxAbsZ: +maxAbsZ.toFixed(3) };
}

/**
 * ★ v57：柱体色判据从"贴图中段 v20-44"（跨区域）换成 align-ref 的**同区域**读数。
 * 区域= crop-07 柱体窗口（y≥40%）↔ 我方 core 在日轮下沿以下；掩膜=两侧热材料掩膜的交集。
 * 老口径（coreMid）留作诊断打印，不再当红线 —— 工作单背景第 2/3 条。
 */
function alignedColumn() {
  try {
    const j = JSON.parse(fs.readFileSync(path.join(ROOT, 'build/art/v57-align-column.json'), 'utf8'));
    const r = j.sameRegion.wholeRef, o = j.sameRegion.wholeOurs;
    return { ref: r, ours: o, histL1Over2: j.sameRegion.histL1Over2, px: j.sameRegion.intersectPx, alignOk: j.ok };
  } catch (e) { return null; }
}
const aligned = alignedColumn();

const ref = refColumn();
const coreImg = decodePNG(path.join(BLADE, 'core.png'));
const mid = regionStats(coreImg, 0, 20, 23, 44);
const tip = regionStats(coreImg, 0, 0, 23, 10);
const root = regionStats(coreImg, 0, 46, 23, 63);
const sun = sunShares();
const icon = iconStats();
const depth = sideDepth();

const out = {
    refColumn: { meanHex: ref.meanHex, lum: +ref.lum.toFixed(1), darkPct: +ref.darkPct.toFixed(1), redDomPct: +ref.redDomPct.toFixed(1) },
    coreMid: {
        meanHex: mid.meanHex, lum: +mid.lum.toFixed(1), darkPct: +mid.darkPct.toFixed(1),
        redDomPct: +mid.redDomPct.toFixed(1), brightRedPct: +mid.brightRedPct.toFixed(1),
    },
    coreTip: { meanHex: tip.meanHex, lum: +tip.lum.toFixed(1) },
    coreRoot: { meanHex: root.meanHex, lum: +root.lum.toFixed(1), darkPct: +root.darkPct.toFixed(1) },
    sun,
    icon: { lum: +icon.lum.toFixed(1), maxLum: +icon.maxLum.toFixed(0), darkPct: +icon.darkPct.toFixed(1), px: icon.n },
    sideDepth: depth,
    columnAligned: aligned ? {
        ref: { meanHex: aligned.ref.meanHex, lum: aligned.ref.lum, darkPct: aligned.ref.darkPct, redDomPct: aligned.ref.redDomPct, px: aligned.px },
        ours: { meanHex: aligned.ours.meanHex, lum: aligned.ours.lum, darkPct: aligned.ours.darkPct, redDomPct: aligned.ours.redDomPct },
        histL1Over2: aligned.histL1Over2,
    } : null,
};

// v51 目标（改前基线：coreMid.lum 84.8 / darkPct 28.7、sun.creamPct 28.0、icon.lum 115.1 / darkPct 32.3、longZBranches 0）
const goals = {
    // ★ v57（④ 红线体检）：老的三条单向线（lum≥100 / dark≤20% / redDom≥60%）作废 —— 它们比的是
    //   "贴图中段 vs 参考整段柱体"，方向是反的（见 docs/art-direction.md §16）。新线 = **同区域参考带**：
    //   |Δ| 相对对齐后的参考读数；容差按 3 次实测（含极差）定，先量后定。
    column_lum_tol: 20,
    column_darkPct_tol: 8,
    column_redDomPct_tol: 15,
    column_histL1_max: 0.55,
    coreTip_lum_min: 180,
    sun_creamPct_max: 17,
    sun_goldPct_min: 15,
    // 图标没有参考图可对齐，目标是"比 v50 基线明显亮 + 墨线不再主导"：+13% 亮度、暗像素 -35%
    icon_lum_min: 130,
    icon_darkPct_max: 22,
    sideDepth_longZBranches_min: 6,
    sideDepth_maxAbsZ_min: 3.6,
};
const verdict = {
    column_lum: !!out.columnAligned && Math.abs(out.columnAligned.ref.lum - out.columnAligned.ours.lum) <= goals.column_lum_tol,
    column_dark: !!out.columnAligned && Math.abs(out.columnAligned.ref.darkPct - out.columnAligned.ours.darkPct) <= goals.column_darkPct_tol,
    column_redDom: !!out.columnAligned && Math.abs(out.columnAligned.ref.redDomPct - out.columnAligned.ours.redDomPct) <= goals.column_redDomPct_tol,
    column_hist: !!out.columnAligned && out.columnAligned.histL1Over2 <= goals.column_histL1_max,
    coreTip_hot: out.coreTip.lum >= goals.coreTip_lum_min,
    sun_not_creamy: out.sun.creamPct <= goals.sun_creamPct_max && out.sun.goldPct >= goals.sun_goldPct_min,
    icon_bright: out.icon.lum >= goals.icon_lum_min && out.icon.darkPct <= goals.icon_darkPct_max,
    side_depth: out.sideDepth.longZBranches >= goals.sideDepth_longZBranches_min && out.sideDepth.maxAbsZ >= goals.sideDepth_maxAbsZ_min,
};

if (process.argv.includes('--json')) {
    console.log(JSON.stringify({ out, goals, verdict }, null, 2));
} else {
    console.log(`REF crop-07 柱体    ${out.refColumn.meanHex}  lum=${out.refColumn.lum} dark=${out.refColumn.darkPct}% redDom=${out.refColumn.redDomPct}%`);
    console.log(`core 中段 v20-44    ${out.coreMid.meanHex}  lum=${out.coreMid.lum} dark=${out.coreMid.darkPct}% redDom=${out.coreMid.redDomPct}%   [★v57 起仅诊断，不作红线]`);
    if (out.columnAligned) {
        const a = out.columnAligned;
        console.log(`柱体·同区域(align-ref)  参考 ${a.ref.meanHex} lum=${a.ref.lum} dark=${a.ref.darkPct}% redDom=${a.ref.redDomPct}%  vs  我方 ${a.ours.meanHex} lum=${a.ours.lum} dark=${a.ours.darkPct}% redDom=${a.ours.redDomPct}%  [|Δlum|≤${goals.column_lum_tol} |Δdark|≤${goals.column_darkPct_tol}% |ΔredDom|≤${goals.column_redDomPct_tol}% histL1/2≤${goals.column_histL1_max}]`);
        console.log(`                        |Δlum|=${Math.abs(a.ref.lum - a.ours.lum).toFixed(1)}  |Δdark|=${Math.abs(a.ref.darkPct - a.ours.darkPct).toFixed(1)}%  |ΔredDom|=${Math.abs(a.ref.redDomPct - a.ours.redDomPct).toFixed(1)}%  histL1/2=${a.histL1Over2}（交集 ${a.ref.px}px）`);
    } else {
        console.log('柱体·同区域(align-ref)  缺 build/art/v57-align-column.json —— 先跑 node tools/art/align-ref.cjs');
    }
    console.log(`core 顶端 v0-10     ${out.coreTip.meanHex}  lum=${out.coreTip.lum}   [白热 lum≥${goals.coreTip_lum_min}]`);
    console.log(`core 根部 v46-63    ${out.coreRoot.meanHex}  lum=${out.coreRoot.lum} dark=${out.coreRoot.darkPct}%`);
    console.log(`sun                 ${out.sun.meanHex}  白=${out.sun.whitePct}% 奶油=${out.sun.creamPct}% 金=${out.sun.goldPct}% 橙红=${out.sun.orangePct}%   [奶油≤${goals.sun_creamPct_max}% 金≥${goals.sun_goldPct_min}%]`);
    console.log(`icon                lum=${out.icon.lum} max=${out.icon.maxLum} dark=${out.icon.darkPct}%   [lum≥${goals.icon_lum_min} dark≤${goals.icon_darkPct_max}%]`);
    console.log(`sideDepth           z 向构件=${out.sideDepth.zMembers} 长 z 枝(≥1.5)=${out.sideDepth.longZBranches} maxAbsZ=${out.sideDepth.maxAbsZ}   [长枝≥${goals.sideDepth_longZBranches_min} maxAbsZ≥${goals.sideDepth_maxAbsZ_min}]`);
    const bad = Object.entries(verdict).filter(([, ok]) => !ok).map(([k]) => k);
    console.log('verdict: ' + (bad.length ? 'TODO ' + bad.join(',') : 'ALL GREEN'));
}
fs.mkdirSync(path.join(ROOT, 'build/art'), { recursive: true });
fs.writeFileSync(path.join(ROOT, 'build/art/v51-color-probe.json'), JSON.stringify({ out, goals, verdict }, null, 2));

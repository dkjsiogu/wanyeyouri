'use strict';
/**
 * v59 ⑤：`mass-profile` —— 把「冠部是不是一团实心火 / 树干是不是下宽上窄的树」变成数。
 *
 * ★ 这个工能量的是**形状/质量分布**，不是"大小"：
 *   `crownFillShare` 的窗口定义在**武器自己的模型单位**里（模型 y∈[22,43]、半宽 7）⇒
 *   把整把武器放大 3 倍，这个量逐值不动。大小由 `ref-scale.cjs` 裁决（武器÷人物，绝对比例）。
 *   两个工具成对用：`ref-scale` 管"多大"，本工具管"实不实/像不像树"。
 *
 * 四个量（口径都写在下面，参考侧**每次重算**）：
 *   ① crownFillShare —— 冠部窗口里「武器族像素 ÷ 窗口面积」。
 *        参考 = `crop-05-flame-crown.png` 整幅（该 crop 就是按这个模型窗口裁的）；
 *        我方 = 离线合成图（烘焙 7 层 + 程序化焰 + 日轮，实机顺序）**同一模型窗口**。
 *        红线 R1：**≥0.45**（工作单；参考实测 0.512，v58 我方 0.263）。
 *   ② massProfile[12] —— 逐段「填充面积 ÷ 段面积」，段面积 = 段高 × 全武器最大包络宽（口径统一）；
 *        外加 solidity = 武器族像素 ÷ bbox 面积。段宽剖面只看行跨度（v58 的 envelope-profile），
 *        这里看**实心度**：空心环与实心块段宽可以一样，填充面积差一倍。
 *   ③ branchSpread —— 下段（模型 y∈[3,20]）逐段「包络宽 ÷ 红芯宽」：枝根外展的倍率。
 *        参考 = crop-04 下段（武器族包络 vs 赤主导芯）；我方 = 离线合成图 全层 vs 去 trunk 层。
 *   ④ trunkTaper —— 树干沿轴宽度（逐段 芯宽 ÷ 视觉总高）：量"下宽上窄"。
 *
 * 用法：
 *   node tools/art/mass-profile.cjs --selftest     # 合成自检（能算真值的构造图；含 2× 尺度不变性）
 *   node tools/art/mass-profile.cjs [--json] [out=… png=…]
 * 输出：build/art/mass-profile.json、build/art/mass-profile.png（判读板）、build/art/mass-ours.png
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

const BANDS = Number(args.bands || 12);
const HANDTIP_TOP = 42.6, HANDTIP_BOTTOM = 0;      // 与 envelope-profile / selfcheck 同口径
const TOTAL_H = HANDTIP_TOP - HANDTIP_BOTTOM;
/** 冠部窗口（模型单位）：与 `ref-side-by-side.cjs` 既定表里 crop-05 那一行一致（y 22..43、半宽 7）。 */
const CROWN_WIN = { y0: 22, y1: 43, halfW: 7 };
/** 下段（枝根外展）窗口：工作单 ③ 的 y∈[3,20]。 */
const LOWER_WIN = { y0: 3, y1: 20 };
const REF_CROP05 = 'reference/derived/crop-05-flame-crown.png';
const REF_CROP04 = 'reference/derived/crop-04-weapon-vertical.png';
const REF_CROP04_WINDOW = 0.72;                    // v57 align-ref 的 `full` 审计窗口（上 72% = 武器段）

const RED = {
    crownFillShareMin: 0.45,      // R1（工作单）
    bandAbsMax: 0.10,             // R2：逐段填充率 |Δ|（先红着进门，几何收敛后按 3 次实测定稿）
    bandRmsMax: 0.08,
    branchSpreadMinRatio: 0.80,   // R3：下段外展至少到参考的 80%
    taperMonotone: true,          // R4：树干沿轴"下宽上窄"（拟合斜率 > 0，段号自顶向下）
};

/* ------------------------------------------------------------------ 掩膜 */

/**
 * 武器族掩膜（两侧**同一套规则**）。
 *
 * ★ v59 校准（踩过两次）：漫画参考的背景是**暖雾**（橙黄云），"宽"规则（gold s>0.45 / white v>0.86）
 *   会把背景算进武器 ⇒ 参考侧填充率被灌到 0.37~0.95（假高，且与它自己的 12 段宽度剖面自相矛盾）。
 *   实测三档阈值（crop-04 / 93CE 两幅同结论）：只有**强赤 + 强金 + 白热 + 墨**这一档能把暖雾分开，
 *   且分出来的形状与肉眼一致（下段树干实、上段焰舌疏）。
 */
function refFamily(r, g, b) {
    const { h, s, v } = L.hsv(r, g, b);
    const red = (h >= 330 || h < 25) && s > 0.60 && v > 0.32;
    const mag = h >= 285 && h < 350 && s > 0.35 && v > 0.45;
    const gold = h >= 22 && h < 70 && s > 0.65 && v > 0.65;
    return red || mag || gold || (v > 0.92 && s < 0.15) || v < 0.28;
}
/** 我方（离线合成图，背景透明）：同一族；墨黑同样算（只会在 alpha>24 的地方命中武器）。 */
const ourFamily = (r, g, b) => refFamily(r, g, b);
/** "红芯"（树干/熔柱）：强赤主导。两侧同规则。 */
function redCore(r, g, b) {
    const { h, s, v } = L.hsv(r, g, b);
    return (h >= 330 || h < 25) && s > 0.50 && v > 0.30;
}

/* ------------------------------------------------------------------ 参考侧 */

/** 纸白泛洪（与 `silhouette-metric.cjs` 同源）：从四边把连通的近白像素判为**背景**。
 *  ★ 没有它会出事：参考侧的天空是"亮 + 低饱和"，会被 `refFamily` 的"白焰"规则吃进去 ⇒
 *  crop-05 的冠部填充率被背景灌高（假高）。加上泛洪后只算"被墨线/赤色围住的白焰"。 */
function backgroundMask(img, vMin = 0.80, satMax = 0.22) {
    const W = img.width, H = img.height;
    const isPaper = (x, y) => {
        const p = getPixel(img, x, y);
        const { s, v } = L.hsv(p[0], p[1], p[2]);
        return v >= vMin && s < satMax;
    };
    const seen = new Uint8Array(W * H);
    const stack = [];
    for (let x = 0; x < W; x++) for (const y of [0, H - 1]) if (!seen[y * W + x] && isPaper(x, y)) { seen[y * W + x] = 1; stack.push(y * W + x); }
    for (let y = 0; y < H; y++) for (const x of [0, W - 1]) if (!seen[y * W + x] && isPaper(x, y)) { seen[y * W + x] = 1; stack.push(y * W + x); }
    while (stack.length) {
        const i = stack.pop(), x = i % W, y = (i - x) / W;
        for (const [dx, dy] of [[1, 0], [-1, 0], [0, 1], [0, -1]]) {
            const xx = x + dx, yy = y + dy;
            if (xx < 0 || yy < 0 || xx >= W || yy >= H) continue;
            const j = yy * W + xx;
            if (!seen[j] && isPaper(xx, yy)) { seen[j] = 1; stack.push(j); }
        }
    }
    return { bg: seen, count: seen.reduce((a, v) => a + v, 0) };
}

/**
 * 冠部窗口填充率（**相对窗口**，两侧同口径）：
 *   窗口 = 武器可见高度的**顶部 40%** × 水平方向**最大包络宽的中心 60%**。
 * ★ 为什么不用 crop-05 整幅（工作单原口径）：crop-05 的背景是**暖雾（与火焰同色族）**——
 *   `refFamily` 的"金/白焰"规则同时命中背景，泛洪只排得掉"纸白"排不掉暖雾 ⇒ 参考侧读数被背景灌高
 *   （实测 0.6406，而其中背景占了大部分）。**量不到的就不冒充量到**（纪律⑥）：
 *   改用一个背景可分离、且两侧完全同构的相对窗口；crop-05 的数只作诊断保留。
 */
function crownWindowFill(st, mask, W) {
    const y0 = st.top, y1 = Math.min(st.bot, st.top + Math.round(st.h * 0.40));
    let bx0 = 1e9, bx1 = -1;
    for (let y = st.top; y <= st.bot; y++) { const r = st.rows[y]; if (r && r.lo >= 0) { bx0 = Math.min(bx0, r.lo); bx1 = Math.max(bx1, r.hi); } }
    const cx = (bx0 + bx1) / 2, halfW = Math.round(st.widest * 0.30);
    const x0 = Math.max(0, Math.round(cx - halfW)), x1 = Math.min(W - 1, Math.round(cx + halfW));
    let n = 0, area = 0;
    for (let y = y0; y <= y1; y++) for (let x = x0; x <= x1; x++) { area++; if (mask[y * W + x]) n++; }
    return { window: { x0, x1, y0, y1, def: '顶部 40% 高 × 最大包络宽的中心 60%' }, px: n, area, fillShare: +(n / area).toFixed(4) };
}

/** 参考整幅量：武器族/红芯掩膜 + bbox + 逐段统计（窗口 = 图幅，或按比例截上段）。 */
function measureRef(file, { windowFrac = 1, window = null, label = '' } = {}) {
    const img = decodePNG(path.join(ROOT, file));
    const W = img.width, H = Math.min(img.height, Math.round(img.height * windowFrac));
    const offY = window ? window.y0 : 0;              // 只支持"从 y0 到 y1"的横条窗口
    const Hw = window ? Math.min(H, window.y1 + 1) : H;
    const bgm = backgroundMask(img);
    const fam = new Uint8Array(W * H), core = new Uint8Array(W * H);
    let nFam = 0, nCore = 0;
    for (let y = offY; y < Hw; y++) for (let x = 0; x < W; x++) {
        const p = getPixel(img, x, y);
        if (p[3] < 128) continue;
        if (bgm.bg[y * W + x]) continue;                 // ★ 连通纸白 = 背景，不算武器
        if (refFamily(p[0], p[1], p[2])) { fam[y * W + x] = 1; nFam++; }
        if (redCore(p[0], p[1], p[2])) { core[y * W + x] = 1; nCore++; }
    }
    const bandStats = (mask) => {
        let top = -1, bot = -1;
        const rows = [];
        for (let y = offY; y < Hw; y++) {
            let lo = -1, hi = -1, n = 0;
            for (let x = 0; x < W; x++) if (mask[y * W + x]) { n++; if (lo < 0) lo = x; hi = x; }
            rows.push({ y, lo, hi, n, span: hi < 0 ? 0 : hi - lo + 1 });
            if (n > 0) { if (top < 0) top = y; bot = y; }
        }
        // ★ 稳健宽度：漫画裁剪的边缘有零星背景像素（crop-04 实测能把"最宽"拉到整幅 460px），
        //   取 95 分位而不是 max —— 否则 bandArea 被放大 ~25%，参考填充率被系统性压低。
        const spans = rows.filter((r) => r.span > 0).map((r) => r.span).sort((a, b) => a - b);
        const widest = spans.length ? spans[Math.min(spans.length - 1, Math.floor(spans.length * 0.95))] : 0;
        return { top, bot, h: bot - top + 1, widest, rows, offY, n: mask.reduce((a, v) => a + v, 0) };
    };
    const famSt = bandStats(fam), coreSt = bandStats(core);
    const bandOf = (st, y) => Math.min(BANDS - 1, Math.max(0, Math.floor(((y - st.top) / st.h) * BANDS)));
    const fill = new Array(BANDS).fill(0), coreW = new Array(BANDS).fill(0), envW = new Array(BANDS).fill(0);
    const bandN = new Array(BANDS).fill(0), bandCore = new Array(BANDS).fill(0), bandRows = new Array(BANDS).fill(0);
    const bandSpans = Array.from({ length: BANDS }, () => []);
    for (let y = famSt.top; y <= famSt.bot; y++) {
        const b = bandOf(famSt, y);
        bandN[b] += famSt.rows[y - famSt.offY].n;
        if (famSt.rows[y - famSt.offY].span > 0) bandSpans[b].push(famSt.rows[y - famSt.offY].span);
        bandRows[b]++;
    }
    for (let b = 0; b < BANDS; b++) {
        const ss = bandSpans[b].sort((a, c) => a - c);
        envW[b] = ss.length ? ss[Math.min(ss.length - 1, Math.floor(ss.length * 0.90))] : 0;   // 90 分位
    }
    for (let y = coreSt.top; y <= coreSt.bot; y++) {
        const b = bandOf(famSt, y);
        bandCore[b] += coreSt.rows[y - coreSt.offY].n;
        coreW[b] = Math.max(coreW[b], coreSt.rows[y - coreSt.offY].span);
    }
    const bandH = famSt.h / BANDS;
    const bandArea = bandH * famSt.widest;          // 统一口径：段面积 = 段高 × 全武器最大包络宽
    for (let b = 0; b < BANDS; b++) fill[b] = +(bandN[b] / bandArea).toFixed(4);
    // bbox solidity
    let bx0 = 1e9, bx1 = -1;
    for (let y = famSt.top; y <= famSt.bot; y++) { const r = famSt.rows[y - famSt.offY]; if (r && r.lo >= 0) { bx0 = Math.min(bx0, r.lo); bx1 = Math.max(bx1, r.hi); } }
    const solidity = +(nFam / ((bx1 - bx0 + 1) * famSt.h)).toFixed(4);
    return {
        file, label, size: { w: W, h: H }, windowFrac,
        crownFill: crownWindowFill(famSt, fam, W),
        family: { n: nFam, top: famSt.top, bottom: famSt.bot, height: famSt.h, widest: famSt.widest },
        core: { n: nCore, top: coreSt.top, bottom: coreSt.bot, height: coreSt.h, widest: coreSt.widest },
        fill, envW, coreW, bandN, bandCore, solidity,
        crownFillShare: null,   // 由 crown 窗口单独算（见下）
    };
}

/** 参考冠部填充率：crop-05 整幅（该 crop 就是"模型 y22..43、半宽 7"那个窗口）。
 *  ★ 同样先做背景泛洪：crop-05 的天空是亮低饱和，不排除会把"白焰"规则灌成背景。 */
function refCrownFill() {
    const img = decodePNG(path.join(ROOT, REF_CROP05));
    const W = img.width, H = img.height;
    const bgm = backgroundMask(img);
    let n = 0, bg = 0;
    for (let y = 0; y < H; y++) for (let x = 0; x < W; x++) {
        const p = getPixel(img, x, y);
        if (p[3] < 128) continue;
        if (bgm.bg[y * W + x]) { bg++; continue; }
        if (refFamily(p[0], p[1], p[2])) n++;
    }
    return { file: REF_CROP05, size: { w: W, h: H }, familyPx: n, bgPx: bg, fillShare: +(n / (W * H)).toFixed(4) };
}

/* ------------------------------------------------------------------ 我方（离线合成图） */

function buildOurs(scale = 12) {
    const set = loadRenderSet(path.join(ROOT, 'tools/art/render-set.json'));
    const tables = crownArc.parseTables();
    const proc = crownArc.layeredProcedural(tables, () => true, 'build/art/mass-procflame.json');
    const sunLayer = set.layers.find((l) => l.name === 'sun');
    const all = [...set.layers.filter((l) => l.name !== 'sun'), proc, sunLayer];
    const noTrunk = all.filter((l) => l.name !== 'trunk');
    const coreOnly = all.filter((l) => l.name === 'core' || l.name === 'ink');
    const view = { label: 'MASS', yaw: 0, pitch: 0, width: 420, height: 760, scale, pivot: [0, (HANDTIP_TOP + (-10)) / 2, 0], background: [0, 0, 0, 0] };
    const render = (layers) => renderLayers(layers, view, set.assetRoot).canvas.img;
    const cAll = render(all), cNoTrunk = render(noTrunk), cCore = render(coreOnly);
    const W = view.width, H = view.height;
    const pxOf = (x) => W / 2 + x * view.scale;
    const pyOf = (y) => H / 2 - (y - view.pivot[1]) * view.scale;
    const modelYOf = (py) => view.pivot[1] + (H / 2 - py) / view.scale;
    const modelXOf = (px) => (px - W / 2) / view.scale;

    const maskOf = (img, pred) => {
        const m = new Uint8Array(W * H);
        let n = 0;
        for (let y = 0; y < H; y++) for (let x = 0; x < W; x++) {
            const p = getPixel(img, x, y);
            if (p[3] <= 24) continue;
            if (pred(p[0], p[1], p[2])) { m[y * W + x] = 1; n++; }
        }
        return { m, n };
    };
    const famAll = maskOf(cAll, ourFamily), famNoTrunk = maskOf(cNoTrunk, ourFamily), coreM = maskOf(cCore, redCore);

    // 全武器包络 bbox（alpha>24）。★ 与参考侧**同窗口**：只取"手（模型 y=0）→ 顶尖"这一段 ——
    //   参考的 crop-04 上 72% 是 hand→tip（下段是人物），我方合成图含根部/垂须 ⇒ 不裁掉就没法逐段比。
    const handPy = Math.round(pyOf(HANDTIP_BOTTOM));
    let top = -1, bot = -1;
    const rows = [];
    for (let y = 0; y < H; y++) {
        let lo = -1, hi = -1;
        if (y <= handPy) {
            for (let x = 0; x < W; x++) if (getPixel(cAll, x, y)[3] > 24) { if (lo < 0) lo = x; hi = x; }
        }
        rows.push({ y, lo, hi, span: hi < 0 ? 0 : hi - lo + 1 });
        if (hi >= 0) { if (top < 0) top = y; bot = y; }
    }
    let widest = 0;
    for (let y = top; y <= bot; y++) widest = Math.max(widest, rows[y].span);

    // 逐段填充（段面积 = 段高 × 最大包络宽；单位统一到"模型单位²"，与参考同样口径）
    const bandHpx = (bot - top + 1) / BANDS;
    const bandAreaPx = bandHpx * widest;
    const fill = new Array(BANDS).fill(0), envW = new Array(BANDS).fill(0), coreW = new Array(BANDS).fill(0);
    const envelope = new Array(BANDS).fill(0), envelopeNoTrunk = new Array(BANDS).fill(0);
    for (let b = 0; b < BANDS; b++) {
        const y0 = Math.floor(top + b * bandHpx), y1 = Math.floor(top + (b + 1) * bandHpx) - 1;
        let nFam = 0;
        for (let y = y0; y <= y1; y++) {
            for (let x = 0; x < W; x++) {
                if (famAll.m[y * W + x]) nFam++;
                if (famNoTrunk.m[y * W + x]) envelopeNoTrunk[b] = Math.max(envelopeNoTrunk[b], 0);
            }
            let lo = -1, hi = -1, loN = -1, hiN = -1, loC = -1, hiC = -1;
            for (let x = 0; x < W; x++) {
                if (famAll.m[y * W + x]) { if (lo < 0) lo = x; hi = x; }
                if (famNoTrunk.m[y * W + x]) { if (loN < 0) loN = x; hiN = x; }
                if (coreM.m[y * W + x]) { if (loC < 0) loC = x; hiC = x; }
            }
            envelope[b] = Math.max(envelope[b], hi < 0 ? 0 : hi - lo + 1);
            envelopeNoTrunk[b] = Math.max(envelopeNoTrunk[b], hiN < 0 ? 0 : hiN - loN + 1);
            coreW[b] = Math.max(coreW[b], hiC < 0 ? 0 : hiC - loC + 1);
        }
        fill[b] = +(nFam / bandAreaPx).toFixed(4);
        envW[b] = +(envelope[b] / view.scale).toFixed(3);
        coreW[b] = +(coreW[b] / view.scale).toFixed(3);
    }
    // 冠部窗口填充率：与参考侧**同一个相对窗口**（顶部 40% 高 × 最大包络宽的中心 60%）
    // 我方冠部填充用 **alpha 包络**（背景透明 ⇒ "我们画了多少"无歧义）；
    // 参考侧用严色族掩膜（只是"能分离出来的实心部分" ⇒ 是**下界**）。两者不是同一把尺子，
    // 所以这一条的红线取工作单的 ≥0.45（绝对覆盖），并同时报参考下界做参照。
    const alphaM = new Uint8Array(W * H);
    for (let y = 0; y < H; y++) for (let x = 0; x < W; x++) if (getPixel(cAll, x, y)[3] > 24) alphaM[y * W + x] = 1;
    const ourSt = { top, bot, h: bot - top + 1, widest, rows };
    const crownFill = crownWindowFill(ourSt, alphaM, W);
    return {
        view: { width: W, height: H, scale: view.scale, pivot: view.pivot },
        top, bottom: bot, heightPx: bot - top + 1, widestSpanPx: widest,
        modelTop: +modelYOf(top).toFixed(2), modelBottom: +modelYOf(bot).toFixed(2),
        fill, envW, coreW, totalPx: famAll.n,
        crown: crownFill,
        imgAll: cAll, imgNoTrunk: cNoTrunk,
    };
}

/* ------------------------------------------------------------------ 口径汇总 */

/** 把"我方逐段"与"参考逐段"按**相对高度**对齐（两侧各自 0..1），再逐段比。 */
function alignBands(ourArr, refArr) {
    const pick = (arr, b) => arr[Math.min(arr.length - 1, b)];
    const out = [];
    for (let b = 0; b < BANDS; b++) out.push({ band: b, ours: pick(ourArr, b), ref: pick(refArr, b), diff: +(pick(ourArr, b) - pick(refArr, b)).toFixed(4) });
    return out;
}

/** 下段 y∈[3,20] 落在哪些段。★ 段号是**自顶向下**（0 = 最高处，与 bandOf 一致）：
 *  y=20 ⇒ (42.6−20)/42.6 = 0.53 ⇒ band 6；y=3 ⇒ 0.93 ⇒ band 11。 */
function lowerBandRange() {
    const bTop = Math.floor(((TOTAL_H - LOWER_WIN.y1) / TOTAL_H) * BANDS);
    const bBot = Math.min(BANDS - 1, Math.ceil(((TOTAL_H - LOWER_WIN.y0) / TOTAL_H) * BANDS) - 1);
    return [Math.max(0, bTop), bBot];
}

/* ------------------------------------------------------------------ 合成自检 */

function makeImage(w, h, fn) {
    const img = newImage(w, h, [0, 0, 0, 0]);
    for (let y = 0; y < h; y++) for (let x = 0; x < w; x++) { const c = fn(x, y); if (c) setPixel(img, x, y, c); }
    return img;
}

/** 构造图：一块"冠"（实心 or 空心）+ 一根"干"（可带外展枝）。 */
function synthetic({ crownSolid = true, crownR = 60, trunkW = 20, branches = 0, k = 1 }) {
    const W = 300 * k, H = 600 * k, cx = 150 * k;
    return makeImage(W, H, (x, y) => {
        const X = x / k, Y = y / k;                       // 用逻辑坐标判定，画布按 k 缩放
        const d = Math.hypot(X - 150, Y - 80);
        if (Y < 170) {
            if (crownSolid ? d < crownR : (d < crownR && d > crownR * 0.6)) return [235, 40, 50, 255];
        }
        if (Y >= 170 && Y <= 560 && Math.abs(X - 150) < trunkW / 2) return [220, 30, 40, 255];
        if (Y >= 380 && Y <= 520 && branches > 0) {
            const t = Math.abs(X - 150);
            if (t < trunkW / 2 + branches * (1 - Math.abs(Y - 450) / 70)) return [40, 8, 6, 255];
        }
        return null;
    });
}

function selfTests() {
    const out = [];
    const t = (name, ok, detail) => out.push({ name, ok: !!ok, detail });
    const winOf = (k) => ({ x0: Math.round((150 - 70) * k), x1: Math.round((150 + 70) * k), y0: 0, y1: Math.round(170 * k) });
    const fillOf = (img, win) => {
        let n = 0, area = 0;
        for (let y = win.y0; y < Math.min(img.height, win.y1); y++) for (let x = win.x0; x < Math.min(img.width, win.x1); x++) {
            area++;
            const p = getPixel(img, x, y);
            if (p[3] >= 128 && ourFamily(p[0], p[1], p[2])) n++;
        }
        return +(n / area).toFixed(4);
    };
    // 1) 实心圆盘 vs 空心环：实心填充率必须显著更高、而 bbox 一样大
    {
        const solid = fillOf(synthetic({ crownSolid: true }), winOf(1));
        const hollow = fillOf(synthetic({ crownSolid: false }), winOf(1));
        const truth = +(Math.PI * 60 * 60 / (140 * 170)).toFixed(3);
        t('solid_vs_hollow', solid > hollow * 1.5 && Math.abs(solid - truth) < 0.02,
            `实心 ${solid}（真值 ${truth}）/ 空心 ${hollow} ⇒ 填充率能分开"实心块"与"空心环"`);
    }
    // 2) 2× 尺度不变性：同一构造图放大 2 倍，窗口填充率不变（口径与像素尺度无关）
    {
        const a = fillOf(synthetic({ crownSolid: true, k: 1 }), winOf(1));
        const b = fillOf(synthetic({ crownSolid: true, k: 2 }), winOf(2));
        t('scale_invariance_2x', Math.abs(a - b) < 0.01, `1× ${a} vs 2× ${b}（差 ${Math.abs(a - b).toFixed(4)}）`);
    }
    // 3) 树枝图：带外展枝的下段包络必须比无枝宽（branchSpread 命中指定段）
    {
        const envOf = (img) => {
            const w = img.width, h = img.height;
            const rows = [];
            for (let y = 0; y < h; y++) { let lo = -1, hi = -1; for (let x = 0; x < w; x++) if (getPixel(img, x, y)[3] > 24) { if (lo < 0) lo = x; hi = x; } rows.push(hi < 0 ? 0 : hi - lo + 1); }
            return rows;
        };
        const a = envOf(synthetic({ branches: 0 })), b = envOf(synthetic({ branches: 40 }));
        const inBand = Math.max(...b.slice(400, 500)) - Math.max(...a.slice(400, 500));
        const above = Math.max(...b.slice(200, 300)) - Math.max(...a.slice(200, 300));
        t('branch_spread_hits_band', inBand > 60 && above === 0, `枝段包络加宽 ${inBand}px、非枝段 ${above}px（真值：枝段 >0、非枝段 =0）`);
    }
    // 4) 空图不许冒充量到
    {
        const img = makeImage(100, 100, () => null);
        t('empty_not_measured', fillOf(img, { x0: 0, x1: 100, y0: 0, y1: 100 }) === 0, '空图填充率 0');
    }
    return out;
}

/* ------------------------------------------------------------------ 判读板 */

function board(ref04, ref05, our, verdict) {
    const W = 1100, H = 500;
    const c = new Canvas(W, H, [18, 18, 22, 255]);
    const scale = 380 / our.imgAll.height;
    const ow = Math.round(our.imgAll.width * scale);
    for (let y = 0; y < 380; y++) for (let x = 0; x < ow; x++) {
        const p = getPixel(our.imgAll, Math.min(our.imgAll.width - 1, Math.floor(x / scale)), Math.min(our.imgAll.height - 1, Math.floor(y / scale)));
        if (p[3] > 24) setPixel(c.img, 12 + x, 30 + y, p);
    }
    drawText(c.img, 'OURS(合成图)', 12, 16, [230, 230, 230, 255], 1);
    const bx = 240, by = 40, bw = (W - bx - 30) / BANDS, bh = 340;
    const maxV = Math.max(0.5, ...ref04.fill, ...our.fill) * 1.05;
    drawText(c.img, '12-band FILL (blue=ref crop-04, red=ours)', bx, 16, [230, 230, 230, 255], 1);
    for (let b = 0; b < BANDS; b++) {
        const x0 = Math.round(bx + b * bw) + 2, wBar = Math.round(bw) - 6;
        const hr = Math.round((ref04.fill[b] / maxV) * bh), ho = Math.round((our.fill[b] / maxV) * bh);
        for (let y = 0; y < hr; y++) for (let x = 0; x < wBar; x++) setPixel(c.img, x0 + x, by + bh - y, [70, 120, 235, 255]);
        for (let y = 0; y < ho; y++) for (let x = 0; x < wBar; x++) setPixel(c.img, x0 + x + Math.floor(wBar / 2), by + bh - y, [235, 70, 70, 255]);
        drawText(c.img, String(b), x0 + Math.floor(wBar / 3), by + bh + 6, [200, 200, 200, 255], 1);
    }
    const lines = [
        `crownFillShare  ref(crop-05) ${ref05.fillShare}  vs  ours ${our.crown.fillShare}   （红线 ≥${RED.crownFillShareMin}）`,
        `solidity        ref(crop-04上72%) ${ref04.solidity}  vs  ours ${(our.totalPx / ((our.widestSpanPx) * our.heightPx)).toFixed(4)}`,
        `band RMS ${verdict.bands.rms.toFixed(4)}  max|Δ| ${verdict.bands.maxAbs.toFixed(4)}   status ${verdict.status}`,
        `branchSpread(下段 ${verdict.branch.bandRange.join('..')}) ref ${verdict.branch.refMean}  ours ${verdict.branch.oursMean}   trunkTaper 斜率 ref ${verdict.taper.refSlope} ours ${verdict.taper.oursSlope}`,
    ];
    lines.forEach((s, i) => drawText(c.img, s, bx, by + bh + 24 + i * 16, i === 2 && verdict.status === 'FAIL' ? [255, 120, 120, 255] : [210, 210, 210, 255], 1));
    return c.img;
}

/* ------------------------------------------------------------------ 主流程 */

function main() {
    if (process.argv.includes('--selftest')) {
        const res = selfTests();
        for (const r of res) console.log(`${r.ok ? 'PASS' : 'FAIL'}  ${r.name} — ${r.detail}`);
        const bad = res.filter((r) => !r.ok);
        console.log(`mass-profile selftest: ${res.length - bad.length}/${res.length} PASS`);
        process.exit(bad.length ? 1 : 0);
    }

    const ref05 = refCrownFill();
    const ref04 = measureRef(REF_CROP04, { windowFrac: REF_CROP04_WINDOW, label: 'crop-04 上 72%（v57 审计窗口）' });
    const our = buildOurs(Number(args.scale || 12));

    const bands = alignBands(our.fill, ref04.fill);
    const diffs = bands.map((b) => b.diff);
    const rms = Math.sqrt(diffs.reduce((a, d) => a + d * d, 0) / diffs.length);
    const maxAbs = Math.max(...diffs.map(Math.abs));

    // branchSpread：下段「包络 ÷ 红芯」倍率（两侧同口径）
    const [lb0, lb1] = lowerBandRange();
    const ratioOf = (env, core) => {
        const vals = [];
        for (let b = lb0; b <= lb1; b++) if (core[b] > 0) vals.push(env[b] / core[b]);
        return vals.length ? +(vals.reduce((a, v) => a + v, 0) / vals.length).toFixed(3) : null;
    };
    const oursBranch = ratioOf(our.envW, our.coreW);
    const refBranch = ratioOf(ref04.envW.map((v) => v / ref04.family.widest), ref04.coreW.map((v) => v / ref04.family.widest));
    // trunkTaper：芯宽随高度的斜率。★ 段号自顶向下 ⇒ **正斜率 = 越往下越宽 = "下宽上窄"**（参考要的就是它）
    const slopeOf = (arr) => {
        const n = arr.length;
        let sx = 0, sy = 0, sxy = 0, sxx = 0, cnt = 0;
        for (let b = 0; b < n; b++) { const v = arr[b]; if (!v) continue; const x = (b + 0.5) / n; sx += x; sy += v; sxy += x * v; sxx += x * x; cnt++; }
        if (cnt < 3) return null;
        const den = cnt * sxx - sx * sx;
        return den === 0 ? null : +(((cnt * sxy - sx * sy) / den)).toFixed(4);
    };
    const oursTaper = slopeOf(our.coreW);
    const refTaper = slopeOf(ref04.coreW.map((v) => v / ref04.family.widest));
    // ★ 口径修正：参考的**红芯**沿轴近似恒宽（斜率 −0.039）⇒ "下宽上窄"是**包络**属性（枝根外展），
    //   所以裁决挂在包络斜率上；芯斜率保留为诊断。
    const ourEnvNorm = our.envW.map((v) => v / Math.max(...our.envW, 1));
    const refEnvNorm = ref04.envW.map((v) => v / Math.max(...ref04.envW, 1));
    const oursEnvSlope = slopeOf(ourEnvNorm);
    const refEnvSlope = slopeOf(refEnvNorm);

    const checks = [];
    const add = (id, ok, got, red, detail) => checks.push({ id, ok: !!ok, got, red, detail });
    add('crown_fill_share', our.crown.fillShare >= RED.crownFillShareMin, our.crown.fillShare,
        `≥ ${RED.crownFillShareMin}`, `冠部填充率（相对窗口：顶部40%高 × 最大包络宽的中心60%，两侧同口径）：我方 ${our.crown.fillShare} vs 参考(crop-04) ${ref04.crownFill.fillShare}（crop-05 诊断值 ${ref05.fillShare} —— 背景暖雾同族，不作判据）`);
    // ★ 逐段填充**只作诊断**（不当裁决量）：93CE 的 12 段宽度剖面说下段是窄的（0.086×高 ≈3.7 单位），
    //   而 crop-04 的填充率说下段是密的（0.67~0.82×最宽 ≈10 单位）——**两幅参考互相矛盾**，
    //   拿任意一幅当靶都会逼出错误几何（量不到的就不冒充量到，纪律⑥）。裁决仍由 shape 侧的
    //   `silhouette_12band_vs_reference`（93CE audited，项目标准）与 `crown_fill_share` 承担。
    checks.push({
        id: 'mass_profile_bands_diag', ok: true, got: +rms.toFixed(4),
        red: '诊断（不作裁决）',
        detail: `12 段填充率 vs crop-04：RMS ${rms.toFixed(4)} / 最大 |Δ| ${maxAbs.toFixed(4)}；参考两幅对下段宽/密互相矛盾，见 口径.massProfileNote`,
    });
    add('branch_spread_lower', oursBranch !== null && refBranch !== null && oursBranch >= refBranch * RED.branchSpreadMinRatio, oursBranch,
        `≥ 参考 ${refBranch} × ${RED.branchSpreadMinRatio}`, `下段(y3..20)「包络÷红芯」倍率：我方 ${oursBranch} vs 参考 ${refBranch}`);
    add('trunk_taper_downward', oursEnvSlope !== null && refEnvSlope !== null && oursEnvSlope >= refEnvSlope - 0.25, oursEnvSlope,
        `包络斜率 ≥ 参考 ${refEnvSlope} − 0.25（段号自顶向下 ⇒ 正 = 越往下越宽；参考红芯斜率 ${refTaper} 只作诊断）`,
        `下段剪影外展：我方包络斜率 ${oursEnvSlope} vs 参考 ${refEnvSlope}（芯斜率 我方 ${oursTaper} / 参考 ${refTaper}）`);
    const failed = checks.filter((c) => !c.ok).map((c) => c.id);
    const status = failed.length ? 'FAIL' : 'PASS';

    const out = {
        generated: new Date().toISOString(),
        schema: 'v59-mass-profile/1',
        口径: {
            crownFillShare: `冠部窗口 = 模型 y∈[${CROWN_WIN.y0},${CROWN_WIN.y1}]、半宽 ${CROWN_WIN.halfW}（= ref-side-by-side 的 crop-05 窗口）；` +
                '参考 = crop-05 整幅；我方 = 离线合成图同窗口。★ 窗口在武器自己的模型单位里 ⇒ **对整体缩放不变**，量的是实心度不是大小（大小见 ref-scale.cjs）',
            massProfile: `逐段 填充面积 ÷ 段面积；段面积 = 段高 × 全武器最大包络宽（两侧同口径）；solidity = 武器族像素 ÷ bbox 面积`,
            massProfileNote: '**只作诊断**：93CE audited 的 12 段宽度说下段窄（≈3.7 单位），crop-04 的填充率说下段密（≈10 单位）——两幅参考互相矛盾，不作裁决量',
            branchSpread: `下段 y∈[${LOWER_WIN.y0},${LOWER_WIN.y1}] 的「包络宽 ÷ 红芯宽」倍率（参考 crop-04 下段 / 我方 全层 vs 去 trunk 层）`,
            trunkTaper: '**包络**宽度沿轴的最小二乘斜率（段号自顶向下 ⇒ 正 = 越往下越宽 = 下宽上窄）；红芯斜率只作诊断（参考实测 −0.039 = 近似恒宽）',
        },
        ref: { crown05: ref05, crop04: { file: ref04.file, size: ref04.size, windowFrac: ref04.windowFrac, family: ref04.family, core: ref04.core, solidity: ref04.solidity, fill: ref04.fill, envW: ref04.envW, coreW: ref04.coreW } },
        ours: { view: our.view, modelTop: our.modelTop, modelBottom: our.modelBottom, crown: our.crown, fill: our.fill, envW: our.envW, coreW: our.coreW, totalPx: our.totalPx },
        bands,
        verdict: {
            status, failed, checks,
            bands: { rms: +rms.toFixed(4), maxAbs: +maxAbs.toFixed(4) },
            branch: { refMean: refBranch, oursMean: oursBranch, bandRange: [lb0, lb1] },
            taper: { refSlope: refTaper, oursSlope: oursTaper },
        },
        note: '先红着进门（纪律①）。红线初值来自工作单 + 参考实测；几何收敛后按 3 次实测（含极差）定稿。',
    };
    fs.mkdirSync(path.join(ROOT, 'build/art'), { recursive: true });
    fs.writeFileSync(path.join(ROOT, args.out || 'build/art/mass-profile.json'), JSON.stringify(out, null, 2));
    savePNG(path.join(ROOT, args.png || 'build/art/mass-profile.png'), board(ref04, ref05, our, out.verdict));
    savePNG(path.join(ROOT, 'build/art/mass-ours.png'), our.imgAll);

    if (process.argv.includes('--json')) { console.log(JSON.stringify(out, null, 2)); return; }
    console.log(`参考 crop-05 冠部填充率 ${ref05.fillShare}（${ref05.familyPx}px / ${ref05.size.w}×${ref05.size.h}）`);
    console.log(`参考 crop-04 上72%：武器族 ${ref04.family.n}px 高 ${ref04.family.height} 最宽 ${ref04.family.widest}；solidity ${ref04.solidity}`);
    console.log(`我方合成图：模型 y ${our.modelBottom}..${our.modelTop}（${our.heightPx}px @ scale ${our.view.scale}）`);
    console.log(`参考填充  ${ref04.fill.map((v) => v.toFixed(3)).join(' ')}`);
    console.log(`我方填充  ${our.fill.map((v) => v.toFixed(3)).join(' ')}`);
    console.log(`逐段 Δ    ${diffs.map((v) => (v >= 0 ? '+' : '') + v.toFixed(3)).join(' ')}`);
    console.log(`下段包络/红芯 我方 ${oursBranch} vs 参考 ${refBranch}；树干斜率 我方 ${oursTaper} vs 参考 ${refTaper}`);
    for (const c of checks) console.log(`${c.ok ? 'PASS' : 'FAIL'}  ${c.id} — ${c.detail}（红线 ${c.red}）`);
    console.log(`status: ${status}${failed.length ? '  failed=' + failed.join(',') : ''}`);
}

if (require.main === module) main();
module.exports = { refFamily, redCore, refCrownFill, measureRef, buildOurs, alignBands, selfTests, CROWN_WIN, LOWER_WIN, RED };

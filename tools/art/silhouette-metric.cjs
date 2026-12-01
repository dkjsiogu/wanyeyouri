'use strict';
/**
 * 统一剪影口径（v50）—— 参考图与自己的渲染用**同一把尺子**量 12 段宽度剖面。
 *
 * 口径定义（尺度无关，跨取景可比）：
 *   第 b 段的宽度 = 该段内每行"前景跨度"的平均值（px）
 *   剖面值       = 该段宽度 / 该结构自身高度（top..bottom，px）
 *   ⇒ 与图片绝对像素尺度、裁剪范围无关；也**不**用中位宽归一化（那会掩盖整体胖瘦）。
 *
 * 前景定义：
 *   - 渲染图（PNG 带 alpha）：alpha > 24；
 *   - 参考图（漫画 JPG 转 PNG，不透明）：先做**纸白泛洪**（从四边把连通的近白像素判为背景），
 *     剩下的都算前景 —— 这样"被暖色/墨线包住的纯白焰心"仍然算前景，而页边空白不算。
 *     可选 window=x0,x1 只在前景内部取列区间（把人物/其他画面元素排除在窗口外）。
 *
 * 用法：
 *   node tools/art/silhouette-metric.cjs ref=<ref.png> render=<render.png> [window=x0,x1] [bands=12] [ascii=1]
 *   node tools/art/silhouette-metric.cjs ref=<ref.png> ascii=1 bands=12        # 只看参考抠图对不对
 */
const fs = require('fs');
const path = require('path');
const { decodePNG, getPixel } = require('../png.cjs');

const ROOT = path.resolve(__dirname, '../..');

/** 纸白泛洪：返回 isPaper(x,y)。tol：mn ≥ 255-tol 且饱和度低 ⇒ 纸。 */
function paperMask(img, vMin = 0.80, satMax = 0.22) {
    const { width: W, height: H } = img;
    const isPaperPx = (x, y) => {
        const [r, g, b] = getPixel(img, x, y);
        const mx = Math.max(r, g, b), mn = Math.min(r, g, b);
        const v = mx / 255, sat = mx === 0 ? 0 : (mx - mn) / mx;
        return v >= vMin && sat < satMax;
    };
    const seen = new Uint8Array(W * H);
    const stack = [];
    for (let x = 0; x < W; x++) {
        for (const y of [0, H - 1]) if (!seen[y * W + x] && isPaperPx(x, y)) { seen[y * W + x] = 1; stack.push(y * W + x); }
    }
    for (let y = 0; y < H; y++) {
        for (const x of [0, W - 1]) if (!seen[y * W + x] && isPaperPx(x, y)) { seen[y * W + x] = 1; stack.push(y * W + x); }
    }
    while (stack.length) {
        const i = stack.pop(), y = (i / W) | 0, x = i % W;
        const nb = [[x + 1, y], [x - 1, y], [x, y + 1], [x, y - 1]];
        for (const [nx, ny] of nb) {
            if (nx < 0 || ny < 0 || nx >= W || ny >= H) continue;
            const k = ny * W + nx;
            if (!seen[k] && isPaperPx(nx, ny)) { seen[k] = 1; stack.push(k); }
        }
    }
    return seen;
}

/** 逐行跨度 → 12 段剖面（宽度/自身高度）。fg(x,y) 是前景判定。 */
function bandProfile(W, H, fg, bands = 12, window = null) {
    const [wx0, wx1] = window || [0, W - 1];
    const rows = [];
    for (let y = 0; y < H; y++) {
        let lo = -1, hi = -1, count = 0;
        for (let x = Math.max(0, wx0); x <= Math.min(W - 1, wx1); x++) {
            if (fg(x, y)) { if (lo < 0) lo = x; hi = x; count++; }
        }
        rows.push(lo < 0 ? null : { y, lo, hi, span: hi - lo + 1, count });
    }
    const filled = rows.filter(Boolean);
    if (!filled.length) return { empty: true };
    const top = filled[0].y, bottom = filled[filled.length - 1].y, Ht = bottom - top + 1;
    const profile = [];
    for (let b = 0; b < bands; b++) {
        const y0 = top + Math.round((b * Ht) / bands);
        const y1 = top + Math.round(((b + 1) * Ht) / bands) - 1;
        const seg = filled.filter((r) => r.y >= y0 && r.y <= y1);
        profile.push(seg.length ? +(seg.reduce((n, r) => n + r.span, 0) / seg.length / Ht).toFixed(4) : 0);
    }
    let widest = filled[0];
    for (const r of filled) if (r.span > widest.span) widest = r;
    return {
        empty: false, top, bottom, heightPx: Ht,
        maxSpanPx: widest.span, widestAt: +((widest.y - top) / Ht).toFixed(3),
        maxWidthOverHeight: +(widest.span / Ht).toFixed(4),
        profile,
        rowSpans: rows,
    };
}

/** 固定像素行区间的 12 段剖面（不自适应 bbox）——模型侧"手→顶尖"用它，与参考同一段结构。 */
function bandProfileRange(img, pyTop, pyBottom, bands = 12, threshold = 24, window = null) {
    const W = img.width;
    const [wx0, wx1] = window || [0, W - 1];
    const fg = (x, y) => getPixel(img, x, y)[3] > threshold;
    const top = Math.max(0, Math.round(pyTop)), bottom = Math.min(img.height - 1, Math.round(pyBottom));
    const Ht = bottom - top + 1;
    const profile = [];
    for (let b = 0; b < bands; b++) {
        const y0 = top + Math.round((b * Ht) / bands);
        const y1 = top + Math.round(((b + 1) * Ht) / bands) - 1;
        let sum = 0, n = 0;
        for (let y = y0; y <= y1; y++) {
            let lo = -1, hi = -1;
            for (let x = Math.max(0, wx0); x <= Math.min(W - 1, wx1); x++) if (fg(x, y)) { if (lo < 0) lo = x; hi = x; }
            if (lo >= 0) { sum += hi - lo + 1; n++; }
        }
        profile.push(n ? +(sum / n / Ht).toFixed(4) : 0);
    }
    return { empty: Ht <= 0, heightPx: Ht, top, bottom, profile };
}

function profileOfRender(img, bands = 12, threshold = 24) {
    return bandProfile(img.width, img.height, (x, y) => getPixel(img, x, y)[3] > threshold, bands);
}

function profileOfReference(img, bands = 12, window = null, tol = 27) {
    const paper = paperMask(img, tol);
    const fg = (x, y) => !paper[y * img.width + x];
    return bandProfile(img.width, img.height, fg, bands, window);
}

function compare(ref, ren) {
    const diff = ref.profile.map((v, i) => +(ren.profile[i] - v).toFixed(4));
    const rms = Math.sqrt(diff.reduce((n, d) => n + d * d, 0) / diff.length);
    return {
        diff, rms: +rms.toFixed(4), maxAbs: +Math.max(...diff.map(Math.abs)).toFixed(4),
        perBandPass15: diff.every((d) => Math.abs(d) <= 0.15),
    };
}

function ascii(masked, cols = 76, label = '') {
    const { W, H, fg } = masked;
    const rowsN = Math.max(6, Math.round((cols * H) / W / 2.1));
    const lines = [];
    for (let r = 0; r < rowsN; r++) {
        const y0 = Math.floor((r * H) / rowsN), y1 = Math.max(y0 + 1, Math.floor(((r + 1) * H) / rowsN));
        let line = '';
        for (let c = 0; c < cols; c++) {
            const x0 = Math.floor((c * W) / cols), x1 = Math.max(x0 + 1, Math.floor(((c + 1) * W) / cols));
            let on = 0, n = 0;
            for (let y = y0; y < y1; y++) for (let x = x0; x < x1; x++) { n++; if (fg(x, y)) on++; }
            const ratio = on / Math.max(1, n);
            line += ratio > 0.8 ? '@' : ratio > 0.45 ? '#' : ratio > 0.18 ? '+' : ratio > 0.04 ? '.' : ' ';
        }
        lines.push(line);
    }
    return `${label}\n${lines.join('\n')}`;
}

function main() {
    const args = {};
    for (const a of process.argv.slice(2)) { const i = a.indexOf('='); if (i > 0) args[a.slice(0, i)] = a.slice(i + 1); }
    const bands = Number(args.bands || 12);
    const win = args.window ? args.window.split(',').map(Number) : null;
    const showAscii = args.ascii === '1';

    let ref = null;
    if (args.ref) {
        const img = decodePNG(path.resolve(ROOT, args.ref));
        ref = profileOfReference(img, bands, win, Number(args.tol || 0.80));
        if (showAscii) {
            const paper = paperMask(img, Number(args.tol || 0.80));
            console.error(ascii({ W: img.width, H: img.height, fg: (x, y) => !paper[y * img.width + x] }, 76, `REF ${args.ref} window=${win || 'full'}`));
        }
    }
    let ren = null;
    if (args.render) {
        const img = decodePNG(path.resolve(ROOT, args.render));
        ren = profileOfRender(img, bands);
        if (showAscii) console.error(ascii({ W: img.width, H: img.height, fg: (x, y) => getPixel(img, x, y)[3] > 24 }, 76, `RENDER ${args.render}`));
    }
    const strip = (o) => (o && !o.empty ? { heightPx: o.heightPx, maxWidthOverHeight: o.maxWidthOverHeight, widestAt: o.widestAt, profile: o.profile } : { empty: true });
    const out = { ref: strip(ref), render: strip(ren) };
    if (ref && ren && !ref.empty && !ren.empty) out.compare = compare(ref, ren);
    console.log(JSON.stringify(out, null, 2));
}

if (require.main === module) main();
module.exports = { bandProfile, bandProfileRange, profileOfRender, profileOfReference, compare, paperMask, ascii };

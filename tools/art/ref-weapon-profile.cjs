'use strict';
/**
 * 参考图「武器本体」剖面测量（v50 武器本体口径的基准来源）。
 *
 * 为什么需要它：`ref-vertical-8bit` 是把火焰当主体裁的紧框图，HSV 掩膜把整幅画面都算成"武器"，
 * 12 段剖面于是变成一条 ≈1.0 的平线 —— 上一轮记录的"band 9~11 被人物/背景污染"就是这个原因。
 *
 * 做法（可审计）：
 *   1) 手动框选"只含武器"的矩形（crop=x0,y0,x1,y1）+ 颜色掩膜（warm 赤/橙/金、dark 墨黑、
 *      white 白热、weapon=三者并集），把云/纸/人物挡在框外；
 *   2) 以掩膜像素最多的列为主轴，逐行从主轴向两侧生长（允许 gap 像素断裂，越过焰丝之间的白缝）；
 *   3) 输出 12 段「每段平均跨度 ÷ 武器自身高度」——尺度无关，可与渲染侧同口径直接比；
 *   4) 同时落一张掩膜 PNG（红=前景），供 read_image 人工确认抠图正确。
 *
 * 用法：
 *   node tools/art/ref-weapon-profile.cjs file=<png> crop=x0,y0,x1,y1 mask=weapon bands=12 \
 *        out=reference/derived/ref-weapon-profile.json maskpng=build/art/ref-weapon-mask.png
 */
const fs = require('fs');
const path = require('path');
const { decodePNG, getPixel, newImage, setPixel, savePNG } = require('../png.cjs');

const ROOT = path.resolve(__dirname, '../..');
const args = {};
for (const a of process.argv.slice(2)) { const i = a.indexOf('='); if (i > 0) args[a.slice(0, i)] = a.slice(i + 1); }

function hsv(r, g, b) {
    r /= 255; g /= 255; b /= 255;
    const mx = Math.max(r, g, b), mn = Math.min(r, g, b), d = mx - mn;
    let h = 0;
    if (d !== 0) {
        if (mx === r) h = ((g - b) / d) % 6; else if (mx === g) h = (b - r) / d + 2; else h = (r - g) / d + 4;
        h *= 60; if (h < 0) h += 360;
    }
    return { h, s: mx === 0 ? 0 : d / mx, v: mx };
}

/** 参考图武器掩膜：赤/橙/金/品红(warm) + 墨黑(dark) + 白热(white，仅低饱和高亮)。 */
function makeMask(img, mode) {
    const W = img.width, H = img.height;
    const m = new Uint8Array(W * H);
    for (let y = 0; y < H; y++) {
        for (let x = 0; x < W; x++) {
            const [r, g, b, a] = getPixel(img, x, y);
            if (a < 32) continue;
            const { h, s, v } = hsv(r, g, b);
            const warm = (h < 62 || h >= 300) && s > 0.22 && v > 0.25;
            const dark = v < 0.34;
            const white = v > 0.85 && s < 0.16;
            let on = false;
            if (mode === 'warm') on = warm;
            else if (mode === 'dark') on = dark;
            else if (mode === 'white') on = white;
            else if (mode === 'weapon') on = warm || dark || white;
            else if (mode === 'warmdark') on = warm || dark;
            else if (mode === 'redink') {
                // 武器专属色：深赤木干 / 品红辉光 / 高饱和金焰 + 墨线（云的中低饱和金被排除）
                const red = (h >= 330 || h < 22) && s > 0.45 && v > 0.26;
                const magenta = h >= 290 && h < 345 && s > 0.28 && v > 0.45;
                const hotGold = h >= 22 && h < 62 && s > 0.55 && v > 0.55;
                on = red || magenta || hotGold || dark;
            }
            m[y * W + x] = on ? 1 : 0;
        }
    }
    return m;
}

/**
 * 「天空基线差」掩膜（v50）：漫画里武器背后的天空/云是平滑渐变，武器是硬边高对比结构。
 * 逐行取左右边缘 8% 列的中位色当基线，像素与基线 RGB 距离 > thr（或极暗 v<0.30）即前景。
 * 这样不依赖"武器是什么颜色"，也把云的金色（s 0.1~0.45）挡在外面。
 */
function skyDiffMask(img, thr = 70) {
    const W = img.width, H = img.height;
    const m = new Uint8Array(W * H);
    for (let y = 0; y < H; y++) {
        const samples = [];
        const edge = Math.max(3, Math.round(W * 0.08));
        for (let x = 0; x < edge; x++) samples.push(getPixel(img, x, y));
        for (let x = W - edge; x < W; x++) samples.push(getPixel(img, x, y));
        const med = [0, 1, 2].map((c) => {
            const v = samples.map((s) => s[c]).sort((a, b) => a - b);
            return v[Math.floor(v.length / 2)];
        });
        for (let x = 0; x < W; x++) {
            const [r, g, b, a] = getPixel(img, x, y);
            if (a < 32) continue;
            const d = Math.sqrt((r - med[0]) ** 2 + (g - med[1]) ** 2 + (b - med[2]) ** 2);
            const dark = Math.max(r, g, b) < 77;   // v < 0.30
            m[y * W + x] = (d > thr || dark) ? 1 : 0;
        }
    }
    return m;
}

/** 边缘掩膜（v50）：漫画是硬边线稿，天空/云是平滑渐变 —— 用亮度梯度把"被画出来的结构"抠出来。
 *  再膨胀 close 像素，把轮廓线连成实心结构；白焰丝的黑描边因此也能被算进武器宽度。 */
function edgeMask(img, thr = 42, close = 3) {
    const W = img.width, H = img.height;
    const lum = new Float32Array(W * H);
    for (let y = 0; y < H; y++) for (let x = 0; x < W; x++) {
        const [r, g, b, a] = getPixel(img, x, y);
        lum[y * W + x] = a < 32 ? 255 : 0.299 * r + 0.587 * g + 0.114 * b;
    }
    const raw = new Uint8Array(W * H);
    for (let y = 1; y < H - 1; y++) for (let x = 1; x < W - 1; x++) {
        const gx = lum[y * W + x + 1] - lum[y * W + x - 1];
        const gy = lum[(y + 1) * W + x] - lum[(y - 1) * W + x];
        if (Math.sqrt(gx * gx + gy * gy) > thr) raw[y * W + x] = 1;
    }
    // 膨胀 close 次（3x3）
    let cur = raw;
    for (let k = 0; k < close; k++) {
        const nx = new Uint8Array(W * H);
        for (let y = 0; y < H; y++) for (let x = 0; x < W; x++) {
            if (!cur[y * W + x]) continue;
            for (let dy = -1; dy <= 1; dy++) for (let dx = -1; dx <= 1; dx++) {
                const yy = y + dy, xx = x + dx;
                if (yy >= 0 && yy < H && xx >= 0 && xx < W) nx[yy * W + xx] = 1;
            }
        }
        cur = nx;
    }
    return cur;
}

function main() {
    const rel = args.file || 'reference/derived/93CE62C86D53BF9F3016901BAE5A9ED6.png';
    const img0 = decodePNG(path.resolve(ROOT, rel));
    const [x0, y0, x1, y1] = (args.crop || `0,0,${img0.width},${img0.height}`).split(',').map(Number);
    const w = Math.min(img0.width, x1) - x0, h = Math.min(img0.height, y1) - y0;
    const img = newImage(w, h);
    for (let y = 0; y < h; y++) for (let x = 0; x < w; x++) setPixel(img, x, y, getPixel(img0, x + x0, y + y0));

    const mode = args.mask || 'weapon';
    const mask = mode === 'sky' ? skyDiffMask(img, Number(args.thr || 70))
        : mode === 'edges' ? edgeMask(img, Number(args.thr || 42), Number(args.close || 3))
        : makeMask(img, mode);
    const gap = Number(args.gap || 10);
    // 主轴：默认取掩膜像素最多的列；可用 axis=<面板绝对 x> 强制指定（避开页边黑框）
    let axisX = 0, axisCount = -1;
    if (args.axis !== undefined) {
        axisX = Number(args.axis) - x0;
        for (let y = 0; y < h; y++) axisCount += mask[y * w + axisX];
        axisCount += 1;
    } else {
        for (let x = 0; x < w; x++) {
            let c = 0;
            for (let y = 0; y < h; y++) c += mask[y * w + x];
            if (c > axisCount) { axisCount = c; axisX = x; }
        }
    }
    const spans = [];
    for (let y = 0; y < h; y++) {
        let lo = -1, hi = -1;
        if (mask[y * w + axisX]) lo = hi = axisX;
        else for (let d = 1; d <= gap; d++) {
            if (axisX - d >= 0 && mask[y * w + axisX - d]) { lo = hi = axisX - d; break; }
            if (axisX + d < w && mask[y * w + axisX + d]) { lo = hi = axisX + d; break; }
        }
        if (lo < 0) { spans.push(null); continue; }
        let miss = 0;
        for (let x = lo - 1; x >= 0; x--) { if (mask[y * w + x]) { lo = x; miss = 0; } else if (++miss > gap) break; }
        miss = 0;
        for (let x = hi + 1; x < w; x++) { if (mask[y * w + x]) { hi = x; miss = 0; } else if (++miss > gap) break; }
        spans.push([lo, hi]);
    }
    const rows = spans.map((s, y) => (s ? { y, lo: s[0], hi: s[1], span: s[1] - s[0] + 1 } : null)).filter(Boolean);
    if (!rows.length) { console.log(JSON.stringify({ file: rel, empty: true })); return; }
    const top = rows[0].y, bottom = rows[rows.length - 1].y, Ht = bottom - top + 1;
    const bands = Number(args.bands || 12);
    const profile = [];
    const bandSpansPx = [];
    for (let b = 0; b < bands; b++) {
        const ya = top + Math.round((b * Ht) / bands), yb = top + Math.round(((b + 1) * Ht) / bands) - 1;
        const seg = rows.filter((r) => r.y >= ya && r.y <= yb);
        const avg = seg.length ? seg.reduce((n, r) => n + r.span, 0) / seg.length : 0;
        bandSpansPx.push(+avg.toFixed(1));
        profile.push(+(avg / Ht).toFixed(4));
    }
    let widest = rows[0];
    for (const r of rows) if (r.span > widest.span) widest = r;
    const out = {
        file: rel, crop: `${x0},${y0},${x1},${y1}`, mask: args.mask || 'weapon', axisX,
        top, bottom, heightPx: Ht,
        widestSpanPx: widest.span, widestAt: +((widest.y - top) / Ht).toFixed(3),
        maxWidthOverHeight: +(widest.span / Ht).toFixed(4),
        bandSpansPx, bandWidthOverHeight: profile,
        spansEvery5Pct: Array.from({ length: 21 }, (_, i) => {
            const yy = top + Math.round((i / 20) * (Ht - 1));
            const r = rows.find((k) => k.y === yy) || null;
            return { pct: +(i / 20).toFixed(2), y: yy, span: r ? r.span : 0, lo: r ? r.lo : null, hi: r ? r.hi : null };
        }),
    };
    const outPath = args.out || 'reference/derived/ref-weapon-profile.json';
    fs.mkdirSync(path.dirname(path.resolve(ROOT, outPath)), { recursive: true });
    fs.writeFileSync(path.resolve(ROOT, outPath), JSON.stringify(out, null, 2));
    // v53：逐行跨度导出（供 crown-ref-brightness.cjs 当**几何掩膜**用 —— 背景按构造被排除）
    if (args.rowsout) {
        fs.writeFileSync(path.resolve(ROOT, args.rowsout), JSON.stringify({ file: rel, crop: `${x0},${y0},${x1},${y1}`, top, bottom, rows }, null, 2));
    }
    console.log(JSON.stringify({ out: outPath, ...out, spansEvery5Pct: undefined }));

    // 掩膜 PNG：红=前景，深灰=背景；黄线=主轴；蓝线=12 段边界
    const vis = newImage(w, h, [24, 24, 28, 255]);
    for (let y = 0; y < h; y++) {
        for (let x = 0; x < w; x++) {
            if (mask[y * w + x]) setPixel(vis, x, y, [230, 40, 40, 255]);
            else {
                const [r, g, b, a] = getPixel(img, x, y);
                if (a > 32) setPixel(vis, x, y, [Math.round(r * 0.25), Math.round(g * 0.25), Math.round(b * 0.25), 255]);
            }
        }
    }
    for (let y = top; y <= bottom; y++) setPixel(vis, axisX, y, [255, 220, 60, 255]);
    for (let b = 0; b <= bands; b++) {
        const yy = Math.min(h - 1, top + Math.round((b * Ht) / bands));
        for (let x = 0; x < w; x++) if (getPixel(vis, x, yy)[3] > 0) setPixel(vis, x, yy, [80, 160, 255, 255]);
    }
    const maskPath = args.maskpng || 'build/art/ref-weapon-mask.png';
    fs.mkdirSync(path.dirname(path.resolve(ROOT, maskPath)), { recursive: true });
    savePNG(path.resolve(ROOT, maskPath), vis);
    console.log(JSON.stringify({ maskpng: maskPath }));
}

if (require.main === module) main();
module.exports = { makeMask, skyDiffMask, edgeMask };

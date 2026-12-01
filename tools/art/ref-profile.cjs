'use strict';
/**
 * 参考图武器剖面测量 —— 从漫画原图里把"武器本体"抠出来量比例。
 *
 * 为什么不用整图掩膜：漫画面板里还有人物（白发、黑衣）与页边空白，
 * HSV 掩膜会把它们一起算进去，于是"参考剖面"变成整幅画面宽度 —— 上一轮的
 * silhouette-report 就是这么失效的（aspect 0.23、12 段全 ≈1.0）。
 *
 * 这里的做法：
 *   1) 用可配置的颜色掩膜（warm=赤/橙/金/品红；white=白热；dark=墨黑；any=非透明）；
 *   2) 只保留"最大连通横行段"，并且以全图掩膜像素最多的列作为主轴；
 *   3) 逐行取包含主轴的连续段（允许 gap 个像素的断裂）作为该行宽度；
 *   4) 输出：主轴位置、总高、逐带宽度（以总高归一化）、关键地标（首个非空行/末行/最宽行）。
 *
 * 用法：
 *   node tools/art/ref-profile.cjs file=reference/derived/x.png crop=30,0,295,910 mask=warm bands=20
 */
const path = require('path');
const { decodePNG, getPixel, newImage, setPixel, savePNG } = require('../png.cjs');

const ROOT = path.resolve(__dirname, '../..');
const args = {};
for (const a of process.argv.slice(2)) { const i = a.indexOf('='); if (i > 0) args[a.slice(0, i)] = a.slice(i + 1); }

function hsv(r, g, b) {
    r /= 255; g /= 255; b /= 255;
    const max = Math.max(r, g, b), min = Math.min(r, g, b), d = max - min;
    let h = 0;
    if (d !== 0) {
        if (max === r) h = ((g - b) / d) % 6; else if (max === g) h = (b - r) / d + 2; else h = (r - g) / d + 4;
        h *= 60; if (h < 0) h += 360;
    }
    return { h, s: max === 0 ? 0 : d / max, v: max };
}

function makeMask(img, mode) {
    const w = img.width, h = img.height;
    const m = new Uint8Array(w * h);
    for (let y = 0; y < h; y++) {
        for (let x = 0; x < w; x++) {
            const [r, g, b, a] = getPixel(img, x, y);
            if (a < 32) continue;
            const { h: hh, s, v } = hsv(r, g, b);
            let on = false;
            if (mode === 'alpha') on = true;
            else if (mode === 'warm') on = (hh < 62 || hh >= 300) && s > 0.25 && v > 0.22;
            else if (mode === 'hot') on = (hh < 62 || hh >= 300) && s > 0.25 && v > 0.22 && v > 0.55;
            else if (mode === 'white') on = v > 0.86 && s < 0.22;
            else if (mode === 'dark') on = v < 0.24;
            else if (mode === 'any') on = true;
            m[y * w + x] = on ? 1 : 0;
        }
    }
    return m;
}

function main() {
    const rel = args.file;
    const img0 = decodePNG(path.resolve(ROOT, rel));
    let img = img0;
    if (args.crop) {
        const [x0, y0, x1, y1] = args.crop.split(',').map(Number);
        const w = Math.min(img0.width, x1) - x0, h = Math.min(img0.height, y1) - y0;
        img = newImage(w, h);
        for (let y = 0; y < h; y++) for (let x = 0; x < w; x++) setPixel(img, x, y, getPixel(img0, x + x0, y + y0));
    }
    const mask = makeMask(img, args.mask || 'warm');
    const W = img.width, H = img.height;
    // 主轴列：掩膜像素最多的一列
    let axisX = 0, axisCount = -1;
    for (let x = 0; x < W; x++) {
        let c = 0;
        for (let y = 0; y < H; y++) c += mask[y * W + x];
        if (c > axisCount) { axisCount = c; axisX = x; }
    }
    const gap = Number(args.gap || 6);
    const spans = [];
    for (let y = 0; y < H; y++) {
        // 以主轴为中心向两侧生长，允许 gap 像素断裂
        let lo = -1, hi = -1;
        if (mask[y * W + axisX]) {
            lo = hi = axisX;
        } else {
            // 找离主轴最近的前景像素（左右各 gap 内）
            for (let d = 1; d <= gap; d++) {
                if (axisX - d >= 0 && mask[y * W + axisX - d]) { lo = hi = axisX - d; break; }
                if (axisX + d < W && mask[y * W + axisX + d]) { lo = hi = axisX + d; break; }
            }
        }
        if (lo < 0) { spans.push(null); continue; }
        let miss = 0;
        for (let x = lo - 1; x >= 0; x--) {
            if (mask[y * W + x]) { lo = x; miss = 0; } else if (++miss > gap) break;
        }
        miss = 0;
        for (let x = hi + 1; x < W; x++) {
            if (mask[y * W + x]) { hi = x; miss = 0; } else if (++miss > gap) break;
        }
        spans.push([lo, hi]);
    }
    const rows = spans.map((s, y) => (s ? { y, lo: s[0], hi: s[1], span: s[1] - s[0] + 1 } : null)).filter(Boolean);
    if (!rows.length) { console.log(JSON.stringify({ file: rel, mask: args.mask || 'warm', empty: true })); return; }
    const top = rows[0].y, bottom = rows[rows.length - 1].y, Ht = bottom - top + 1;
    let wide = rows[0];
    for (const r of rows) if (r.span > wide.span) wide = r;
    const bands = Number(args.bands || 12);
    const prof = [];
    for (let b = 0; b < bands; b++) {
        const y0 = top + Math.round((b * Ht) / bands), y1 = top + Math.round(((b + 1) * Ht) / bands) - 1;
        const seg = rows.filter((r) => r.y >= y0 && r.y <= y1);
        prof.push(seg.length ? +(seg.reduce((n, r) => n + r.span, 0) / seg.length / Ht).toFixed(3) : 0);
    }
    const out = {
        file: rel, crop: args.crop || null, mask: args.mask || 'warm',
        axisX, axisColumnPixelCount: axisCount,
        top, bottom, heightPx: Ht, widestSpanPx: wide.span, widestAt: +((wide.y - top) / Ht).toFixed(3),
        maxWidthOverHeight: +(wide.span / Ht).toFixed(4),
        bandWidthOverHeight: prof,
        rowSpansEvery5Pct: Array.from({ length: 21 }, (_, i) => {
            const yy = top + Math.round((i / 20) * (Ht - 1));
            const r = rows.find((k) => k.y === yy) || null;
            return { pct: +(i / 20).toFixed(2), y: yy, span: r ? r.span : 0, lo: r ? r.lo : null, hi: r ? r.hi : null };
        }),
    };
    console.log(JSON.stringify(out, null, 1));

    if (args.ascii !== '0') {
        const cols = Number(args.cols || 56);
        const rowsN = Math.max(8, Math.round((cols * H) / W / 2.1));
        const lines = [];
        for (let r = 0; r < rowsN; r++) {
            const y0 = Math.floor((r * H) / rowsN), y1 = Math.max(y0 + 1, Math.floor(((r + 1) * H) / rowsN));
            let line = '';
            for (let c = 0; c < cols; c++) {
                const x0 = Math.floor((c * W) / cols), x1 = Math.max(x0 + 1, Math.floor(((c + 1) * W) / cols));
                let on = 0, n = 0;
                for (let y = y0; y < y1; y++) for (let x = x0; x < x1; x++) { n++; on += mask[y * W + x]; }
                const ratio = on / Math.max(1, n);
                line += ratio > 0.75 ? '@' : ratio > 0.45 ? '#' : ratio > 0.18 ? '+' : ratio > 0.03 ? '.' : ' ';
            }
            lines.push(line);
        }
        console.error(lines.join('\n'));
    }
}

main();

'use strict';
/**
 * 文本预览器 —— 把 PNG/JPEG（经 derived 转好的 PNG）画成字符画，用于"没有 read_image 时的看图"。
 *
 * 输出的不是像素艺术，而是**可判读的结构图**：每个字符是一次颜色分类
 * （@ 墨黑 / % 炭木 / R 赤 / r 亮赤 / O 橙红 / o 橙 / Y 金 / y 浅金 / W 白热 / P 品红 / + 灰 / . 空）。
 * 配合 `--profile` 会同时打印沿高度 12 段的宽度剖面（和 measure-silhouette 同口径）。
 *
 * 用法：
 *   node tools/art/ascii-view.cjs file=reference/derived/crop-04-weapon-vertical.png cols=56 mode=color
 *   node tools/art/ascii-view.cjs file=build/art/front-base.png cols=56 mode=alpha
 */
const path = require('path');
const { decodePNG, getPixel } = require('../png.cjs');

const ROOT = path.resolve(__dirname, '../..');
const args = {};
for (const a of process.argv.slice(2)) { const i = a.indexOf('='); if (i > 0) args[a.slice(0, i)] = a.slice(i + 1); }

function rgbToHsv(r, g, b) {
    r /= 255; g /= 255; b /= 255;
    const max = Math.max(r, g, b), min = Math.min(r, g, b);
    const d = max - min;
    let h = 0;
    if (d !== 0) {
        if (max === r) h = ((g - b) / d) % 6;
        else if (max === g) h = (b - r) / d + 2;
        else h = (r - g) / d + 4;
        h *= 60;
        if (h < 0) h += 360;
    }
    return { h, s: max === 0 ? 0 : d / max, v: max };
}

const CHARS = [
    ['@', [8, 5, 4]], ['%', [46, 31, 26]], ['+', [150, 150, 150]],
    ['R', [87, 14, 16]], ['r', [233, 10, 36]], ['O', [245, 94, 44]], ['o', [244, 146, 53]],
    ['Y', [240, 199, 102]], ['y', [250, 242, 221]], ['W', [255, 255, 255]],
    ['P', [255, 92, 158]], ['p', [227, 118, 137]],
];

/** 一个像素 → 分类字符（alpha 优先）。 */
function classify(px) {
    const [r, g, b, a] = px;
    if (a < 32) return '.';
    const { h, s, v } = rgbToHsv(r, g, b);
    if (v < 0.16) return '@';
    if (s < 0.18) return v > 0.86 ? 'W' : (v > 0.45 ? '+' : '%');
    if (v > 0.9 && s < 0.3) return 'W';
    if (h >= 290 && h < 350) return v > 0.6 ? 'P' : 'p';
    if (h < 12 || h >= 350) return v > 0.45 ? 'r' : 'R';
    if (h < 26) return v > 0.75 ? 'o' : 'O';
    if (h < 62) return v > 0.8 ? 'y' : 'Y';
    return '+';
}

/** 一个块 → 代表字符：优先取"非背景"里出现最多的类，再按亮度微调。 */
function cellChar(img, x0, y0, x1, y1, mode) {
    const counts = new Map();
    let n = 0, alphaCount = 0, lum = 0;
    for (let y = y0; y < y1; y++) {
        for (let x = x0; x < x1; x++) {
            const px = getPixel(img, Math.min(x, img.width - 1), Math.min(y, img.height - 1));
            n++;
            if (px[3] > 24) alphaCount++;
            if (mode === 'alpha') continue;
            const c = classify(px);
            if (c === '.') continue;
            counts.set(c, (counts.get(c) || 0) + 1);
            lum += (px[0] + px[1] + px[2]) / 3;
        }
    }
    if (mode === 'alpha') {
        const r = alphaCount / n;
        if (r < 0.06) return '.';
        if (r < 0.3) return ':';
        if (r < 0.6) return '*';
        if (r < 0.85) return '%';
        return '@';
    }
    if (!counts.size) return '.';
    let best = '.', bc = 0;
    for (const [c, k] of counts) if (k > bc) { bc = k; best = c; }
    return best;
}

function main() {
    const rel = args.file || 'reference/derived/ref-vertical-8bit.png';
    const img0 = decodePNG(path.resolve(ROOT, rel));
    let img = img0;
    if (args.crop) {
        const [x0, y0, x1, y1] = args.crop.split(',').map(Number);
        const { newImage, setPixel } = require('../png.cjs');
        const w = Math.min(img0.width, x1) - x0, h = Math.min(img0.height, y1) - y0;
        img = newImage(w, h);
        for (let y = 0; y < h; y++) for (let x = 0; x < w; x++) setPixel(img, x, y, getPixel(img0, x + x0, y + y0));
    }
    const cols = Number(args.cols || 60);
    const rows = Number(args.rows || Math.max(8, Math.round((cols * img.height) / img.width / 2.1)));
    const mode = args.mode || 'color';
    const lines = [];
    for (let r = 0; r < rows; r++) {
        const y0 = Math.floor((r * img.height) / rows), y1 = Math.max(y0 + 1, Math.floor(((r + 1) * img.height) / rows));
        let line = '';
        for (let c = 0; c < cols; c++) {
            const x0 = Math.floor((c * img.width) / cols), x1 = Math.max(x0 + 1, Math.floor(((c + 1) * img.width) / cols));
            line += cellChar(img, x0, y0, x1, y1, mode);
        }
        lines.push(line);
    }
    const header = `${rel} ${img.width}x${img.height} mode=${mode} cols=${cols} rows=${rows}`;
    console.log(header);
    console.log(lines.join('\n'));

    if (args.profile) {
        // 12 段宽度剖面（前景=alpha>24；color 模式用"非背景"近似）
        const isFg = mode === 'alpha'
            ? (px) => px[3] > 24
            : (px) => px[3] > 24 && classify(px) !== '.';
        let top = -1, bottom = -1, widest = { span: 0, y: 0 };
        const spans = [];
        for (let y = 0; y < img.height; y++) {
            let lo = -1, hi = -1;
            for (let x = 0; x < img.width; x++) {
                if (!isFg(getPixel(img, x, y))) continue;
                if (lo < 0) lo = x;
                hi = x;
            }
            const span = hi < 0 ? 0 : hi - lo + 1;
            spans.push(span);
            if (span > 0) { if (top < 0) top = y; bottom = y; if (span > widest.span) widest = { span, y }; }
        }
        if (top < 0) { console.log('(empty)'); return; }
        const H = bottom - top + 1;
        const bands = Number(args.bands || 12);
        const prof = [];
        for (let b = 0; b < bands; b++) {
            const y0 = top + Math.round((b * H) / bands), y1 = top + Math.round(((b + 1) * H) / bands) - 1;
            let sum = 0, cnt = 0;
            for (let y = y0; y <= y1; y++) { sum += spans[y]; cnt++; }
            prof.push(+(sum / cnt / widest.span).toFixed(3));
        }
        console.log(JSON.stringify({
            bbox: [0, top, img.width - 1, bottom], heightPx: H,
            widestSpanPx: widest.span, widestAt: +((widest.y - top) / H).toFixed(3),
            aspectWidestOverH: +(widest.span / H).toFixed(3), profile: prof,
        }));
    }
}

main();

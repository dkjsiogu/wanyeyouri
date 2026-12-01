'use strict';
/**
 * 剪影测量：把参考图和自己的渲染都换算成"沿长度方向的宽度剖面"，
 * 用数字判断轮廓还原度，而不是只靠眼睛。
 *
 * 参考图的取法：漫画里武器是高饱和的红/橙/金 —— 在 HSV 空间取 sat>0.30 且 val>0.25 的像素；
 * 渲染图的取法：alpha > 24 的像素。
 * 输出：12 段的归一化宽度剖面（每段平均宽度 / 总长度）、最宽处所在高度比例、长宽比。
 */
const path = require('path');
const fs = require('fs');
const { decodePNG, getPixel, newImage, setPixel, savePNG } = require('../png.cjs');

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

function maskFromImage(img, mode) {
    const { width, height } = img;
    const mask = new Uint8Array(width * height);
    for (let y = 0; y < height; y++) {
        for (let x = 0; x < width; x++) {
            const [r, g, b, a] = getPixel(img, x, y);
            if (mode === 'alpha') { mask[y * width + x] = a > 24 ? 1 : 0; continue; }
            if (a < 32) continue;
            const { h, s, v } = rgbToHsv(r, g, b);
            // 武器主体：红/橙/金/白热（h<60 或 >330），且足够饱和或足够亮
            const hueOk = h < 62 || h > 330;
            const strong = s > 0.30 && v > 0.25;
            const white = v > 0.92 && s < 0.22;
            mask[y * width + x] = (hueOk && strong) || white ? 1 : 0;
        }
    }
    return { mask, width, height };
}

/** 逐行取"包含画面中心列的那一段连续前景"的最大跨度（避免背景同色干扰）。 */
function profile(masked, fixedNorm = null, bands = 12) {
    const { mask, width, height } = masked;
    let top = -1, bottom = -1;
    for (let y = 0; y < height; y++) {
        let any = false;
        for (let x = 0; x < width; x++) if (mask[y * width + x]) { any = true; break; }
        if (any) { if (top < 0) top = y; bottom = y; }
    }
    if (top < 0) return { empty: true };
    const H = bottom - top + 1;
    // 主体宽度：全图每行前景像素总数的中位数（比单行跨度更稳，避免背景碎片）
    const rows = [];
    for (let y = top; y <= bottom; y++) {
        let count = 0, lo = -1, hi = -1;
        for (let x = 0; x < width; x++) if (mask[y * width + x]) { count++; if (lo < 0) lo = x; hi = x; }
        rows.push({ y, count, lo, hi, span: hi - lo + 1 });
    }
    const medianSpan = fixedNorm || rows.map((r) => r.span).sort((a, b) => a - b)[Math.floor(rows.length / 2)];
    const out = [];
    for (let b = 0; b < bands; b++) {
        const y0 = top + Math.round((b * H) / bands);
        const y1 = top + Math.round(((b + 1) * H) / bands) - 1;
        const seg = rows.filter((r) => r.y >= y0 && r.y <= y1);
        const avg = seg.length ? seg.reduce((n, r) => n + r.span, 0) / seg.length : 0;
        out.push(+(avg / medianSpan).toFixed(3));  // 以中位宽度为 1.0 归一化
    }
    // 最宽处的高度比例（从上往下 0..1）
    let widest = rows[0];
    for (const r of rows) if (r.span > widest.span) widest = r;
    return {
        empty: false,
        bbox: [0, top, width - 1, bottom],
        heightPx: H,
        medianSpanPx: medianSpan,
        aspect: +(medianSpan / H).toFixed(3),
        widestAt: +((widest.y - top) / H).toFixed(3),
        widestSpanPx: widest.span,
        profile: out,
    };
}

function main() {
    const refPath = process.argv[2] || 'reference/derived/ref-vertical-8bit.png';
    const renderPath = process.argv[3] || 'build/art/blade-front-hi.png';
    let refImg = decodePNG(path.resolve(refPath));
    // v44：可选 --refcrop=x0,y0,x1,y1 —— 只比武器本体区（参考裁剪底部含人物黑色身体，会把 band 9~11 拉宽）
    const cropArg = process.argv.find((a) => a.startsWith('--refcrop='));
    if (cropArg) {
        const [x0, y0, x1, y1] = cropArg.split('=')[1].split(',').map(Number);
        const { newImage, setPixel, getPixel } = require('../png.cjs');
        const w = Math.min(refImg.width, x1) - x0, h = Math.min(refImg.height, y1) - y0;
        const cut = newImage(w, h);
        for (let y = 0; y < h; y++) for (let x = 0; x < w; x++) setPixel(cut, x, y, getPixel(refImg, x + x0, y + y0));
        refImg = cut;
    }
    const renImg = decodePNG(path.resolve(renderPath));
    const fixed = (() => {
        const a = process.argv.find((x) => x.startsWith('--fixednorm='));
        return a ? Number(a.split('=')[1]) : null;
    })();
    const ref = profile(maskFromImage(refImg, 'hsv'), fixed);
    const ren = profile(maskFromImage(renImg, 'alpha'), fixed);

    // 差异：逐段比
    const diff = ref.profile.map((v, i) => +(ren.profile[i] - v).toFixed(3));
    const rms = Math.sqrt(diff.reduce((n, d) => n + d * d, 0) / diff.length);
    const report = {
        reference: { path: refPath, ...ref },
        render: { path: renderPath, ...ren },
        diff,
        rmsWidthProfile: +rms.toFixed(3),
        widestDeltaPct: +(((ren.widestAt - ref.widestAt) * 100).toFixed(1)),
    };
    fs.mkdirSync(path.resolve('build/art'), { recursive: true });
    fs.writeFileSync(path.resolve('build/art/silhouette-report.json'), JSON.stringify(report, null, 2));
    console.log(JSON.stringify(report, null, 2));

    // 叠加可视化：参考剪影(灰) + 渲染剪影(青) 同一高度归一化后并排
    const H = 520;
    const strip = (masked, label, color) => {
        const { mask, width, height } = masked;
        let top = -1, bottom = -1;
        for (let y = 0; y < height; y++) {
            let any = false;
            for (let x = 0; x < width; x++) if (mask[y * width + x]) { any = true; break; }
            if (any) { if (top < 0) top = y; bottom = y; }
        }
        const srcH = bottom - top + 1;
        const scale = H / srcH;
        const w = Math.round(width * scale);
        const out = newImage(w, H, [0, 0, 0, 0]);
        for (let y = 0; y < H; y++) {
            const sy = top + Math.floor(y / scale);
            for (let x = 0; x < w; x++) {
                const sx = Math.floor(x / scale);
                if (mask[sy * width + sx]) setPixel(out, x, y, [color[0], color[1], color[2], 255]);
            }
        }
        return out;
    };
    const a = strip(maskFromImage(refImg, 'hsv'), 'ref', [200, 200, 200]);
    const b = strip(maskFromImage(renImg, 'alpha'), 'render', [80, 220, 255]);
    const W = a.width + b.width + 40;
    const canvas = newImage(W, H + 20, [16, 16, 20, 255]);
    for (let y = 0; y < H; y++) for (let x = 0; x < a.width; x++) {
        const p = getPixel(a, x, y); if (p[3]) setPixel(canvas, 10 + x, 10 + y, p);
    }
    for (let y = 0; y < H; y++) for (let x = 0; x < b.width; x++) {
        const p = getPixel(b, x, y); if (p[3]) setPixel(canvas, 20 + a.width + x, 10 + y, p);
    }
    savePNG(path.resolve('build/art/silhouette-compare.png'), canvas);
    console.error('wrote build/art/silhouette-compare.png');
}

if (require.main === module) main();
module.exports = { profile, maskFromImage };

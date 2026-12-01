'use strict';
/**
 * 参考对照板：把漫画原图里的武器与自己的渲染裁到同一高度、按"握把底端 + 中轴"对齐，
 * 输出三联图 [参考 | 渲染 | 50% 叠加]，用来判断轮廓/比例的还原度。
 *
 * 用法：node tools/art/compare.cjs out=build/art/compare.png ref=ref.png rx0=.. ry0=.. rx1=.. ry1=.. render=render.png
 */
const path = require('path');
const fs = require('fs');
const { decodePNG, newImage, getPixel, setPixel, savePNG } = require('../png.cjs');

const ROOT = path.resolve(__dirname, '../..');
const args = {};
for (const a of process.argv.slice(2)) { const i = a.indexOf('='); if (i > 0) args[a.slice(0, i)] = a.slice(i + 1); }

const H = Number(args.height || 720);

function crop(img, x0, y0, x1, y1) {
    const w = x1 - x0, h = y1 - y0;
    const out = newImage(w, h);
    for (let y = 0; y < h; y++) for (let x = 0; x < w; x++) setPixel(out, x, y, getPixel(img, x0 + x, y0 + y));
    return out;
}

function alphaBBox(img, th = 24) {
    let x0 = 1e9, y0 = 1e9, x1 = -1, y1 = -1;
    for (let y = 0; y < img.height; y++) for (let x = 0; x < img.width; x++) {
        if (getPixel(img, x, y)[3] > th) {
            if (x < x0) x0 = x; if (x > x1) x1 = x;
            if (y < y0) y0 = y; if (y > y1) y1 = y;
        }
    }
    return [x0, y0, x1, y1];
}

function scaleNearest(img, w, h) {
    const out = newImage(w, h);
    for (let y = 0; y < h; y++) {
        const sy = Math.min(img.height - 1, Math.floor((y * img.height) / h));
        for (let x = 0; x < w; x++) {
            const sx = Math.min(img.width - 1, Math.floor((x * img.width) / w));
            setPixel(out, x, y, getPixel(img, sx, sy));
        }
    }
    return out;
}

function main() {
    const refImg = decodePNG(path.resolve(ROOT, args.ref));
    const rBox = [Number(args.rx0), Number(args.ry0), Number(args.rx1), Number(args.ry1)];
    const refCrop = crop(refImg, rBox[0], rBox[1], rBox[2], rBox[3]);
    const renRaw = decodePNG(path.resolve(ROOT, args.render));
    const b = alphaBBox(renRaw);
    const renCrop = crop(renRaw, b[0], b[1], b[2] + 1, b[3] + 1);

    const refScaled = scaleNearest(refCrop, Math.round((refCrop.width * H) / refCrop.height), H);
    const renScaled = scaleNearest(renCrop, Math.round((renCrop.width * H) / renCrop.height), H);
    const pad = 24;
    const W = refScaled.width + renScaled.width + Math.max(refScaled.width, renScaled.width) + pad * 4;
    const canvas = newImage(W, H + pad * 2, [18, 18, 22, 255]);

    const blit = (img, dx, dy, alpha = 255) => {
        for (let y = 0; y < img.height; y++) for (let x = 0; x < img.width; x++) {
            const p = getPixel(img, x, y);
            if (p[3] < 8) continue;
            const a = (p[3] / 255) * (alpha / 255);
            const dst = getPixel(canvas, dx + x, dy + y);
            setPixel(canvas, dx + x, dy + y, [
                Math.round(p[0] * a + dst[0] * (1 - a)),
                Math.round(p[1] * a + dst[1] * (1 - a)),
                Math.round(p[2] * a + dst[2] * (1 - a)),
                255,
            ]);
        }
    };

    blit(refScaled, pad, pad);
    blit(renScaled, pad * 2 + refScaled.width, pad);
    const ox = pad * 3 + refScaled.width + renScaled.width;
    blit(refScaled, ox, pad, 170);
    blit(renScaled, ox, pad, 170);

    fs.mkdirSync(path.dirname(path.resolve(ROOT, args.out)), { recursive: true });
    savePNG(path.resolve(ROOT, args.out), canvas);
    const aspectRef = refCrop.width / refCrop.height;
    const aspectRen = renCrop.width / renCrop.height;
    console.log(JSON.stringify({
        out: args.out,
        referenceAspect: +aspectRef.toFixed(3),
        renderAspect: +aspectRen.toFixed(3),
        aspectRatioRenderOverRef: +(aspectRen / aspectRef).toFixed(3),
        note: '画布左=参考，中=渲染，右=50% 叠加（按同高、左对齐；中轴差异看叠加面板）',
    }, null, 2));
}

if (require.main === module) main();

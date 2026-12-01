'use strict';
/**
 * 实机审图放大镜（v51）—— 把 1600×900 的实机截图按像素裁一块并最近邻放大，方便 read_image 看清细节。
 *
 * 用法：
 *   # 只裁+放大
 *   node tools/art/crop-zoom.cjs in=run/screenshots/art-02-side.png out=build/art/crop-stand.png \
 *        x0=880 y0=250 x1=1020 y1=720 zoom=3
 *   # 与参考图并排（同高，左=参考、右=实机裁剪）—— 清遗留项时逐张对比用
 *   node tools/art/crop-zoom.cjs in=run/screenshots/art-02-side.png out=build/art/vs-crop07.png \
 *        x0=880 y0=250 x1=1020 y1=720 vs=reference/derived/crop-07-molten-column.png \
 *        vx0=0 vy0=0 vx1=510 vy1=1080 height=760
 */
const path = require('path');
const fs = require('fs');
const { decodePNG, newImage, getPixel, setPixel, savePNG } = require('../png.cjs');

const ROOT = path.resolve(__dirname, '../..');
const args = {};
for (const a of process.argv.slice(2)) { const i = a.indexOf('='); if (i > 0) args[a.slice(0, i)] = a.slice(i + 1); }
const num = (k, d) => (args[k] === undefined ? d : Number(args[k]));

function crop(img, x0, y0, x1, y1) {
    const w = x1 - x0, h = y1 - y0;
    const out = newImage(w, h);
    for (let y = 0; y < h; y++) for (let x = 0; x < w; x++) setPixel(out, x, y, getPixel(img, x0 + x, y0 + y));
    return out;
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
    const inPath = path.resolve(ROOT, args.in);
    const img = decodePNG(inPath);
    const cut = crop(img, num('x0', 0), num('y0', 0), num('x1', img.width - 1), num('y1', img.height - 1));
    const zoom = num('zoom', 0);
    let shot = zoom > 0 ? scaleNearest(cut, Math.round(cut.width * zoom), Math.round(cut.height * zoom)) : cut;

    let canvas = shot;
    const H = num('height', 0);
    if (args.vs) {
        const refImg = decodePNG(path.resolve(ROOT, args.vs));
        const refCut = crop(refImg, num('vx0', 0), num('vy0', 0), num('vx1', refImg.width - 1), num('vy1', refImg.height - 1));
        const h = H > 0 ? H : Math.max(shot.height, 480);
        const refS = scaleNearest(refCut, Math.round((refCut.width * h) / refCut.height), h);
        const shotS = zoom > 0 ? scaleNearest(cut, Math.round((cut.width * h) / cut.height), h) : scaleNearest(cut, Math.round((cut.width * h) / cut.height), h);
        const pad = 16;
        canvas = newImage(refS.width + shotS.width + pad * 4, h + pad * 2, [18, 18, 22, 255]);
        for (let y = 0; y < h; y++) {
            for (let x = 0; x < refS.width; x++) setPixel(canvas, pad + x, pad + y, getPixel(refS, x, y));
            for (let x = 0; x < shotS.width; x++) setPixel(canvas, pad * 3 + refS.width + x, pad + y, getPixel(shotS, x, y));
        }
    }
    const out = path.resolve(ROOT, args.out || 'build/art/crop-zoom.png');
    fs.mkdirSync(path.dirname(out), { recursive: true });
    savePNG(out, canvas);
    console.log(JSON.stringify({ out: path.relative(ROOT, out), size: `${canvas.width}x${canvas.height}`, from: path.relative(ROOT, inPath) }));
}

main();

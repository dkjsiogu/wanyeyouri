'use strict';
/**
 * 审图拼板 —— 把 N 张截图缩到统一格宽、按网格拼成一张，供 read_image 一次看完（逐张细节再用 crop-zoom 放大）。
 *
 * 用法：
 *   node tools/art/board.cjs out=build/art/board.png cols=5 cell=320 \
 *        files=run/screenshots/art-01-front.png,run/screenshots/art-02-side.png,...
 */
const fs = require('fs');
const path = require('path');
const { decodePNG, newImage, getPixel, setPixel, savePNG } = require('../png.cjs');
const { drawText } = require('../render-model.cjs');

const ROOT = path.resolve(__dirname, '../..');
const args = {};
for (const a of process.argv.slice(2)) { const i = a.indexOf('='); if (i > 0) args[a.slice(0, i)] = a.slice(i + 1); }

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
    const files = (args.files || '').split(',').map((s) => s.trim()).filter(Boolean);
    const cols = Number(args.cols || 4);
    const cell = Number(args.cell || 320);
    const pad = 6, labelH = 14, bg = [16, 16, 20, 255];
    const rows = Math.ceil(files.length / cols);
    const rowH = [];
    const imgs = files.map((f) => {
        const img = decodePNG(path.resolve(ROOT, f));
        const w = cell, h = Math.max(1, Math.round((img.height * cell) / img.width));
        return { name: path.basename(f).replace(/\.png$/, ''), img: scaleNearest(img, w, h) };
    });
    for (let r = 0; r < rows; r++) {
        let h = 0;
        for (let c = 0; c < cols; c++) { const i = r * cols + c; if (i < imgs.length) h = Math.max(h, imgs[i].img.height); }
        rowH.push(h);
    }
    const W = cols * cell + (cols + 1) * pad;
    const H = rowH.reduce((s, h) => s + h + labelH + pad, 0) + pad;
    const canvas = newImage(W, H, bg);
    let y = pad;
    for (let r = 0; r < rows; r++) {
        for (let c = 0; c < cols; c++) {
            const i = r * cols + c;
            if (i >= imgs.length) continue;
            const x = pad + c * (cell + pad);
            for (let yy = 0; yy < imgs[i].img.height; yy++) {
                for (let xx = 0; xx < cell; xx++) setPixel(canvas, x + xx, y + yy, getPixel(imgs[i].img, xx, yy));
            }
            drawText(canvas, imgs[i].name, x + 1, y + imgs[i].img.height + 1, [235, 235, 235, 255], 1);
        }
        y += rowH[r] + labelH + pad;
    }
    const out = path.resolve(ROOT, args.out || 'build/art/board.png');
    fs.mkdirSync(path.dirname(out), { recursive: true });
    savePNG(out, canvas);
    console.log(JSON.stringify({ out: path.relative(ROOT, out), size: `${W}x${H}`, tiles: imgs.length }));
}

main();

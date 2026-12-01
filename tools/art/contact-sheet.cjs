'use strict';
/**
 * v59 收尾：把一次实机的全部机位拼成**一张**联络表（联络表用于"23 图逐张复核"的总览；
 * 逐张细节仍要 read_image 单张看）。零依赖：读 PNG → 最近邻缩放 → 平铺 + 标签。
 *
 * 用法：node tools/art/contact-sheet.cjs [dir=run/screenshots] [out=build/art/v59-contact-sheet.png] [cols=4] [tw=400]
 */
const fs = require('fs');
const path = require('path');
const { decodePNG, newImage, setPixel, getPixel, savePNG } = require('../png.cjs');
const { drawText } = require('../render-model.cjs');

const ROOT = path.resolve(__dirname, '../..');
const args = {};
for (const a of process.argv.slice(2)) { const i = a.indexOf('='); if (i > 0) args[a.slice(0, i)] = a.slice(i + 1); }
const DIR = path.join(ROOT, args.dir || 'run/screenshots');
const OUT = path.join(ROOT, args.out || 'build/art/v59-contact-sheet.png');
const COLS = Number(args.cols || 4);
const TW = Number(args.tw || 400);
const PAD = 6, LBL = 14;

function resizeNN(img, w2, h2) {
    const out = newImage(w2, h2);
    for (let y = 0; y < h2; y++) for (let x = 0; x < w2; x++) {
        setPixel(out, x, y, getPixel(img, Math.min(img.width - 1, Math.floor((x * img.width) / w2)), Math.min(img.height - 1, Math.floor((y * img.height) / h2))));
    }
    return out;
}

const files = fs.readdirSync(DIR).filter((f) => f.endsWith('.png')).sort();
if (!files.length) { console.error('没有截图：' + DIR); process.exit(1); }
const shots = files.map((f) => {
    const img = decodePNG(path.join(DIR, f));
    const th = Math.round(img.height * TW / img.width);
    return { name: f.replace(/\.png$/, ''), small: resizeNN(img, TW, th), h: th };
});
const cellH = Math.max(...shots.map((s) => s.h));
const rows = Math.ceil(shots.length / COLS);
const W = COLS * (TW + PAD) + PAD, H = rows * (cellH + LBL + PAD) + PAD;
const out = newImage(W, H, [16, 16, 20, 255]);
shots.forEach((s, i) => {
    const cx = PAD + (i % COLS) * (TW + PAD), cy = PAD + Math.floor(i / COLS) * (cellH + LBL + PAD);
    for (let y = 0; y < s.h; y++) for (let x = 0; x < TW; x++) setPixel(out, cx + x, cy + LBL + y, getPixel(s.small, x, y));
    drawText(out, `${i + 1}. ${s.name}`, cx + 1, cy + 2, [220, 235, 255, 255], 1);
});
fs.mkdirSync(path.dirname(OUT), { recursive: true });
savePNG(OUT, out);
console.log(`${shots.length} 张 → ${path.relative(ROOT, OUT)}（${W}x${H}，${COLS} 列）`);

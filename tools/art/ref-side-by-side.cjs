'use strict';
/**
 * v57 ⑤：参考并排图生成器（≥10 张）—— 每张参考 crop 配一张"我方实机同区域裁切"，等高并排。
 *
 * 区域怎么定（不许猜）：
 *   实机侧一律用 `run/validation/wanYeArtShot-probes.json` 的**实例探针**（盘心屏幕坐标 + pxPerUnit）
 *   换算模型单位窗口（1 单位 = 1/16 格 = 探针的 pxPerUnit 像素），不靠连通域猜实例。
 *   窗口写在下面的表里（单位：模型单位，原点 = 日轮盘心 SUN_CY=29.4）。
 *
 * 用法：node tools/art/ref-side-by-side.cjs          # 输出 build/art/v57-ref-vs/<name>.png
 */
const fs = require('fs');
const path = require('path');
const L = require('./criteria-lib.cjs');
const { getPixel, newImage, setPixel, savePNG, decodePNG } = require('../png.cjs');

const ROOT = L.ROOT;
const PROBES = path.join(ROOT, 'run/validation/wanYeArtShot-probes.json');
const SHOTDIR = path.join(ROOT, 'run/screenshots');
const OUTDIR = path.join(ROOT, 'build/art/v57-ref-vs');
const SUN_CY = 29.4;

/** 每行：参考 crop、实机图、实例 context、窗口（模型单位：dx 相对盘心、y0/y1 模型 y、halfW 半宽）。 */
const TABLE = [
  { crop: 'crop-01-blade-swing', shot: 'art-11-hold-first-person', ctx: 'FIRST_PERSON_RIGHT_HAND', y0: -8, y1: 42.6, halfW: 8, label: '挥砍末态（刃身主轴）' },
  { crop: 'crop-02-blade-tip-flame', shot: 'art-08-tip-close', ctx: 'THIRD_PERSON_RIGHT_HAND', y0: 18, y1: 44, halfW: 6, label: '刃尖焰（1R 白焰）' },
  { crop: 'crop-03-beam-diagonal', shot: 'art-14-third-person-hold', ctx: 'THIRD_PERSON_RIGHT_HAND', y0: -8, y1: 42.6, halfW: 10, label: '斜置柱体（第三人称 roll 38°）' },
  { crop: 'crop-04-weapon-vertical', shot: 'art-01-front', ctx: 'THIRD_PERSON_RIGHT_HAND', y0: -8.3, y1: 42.6, halfW: 7, label: '竖持整把' },
  { crop: 'crop-05-flame-crown', shot: 'art-07-sun-close', ctx: 'THIRD_PERSON_RIGHT_HAND', y0: 22, y1: 43, halfW: 7, label: '火冠' },
  { crop: 'crop-06-sun-spiral', shot: 'art-07-sun-close', ctx: 'THIRD_PERSON_RIGHT_HAND', y0: 23.5, y1: 35.5, halfW: 5, label: '日轮螺旋' },
  { crop: 'crop-07-molten-column', shot: 'art-07-sun-close', ctx: 'THIRD_PERSON_RIGHT_HAND', y0: 2, y1: 27, halfW: 5.5, label: '熔柱（日轮下）' },
  { crop: 'crop-08-trunk-grip', shot: 'art-06-grip-close', ctx: 'THIRD_PERSON_RIGHT_HAND', y0: -9, y1: 6, halfW: 5, label: '握把' },
  { crop: 'crop-09-blade-side', shot: 'art-02-side', ctx: 'THIRD_PERSON_RIGHT_HAND', y0: -8.3, y1: 42.6, halfW: 9, label: '刃侧厚度' },
  { crop: 'crop-10-grip-veins', shot: 'art-06-grip-close', ctx: 'THIRD_PERSON_RIGHT_HAND', y0: -6, y1: 4, halfW: 4, label: '握把藤纹' },
  // ★ v59 ⑦：两个**特写机位**的并排（现有 10 行口径不动）。这两行用 `native=1`：
  //   参考被**缩放到与实机相同的 px/模型单位**（不缩放到同高）—— 用户 2026-09-26 的指正：
  //   "拿缩放图和自己的成品图比大小"量不出大小；同 px/格 才能同时看大小与形状。
  { crop: 'crop-05-flame-crown', shot: 'art-18-crown-macro', ctx: 'THIRD_PERSON_RIGHT_HAND', y0: 22, y1: 43, halfW: 7, label: '火冠特写（同 px/格）', native: true },
  { crop: 'crop-01-blade-swing', shot: 'art-19-blade-macro', ctx: 'THIRD_PERSON_RIGHT_HAND', y0: -8, y1: 42.6, halfW: 8, label: '刃身特写（同 px/格）', native: true },
];

function readProbes() {
  if (!fs.existsSync(PROBES)) throw new Error('缺 run/validation/wanYeArtShot-probes.json（先跑实机）');
  const j = JSON.parse(fs.readFileSync(PROBES, 'utf8'));
  return j.shots || j;
}

/** 最近邻缩放（保持像素，不插值）。 */
function resizeNN(img, w2, h2) {
  const out = newImage(w2, h2);
  for (let y = 0; y < h2; y++) for (let x = 0; x < w2; x++) {
    setPixel(out, x, y, getPixel(img, Math.min(img.width - 1, Math.floor((x * img.width) / w2)), Math.min(img.height - 1, Math.floor((y * img.height) / h2))));
  }
  return out;
}

function crop(img, x0, y0, x1, y1) {
  const w = Math.max(1, Math.min(img.width, x1) - Math.max(0, x0));
  const h = Math.max(1, Math.min(img.height, y1) - Math.max(0, y0));
  const out = newImage(w, h, [16, 16, 20, 255]);
  for (let y = 0; y < h; y++) for (let x = 0; x < w; x++) setPixel(out, x, y, getPixel(img, Math.max(0, x0) + x, Math.max(0, y0) + y));
  return out;
}

const probes = readProbes();
fs.mkdirSync(OUTDIR, { recursive: true });
let made = 0;
const rows = [];
for (const t of TABLE) {
  const shotProbes = probes[t.shot];
  const p = shotProbes && shotProbes[t.ctx];
  const shotPath = path.join(SHOTDIR, t.shot + '.png');
  if (!p || !fs.existsSync(shotPath)) { rows.push({ ...t, ok: false, why: !p ? '无探针' : '无截图' }); continue; }
  const cx = p.x, cy = p.y, ppu = p.pxPerUnit;
  const live = decodePNG(shotPath);
  const x0 = Math.round(cx - t.halfW * ppu), x1 = Math.round(cx + t.halfW * ppu);
  const yTop = Math.round(cy - (t.y1 - SUN_CY) * ppu), yBot = Math.round(cy - (t.y0 - SUN_CY) * ppu);
  const our = crop(live, x0, yTop, x1, yBot);
  const ref = L.loadRef(t.crop + '.png');
  let refS, ourS;
  if (t.native) {
    // 同 px/模型单位：参考按"实机窗口的像素宽"等比缩放 ⇒ 两边 1 模型单位 = 同样多像素
    const w2 = our.width;
    refS = resizeNN(ref, w2, Math.max(1, Math.round((ref.height * w2) / ref.width)));
    ourS = our;
  } else {
    const H = 640;
    refS = resizeNN(ref, Math.max(1, Math.round((ref.width * H) / ref.height)), H);
    ourS = resizeNN(our, Math.max(1, Math.round((our.width * H) / our.height)), H);
  }
  const H = Math.max(refS.height, ourS.height);
  const gap = 10;
  const out = newImage(refS.width + gap + ourS.width, H, [22, 22, 26, 255]);
  for (let y = 0; y < H; y++) {
    for (let x = 0; x < refS.width; x++) if (y < refS.height) setPixel(out, x, y, getPixel(refS, x, y));
    for (let x = 0; x < ourS.width; x++) if (y < ourS.height) setPixel(out, refS.width + gap + x, y, getPixel(ourS, x, y));
  }
  savePNG(path.join(OUTDIR, path.basename(t.crop).replace(/\.png$/, '') + '-vs-live.png'), out);
  made++;
  rows.push({ crop: t.crop, shot: t.shot, ctx: t.ctx, label: t.label, ok: true, windowPx: { x0, y0: yTop, x1, y1: yBot, ppu: +ppu.toFixed(3) }, out: `build/art/v57-ref-vs/${path.basename(t.crop).replace(/\.png$/, '')}-vs-live.png` });
}
fs.writeFileSync(path.join(ROOT, 'build/art/v57-ref-vs.json'), JSON.stringify({ generatedAt: new Date().toISOString(), made, total: TABLE.length, rows }, null, 2));
for (const r of rows) console.log(r.ok ? `PASS ${r.crop} ↔ ${r.shot}（窗口 ${JSON.stringify(r.windowPx)}）` : `SKIP ${r.crop} ↔ ${r.shot} — ${r.why}`);
console.log(`ref-side-by-side: ${made}/${TABLE.length} 张`);
process.exit(made === TABLE.length ? 0 : 1);

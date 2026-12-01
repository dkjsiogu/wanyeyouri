'use strict';
/**
 * 参考图比例测量 —— 补上"从来没做过比例表"这个最致命的缺口。
 *
 * 输入：竖持武器参考图（reference/derived/ref-vertical-8bit.png）。
 * 方法：逐行按色调把像素分类（炭黑木干 / 赤红熔芯 / 橙金火焰 / 白热 / 肤色=手），
 *       得到每一行的武器宽度与主导色，据此推出：
 *         · 全长（相对画面高度）
 *         · 四段（根须/柄、木干护手、赤刃、火冠）各占百分比
 *         · 每 5% 高度处的半宽（用于定模型剖面）
 *         · 手的纵向位置（握持位置 ⇒ 模型原点该放哪）
 * 输出：build/art/proportions.json + build/art/proportions-sheet.png（带标尺的可视化）
 */
const fs = require('fs');
const path = require('path');
const { decodePNG, newImage, setPixel, savePNG } = require('../png.cjs');

const ROOT = path.resolve(__dirname, '../..');
const SRC = path.join(ROOT, 'reference/derived/ref-vertical-8bit.png');

function classify(r, g, b) {
    const max = Math.max(r, g, b), min = Math.min(r, g, b);
    const v = max / 255, s = max === 0 ? 0 : (max - min) / max;
    let h = 0;
    if (max !== min) {
        if (max === r) h = (60 * ((g - b) / (max - min)) + 360) % 360;
        else if (max === g) h = 60 * ((b - r) / (max - min)) + 120;
        else h = 60 * ((r - g) / (max - min)) + 240;
    }
    if (s < 0.16) return v > 0.80 ? 'white' : v > 0.45 ? 'skin' : 'dark';
    if (h >= 25 && h < 48 && v > 0.55) return 'skin';           // 手的肤色（低饱和橙）
    if (h < 18 || h >= 340) return v > 0.55 ? 'red' : 'dark';
    if (h < 42) return v > 0.85 ? 'white' : v > 0.55 ? 'orange' : 'red';
    if (h < 70) return v > 0.85 ? 'white' : 'orange';
    if (h >= 280 && h < 340) return 'pink';
    return 'other';
}

function main() {
    const img = decodePNG(SRC);
    const { width: W, height: H, data } = img;
    const at = (x, y) => {
        const o = (y * W + x) * 4;
        return [data[o], data[o + 1], data[o + 2], data[o + 3]];
    };

    const rows = [];
    for (let y = 0; y < H; y++) {
        let hot = 0, dark = 0, orange = 0, white = 0, skin = 0, pink = 0;
        let minX = 1e9, maxX = -1e9;
        for (let x = 0; x < W; x++) {
            const [r, g, b, a] = at(x, y);
            if (a < 32) continue;
            const c = classify(r, g, b);
            if (c === 'skin') { skin++; continue; }               // 手不算武器
            if (c === 'other') continue;
            if (c === 'dark') dark++;
            else if (c === 'red') hot++;
            else if (c === 'orange') orange++;
            else if (c === 'white') white++;
            else if (c === 'pink') pink++;
            if (c !== 'skin') { minX = Math.min(minX, x); maxX = Math.max(maxX, x); }
        }
        const weapon = hot + dark + orange + white + pink;
        // 武器"实体"阈值：该行有足够多的武器色像素，且横向连续（排除人物/背景噪声）
        rows.push({ y, weapon, hot, dark, orange, white, skin, span: maxX >= minX ? maxX - minX + 1 : 0, ok: weapon >= 6 && maxX - minX >= 3 });
    }

    // 找出最长的连续"武器行"区间
    let best = null, cur = null;
    for (const row of rows) {
        if (row.ok) {
            if (!cur) cur = { from: row.y, to: row.y, n: 1 };
            else { cur.to = row.y; cur.n++; }
        } else if (cur) {
            if (!best || cur.n > best.n) best = cur;
            cur = null;
        }
    }
    if (cur && (!best || cur.n > best.n)) best = cur;
    if (!best) throw new Error('没测到连续的武器区域，检查参考图裁切');

    const band = rows.slice(best.from, best.to + 1);
    const total = band.length;
    const frac = (y) => (y - best.from) / total;              // 0 = 顶端, 1 = 底端

    // 分段：主导色比例（顶端火冠 → 中段赤刃 → 底段炭黑）
    const seg = (from, to) => {
        let hot = 0, dark = 0, orange = 0, white = 0;
        for (const row of band) {
            const f = frac(row.y);
            if (f < from || f >= to) continue;
            hot += row.hot; dark += row.dark; orange += row.orange; white += row.white;
        }
        const sum = hot + dark + orange + white || 1;
        return { hot: +(hot / sum).toFixed(3), dark: +(dark / sum).toFixed(3), orange: +(orange / sum).toFixed(3), white: +(white / sum).toFixed(3) };
    };

    // 每 5% 半宽（相对全长）
    const widths = [];
    for (let i = 0; i < 20; i++) {
        const f0 = i / 20, f1 = (i + 1) / 20;
        const inBand = band.filter((row) => frac(row.y) >= f0 && frac(row.y) < f1);
        const spans = inBand.map((r) => r.span).sort((a, b) => a - b);
        const med = spans.length ? spans[Math.floor(spans.length / 2)] : 0;
        widths.push({ bandFrom: f0, bandTo: f1, medianSpanPx: med, halfWidthOverLength: +((med / 2) / total).toFixed(4) });
    }

    // 手的位置（肤色最多的一行）
    let handRow = -1, handMax = 0;
    for (const row of rows) if (row.skin > handMax) { handMax = row.skin; handRow = row.y; }
    const handFrac = handRow >= 0 ? +frac(handRow).toFixed(3) : null;

    const darkBandEnd = band.find((r) => r.dark > (r.hot + r.orange + r.white))?.y;
    const report = {
        source: 'reference/derived/ref-vertical-8bit.png',
        imageSize: [W, H],
        weaponRowRange: [best.from, best.to],
        weaponLengthPx: total,
        lengthOverImageHeight: +(total / H).toFixed(3),
        handRowPx: handRow >= 0 ? handRow : null,
        handAtFractionFromTop: handFrac,
        gripToTipOverLength: handFrac === null ? null : +(1 - handFrac).toFixed(3),
        darkestStartPx: darkBandEnd ?? null,
        segmentsByColor: {
            top0_20_flameCrown: seg(0.00, 0.20),
            mid20_60_blade: seg(0.20, 0.60),
            low60_100_trunk: seg(0.60, 1.00),
        },
        widthProfile: widths,
        widestHalfWidthOverLength: Math.max(...widths.map((w) => w.halfWidthOverLength)),
    };
    fs.mkdirSync(path.join(ROOT, 'build/art'), { recursive: true });
    fs.writeFileSync(path.join(ROOT, 'build/art/proportions.json'), JSON.stringify(report, null, 2));

    // 可视化：把测量结果画成标尺图
    const sheet = newImage(Math.max(320, W), H);
    for (let y = 0; y < H; y++) for (let x = 0; x < W; x++) {
        const [r, g, b, a] = at(x, y);
        setPixel(sheet, x, y, r, g, b, a < 32 ? 40 : a);
    }
    const mark = (y, r, g, b) => {
        for (let x = 0; x < 12; x++) setPixel(sheet, x, y, r, g, b, 255);
        for (let x = W - 12; x < W; x++) setPixel(sheet, x, y, r, g, b, 255);
    };
    for (let p = 0; p <= 100; p += 25) mark(best.from + Math.round((total * p) / 100), 120, 220, 255);   // 每 25%
    if (handRow >= 0) { mark(handRow, 60, 255, 120); mark(handRow - 1, 60, 255, 120); }
    savePNG(path.join(ROOT, 'build/art/proportions-sheet.png'), sheet);

    console.log(JSON.stringify(report, null, 2));
}

if (require.main === module) main();

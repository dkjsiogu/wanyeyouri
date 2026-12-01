'use strict';
/**
 * v58 ①：envelope_profile —— 把「体量」变成判据（先红着进门，再动几何）。
 *
 * 用户口径（2026-09-25 本轮定稿）：
 *   · **同高归一化**的 **12 段包络宽度**：每段平均跨度 ÷ 该段自身的"手→顶尖"高度（尺度无关）；
 *   · 包络 **含黑枝与白焰，不只红芯** ⇒ 我方用整张合成图的 alpha 包络（烘焙层 + 程序化焰 + 日轮），
 *     参考侧用已审计的 `reference/derived/ref-weapon-profile.json`（`mask=edges`，白焰丝的墨描边算进宽度）；
 *   · **冠部高度 / 宽度两个数**（冠 = 日轮盘心以上那段）；
 *   · 直接对参考列：`0.368 / 0.27 / 0.21`（audited 表的 最宽 0.3684 / band3 0.2701 / band7 0.2113）。
 *
 * 为什么还要 `refFresh`（重算参考列）：
 *   本工具 **不写死**参考列 —— 每次都用 `crop-04-weapon-vertical.png` 上 72%（v57 align-ref 已审计窗口）
 *   + v57 的"武器热材料"掩膜 + 最大连通域 + 逐行跨度 **重算一遍**，并报可信度（贴边率 / 最大域占比 / 上下端）。
 *   重算列与 audited 列的差单列成 `refFreshComparable`：对不上就说对不上（纪律 ★8），不当成"量到了"。
 *   v58 实测：audited 列 **无法**由现有资产+任何一套掩膜/参数复现（见 build/art/envelope-profile.json 的
 *   `refFresh.note`）；因此 **红线的权威参考列 = audited 表**，重算列只做交叉校验。
 *
 * 红线（v58 初版；绝对值，单位 = "手→顶尖"总高的比例）：
 *   R1 `max_width_over_h`   |Δ| ≤ 0.05（参考 0.3684）—— 单行最宽（体量的"最胖一圈"）
 *   R2 `crown_band_width`   |Δ| ≤ 0.03（参考 0.2701）—— 冠部带（顶部 4 段里最宽的那段）
 *   R3 `profile_rms`        RMS ≤ 0.10 且 单段 ≤ 0.15 —— **老红线，不回退**（selfcheck 同值同源）
 *   R4 `crown_rms_top4`     顶部 4 段 RMS ≤ 0.05 —— 冠部形状（本轮新加）
 *   门槛怎么来的：R1/R2 由 audited 参考实测定（R2 取"参考冠部带"值）；R3 沿用 selfcheck 双红线；
 *   R4 由 R3 的 1/2 起步。**先红着进门**：当前 R1/R2 必红，几何收敛后按 3 次实测再定稿（纪律④）。
 *
 * 用法：
 *   node tools/art/envelope-profile.cjs --selftest     # 合成自检（带真值，先过再上真图）
 *   node tools/art/envelope-profile.cjs [--json]        # 真图：我们的包络 vs 参考列
 *   node tools/art/envelope-profile.cjs bands=12 margin=...
 * 输出：build/art/envelope-profile.json、build/art/envelope-profile.png（判读板）、
 *       build/art/envelope-ours.png（我方合成图，供 read_image 复核）
 */
const fs = require('fs');
const path = require('path');
const L = require('./criteria-lib.cjs');
const { renderLayers, loadRenderSet, Canvas, drawText } = require('../render-model.cjs');
const { getPixel, newImage, setPixel, savePNG, decodePNG } = require('../png.cjs');
const { bandProfileRange } = require('./silhouette-metric.cjs');
const crownArc = require('./crown-arc.cjs');

const ROOT = path.resolve(__dirname, '../..');
const args = {};
for (const a of process.argv.slice(2)) { const i = a.indexOf('='); if (i > 0) args[a.slice(0, i)] = a.slice(i + 1); }

const BANDS = Number(args.bands || 12);
const HANDTIP_TOP = Number(args.top || 42.6);      // 与 render-hand-to-tip / model-metrics 同口径
const HANDTIP_BOTTOM = Number(args.bottom || 0);   // 手 = y0
const TOTAL_H = HANDTIP_TOP - HANDTIP_BOTTOM;
const REF_FILE = 'reference/derived/ref-weapon-profile.json';
const REF_CROP = 'reference/derived/crop-04-weapon-vertical.png';
const REF_WINDOW = [0.0, 0.72];                    // v57 align-ref 的 `full` 审计窗口
const RED = {
    maxWidthAbs: 0.05,
    crownBandAbs: 0.03,
    profileRms: 0.10,
    profileBandMax: 0.15,
    crownRmsTop4: 0.05,
    crownBands: 4,
};

/* ------------------------------------------------------------------ 口径原语 */

/** 参考侧"武器热材料"掩膜（v57 align-ref 已审计，逐字同源）。 */
function hotRule(r, g, b) {
    const { h, s, v } = L.hsv(r, g, b);
    const red = (h >= 330 || h < 22) && s > 0.45 && v > 0.26;
    const magenta = h >= 290 && h < 345 && s > 0.28 && v > 0.45;
    const hotGold = h >= 22 && h < 62 && s > 0.55 && v > 0.55;
    return red || magenta || hotGold || v < 0.34;
}

/** 白焰 / 金焰（我方合成图上的"火"，与参考侧的 classify 同族）。 */
const isWhite = (r, g, b) => L.isWhiteFlame(r, g, b);
const isGoldFlame = (r, g, b) => { const { h, s, v } = L.hsv(r, g, b); return v > 0.62 && s >= 0.40 && h >= 18 && h < 66; };
const isOrangeFlame = (r, g, b) => { const { h, s, v } = L.hsv(r, g, b); return v > 0.55 && s >= 0.50 && h >= 8 && h < 40; };
const isFlame = (r, g, b) => isWhite(r, g, b) || isGoldFlame(r, g, b) || isOrangeFlame(r, g, b);

/**
 * 12 段剖面（**同高归一化**）：每段平均跨度 ÷ 高度。
 * 与 criteria-lib.silhouette 的区别：那个按"最宽段"归一化（看形状），这个按**高度**归一化（看体量，可与参考直接比）。
 */
function bandProfileFromSpans(spans, top, bottom, bands = BANDS) {
    const h = bottom - top + 1;
    const out = [];
    for (let b = 0; b < bands; b++) {
        const y0 = top + Math.round((b * h) / bands);
        const y1 = top + Math.round(((b + 1) * h) / bands) - 1;
        let sum = 0, n = 0;
        for (let y = y0; y <= Math.max(y0, y1); y++) {
            const s = spans[y];
            if (s && s.span > 0) { sum += s.span; n++; }
        }
        out.push(n ? +(sum / n / h).toFixed(4) : 0);
    }
    return { height: h, profile: out };
}

/** 单行最宽 + 最宽处相对高度。 */
function maxRowOf(spans, top, bottom) {
    let widest = { span: 0, y: top };
    for (let y = top; y <= bottom; y++) if (spans[y] && spans[y].span > widest.span) widest = spans[y];
    const h = bottom - top + 1;
    return { span: widest.span, y: widest.y, overH: +(widest.span / h).toFixed(4), at: +((widest.y - top) / h).toFixed(4) };
}

/* ------------------------------------------------------------------ 参考侧 */

/** 参考列（权威）：audited 的 ref-weapon-profile.json（与 Java REF_BAND_WIDTHS 同源，selfcheck 每次校验）。 */
function refAudited() {
    const j = JSON.parse(fs.readFileSync(path.join(ROOT, REF_FILE), 'utf8'));
    const p = j.bandWidthOverHeight;
    const top = p.slice(0, RED.crownBands);
    return {
        source: REF_FILE,
        profile: p,
        maxWidthOverH: j.maxWidthOverHeight,
        widestAt: j.widestAt,
        widestSpanPx: j.widestSpanPx,
        heightPx: j.heightPx,
        crownBands: RED.crownBands,
        crownBandIndex: top.indexOf(Math.max(...top)),
        crownBandWidthOverH: +Math.max(...top).toFixed(4),
        note: 'audited（v53 按审计值逐字恢复；bandWidthOverHeight 与 WanYeArtShot.REF_BAND_WIDTHS 逐值一致）',
    };
}

/** 参考列（重算，每次跑）：crop-04 上 72% + 热材料掩膜 + 最大连通域 + 逐行跨度 → 同高归一化 12 段。 */
function refFresh() {
    const img = decodePNG(path.join(ROOT, REF_CROP));
    const y1 = Math.round(REF_WINDOW[1] * img.height) - 1;
    const raw = L.maskOf(img, hotRule);
    const m = new Uint8Array(img.width * img.height);
    let n = 0;
    for (let y = 0; y <= y1; y++) for (let x = 0; x < img.width; x++) if (raw.m[y * img.width + x]) { m[y * img.width + x] = 1; n++; }
    const lc = L.largestComponent({ m, w: img.width, h: img.height, n });
    const spans = L.rowSpans(lc, { maxGap: 6 });
    const rows = spans.filter((s) => s.span > 0);
    if (!rows.length) return { empty: true, source: REF_CROP };
    const top = rows[0].y, bottom = rows[rows.length - 1].y;
    const { height, profile } = bandProfileFromSpans(spans, top, bottom);
    const mx = maxRowOf(spans, top, bottom);
    return {
        source: REF_CROP,
        window: REF_WINDOW,
        mask: 'hotRule（v57 align-ref 同源：赤/品红/高饱和金/墨黑）+ 窗口内最大连通域 + rowSpans(maxGap=6)',
        top, bottom, heightPx: height, widestSpanPx: mx.span,
        maxWidthOverH: mx.overH, widestAt: mx.at,
        crownBands: RED.crownBands,
        crownBandWidthOverH: +Math.max(...profile.slice(0, RED.crownBands)).toFixed(4),
        profile,
        credit: {
            borderTouch: +L.borderTouchFrac(spans, img.width).toFixed(4),
            largestShare: +(lc.largestShare || 0).toFixed(4),
            rawFrac: +raw.frac.toFixed(4),
            verdict: (lc.largestShare || 0) >= 0.5 && L.borderTouchFrac(spans, img.width) <= 0.25 ? '可信' : '不可信（背景并进掩膜）',
        },
        note: '重算列与 audited 列不是同一张图/同一窗口：audited = 93CE 原图 crop(52,38,295,645) mask=edges、axis=158；'
            + '本列 = crop-04 上 72% + 热材料掩膜。两者只在"量与归一化"上同口径，绝对值不可互替 ⇒ 红线仍取 audited 列。',
    };
}

/* ------------------------------------------------------------------ 我方侧 */

/** 我方合成图（烘焙 7 层 + 程序化焰 + 日轮，实机顺序）：alpha 包络 = 含黑枝与白焰的"画出来的包络"。 */
function buildOurs() {
    const set = loadRenderSet(path.join(ROOT, 'tools/art/render-set.json'));
    const tables = crownArc.parseTables();
    const proc = crownArc.layeredProcedural(tables, () => true, 'build/art/envelope-procflame.json');
    const sunLayer = set.layers.find((l) => l.name === 'sun');
    const layers = [...set.layers.filter((l) => l.name !== 'sun'), proc, sunLayer];
    const view = { label: 'ENVELOPE', yaw: 0, pitch: 0, width: 400, height: 620, scale: 10, pivot: [0, 13, 0], background: [0, 0, 0, 0] };
    const { canvas } = renderLayers(layers, view, set.assetRoot);
    const pyOf = (y) => Math.round(view.height / 2 - (y - view.pivot[1]) * view.scale);
    const procTop = Math.max(...tables.tongues.map((t) => t.y + t.len), ...tables.body.map((b) => b.y + b.h));
    const topY = Math.max(HANDTIP_TOP, procTop);
    const pyTop = pyOf(topY), pyBottom = pyOf(HANDTIP_BOTTOM);
    const r = bandProfileRange(canvas.img, pyTop, pyBottom, BANDS);
    const spans = [];
    for (let y = 0; y < canvas.img.height; y++) {
        let lo = -1, hi = -1;
        for (let x = 0; x < canvas.img.width; x++) if (getPixel(canvas.img, x, y)[3] > 24) { if (lo < 0) lo = x; hi = x; }
        spans.push({ y, lo, hi, span: hi < 0 ? 0 : hi - lo + 1 });
    }
    const mx = maxRowOf(spans, r.top, r.bottom);

    // 冠部（日轮盘心以上）两个数：包络口径 + 白焰口径（都要排除日轮盘面自身的像素）
    const sunRow = pyOf(tables.sun.cy);
    const modelYOf = (py) => +(view.pivot[1] + (view.height / 2 - py) / view.scale).toFixed(2);
    const modelXOf = (px) => +(((px + 0.5) - view.width / 2) / view.scale).toFixed(3);
    const inDisc = (px, py) => {
        const dx = modelXOf(px), dy = modelYOf(py) - tables.sun.cy;
        return Math.hypot(dx, dy) <= tables.sun.r + 0.2;
    };
    let envTopRow = -1, envBotRow = -1, flameTopRow = -1, flameBotRow = -1, fTopAll = -1, fBotAll = -1;
    let flamePx = 0, whitePx = 0;
    for (let y = Math.max(0, r.top); y <= Math.min(canvas.img.height - 1, r.bottom); y++) {
        let flameHere = false;
        for (let x = 0; x < canvas.img.width; x++) {
            const p = getPixel(canvas.img, x, y);
            if (p[3] <= 24) continue;
            if (y <= sunRow) {
                if (envTopRow < 0) envTopRow = y;
                envBotRow = Math.max(envBotRow, y);
            }
            if (inDisc(x, y)) continue;                      // ★ 盘面自己的金/奶油像素不算"冠部白焰"
            if (isFlame(p[0], p[1], p[2])) {
                flamePx++;
                if (isWhite(p[0], p[1], p[2])) whitePx++;
                flameHere = true;
                if (fTopAll < 0) fTopAll = y;
                fBotAll = y;
            }
        }
        if (flameHere && y <= sunRow) { if (flameTopRow < 0) flameTopRow = y; flameBotRow = y; }
    }
    const spanIn = (lo, hi) => { let w = 0; for (let y = lo; y <= hi; y++) w = Math.max(w, spans[y] ? spans[y].span : 0); return w; };
    const envW = spanIn(envTopRow, envBotRow), flameW = spanIn(flameTopRow, flameBotRow);
    const crown = {
        definition: '冠 = 日轮盘心（SUN_CY）以上、包络/火焰像素的最上→最下；日轮盘面自身像素（r≤SUN_R+0.2）一律排除',
        sunCy: tables.sun.cy,
        envelope: {
            topModelY: modelYOf(envTopRow), bottomModelY: modelYOf(envBotRow),
            heightOverH: +((modelYOf(envTopRow) - modelYOf(envBotRow)) / TOTAL_H).toFixed(4),
            widthOverH: +(envW / r.heightPx).toFixed(4),
        },
        flame: {
            topModelY: modelYOf(flameTopRow), bottomModelY: modelYOf(flameBotRow),
            heightOverH: +((modelYOf(flameTopRow) - modelYOf(flameBotRow)) / TOTAL_H).toFixed(4),
            widthOverH: +(flameW / r.heightPx).toFixed(4),
            verticalExtentOverH: fTopAll < 0 ? 0 : +((modelYOf(fTopAll) - modelYOf(fBotAll)) / TOTAL_H).toFixed(4),
            flamePx, whitePx, whiteShare: flamePx ? +(whitePx / flamePx).toFixed(4) : 0,
        },
    };
    return {
        view: { width: view.width, height: view.height, scale: view.scale, pivot: view.pivot },
        windowModelY: [HANDTIP_BOTTOM, topY],
        profile: r.profile, heightPx: r.heightPx, top: r.top, bottom: r.bottom,
        maxWidthOverH: mx.overH, widestAt: mx.at, widestSpanPx: mx.span,
        crownBandWidthOverH: +Math.max(...r.profile.slice(0, RED.crownBands)).toFixed(4),
        crown,
        counts: { body: tables.body.length, tongues: tables.tongues.length, flamePx, whitePx },
        canvas: canvas.img,
        note: 'alpha>24 包络（烘焙 7 层 + 程序化焰 + 日轮，实机顺序）；程序化焰相位=0（逐帧摆动不做，跨 run 确定性）',
    };
}

/* ------------------------------------------------------------------ 合成自检 */

function makeImage(w, h, fn) {
    const img = newImage(w, h, [0, 0, 0, 0]);
    for (let y = 0; y < h; y++) for (let x = 0; x < w; x++) { const c = fn(x, y); if (c) setPixel(img, x, y, c); }
    return img;
}

function selfTests() {
    const out = [];
    const t = (name, ok, detail) => out.push({ name, ok: !!ok, detail });
    const spansOf = (img) => {
        const s = [];
        for (let y = 0; y < img.height; y++) {
            let lo = -1, hi = -1;
            for (let x = 0; x < img.width; x++) if (getPixel(img, x, y)[3] > 24) { if (lo < 0) lo = x; hi = x; }
            s.push({ y, lo, hi, span: hi < 0 ? 0 : hi - lo + 1 });
        }
        return s;
    };

    // 1) 阶梯梯形：每 10 行一档、跨度 20,40,...,240；12 段（每段 10 行）均值必须是 20,40,...,240 ÷ 高 120
    {
        const img = makeImage(300, 120, (x, y) => {
            const b = Math.floor(y / 10);
            const w = 20 + 20 * b, cx = 150;
            return (x >= cx - w / 2 && x < cx + w / 2) ? [220, 30, 30, 255] : null;
        });
        const spans = spansOf(img);
        const { profile } = bandProfileFromSpans(spans, 0, 119, 12);
        const truth = Array.from({ length: 12 }, (_, b) => +((20 + 20 * b) / 120).toFixed(4));
        const err = Math.max(...profile.map((v, i) => Math.abs(v - truth[i])));
        t('bands_from_step_trapezoid', err < 1e-9, `最大误差 ${err.toExponential(1)}（真值 ${truth.slice(0, 3).join(',')}…）`);
    }

    // 2) 同高归一化：同一形状放大 2×（画布/宽度都 ×2）⇒ 12 段剖面逐值相同
    {
        const mk = (k) => makeImage(300 * k, 120 * k, (x, y) => {
            const b = Math.floor(y / (10 * k));
            const w = (20 + 20 * b) * k, cx = 150 * k;
            return (x >= cx - w / 2 && x < cx + w / 2) ? [220, 30, 30, 255] : null;
        });
        const p1 = bandProfileFromSpans(spansOf(mk(1)), 0, 119, 12).profile;
        const p2 = bandProfileFromSpans(spansOf(mk(2)), 0, 239, 12).profile;
        const err = Math.max(...p1.map((v, i) => Math.abs(v - p2[i])));
        t('same_height_normalization', err < 1e-9, `1× vs 2× 最大误差 ${err.toExponential(1)}`);
    }

    // 3) 单行最宽 + 最宽处：已知第 30 行宽 80、其余 20，高 100 ⇒ 0.80 @ 0.30
    {
        const img = makeImage(200, 100, (x, y) => {
            const w = y === 30 ? 80 : 20, cx = 100;
            return (x >= cx - w / 2 && x < cx + w / 2) ? [220, 30, 30, 255] : null;
        });
        const mx = maxRowOf(spansOf(img), 0, 99);
        t('max_row_and_widest_at', Math.abs(mx.overH - 0.8) < 1e-9 && Math.abs(mx.at - 0.3) < 1e-9,
            `最宽 ${mx.overH}@${mx.at}（真值 0.8@0.3）`);
    }

    // 4) 冠部（盘心以上，排除日轮盘面）：白焰树 顶 y=10 底 y=49、最宽 60；盘心行 y=75、盘面圆盘 r=20
    {
        const img = makeImage(200, 100, (x, y) => {
            if (y >= 10 && y <= 49) {
                const w = y <= 29 ? 60 : 20;
                return (x >= 100 - w / 2 && x < 100 + w / 2) ? [250, 250, 250, 255] : null;
            }
            if (Math.hypot(x - 100, y - 75) <= 20) return [240, 170, 60, 255];   // 金盘：不许算进"冠部白焰"
            return null;
        });
        const spans = spansOf(img);
        const sunRow = 75, SUN_R_PX = 20;
        const modelY = (py) => +(100 - py).toFixed(2);
        let topRow = -1, botRow = -1, flamePx = 0, whitePx = 0, fTopAll = -1, fBotAll = -1;
        for (let y = 0; y < 100; y++) for (let x = 0; x < 200; x++) {
            const p = getPixel(img, x, y);
            if (p[3] <= 24) continue;
            if (Math.hypot(x - 100, y - 75) <= SUN_R_PX + 0.2) continue;
            if (isFlame(p[0], p[1], p[2])) {
                flamePx++; if (isWhite(p[0], p[1], p[2])) whitePx++;
                if (fTopAll < 0) fTopAll = y; fBotAll = y;
                if (y <= sunRow) { if (topRow < 0) topRow = y; botRow = y; }
            }
        }
        let w = 0;
        for (let y = topRow; y <= botRow; y++) w = Math.max(w, spans[y].span);
        const ok = topRow === 10 && botRow === 49 && w === 60 && whitePx === flamePx && flamePx > 0 && fTopAll === 10 && fBotAll === 49;
        t('crown_above_disc', ok, `flame top=${topRow} bottom=${botRow} width=${w} whitePx=${whitePx}/${flamePx}（真值 10/49/60）`);
    }

    // 5) 空图必须报空，不许拿 0 冒充量到
    {
        const img = makeImage(50, 50, () => null);
        const { profile } = bandProfileFromSpans(spansOf(img), 0, 49, 12);
        t('empty_image_is_zero', profile.every((v) => v === 0), `空图剖面 ${profile.join(',')}`);
    }
    return out;
}

/* ------------------------------------------------------------------ 判读板 */

function board(ref, ours, fresh, verdict) {
    const W = 980, H = 460;
    const c = new Canvas(W, H, [18, 18, 22, 255]);
    // 左：我方合成图（缩放到高 300）
    const scale = 300 / ours.canvas.height;
    const ow = Math.round(ours.canvas.width * scale);
    for (let y = 0; y < 300; y++) for (let x = 0; x < ow; x++) {
        const p = getPixel(ours.canvas, Math.min(ours.canvas.width - 1, Math.floor(x / scale)), Math.min(ours.canvas.height - 1, Math.floor(y / scale)));
        if (p[3] > 24) setPixel(c.img, 12 + x, 20 + y, p);
    }
    drawText(c.img, 'OURS (alpha envelope, y0..42.6)', 12, 8, [230, 230, 230, 255], 1);
    // 右：12 段柱状（蓝=参考 audited / 红=我方）
    const bx = 200, by = 40, bw = (W - bx - 30) / BANDS, bh = 340;
    const maxV = Math.max(0.42, ...ref.profile, ...ours.profile) * 1.05;
    drawText(c.img, '12-band envelope width / height  (blue=ref audited, red=ours)', bx, 8, [230, 230, 230, 255], 1);
    for (let b = 0; b < BANDS; b++) {
        const x0 = Math.round(bx + b * bw) + 2;
        const wBar = Math.round(bw) - 6;
        const hr = Math.round((ref.profile[b] / maxV) * bh);
        const ho = Math.round((ours.profile[b] / maxV) * bh);
        for (let y = 0; y < hr; y++) for (let x = 0; x < wBar; x++) setPixel(c.img, x0 + x, by + bh - y, [70, 120, 235, 255]);
        for (let y = 0; y < ho; y++) for (let x = 0; x < wBar; x++) setPixel(c.img, x0 + x + Math.floor(wBar / 2), by + bh - y, [235, 70, 70, 255]);
        drawText(c.img, String(b), x0 + Math.floor(wBar / 3), by + bh + 6, [200, 200, 200, 255], 1);
    }
    const lines = [
        `ref(audited) max ${ref.maxWidthOverH} @${ref.widestAt} | ours max ${ours.maxWidthOverH} @${ours.widestAt} | d=${(ours.maxWidthOverH - ref.maxWidthOverH).toFixed(4)}`,
        `crown band ${ref.crownBandIndex} : ref ${ref.crownBandWidthOverH} vs ours ${ours.crownBandWidthOverH} (d=${(ours.crownBandWidthOverH - ref.crownBandWidthOverH).toFixed(4)})`,
        `crown(H/W, above disc): ours env ${ours.crown.envelope.heightOverH}/${ours.crown.envelope.widthOverH}  flame ${ours.crown.flame.heightOverH}/${ours.crown.flame.widthOverH}`,
        `refFresh(重算) max ${fresh && !fresh.empty ? fresh.maxWidthOverH : '-'} credit ${fresh && fresh.credit ? fresh.credit.verdict : '-'} | verdict ${verdict.status}`,
    ];
    lines.forEach((s, i) => drawText(c.img, s, bx, by + bh + 24 + i * 16, i === 3 && verdict.status === 'FAIL' ? [255, 120, 120, 255] : [210, 210, 210, 255], 1));
    return c.img;
}

/* ------------------------------------------------------------------ 主流程 */

function main() {
    if (process.argv.includes('--selftest')) {
        const res = selfTests();
        for (const r of res) console.log(`${r.ok ? 'PASS' : 'FAIL'}  ${r.name} — ${r.detail}`);
        const bad = res.filter((r) => !r.ok);
        console.log(`envelope-profile selftest: ${res.length - bad.length}/${res.length} PASS`);
        process.exit(bad.length ? 1 : 0);
    }

    const ref = refAudited();
    const fresh = refFresh();
    const ours = buildOurs();

    const diff = ref.profile.map((v, i) => +(ours.profile[i] - v).toFixed(4));
    const rms = Math.sqrt(diff.reduce((n, d) => n + d * d, 0) / diff.length);
    const bandMax = Math.max(...diff.map(Math.abs));
    const top4 = diff.slice(0, RED.crownBands);
    const crownRms = Math.sqrt(top4.reduce((n, d) => n + d * d, 0) / top4.length);
    const dMax = +(ours.maxWidthOverH - ref.maxWidthOverH).toFixed(4);
    const dCrown = +(ours.crownBandWidthOverH - ref.crownBandWidthOverH).toFixed(4);

    const checks = [
        { id: 'max_width_over_h', ok: Math.abs(dMax) <= RED.maxWidthAbs, got: ours.maxWidthOverH, ref: ref.maxWidthOverH, red: `|Δ| ≤ ${RED.maxWidthAbs}`, detail: `单行最宽/高 ${ours.maxWidthOverH} vs 参考 ${ref.maxWidthOverH}（Δ=${dMax}）` },
        { id: 'crown_band_width', ok: Math.abs(dCrown) <= RED.crownBandAbs, got: ours.crownBandWidthOverH, ref: ref.crownBandWidthOverH, red: `|Δ| ≤ ${RED.crownBandAbs}`, detail: `冠部带（顶部 ${RED.crownBands} 段最宽，band ${ref.crownBandIndex}）${ours.crownBandWidthOverH} vs 参考 ${ref.crownBandWidthOverH}（Δ=${dCrown}）` },
        { id: 'profile_rms', ok: rms <= RED.profileRms && bandMax <= RED.profileBandMax, got: +rms.toFixed(4), ref: null, red: `RMS ≤ ${RED.profileRms} 且 单段 ≤ ${RED.profileBandMax}`, detail: `12 段剖面（老红线，不回退）：RMS ${rms.toFixed(3)} / 单段最大 ${bandMax.toFixed(3)}` },
        { id: 'crown_rms_top4', ok: crownRms <= RED.crownRmsTop4, got: +crownRms.toFixed(4), ref: null, red: `RMS ≤ ${RED.crownRmsTop4}`, detail: `冠部 ${RED.crownBands} 段 RMS ${crownRms.toFixed(3)}（Δ=[${top4.join(', ')}]）` },
    ];
    const failed = checks.filter((c) => !c.ok).map((c) => c.id);
    const status = failed.length ? 'FAIL' : 'PASS';

    const out = {
        generated: new Date().toISOString(),
        schema: 'v58-envelope-profile/1',
       口径: {
            envelope: '我方 = 合成图 alpha>24（烘焙 7 层 + 程序化焰 + 日轮，实机顺序）；参考 = audited ref-weapon-profile（mask=edges，白焰丝墨描边算进宽度）',
            normalization: `同高归一化：每段平均跨度 ÷ 该段自身高度（我方窗口 = 模型 y ${HANDTIP_BOTTOM}..${HANDTIP_TOP}）`,
            crown: '冠 = 日轮盘心（SUN_CY）以上；参考侧冠部带 = audited 剖面顶部 4 段里最宽的一段',
        },
        ref,
        refFresh: fresh,
        refFreshComparable: fresh && !fresh.empty ? {
            maxDeltaBand: +Math.max(...fresh.profile.map((v, i) => Math.abs(v - ref.profile[i]))).toFixed(4),
            maxWidthDelta: +(fresh.maxWidthOverH - ref.maxWidthOverH).toFixed(4),
        } : null,
        ours: { ...ours, canvas: undefined },
        diff,
        verdict: {
            status, failed, checks,
            legacyCrossCheck: {
                '0.368': { meaning: 'audited 单行最宽/高', ref, ours: ours.maxWidthOverH, note: '工具同量重算我方 = ' + ours.maxWidthOverH },
                '0.27': { meaning: 'audited 冠部带均宽/高（band ' + ref.crownBandIndex + '）', ref: ref.crownBandWidthOverH, ours: ours.crownBandWidthOverH, note: '我方按"整把含根部"归一化时曾读到 0.21 量级；本工具统一用 手→顶尖 口径' },
                '0.21': { meaning: 'audited band7 均宽/高', ref: 0.2113, ours: ours.profile[7], note: '我方 band7 = ' + ours.profile[7] },
            },
        },
    };
    out.verdict.checks = checks;

    const jsonPath = path.join(ROOT, args.out || 'build/art/envelope-profile.json');
    fs.mkdirSync(path.dirname(jsonPath), { recursive: true });
    fs.writeFileSync(jsonPath, JSON.stringify(out, null, 2));
    savePNG(path.join(ROOT, args.png || 'build/art/envelope-profile.png'), board(ref, ours, fresh, out.verdict));
    savePNG(path.join(ROOT, 'build/art/envelope-ours.png'), ours.canvas);

    if (process.argv.includes('--json')) { console.log(JSON.stringify(out, null, 2)); return; }
    console.log(`参考(audited) ${ref.profile.map((v) => v.toFixed(3)).join(' ')}  max ${ref.maxWidthOverH}@${ref.widestAt}`);
    console.log(`我方(合成图)  ${ours.profile.map((v) => v.toFixed(3)).join(' ')}  max ${ours.maxWidthOverH}@${ours.widestAt}`);
    console.log(`逐段 Δ       ${diff.map((v) => (v >= 0 ? '+' : '') + v.toFixed(3)).join(' ')}`);
    console.log(`参考(重算)   ${fresh.empty ? '空' : fresh.profile.map((v) => v.toFixed(3)).join(' ')}  max ${fresh.maxWidthOverH}  可信度 ${fresh.credit ? fresh.credit.verdict : '-'}（贴边率 ${fresh.credit ? fresh.credit.borderTouch : '-'}）`);
    console.log(`冠部：参考 band${ref.crownBandIndex} ${ref.crownBandWidthOverH}  vs  我方 ${ours.crownBandWidthOverH}（Δ=${dCrown}）`);
    console.log(`我方冠部实测：包络 高/H ${ours.crown.envelope.heightOverH} 宽/H ${ours.crown.envelope.widthOverH}；白焰 高/H ${ours.crown.flame.heightOverH} 宽/H ${ours.crown.flame.widthOverH} 白焰占比 ${ours.crown.flame.whiteShare}`);
    for (const c of checks) console.log(`${c.ok ? 'PASS' : 'FAIL'}  ${c.id} — ${c.detail}（红线 ${c.red}）`);
    console.log(`status: ${status}${failed.length ? '  failed=' + failed.join(',') : ''}`);
}

if (require.main === module) main();
module.exports = { hotRule, isFlame, isWhite, bandProfileFromSpans, maxRowOf, refAudited, refFresh, buildOurs, selfTests, RED };

'use strict';
/**
 * ★ v66 新判据：**轮廓曲率 / 直段占比 / 台阶数** —— 把用户口径
 * 「又变成一条一条的了 …… 我需要的是一个 3d 的 立体的 不规则的模型」变成可复算的数。
 *
 * **先立判据再动几何**（本项目纪律）：本工具在 v66 动"有机曲面"之前先跑出**基线**，
 * 改完再跑同一口径对照 —— 否则又是"看着好像更圆了"。
 *
 * 量什么（只看躯干**本体**的左右边界，不看火冠/枝/焰）：
 *   ① `straightRunShare` —— 近竖直边界（|dx/dy| ≤ 0.20 像素/像素）连续 ≥ 5 行的行数占比。
 *      盒子堆叠的每一段侧棱都是**完美竖直**的 ⇒ 该值高；连续曲面 ⇒ 低。
 *   ② `stepCount` —— 每 100 行里 |Δ(dx/dy)| ≥ 0.55 的"折角"数（段与段之间的台阶跳变）。
 *   ③ `slopeP50` —— |dx/dy| 的中位数（曲面的中位斜率大于直棱柱的 0）。
 *   ④ `verticalRunP90` —— 竖直连续段长度的 90 分位（盒子 = 段高；曲面 = 短）。
 *
 * **锚**（红线的来源）：同一口径量参考 `crop-07-molten-column.png` 的柱体本体 —— 漫画自己的轮廓
 * 是"手绘的有机形"，它就是"什么算不一条一条"的参考真值。
 * 红线（相对锚，绝对值写死在下面，改口径要先换锚）：
 *   `straightRunShare ≤ 参考 + 0.15`、`stepCount ≤ 参考 × 3 + 2`、`slopeP50 ≥ 参考 × 0.5`。
 *
 * 用法：
 *   node tools/art/silhouette-curvature.cjs                 # 参考 + 离线躯干（core[+shell]）
 *   node tools/art/silhouette-curvature.cjs live=1          # 再加实机 art-19/art-22 红质掩膜（诊断）
 *   node tools/art/silhouette-curvature.cjs img=<png> pred=blade|alpha
 * 输出：build/art/v66-silhouette-curvature.json（+ build/art/v66-body-only.png 离线躯干图）
 */
const fs = require('fs');
const path = require('path');
const L = require('./criteria-lib.cjs');
const { renderLayers, loadRenderSet } = require('../render-model.cjs');
const { savePNG } = require('../png.cjs');

const ROOT = path.resolve(__dirname, '../..');
const args = Object.fromEntries(process.argv.slice(2).map((a) => {
    const i = a.indexOf('=');
    return i < 0 ? [a, true] : [a.slice(0, i), a.slice(i + 1)];
}));
const OUT = path.resolve(ROOT, args.out || 'build/art/v66-silhouette-curvature.json');

/** 判据常量（口径写死在这里，改之前先改注释与 docs）。 */
const TOL = {
    /**
     * ★ 裁决用的两条（其余只报数）：
     *   ① `straightRunShare ≤ 参考 + 0.15` —— 判别力实测：参考 0.489 vs v65 盒子 0.911（红基线）。
     *   ② `verticalRunP90 ≤ 参考 × 1.5`（35 → 52 行）—— 防止"只加噪点不改形状"：竖直长直段不许变长。
     * 为什么 stepCount / slopeP50 / curvatureP50 不作裁决：同一口径量参考时它们的值被**手绘墨线/高光**
     * 的锯齿掩膜主导（参考 stepCount 36.2/100 行 = 每 3 行一次跳变，比盒子还高）⇒ 当锚会得出荒谬红线
     * （曾算出 `stepCount ≤ 110`）。它们保留为诊断列。
     */
    straightRunShare: 0.15,
    verticalRunFactor: 1.5,
};
const VERT_SLOPE = 0.20;         // |dx/dy| ≤ 0.20 视为"竖直"
const RUN_MIN = 5;               // 连续 ≥5 行才算"一条直段"
const CORNER_JUMP = 0.55;        // |Δslope| ≥ 0.55 记为折角
const BODY_TOP = 0.20, BODY_BOT = 0.85;   // 只量本体段（去掉顶端火冠/日轮与最底部根须）—— 归一化高度区间

/** 逐行左右边界 → 边界曲率统计。spans: [{y, lo, hi}]（已按 y 升序）。 */
function boundaryStats(spans) {
    const rows = spans.filter((s) => s.hi >= s.lo);
    if (rows.length < 24) return null;
    const h = rows.length;
    const i0 = Math.floor(h * BODY_TOP), i1 = Math.min(h - 1, Math.floor(h * BODY_BOT));
    const left = [], right = [];
    for (let i = i0; i <= i1; i++) {
        left.push(rows[i].lo);
        right.push(rows[i].hi);
    }
    const stat = (xs) => {
        const slopes = [];
        for (let i = 1; i < xs.length; i++) slopes.push(xs[i] - xs[i - 1]);   // 行步长恒为 1 ⇒ dx/dy
        // ① 竖直连续段
        let inRun = false, run = 0, runRows = 0, runs = [];
        for (const s of slopes) {
            if (Math.abs(s) <= VERT_SLOPE) {
                inRun = true; run++;
            } else if (inRun) {
                if (run >= RUN_MIN) { runRows += run; runs.push(run); }
                inRun = false; run = 0;
            }
        }
        if (inRun && run >= RUN_MIN) { runRows += run; runs.push(run); }
        // ② 折角
        let corners = 0;
        for (let i = 1; i < slopes.length; i++) if (Math.abs(slopes[i] - slopes[i - 1]) >= CORNER_JUMP) corners++;
        const abs = slopes.map(Math.abs).sort((a, b) => a - b);
        const p = (q) => (abs.length ? abs[Math.min(abs.length - 1, Math.floor(abs.length * q))] : 0);
        const rs = runs.slice().sort((a, b) => a - b);
        // ④ 局部曲率（二阶差分）：盒子在段内恒 0（只有段界跳一次），手绘/有机曲面**处处有小曲率**。
        //    这是与"直段占比"互补的一条：直段占比量"竖直不竖直"，曲率量"平不平"。
        const curv = [];
        for (let i = 1; i < slopes.length; i++) curv.push(Math.abs(slopes[i] - slopes[i - 1]));
        curv.sort((a, b) => a - b);
        const cq = (q) => (curv.length ? curv[Math.min(curv.length - 1, Math.floor(curv.length * q))] : 0);
        return {
            rows: slopes.length, straightRunRows: runRows,
            straightRunShare: +(runRows / Math.max(1, slopes.length)).toFixed(4),
            stepCount: +((corners / Math.max(1, slopes.length)) * 100).toFixed(2),
            slopeP50: +p(0.5).toFixed(3), slopeP90: +p(0.9).toFixed(3),
            curvatureP50: +cq(0.5).toFixed(3), curvatureP90: +cq(0.9).toFixed(3),
            verticalRunP90: rs.length ? rs[Math.min(rs.length - 1, Math.floor(rs.length * 0.9))] : 0,
        };
    };
    const l = stat(left), r = stat(right);
    const merge = (k) => +(((l[k] + r[k]) / 2)).toFixed(4);
    return {
        rows: l.rows,
        left: l, right: r,
        straightRunShare: merge('straightRunShare'),
        stepCount: +(((l.stepCount + r.stepCount) / 2)).toFixed(2),
        slopeP50: merge('slopeP50'),
        slopeP90: merge('slopeP90'),
        curvatureP50: merge('curvatureP50'),
        curvatureP90: merge('curvatureP90'),
        verticalRunP90: Math.round((l.verticalRunP90 + r.verticalRunP90) / 2),
    };
}

/** 参考 crop-07：柱体窗口（y ≥ 40%）的亮赤本体（与 align-ref / color-probe 同口径）。 */
function refStats() {
    const img = L.loadRef('crop-07-molten-column.png');
    const y0 = Math.floor(img.height * 0.40);
    const base = L.maskOf(img, (r, g, b) => L.isBladeMaterial(r, g, b));
    for (let y = 0; y < y0; y++) for (let x = 0; x < img.width; x++) base.m[y * img.width + x] = 0;
    const comp = L.largestComponent(base);
    const spans = L.rowSpans(comp);
    return { file: 'reference/derived/crop-07-molten-column.png', window: [y0, img.height - 1], stats: boundaryStats(spans) };
}

/** 离线躯干图：只画 core（+ 有 shell 层就一起），alpha 掩膜边界。 */
function ourStats() {
    const set = loadRenderSet(path.join(ROOT, 'tools/art/render-set.json'));
    const names = ['shell', 'core'];
    const layers = set.layers.filter((l) => names.includes(l.name));
    const view = { label: 'BODY', yaw: 0, pitch: 0, width: 460, height: 900, scale: 16, pivot: [0, 17, 0], background: [0, 0, 0, 0] };
    const { canvas } = renderLayers(layers, view, set.assetRoot);
    savePNG(path.join(ROOT, 'build/art/v66-body-only.png'), canvas.img);
    const mask = L.maskOf(canvas.img, () => true);
    const comp = L.largestComponent(mask);
    const spans = L.rowSpans(comp);
    return { layers: layers.map((l) => l.name), view: { scale: view.scale }, stats: boundaryStats(spans) };
}

/** 实机（诊断）：红质掩膜，取最大连通域（本体）+ 只量它自己的边界。 */
function liveStats(file) {
    const p = path.join(ROOT, file);
    if (!fs.existsSync(p)) return null;
    const img = require('../png.cjs').decodePNG(p);
    const hud = Math.max(1, img.height - 50);
    const base = L.maskOf(img, (r, g, b) => L.isBladeMaterial(r, g, b));
    for (let y = hud; y < img.height; y++) for (let x = 0; x < img.width; x++) base.m[y * img.width + x] = 0;
    const comp = L.largestComponent(base);
    const spans = L.rowSpans(comp);
    return { file, stats: boundaryStats(spans), px: comp.n };
}

function main() {
    const ref = refStats();
    const our = args.img ? null : ourStats();
    const rep = {
        generated: new Date().toISOString(),
        rule: {
            vertSlope: VERT_SLOPE, runMin: RUN_MIN, cornerJump: CORNER_JUMP,
            bodyWindow: [BODY_TOP, BODY_BOT], tol: TOL,
            note: '直段占比/折角数/中位斜率：参考锚 = crop-07 柱体本体（漫画手绘轮廓）',
        },
        reference: ref ? { file: ref.file, stats: ref.stats } : null,
        ours: our ? { layers: our.layers, file: 'build/art/v66-body-only.png', stats: our.stats } : null,
        live: null,
        verdict: null,
    };
    if (args.live) {
        rep.live = ['run/screenshots/art-19-blade-macro.png', 'run/screenshots/art-22-trunk-mid.png',
                    'run/screenshots/art-24-blade-side-macro.png']
            .map((f) => liveStats(f)).filter(Boolean);
    }
    if (ref && our) {
        const r = ref.stats, o = our.stats;
        const redLine = {
            straightRunShare: +(r.straightRunShare + TOL.straightRunShare).toFixed(4),
            verticalRunP90: Math.round(r.verticalRunP90 * TOL.verticalRunFactor),
        };
        const ok = o.straightRunShare <= redLine.straightRunShare
            && o.verticalRunP90 <= redLine.verticalRunP90;
        rep.verdict = { ok, redLine, detail: {
            straightRunShare: `${o.straightRunShare} ≤ ${redLine.straightRunShare}`,
            verticalRunP90: `${o.verticalRunP90} ≤ ${redLine.verticalRunP90}`,
            _diag: `折角/100行 我方 ${o.stepCount} vs 参考 ${r.stepCount}；曲率中位 我方 ${o.curvatureP50} vs 参考 ${r.curvatureP50}`,
        } };
    }
    fs.mkdirSync(path.dirname(OUT), { recursive: true });
    fs.writeFileSync(OUT, JSON.stringify(rep, null, 2));

    console.log('口径：竖直段阈值 |dx/dy| ≤ %s、连续 ≥%d 行；折角 |Δslope| ≥ %s；本体窗口 %s~%s',
        VERT_SLOPE, RUN_MIN, CORNER_JUMP, BODY_TOP, BODY_BOT);
    const line = (tag, s) => console.log(`${tag.padEnd(22)} 直段占比 ${String(s.straightRunShare).padStart(7)}  折角/100行 ${String(s.stepCount).padStart(6)}  斜率中位 ${String(s.slopeP50).padStart(6)}  曲率中位 ${String(s.curvatureP50).padStart(6)}  曲率p90 ${String(s.curvatureP90).padStart(6)}  竖直段p90 ${String(s.verticalRunP90).padStart(4)} 行(样本 ${s.rows})`);
    if (rep.reference) line('参考 crop-07 柱体', rep.reference.stats);
    if (rep.ours) line('我方 离线躯干(' + rep.ours.layers.join('+') + ')', rep.ours.stats);
    for (const l of rep.live || []) line('实机 ' + path.basename(l.file), l.stats);
    if (rep.verdict) {
        console.log('\n红线：' + JSON.stringify(rep.verdict.redLine));
        console.log(`判定：${rep.verdict.ok ? 'PASS' : 'FAIL'}  ${JSON.stringify(rep.verdict.detail)}`);
    }
    console.log(`\n输出：${path.relative(ROOT, OUT)}`);
    process.exit(rep.verdict && !rep.verdict.ok ? 1 : 0);
}

if (require.main === module) main();
module.exports = { boundaryStats };

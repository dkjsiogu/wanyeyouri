'use strict';
/**
 * 判据②（★ v58 重定）：从「刃面被遮挡多少」改成「**枝干/墨脉撑起多少体量** + 遮挡只作副口径」。
 *
 * 为什么重定（用户 2026-09-25 定）：旧口径量的是"最近实体层是 ink/trunk 的刃面像素占比"——
 * 那是**挡住刀面多少**。v58 把墨枝加粗 2.2×、改成四段弯脉（«刺→脉»）之后这个量必然上升
 * （实测最坏视角 0.1466 → 0.2255），但它解释不了"体量"：**墨脉其实一点也没把包络撑宽**
 * （本工具实测：ink 层对包络的贡献 = 0.00 模型单位，四个视角都是），真正撑起体量的是
 * trunk 层的枝（front 1.14 / quarter 1.64 / side 4.29 / art07-135 2.21 单位）。
 *
 * 新裁决（三段）：
 *   ① **主判据 `branch_envelope_gain`**：trunk（枝干）对**包络**的贡献 —— 同一视角下
 *      「全层包络跨度 − 去掉 trunk 的包络跨度」的最大值（模型单位）。红线（v58 初版，按实测留余量，
 *      先量后定）：front ≥ 0.80 / quarter ≥ 1.00 / side ≥ 3.00。
 *      side 那条直接盯 v51 的遗留项"侧视枝量薄"—— 侧视必须真的鼓出来，而不是一条线。
 *   ② **副判据 `cover`**（旧量，降级）：最近实体层是 ink/trunk 的刃面像素占比，
 *      只作"别糊满刀面"的上限（v58 放宽到 ≤0.30，因为加粗是有意为之；参考 crop-07 暗占比仅作报告）。
 *   ③ **诊断 `ink_edge_share`**：墨脉覆盖像素里落在"刃面外侧 35% 带"的比例（只报数，不判红绿）——
 *      参考 crop-07 是"亮赤底 + 贴边细黑脉"，中轴该留亮。
 *
 * 口径（保留 v54 的机制）：刃面 = core 层投影 ∩ 日轮下沿以下（y∈[8, SUN_CY−SUN_R]）；
 * "最近实体层"用**逐层单渲的 z-buffer** 判定（只有带深度才分得清"挡在前面"与"只是几何重叠"）；
 * 加性层（goldflame/flame/vein）不写深度、不参与。静态 sun 层实机是死代码，剔除。
 *
 * 用法：node tools/art/face-cover.cjs [margin=0.06]
 * 输出：build/art/v54-face-cover.json + 判读板 build/art/v54-face-cover.png
 */
const fs = require('fs');
const path = require('path');
const { loadRenderSet, renderLayers, Canvas, drawText } = require('../render-model.cjs');
const { decodePNG, getPixel, setPixel, savePNG } = require('../png.cjs');

const ROOT = path.resolve(__dirname, '../..');
const args = Object.fromEntries(process.argv.slice(2).map((a) => {
    const i = a.indexOf('=');
    return i < 0 ? [a, true] : [a.slice(0, i), a.slice(i + 1)];
}));
const MARGIN = args.margin ? +args.margin : 0.06;
const W = 420, H = 420, SCALE = 14, PIVOT_Y = 20;
const COVER_CAP = 0.30;          // ★ v58 副口径上限（旧红线 0.1719 已作废：那是"挡住刀面"的口径）
const EDGE_BAND = 0.35;          // 贴边判定：行内到最近刃缘的距离 < 35% 半宽
// ★ v58 主判据红线（模型单位；按 v58 实测 front 1.14 / quarter 1.64 / side 4.29 留余量）
const GAIN_MIN = { 'front-0': 0.80, 'quarter-45': 1.00, 'side-90': 3.00, 'art07-135': 1.20 };

// ---- 从 BladeFlameEffect.java 读日轮常量（与实机同源）----
const JAVA = fs.readFileSync(path.join(ROOT, 'src/main/java/com/wanyeyouri/client/BladeFlameEffect.java'), 'utf8');
const konst = (n) => {
    const m = JAVA.match(new RegExp(`public\\s+static\\s+final\\s+float\\s+${n}\\s*=\\s*([0-9.]+)F`));
    if (!m) throw new Error('找不到常量 ' + n);
    return +m[1];
};
const SUN_CY = konst('SUN_CY'), SUN_R = konst('SUN_R');
const SUN_LO = SUN_CY - SUN_R;           // 日轮下沿：刃面从这里往下算
const FACE_LO = 8.0;                     // 下界：烧焦根部项圈/断口环（y<8）按参考本来就该是暗的，不计入

const OPAQUE = ['trunk', 'core', 'ink']; // 写深度的实体层（其余是加性/半透明光）
const ADDITIVE = ['goldflame', 'flame', 'vein'];

const set = loadRenderSet(path.join(ROOT, 'tools/art/render-set.json'));
const VIEWS = [
    { name: 'front-0', yaw: 0, pitch: 0 },
    { name: 'quarter-45', yaw: 45, pitch: -6 },
    { name: 'side-90', yaw: 90, pitch: -6 },
    { name: 'art07-135', yaw: 135, pitch: -6 },
];

/** 单层单独渲染：返回 {mask, zbuf}。 */
function layerDepth(layer, view) {
    const { canvas } = renderLayers([layer], view, set.assetRoot);
    const mask = new Uint8Array(W * H);
    for (let i = 0; i < W * H; i++) {
        const a = canvas.img.data[i * 4 + 3];
        if (a > (layer.alpha === 'additive' ? 0 : 127)) mask[i] = 1;
    }
    return { mask, zbuf: canvas.zbuf };
}

/** 一组图层在该视角下的逐行包络跨度（alpha>24，与 envelope-profile 同阈值）。 */
function envelopeSpans(layers, view) {
    const { canvas } = renderLayers(layers, view, set.assetRoot);
    const spans = [];
    for (let y = 0; y < H; y++) {
        let lo = -1, hi = -1;
        for (let x = 0; x < W; x++) if (getPixel(canvas.img, x, y)[3] > 24) { if (lo < 0) lo = x; hi = x; }
        spans.push(hi < 0 ? 0 : hi - lo + 1);
    }
    return spans;
}

/**
 * ★ v58 主判据：trunk / ink 各自把包络撑宽了多少（模型单位）+ 发生在哪个模型 y。
 *
 * <p>★ v61 口径修正（不是放宽阈值）：对照基线从"全部图层"改成**实体刃身**（core+ink）。
 * 原因：v61 新增的「冠部静态描摹层」是一张**平面贴图层**（10.5 单位宽的参考原图），它在 y 22..32
 * 直接把全层包络撑满 ⇒ "去掉 trunk 后包络少多少"在那些行必然变成 0，判据量到的就不再是
 * "枝干撑体量"而是"有没有别的层盖在同一处"。改后的量是**枝干相对实体刃身撑宽多少**——
 * 与判据本意（v58：枝干/墨脉撑起多少体量）一致，红线阈值一个字没动。</p>
 */
function envelopeGain(view) {
    const core = set.layers.filter((l) => l.name === 'core');
    const withTrunk = set.layers.filter((l) => ['trunk', 'core'].includes(l.name));
    const withInk = set.layers.filter((l) => ['ink', 'core'].includes(l.name));
    const all = envelopeSpans(withTrunk, view);
    const noTrunk = envelopeSpans(core, view);
    const noInk = envelopeSpans(core, view);
    const inkAll = envelopeSpans(withInk, view);
    let trunkPx = 0, inkPx = 0, trunkAt = 0;
    for (let y = 0; y < H; y++) {
        if (!all[y]) continue;
        const dt = all[y] - noTrunk[y], di = inkAll[y] - noInk[y];
        if (dt > trunkPx) { trunkPx = dt; trunkAt = PIVOT_Y + (H / 2 - (y + 0.5)) / SCALE; }
        if (di > inkPx) inkPx = di;
    }
    return {
        trunkGainUnits: +(trunkPx / SCALE).toFixed(3),
        inkGainUnits: +(inkPx / SCALE).toFixed(3),
        trunkGainAtModelY: +trunkAt.toFixed(2),
        gainMin: GAIN_MIN[view.name] !== undefined ? GAIN_MIN[view.name] : null,
    };
}

const perView = {};
let worst = null;
for (const v of VIEWS) {
    const view = { label: 'FACE', yaw: v.yaw, pitch: v.pitch, width: W, height: H, scale: SCALE, pivot: [0, PIVOT_Y, 0], background: [0, 0, 0, 0] };
    const depth = new Map();
    for (const name of OPAQUE) {
        depth.set(name, layerDepth(set.layers.find((l) => l.name === name), view));
    }
    // core 层逐行跨度（判"贴边"用）
    const coreSpan = new Array(H).fill(null);
    for (let y = 0; y < H; y++) {
        let lo = -1, hi = -1;
        for (let x = 0; x < W; x++) if (depth.get('core').mask[y * W + x]) { if (lo < 0) lo = x; hi = x; }
        if (lo >= 0) coreSpan[y] = { lo, hi };
    }
    let facePx = 0, inkPx = 0, trunkPx = 0, inkEdge = 0, trunkEdge = 0;
    const board = new Canvas(W, H, [10, 10, 14, 255]);
    for (let y = 0; y < H; y++) {
        const cs = coreSpan[y];
        for (let x = 0; x < W; x++) {
            const i = y * W + x;
            const my = PIVOT_Y + (H / 2 - (y + 0.5)) / SCALE;
            if (!depth.get('core').mask[i] || my > SUN_LO || my < FACE_LO) continue;
            facePx++;
            let near = null, nd = -Infinity;
            for (const name of OPAQUE) {
                const d = depth.get(name);
                if (d.mask[i] && d.zbuf[i] > nd) { nd = d.zbuf[i]; near = name; }
            }
            const half = cs ? (cs.hi - cs.lo) / 2 : 0;
            const edge = cs && half > 0 ? Math.min(x - cs.lo, cs.hi - x) / half < EDGE_BAND : false;
            if (near === 'ink') { inkPx++; if (edge) inkEdge++; setPixel(board.img, x, y, [255, 60, 60, 255]); }
            else if (near === 'trunk') { trunkPx++; if (edge) trunkEdge++; setPixel(board.img, x, y, [255, 150, 40, 255]); }
            else setPixel(board.img, x, y, [70, 170, 90, 255]);
        }
    }
    const cover = facePx ? (inkPx + trunkPx) / facePx : 1;
    perView[v.name] = {
        facePx, inkPx, trunkPx, cover: +cover.toFixed(4),
        inkEdgeShare: inkPx ? +(inkEdge / inkPx).toFixed(4) : null,
        trunkEdgeShare: trunkPx ? +(trunkEdge / trunkPx).toFixed(4) : null,
        ...envelopeGain(view),
    };
    if (!worst || cover > worst.cover) worst = { name: v.name, cover, board, facePx, inkPx, trunkPx };
}

/** 参考侧报告值：crop-07 纸白排除掩膜里的暗像素占比（v58 起只作量级参考，不再是红线）。 */
function refDarkPct() {
    const img = decodePNG(path.join(ROOT, 'reference/derived/crop-07-molten-column.png'));
    let n = 0, dark = 0;
    for (let y = 0; y < img.height; y++) for (let x = 0; x < img.width; x++) {
        const i = (y * img.width + x) * 4;
        const r = img.data[i], g = img.data[i + 1], b = img.data[i + 2];
        const mx = Math.max(r, g, b), mn = Math.min(r, g, b);
        const s = mx === 0 ? 0 : (mx - mn) / mx, v = mx / 255;
        if (v >= 0.86 && s <= 0.14) continue;
        n++;
        if (0.299 * r + 0.587 * g + 0.114 * b < 60) dark++;
    }
    return { n, pct: n ? dark / n : 1 };
}
const ref = refDarkPct();

const gainFails = Object.entries(perView)
    .filter(([n, r]) => GAIN_MIN[n] !== undefined && r.trunkGainUnits < GAIN_MIN[n])
    .map(([n]) => n);
const coverOk = worst.cover <= COVER_CAP;
const faceOk = worst.facePx > 500;
const ok = faceOk && coverOk && gainFails.length === 0;

drawText(worst.board.img, `worst=${worst.name} face=${worst.facePx} cover=${worst.cover.toFixed(3)} cap=${COVER_CAP}`, 4, 4, [255, 255, 255, 255], 1);

savePNG(path.join(ROOT, 'build/art/v54-face-cover.png'), worst.board.img);
fs.writeFileSync(path.join(ROOT, 'build/art/v54-face-cover.json'), JSON.stringify({
    generated: new Date().toISOString(),
    schema: 'v58-face-cover/2',
    redefinition: '主判据 = 枝干对包络的贡献（trunk envelope gain，模型单位）；副判据 = 刃面被 ink/trunk 覆盖占比（上限 0.30，只防"糊满"）；诊断 = 墨脉贴边率',
    sunLo: SUN_LO, faceLo: FACE_LO, worstView: worst.name,
    facePx: worst.facePx, inkPx: worst.inkPx, trunkPx: worst.trunkPx, cover: +worst.cover.toFixed(4),
    perView,
    gainMin: GAIN_MIN, coverCap: COVER_CAP,
    refPct: +ref.pct.toFixed(4), refPx: ref.n, refNote: '参考 crop-07 暗占比（v58 起只作量级报告；旧红线 0.1719 = 它 +0.06 已作废）',
    verdict: {
        face_enough: faceOk,
        cover_ok: coverOk,
        branch_envelope_ok: gainFails.length === 0,
        gainFails,
    },
    status: ok ? 'PASS' : 'FAIL',
}, null, 2));
console.log('各视角（主判据 = trunk 对包络的贡献 / 副判据 = 刃面覆盖）：');
for (const [n, r] of Object.entries(perView)) {
    console.log(`  ${n.padEnd(11)} 刃面 ${String(r.facePx).padStart(6)}px  ink ${String(r.inkPx).padStart(5)}  trunk ${String(r.trunkPx).padStart(4)}`
        + `  覆盖 ${r.cover.toFixed(4)}  |  trunk 加宽 ${r.trunkGainUnits.toFixed(2)} 单位@y=${r.trunkGainAtModelY}`
        + `  ink 加宽 ${r.inkGainUnits.toFixed(2)}  |  贴边率 ink ${r.inkEdgeShare === null ? '-' : r.inkEdgeShare} trunk ${r.trunkEdgeShare}`);
}
console.log(`最坏视角 ${worst.name}：覆盖 ${worst.cover.toFixed(4)}（副口径上限 ≤ ${COVER_CAP}；参考 crop-07 暗占比 ${ref.pct.toFixed(4)} 仅报告）`);
console.log(`判据②（枝干撑体量 + 不糊满）: ${ok ? 'PASS' : 'FAIL'}${gainFails.length ? '  trunk 加宽不足视角=' + gainFails.join(',') : ''}`);
process.exit(ok ? 0 : 1);

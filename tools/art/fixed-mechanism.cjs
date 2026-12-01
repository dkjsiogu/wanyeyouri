#!/usr/bin/env node
/**
 * v56 工作单① 的机制测量工具（离线）：回答「pose 长什么样 / 几何落在哪 / FIXED 与 GROUND 差在哪一步」。
 *
 * 输入：
 *   - run/validation/wanYeArtShot-diagnostics.json   （实机抓拍点：玩家/相机状态 + P/MV/pose 三个矩阵 + 提交计数 + 调用者）
 *   - run/validation/wanYeArtShot-probes.json        （v55 探针口径的读数，用于对照）
 *   - run/screenshots/<shot>.png                     （同一帧像素；存在时才做像素归属检查）
 *
 * 输出（stdout，人读 + 机器可读 JSON 片段）：
 *   - 每个 shot / display context：模型空间盘心的**世界坐标**（相机位置 + pose·p）、相机空间深度、
 *     以及三种投影候选的屏幕像素（A = P·MV·pose = v55 探针口径；B = P·pose；C = P 的纯透视 = 只用来排除）
 *   - 顶点是否在相机前方（w>0）、提交计数、调用者、异常
 *   - 同帧像素：在候选 A 的预测框里统计武器族颜色像素（回答「没提交 / 被遮挡 / 坐标错」）
 *
 * 矩阵口径：诊断 JSON 里的 16 个数是 **列主序内存序**（JOML m00,m01,m02,m03 = 第 0 列），
 * 变换 v' = M·v 用 x' = a0*x + a4*y + a8*z + a12（列主序）。
 */

const fs = require('fs');
const path = require('path');
const { decodePNG, getPixel } = require('../png.cjs');

const REPO = path.resolve(__dirname, '..', '..');
const diagPath = process.argv[2] || path.join(REPO, 'run/validation/wanYeArtShot-diagnostics.json');
const probePath = process.argv[3] || path.join(REPO, 'run/validation/wanYeArtShot-probes.json');
const shotDir = process.argv[4] || path.join(REPO, 'run/screenshots');

const SUN = { x: 0.0, y: 29.4 / 16, z: 1.90 / 16 };   // 模型空间盘心（块）
const BODY_TOP = 1.99, BODY_BOT = -0.54;               // 各层包围盒的 y 范围（layer-geometry 实测）

/** 列主序 4x4 乘向量。 */
function mul(m, v) {
    return {
        x: m[0] * v.x + m[4] * v.y + m[8] * v.z + m[12],
        y: m[1] * v.x + m[5] * v.y + m[9] * v.z + m[13],
        z: m[2] * v.x + m[6] * v.y + m[10] * v.z + m[14],
        w: m[3] * v.x + m[7] * v.y + m[11] * v.z + m[15],
    };
}
function mulMat(a, b) { // a·b（列主序）
    const o = new Array(16).fill(0);
    for (let c = 0; c < 4; c++) {
        for (let r = 0; r < 4; r++) {
            let s = 0;
            for (let k = 0; k < 4; k++) s += a[k * 4 + r] * b[c * 4 + k];
            o[c * 4 + r] = s;
        }
    }
    return o;
}
function px(m, p, W, H) {
    const v = mul(m, p);
    if (v.w <= 1e-4) return { front: false, x: NaN, y: NaN, w: v.w, ndcZ: NaN };
    const ndcX = v.x / v.w, ndcY = v.y / v.w, ndcZ = v.z / v.w;
    return { front: true, x: (ndcX * 0.5 + 0.5) * W, y: (0.5 - ndcY * 0.5) * H, w: v.w, ndcZ };
}
const fmt = (v, n = 1) => (Number.isFinite(v) ? v.toFixed(n) : 'NaN');

const BLADE_PALETTE = [
    [0xF5, 0x5E, 0x2C], [0xEE, 0xA3, 0x5E], [0xF8, 0xD8, 0xA2], [0xC2, 0x4A, 0x0F],
    [0xFF, 0xFF, 0xFF], [0xFF, 0xF6, 0xE0], [0xFF, 0xE3, 0xA0], [0xFA, 0xC8, 0x67],
    [0xF4, 0x92, 0x35], [0xF0, 0xC7, 0x66], [0xD4, 0x68, 0x41], [0x2A, 0x1A, 0x14],
];
function near(rgb, ref, tol) {
    return Math.abs(rgb[0] - ref[0]) <= tol && Math.abs(rgb[1] - ref[1]) <= tol && Math.abs(rgb[2] - ref[2]) <= tol;
}
/** 在一个矩形里统计"武器族"像素（命中任一调色板色 ±tol）与最常见颜色。 */
function scanRect(img, x0, y0, x1, y1, tol = 26) {
    let n = 0, blade = 0;
    const hist = new Map();
    for (let y = Math.max(0, Math.floor(y0)); y <= Math.min(img.height - 1, Math.ceil(y1)); y++) {
        for (let x = Math.max(0, Math.floor(x0)); x <= Math.min(img.width - 1, Math.ceil(x1)); x++) {
            const p = getPixel(img, x, y);
            n++;
            const hex = ((p[0] << 16) | (p[1] << 8) | p[2]).toString(16).padStart(6, '0');
            hist.set(hex, (hist.get(hex) || 0) + 1);
            if (BLADE_PALETTE.some((c) => near(p, c, tol))) blade++;
        }
    }
    const top = [...hist.entries()].sort((a, b) => b[1] - a[1]).slice(0, 5)
        .map(([h, c]) => `#${h}:${c}`);
    return { n, blade, top };
}

function loadJson(p) {
    return fs.existsSync(p) ? JSON.parse(fs.readFileSync(p, 'utf8')) : null;
}

const diag = loadJson(diagPath);
const probes = loadJson(probePath);
if (!diag) {
    console.error('缺少诊断 JSON：' + diagPath);
    process.exit(2);
}
const W = 1600, H = 900;
const boxes = diag.layerBoxesModelSpace || {};
let union = null;
for (const b of Object.values(boxes)) {
    if (!union) union = b.slice();
    else union = [Math.min(union[0], b[0]), Math.min(union[1], b[1]), Math.min(union[2], b[2]),
    Math.max(union[3], b[3]), Math.max(union[4], b[4]), Math.max(union[5], b[5])];
}
console.log(`# v56 机制测量 —— ${path.relative(REPO, diagPath)}`);
console.log(`模型空间联合包围盒: x[${union[0].toFixed(2)}..${union[3].toFixed(2)}] y[${union[1].toFixed(2)}..${union[4].toFixed(2)}] z[${union[2].toFixed(2)}..${union[5].toFixed(2)}]`);
console.log('候选 A = P·MV·pose（v55 探针口径）; B = P·pose（若 MV 已含相机）；像素 = 1600x900 全屏');
console.log('');

const out = {};
for (const [shot, d] of Object.entries(diag.shots || {})) {
    const camM = /cam=\(([-\d.]+),([-\d.]+),([-\d.]+)\)/.exec(d.player || '');
    const cam = camM ? { x: +camM[1], y: +camM[2], z: +camM[3] } : null;
    console.log(`## ${shot}`);
    console.log(`   ${d.player}`);
    const imgPath = path.join(shotDir, shot + '.png');
    const img = fs.existsSync(imgPath) ? decodePNG(imgPath) : null;
    for (const [ctx, e] of Object.entries(d.contexts || {})) {
        const P = e.projection, MV = e.modelView, pose = e.pose;
        const a = mulMat(mulMat(P, MV), pose);
        const b = mulMat(P, pose);
        const sunPose = mul(pose, SUN);
        const world = cam ? { x: cam.x + sunPose.x, y: cam.y + sunPose.y, z: cam.z + sunPose.z } : null;
        const camSpace = mul(MV, mul(pose, SUN)); // 相机空间
        const pA = px(a, SUN, W, H), pB = px(b, SUN, W, H);
        console.log(`  [${ctx}] caller=${e.caller} submit=${JSON.stringify(e.submit)} err=${e.error}`);
        console.log(`      poseT=(${fmt(pose[12], 3)},${fmt(pose[13], 3)},${fmt(pose[14], 3)}) ` +
            `basis=(|c0|=${fmt(Math.hypot(pose[0], pose[1], pose[2]), 3)},|c1|=${fmt(Math.hypot(pose[4], pose[5], pose[6]), 3)},|c2|=${fmt(Math.hypot(pose[8], pose[9], pose[10]), 3)})`);
        console.log(`      盘心 世界=(${world ? `${fmt(world.x, 3)},${fmt(world.y, 3)},${fmt(world.z, 3)}` : '?'}) 相机空间=(${fmt(camSpace.x, 3)},${fmt(camSpace.y, 3)},${fmt(camSpace.z, 3)})（相机空间 z<0 = 前方）`);
        console.log(`      盘心投影 A=(${fmt(pA.x, 0)},${fmt(pA.y, 0)}) w=${fmt(pA.w, 3)} front=${pA.front} | B=(${fmt(pB.x, 0)},${fmt(pB.y, 0)}) w=${fmt(pB.w, 3)} front=${pB.front}`);
        // 模型包围盒 8 角在 A 候选下的像素范围
        const corners = [];
        for (const x of [union[0], union[3]]) for (const y of [union[1], union[4]]) for (const z of [union[2], union[5]]) {
            corners.push(px(a, { x, y, z }, W, H));
        }
        const fin = corners.filter((c) => c.front);
        if (fin.length) {
            const xs = fin.map((c) => c.x), ys = fin.map((c) => c.y);
            const rect = [Math.min(...xs), Math.min(...ys), Math.max(...xs), Math.max(...ys)];
            console.log(`      几何包围盒 A 投影 像素=[${rect.map((v) => v.toFixed(0)).join(',')}] 前角 ${fin.length}/8`);
            if (img) {
                const s = scanRect(img, rect[0], rect[1], rect[2], rect[3]);
                console.log(`      ↳ 同帧像素扫描：${s.n}px 中武器族 ${s.blade}px；前 5 色 ${s.top.join(' ')}`);
                e.pixelScan = { rect, ...s };
            }
        } else {
            console.log('      几何包围盒 A 投影：8 个角全部在相机后方（w<=0）');
        }
        const pr = probes && probes.shots && probes.shots[shot] && probes.shots[shot][ctx];
        if (pr) {
            console.log(`      v55 探针记录: (${fmt(pr.x, 1)},${fmt(pr.y, 1)}) scale=${fmt(pr.pxPerUnit, 2)}px/u depth=${fmt(pr.depth, 4)}`);
        }
        out[`${shot}/${ctx}`] = { caller: e.caller, submit: e.submit, world, camSpace, pA, pB };
    }
    console.log('');
}
fs.mkdirSync(path.join(REPO, 'build/art'), { recursive: true });
fs.writeFileSync(path.join(REPO, 'build/art/v56-fixed-mechanism.json'), JSON.stringify(out, null, 2));
console.log('机器可读输出：build/art/v56-fixed-mechanism.json');

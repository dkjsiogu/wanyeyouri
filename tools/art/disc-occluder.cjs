'use strict';
/**
 * v55 判据③ 的**归属工具**：盘面上那根"横穿的东西"到底是哪一层的哪个元素？
 *
 * 做法（与 face-cover.cjs 同一套 z-buffer 机制）：逐层单独渲染 → 在"日轮盘面"的屏幕区域里，
 * 找**离相机最近的层**，并统计它在盘面区里的占比；再对照模型报告（build/art/model-report.json）
 * 找该层里投影覆盖盘心的元素。
 *
 * 为什么需要它：v54 的证据包把这条带子写成"设计内的木干横杆"，但像素算术对不上
 * （带子像素 ≈ core7 #FAF2DD × 0.48 / core6 #F0C766 × 0.49 —— 是**熔芯层**的白热芯线，
 * 不是木干枝）。先把归属钉死，再决定"挪 y / 改 z"改哪个格子。
 *
 * 用法：node tools/art/disc-occluder.cjs [yaw=45] [pitch=-6] [out=build/art/v55-disc-occluder.json]
 */
const fs = require('fs');
const path = require('path');
const { loadRenderSet, renderLayers } = require('../render-model.cjs');
const { savePNG } = require('../png.cjs');

const ROOT = path.resolve(__dirname, '../..');
const args = Object.fromEntries(process.argv.slice(2).map((a) => {
    const i = a.indexOf('=');
    return i < 0 ? [a, true] : [a.slice(0, i), a.slice(i + 1)];
}));

// —— 与实机同源的日轮常量 ——
const JAVA = fs.readFileSync(path.join(ROOT, 'src/main/java/com/wanyeyouri/client/BladeFlameEffect.java'), 'utf8');
const konst = (n) => {
    const m = JAVA.match(new RegExp(`public\\s+static\\s+final\\s+float\\s+${n}\\s*=\\s*([0-9.]+)F`));
    if (!m) throw new Error('找不到常量 ' + n);
    return +m[1];
};
const SUN_CY = konst('SUN_CY'), SUN_CZ = konst('SUN_CZ'), SUN_R = konst('SUN_R');

const set = loadRenderSet(path.join(ROOT, 'tools/art/render-set.json'));
const W = 360, H = 360, SCALE = 24;
const YAWS = String(args.yaw || '45,135').split(',').map(Number);
const PITCH = args.pitch ? +args.pitch : -6;

/** 逐层渲染，返回每层的 mask（该层在这些像素上写了东西）+ zbuf。 */
function layerRenders(view) {
    const out = new Map();
    for (const layer of set.layers) {
        const { canvas } = renderLayers([layer], view, set.assetRoot);
        const mask = new Uint8Array(W * H);
        for (let i = 0; i < W * H; i++) {
            // 加性层不写深度，不能当"遮挡物"；这里只收 alpha>127 且 zbuf 有效的像素
            if (canvas.img.data[i * 4 + 3] > 127) mask[i] = 1;
        }
        out.set(layer.name, { mask, zbuf: canvas.zbuf, layer });
    }
    return out;
}

const reports = [];

/** 虚拟盘面层：与 renderSunDisc 同位置（z=SUN_CZ）的薄板，用来拿"盘面自身的视深度"。 */
const virtualDisc = path.join(ROOT, 'build/art/v55-disc-quad.json');
fs.mkdirSync(path.dirname(virtualDisc), { recursive: true });
fs.writeFileSync(virtualDisc, JSON.stringify({
    textures: { sun: 'wanyeyouri:item/blade/sun' },
    elements: [{
        from: [-SUN_R, +(SUN_CY - SUN_R).toFixed(3), +(SUN_CZ - 0.01).toFixed(3)],
        to: [+SUN_R, +(SUN_CY + SUN_R).toFixed(3), +(SUN_CZ + 0.01).toFixed(3)],
        faces: { south: { uv: [0, 0, 8, 16], texture: '#sun' } },
    }],
}));

for (const yaw of YAWS) {
    const view = { label: 'DISC', yaw, pitch: PITCH, width: W, height: H, scale: SCALE, pivot: [0, SUN_CY, 0], background: [0, 0, 0, 0] };
    const layers = layerRenders(view);
    const disc = renderLayers([{ name: 'disc', model: path.relative(ROOT, virtualDisc), shading: 'emissive', alpha: 'cutout' }], view, set.assetRoot).canvas;
    const discMask = new Uint8Array(W * H);
    for (let i = 0; i < W * H; i++) if (disc.img.data[i * 4 + 3] > 127) discMask[i] = 1;
    const owner = new Map();
    let discPx = 0;
    const board = { W, H, img: new Uint8Array(W * H * 4) };
    for (let i = 0; i < W * H; i++) {
        if (!discMask[i]) continue;
        discPx++;
        if (disc.img.data[i * 4 + 3] > 127) {
            const o = i * 4;
            board.img[o] = 60; board.img[o + 1] = 60; board.img[o + 2] = 60; board.img[o + 3] = 255;
        }
        const dDepth = disc.zbuf[i];
        for (const [name, r] of layers) {
            if (name === 'sun') continue;                       // 静态 sun 层实机是死代码
            if (!r.mask[i]) continue;
            if (r.zbuf[i] <= dDepth) continue;                  // 不比盘面更近 ⇒ 被盘面挡住
            owner.set(name, (owner.get(name) || 0) + 1);
            const o = i * 4;
            const col = name === 'core' ? [255, 120, 40] : name === 'trunk' ? [255, 220, 60]
                : name === 'ink' ? [150, 80, 255] : name === 'flame' ? [255, 255, 255]
                : name === 'goldflame' ? [255, 200, 0] : [0, 255, 160];
            board.img[o] = col[0]; board.img[o + 1] = col[1]; board.img[o + 2] = col[2]; board.img[o + 3] = 255;
        }
    }
    const cover = Object.fromEntries([...owner.entries()].map(([k, v]) => [k, +(v / discPx).toFixed(4)]));
    reports.push({ yaw, pitch: PITCH, discPx, inFrontPx: Object.fromEntries(owner), cover });
    if (yaw === YAWS[0]) {
        const img = { width: W, height: H, data: Buffer.from(board.img) };
        savePNG(path.join(ROOT, 'build/art/v55-disc-occluder.png'), img);
    }
}
// —— 模型报告：core 层里哪些元素的正投影压到盘心 ——
let centerHitters = [];
try {
    const rep = JSON.parse(fs.readFileSync(path.join(ROOT, 'build/art/model-report.json'), 'utf8'));
    const coreBoxes = rep.layers ? rep.layers.core : null;
    if (coreBoxes) {
        for (const el of coreBoxes.elements || coreBoxes) {
            const [x0, y0, z0] = el.from, [x1, y1, z1] = el.to;
            if (y0 > SUN_CY + SUN_R || y1 < SUN_CY - SUN_R) continue;      // 不在盘面高度
            if (x1 < -0.6 || x0 > 0.6) continue;                            // 不压盘心（x 方向）
            if (Math.max(Math.abs(z0), Math.abs(z1)) <= SUN_CZ - 1.0) continue; // 埋得太深的不算
            centerHitters.push({ from: el.from, to: el.to, w: +(x1 - x0).toFixed(2), h: +(y1 - y0).toFixed(2), zMax: +Math.max(Math.abs(z0), Math.abs(z1)).toFixed(2) });
        }
    }
} catch (e) {
    centerHitters = [{ error: String(e.message) }];
}

const out = { generated: new Date().toISOString(), sun: { cy: SUN_CY, cz: SUN_CZ, r: SUN_R }, views: reports, coreCenterHitters: centerHitters };
fs.mkdirSync(path.join(ROOT, 'build/art'), { recursive: true });
fs.writeFileSync(path.resolve(ROOT, args.out || 'build/art/v55-disc-occluder.json'), JSON.stringify(out, null, 2));
console.log(`盘面区（半径 ${SUN_R} × scale ${SCALE}）：`);
for (const r of reports) console.log(`  yaw=${String(r.yaw).padStart(4)}  ${JSON.stringify(r.cover)}`);
console.log('core 层里"压盘心"的元素候选：');
for (const h of centerHitters.slice(0, 8)) console.log('  ' + JSON.stringify(h));

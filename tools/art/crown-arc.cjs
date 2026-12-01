'use strict';
/**
 * v53 冠弧判据 —— 把「白焰沿日轮盘缘环抱」变成可复测的数字，而不是"看着像一束火舌"。
 *
 * 判据（v58 改细；用户 2026-09-25 定稿）：
 *   ① arcShare    ≥ 0.45 —— 盘缘环带 r∈[2.5,5.5] 里，72 个 5° 方向至少 45% 能碰到焰瓣几何
 *      （"仍要环抱"，但**允许真正的分离缺口**：旧口径"覆盖率 ≥0.75/0.90"是饱和量、会拦住分离焰舌）；
 *   ② maxGapDeg  ≤ 45° —— 最大连续无焰缺口角（不许整侧空掉）；
 *   ③ segments   ≥ 6  —— 环向连通弧段数 = **分离焰舌根数**（连续环 = 1；参考 crop-05 显著白舌 15）；
 *   ④ faceOcclusion ≤ 0.10 —— 位于盘面**之前**（z > 盘面 z）的焰瓣，在正投影里压住
 *      r≤2.5 盘面的面积占比 ⇒「不遮日轮盘面」（盘半径 2.5，见 art-direction §11.2 的教训）。
 *      ①~④ 必须成对用：只放宽①②会让"实心火墙"重新过关。
 *   旧 `rimCoverage`（≥0.75）降为**副口径（只报数）**；`rimVisible`（1.05~1.35R 像素口径 ≥0.75）保留。
 *
 * 数据来源：`BladeFlameEffect.BODY`（焰瓣环）与 `TONGUES`（尖塔焰丝）两张表 + `renderSunDisc()` 的
 * 盘心/半径常量，全部从 Java 源解析 ⇒ 与实机渲染同源，改表即改判据。
 *
 * 用法：node tools/art/crown-arc.cjs [out=build/art/crown-arc.json] [png=build/art/crown-arc.png] [--json]
 */
const fs = require('fs');
const path = require('path');
const { renderLayers, loadRenderSet, Canvas, drawText } = require('../render-model.cjs');
const { savePNG } = require('../png.cjs');

const ROOT = path.resolve(__dirname, '../..');
const JAVA = path.join(ROOT, 'src/main/java/com/wanyeyouri/client/BladeFlameEffect.java');
const args = {};
for (const a of process.argv.slice(2)) { const i = a.indexOf('='); if (i > 0) args[a.slice(0, i)] = a.slice(i + 1); }

const RIM_LO = 2.5;      // 盘缘内径 = 盘半径（盘面不得被压）
const RIM_HI = 5.5;      // 环带外径（火舌外缘仍算"环抱"）
const TAIL = 5.5;        // 射线采样外径
// v58：分离焰舌的三条新红线（旧的"覆盖率 ≥0.75"降为副口径 —— 它是饱和量，且会拦住分离）
const ARC_MIN = 0.45;    // 最小弧长占比：至少 45% 方向有焰（仍要"环抱"）
const GAP_MAX_DEG = 45;  // 最大无焰缺口角：允许分离缺口，但不许整侧空掉
const SEG_MIN = 6;       // 最小弧段数：至少 6 根分离焰舌（参考 crop-05 显著白舌 15；连续环 = 1）

/** 从 Java 源解析 BODY / TONGUES 两张表（字段数自适应：BODY 6/7/8 段、TONGUES 5/6 段）。 */
function parseTables() {
    const src = fs.readFileSync(JAVA, 'utf8');
    const block = (marker) => {
        const from = src.indexOf(marker + ' = {');
        if (from < 0) throw new Error('找不到表 ' + marker);
        return src.slice(from, src.indexOf('};', from));
    };
    const rowsOf = (text) => [...text.matchAll(/\{([^{}]*)\}/g)]
        .map((m) => m[1].split(',').map((s) => Number(s.trim().replace(/[fF]$/, ''))))
        .filter((r) => r.length >= 5 && r.every((v) => Number.isFinite(v)));
    const body = rowsOf(block('BODY'));
    const tongues = rowsOf(block('TONGUES'));
    const konst = (name) => {
        const m = src.match(new RegExp(name + '\\s*=\\s*(-?[\\d.]+)F'));
        if (!m) throw new Error('无法解析常量 ' + name);
        return Number(m[1]);
    };
    const sun = { cx: konst('SUN_CX'), cy: konst('SUN_CY'), cz: konst('SUN_CZ'), r: konst('SUN_R') };
    return {
        body: body.map((r) => ({ x: r[0], y: r[1], w: r[2], h: r[3], phase: r[4], z: r[5], tilt: r.length > 6 ? r[6] : 0 })),
        // ★ v62：TONGUES 第 6 字段 = 外倾角（度，正 = 尖端朝 +x）。缺字段时 0 = 竖直（向后兼容）。
        tongues: tongues.map((r) => ({ x: r[0], y: r[1], len: r[2], w: r[3], phase: r[4], lean: r.length > 5 ? r[5] : 0 })),
        sun,
    };
}

/** 一个焰瓣的正投影多边形集合（x-y 面）：主面（宽 w、高 h）+ 交叉面（thin，宽 0.1）。 */
function petalPolys(p, inflate = 0) {
    const rad = (p.tilt * Math.PI) / 180;
    const cos = Math.cos(rad), sin = Math.sin(rad);
    const rot = ([lx, ly]) => [p.x + lx * cos - ly * sin, p.y + lx * sin + ly * cos];
    const w = p.w + inflate, h = p.h;
    const main = [
        rot([-w / 2, 0]), rot([w / 2, 0]), rot([w / 2, h]), rot([-w / 2, h]),
    ];
    const d = 0.05;
    const cross = [
        rot([-d, 0]), rot([d, 0]), rot([d, h]), rot([-d, h]),
    ];
    return { main, cross };
}

function pointInPoly(pt, poly) {
    let inside = false;
    for (let i = 0, j = poly.length - 1; i < poly.length; j = i++) {
        const [xi, yi] = poly[i], [xj, yj] = poly[j];
        if ((yi > pt[1]) !== (yj > pt[1]) && pt[0] < ((xj - xi) * (pt[1] - yi)) / (yj - yi) + xi) inside = !inside;
    }
    return inside;
}

/** 射线（从盘心出发，方向 θ）与多边形的交点半径列表。 */
function rayHits(cx, cy, theta, poly) {
    const dx = Math.cos(theta), dy = Math.sin(theta);
    const hits = [];
    for (let i = 0, j = poly.length - 1; i < poly.length; j = i++) {
        const [x1, y1] = poly[j], [x2, y2] = poly[i];
        const ex = x2 - x1, ey = y2 - y1;
        const den = dx * ey - dy * ex;
        if (Math.abs(den) < 1e-12) continue;
        const t = ((x1 - cx) * ey - (y1 - cy) * ex) / den;   // 沿射线
        const u = ((x1 - cx) * dy - (y1 - cy) * dx) / den;   // 沿边
        if (t >= 0 && u >= 0 && u <= 1) hits.push(t);
    }
    return hits;
}

/** 盘面被"位于盘面之前"的焰瓣压住的面积占比（网格采样）。 */
function faceOcclusion(body, sun, step = 0.04) {
    const front = body.filter((p) => p.z > sun.cz + 0.05).map((p) => petalPolys(p).main);
    if (!front.length) return { ratio: 0, frontPetals: 0, faceSamples: 0 };
    let inFace = 0, covered = 0;
    for (let x = -sun.r; x <= sun.r; x += step) {
        for (let y = -sun.r; y <= sun.r; y += step) {
            if (x * x + y * y > sun.r * sun.r) continue;
            inFace++;
            const pt = [sun.cx + x, sun.cy + y];
            if (front.some((poly) => pointInPoly(pt, poly))) covered++;
        }
    }
    return { ratio: inFace ? covered / inFace : 0, frontPetals: front.length, faceSamples: inFace };
}

/**
 * 盘缘环带的方向覆盖率（72 个 5° 方向）。
 *
 * v58 改细（用户 2026-09-25 定）：旧口径"覆盖率 ≥0.75"是**饱和量**（实测恒 1.000），
 * 而且它会把"分离焰舌"判红（焰舌之间必然有空隙）。现改成三个量成对用：
 *   · `arcShare`  被覆盖方向占比 —— 下限（≥0.45：仍要"环抱"，不能只剩一根舌）
 *   · `maxGapDeg` 最大连续缺口角 —— 上限（≤45°：允许真正的分离缺口，但不许整侧空掉）
 *   · `segments`  环向连通弧段数 —— 分离焰舌根数（参考 crop-05 显著白舌 15；连续环 = 1）
 * 旧 `coverage` 保留为**副口径（只报数，不判红绿）**。
 */
function rimCoverage(petals, sun, dirs = 72, lo = RIM_LO, hi = RIM_HI) {
    const polys = [];
    for (const p of petals) {
        const q = petalPolys(p);
        polys.push(q.main, q.cross);
    }
    const covered = new Array(dirs).fill(false);
    const angles = [];
    for (let i = 0; i < dirs; i++) {
        const th = (i * 2 * Math.PI) / dirs;
        let hit = false;
        for (const poly of polys) {
            for (const t of rayHits(sun.cx, sun.cy, th, poly)) {
                if (t >= lo && t <= hi) { hit = true; break; }
            }
            if (hit) break;
        }
        covered[i] = hit;
        if (hit) angles.push(+((i * 360) / dirs).toFixed(1));
    }
    const coveredN = covered.filter(Boolean).length;
    // 环向连通弧段：段数 = 分离焰舌根数（全环 = 1 段）
    const runs = [];
    let segments = 0;
    if (coveredN === dirs) {
        segments = 1;
        runs.push(dirs);
    } else if (coveredN > 0) {
        for (let i = 0; i < dirs; i++) {
            if (!(covered[i] && !covered[(i - 1 + dirs) % dirs])) continue;
            let len = 0;
            while (len < dirs && covered[(i + len) % dirs]) len++;
            runs.push(len);
            segments++;
        }
    }
    // 最大缺口：连续未覆盖方向（环形；两圈扫描避免跨 0° 断裂）
    let maxGapDirs = 0, run = 0;
    for (let i = 0; i < dirs * 2; i++) {
        if (!covered[i % dirs]) { run++; maxGapDirs = Math.max(maxGapDirs, run); } else run = 0;
    }
    maxGapDirs = Math.min(maxGapDirs, dirs);
    return {
        coverage: coveredN / dirs, covered: coveredN, dirs, gapAngles: angles,
        arcShare: +(coveredN / dirs).toFixed(4),
        segments, runsDirs: runs,
        maxGapDeg: +((maxGapDirs * 360) / dirs).toFixed(1),
        minArcDeg: runs.length ? +((Math.min(...runs) * 360) / dirs).toFixed(1) : 0,
        coveredDirs: covered.map((v) => (v ? 1 : 0)),   // 诊断用：逐方向命中图
    };
}

/** 与实机断言同口径的动态几何（AABB，含倾角后的真实包围盒）—— 防"离线/实机量到两件事"。 */
function aabb(p) {
    const q = petalPolys(p);
    let x0 = 1e9, x1 = -1e9, y0 = 1e9, y1 = -1e9;
    for (const [x, y] of q.main) { x0 = Math.min(x0, x); x1 = Math.max(x1, x); y0 = Math.min(y0, y); y1 = Math.max(y1, y); }
    return [x0, y0, x1, y1];
}

function embrace(boxes, y0, y1) {
    let count = 0, minX = 1e9, maxX = -1e9;
    for (const b of boxes) {
        if (b[3] < y0 || b[1] > y1) continue;
        count++;
        minX = Math.min(minX, b[0]);
        maxX = Math.max(maxX, b[2]);
    }
    return { count, span: count ? maxX - minX : 0 };
}

function layeredProcedural(tables, filter = () => true, outFile = 'build/art/procedural-flame.json') {
    const els = [];
    for (const p of tables.body) {
        if (!filter(p)) continue;
        const z0 = p.z - 0.05, z1 = p.z + 0.05;
        // ★ v58 修根因：主面必须给**未旋转**的矩形 —— 渲染器（render-model 的 xf）会绕 origin 再转一次。
        //   以前给的是"旋转后四角的 AABB"，等于**二次旋转**：判据（petalPolys 几何）不受影响，
        //   但所有诊断图 / envelope 包络量到的是被扭过的形状（与 BladeFlameEffect.drawBody 不是同一件东西）。
        els.push({
            from: [+(p.x - p.w / 2).toFixed(3), +p.y.toFixed(3), z0],
            to: [+(p.x + p.w / 2).toFixed(3), +(p.y + p.h).toFixed(3), z1],
            rotation: { axis: 'z', angle: +p.tilt.toFixed(3), origin: [+p.x.toFixed(3), +p.y.toFixed(3), +p.z.toFixed(3)] },
            faces: { north: { uv: [0, 0, 16, 16], texture: '#procflame' }, south: { uv: [0, 0, 16, 16], texture: '#procflame' } },
        });
        const dd = +(p.w * 0.42).toFixed(3);
        els.push({
            from: [+(p.x - 0.05).toFixed(3), +p.y.toFixed(3), +(p.z - dd).toFixed(3)],
            to: [+(p.x + 0.05).toFixed(3), +(p.y + p.h).toFixed(3), +(p.z + dd).toFixed(3)],
            rotation: { axis: 'z', angle: +p.tilt.toFixed(3), origin: [+p.x.toFixed(3), +p.y.toFixed(3), +p.z.toFixed(3)] },
            faces: { east: { uv: [0, 0, 16, 16], texture: '#procflame' }, west: { uv: [0, 0, 16, 16], texture: '#procflame' } },
        });
    }
    tables.tongues.forEach((t, i) => {
        const zOff = t.y < 24.0 ? (i % 2 === 0 ? -2.0 : 2.0) : 0.0;
        if (!filter({ z: zOff, tongue: true })) return;
        // ★ v62：焰舌可外倾 —— 与 drawTongue 同构（正 lean = 尖端朝 +x ⇒ 绕 z 轴转 −lean）。
        const rotation = t.lean ? { axis: 'z', angle: +(-t.lean).toFixed(3), origin: [+t.x.toFixed(3), +t.y.toFixed(3), +zOff.toFixed(3)] } : undefined;
        els.push({
            from: [+(t.x - t.w / 2).toFixed(3), +t.y.toFixed(3), zOff - 0.16],
            to: [+(t.x + t.w / 2).toFixed(3), +(t.y + t.len).toFixed(3), zOff + 0.16],
            rotation,
            faces: { north: { uv: [0, 0, 16, 16], texture: '#procflame' }, south: { uv: [0, 0, 16, 16], texture: '#procflame' } },
        });
    });
    const file = path.join(ROOT, outFile);
    fs.mkdirSync(path.dirname(file), { recursive: true });
    // ★ 贴图 key 必须与 faces 里的 '#procflame' 一致：不一致 ⇒ 隔离渲染画成实心纯白块
    fs.writeFileSync(file, JSON.stringify({ textures: { procflame: 'wanyeyouri:item/blade/flame_dyn' }, elements: els }));
    return { name: 'procflame', model: path.relative(ROOT, file), shading: 'emissive', alpha: 'cutout' };
}

function main() {
    const tables = parseTables();
    const sun = tables.sun;
    const bodyBoxes = tables.body.map(aabb);
    const tongueBoxes = tables.tongues.map((t) => [t.x - t.w / 2, t.y, t.x + t.w / 2, t.y + t.len]);

    const rim = rimCoverage(tables.body, sun);
    const embraceWin = embrace(bodyBoxes, sun.cy - 3.0, sun.cy + 3.0);
    const occ = faceOcclusion(tables.body, sun);
    const layers = [...new Set(tables.body.map((p) => +p.z.toFixed(2)))].sort((a, b) => a - b);
    const frontBack = layers.filter((z) => Math.abs(z) >= 2.0).length;
    const midLayers = layers.filter((z) => Math.abs(z) <= 1.0).length;

    // 像素口径复核：正对日轮的正投影（yaw=0/pitch=0，盘心正中），把"白焰像素"数出来。
    // ★ 两种绘制顺序都要量：
    //   · gameOrder（先焰后盘）= 实机顺序（盘面 emissiveNoMip 在 BladeFlameEffect 里最后画 ⇒ 覆盖）
    //     ⇒ 这是"实机看到什么"；盘面口径在这里必然 ≈0（顺序保证），所以**判据用几何口径**。
    //   · painterOrder（先盘后焰）= 离线 render-set 的图层顺序 ⇒ 量"有多少白焰结构上压在盘面前面"，
    //     与解析口径 `faceOcclusion` 互为独立复核（一个按表算、一个按像素算）。
    const set = loadRenderSet(path.join(ROOT, 'tools/art/render-set.json'));
    const proc = layeredProcedural(tables);
    const sunLayer = set.layers.find((l) => l.name === 'sun');
    const gameLayers = [...set.layers.filter((l) => l.name !== 'sun'), proc, sunLayer];
    const painterLayers = [...set.layers, proc];
    const scale = 22;
    const W = 320, H = 320;
    const view = { label: 'CROWN', yaw: 0, pitch: 0, width: W, height: H, scale, pivot: [0, sun.cy, 0], background: [0, 0, 0, 0] };
    const { getPixel, newImage, setPixel } = require('../png.cjs');
    const dirs = 72;

    /** 量一张渲染图：白焰像素的盘缘方向覆盖率 + 盘面被压占比。 */
    function measure(img) {
        let white = 0, whiteInRim = 0, whiteInFace = 0, facePx = 0;
        const hitDir = new Array(dirs).fill(false);
        const hitDirTight = new Array(dirs).fill(false);   // 判据③：1.05~1.35R 这圈的可见覆盖
        for (let y = 0; y < H; y++) {
            for (let x = 0; x < W; x++) {
                const [r, g, b, a] = getPixel(img, x, y);
                // 视口 pivot = 盘心 ⇒ 模型坐标相对盘心的偏移 = (像素 − 画布中心) / scale
                const ox = (x + 0.5 - W / 2) / scale;
                const oy = -(y + 0.5 - H / 2) / scale;
                const dr = Math.sqrt(ox * ox + oy * oy);
                const mx = Math.max(r, g, b), mn = Math.min(r, g, b);
                const sat = mx === 0 ? 0 : (mx - mn) / mx;
                const isWhite = a > 32 && mx > 200 && sat < 0.25;   // 白热焰（与参考侧 "white" 掩膜同族）
                if (isWhite) {
                    white++;
                    if (dr >= sun.r * 1.05 && dr <= sun.r * 1.35) {
                        const idx = Math.round(((Math.atan2(oy, ox) + 2 * Math.PI) % (2 * Math.PI)) / (2 * Math.PI) * dirs) % dirs;
                        hitDirTight[idx] = true;
                    }
                    if (dr >= RIM_LO && dr <= RIM_HI) {
                        whiteInRim++;
                        const idx = Math.round(((Math.atan2(oy, ox) + 2 * Math.PI) % (2 * Math.PI)) / (2 * Math.PI) * dirs) % dirs;
                        hitDir[idx] = true;
                    }
                    if (dr <= sun.r) whiteInFace++;
                }
                if (dr <= sun.r) facePx++;
            }
        }
        return {
            rim: hitDir.filter(Boolean).length / dirs,
            rimVisible: hitDirTight.filter(Boolean).length / dirs,
            face: facePx ? whiteInFace / facePx : 0,
            white, whiteInRim, whiteInFace, facePx,
        };
    }

    const gameImg = renderLayers(gameLayers, view, set.assetRoot).canvas.img;
    const painterImg = renderLayers(painterLayers, view, set.assetRoot).canvas.img;
    const flameImg = renderLayers([...set.layers.filter((l) => l.name === 'flame' || l.name === 'goldflame'), proc], view, set.assetRoot).canvas.img;
    const mGame = measure(gameImg);
    const mPainter = measure(painterImg);
    const mFlame = measure(flameImg);

    // ★ 像素口径的"不遮盘面"：只画**结构上位于盘面之前**（z > 盘面 z）的白焰 ——
    //   盘面之后的焰被盘面自身挡住（实机顺序），不该算；盘面之前的才真的会压住盘面。
    // ★ v58：前环专用模型写到独立文件 —— 此前这里覆盖了 build/art/procedural-flame.json，
    //   于是 render-hand-to-tip / crown-ref-brightness 读到的是"只有前环、没有塔焰"的残档
    //   （v58 立 envelope_profile 时实测：合成图顶端只到模型 y≈34.1，而 TONGUES 到 42.6）。
    const frontProc = layeredProcedural(tables, (p) => p.z > sun.cz, 'build/art/procedural-flame-front.json');
    const flameModel = JSON.parse(fs.readFileSync(path.join(ROOT, 'src/main/resources/assets/wanyeyouri/models/item/blade/flame.json'), 'utf8'));
    const frontStatic = {
        name: 'flamefront',
        model: 'build/art/crown-arc-flamefront.json',
        shading: 'emissive',
        alpha: 'cutout',
        animFrameHeight: 32,
    };
    fs.writeFileSync(path.join(ROOT, frontStatic.model), JSON.stringify({
        textures: flameModel.textures,
        elements: (flameModel.elements || []).filter((el) => (el.from[2] + el.to[2]) / 2 > sun.cz),
    }));
    const frontImg = renderLayers([frontStatic, frontProc], view, set.assetRoot).canvas.img;
    const mFront = measure(frontImg);
    fs.unlinkSync(path.join(ROOT, frontStatic.model));
    fs.unlinkSync(path.join(ROOT, 'build/art/procedural-flame-front.json'));

    // 诊断板：按实机顺序的画面上叠"盘缘参考圆"，供 read_image 复核（红=白焰像素）
    const overlay = newImage(W, H, [0, 0, 0, 0]);
    for (let y = 0; y < H; y++) {
        for (let x = 0; x < W; x++) {
            const [r, g, b, a] = getPixel(gameImg, x, y);
            const ox = (x + 0.5 - W / 2) / scale;
            const oy = -(y + 0.5 - H / 2) / scale;
            const dr = Math.sqrt(ox * ox + oy * oy);
            const mx = Math.max(r, g, b), mn = Math.min(r, g, b);
            const sat = mx === 0 ? 0 : (mx - mn) / mx;
            const isWhite = a > 32 && mx > 200 && sat < 0.25;
            if (a > 32) {
                setPixel(overlay, x, y, isWhite ? [255, 60, 60, 255] : [Math.round(r * 0.5), Math.round(g * 0.5), Math.round(b * 0.5), 255]);
            }
            if (Math.abs(dr - sun.r) < 0.06) setPixel(overlay, x, y, [60, 200, 255, 255]);
        }
    }

    const board = new Canvas(W, H + 18, [12, 12, 16, 255]);
    for (let y = 0; y < H; y++) for (let x = 0; x < W; x++) {
        const p = getPixel(overlay, x, y);
        if (p[3] > 0) setPixel(board.img, x, y, p);
    }
    drawText(board.img, `rim=${mGame.rim.toFixed(2)} face=${(mGame.face * 100).toFixed(1)}%`, 4, H + 4, [255, 255, 255, 255], 1);

    const out = {
        generated: new Date().toISOString(),
        source: 'src/main/java/com/wanyeyouri/client/BladeFlameEffect.java',
        sun,
        counts: { body: tables.body.length, tongues: tables.tongues.length },
        rimCoverage: {
            coverage: +rim.coverage.toFixed(4), covered: rim.covered, dirs: rim.dirs,
            note: '副口径（旧红线 ≥0.75 已作废为只报数）—— 饱和量且会拦住分离焰舌',
        },
        /** ★ v58 新判据：分离焰舌（弧长占比 / 最大缺口角 / 弧段数） */
        crownArcs: {
            arcShare: rim.arcShare,
            segments: rim.segments,
            maxGapDeg: rim.maxGapDeg,
            minArcDeg: rim.minArcDeg,
            runsDirs: rim.runsDirs,
            thresholds: { arcShareMin: ARC_MIN, maxGapDegMax: GAP_MAX_DEG, segmentsMin: SEG_MIN },
        },
        faceOcclusion: { ratio: +occ.ratio.toFixed(4), frontPetals: occ.frontPetals, samples: occ.faceSamples },
        pixelGameOrder: { rim: +mGame.rim.toFixed(4), face: +mGame.face.toFixed(4), whitePx: mGame.white, whiteInRim: mGame.whiteInRim },
        pixelPainterOrder: { rim: +mPainter.rim.toFixed(4), face: +mPainter.face.toFixed(4), whitePx: mPainter.white, whiteInFace: mPainter.whiteInFace, facePx: mPainter.facePx },
        /** 只画火焰层时，盘面区里有多少白焰像素（含静态 arch 的焰丝）⇒ 结构下压的像素口径。 */
        pixelFlameOnly: { rim: +mFlame.rim.toFixed(4), face: +mFlame.face.toFixed(4), whitePx: mFlame.white, whiteInFace: mFlame.whiteInFace, facePx: mFlame.facePx },
        /** ★ 判据的像素复核：只有"结构上位于盘面之前"的白焰（静态 +off 档 + 动态 z>盘面焰瓣）。 */
        pixelFrontFlame: { rim: +mFront.rim.toFixed(4), face: +mFront.face.toFixed(4), whitePx: mFront.white, whiteInFace: mFront.whiteInFace, facePx: mFront.facePx },
        embrace: { count: embraceWin.count, spanModelUnits: +embraceWin.span.toFixed(2), window: [sun.cy - 3.0, sun.cy + 3.0] },
        depthLayers: { layers, count: layers.length, frontBack, midLayers },
        /** ★ v54 判据③：**可见**环带覆盖率（1.05~1.35R 像素口径，与实机 art-07 同口径）。 */
        rimVisible: { coverage: +mGame.rimVisible.toFixed(4), threshold: 0.75, pixelRecheck: 'gameOrder' },
        verdict: {
            // ★ v58：旧的 rim_ok（覆盖率 ≥0.75）退出裁决 —— 它是饱和量，而且会把"分离焰舌"判红
            arc_share_ok: rim.arcShare >= ARC_MIN,
            max_gap_ok: rim.maxGapDeg <= GAP_MAX_DEG,
            segments_ok: rim.segments >= SEG_MIN,
            face_ok: occ.ratio <= 0.10,
            face_pixel_ok: mFront.face <= 0.10,
            rim_visible_ok: mGame.rimVisible >= 0.75,
        },
    };
    out.status = Object.values(out.verdict).every(Boolean) ? 'PASS' : 'FAIL';

    const jsonPath = path.resolve(ROOT, args.out || 'build/art/crown-arc.json');
    fs.mkdirSync(path.dirname(jsonPath), { recursive: true });
    fs.writeFileSync(jsonPath, JSON.stringify(out, null, 2));
    const pngPath = path.resolve(ROOT, args.png || 'build/art/crown-arc.png');
    savePNG(pngPath, board.img);
    savePNG(path.resolve(ROOT, 'build/art/crown-arc-game.png'), gameImg);   // 实机顺序合成图（供 read_image 复核）
    // 火焰层单独一张（不带静态木干/日轮），便于看清冠形
    const flameOnly = renderLayers([...set.layers.filter((l) => l.name === 'flame' || l.name === 'goldflame'), proc], view, set.assetRoot);
    savePNG(path.resolve(ROOT, 'build/art/crown-arc-flameonly.png'), flameOnly.canvas.img);
    // 斜机位诊断（实机 art-04 同角度）：环抱白焰换个角度还成不成环
    const quarter = renderLayers(gameLayers, { ...view, yaw: -40, pitch: 10 }, set.assetRoot);
    savePNG(path.resolve(ROOT, 'build/art/crown-arc-quarter.png'), quarter.canvas.img);
    // 侧视诊断（yaw=−90）：弧环从侧面必须仍是一团火体，不能压成一条线
    const sideView = renderLayers(gameLayers, { ...view, yaw: -90, pitch: 0 }, set.assetRoot);
    savePNG(path.resolve(ROOT, 'build/art/crown-arc-side.png'), sideView.canvas.img);

    if (process.argv.includes('--json')) {
        console.log(JSON.stringify(out, null, 2));
    } else {
        console.log(`BODY=${tables.body.length} 片 TONGUES=${tables.tongues.length} 根  z 层 ${layers.length} 档（|z|≥2:${frontBack} |z|≤1:${midLayers}）`);
        console.log(`     副口径·盘缘覆盖率(几何，旧红线已作废) ${rim.coverage.toFixed(3)} (${rim.covered}/${rim.dirs} 方向)`);
        console.log(`[${out.verdict.arc_share_ok ? 'PASS' : 'FAIL'}] 最小弧长占比      ${rim.arcShare.toFixed(3)}  阈值 ≥${ARC_MIN}`);
        console.log(`[${out.verdict.max_gap_ok ? 'PASS' : 'FAIL'}] 最大无焰缺口角    ${rim.maxGapDeg}°  阈值 ≤${GAP_MAX_DEG}°`);
        console.log(`[${out.verdict.segments_ok ? 'PASS' : 'FAIL'}] 分离焰舌弧段数    ${rim.segments} 段（最短弧 ${rim.minArcDeg}°）  阈值 ≥${SEG_MIN}`);
        console.log(`[${out.verdict.face_ok ? 'PASS' : 'FAIL'}] 盘面被压(几何)    ${(occ.ratio * 100).toFixed(2)}%  （盘面前方焰瓣 ${occ.frontPetals} 片）  阈值 ≤10%`);
        console.log(`     像素复核·实机顺序  盘缘 ${mGame.rim.toFixed(3)} / 盘面 ${(mGame.face * 100).toFixed(2)}%（含盘面自身奶油色，仅参考）`);
        console.log(`[${out.verdict.face_pixel_ok ? 'PASS' : 'FAIL'}] 盘面被压(像素)    ${(mFront.face * 100).toFixed(2)}%（只看结构上位于盘面前的白焰：${mFront.whiteInFace}/${mFront.facePx}）  阈值 ≤10%`);
        console.log(`[${out.verdict.rim_visible_ok ? 'PASS' : 'FAIL'}] 可见环带覆盖率    ${mGame.rimVisible.toFixed(3)}（1.05~1.35R / 72 方向 / 像素口径）  阈值 ≥0.75`);
        console.log(`     实机同口径        embrace ${embraceWin.count} 片 / 跨度 ${embraceWin.span.toFixed(2)} 单位`);
        console.log(`status: ${out.status}`);
    }
    // v58：判据要当"门"用 —— FAIL 给非零退出码（需要 JSON 的调用方用 `|| true` 兜）
    process.exit(out.status === 'PASS' ? 0 : 1);
}

if (require.main === module) main();

// v58：给 envelope-profile.cjs 复用同一份"程序化焰"几何（单一来源，避免两套解析）
module.exports = { parseTables, layeredProcedural, petalPolys, aabb, embrace, rimCoverage, faceOcclusion, RIM_LO, RIM_HI };

'use strict';
/**
 * 模型自测量表 —— 每次改完几何都跑它，输出可对比的数值（也是"比例断言"的离线同口径）。
 *
 * 输出：
 *   - 每层几何包围盒（对元素 8 个角点做旋转后取包围盒，与实机烘焙口径一致）；
 *   - 整体 + 各层 的正视剪影剖面（12 段，按总高归一化）；
 *   - 关键比例：柄长/总高、刃身长/总高、最宽处高度比、日轮中心高度比、火冠占比。
 *
 * 用法：node tools/art/model-metrics.cjs [out=build/art/model-metrics.json]
 */
const fs = require('fs');
const path = require('path');
const { renderLayers, loadRenderSet, silhouetteProfile } = require('../render-model.cjs');
const { savePNG } = require('../png.cjs');
const { getPixel } = require('../png.cjs');

const ROOT = path.resolve(__dirname, '../..');
const args = {};
for (const a of process.argv.slice(2)) { const i = a.indexOf('='); if (i > 0) args[a.slice(0, i)] = a.slice(i + 1); }

const rad = (d) => (d * Math.PI) / 180;
function rotAxis(v, axis, angleDeg, origin) {
    const p = [v[0] - origin[0], v[1] - origin[1], v[2] - origin[2]];
    const a = rad(angleDeg), c = Math.cos(a), s = Math.sin(a);
    let r;
    if (axis === 'x') r = [p[0], p[1] * c - p[2] * s, p[1] * s + p[2] * c];
    else if (axis === 'y') r = [p[0] * c + p[2] * s, p[1], -p[0] * s + p[2] * c];
    else r = [p[0] * c - p[1] * s, p[0] * s + p[1] * c, p[2]];
    return [r[0] + origin[0], r[1] + origin[1], r[2] + origin[2]];
}

/** 一个 element 旋转后的 AABB。★ v66：mesh 元素（quads）按顶点直接算。 */
function elementBounds(el) {
    if (el.quads) {
        const lo = [1e9, 1e9, 1e9], hi = [-1e9, -1e9, -1e9];
        for (const q of el.quads) for (const v of q.verts) for (let i = 0; i < 3; i++) {
            lo[i] = Math.min(lo[i], v[i]); hi[i] = Math.max(hi[i], v[i]);
        }
        return { lo, hi };
    }
    const rot = el.rotation;
    let lo = [1e9, 1e9, 1e9], hi = [-1e9, -1e9, -1e9];
    for (const x of [el.from[0], el.to[0]]) {
        for (const y of [el.from[1], el.to[1]]) {
            for (const z of [el.from[2], el.to[2]]) {
                const p = rot ? rotAxis([x, y, z], rot.axis || 'y', rot.angle || 0, rot.origin || [0, 0, 0]) : [x, y, z];
                for (let i = 0; i < 3; i++) { lo[i] = Math.min(lo[i], p[i]); hi[i] = Math.max(hi[i], p[i]); }
            }
        }
    }
    return { lo, hi };
}

function layerBounds(json) {
    let lo = [1e9, 1e9, 1e9], hi = [-1e9, -1e9, -1e9];
    for (const el of json.elements || []) {
        const b = elementBounds(el);
        for (let i = 0; i < 3; i++) { lo[i] = Math.min(lo[i], b.lo[i]); hi[i] = Math.max(hi[i], b.hi[i]); }
    }
    return { lo: lo.map((v) => +v.toFixed(3)), hi: hi.map((v) => +v.toFixed(3)) };
}

function maskProfile(img, bands, threshold = 24) {
    // 与 render-model.silhouetteProfile 同口径，但额外给出"沿高度 5% 步长的绝对宽度（模型单位）"
    const base = silhouetteProfile(img, bands, threshold);
    let minX = 1e9, maxX = -1e9, minY = 1e9, maxY = -1e9;
    for (let y = 0; y < img.height; y++) {
        for (let x = 0; x < img.width; x++) {
            if (getPixel(img, x, y)[3] > threshold) {
                if (x < minX) minX = x; if (x > maxX) maxX = x;
                if (y < minY) minY = y; if (y > maxY) maxY = y;
            }
        }
    }
    if (minX > maxX) return base;
    const H = maxY - minY + 1;
    const absolute = [];
    for (let i = 0; i <= 20; i++) {
        const y = Math.min(maxY, minY + Math.round((i / 20) * (H - 1)));
        let lo = 1e9, hi = -1e9;
        for (let x = 0; x < img.width; x++) if (getPixel(img, x, y)[3] > threshold) { if (x < lo) lo = x; if (x > hi) hi = x; }
        absolute.push({ pct: +(i / 20).toFixed(2), spanPx: hi >= lo ? hi - lo + 1 : 0 });
    }
    return { ...base, absoluteSpans: absolute };
}


/**
 * v41/v50：把 Java 里的**动态火**（BladeFlameEffect.BODY 火体 + TONGUES 尖塔焰丝）合成成一个
 * 临时模型层，让离线剪影/剖面把动态部分一起量进去（离线只看静态 JSON 会漏掉整个火冠）。
 */
function proceduralLayer() {
    const src = fs.readFileSync(path.join(ROOT, 'src/main/java/com/wanyeyouri/client/BladeFlameEffect.java'), 'utf8');
    const els = [];
    const block = (marker) => {
        const from = src.indexOf(marker + ' = {');
        return from < 0 ? '' : src.slice(from, src.indexOf('};', from));
    };
    // ★ v62：行解析改成"≥n 个有限数"（与 crown-arc.parseTables 同口径）——
    //   固定 n 的旧正则在表里加字段后**静默匹配不到**（TONGUES 加外倾角那次就是），
    //   属于 R48 那类"离线量到另一个形状"的盲区，必须一次修死。
    const rows = (text, n) => [...text.matchAll(/\{([^{}]*)\}/g)]
        .map((m) => m[1].split(',').map((s) => Number(s.trim().replace(/[fF]$/, ''))))
        .filter((r) => r.length >= n && r.every((v) => Number.isFinite(v)));

    // ① 火体 BODY：{x, 基座y, 径向厚w, 切向长h, 相位, z 层, 倾角} —— v53：焰瓣是**绕基点旋转的矩形**
    //    （v53 前是 6 字段、x-y 面竖直片；v53 起第 7 字段是倾角，tilt=θ 即"沿盘缘铺的弧"），
    //    必须与 BladeFlameEffect.drawBody 同构 —— 否则离线剪影/侧视量到的和实机不是同一件事。
    rows(block('BODY'), 7).forEach((b) => {
        const [x, y, w, h] = b;
        const z = b[5], tilt = b[6];
        const rotation = { axis: 'z', angle: +tilt.toFixed(3), origin: [+x.toFixed(3), +y.toFixed(3), +z.toFixed(3)] };
        const plate = { north: { uv: [0, 0, 16, 16], texture: '#procflame' }, south: { uv: [0, 0, 16, 16], texture: '#procflame' } };
        const cross = { east: { uv: [0, 0, 16, 16], texture: '#procflame' }, west: { uv: [0, 0, 16, 16], texture: '#procflame' } };
        // ★ v58 修根因（与 crown-arc.layeredProcedural 同源）：主面给**未旋转**矩形，渲染器会绕 origin 转一次。
        //   旧写法给"旋转后四角的 AABB" ⇒ 二次旋转，量到的剪影与 BladeFlameEffect.drawBody 不同构。
        els.push({
            from: [+(x - w / 2).toFixed(3), +y.toFixed(3), +(z - 0.05).toFixed(3)],
            to: [+(x + w / 2).toFixed(3), +(y + h).toFixed(3), +(z + 0.05).toFixed(3)],
            rotation, faces: plate,
        });
        els.push({
            from: [+(x - 0.05).toFixed(3), +y.toFixed(3), +(z - w * 0.42).toFixed(3)],
            to: [+(x + 0.05).toFixed(3), +(y + h).toFixed(3), +(z + w * 0.42).toFixed(3)],
            rotation, faces: cross,
        });
    });
    // ② 尖塔焰丝 TONGUES：{x, 基座y, 长度, 宽度, 相位[, 外倾角]}（v62 起第 6 字段可选）
    rows(block('TONGUES'), 5).forEach((t, i) => {
        const [x, y, len, w] = t;
        const lean = t.length > 5 ? t[5] : 0;                 // 正 = 尖端朝 +x；与 drawTongue 同构
        const zOff = y < 24.0 ? (i % 2 === 0 ? -2.0 : 2.0) : 0.0;
        const rotation = lean ? { axis: 'z', angle: +(-lean).toFixed(3), origin: [+x.toFixed(3), +y.toFixed(3), +zOff.toFixed(3)] } : undefined;
        els.push({
            from: [+(x - w / 2).toFixed(3), y, zOff - 0.16], to: [+(x + w / 2).toFixed(3), y + len, zOff + 0.16],
            rotation,
            faces: { north: { uv: [0, 0, 16, 16], texture: '#procflame' }, south: { uv: [0, 0, 16, 16], texture: '#procflame' } },
        });
    });
    const file = path.join(ROOT, 'build/art/procedural-flame.json');
    fs.mkdirSync(path.dirname(file), { recursive: true });
    // ★ 贴图 key 必须与 faces 里的 '#procflame' 一致：不一致时 textureForModel 返回 null，
    //   隔离渲染会把焰瓣画成**实心纯白块**（剪影口径不受影响，但"看图判形"会被带偏 —— v53 修）。
    fs.writeFileSync(file, JSON.stringify({ textures: { procflame: 'wanyeyouri:item/blade/flame_dyn' }, elements: els }));
    return { name: 'procflame', model: path.relative(ROOT, file), shading: 'emissive', alpha: 'cutout' };
}

function main() {
    const set = loadRenderSet(path.join(ROOT, 'tools/art/render-set.json'));
    // v41：剪影/包围盒要把程序化焰舌算进去
    const setWithProc = { ...set, layers: [...set.layers, proceduralLayer()] };
    const view = { label: 'METRIC', yaw: 0, pitch: 0, width: 400, height: 620, scale: 10, pivot: [0, 13, 0], background: [0, 0, 0, 0] };
    const side = { ...view, yaw: -90 };
    const { canvas } = renderLayers(setWithProc.layers, view, set.assetRoot);
    savePNG(path.join(ROOT, 'build/art/blade-front-proc.png'), canvas.img);  // v41：含程序化焰舌的度量图
    // v47：专项度量图也并入程序化层（否则 Java 侧的收放量不到）
    const crownSel = ['flame', 'goldflame', 'sun', 'procflame'];
    const trunkSel = ['core', 'ink', 'trunk', 'vein'];
    savePNG(path.join(ROOT, 'build/art/crown-proc.png'),
        renderLayers(setWithProc.layers.filter((l) => crownSel.includes(l.name)), view, set.assetRoot).canvas.img);
    savePNG(path.join(ROOT, 'build/art/trunk-proc.png'),
        renderLayers(setWithProc.layers.filter((l) => trunkSel.includes(l.name)), view, set.assetRoot).canvas.img);
    const { canvas: sideCanvas } = renderLayers(setWithProc.layers, side, set.assetRoot);

    // ★ v66：**修"离线判据吃陈旧渲染"** —— `build/art/v57-column-hi.png` / `-novein.png` 是
    //   `ref-criteria.cjs` 的 `ink_crack_profile`（墨裂走向/密度）与 `vein_wrap`（脉络可见覆盖）
    //   的"我方"侧输入，但**没有任何工具产出它们**：仓库里那张是 09-25 的旧图（v57 时代），
    //   之后 v58~v65 的几何改动全都没进这两条判据 —— 典型的 R48（判据量的是另一个形状）。
    //   现在由这里按**当前** render-set 每次重画（同一机位：正视、柱体窗口、透明底）。
    //   ★ 而且**窗口必须与判据的参考侧同口径**（这是上一版 09-25 图更隐蔽的错）：
    //     `ink_crack_profile` 的参考窗口 = crop-07 的"纯熔柱"（y≥40% 那一段，没有护手/枝根爆），
    //     所以"我方"必须取**柱体本体窗口**（y 8~26.5，避开 y<8 的断枝爆/焦黑环）；
    //     `vein_wrap` 的参考窗口 = crop-10 的**握把特写**，所以另给一对握把窗口（y −9~5）。
    //     —— 以前一张图应付两条不同窗口的判据，"看我方"的数和参考根本不是同一段。
    const views = {
        column: { label: 'COL', yaw: 0, pitch: 0, width: 260, height: 470, scale: 24, pivot: [0, 17.25, 0], background: [0, 0, 0, 0] },
        grip: { label: 'GRIP', yaw: 0, pitch: 0, width: 260, height: 470, scale: 52, pivot: [0, -2, 0], background: [0, 0, 0, 0] },
    };
    for (const [id, v] of Object.entries(views)) {
        savePNG(path.join(ROOT, `build/art/v57-${id}-hi.png`),
            renderLayers(setWithProc.layers, v, set.assetRoot).canvas.img);
        savePNG(path.join(ROOT, `build/art/v57-${id}-novein.png`),
            renderLayers(setWithProc.layers.filter((l) => l.name !== 'vein'), v, set.assetRoot).canvas.img);
    }

    const layers = {};
    for (const l of set.layers) {
        const json = JSON.parse(fs.readFileSync(path.join(ROOT, l.model), 'utf8'));
        const single = renderLayers([l], view, set.assetRoot);
        layers[l.name] = {
            elements: (json.elements || []).length,
            bounds: layerBounds(json),
            profile: silhouetteProfile(single.canvas.img, 12),
        };
    }

    const total = silhouetteProfile(canvas.img, 12);
    // 像素 → 模型单位（scale=10）
    const scale = view.scale;
    const px2u = (v) => +(v / scale).toFixed(2);
    const heightUnits = total.empty ? 0 : px2u(total.height);
    const widthUnits = total.empty ? 0 : px2u(total.width);

    const core = layers.core;
    const flame = layers.flame;
    const sun = layers.sun;
    const trunk = layers.trunk;
    const gold = layers.goldflame;
    const coreLen = core ? core.bounds.hi[1] - core.bounds.lo[1] : 0;
    const trunkLen = trunk ? trunk.bounds.hi[1] - trunk.bounds.lo[1] : 0;
    const crownTop = Math.max(flame ? flame.bounds.hi[1] : 0, gold ? gold.bounds.hi[1] : 0);
    const crownBottom = Math.min(flame ? flame.bounds.lo[1] : 1e9, gold ? gold.bounds.lo[1] : 1e9);
    const topY = Math.max(crownTop, core ? core.bounds.hi[1] : 0, sun ? sun.bounds.hi[1] : 0);
    const bottomY = Math.min(trunk ? trunk.bounds.lo[1] : 0, 0);

    // v50：武器本体口径 —— 与参考同结构的"手（y=0）→ 视觉顶尖（含程序化焰舌）"12 段剖面。
    // 参考侧由 tools/art/ref-weapon-profile.cjs 用同一口径（每段平均跨度 ÷ 该段自身高度）量出。
    const { bandProfileRange } = require('./silhouette-metric.cjs');
    const procJson = JSON.parse(fs.readFileSync(path.join(ROOT, 'build/art/procedural-flame.json'), 'utf8'));
    const procTopY = Math.max(...procJson.elements.map((el) => el.to[1]));
    const viewPivotY = view.pivot[1];
    const pyOf = (y) => view.height / 2 - (y - viewPivotY) * view.scale;
    const visualTopY = Math.max(topY, procTopY);
    const handToTip = bandProfileRange(canvas.img, pyOf(visualTopY), pyOf(0), 12);

    const report = {
        generated: new Date().toISOString(),
        scalePxPerUnit: scale,
        total: {
            heightUnits, widthUnits, aspectWidthOverHeight: +(widthUnits / heightUnits).toFixed(3),
            profile: total.profile, absoluteSpans: total.absoluteSpans,
            widestPctFromTop: +(total.profile.indexOf(Math.max(...total.profile)) / 12 + 1 / 24).toFixed(3),
        },
        sideWidthUnits: sideCanvas ? px2u(silhouetteProfile(sideCanvas.img, 12).width) : null,
        handToTip: {
            topModelY: +visualTopY.toFixed(2), bottomModelY: 0,
            lengthUnits: +visualTopY.toFixed(2),
            aspectWidthOverLength: +(widthUnits / visualTopY).toFixed(4),
            profile: handToTip.profile,
        },
        landmarks: {
            bottomY: +bottomY.toFixed(2), topY: +topY.toFixed(2), totalY: +(topY - bottomY).toFixed(2),
            gripTop: null, gripBottom: null,
            coreBottom: core ? core.bounds.lo[1] : null, coreTop: core ? core.bounds.hi[1] : null,
            coreLenPctOfTotal: +((coreLen / (topY - bottomY)) * 100).toFixed(1),
            trunkLenPctOfTotal: +((trunkLen / (topY - bottomY)) * 100).toFixed(1),
            sunCenterY: sun ? +((sun.bounds.lo[1] + sun.bounds.hi[1]) / 2).toFixed(2) : null,
            sunDiameter: sun ? +(sun.bounds.hi[0] - sun.bounds.lo[0]).toFixed(2) : null,
            sunCenterPctFromTop: sun ? +(((topY - (sun.bounds.lo[1] + sun.bounds.hi[1]) / 2) / (topY - bottomY)) * 100).toFixed(1) : null,
            crownBottom: +crownBottom.toFixed(2), crownTop: +crownTop.toFixed(2),
            crownLenPctOfTotal: +(((crownTop - crownBottom) / (topY - bottomY)) * 100).toFixed(1),
            crownMaxHalfWidth: Math.max(
                flame ? Math.max(Math.abs(flame.bounds.lo[0]), flame.bounds.hi[0]) : 0,
                gold ? Math.max(Math.abs(gold.bounds.lo[0]), gold.bounds.hi[0]) : 0,
            ),
            coreMaxHalfWidth: core ? Math.max(-core.bounds.lo[0], core.bounds.hi[0]) : null,
        },
        layers,
    };
    const out = path.resolve(ROOT, args.out || 'build/art/model-metrics.json');
    fs.mkdirSync(path.dirname(out), { recursive: true });
    fs.writeFileSync(out, JSON.stringify(report, null, 2));
    console.log(JSON.stringify({
        out: args.out || 'build/art/model-metrics.json',
        heightUnits, widthUnits,
        aspect: report.total.aspectWidthOverHeight,
        widestPctFromTop: report.total.widestPctFromTop,
        profile: report.total.profile,
        handToTip: report.handToTip,
        landmarks: report.landmarks,
        perLayerBounds: Object.fromEntries(Object.entries(layers).map(([k, v]) => [k, [v.bounds.lo, v.bounds.hi]])),
    }, null, 2));
}

main();

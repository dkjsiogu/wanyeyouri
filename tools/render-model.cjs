'use strict';
/**
 * Minecraft Java 版 JSON 模型 → PNG 离线渲染器（零依赖）。
 *
 * 为什么要有它：美术迭代的主循环必须是"秒级出图 + 看图"，而不是每次等 90 秒启动客户端。
 * 它按原版 FaceBakery 的面/UV 规则（Minecraft Wiki 模型格式）与面明暗系数
 * （上 1.0 / 南北 0.8 / 东西 0.6 / 下 0.5）做正交渲染 + Z 缓冲，贴图最近邻采样。
 *
 * 用法：
 *   node tools/render-model.cjs sheet=<输出png> set=<render-set.json>
 *   node tools/render-model.cjs view=<输出png> set=<render-set.json> viewName=front scale=18
 *   node tools/render-model.cjs selftest=<输出png>
 *
 * 渲染集（render-set.json）：
 *   { "views": [...], "layers": [ {"name","model","shading":"world|emissive","alpha":"cutout|blend",
 *                                  "tint":[r,g,b], "opacity":1.0, "rot":[yaw,pitch,roll] } ] }
 */
const fs = require('fs');
const path = require('path');
const { decodePNG, newImage, getPixel, setPixel, savePNG } = require('./png.cjs');

const ROOT = path.resolve(__dirname, '..');

// ---------------------------------------------------------------- 向量工具
const rad = (deg) => (deg * Math.PI) / 180;

function rotateAxis(v, axis, angleDeg, origin) {
    const p = [v[0] - origin[0], v[1] - origin[1], v[2] - origin[2]];
    const a = rad(angleDeg);
    const c = Math.cos(a), s = Math.sin(a);
    let r;
    if (axis === 'x') r = [p[0], p[1] * c - p[2] * s, p[1] * s + p[2] * c];
    else if (axis === 'y') r = [p[0] * c + p[2] * s, p[1], -p[0] * s + p[2] * c];
    else r = [p[0] * c - p[1] * s, p[0] * s + p[1] * c, p[2]];
    return [r[0] + origin[0], r[1] + origin[1], r[2] + origin[2]];
}

function rotateEuler(v, yaw, pitch, roll, origin = [0, 0, 0]) {
    let p = [v[0] - origin[0], v[1] - origin[1], v[2] - origin[2]];
    const apply = (axis, angleDeg) => {
        const a = rad(angleDeg);
        const c = Math.cos(a), s = Math.sin(a);
        if (axis === 'y') p = [p[0] * c + p[2] * s, p[1], -p[0] * s + p[2] * c];
        else if (axis === 'x') p = [p[0], p[1] * c - p[2] * s, p[1] * s + p[2] * c];
        else p = [p[0] * c - p[1] * s, p[0] * s + p[1] * c, p[2]];
    };
    apply('y', yaw); apply('x', pitch); apply('z', roll);
    return [p[0] + origin[0], p[1] + origin[1], p[2] + origin[2]];
}

// ---------------------------------------------------------------- 原版面规则
// 每个方向：4 个顶点（以 from/to 的哪个角） + 对应 uv 角（u1/v1 = 贴图左上）
// 规则与 Minecraft Wiki「Model」页 / FaceBakery 一致。
const FACE_DEFS = {
    down:  { brightness: 0.5, corners: [[0, 0, 1], [1, 0, 1], [1, 0, 0], [0, 0, 0]], uv: [[0, 0], [1, 0], [1, 1], [0, 1]] },
    up:    { brightness: 1.0, corners: [[0, 1, 0], [1, 1, 0], [1, 1, 1], [0, 1, 1]], uv: [[0, 1], [1, 1], [1, 0], [0, 0]] },
    north: { brightness: 0.8, corners: [[1, 1, 0], [0, 1, 0], [0, 0, 0], [1, 0, 0]], uv: [[0, 0], [1, 0], [1, 1], [0, 1]] },
    south: { brightness: 0.8, corners: [[0, 1, 1], [1, 1, 1], [1, 0, 1], [0, 0, 1]], uv: [[0, 0], [1, 0], [1, 1], [0, 1]] },
    west:  { brightness: 0.6, corners: [[0, 1, 1], [0, 1, 0], [0, 0, 0], [0, 0, 1]], uv: [[0, 0], [1, 0], [1, 1], [0, 1]] },
    east:  { brightness: 0.6, corners: [[1, 1, 0], [1, 1, 1], [1, 0, 1], [1, 0, 0]], uv: [[0, 0], [1, 0], [1, 1], [0, 1]] },
};

function faceVertex(def, from, to, i) {
    const c = def.corners[i];
    return [
        c[0] ? to[0] : from[0],
        c[1] ? to[1] : from[1],
        c[2] ? to[2] : from[2],
    ];
}

function rotateUV(i, rotation, uv) {
    const [u, v] = uv;
    if (rotation === 90) return [v, 1 - u];
    if (rotation === 180) return [1 - u, 1 - v];
    if (rotation === 270) return [1 - v, u];
    return [u, v];
}

// ---------------------------------------------------------------- 模型解析
function loadModel(modelPath) {
    const json = JSON.parse(fs.readFileSync(modelPath, 'utf8'));
    const textures = {};
    for (const [k, v] of Object.entries(json.textures || {})) {
        if (typeof v === 'string' && !v.startsWith('#')) textures[k] = v;
    }
    return { json, textures, dir: path.dirname(modelPath) };
}

function textureForModel(model, ref, assetRoot) {
    if (!ref) return null;
    let ns = 'wanyeyouri';
    let rel = ref;
    if (rel.includes(':')) {
        const parts = rel.split(':');
        ns = parts[0];
        rel = parts[1];
    }
    const candidates = [
        path.join(assetRoot, ns, 'textures', rel + '.png'),
        path.join(assetRoot, 'wanyeyouri', 'textures', rel + '.png'),
        path.join(model.dir, rel + '.png'),
    ];
    for (const c of candidates) if (fs.existsSync(c)) return decodePNG(c);
    return null;
}

// ---------------------------------------------------------------- 光栅化
class Canvas {
    constructor(width, height, bg) {
        this.width = width;
        this.height = height;
        this.img = newImage(width, height, bg);
        this.zbuf = new Float32Array(width * height).fill(-Infinity);
    }
}

function renderLayers(layers, view, assetRoot) {
    const canvas = new Canvas(view.width, view.height, view.background || [0, 0, 0, 0]);
    const scale = view.scale;
    const cx = view.width / 2 + (view.offsetX || 0);
    const cy = view.height / 2 + (view.offsetY || 0);

    const pivot = view.pivot || [0, 0, 0];
    const project = (v) => {
        const r = rotateEuler(v, view.yaw || 0, view.pitch || 0, 0, pivot);
        return [cx + (r[0] - pivot[0]) * scale, cy - (r[1] - pivot[1]) * scale, r[2]];
    };

    const stats = { faces: 0, drawn: 0, culled: 0, min: [1e9, 1e9, 1e9], max: [-1e9, -1e9, -1e9] };

    for (const layer of layers) {
        const model = loadModel(path.join(ROOT, layer.model));
        const nsRoot = layer.nsRoot ? path.join(ROOT, layer.nsRoot) : assetRoot;
        const tint = layer.tint || [255, 255, 255];
        const opacity = layer.opacity == null ? 1 : layer.opacity;
        const emissive = layer.shading === 'emissive';
        const cutout = (layer.alpha || 'cutout') === 'cutout';
        const layerRot = layer.rot || [0, 0, 0];

        for (const element of model.json.elements || []) {
            const from = element.from, to = element.to;
            const rot = element.rotation;
            const xf = (v) => {
                let p = v;
                if (rot) p = rotateAxis(p, rot.axis || 'y', rot.angle || 0, rot.origin || [0, 0, 0]);
                if (layerRot[0] || layerRot[1] || layerRot[2]) p = rotateEuler(p, layerRot[0], layerRot[1], layerRot[2], layer.pivot || [0, 0, 0]);
                return p;
            };
            // ★ v66：**mesh 元素**（有机曲面外壳：放样网格的任意四边形）。
            //   与盒体元素同一套投影/贴图/深度路径 —— 只是顶点由生成器给死（与 Java BladeOrganicShell 同公式）。
            if (element.quads) {
                const texRef = element.texture && element.texture.startsWith('#')
                    ? model.textures[element.texture.slice(1)] : element.texture;
                const tex = textureForModel(model, texRef, nsRoot);
                for (const q of element.quads) {
                    stats.faces++;
                    const verts = [], uvs = [];
                    for (let i = 0; i < 4; i++) {
                        const p = xf(q.verts[i]);
                        verts.push(project(p));
                        const uvq = q.uv[i];
                        uvs.push(tex ? [uvq[0] * tex.width, uvq[1] * tex.height, tex] : [uvq[0], uvq[1], null]);
                    }
                    rasterizeFace(canvas, verts, uvs, tint, opacity, cutout, emissive ? 1.0 : 1.0, stats, layer.animFrame || 0, layer.animFrameHeight || 32);
                }
                continue;
            }
            for (const [dir, def] of Object.entries(FACE_DEFS)) {
                const face = element.faces && element.faces[dir];
                if (!face) continue;
                stats.faces++;
                const texRef = face.texture && face.texture.startsWith('#') ? model.textures[face.texture.slice(1)] : face.texture;
                const tex = textureForModel(model, texRef, nsRoot);
                // v50：模型 uv 是原版口径（0..16 单位），离线渲染要换回贴图像素再采样
                const uvRaw = face.uv || [0, 0, 16, 16];
                    // ★ 动画条带（flame/gold 32x192）：模型 uv 的 v 只覆盖**单帧**，
                    //   换算要用帧高，帧偏移交给 rasterizeFace。
                    const frameH = layer.animFrameHeight || (tex ? tex.height : 16);
                const uvRect = tex
                    ? [uvRaw[0] * tex.width / 16, uvRaw[1] * frameH / 16, uvRaw[2] * tex.width / 16, uvRaw[3] * frameH / 16]
                    : uvRaw;
                const verts = [];
                const uvs = [];
                for (let i = 0; i < 4; i++) {
                    verts.push(project(xf(faceVertex(def, from, to, i))));
                    const ruv = rotateUV(i, face.rotation || 0, def.uv[i]);
                    const u = uvRect[0] + ruv[0] * (uvRect[2] - uvRect[0]);
                    const v = uvRect[1] + ruv[1] * (uvRect[3] - uvRect[1]);
                    uvs.push([u, v, tex]);
                }
                const brightness = emissive ? 1.0 : def.brightness;
                rasterizeFace(canvas, verts, uvs, tint, opacity, cutout, brightness, stats, layer.animFrame || 0, layer.animFrameHeight || 32);
            }
        }
    }
    return { canvas, stats };
}

function rasterizeFace(canvas, verts, uvs, tint, opacity, cutout, brightness, stats, layerAnimFrame = 0, layerAnimHeight = 32) {
    // 拆成两个三角形 (0,1,2) (0,2,3)
    for (const tri of [[0, 1, 2], [0, 2, 3]]) {
        const [a, b, c] = tri.map((i) => verts[i]);
        const [ta, tb, tc] = tri.map((i) => uvs[i]);
        const minX = Math.max(0, Math.floor(Math.min(a[0], b[0], c[0])));
        const maxX = Math.min(canvas.width - 1, Math.ceil(Math.max(a[0], b[0], c[0])));
        const minY = Math.max(0, Math.floor(Math.min(a[1], b[1], c[1])));
        const maxY = Math.min(canvas.height - 1, Math.ceil(Math.max(a[1], b[1], c[1])));
        const area = (b[0] - a[0]) * (c[1] - a[1]) - (c[0] - a[0]) * (b[1] - a[1]);
        if (Math.abs(area) < 1e-9) continue;
        for (let y = minY; y <= maxY; y++) {
            for (let x = minX; x <= maxX; x++) {
                const px = x + 0.5, py = y + 0.5;
                let w0 = ((b[0] - a[0]) * (py - a[1]) - (px - a[0]) * (b[1] - a[1])) / area;
                let w1 = ((px - a[0]) * (c[1] - a[1]) - (c[0] - a[0]) * (py - a[1])) / area;
                const w2 = 1 - w0 - w1;
                // 重心坐标：w0 = γ(顶点2)、w1 = β(顶点1)、w2 = α(顶点0)
                const l0 = w2, l1 = w1, l2 = w0;
                if (l0 < -1e-6 || l1 < -1e-6 || l2 < -1e-6) continue;
                const depth = l0 * a[2] + l1 * b[2] + l2 * c[2];
                const idx = y * canvas.width + x;
                if (depth <= canvas.zbuf[idx]) continue;
                const u = l0 * ta[0] + l1 * tb[0] + l2 * tc[0];
                const v = l0 * ta[1] + l1 * tb[1] + l2 * tc[1];
                const tex = ta[2];
                let rgba = [255, 255, 255, 255];
                if (tex) {
                    const tx = Math.min(tex.width - 1, Math.max(0, Math.floor(u)));
                    const frameOffset = layerAnimFrame * (layerAnimHeight || 32);
                    const ty = Math.min(tex.height - 1, Math.max(0, Math.floor(v) + frameOffset));
                    rgba = getPixel(tex, tx, ty);
                }
                if (cutout && rgba[3] < 128) continue;
                if (rgba[3] <= 0) continue;
                const r = Math.min(255, Math.round((rgba[0] * tint[0] / 255) * brightness));
                const g = Math.min(255, Math.round((rgba[1] * tint[1] / 255) * brightness));
                const bl = Math.min(255, Math.round((rgba[2] * tint[2] / 255) * brightness));
                const alpha = (rgba[3] / 255) * opacity;
                canvas.zbuf[idx] = depth;
                if (!cutout && alpha < 0.999) {
                    const dst = getPixel(canvas.img, x, y);
                    const da = dst[3] / 255;
                    const outA = alpha + da * (1 - alpha);
                    if (outA <= 0) continue;
                    setPixel(canvas.img, x, y, [
                        Math.round((r * alpha + dst[0] * da * (1 - alpha)) / outA),
                        Math.round((g * alpha + dst[1] * da * (1 - alpha)) / outA),
                        Math.round((bl * alpha + dst[2] * da * (1 - alpha)) / outA),
                        Math.round(outA * 255),
                    ]);
                } else {
                    setPixel(canvas.img, x, y, [r, g, bl, Math.round(alpha * 255)]);
                }
                stats.drawn++;
                const wp = [x, y];
                stats.min[0] = Math.min(stats.min[0], wp[0]);
                stats.min[1] = Math.min(stats.min[1], wp[1]);
                stats.max[0] = Math.max(stats.max[0], wp[0]);
                stats.max[1] = Math.max(stats.max[1], wp[1]);
            }
        }
    }
}

// ---------------------------------------------------------------- 3x5 标签字体
const FONT = {
    A: ['010', '101', '111', '101', '101'], B: ['110', '101', '110', '101', '110'],
    C: ['011', '100', '100', '100', '011'], D: ['110', '101', '101', '101', '110'],
    E: ['111', '100', '110', '100', '111'], F: ['111', '100', '110', '100', '100'],
    G: ['011', '100', '101', '101', '011'], H: ['101', '101', '111', '101', '101'],
    I: ['111', '010', '010', '010', '111'], J: ['001', '001', '001', '101', '010'],
    K: ['101', '101', '110', '101', '101'], L: ['100', '100', '100', '100', '111'],
    M: ['101', '111', '111', '101', '101'], N: ['101', '111', '111', '111', '101'],
    O: ['010', '101', '101', '101', '010'], P: ['110', '101', '110', '100', '100'],
    Q: ['010', '101', '101', '110', '011'], R: ['110', '101', '110', '101', '101'],
    S: ['011', '100', '010', '001', '110'], T: ['111', '010', '010', '010', '010'],
    U: ['101', '101', '101', '101', '011'], V: ['101', '101', '101', '101', '010'],
    W: ['101', '101', '111', '111', '101'], X: ['101', '101', '010', '101', '101'],
    Y: ['101', '101', '010', '010', '010'], Z: ['111', '001', '010', '100', '111'],
    0: ['111', '101', '101', '101', '111'], 1: ['010', '110', '010', '010', '111'],
    2: ['111', '001', '111', '100', '111'], 3: ['111', '001', '111', '001', '111'],
    4: ['101', '101', '111', '001', '001'], 5: ['111', '100', '111', '001', '111'],
    6: ['111', '100', '111', '101', '111'], 7: ['111', '001', '010', '010', '010'],
    8: ['111', '101', '111', '101', '111'], 9: ['111', '101', '111', '001', '111'],
    '-': ['000', '000', '111', '000', '000'], '.': ['000', '000', '000', '000', '010'],
    '/': ['001', '001', '010', '100', '100'], ':': ['000', '010', '000', '010', '000'],
    ' ': ['000', '000', '000', '000', '000'],
};

function drawText(img, text, x0, y0, color = [255, 255, 255, 255], scale = 1) {
    let x = x0;
    for (const chRaw of text.toUpperCase()) {
        const glyph = FONT[chRaw] || FONT[' '];
        for (let ry = 0; ry < 5; ry++) {
            for (let rx = 0; rx < 3; rx++) {
                if (glyph[ry][rx] !== '1') continue;
                for (let sy = 0; sy < scale; sy++) {
                    for (let sx = 0; sx < scale; sx++) {
                        setPixel(img, x + rx * scale + sx, y0 + ry * scale + sy, color);
                    }
                }
            }
        }
        x += 4 * scale;
    }
}

// ---------------------------------------------------------------- 场景装配
function loadRenderSet(setPath) {
    const set = JSON.parse(fs.readFileSync(setPath, 'utf8'));
    return set;
}

function renderSingle(set, view, out) {
    const { canvas, stats } = renderLayers(set.layers, view, set.assetRoot);
    // label=0 时不画左上角标签 —— 否则 measure-silhouette 的 alpha 掩膜会把文字当成前景（假偏差）
    if (view.label && !global.__RENDER_NO_LABEL) drawText(canvas.img, view.label, 4, 4, [255, 255, 255, 200], 1);
    savePNG(out, canvas.img);
    return { canvas, stats };
}

function renderSheet(set, out, scaleFactor = 1) {
    const views = set.views;
    const cols = set.sheetCols || 4;
    const rows = Math.ceil(views.length / cols);
    const cw = Math.round(views[0].width * scaleFactor);
    const ch = Math.round(views[0].height * scaleFactor);
    const sheet = newImage(cols * cw, rows * ch, [18, 18, 22, 255]);
    const metrics = [];
    views.forEach((view, i) => {
        const v = { ...view, width: cw, height: ch, scale: view.scale * scaleFactor };
        const { canvas, stats } = renderLayers(set.layers, v, set.assetRoot);
        const gx = (i % cols) * cw;
        const gy = Math.floor(i / cols) * ch;
        for (let y = 0; y < ch; y++) {
            for (let x = 0; x < cw; x++) {
                const px = getPixel(canvas.img, x, y);
                if (px[3] === 0) continue;
                const dx = gx + x, dy = gy + y;
                const dst = getPixel(sheet, dx, dy);
                const a = px[3] / 255;
                setPixel(sheet, dx, dy, [
                    Math.round(px[0] * a + dst[0] * (1 - a)),
                    Math.round(px[1] * a + dst[1] * (1 - a)),
                    Math.round(px[2] * a + dst[2] * (1 - a)),
                    255,
                ]);
            }
        }
        drawText(sheet, view.label || `VIEW${i}`, gx + 4, gy + 4, [180, 220, 255, 255], 1);
        metrics.push({ label: view.label, bbox: [stats.min[0], stats.min[1], stats.max[0], stats.max[1]], drawn: stats.drawn });
    });
    savePNG(out, sheet);
    return { sheet, metrics };
}

/** 剪影宽度剖面：沿模型 Y 轴 N 段统计覆盖像素的 X 跨度，用于和参考图做数值比对。 */
function silhouetteProfile(img, bands = 12, alphaThreshold = 24) {
    let minX = 1e9, maxX = -1e9, minY = 1e9, maxY = -1e9;
    for (let y = 0; y < img.height; y++) {
        for (let x = 0; x < img.width; x++) {
            if (getPixel(img, x, y)[3] > alphaThreshold) {
                if (x < minX) minX = x; if (x > maxX) maxX = x;
                if (y < minY) minY = y; if (y > maxY) maxY = y;
            }
        }
    }
    if (minX > maxX) return { empty: true };
    const h = maxY - minY + 1;
    const profile = [];
    for (let b = 0; b < bands; b++) {
        const y0 = Math.round(minY + (b * h) / bands);
        const y1 = Math.round(minY + ((b + 1) * h) / bands) - 1;
        let bw = 0, count = 0;
        for (let y = y0; y <= y1; y++) {
            let lo = 1e9, hi = -1e9;
            for (let x = 0; x < img.width; x++) {
                if (getPixel(img, x, y)[3] > alphaThreshold) { if (x < lo) lo = x; if (x > hi) hi = x; }
            }
            if (hi >= lo) { bw += hi - lo + 1; count++; }
        }
        profile.push(count ? +(bw / count / (maxX - minX + 1)).toFixed(3) : 0);
    }
    return { empty: false, bbox: [minX, minY, maxX, maxY], width: maxX - minX + 1, height: h, profile };
}

// ---------------------------------------------------------------- 自检
function selftest(out) {
    // 3x3x3 立方体，六个面各上一块纯色贴图，验证面朝向/UV/明暗是否与预期一致。
    const colors = {
        up: [255, 255, 255], down: [0, 0, 255], north: [0, 255, 0],
        south: [255, 0, 0], west: [255, 255, 0], east: [0, 255, 255],
    };
    const tmpDir = path.join(ROOT, 'build/art/tmp');
    fs.mkdirSync(tmpDir, { recursive: true });
    const texDir = path.join(tmpDir, 'selftest');
    fs.mkdirSync(texDir, { recursive: true });
    const model = { textures: {}, elements: [] };
    for (const [dir, rgb] of Object.entries(colors)) {
        const name = `t_${dir}`;
        model.textures[name] = `selftest/${name}`;
        const img = newImage(2, 2, [rgb[0], rgb[1], rgb[2], 255]);
        savePNG(path.join(texDir, `${name}.png`), img);
        model.elements.push({ from: [0, 0, 0], to: [3, 3, 3], faces: { [dir]: { uv: [0, 0, 2, 2], texture: '#' + name } } });
    }
    const modelPath = path.join(tmpDir, 'selftest.json');
    fs.writeFileSync(modelPath, JSON.stringify(model, null, 2));
    const set = {
        assetRoot: tmpDir,
        layers: [{ name: 'selftest', model: path.relative(ROOT, modelPath), shading: 'world', alpha: 'cutout' }],
        views: [
            { label: 'FRONT', yaw: 0, pitch: 0, width: 120, height: 120, scale: 20 },
            { label: 'BACK', yaw: 180, pitch: 0, width: 120, height: 120, scale: 20 },
            { label: 'RIGHT', yaw: 90, pitch: 0, width: 120, height: 120, scale: 20 },
            { label: 'TOP', yaw: 0, pitch: 90, width: 120, height: 120, scale: 20 },
        ],
        sheetCols: 4,
    };
    const { sheet, metrics } = renderSheet(set, out, 1);
    // 采样中心像素，报告看到的是哪个面的颜色
    const center = getPixel(sheet, 60, 60);
    console.log(JSON.stringify({ out, metrics, frontCenterPixel: center, expected: 'FRONT view should show the red SOUTH face (255,0,0) shaded 0.8 -> (204,0,0)' }, null, 2));
}

// ---------------------------------------------------------------- CLI
function parseArgs(argv) {
    const args = {};
    for (const a of argv) {
        const i = a.indexOf('=');
        if (i > 0) args[a.slice(0, i)] = a.slice(i + 1);
    }
    return args;
}

function main() {
    const args = parseArgs(process.argv.slice(2));
    if (args.selftest) return selftest(path.resolve(ROOT, args.selftest));
    if (args.label === "0") global.__RENDER_NO_LABEL = true;
    const setPath = args.set ? path.resolve(ROOT, args.set) : path.join(ROOT, 'tools/art/render-set.json');
    const set = loadRenderSet(setPath);
    if (args.sheet) {
        const { metrics } = renderSheet(set, path.resolve(ROOT, args.sheet), Number(args.zoom || 1));
        console.log(JSON.stringify({ out: args.sheet, views: metrics }, null, 2));
        return;
    }
    const viewName = args.viewName || 'front';
    const view = set.views.find((v) => (v.label || '').toLowerCase() === viewName.toLowerCase()) || set.views[0];
    const out = path.resolve(ROOT, args.out || `build/art/${viewName}.png`);
    const merged = { ...view };
    if (args.scale) merged.scale = Number(args.scale);
    const { canvas, stats } = renderSingle(set, merged, out);
    const profile = silhouetteProfile(canvas.img, Number(args.bands || 12));
    console.log(JSON.stringify({ out, drawn: stats.drawn, profile }, null, 2));
}

if (require.main === module) main();
module.exports = { renderLayers, renderSheet, renderSingle, silhouetteProfile, loadRenderSet, Canvas, drawText, getPixel };

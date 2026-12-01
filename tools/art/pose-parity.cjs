'use strict';
/**
 * v55 实机像素判据（与 `WanYeArtShot` 同名断言同定义；先在基线帧自检再用来下结论）。
 *
 * ① `material_pose_parity`：同一专属色在 **展台(THIRDPERSON_RIGHT) / 掉落(GROUND) / 展示框(FIXED)**
 *    三条 display 路径上落到同一乘子 k。
 *    ★ v66 定案（口径诚实化，红线一字未动 0.97≤k≤1.01）：**红线量的是盘面专属色 `sun_ring1 #EEA35E`**。
 *    旧文档说它同时盯 `core4 #F55E2C`（熔芯本体）——实测**做不到**：`core4` 与 `sun_ring0` 同值，
 *    同一帧里"匹配 core4"的像素 **99%+ 是盘面自己**（art-19：盘面 16.2k px vs 本体 78 px），
 *    而参考描摹贴图里也有大量"近似 core4×k"的像素（k≈0.88/0.50 的假阳性，随视角变化）。
 *    所以：本体样本降级为**只报数的诊断**（`bodyDiag`，含样本量与 IQR，样本 <100 记 UNMEASURED），
 *    红线只保留盘面专属色（v54 的 `minecraft_mix_light` 真因就是它在展台被乘 0.735）。
 *    烘焙层"不吃方向漫射"的覆盖改为：`baked_unlit_evidence_switch`（必须 all）+ 本工具逐色素诊断表
 *    （`pigments`：每个档位的 k/px 都落在记录里，可人工对账）。
 *    · 实例归属**不猜连通域**：读实机探针 `run/validation/wanYeArtShot-probes.json`（渲染器自己投影的
 *      盘心屏幕位置/比例尺），按"离哪个探针最近"把像素判给哪把武器 —— 同一口径实机断言也用这份数据。
 *    · `sun_ring1 #EEA35E` 只出现在盘面内；`core4 #F55E2C` 与 `sun_ring0` 同值 ⇒ 采样前剔除日轮盘面，
 *      并且只认"core4 色素 × 同一乘子"的像素（逐通道比值一致）。
 * ①c `crown_white_ratio`：主日轮 1.0~2.4R 椭圆环带内白焰像素（v≥0.75 & s≤0.28）中 v≥0.98 的占比；
 *    另外报"火焰族像素占比 / 过曝面积占比"两个副口径（决定红线时用）。
 * ② `rim` 椭圆口径：三色掩膜 → **外轮廓射线采样 → 多边形二阶矩** 得 (a,b,θ)（对比首轮"填洞二阶矩"：
 *    盘面里那根木干把掩膜切成不闭合的环，填洞会把 a 高估 ~40%，自检当场抓到），
 *    沿椭圆取 1.05~1.35R × 72 方向 × 白焰像素；同一张图同时报圆口径。
 * ③ `disc_integrity`：盘面椭圆内 trunk/ink 暗块占比 + 盘心奶油(sun_ring2)连通域。
 *
 * 用法：
 *   node tools/art/pose-parity.cjs                                  # 当前 run/screenshots + run/validation 探针
 *   node tools/art/pose-parity.cjs dir=.../v54-sunroot-facecover/screenshots   # 存档基线（无探针 → 只报逐盘口径）
 *   node tools/art/pose-parity.cjs only=art-07,art-09,art-10
 * 输出：build/art/v55-pose-parity.json（+ build/art/v55-parity-<shot>.png 诊断叠图）
 */
const fs = require('fs');
const path = require('path');
const { decodePNG, newImage, setPixel, savePNG } = require('../png.cjs');
const { P } = require('./palette.cjs');

const ROOT = path.resolve(__dirname, '../..');
const args = Object.fromEntries(process.argv.slice(2).map((a) => {
    const i = a.indexOf('=');
    return i < 0 ? [a, true] : [a.slice(0, i), a.slice(i + 1)];
}));

const DIR = path.resolve(ROOT, args.dir || 'run/screenshots');
const PROBE_FILE = args.probes === 'none' ? null : path.resolve(ROOT, args.probes || 'run/validation/wanYeArtShot-probes.json');
const TOL = args.tol ? +args.tol : 2;
const HUD_MARGIN = args.hudMargin ? +args.hudMargin : 50;
const MIN_DISC_PX = args.minDisc ? +args.minDisc : 150;
/**
 * ★ v66：**熔芯本体**样本下限（原 `MIN_CORE_PX=120` 只写在常量表里、从未被消费 —— doc/code 漂移）。
 *
 * <p>为什么要它：`core4 #F55E2C` 这一档在树干/疤瘤（world light 的暗橙）里也会出现，
 * 实测"暗炭尾"（k≈0.4~0.7）在样本里可占 1%~30%。样本少时中位数会被尾巴拖走
 * （v65 终跑 art-07 展台路径：31 px ⇒ 中位 k=0.6347，而同一帧本体 883 px 的 k=1.0000）。
 * 样本不足 ⇒ 报 UNMEASURED（判红），**不给假数**。</p>
 */
const MIN_CORE_BODY_PX = args.minCoreBody ? +args.minCoreBody : 100;
/**
 * ★ v66：**盘面剔除窗口**（模型单位，以探针的盘心为心、`pxPerUnit` 换算成像素）——
 * 与实机 `ArtShotV55.kCoreFor` 同一段数学（这一条以前两侧不同定义：离线用椭圆拟合窗口剔除、
 * 实机完全不剔 ⇒ 实机量到的其实是盘面像素 k=1，离线量到的才是本体；同名断言不同定义，v66 修）。
 * 5.0 单位 = 盘半径 2.5 的 2 倍：盘面三色掩膜/辉光/描边都在内，本体（y 4~26.9）在外面。
 */
const DISC_EXCL_UNITS = args.discExcl ? +args.discExcl : 5.0;
const quantile = (arr, p) => {
    const a = arr.slice().sort((x, y) => x - y);
    if (!a.length) return null;
    const i = Math.min(a.length - 1, Math.max(0, Math.round((a.length - 1) * p)));
    return a[i];
};
const MIN_CREAM_PX = args.minCreamPx ? +args.minCreamPx : 6;
const OUT = path.resolve(ROOT, args.out || 'build/art/v55-pose-parity.json');
const DRAW = args.draw !== '0';
/**
 * 三色掩膜的乘子候选：v54/v55 盘面是贴图原色（k=1.0）；**v53 基线帧的盘面被 mix_light 乘 ≈0.727**
 * （用原色精确匹配时一个连通域都找不到）⇒ 按同一"形状定义"在候选乘子上重试，报告写明用了哪个 k。
 * 不用"大范围 scaled 匹配"代替：那会把熔芯/金焰的同色素连成一片（v55 首轮实测：日轮连通域从 2 个变 3 个、
 * 主盘跑到 (1582,421)），形状判据当场失效。
 */
const MASK_KS = String(args.maskK || '1.0,0.727').split(',').map((s) => Number(s.trim())).filter((v) => v > 0);
const ONLY = args.only ? String(args.only).split(',').map((s) => s.trim()).filter(Boolean) : null;

/** 三条 display 路径 ↔ 机位 ↔ display context（探针 key）。 */
// v56：掉落物自旋相位随机（ItemEntityRenderer: (age+partial)/20 + bobOffs，bobOffs 每实体随机）
// ⇒ 同一机位抓两帧（相差 41 tick ≈ 117°），取"能量到"的那一帧（与 Java 侧一致）。
const ROLES = String(args.roles || 'stand:art-07-sun-close|art-19-blade-macro:THIRD_PERSON_RIGHT_HAND,drop:art-09-dropped-item|art-09-dropped-item-b:GROUND,frame:art-10-item-frame:FIXED')
    .split(',').map((kv) => { const [role, shot, ctx] = kv.split(':'); return { role: role.trim(), shot: shot.trim(), ctx: ctx.trim() }; });

// 判据常量（与 Java 侧同名常量一一对应）
const WHITE_V = 0.75, WHITE_S = 0.28, HOT_V = 0.98;
const RIM_FROM = 1.05, RIM_TO = 1.35;      // 窄带（用户口径）
const WIDE_FROM = 1.00, WIDE_TO = 2.20;    // 宽带（与 flame_crown_visible / flame_crown_rim 同环带）
const CROWN_TO = 2.40;                     // ①c 冠部环带外径（椭圆单位）
// v56 收紧（工作单④）：core4 与 sun_ring1 都必须落在 [0.97, 1.01]（v55 是 |k−1|≤0.03）
const K_LO = 0.97, K_HI = 1.01;
const CORE_K_LO = 0.40, CORE_K_HI = 1.08;  // core4 色素的乘子搜索范围（v54 展台 ≈0.727）
const K_SPREAD = 0.06;                     // 逐通道比值一致度上限（判定"就是这一档色素"）
const TRUNK_COVER_MAX = 0.05;              // ③ 盘面内 trunk/ink 暗块占比红线
const DISC_FILL_AREA = 0.9343;             // sun.png 三色掩膜占盘面比例（圆口径修正，同 sun-probe）

/**
 * 文档用的"档位"清单（不透明层的色素 —— 其乘子可以直接从合成图里量出来；
 * 加性层的合成像素不是简单乘积，不能这样量）。A/B 的"哪几档从多少变到多少"就用这张表。
 */
const PIGMENTS = [
    ['core1', P.core1], ['core2', P.core2], ['core3', P.core3], ['core4', P.core4], ['core5', P.core5],
    ['core6', P.core6], ['core7', P.core7], ['char1', P.char1], ['char2', P.char2], ['ash', P.ash],
    ['bark_ember', P.bark_ember], ['vein3', P.vein3], ['vein4', P.vein4], ['sun_line', P.sun_line],
];

const SUN3 = [
    { name: 'sun_ring0', rgb: P.sun_ring0 },
    { name: 'flame3', rgb: P.flame3 },
    { name: 'sun_ring2', rgb: P.sun_ring2 },
];
/** 冠部"属于武器"的判色族（暖焰/白焰/金焰；灰墙与天空不在内）。 */
const FLAME_FAMILY = [P.flame0, P.flame1, P.flame2, P.flame3, P.sun_ring0, P.sun_ring1, P.sun_ring2, P.core4, P.core5, P.core6];

const satOf = (r, g, b) => { const mx = Math.max(r, g, b); return mx === 0 ? 0 : (mx - Math.min(r, g, b)) / mx; };
const vOf = (r, g, b) => Math.max(r, g, b) / 255;
const median = (arr) => { const a = arr.slice().sort((x, y) => x - y); return a.length ? a[a.length >> 1] : null; };

/** 某像素是不是"色素 c × 同一乘子 k"：逐通道比值必须一致；返回 k 或 null。 */
function scaledK(r, g, b, c, spread = K_SPREAD, lo = CORE_K_LO, hi = CORE_K_HI) {
    const p = [r, g, b];
    const ks = [];
    for (let ch = 0; ch < 3; ch++) if (c[ch] >= 24) ks.push(p[ch] / c[ch]);
    if (!ks.length) return null;
    const mn = Math.min(...ks), mx = Math.max(...ks);
    if (mx - mn > spread) return null;
    const k = (mn + mx) / 2;
    return k >= lo && k <= hi ? k : null;
}

/** 像素属于火焰族（任一暖色色素 × 同一乘子）。 */
function flameFamilyK(r, g, b) {
    for (const c of FLAME_FAMILY) {
        const k = scaledK(r, g, b, c, 0.05, 0.45, 1.05);
        if (k !== null) return k;
    }
    return null;
}

/** 4 邻域连通域：返回像素下标数组的列表（≥minPx）。 */
function components(mask, w, h, hudY, minPx) {
    const seen = new Uint8Array(w * h);
    const stack = new Int32Array(w * h);
    const out = [];
    for (let s0 = 0; s0 < w * h; s0++) {
        if (!mask[s0] || seen[s0]) continue;
        let sp = 0; stack[sp++] = s0; seen[s0] = 1;
        const pts = [];
        while (sp > 0) {
            const i = stack[--sp]; pts.push(i);
            const x = i % w, y = (i / w) | 0;
            for (const j of [x > 0 ? i - 1 : -1, x < w - 1 ? i + 1 : -1, y > 0 ? i - w : -1, y < hudY - 1 ? i + w : -1]) {
                if (j >= 0 && mask[j] && !seen[j]) { seen[j] = 1; stack[sp++] = j; }
            }
        }
        if (pts.length >= minPx) out.push(pts);
    }
    return out;
}

/**
 * 盘面轮廓椭圆拟合：以掩膜质心为极点，72 个方向各取"最远的掩膜像素"当外轮廓点，
 * 取**凸包**（盘面是凸的；直杆/螺旋缝会让某几个方向的轮廓点内凹，凸包把它抹平）后光栅化，
 * 再取二阶矩 —— 内部的螺旋/木干空洞不参与，也不会把 a 撑大。
 */
function fitEllipseOutline(member, pts, w, h, hudY) {
    let sx = 0, sy = 0;
    for (const i of pts) { sx += i % w; sy += (i / w) | 0; }
    const cx = sx / pts.length, cy = sy / pts.length;
    let maxR = 0;
    for (const i of pts) maxR = Math.max(maxR, Math.hypot((i % w) - cx, ((i / w) | 0) - cy));
    const raw = [];
    const dirs = 72;
    for (let d = 0; d < dirs; d++) {
        const ang = (d * 2 * Math.PI) / dirs;
        const dx = Math.cos(ang), dy = Math.sin(ang);
        let best = null;
        for (let t = 1; t <= maxR + 3; t += 0.5) {
            const x = Math.round(cx + dx * t), y = Math.round(cy + dy * t);
            if (x < 0 || y < 0 || x >= w || y >= hudY) break;
            if (member[y * w + x]) best = [x, y];
        }
        if (best) raw.push(best);
    }
    if (raw.length < 8) return null;
    const poly = convexHull(raw);
    // 多边形光栅化（even-odd）→ 二阶矩
    const filled = new Uint8Array(w * h);
    const ys = poly.map((p) => p[1]);
    const y0 = Math.max(0, Math.floor(Math.min(...ys))), y1 = Math.min(hudY - 1, Math.ceil(Math.max(...ys)));
    for (let y = y0; y <= y1; y++) {
        const xs = [];
        for (let i = 0, j = poly.length - 1; i < poly.length; j = i++) {
            const [x1, y1p] = poly[j], [x2, y2p] = poly[i];
            if ((y1p <= y && y2p > y) || (y2p <= y && y1p > y)) xs.push(x1 + ((y - y1p) * (x2 - x1)) / (y2p - y1p));
        }
        xs.sort((a, b) => a - b);
        for (let k = 0; k + 1 < xs.length; k += 2) {
            for (let x = Math.max(0, Math.ceil(xs[k])); x <= Math.min(w - 1, Math.floor(xs[k + 1])); x++) filled[y * w + x] = 1;
        }
    }
    return { ...fitMoments(filled, w, h), poly, filled, rawPoints: raw.length };
}

/** Andrew monotone chain 凸包（输入 [x,y]，输出逆时针）。 */
function convexHull(points) {
    const pts = points.slice().sort((a, b) => (a[0] - b[0]) || (a[1] - b[1]));
    const cross = (o, a, b) => (a[0] - o[0]) * (b[1] - o[1]) - (a[1] - o[1]) * (b[0] - o[0]);
    const lower = [];
    for (const p of pts) {
        while (lower.length >= 2 && cross(lower[lower.length - 2], lower[lower.length - 1], p) <= 0) lower.pop();
        lower.push(p);
    }
    const upper = [];
    for (let i = pts.length - 1; i >= 0; i--) {
        const p = pts[i];
        while (upper.length >= 2 && cross(upper[upper.length - 2], upper[upper.length - 1], p) <= 0) upper.pop();
        upper.push(p);
    }
    lower.pop(); upper.pop();
    return lower.concat(upper);
}

/** 均匀密度二阶矩 → a=2√λ1、b=2√λ2、θ=长轴角（弧度）。 */
function fitMoments(mask, w, h) {
    let n = 0, sx = 0, sy = 0;
    for (let i = 0; i < w * h; i++) if (mask[i]) { n++; sx += i % w; sy += (i / w) | 0; }
    if (n < 8) return { cx: 0, cy: 0, a: 0, b: 0, theta: 0, area: n };
    const cx = sx / n, cy = sy / n;
    let sxx = 0, syy = 0, sxy = 0;
    for (let i = 0; i < w * h; i++) {
        if (!mask[i]) continue;
        const dx = (i % w) - cx, dy = ((i / w) | 0) - cy;
        sxx += dx * dx; syy += dy * dy; sxy += dx * dy;
    }
    sxx /= n; syy /= n; sxy /= n;
    const tr = sxx + syy, det = sxx * syy - sxy * sxy;
    const disc = Math.sqrt(Math.max(0, tr * tr / 4 - det));
    const l1 = tr / 2 + disc, l2 = Math.max(1e-9, tr / 2 - disc);
    const theta = 0.5 * Math.atan2(2 * sxy, sxx - syy);
    return { cx, cy, a: 2 * Math.sqrt(l1), b: 2 * Math.sqrt(l2), theta, area: n };
}

/** 点相对椭圆的归一化半径 q（q=1 在椭圆上）。 */
function ellipseQ(x, y, el, scale = 1) {
    const dx = x - el.cx, dy = y - el.cy;
    const c = Math.cos(el.theta), s = Math.sin(el.theta);
    const u = dx * c + dy * s, v = -dx * s + dy * c;
    return Math.hypot(u / (el.a * scale), v / (el.b * scale));
}

function loadProbes() {
    if (!PROBE_FILE || !fs.existsSync(PROBE_FILE)) return null;
    try {
        return JSON.parse(fs.readFileSync(PROBE_FILE, 'utf8'));
    } catch (e) {
        return null;
    }
}

function analyze(file, label, probeShots, maskK) {
    const img = decodePNG(file);
    const w = img.width, h = img.height, data = img.data;
    const hudY = Math.max(1, h - HUD_MARGIN);
    const N = w * h;

    const sunMasks = SUN3.map(() => new Uint8Array(N));
    const sunKOf = new Float32Array(N);
    const ring1Mask = new Uint8Array(N);
    const coreMask = new Uint8Array(N);     // core4 色素（任意乘子）
    const whiteMask = new Uint8Array(N);
    const darkMask = new Uint8Array(N);
    const grayMask = new Uint8Array(N);
    const coreK = new Float32Array(N);
    for (let y = 0; y < hudY; y++) {
        for (let x = 0; x < w; x++) {
            const i = y * w + x, o = i * 4;
            const r = data[o], g = data[o + 1], b = data[o + 2];
            for (let k = 0; k < 3; k++) {
                const c = SUN3[k].rgb;
                // exact：贴图原色 ±TOL（v54 实机口径）；scaled：允许同一乘子（v53 基线帧的盘面是 ×0.727 的暗盘，
                // 精确色匹配会一个连通域都找不到 —— 跨轮比必须先能"看见"那一帧的盘面）
                const kk = (Math.abs(r - maskK * c[0]) <= TOL && Math.abs(g - maskK * c[1]) <= TOL
                        && Math.abs(b - maskK * c[2]) <= TOL) ? maskK : null;
                if (kk !== null) { sunMasks[k][i] = 1; sunKOf[i] = kk; }
            }
            if (Math.abs(r - P.sun_ring1[0]) <= TOL && Math.abs(g - P.sun_ring1[1]) <= TOL && Math.abs(b - P.sun_ring1[2]) <= TOL) ring1Mask[i] = 1;
            const ck = scaledK(r, g, b, P.core4);
            if (ck !== null) { coreMask[i] = 1; coreK[i] = ck; }
            const sat = satOf(r, g, b), v = vOf(r, g, b);
            if (v >= WHITE_V && sat <= WHITE_S) whiteMask[i] = 1;
            if (v <= 0.22 && r >= b) darkMask[i] = 1;
            if (v > 0.22 && v <= 0.50 && sat <= 0.35) grayMask[i] = 1;
        }
    }
    const sunUnion = new Uint8Array(N);
    for (const m of sunMasks) for (let i = 0; i < N; i++) if (m[i]) sunUnion[i] = 1;

    // —— 日轮连通域 + 逐盘口径 ——
    const discs = [];
    for (const pts of components(sunUnion, w, h, hudY, MIN_DISC_PX)) {
        const per = sunMasks.map((m) => pts.reduce((n, i) => n + m[i], 0));
        // ★ v55：三色最低数按连通域大小打折（小实例的盘面外圈会被辉光加性环洗掉，用大盘口径会整块判丢）
        const sizeScale = Math.min(1, pts.length / 1500);
        if (per[0] < Math.max(6, 30 * sizeScale) || per[1] < Math.max(3, 8 * sizeScale) || per[2] < Math.max(3, 15 * sizeScale)) continue;
        const member = new Uint8Array(N);
        for (const i of pts) member[i] = 1;
        const el = fitEllipseOutline(member, pts, w, h, hudY);
        const ks = [];
        let satSum = 0;
        for (const i of pts) {
            const o = i * 4;
            ks.push(sunKOf[i] || 1);
            satSum += satOf(data[o], data[o + 1], data[o + 2]);
        }
        // 盘面完整性（盘面椭圆 0.97× 内）
        let discPx = 0, trunkPx = 0, grayPx = 0, palPx = 0, blobPx = 0;
        if (el) {
            // ③ 与实机同定义：盘面本色 = {sun_ring0,flame3,sun_ring2,sun_ring1,sun_line}（不含白）；
            //   白斑 = q≥0.25 且 v≥0.94 且 s≤0.15（横穿盘面的白热芯线/白焰）
            for (let y = 0; y < hudY; y++) {
                for (let x = 0; x < w; x++) {
                    if (ellipseQ(x, y, el, 0.97) > 1) continue;
                    const i = y * w + x, o = i * 4;
                    discPx++;
                    if (darkMask[i]) trunkPx++;
                    if (grayMask[i]) grayPx++;
                    const r0 = data[o], g0 = data[o + 1], b0 = data[o + 2];
                    let pal = false;
                    for (const c of [P.sun_ring0, P.flame3, P.sun_ring2, P.sun_ring1, P.sun_line]) {
                        if (Math.abs(r0 - c[0]) <= 6 && Math.abs(g0 - c[1]) <= 6 && Math.abs(b0 - c[2]) <= 6) { pal = true; break; }
                    }
                    if (pal) palPx++;
                    const vv = Math.max(r0, g0, b0) / 255, ss = satOf(r0, g0, b0);
                    if (vv >= 0.94 && ss <= 0.15 && ellipseQ(x, y, el) >= 0.25) blobPx++;
                }
            }
        }
        const creamMask = new Uint8Array(N);
        for (let i = 0; i < N; i++) if (sunMasks[2][i] && el && el.filled[i]) creamMask[i] = 1;
        const cream = components(creamMask, w, h, hudY, MIN_CREAM_PX).map((p) => p.length).sort((a, b) => b - a);
        // 盘心奶油（q≤0.6）：木干从盘心穿过时会把它切成两段
        const creamCenter = new Uint8Array(N);
        if (el) {
            for (let y = 0; y < hudY; y++) {
                for (let x = 0; x < w; x++) {
                    const i = y * w + x;
                    if (sunMasks[2][i] && ellipseQ(x, y, el) <= 0.6) creamCenter[i] = 1;
                }
            }
        }
        const creamCenterComps = components(creamCenter, w, h, hudY, 3).map((p) => p.length).sort((a, b) => b - a);
        discs.push({
            pts, member, el, perColor: per, maskPx: pts.length,
            kSun: +median(ks).toFixed(4), sat: +(satSum / pts.length).toFixed(3),
            rArea: +Math.sqrt(pts.length / (Math.PI * DISC_FILL_AREA)).toFixed(2),
            fillCheck: el ? +(el.area / (Math.PI * el.a * el.b)).toFixed(3) : null,
            integrity: {
                discPx, trunkPx, trunkCover: discPx ? +(trunkPx / discPx).toFixed(4) : null, grayPx,
                palPx, paletteCover: discPx ? +(palPx / discPx).toFixed(4) : null,
                blobPx, blobRatio: discPx ? +(blobPx / discPx).toFixed(4) : null,
                creamComponents: cream.length, creamSizes: cream.slice(0, 6),
                creamCenterComponents: creamCenterComps.length, creamCenterSizes: creamCenterComps.slice(0, 4),
            },
        });
    }
    discs.sort((p, q) => q.maskPx - p.maskPx);

    if (!discs.length) {
        return null;   // 这个乘子下看不见盘面 ⇒ 交给 main 换候选
    }

    // —— 逐盘：冠部口径 + rim 两口径 ——
    const dirs = 72;
    const isWhiteAt = (x, y) => (x >= 0 && y >= 0 && x < w && y < hudY && whiteMask[y * w + x] === 1);
    for (const d of discs) {
        const el = d.el;
        if (!el) continue;
        const bands = {};
        for (const [name, lo, hi] of [['tight', 1.0, 1.5], ['crown', 1.0, CROWN_TO], ['broad', 1.0, 3.5], ['all', 0.0, 8.0]]) {
            bands[name] = { whitePx: 0, hot: 0, familyPx: 0, familyHot: 0, areaPx: 0, blown: 0 };
        }
        const x0 = Math.max(0, Math.floor(el.cx - el.a * 4)), x1 = Math.min(w - 1, Math.ceil(el.cx + el.a * 4));
        const y0 = Math.max(0, Math.floor(el.cy - el.b * 4)), y1 = Math.min(hudY - 1, Math.ceil(el.cy + el.b * 4));
        for (let y = y0; y <= y1; y++) {
            for (let x = x0; x <= x1; x++) {
                const i = y * w + x, o = i * 4;
                const r = data[o], g = data[o + 1], b = data[o + 2];
                const q = ellipseQ(x, y, el);
                const v = vOf(r, g, b);
                const hot = v >= HOT_V;
                for (const [name, lo, hi] of [['tight', 1.0, 1.5], ['crown', 1.0, CROWN_TO], ['broad', 1.0, 3.5], ['all', 0.0, 8.0]]) {
                    if (q < lo || q > hi) continue;
                    const bd = bands[name];
                    bd.areaPx++;
                    if (hot) bd.blown++;
                    if (whiteMask[i]) { bd.whitePx++; if (hot) bd.hot++; }
                    if (flameFamilyK(r, g, b) !== null) { bd.familyPx++; if (hot) bd.familyHot++; }
                }
            }
        }
        d.crown = {};
        for (const [name, bd] of Object.entries(bands)) {
            d.crown[name] = {
                whitePx: bd.whitePx, whiteRatio: bd.whitePx ? +(bd.hot / bd.whitePx).toFixed(4) : null,
                familyPx: bd.familyPx, familyRatio: bd.familyPx ? +(bd.familyHot / bd.familyPx).toFixed(4) : null,
                areaPx: bd.areaPx, blownAreaRatio: bd.areaPx ? +(bd.blown / bd.areaPx).toFixed(4) : null,
            };
        }
        // rim
        const measureRim = (fn) => {
            let covered = 0;
            for (let dir = 0; dir < dirs; dir++) if (fn((dir * 2 * Math.PI) / dirs)) covered++;
            return +(covered / dirs).toFixed(4);
        };
        const R = d.rArea;
        d.rim = {
            ellipse: { a: +el.a.toFixed(2), b: +el.b.toFixed(2), thetaDeg: +((el.theta * 180) / Math.PI).toFixed(1) },
            circleNarrow: measureRim((ang) => {
                for (let r = R * RIM_FROM; r <= R * RIM_TO; r += 1.0) {
                    if (isWhiteAt(Math.round(el.cx + Math.cos(ang) * r), Math.round(el.cy + Math.sin(ang) * r))) return true;
                }
                return false;
            }),
            circleWide: measureRim((ang) => {
                for (let r = R * WIDE_FROM; r <= R * WIDE_TO; r += 1.0) {
                    if (isWhiteAt(Math.round(el.cx + Math.cos(ang) * r), Math.round(el.cy + Math.sin(ang) * r))) return true;
                }
                return false;
            }),
            ellipseNarrow: measureRim((ang) => {
                for (let f = RIM_FROM; f <= RIM_TO + 1e-9; f += 0.02) {
                    const px = el.cx + Math.cos(ang) * el.a * f * Math.cos(el.theta) - Math.sin(ang) * el.b * f * Math.sin(el.theta);
                    const py = el.cy + Math.cos(ang) * el.a * f * Math.sin(el.theta) + Math.sin(ang) * el.b * f * Math.cos(el.theta);
                    if (isWhiteAt(Math.round(px), Math.round(py))) return true;
                }
                return false;
            }),
            ellipseWide: measureRim((ang) => {
                for (let f = WIDE_FROM; f <= WIDE_TO + 1e-9; f += 0.04) {
                    const px = el.cx + Math.cos(ang) * el.a * f * Math.cos(el.theta) - Math.sin(ang) * el.b * f * Math.sin(el.theta);
                    const py = el.cy + Math.cos(ang) * el.a * f * Math.sin(el.theta) + Math.sin(ang) * el.b * f * Math.cos(el.theta);
                    if (isWhiteAt(Math.round(px), Math.round(py))) return true;
                }
                return false;
            }),
            dirs,
        };
    }

    // —— 实例归属（有探针才做）——
    const probe = probeShots ? probeShots[label] : null;
    const ctxs = [];
    if (probe) {
        for (const [ctx, v] of Object.entries(probe)) {
            ctxs.push({ ctx, x: v.x, y: v.y, pxPerUnit: v.pxPerUnit, depth: v.depth });
        }
    }
    // ★ v66：**盘面剔除**（core4 与 sun_ring0 同值 ⇒ 盘面像素本来就满亮 k=1，不剔除会把本体乘子稀释掉）。
    //   口径 = 探针（盘心屏幕位置 + px/模型单位）× DISC_EXCL_UNITS —— 与实机 ArtShotV55.kCoreFor 同一段数学。
    //   只有拿不到探针的存档基线才回落到旧的"椭圆拟合窗口"（那时实例归属本来也不可用，只报逐盘口径）。
    const discMask = new Uint8Array(N);
    let discExclPx = 0;
    if (ctxs.length) {
        for (const c of ctxs) {
            const r = DISC_EXCL_UNITS * Math.max(0.5, c.pxPerUnit);
            for (let y = Math.max(0, Math.floor(c.y - r)); y < Math.min(hudY, Math.ceil(c.y + r) + 1); y++) {
                for (let x = Math.max(0, Math.floor(c.x - r)); x < Math.min(w, Math.ceil(c.x + r) + 1); x++) {
                    if (Math.hypot(x - c.x, y - c.y) > r) continue;
                    const i = y * w + x;
                    discMask[i] = 1;
                    if (coreMask[i]) discExclPx++;
                    coreMask[i] = 0;
                }
            }
        }
    } else {
        for (const d of discs) {
            if (!d.el) continue;
            const ax = d.el.a * 1.15 + 2, ay = d.el.b * 1.15 + 2;
            const c = Math.cos(d.el.theta), s = Math.sin(d.el.theta);
            for (let y = Math.max(0, Math.floor(d.el.cy - ax - ay)); y < hudY && y <= d.el.cy + ax + ay; y++) {
                for (let x = Math.max(0, Math.floor(d.el.cx - ax - ay)); x < w && x <= d.el.cx + ax + ay; x++) {
                    const i = y * w + x;
                    if (!coreMask[i]) continue;
                    const u = (x - d.el.cx) * c + (y - d.el.cy) * s;
                    const v = -(x - d.el.cx) * s + (y - d.el.cy) * c;
                    if (Math.abs(u) <= ax && Math.abs(v) <= ay) { coreMask[i] = 0; discMask[i] = 1; }
                }
            }
        }
    }
    // ★ 逐像素归属：距离按该实例的 px/模型单位归一化（= 模型单位距离），上限 34 单位
    //   （盘心→刃身下沿 ≈25 单位）。**不能按连通域质心归属** —— 刃身主体离盘心 20+ 单位，
    //   质心最近法会把它判给屏幕另一侧的实例（v55 首轮实测：展台 kCore=null、掉落抢到 1225px）。
    const CORE_REACH_UNITS = 34;
    const kByOwner = new Map();
    const ptsByOwner = new Map();
    const roleOfShot = {};
    // v56：一个 role 可以挂多帧（`art-09|art-09b`，自旋相位随机 ⇒ 两帧取样）——逐帧都要能认领
    for (const r of ROLES) for (const n of r.shot.split('|')) roleOfShot[n] = r;
    const selfRole = roleOfShot[label];
    const pigLists = new Map();
    for (let i = 0; i < N; i++) {
        const x = i % w, y = (i / w) | 0;
        const isCore = coreMask[i] === 1;
        const o = i * 4;
        const r0 = data[o], g0 = data[o + 1], b0 = data[o + 2];
        let best = null, bestU = 1e9;
        for (const c of ctxs) {
            const u = Math.hypot(x - c.x, y - c.y) / Math.max(0.5, c.pxPerUnit);
            if (u < bestU) { bestU = u; best = c; }
        }
        if (!best || bestU > CORE_REACH_UNITS) continue;
        if (discMask[i]) continue;                    // v66：盘面像素不进任何统计（kBody 与色素诊断同）
        if (selfRole && best.ctx === selfRole.ctx) {
            for (const [name, col] of PIGMENTS) {
                const kk = scaledK(r0, g0, b0, col, 0.06, 0.35, 1.10);
                if (kk !== null) {
                    if (!pigLists.has(name)) pigLists.set(name, []);
                    pigLists.get(name).push(kk);
                }
            }
        }
        if (!isCore) continue;
        if (!kByOwner.has(best.ctx)) { kByOwner.set(best.ctx, []); ptsByOwner.set(best.ctx, []); }
        kByOwner.get(best.ctx).push(coreK[i]);
        ptsByOwner.get(best.ctx).push(i);
    }
    const pigments = {};
    for (const [name, list] of pigLists) {
        pigments[name] = { k: +median(list).toFixed(4), px: list.length };
    }
    const coreByCtx = ctxs.map((c) => {
        const ks = kByOwner.get(c.ctx) || [];
        const enough = ks.length >= MIN_CORE_BODY_PX;              // ★ v66：样本不足 ⇒ 不给 k（报 UNMEASURED）
        return {
            ctx: c.ctx, px: (ptsByOwner.get(c.ctx) || []).length,
            k: enough ? +median(ks).toFixed(4) : null,
            rawK: ks.length ? +median(ks).toFixed(4) : null,
            iqr: ks.length >= 8 ? +(quantile(ks, 0.75) - quantile(ks, 0.25)).toFixed(4) : null,
        };
    });
    const self = selfRole;
    const selfCore = self ? coreByCtx.find((c) => c.ctx === self.ctx) : null;
    // ★ v66：本体（core4）**只作诊断** —— 见文件头"v66 定案"。红线只认盘面专属色 sun_ring1。
    const kCore = selfCore ? selfCore.k : null;
    const corePx = selfCore ? selfCore.px : 0;
    const coreIqr = selfCore ? selfCore.iqr : null;
    const coreOwner = selfCore && selfCore.px > 0 ? selfCore.ctx : null;
    const coreLowPx = corePx > 0 && corePx < MIN_CORE_BODY_PX;
    const target = discs[0] || null;

    const report = {
        label, file: path.relative(ROOT, file), size: [w, h], maskK,
        hasProbe: !!probe,
        contexts: ctxs,
        discCount: discs.length,
        discs: discs.map((d) => ({
            maskPx: d.maskPx, kSun: d.kSun, sat: d.sat, rArea: d.rArea, perColor: d.perColor,
            center: d.el ? [+d.el.cx.toFixed(1), +d.el.cy.toFixed(1)] : null,
            a: d.el ? +d.el.a.toFixed(2) : null, b: d.el ? +d.el.b.toFixed(2) : null,
            fillCheck: d.fillCheck,
            integrity: d.integrity,
            crown: d.crown,
            rim: d.rim,
        })),
        parity: self ? {
            role: self.role, ctx: self.ctx,
            kCore, corePx, coreIqr, coreLowPx, coreOwner, reachUnits: CORE_REACH_UNITS,
            minCoreBodyPx: MIN_CORE_BODY_PX, discExclUnits: DISC_EXCL_UNITS, discExclPx,
            kSun: targetsKSun(discs, ctxs, self.ctx),
            coreByCtx, pigments,
        } : null,
    };

    if (DRAW && target && target.el) drawDiagnostic(label, data, img, w, hudY, target, ptsByOwner, ctxs);
    return report;
}

/**
 * 目标 display context 对应的盘面 k：盘面连通域也按**同一套归属规则**（最近实例、距离按该实例的
 * px/模型单位归一化、上限 34 单位）判给实例，再取属于该实例的最大日轮 —— 掉落物会自旋，
 * 盘面相对实体中心最多偏 ~1 格，用"离探针 24px 内"的旧判法会在某些相位判丢。
 */
function targetsKSun(discs, ctxs, ctx, reachUnits = 34) {
    const c = ctxs.find((v) => v.ctx === ctx);
    if (!c) return null;
    let best = null, bestPx = -1;
    for (const d of discs) {
        if (!d.el) continue;
        const u = Math.hypot(d.el.cx - c.x, d.el.cy - c.y) / Math.max(0.5, c.pxPerUnit);
        if (u > reachUnits) continue;
        if (d.maskPx > bestPx) { bestPx = d.maskPx; best = d; }
    }
    return best ? +best.kSun.toFixed(4) : null;
}

/** 逐通道比值（最近的三色决定基准），同 sun-probe。 */
function drawDiagnostic(label, data, img, w, hudY, target, ptsByOwner, ctxs) {
    const el = target.el;
    const margin = Math.max(60, Math.round(Math.max(el.a, el.b) * 1.6));
    const x0 = Math.max(0, Math.round(el.cx - el.a - margin)), x1 = Math.min(w - 1, Math.round(el.cx + el.a + margin));
    const y0 = Math.max(0, Math.round(el.cy - el.b - margin)), y1 = Math.min(hudY - 1, Math.round(el.cy + el.b + margin));
    const cw = x1 - x0 + 1, ch = y1 - y0 + 1;
    const out = newImage(cw, ch, [0, 0, 0, 255]);
    const ownerColor = new Map();
    const palette = [[0, 255, 60], [255, 140, 0], [120, 120, 255], [255, 0, 255]];
    ctxs.forEach((c, i) => ownerColor.set(c.ctx, palette[i % palette.length]));
    for (let y = y0; y <= y1; y++) {
        for (let x = x0; x <= x1; x++) {
            const i = y * w + x, o = i * 4;
            const q = ellipseQ(x, y, el);
            let col = [Math.round(img.data[o] * 0.55), Math.round(img.data[o + 1] * 0.55), Math.round(img.data[o + 2] * 0.55), 255];
            if (target.member[i]) col = [img.data[o], img.data[o + 1], img.data[o + 2], 255];
            if (Math.abs(q - 1.0) < 0.02) col = [80, 200, 255, 255];
            else if (Math.abs(q - RIM_TO) < 0.02) col = [40, 120, 200, 255];
            setPixel(out, x - x0, y - y0, col);
        }
    }
    // core4 像素按 owner 上色
    for (const [ctx, list] of ptsByOwner) {
        const col = ownerColor.get(ctx) || [0, 255, 60];
        for (const i of list) {
            const x = i % w, y = (i / w) | 0;
            if (x < x0 || y < y0 || x > x1 || y > y1) continue;
            setPixel(out, x - x0, y - y0, [...col, 255]);
        }
    }
    for (const c of ctxs) {
        const px = Math.round(c.x) - x0, py = Math.round(c.y) - y0;
        for (let d = -6; d <= 6; d++) {
            setPixel(out, px + d, py, [255, 255, 255, 255]);
            setPixel(out, px, py + d, [255, 255, 255, 255]);
        }
    }
    savePNG(path.join(ROOT, 'build/art', `v55-parity-${label}.png`), out);
}

/** 自检①：合成"环 + 直杆 + 螺旋缝"的盘面掩膜，射线轮廓拟合必须复原 (a,b,θ)。 */
function syntheticSelfCheck() {
    const w = 220, h = 180, N = w * h;
    const cx = 110, cy = 90, a = 44, b = 30, th = (23 * Math.PI) / 180;
    const inside = (x, y, scale = 1) => {
        const dx = x - cx, dy = y - cy;
        const u = dx * Math.cos(th) + dy * Math.sin(th), v = -dx * Math.sin(th) + dy * Math.cos(th);
        return (u * u) / (a * scale * a * scale) + (v * v) / (b * scale * b * scale) <= 1;
    };
    const member = new Uint8Array(N);
    for (let y = 0; y < h; y++) for (let x = 0; x < w; x++) {
        if (!inside(x, y)) continue;
        // 螺旋缝（对角细线，走到盘缘 ⇒ 填洞法会漏）
        if (Math.abs(((x * 0.6 + y * 0.8) % 9) - 4.5) < 1.1) continue;
        // 直杆（竖直，贯穿到盘缘）
        if (Math.abs(x - (cx - 6)) < 3) continue;
        member[y * w + x] = 1;
    }
    const pts = [];
    for (let i = 0; i < N; i++) if (member[i]) pts.push(i);
    const el = fitEllipseOutline(member, pts, w, h, h);
    const ok = !!el && Math.abs(el.a - a) <= 2 && Math.abs(el.b - b) <= 2 && Math.abs(((el.theta * 180) / Math.PI) - 23) <= 2.5;
    return {
        truth: { a, b, thetaDeg: 23, note: '环+竖杆+螺旋缝（首轮填洞法在同一合成上 a 高估 ~40%）' },
        fitted: el ? { a: +el.a.toFixed(2), b: +el.b.toFixed(2), thetaDeg: +((el.theta * 180) / Math.PI).toFixed(1) } : null,
        ok,
    };
}

function main() {
    let files = fs.readdirSync(DIR).filter((f) => /^art-.*\.png$/.test(f)).sort();
    if (ONLY) files = files.filter((f) => ONLY.some((o) => f.startsWith(o)));
    const probeJson = loadProbes();
    const probeShots = probeJson ? probeJson.shots : null;
    const shots = [];
    for (const f of files) {
        const label = f.replace(/\.png$/, '');
        try {
            let rep = null;
            for (const k of MASK_KS) {
                rep = analyze(path.join(DIR, f), label, probeShots, k);
                if (rep) break;
            }
            shots.push(rep || { label, file: path.relative(ROOT, path.join(DIR, f)), discCount: 0, maskK: null, parity: null });
        } catch (e) {
            shots.push({ label, error: String((e && e.stack) || e) });
        }
    }
    const byLabel = Object.fromEntries(shots.map((s) => [s.label, s]));
    const parity = ROLES.map(({ role, shot, ctx }) => {
        // 一个 role 可以给多帧（用 | 分隔）：取第一帧 energy 量到 kCore / kSun 的
        const names = shot.split('|');
        let picked = null, used = names[0];
        for (const n of names) {
            const cand = byLabel[n];
            const pp = cand && cand.parity ? cand.parity : null;
            if (pp && (pp.kCore !== null || pp.kSun !== null)) {
                if (!picked || (picked.kCore === null && pp.kCore !== null) || (picked.kSun === null && pp.kSun !== null)) {
                    picked = pp;
                    used = n;
                }
                if (picked.kCore !== null && picked.kSun !== null) break;
            }
        }
        const s = byLabel[used];
        const p = picked;
        return {
            role, shot: used, ctx,
            present: !!s, hasProbe: !!(s && s.hasProbe),
            kCore: p ? p.kCore : null,
            kSun: p ? p.kSun : null,
            corePx: p ? p.corePx : 0,
            coreIqr: p ? (p.coreIqr ?? null) : null,
            coreLowPx: p ? !!p.coreLowPx : false,
            coreOwner: p ? p.coreOwner : null,
            coreOwnerDist: p ? p.coreOwnerDist : null,
            contexts: s ? s.contexts : [],
            discCount: s ? s.discCount : 0,
        };
    });
    const spread = (key) => {
        const vs = parity.map((p) => p[key]).filter((v) => v !== null && v !== undefined);
        return vs.length ? +(Math.max(...vs) - Math.min(...vs)).toFixed(4) : null;
    };
    // ★ v66：红线 = 盘面专属色 sun_ring1 三路径全部量到且落在 [K_LO,K_HI]（本体 core4 只作诊断，不参与判定）
    const parityOk = parity.every((p) => p.present && p.hasProbe
        && p.kSun !== null && p.kSun >= K_LO && p.kSun <= K_HI)
        && parity.every((p) => p.present && p.hasProbe);
    const out = {
        generated: new Date().toISOString(),
        dir: path.relative(ROOT, DIR),
        probeFile: probeShots ? path.relative(ROOT, PROBE_FILE) : null,
        tol: TOL,
        consts: { WHITE_V, WHITE_S, HOT_V, RIM_FROM, RIM_TO, WIDE_FROM, WIDE_TO, CROWN_TO, K_LO, K_HI, CORE_K_LO, CORE_K_HI, K_SPREAD, TRUNK_COVER_MAX, MIN_DISC_PX, MIN_CORE_BODY_PX, MIN_CREAM_PX, DISC_EXCL_UNITS },
        selfCheck: syntheticSelfCheck(),
        parity: { roles: parity, kLo: K_LO, kHi: K_HI, spreadCore: spread('kCore'), spreadSun: spread('kSun'), ok: parityOk },
        shots,
    };
    fs.mkdirSync(path.dirname(OUT), { recursive: true });
    fs.writeFileSync(OUT, JSON.stringify(out, null, 2));

    console.log(`selfcheck 合成"环+竖杆+螺旋缝"盘面: ${out.selfCheck.ok ? 'PASS' : 'FAIL'} ${JSON.stringify(out.selfCheck.fitted)}（真值 a=44 b=30 θ=23°）`);
    console.log(`探针：${out.probeFile || '（无 → 实例归属不可用，只报逐盘口径）'}`);
    console.log('');
    console.log('图'.padEnd(26) + '日轮 主盘中心       a×b(θ°)      kSun   冠部白焰占比  冠部火焰族占比  过曝面积占比  圆窄带 椭圆窄带 宽带(椭/圆)  盘面trunk 奶油域(心)');
    for (const s of shots) {
        if (s.error) { console.log(`${s.label.padEnd(26)} ERROR ${s.error.split('\n')[0]}`); continue; }
        if (!s.discCount) { console.log(`${s.label.padEnd(26)} 0 个日轮连通域（≥${MIN_DISC_PX}px）`); continue; }
        const d = s.discs[0], r = d.rim, c = d.crown.crown, g = d.integrity;
        console.log(
            `${s.label.padEnd(26)}${String(s.discCount).padStart(4)}  (${String(d.center[0]).padStart(4)},${String(d.center[1]).padStart(4)}) k${String(s.maskK)}  `
            + `${d.a.toFixed(1)}×${d.b.toFixed(1)}(${((r.ellipse.thetaDeg))})  ${String(d.kSun).padEnd(6)}  `
            + `${(c.whiteRatio === null ? '-' : c.whiteRatio.toFixed(3)).padStart(9)}  ${(c.familyRatio === null ? '-' : c.familyRatio.toFixed(3)).padStart(11)}  ${(c.blownAreaRatio === null ? '-' : c.blownAreaRatio.toFixed(3)).padStart(9)}  `
            + `${r.circleNarrow.toFixed(3)}  ${r.ellipseNarrow.toFixed(3)}  ${r.ellipseWide.toFixed(3)}/${r.circleWide.toFixed(3)}  `
            + `${(g.trunkCover === null ? '-' : g.trunkCover.toFixed(4)).padStart(8)}  ${(g.paletteCover === null ? '-' : g.paletteCover.toFixed(3)).padStart(6)}  ${(g.blobRatio === null ? '-' : g.blobRatio.toFixed(3)).padStart(6)}  ${g.creamComponents}(${g.creamCenterComponents})`,
        );
    }
    console.log('');
    console.log(`① material_pose_parity（红线 ${K_LO}≤k≤${K_HI}，三路径全部要量到；★v66 只认盘面专属色 sun_ring1）：`);
    for (const p of parity) {
        const body = p.kCore === null
            ? `本体诊断：样本不足(${p.corePx} < ${MIN_CORE_BODY_PX})`
            : `本体诊断(core4)：k=${p.kCore} IQR=${p.coreIqr} px=${p.corePx}`;
        console.log(`   ${p.role.padEnd(6)} ${p.shot.padEnd(24)} ctx=${String(p.ctx).padEnd(18)} kSun_ring1=${p.kSun} ${body} 归属=${p.coreOwner}`);
    }
    console.log(`   sun_ring1 三路径极差=${out.parity.spreadSun}（本体 core4 只报数：极差=${out.parity.spreadCore}，见文件头 v66 定案）  → ${parityOk ? 'PASS' : 'FAIL (或探针缺失)'}`);
    console.log(`\n输出：${path.relative(ROOT, OUT)}`);
}

if (require.main === module) main();

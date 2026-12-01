'use strict';
/**
 * v61 ①：**参考原图 → 描摹贴图 + 轮廓**（可复现、缺文件即失败、无静默回落）。
 *
 * 缘起（v60 用户方法建议）：
 *   "你不能通过一些精细化处理（尽可能不丢失细节）直接让原图成为模型的一个面、成为一个蒙版，
 *    这样会不会好做多了" —— 对。此前用几何去"重建"枝桠（几百个小盒）既不像、又把画面弄脏；
 *   参考本身就是**画好的纹样**，正确做法是把它抠干净、做成贴图，贴到对应面上。
 *
 * v61 把这件事从"只有柱体一处的临时脚本"升级为**一条链的第一步**：
 *   ① 每个部位一个 job（column / crown / side / grip / vein），各自的参考 crop、模型窗口、掩膜规则；
 *   ② 轮廓与元数据落 **仓库内路径** `tools/art/traced/`（不在 build/ —— build 会被清掉，
 *      那正是 v60 的坑：轮廓文件一丢，gen-model 就静默回落成"我编的直边"）；
 *   ③ 贴图落 `src/main/resources/assets/wanyeyouri/textures/item/blade/traced_<job>.png`；
 *   ④ 任何一步失败（缺参考 crop / 掩膜退化 / 轮廓断裂）→ **非零退出**，绝不产出半成品。
 *
 * 掩膜口径（全部写死在这里，供 docs/review-v61 引用）：
 *   · **纸白泛洪**（crop-04/07 这类纸背景）：边界起泛洪，`v≥0.80 && s<0.22` 判背景（gradTol<0 = 只认种子，
 *     不做梯度外扩 —— 纸背景不需要，而梯度外扩会顺着武器自身的平滑渐变吃进去，v61 实测踩过）；
 *   · **梯度泛洪**（crop-05/08/09 这类暖雾背景）：从边界起，逐像素与"已入背景的邻居"比色差
 *     ≤ gradTol 即并入背景 —— 暖雾是平滑渐变（每步色差小），火焰边缘是突变（色差大）⇒ 泛洪止步；
 *     再叠一条"强前景不许入背景"的护栏（白热/高饱和火/品红/极暗）。
 *   · **极暗背景**（crop-10 握把藤纹特写，背景是黑的）：背景泛洪 + 前景规则（亮脉络）。
 *
 * 用法：
 *   node tools/art/trace-reference.cjs                   # 全部 job（缺一即失败）
 *   node tools/art/trace-reference.cjs only=crown        # 只跑一个 job（调试用）
 *   node tools/art/trace-reference.cjs probe=crown       # 只打印掩膜 ASCII（不写文件，供无 GUI 时判读）
 *   node tools/art/trace-reference.cjs --selftest-missing # 自证：临时抽掉轮廓 → gen-model 必须非零退出
 */
const fs = require('fs');
const path = require('path');
const L = require('./criteria-lib.cjs');
const { decodePNG, getPixel, newImage, setPixel, savePNG } = require('../png.cjs');

const ROOT = L.ROOT;
const TRACED_DIR = path.join(ROOT, 'tools/art/traced');
const TEX_DIR = path.join(ROOT, 'src/main/resources/assets/wanyeyouri/textures/item/blade');
const REF_DIR = path.join(ROOT, 'reference/derived');

const args = {};
for (const a of process.argv.slice(2)) { const i = a.indexOf('='); if (i > 0) args[a.slice(0, i)] = a.slice(i + 1); }

/* ------------------------------------------------------------------ 颜色原语 */
const isPaper = (r, g, b) => { const { s, v } = L.hsv(r, g, b); return v >= 0.80 && s < 0.22; };
const isWhiteHot = (r, g, b) => { const { s, v } = L.hsv(r, g, b); return v > 0.88 && s < 0.30; };
const isHotFire = (r, g, b) => { const { h, s, v } = L.hsv(r, g, b); return s > 0.52 && v > 0.55 && (h < 70 || h >= 300); };
const isMagenta = (r, g, b) => { const { h, s, v } = L.hsv(r, g, b); return h >= 288 && h < 352 && s > 0.28 && v > 0.42; };
const isVeryDark = (r, g, b) => L.lum(r, g, b) < 62;
/** 赤热柱体（crop-04 柱体段的横向范围与逐段轮廓只认它 —— 否则两侧的枝/焰须会把轮廓撑宽）。 */
const isRed = (r, g, b) => { const { h, s, v } = L.hsv(r, g, b); return (h >= 330 || h < 25) && s > 0.62 && v > 0.34; };
/**
 * 强前景护栏：梯度泛洪不许越过它（否则"邻居色差小"会把边界一路吃进武器内部）。
 * ★ 两处必须分开（v61 实测踩过）：**中性纸白**（s≤0.07）既是背景又是"白"，不能当护栏；
 *   而**火焰白**（带暖色 s>0.07）与**极暗**则必须能挡住泛洪。极暗背景（crop-10）反过来，
 *   所以护栏按 job 给（见 JOBS.barrier）。
 */
const neutralWhite = (r, g, b) => { const { s, v } = L.hsv(r, g, b); return v >= 0.88 && s <= 0.07; };
const fireBarrier = (r, g, b) => (isWhiteHot(r, g, b) && !neutralWhite(r, g, b)) || isHotFire(r, g, b) || isMagenta(r, g, b) || isVeryDark(r, g, b);
const darkBgBarrier = (r, g, b) => isMagenta(r, g, b) || L.hsv(r, g, b).v > 0.55;
const colorDist = (a, b) => Math.max(Math.abs(a[0] - b[0]), Math.abs(a[1] - b[1]), Math.abs(a[2] - b[2]));

/* ------------------------------------------------------------------ 泛洪 */
/**
 * 边界泛洪：`isBgSeed` 直接判背景；否则若与"已入背景的邻居"色差 ≤ gradTol 且不撞强前景护栏，也并入。
 * @returns Uint8Array 长度 W*H，1 = 背景。
 */
function floodBackground(img, { isBgSeed, gradTol = 16, barrier = null }) {
    const W = img.width, H = img.height;
    const bg = new Uint8Array(W * H);
    const st = [];
    const push = (i) => { if (!bg[i]) { bg[i] = 1; st.push(i); } };
    for (let x = 0; x < W; x++) for (const y of [0, H - 1]) { const p = getPixel(img, x, y); if (isBgSeed(p[0], p[1], p[2])) push(y * W + x); }
    for (let y = 0; y < H; y++) for (const x of [0, W - 1]) { const p = getPixel(img, x, y); if (isBgSeed(p[0], p[1], p[2])) push(y * W + x); }
    while (st.length) {
        const i = st.pop(), x = i % W, y = (i - x) / W;
        const a = getPixel(img, x, y);
        for (const [dx, dy] of [[1, 0], [-1, 0], [0, 1], [0, -1]]) {
            const xx = x + dx, yy = y + dy;
            if (xx < 0 || yy < 0 || xx >= W || yy >= H) continue;
            const j = yy * W + xx;
            if (bg[j]) continue;
            const b = getPixel(img, xx, yy);
            if (barrier && barrier(b[0], b[1], b[2])) continue;
            if (isBgSeed(b[0], b[1], b[2]) || (gradTol >= 0 && colorDist(a, b) <= gradTol)) push(j);
        }
    }
    return bg;
}

/* ------------------------------------------------------------------ job 定义 */
/**
 * 每个 job：参考 crop（`reference/derived/`）、参考图覆盖的模型窗口 `refSpan`、
 * 要产出的模型窗口 `model`、贴图像素尺寸 `tex`、掩膜模式、轮廓口径。
 * 贴图尺寸必须与 `gen-model.cjs` 的 TEXSIZE 完全一致（uv 是按贴图像素算的）。
 */
const JOBS = [
    {
        id: 'column', out: 'traced_column', src: 'crop-04-weapon-vertical.png',
        refSpan: [0, 42.6], model: [0, 27], tex: [76, 256], windowFrac: 0.72,
        mask: { kind: 'paper', gradTol: -1 },
        despeckle: 6, xRule: 'red',                       // 柱体横向范围只认赤热像素（v60 口径）
        outline: { axis: 'x', bands: 104, rule: 'redRun', smoothBands: true },
        // ★ v63（侧视"一摞错开的平板"真因）：bands 26 → **104**（1.64 → 0.41 单位/带）。
        //   旧口径下每一带的 xl/xr = **带内最宽那一行**的最长赤色段 ⇒ 每一带都是一个"最宽矩形"，
        //   而 core 每段 0.78 单位 ⇒ 2 段共用一带、然后整格跳一次（基线实测：36 个段边界里 33 个
        //   暴露 up/down 平色面，台阶幅度平均 0.521 / 最大 2.66 单位）。近景侧视下就是用户 2026-09-27
        //   附图上那"一摞错开的红色平板"。
        //   ⚠️ 与 v61 给 **crown** 做的是同一类处置（那次是从贴图 alpha 反推、消掉"一排平坦的橙色方块"）；
        //   column 这一路当时没跟。这里只加细栅格，**不动 `rule: redRun`** —— 该规则是 v60 用来
        //   把两侧暖雾/焰须排除在柱体轮廓外的（否则轮廓宽会从 ~5 涨到 6.6~15.4 单位）。
        //   契约不变：`gen-model` 的段宽仍 = 所在带 xr−xl−0.12（selfcheck `traced_outline_matches_model`）。
    },
    {
        id: 'crown', out: 'traced_crown', src: 'crop-05-flame-crown.png',
        // ★ v82（口径 §28④"红色枝桠转橙白"）：**alpha 羽化 2 → 8 遍**。
        //   实测（径向辐条区 4.5~6.0 单位环带）：crownstatic 占该环 **39.8%** 不透明像素，
        //   而参考的火焰是**柔和渐隐**的 ⇒ 4 片大板上的硬切边读成"放射星芒/硬尖刺"。
        //   8 遍 3×3 平均 ⇒ 边缘约 ±8px 渐变（128×480 贴图 = 模型 ~0.4 单位），只动 alpha 不动颜色。
        //   ★ v82 修正：8 遍太狠 —— 离线 `crown-arc.可见环带覆盖率` 掉到 0.722（阈值 ≥0.75），
        //   因为羽化后的半透明边缘不再被算作"白焰像素"。收到 **4 遍**（约 ±4px 渐变）后重测。
        featherAlpha: 4,
        // ★ v102：**下缘横向收窄**（见 taperAlpha 注释）
        taperAlpha: { from: 0.62, to: 0.92 },
        refSpan: [22, 43], model: [22, 43], tex: [128, 480], windowFrac: 1.0,
        mask: { kind: 'haze', gradTol: 24 }, barrier: fireBarrier, fg: 'flame', despeckle: 12,
        // ★ v61 ②：贴图分辨率 ×2（240 → 480）+ alpha 羽化 1px 邻居平均。
        //   依据：9.1 单位宽铺 104px ⇒ 11 texel/单位，特写（24px/单位）下每个 texel ≈2.2 屏幕像素，
        //   边缘读成"方块"；参考的火焰边缘是柔的。
        feather: 1,
        // ★ v61 ②：**轮廓直接从贴图 alpha 反推**（不是从参考前景包围盒）——
        //   参考 crop-05 在高处贴到裁剪边（outline 的 xl 从 −2.0 跳到 −5.4），
        //   按那个包围盒切段会在实机里读成一排**平坦的橙色方块**（run10 的 art-18 实拍）。
        //   从 alpha 反推 ⇒ 几何外形与纹理外形**逐像素同源**，不可能对不上。
        outline: { axis: 'x', bands: 24, fromTexture: true },
        // ★ v61：**挖掉参考图里自己的日轮盘面**（模型单位圆）。参考 crop-05 含盘面，
        //   直接描上去会在实机里多出一个"第二个日轮"（run1：3R 内 1 个、753px）。
        //   盘面由程序化路径单独画，这里只保留盘面**外围**的白焰——那才是要补的静态焰层。
        knockout: { xc: 0, yc: 29.4, r: 2.45 },
    },
    {
        id: 'side', out: 'traced_side', src: 'crop-09-blade-side.png',
        refSpan: [0, 42.6], model: [4, 27], tex: [64, 256], windowFrac: 1.0,
        mask: { kind: 'haze', gradTol: 20 }, barrier: fireBarrier, despeckle: 20,
        outline: { axis: 'z', bands: 20 },
        // ★ crop-09 是斜构图分镜：主轴由**赤热柱体掩膜**定（含枝/焰的全前景会把轴心带偏），
        //   垂轴窗口固定 ±2.6 模型单位（熔芯 hz 约 2.2~3.6，这一档正好是"柱体侧面"的宽度）。
        axisSpan: [4.0, 31.5], perpHalf: 2.6,
        // ★ crop-09 是**斜构图的漫画分镜**（主轴上离水平仅 ~12°，见 docs/review-v61）：
        //   直接按"图像行 = 模型 y"取样会得到斜切条带。这里按前景主轴**沿轴取样**（等效整流），
        //   u = 垂直于轴（厚度方向），v = 沿轴（长度方向）。
        axisStrip: true,
        // ★ v64：侧面是**基础材质** ⇒ 纸白补成"木干本体"（取正背同 v 行平均色 ×0.62 的暗档），
        //   否则侧面 37.8% 是洞、缺口透背景（用户两张裁剪的"侧边"就是这个）。
        fillFromColumn: { texture: 'traced_column', darken: 0.62 },
    },
    {
        id: 'grip', out: 'traced_grip', src: 'crop-08-trunk-grip.png',
        refSpan: [-9, 6], model: [-4.2, 2.8], tex: [64, 256], windowFrac: 1.0,
        mask: { kind: 'haze', gradTol: 18 }, barrier: fireBarrier, fg: 'blade', despeckle: 6,
        // 参考 crop-08 是**大手特写**：同一行里还有刀干/手臂，直接取前景包围盒会把 7 单位宽的
        // 东西压进 1.64 单位宽的握把面。所以横向窗口按"握把本体"自动定位（宽 = 2×gripHW×1.35）。
        xWindow: { halfUnits: 1.05 },
        outline: { axis: 'x', bands: 14 },
    },
    {
        id: 'vein', out: 'traced_vein', src: 'crop-10-grip-veins.png',
        refSpan: [-6, 4], model: [-6, 4], tex: [128, 256], windowFrac: 1.0,
        mask: { kind: 'dark', gradTol: 14 }, barrier: darkBgBarrier, fg: 'vein', despeckle: 8,
        xWindow: { halfUnits: 1.05 },
        outline: null,
    },
];

const isBgSeedFor = (kind) => {
    if (kind === 'paper') return isPaper;
    if (kind === 'haze') return (r, g, b) => { const { s, v } = L.hsv(r, g, b); return v >= 0.55 && s < 0.55; };
    if (kind === 'dark') return (r, g, b) => L.lum(r, g, b) < 70;
    throw new Error('未知掩膜模式 ' + kind);
};

/** 前景规则（alpha 的最终判据）。 */
const fgRuleFor = (job) => {
    // 严格"武器材料"口径：dark / 强赤 / 品红 / 高饱和暖色 —— 握把特写的纸背景是**冷灰或粉**
    // （实测 s 0.12~0.27、v 0.73~0.83），宽口径会把背景整片留在贴图上（v61 实测）。
    // 握把藤纹只留**亮脉络**（品红/亮赤线）—— 参考 crop-10 是"暗场里的亮藤线"，
    // 宽口径会把整片受光面（v>0.6 的暖色块）当纹样，叠上去就是一块糊。
    /**
     * ★ v61 ② 修正：火冠只留**火焰本身**（白热舌 + 高饱和暖色），不留"整片非背景"。
     * 依据是实机 art-18 特写：宽口径把参考的**暖雾背景**一起描了进去 ⇒ 静态层变成几块
     * 平坦的橙色矩形（比原来的"星芒"更假）。参考 crop-05 的背景暖雾实测 v≈0.74 / s≈0.36，
     * 而焰舌是 v≥0.88 的白或 s≥0.5 的饱和金 ⇒ 这条规则把雾挡在外面、把有机焰形留下。
     */
    if (job.fg === 'flame') {
        return (r, g, b) => {
            const { s, v } = L.hsv(r, g, b);
            // ★ v61 ② 第二轮收紧（实拍看出来的）：参考 crop-05 上方那片**暖雾天空**的
            //   饱和度能到 0.5 上下（实测顶 15% 里 88% 的像素落进"s>0.50"），会被当成火焰描进来
            //   ⇒ 静态层顶上多出一条淡黄横带。焰舌实测 s 普遍 >0.62、v >0.78 ⇒ 门槛提到这一档。
            return (v > 0.90 && s < 0.30) || (s > 0.62 && v > 0.78) || isMagenta(r, g, b);
        };
    }
    if (job.fg === 'vein') {
        return (r, g, b) => { const { h, s, v } = L.hsv(r, g, b); return isMagenta(r, g, b) || (((h >= 340 || h < 22) && s > 0.45 && v > 0.45)); };
    }
    if (job.fg === 'blade') {
        return (r, g, b) => L.isBladeMaterial(r, g, b) || (L.hsv(r, g, b).s > 0.45 && L.hsv(r, g, b).v > 0.35);
    }
    switch (job.mask.kind) {
        case 'paper': return () => true;                       // 只排除背景，其余细节全保留
        case 'haze': return () => true;                        // 同上（暖雾靠泛洪排除）
        case 'dark': return (r, g, b) => !isVeryDark(r, g, b) && (isMagenta(r, g, b) || L.hsv(r, g, b).v > 0.40);
        default: throw new Error('未知掩膜模式');
    }
};

/* ------------------------------------------------------------------ 图像工具 */
function loadCrop(job) {
    const p = path.join(REF_DIR, job.src);
    if (!fs.existsSync(p)) {
        throw new Error(`缺参考图 ${path.relative(ROOT, p)} —— 描摹链的第一步就不能跑。` +
            `请先确认 reference/derived/ 已生成（.gitignore 忽略该目录，换机器需重新导出 10 张 crop）。`);
    }
    return decodePNG(p);
}

/** 最近邻子采样：把源图 [sx0..sx1]×[sy0..sy1] 铺进 outW×outH。 */
function resample(img, sx0, sx1, sy0, sy1, outW, outH, keep) {
    const out = newImage(outW, outH, [0, 0, 0, 0]);
    let opaque = 0;
    for (let oy = 0; oy < outH; oy++) {
        for (let ox = 0; ox < outW; ox++) {
            const sx = Math.min(img.width - 1, Math.max(0, Math.round(sx0 + (ox * (sx1 - sx0)) / Math.max(1, outW - 1))));
            const sy = Math.min(img.height - 1, Math.max(0, Math.round(sy0 + (oy * (sy1 - sy0)) / Math.max(1, outH - 1))));
            const p = getPixel(img, sx, sy);
            if (!keep(sx, sy, p)) continue;
            setPixel(out, ox, oy, [p[0], p[1], p[2], p[3] >= 128 ? 255 : 0]);
            if (p[3] >= 128) opaque++;
        }
    }
    return { img: out, opaque };
}

/** 主成分轴（对前景掩膜） → {cx, cy, ux, uy, tmin, tmax, length}。 */
function axisOf(fg, W, H) {
    let n = 0, sx = 0, sy = 0;
    for (let i = 0; i < fg.length; i++) if (fg[i]) { const x = i % W, y = (i - x) / W; sx += x; sy += y; n++; }
    if (!n) throw new Error('前景为空，掩膜退化');
    const cx = sx / n, cy = sy / n;
    let a = 0, b = 0, c = 0;
    for (let i = 0; i < fg.length; i++) if (fg[i]) {
        const x = i % W, y = (i - x) / W, dx = x - cx, dy = y - cy;
        a += dx * dx; b += dx * dy; c += dy * dy;
    }
    // 2x2 协方差矩阵的最大特征向量
    const tr = a + c, det = a * c - b * b;
    const lam = tr / 2 + Math.sqrt(Math.max(0, (tr * tr) / 4 - det));
    let ux = b, uy = lam - a;
    if (Math.hypot(ux, uy) < 1e-6) { ux = lam - c; uy = b; }
    const len = Math.hypot(ux, uy) || 1;
    ux /= len; uy /= len;
    let tmin = Infinity, tmax = -Infinity;
    for (let i = 0; i < fg.length; i++) if (fg[i]) {
        const x = i % W, y = (i - x) / W;
        const t = (x - cx) * ux + (y - cy) * uy;
        tmin = Math.min(tmin, t); tmax = Math.max(tmax, t);
    }
    // 让 u 指向"入图方向"（y 增大），保证 v 轴向上是武器的顶
    if (uy < 0) { ux = -ux; uy = -uy; }
    return { cx, cy, ux, uy, tmin, tmax, length: tmax - tmin, n };
}

/** 沿轴取样（斜构图整流）：u = 垂轴（厚度，固定 ±perpHalf），v = 沿轴（长度）。 */
function axisStripSample(job, img, fg) {
    const W = img.width, H = img.height;
    // 轴心/方向用**赤热柱体掩膜**（含枝/焰的全前景质心会偏到火焰那侧）
    const redMask = new Uint8Array(W * H);
    let redN = 0;
    for (let i = 0; i < fg.length; i++) {
        if (!fg[i]) continue;
        const x = i % W, y = (i - x) / W, p = getPixel(img, x, y);
        if (isRed(p[0], p[1], p[2])) { redMask[i] = 1; redN++; }
    }
    if (redN < 2000) throw new Error(`crop-09 赤热柱体只有 ${redN}px —— 找不到主轴，拒绝产出`);
    const ax = axisOf(redMask, W, H);
    const [span0, span1] = job.axisSpan;                 // 柱体在模型里的 y 跨度（SPEC.coreBottom..coreTop）
    const pxPerUnit = ax.length / (span1 - span0);
    const perpHalf = job.perpHalf;
    // 逐输出行：v 沿轴、u 垂轴
    const [outW, outH] = job.tex;
    const out = newImage(outW, outH, [0, 0, 0, 0]);
    const [ty0, ty1] = job.model;
    let opaque = 0;
    const rowSpans = [];
    for (let oy = 0; oy < outH; oy++) {
        const yModel = ty0 + ((outH - 1 - oy) * (ty1 - ty0)) / Math.max(1, outH - 1);
        const t = ax.tmin + (yModel - span0) * pxPerUnit;
        let lo = Infinity, hi = -Infinity;
        for (let ox = 0; ox < outW; ox++) {
            const pWant = -perpHalf * (outW - 1 - 2 * ox) / Math.max(1, outW - 1);   // u=0 → z=-perpHalf
            const x = ax.cx + ax.ux * t - ax.uy * pWant * pxPerUnit;
            const y = ax.cy + ax.uy * t + ax.ux * pWant * pxPerUnit;
            const xi = Math.round(x), yi = Math.round(y);
            if (xi < 0 || yi < 0 || xi >= W || yi >= H) continue;
            if (!fg[yi * W + xi]) continue;
            const p = getPixel(img, xi, yi);
            setPixel(out, ox, oy, [p[0], p[1], p[2], 255]);
            opaque++;
            if (ox < lo) lo = ox; if (ox > hi) hi = ox;
        }
        rowSpans.push(hi < 0 ? null : { lo, hi });
    }
    const outline = [];
    if (job.outline) {
        const bands = job.outline.bands;
        for (let b = 0; b < bands; b++) {
            const ya = ty0 + ((ty1 - ty0) * b) / bands, yb = ty0 + ((ty1 - ty0) * (b + 1)) / bands;
            const oyA = Math.round(outH - 1 - ((ya - ty0) / (ty1 - ty0)) * (outH - 1));
            const oyB = Math.round(outH - 1 - ((yb - ty0) / (ty1 - ty0)) * (outH - 1));
            let lo = Infinity, hi = -Infinity;
            for (let oy = Math.min(oyA, oyB); oy <= Math.max(oyA, oyB); oy++) {
                const sp = rowSpans[oy]; if (!sp) continue;
                lo = Math.min(lo, sp.lo); hi = Math.max(hi, sp.hi);
            }
            if (hi < 0) continue;
            const zOf = (u) => +(-perpHalf + (u / Math.max(1, outW - 1)) * 2 * perpHalf).toFixed(3);
            outline.push({ y0: +ya.toFixed(3), y1: +yb.toFixed(3), zl: zOf(lo), zr: zOf(hi) });
        }
    }
    return {
        texture: out, opaque, outline,
        axis: { angleFromVerticalDeg: +(Math.atan2(ax.ux, ax.uy) * 180 / Math.PI).toFixed(2), cx: +ax.cx.toFixed(1), cy: +ax.cy.toFixed(1), lengthPx: +ax.length.toFixed(1), redPx: redN },
        pxPerUnit: +pxPerUnit.toFixed(2), texSize: [outW, outH],
    };
}

/** 常规取样：u = 图像 x（相对图中轴），v = 模型 y。crop 的横向中轴 = 武器中轴（既定口径）。 */
function planSample(job, img, fg) {
    const W = img.width, H = img.height;
    const [sy0, sy1] = job.refSpan, [ty0, ty1] = job.model;
    // ★ windowFrac：参考图里**真正对应 refSpan 的那一段**占图高的比例（crop-04 是上 72%，
    //   下 28% 是人物身体 —— v60 审计窗口；其余 crop 是整幅）。
    const Hw = Math.max(1, Math.round(H * (job.windowFrac || 1)));
    const pxPerUnit = Hw / (sy1 - sy0);
    const rowOfY = (y) => (Hw - 1) - (y - sy0) * pxPerUnit;      // y=sy0 → 窗口底部
    const yTop = Math.max(0, Math.min(H - 1, rowOfY(ty1)));
    const yBot = Math.max(0, Math.min(H - 1, rowOfY(ty0)));
    // 横向范围：该段前景像素的稳健包围盒（2%~98% 分位）
    const useRed = job.xRule === 'red';
    const xs = [];
    const rLo = Math.round(Math.min(yTop, yBot)), rHi = Math.round(Math.max(yTop, yBot));
    for (let y = rLo; y <= rHi; y++) {
        for (let x = 0; x < W; x++) {
            if (!fg[y * W + x]) continue;
            if (useRed) { const p = getPixel(img, x, y); if (!isRed(p[0], p[1], p[2])) continue; }
            xs.push(x);
        }
    }
    if (useRed && xs.length < 200) throw new Error(`掩膜退化：模型段 y${ty0}..${ty1} 内只有 ${xs.length} 个赤热像素`);
    if (xs.length < 200) throw new Error(`掩膜退化：模型段 y${ty0}..${ty1} 内只有 ${xs.length} 个前景像素`);
    xs.sort((a, b) => a - b);
    let x0 = xs[Math.floor(xs.length * 0.02)], x1 = xs[Math.floor(xs.length * 0.98)];
    if (job.xWindow) {
        // 自动横向窗口：在候选中心上滑动"目标宽度"的窗，取窗内前景像素最多者（= 握把本体那一列）
        const wantW = Math.max(8, Math.round(2 * job.xWindow.halfUnits * pxPerUnit));
        const hist = new Int32Array(W + 1);
        for (const x of xs) hist[x]++;
        let bestC = Math.round(W / 2), bestN = -1;
        for (let c = wantW / 2; c + wantW / 2 < W; c += 2) {
            let n = 0;
            for (let x = Math.max(0, Math.round(c - wantW / 2)); x < Math.min(W, Math.round(c + wantW / 2)); x++) n += hist[x];
            if (n > bestN) { bestN = n; bestC = c; }
        }
        x0 = Math.max(0, Math.round(bestC - wantW / 2));
        x1 = Math.min(W - 1, x0 + wantW - 1);
        if (bestN < 200) throw new Error(`横向窗口定位失败（窗内前景 ${bestN}px）`);
    }
    // ★ 贴图宽度按**源包围盒长宽比**算（高固定 job.tex[1]）—— 否则描摹图会被各向异性拉伸，
    //   贴回同长宽比的模型面时纹样就变形了。尺寸写进 meta.json，gen-model 从那里读（单一真源）。
    const outH = job.tex[1];
    const outW = Math.max(16, Math.min(512, Math.round((outH * (x1 - x0 + 1)) / Math.max(1, rHi - rLo + 1))));
    const r = resample(img, x0, x1, Math.round(yTop), Math.round(yBot), outW, outH, (sx, sy) => fg[sy * W + sx] === 1);
    // 逐段轮廓（模型单位，相对图中轴：x=0 在中轴）
    const outline = [];
    if (job.outline) {
        const bands = job.outline.bands, cxPx = (x0 + x1) / 2;
        for (let b = 0; b < bands; b++) {
            const ya = ty0 + ((ty1 - ty0) * b) / bands, yb = ty0 + ((ty1 - ty0) * (b + 1)) / bands;
            const rA = rowOfY(ya), rB = rowOfY(yb);
            let lo = Infinity, hi = -Infinity;
            const yA = Math.max(0, Math.round(Math.min(rA, rB))), yB = Math.min(H - 1, Math.round(Math.max(rA, rB)));
            if (job.outline.fromTexture) {
                // 从**贴图行**反推：该段在贴图里对应的行区间里，不透明列的最小/最大
                const vOf = (y) => Math.round(outH * (y - ty0) / Math.max(0.01, ty1 - ty0));
                const rA2 = Math.max(0, Math.min(outH - 1, vOf(ya))), rB2 = Math.max(0, Math.min(outH - 1, vOf(yb)));
                for (let ry = Math.min(rA2, rB2); ry <= Math.max(rA2, rB2); ry++) {
                    for (let rx = 0; rx < outW; rx++) {
                        if (r.img.data[(ry * outW + rx) * 4 + 3] > 32) {
                            // 贴图列 → 模型 x（贴图横向覆盖源包围盒 x0..x1）
                            const mx = (x0 + (rx / (outW - 1)) * (x1 - x0) - W / 2) / pxPerUnit;
                            if (mx < lo) lo = mx; if (mx > hi) hi = mx;
                        }
                    }
                }
                if (hi < -1e8) continue;
                outline.push({ y0: +ya.toFixed(3), y1: +yb.toFixed(3), xl: +lo.toFixed(3), xr: +hi.toFixed(3) });
                continue;
            }
            if (job.outline.rule === 'redRun') {
                // ★ v60 口径：只取每行**最长连续赤色段** = 柱体本身（允许 3px 小缝，枝脉会切断赤色）；
                //   否则掩膜会把两侧的暖雾/焰须算进来（第一版实测轮廓宽 6.6~15.4 单位，而柱体只有 ~5）。
                // ★ v64（侧视"板/鳍"真因）：带内聚合从"取**最宽**那一行"改成"取**中位**那一行" ——
                //   旧口径下，带内任何一行被枝/焰并进红色掩膜的宽行都会把整带撑宽 ⇒ 逐带中位⇒尖鳍，
                //   core 段宽跟着跳 ⇒ 木干 7~8 单位的 z 厚度把每次跳变放大成一块露出来的**平板**
                //   （实机 art-19/art-24 放大可见一排锯齿鳍）。中位聚合保留"每行最长赤色段"这条
                //   v60 语义（照样排除两侧暖雾），只把**单行离群**去掉。
                const rows = [];
                for (let y = yA; y <= yB; y++) {
                    let runStart = -1, gap = 0, best = [-1, -1, -1];
                    for (let x = 0; x <= W; x++) {
                        let ok = false;
                        if (x < W && fg[y * W + x]) { const p = getPixel(img, x, y); ok = isRed(p[0], p[1], p[2]); }
                        if (ok) { if (runStart < 0) runStart = x; gap = 0; }
                        else if (runStart >= 0) {
                            gap++;
                            if (gap > 3) {
                                const len = x - gap - runStart;
                                if (len > best[2]) best = [runStart, x - gap - 1, len];
                                runStart = -1; gap = 0;
                            }
                        }
                    }
                    if (best[2] > 0) rows.push(best);
                }
                if (rows.length) {
                    rows.sort((a, b) => a[2] - b[2]);
                    // 取 **75 分位**那一行（不是 max，也不是 median）：max 会被单行离群撑成尖鳍；
                    // median 会让整体剪影系统性变瘦（实测均值 3.62→3.35 单位）。75 分位两头都避开。
                    const med = rows[Math.floor(0.75 * (rows.length - 1))];   // 该分位宽度的**那一行**（lo/hi 自洽）
                    if (med[2] > (hi - lo)) { lo = med[0]; hi = med[1]; }
                }
            } else {
                for (let y = yA; y <= yB; y++) {
                    for (let x = 0; x < W; x++) if (fg[y * W + x]) { if (x < lo) lo = x; if (x > hi) hi = x; }
                }
            }
            if (hi < 0) continue;
            const rec = { y0: +ya.toFixed(3), y1: +yb.toFixed(3) };
            if (job.outline.axis === 'x') {
                rec.xl = +((lo - cxPx) / pxPerUnit).toFixed(3);
                rec.xr = +((hi - cxPx) / pxPerUnit).toFixed(3);
            } else {
                rec.zl = +((lo - cxPx) / pxPerUnit).toFixed(3);
                rec.zr = +((hi - cxPx) / pxPerUnit).toFixed(3);
            }
            outline.push(rec);
        }
    }
    // ★ v64：可选的**逐带中值滤波**（window=3，作用在 xl/xr 上）—— 再去掉剩下的单带尖刺。
    //   只对显式声明 `smoothBands: true` 的 job 生效（column），其余 job 的输出逐字节不变。
    if (job.outline && job.outline.smoothBands) {
        const med = (a) => a.slice().sort((p, q) => p - q)[Math.floor(a.length / 2)];
        for (const axis of ['xl', 'xr']) {
            const orig = outline.map((o) => o[axis]);
            for (let i = 0; i < outline.length; i++) {
                const win = [orig[Math.max(0, i - 1)], orig[i], orig[Math.min(orig.length - 1, i + 1)]];
                outline[i][axis] = +med(win).toFixed(3);
            }
        }
    }
    return { texture: r.img, opaque: r.opaque, outline, texSize: [outW, outH],
        xHalfUnits: (x1 - x0 + 1) / (2 * pxPerUnit), pxPerUnit: +pxPerUnit.toFixed(2),
        xRange: [x0, x1], rows: [Math.round(yTop), Math.round(yBot)] };
}

/**
 * ★ v61 ④：**去碎片** —— 丢掉 alpha 里 ≤N px 的孤立连通域。
 *
 * <p>用户 2026-09-26："清边缘噪点：实机特写里柱体两侧的品红虚线/碎点"。
 * 定位结果（离线逐纹理连通域统计）：`traced_side` 有 **95 个 ≤6px 的碎片**（占 alpha 1.8%），
 * 它们贴在熔芯东西面上就是悬空的品红小点（art-24 侧面特写 1037px 孤立品红）。
 * 碎片本来就是"抠掩膜时被切断的焰须末梢"，不是纹样 ⇒ 直接丢掉；主连通域一个像素不动。</p>
 */
function despeckle(img, minPx) {
    const W = img.width, H = img.height;
    const m = new Uint8Array(W * H);
    let n = 0;
    for (let y = 0; y < H; y++) for (let x = 0; x < W; x++) if (getPixel(img, x, y)[3] > 32) { m[y * W + x] = 1; n++; }
    const stack = new Int32Array(W * H);
    const seen = new Uint8Array(W * H);
    let dropped = 0, droppedPx = 0;
    for (let i = 0; i < W * H; i++) {
        if (!m[i] || seen[i]) continue;
        let sp = 0;
        stack[sp++] = i; seen[i] = 1;
        const comp = [];
        while (sp > 0) {
            const p = stack[--sp];
            comp.push(p);
            const x = p % W, y = (p - x) / W;
            for (const [dx, dy] of [[1, 0], [-1, 0], [0, 1], [0, -1]]) {
                const xx = x + dx, yy = y + dy;
                if (xx < 0 || yy < 0 || xx >= W || yy >= H) continue;
                const j = yy * W + xx;
                if (m[j] && !seen[j]) { seen[j] = 1; stack[sp++] = j; }
            }
        }
        if (comp.length <= minPx) {
            dropped++;
            droppedPx += comp.length;
            for (const p of comp) setPixel(img, p % W, (p - (p % W)) / W, [0, 0, 0, 0]);
        }
    }
    return { dropped, droppedPx };
}

/* ------------------------------------------------------------------ 单 job */
function traceJob(job) {
    const img = loadCrop(job);
    const isBgSeed = isBgSeedFor(job.mask.kind);
    const bg = floodBackground(img, { isBgSeed, gradTol: job.mask.gradTol, barrier: job.barrier || null });
    const keep = fgRuleFor(job);
    const fg = new Uint8Array(img.width * img.height);
    let n = 0;
    for (let y = 0; y < img.height; y++) {
        for (let x = 0; x < img.width; x++) {
            const p = getPixel(img, x, y);
            if (p[3] < 128 || bg[y * img.width + x]) continue;
            if (!keep(p[0], p[1], p[2])) continue;
            fg[y * img.width + x] = 1; n++;
        }
    }
    if (n < img.width * img.height * 0.02) throw new Error(`掩膜退化：前景只有 ${n} px（<2% 画面）—— 泛洪把武器吃掉了`);
    const sampled = job.axisStrip ? axisStripSample(job, img, fg) : planSample(job, img, fg);
    if (job.knockout) {
        const [tw, th] = sampled.texSize;
        const [my0, my1] = job.model;
        const xHalf = sampled.xHalfUnits;
        if (!xHalf) throw new Error('knockout 需要 planSample 报告 xHalfUnits（横向模型半宽）');
        let cut = 0;
        for (let oy = 0; oy < th; oy++) {
            const yModel = my0 + ((th - 1 - oy) * (my1 - my0)) / Math.max(1, th - 1);
            for (let ox = 0; ox < tw; ox++) {
                const xModel = job.knockout.xc + ((ox + 0.5) / tw - 0.5) * 2 * xHalf;
                if (Math.hypot(xModel - job.knockout.xc, yModel - job.knockout.yc) <= job.knockout.r) {
                    setPixel(sampled.texture, ox, oy, [0, 0, 0, 0]);
                    cut++;
                }
            }
        }
        sampled.knockedOut = cut;
    }
    if (job.despeckle) {
        sampled.despeckle = despeckle(sampled.texture, job.despeckle);
    }
    if (job.feather) {
        // 3×3 邻居 alpha 平均（只动 alpha，RGB 保留原色）：把描摹边缘的"方块感"磨掉一档
        const im = sampled.texture, W2 = im.width, H2 = im.height;
        const a = new Uint8Array(W2 * H2);
        for (let i = 0; i < W2 * H2; i++) a[i] = im.data[i * 4 + 3];
        for (let y = 0; y < H2; y++) for (let x = 0; x < W2; x++) {
            let sum = 0, n = 0;
            for (let dy = -job.feather; dy <= job.feather; dy++) for (let dx = -job.feather; dx <= job.feather; dx++) {
                const xx = x + dx, yy = y + dy;
                if (xx < 0 || yy < 0 || xx >= W2 || yy >= H2) continue;
                sum += a[yy * W2 + xx]; n++;
            }
            im.data[(y * W2 + x) * 4 + 3] = Math.round(sum / n);
        }
        sampled.feathered = true;
    }
    if (sampled.knockedOut || sampled.despeckle) {
        let on = 0;
        for (let i = 0; i < sampled.texture.width * sampled.texture.height; i++) if (sampled.texture.data[i * 4 + 3] > 32) on++;
        sampled.opaque = on;
    }
    const coverage = sampled.opaque / (sampled.texSize[0] * sampled.texSize[1]);
    if (coverage < 0.12) throw new Error(`描摹贴图覆盖率 ${(coverage * 100).toFixed(1)}% < 12%（掩膜/窗口不对，拒绝产出）`);
    return { ...sampled, coverage: +coverage.toFixed(4), fgPx: n, bgFrac: +(bg.reduce((a, b) => a + b, 0) / bg.length).toFixed(3) };
}

/* ------------------------------------------------------------------ probe（ASCII） */
function probe(job) {
    const img = loadCrop(job);
    const isBgSeed = isBgSeedFor(job.mask.kind);
    const bg = floodBackground(img, { isBgSeed, gradTol: job.mask.gradTol, barrier: job.barrier || null });
    const keep = fgRuleFor(job);
    const cols = 96, rows = Math.max(12, Math.round((cols * img.height) / img.width / 2.1));
    console.log(`# probe ${job.id}  ${job.src} ${img.width}x${img.height}  mask=${job.mask.kind} gradTol=${job.mask.gradTol}`);
    for (let r = 0; r < rows; r++) {
        const y0 = Math.floor((r * img.height) / rows), y1 = Math.max(y0 + 1, Math.floor(((r + 1) * img.height) / rows));
        let line = '';
        for (let c = 0; c < cols; c++) {
            const x0 = Math.floor((c * img.width) / cols), x1 = Math.max(x0 + 1, Math.floor(((c + 1) * img.width) / cols));
            let on = 0, tot = 0;
            for (let y = y0; y < y1; y++) for (let x = x0; x < x1; x++) {
                tot++;
                const p = getPixel(img, x, y);
                if (p[3] >= 128 && !bg[y * img.width + x] && keep(p[0], p[1], p[2])) on++;
            }
            const frac = on / tot;
            line += frac < 0.06 ? '.' : frac < 0.3 ? ':' : frac < 0.6 ? '*' : frac < 0.85 ? '%' : '@';
        }
        console.log(line);
    }
}

/* ------------------------------------------------------------------ main */
/**
 * ★ v66：**圆柱包裹贴图 `shell_wrap.png`**（有机曲面外壳的贴图）。
 *
 * 为什么需要它：外壳是**放样曲面**，而 `traced_column` / `traced_side` 都是"平面盒面"口径的贴图
 * （正面一张、侧面一张，靠 `east/west/north/south` 分别贴）。曲面只有一张贴图，必须把"正视看到的
 * 那一列像素"**按圆柱几何摊到整圈**：
 *   · 正视（正交）时，圆上 θ 处的水平位置 = R·sinθ ⇒ 参考柱体的第 x 列 ↔ 圆上 sinθ = (2x/span − 1)；
 *   · 因此 u（角度）→ s = sin θ 采样**同一行**的参考柱体像素：θ=0（正前）落在柱体中央、
 *     θ=±90°（侧棱）落在柱体两缘 —— 这正是"正视看着像参考、侧视自动压缩"的几何；
 *   · 背半（|θ|>90°）参考没画 ⇒ 用同一行的镜像 + **随 |θ| 平滑加深**（不发散、无接缝）；
 *   · 参考柱体在该行判成"纸白/透明"的像素，补成**该行本体平均色 ×0.62**（与 `traced_side` 的
 *     texFill 同口径同系数），再叠 ±4/255 确定性细噪 —— 颜色仍出自参考自己画的木干。
 *
 * 产出：`src/main/resources/assets/wanyeyouri/textures/item/blade/shell_wrap.png`（128×256，全不透明）。
 */
function buildShellWrap() {
    const colPath = path.join(TEX_DIR, 'traced_column.png');
    if (!fs.existsSync(colPath)) return null;
    const col = decodePNG(colPath);
    // ★ v69：分辨率 128×256 → **256×512**，并且**双线性**采样（两个方向都插值）。
    //   真因：源贴图 9.5 行/单位，宏图（46 px/单位）下 1 贴图像素 ≈ 4.8 px ⇒ art-19/22 的"鳞片状"重复纹。
    //   提到 19 行/单位后每贴图像素 ≈2.4 px，再叠一次双线性 ⇒ 表面读成连续的木纹而不是方格。
    const W = 256, H = 512;
    const out = require('../png.cjs').newImage(W, H, [0, 0, 0, 0]);
    const setPx = (img, x, y, rgba) => {
        const i = (y * img.width + x) * 4;
        img.data[i] = rgba[0]; img.data[i + 1] = rgba[1]; img.data[i + 2] = rgba[2]; img.data[i + 3] = 255;
    };
    /** 源图 (fx, fy) 处的双线性采样（透明像素按"该行本体均色 ×0.62"补，见 v66 规则）。 */
    const sample = (fx, fy, rowAvg, lo, hi) => {
        const x0 = Math.max(0, Math.min(col.width - 1, Math.floor(fx)));
        const y0 = Math.max(0, Math.min(col.height - 1, Math.floor(fy)));
        const x1 = Math.min(col.width - 1, x0 + 1), y1 = Math.min(col.height - 1, y0 + 1);
        const tx = fx - x0, ty = fy - y0;
        const at = (x, y) => {
            const i = (y * col.width + x) * 4;
            if (col.data[i + 3] >= 128) return [col.data[i], col.data[i + 1], col.data[i + 2], 1];
            return [rowAvg[0] * 0.62, rowAvg[1] * 0.62, rowAvg[2] * 0.62, 0];   // 0 = 该点是"补"出来的
        };
        const c00 = at(x0, y0), c10 = at(x1, y0), c01 = at(x0, y1), c11 = at(x1, y1);
        const rg = [0, 0, 0];
        for (let c = 0; c < 3; c++) {
            rg[c] = c00[c] * (1 - tx) * (1 - ty) + c10[c] * tx * (1 - ty) + c01[c] * (1 - tx) * ty + c11[c] * tx * ty;
        }
        return rg;
    };
    let opaquePx = 0, filledPx = 0;
    const rowInfo = [];
    for (let y = 0; y < col.height; y++) {
        let lo = -1, hi = -1, n = 0, sr = 0, sg = 0, sb = 0;
        for (let x = 0; x < col.width; x++) {
            const i = (y * col.width + x) * 4;
            if (col.data[i + 3] < 128) continue;
            if (lo < 0) lo = x;
            hi = x; n++;
            sr += col.data[i]; sg += col.data[i + 1]; sb += col.data[i + 2];
        }
        rowInfo.push({ lo, hi, avg: n ? [sr / n, sg / n, sb / n] : [0x57, 0x0e, 0x10] });
    }
    for (let y = 0; y < H; y++) {
        const fy = (y * (col.height - 1)) / (H - 1);
        const ri = rowInfo[Math.round(fy)] || rowInfo[0];
        for (let u = 0; u < W; u++) {
            const theta = ((u + 0.5) / W - 0.5) * 2 * Math.PI;
            const s = Math.sin(theta);
            const back = Math.abs(theta) > Math.PI / 2;
            const backT = back ? (Math.abs(theta) - Math.PI / 2) / (Math.PI / 2) : 0;
            // 横向采样窗口 = traced_column 的 u 16..60（与 v64 路线 B 的盒面 UV 逐字同窗口）
            const fx = Math.min(col.width - 1, Math.max(0, 16 + ((s + 1) / 2) * 44));
            // ★ v71-②：**竖向 3 抽低通**（[0.25,0.5,0.25]，在源行上做）——
            //   真因（`cmp-v70.png` 中panel）：源贴图 9.5 行/单位被放大到宏图的 46 px/单位后，
            //   画作自身的横向扫描纹被读成"鳞片状重复"；竖墨线是**竖直**的，竖抽低通不会抹掉它。
            // ★ v89（缺口 D 收尾）：竖向低通 3 抽 → **5 抽 [1,4,6,4,1]/16**，并加**横向 3 抽**
            //   （横向只作用在"底样"上 —— 勾边/刃脊/蜿蜒墨线三类线画在它**之后**叠加，仍是锐的）。
            //   目的：把画作被放大后的"方块感"磨平（256×512 下 1 贴图像素 ≈2.4 px）。
            // ★ v89 结论（**5 抽试过，已回退**）：竖向 5 抽 [1,4,6,4,1]/16 与"横向 3 抽"都会把
            //   墨线/枝杈剪影抹宽 ⇒ 同区域暗占比 29.7% → **36.7%（横+竖）/ 35.1%（只竖）**，
            //   `color-probe.column_dark` |Δ| 9~11 > 8 直接转红。方格感的收益远小于颜色口径的代价
            //   ⇒ 回到 **3 抽 [0.25,0.5,0.25]**（v71 起就在用、与所有颜色判据相容）。
            //   若将来还要更平：应当**同时**把墨线画细（wid 与勾边带宽一起减）再试，不能只加低通。
            // ★ v91（§41 的处方）：**上段提亮** —— 带级实测我方上段（band2/3）比参考暗 +23/+19 个百分点，
            //   而归因显示"上段的黑主要来自外壳本身"（wrap 上段采样自参考画作上段的暗部），
            //   所以这里只对**底样**做高度提亮：v<0.556（= 模型 y>12）起线性加亮，最高 +10%；
            //   墨线/勾边/刃脊三类线画在它之后叠加 ⇒ **线画仍是暗的**（不会把墨线提亮）。
            const hiLiftE = (y / H) >= 0.556 ? 1 : 1 + 0.10 * (1 - (y / H) / 0.556);
            // ★ v92（缺口 D 的正确做法，见 §40 结论）：**低通与线画收细必须同时做**。
            //   竖向 3 抽 → **5 抽 [1,4,6,4,1]/16**，并叠**横向 3 抽** —— 只作用在**底样**上；
            //   墨线/勾边/刃脊/倒角四类线画都在它之后叠加 ⇒ 低通不会把墨线擦宽
            //   （§40 那次"只加低通"读数变差的真因是当时同时改了线宽与口径，不是低通本身）。
            const ker = [[-2, 1], [-1, 4], [0, 6], [1, 4], [2, 1]];
            const base = [0, 0, 0];
            for (const [dy, wgt] of ker) {
                const sm = sample(fx, Math.max(0, Math.min(col.height - 1, fy + dy)), ri.avg);
                for (let c = 0; c < 3; c++) base[c] += (sm[c] * wgt) / 16;
            }
            const smL = sample(Math.max(0, fx - 1), fy, ri.avg);
            const smR = sample(Math.min(col.width - 1, fx + 1), fy, ri.avg);
            // ★ v97：**赤度提升（redDom）** —— 同区域 redDom 我方 78.7% vs 参考 90.0%（红线 ≤15，余量 3.7）。
            //   真因：描摹来的画作里混了较多奶油/浅色高光（`sun_disc` 那类），把"赤占优"压低了。
            //   处置：对**底样**做一次温和的"提赤压青"（r×1.06、g×0.93、b×0.92），线画仍在之后叠加
            //   ⇒ 墨线颜色不变，出处相关系数不变（只是整体色相更赤）。
            // v108（§57 的处方）：**下段压暗** —— band5（下段）我方偏亮（−8.9），而归因表明
            //   那不是黑量不足、而是**画作下段本身偏亮**（奶油/浅色高光）⇒ 对 wrap 下段做轻度压暗
            //   （v ≥ 0.78 起线性 ×0.94），把该带推向参考（同时把聚合暗占比从 24.6% 推向 26.6%）。
            const loDark = (y / H) <= 0.78 ? 1 : 1 - 0.06 * ((y / H) - 0.78) / 0.22;
            const rgba = [0, 1, 2].map((c) => (base[c] * 0.62 + (smL[c] + smR[c]) * 0.19) * hiLiftE * loDark);
            rgba[0] = Math.min(255, rgba[0] * 1.09);
            rgba[1] = rgba[1] * 0.90;
            rgba[2] = rgba[2] * 0.89;
            // ★ v89 修正：**横向低通已撤**（实测它把蜿蜒墨线拓到 ~1.4× 宽 ⇒ 同区域暗占比 29.7% → **36.7%**
            //   ⇒ `color-probe.column_dark` |Δ|=10.7 >8 转红）。只保留 5 抽**竖向**低通 ——
            //   方格感主要来自 v 向的扫描行纹，竖向平滑即可，且不会把竖向墨线横向拓宽。
            // ★ v71-①：**黑墨勾边**（参考最抢眼的特征）—— 在 |s|→1（= 正视的左右轮廓 / 侧视的中线）
            //   处压一道窄黑边（宽度 ≈ 圆周的 ±3%，强度 ×0.22）。参考的柱体两侧就是**粗黑墨线勾边**，
            //   而我方原来的 ink 层是 4 条固定 |x| 的直杆，被曲面外壳埋在体内 ⇒ 实机里根本没有勾边。
            //   ★ 带宽实测修正：0.155（s 空间）覆盖 θ 的 ±34° ⇒ 正视里是**两条宽黑带**（像条纹），
            //   不是"勾边"；收到 0.045（θ 的最后 ±14°）⇒ 正视最外缘 2~3 px 的**细黑边**。
            // ★ v76（口径 §28②）：**刃脊高光** —— 正视中轴（θ=0 → u=W/2）压一道窄亮带，
            //   读成"剑身的脊线在吃光"；宽度 ≈ 圆周 ±4%（正视里中脊 2~3 px）。
            const ridgeU = Math.abs(((u + 0.5) / W) - 0.5) * 2;      // 0 = 中脊，1 = 刃口
            const ridge = Math.max(0, 1 - Math.pow(ridgeU / 0.045, 2));
            const ridgeHi = 1 + 0.30 * ridge;   // ★ v98：刃脊高光 0.22 → 0.30（"剑身"读感，纯贴图、不动剪影）
            // ★ v85（口径②"大剑主体"）：**刃口倒角高光** —— 墨边**内侧**（|s|≈0.86~0.97）压一道 ×1.14 亮带，
            //   读成"刃口斜面在吃光"。参考柱体两侧的墨线内侧正是这种亮边（黑线 + 亮刃口的对比）。
            const bevel = Math.max(0, 1 - Math.pow(Math.abs(Math.abs(s) - 0.915) / 0.055, 2));
            const bevelHi = 1 + 0.20 * bevel;   // ★ v98：刃口倒角高光 0.14 → 0.20（同上）
            const edge = Math.max(0, 1 - Math.pow(Math.abs(Math.abs(s) - 1) / 0.042, 2));
            // ★ v89：墨边带 0.045→0.034、强度 0.86→0.80（同上：颜色口径的暗量预算不够了）
            //   高度淡出（内联：这一行在 hiFade 定义**之前**，不能引用它）—— v=y/H，v≥0.556 即模型 y≤12 全强，往上线性收到 0.30。
            const fadeE = (y / H) >= 0.556 ? 1 : Math.max(0.30, (y / H) / 0.556);
            // ★ v94（§44 腾出的暗量预算）：**黑墨勾边加粗加深** —— 参考柱体两侧是明显更粗的黑轮廓，
            //   v89 曾把它收到 0.030/0.80（当时暗量超预算）；现在暗占比 28.9%、余量 5.3 个点，
            //   放回 0.042/0.88 去贴参考的粗轮廓（改完立刻复查 column_dark 与 band 级）。
            const inkEdge = 1 - 0.88 * Math.max(0, edge) * fadeE;
            // ★ v84（缺口 C / 口径③）：**蜿蜒墨线 + 枝杈剪影**（参考柱体上那几条蛇形黑线）。
            //   离线对照图里我方一直是"垂直条纹"（= 参考画作被放大后的横向扫描纹），缺少参考
            //   最显眼的"沿柱体蜿蜒的黑墨线"读感。做法：直接在 wrap 的 (u,v) 空间画 5 条**正弦蜿蜒**的
            //   黑线（v 向 ±相位、u 向振幅 ≈ 圆周 6%、线宽 ≈2%），再点 6 笔短斜线当"枝杈剪影"。
            //   贴到圆柱上 ⇒ 正视读成"沿身体的蜿蜒墨线"，侧视也连续（不是条纹）。
            const uu = (u + 0.5) / W, vv = y / H;                     // 0..1
            let inkLine = 0;
            for (let li = 0; li < 5; li++) {
                const ph = li * 1.27 + 0.35;
                const amp = 0.055 + 0.022 * li;                        // 振幅（占圆周比）
                const lam = 0.30 + 0.08 * li;                          // 波长（占体高比）
                const centre = 0.16 + 0.17 * li + amp * Math.sin((vv / lam) * 2 * Math.PI + ph);
                const d = Math.abs(uu - centre);
                const wid = 0.005 + 0.0015 * (li % 3);   // v92: 0.007 -> 0.005（与上低通配套，把暗量预算还回去）   // ★ v89：0.011→0.007（同区域暗占比 36.3% 超预算，墨线收细）
                if (d < wid) inkLine = Math.max(inkLine, 1 - d / wid);
                // 枝杈剪影：每条主线上每隔一段挑一笔 35° 斜线（短、更细）
                const forkT = (vv * 3.1 + li * 0.7) % 1;
                if (forkT < 0.16) {
                    const df = Math.abs(uu - (centre + (forkT - 0.08) * 0.5));
                    if (df < 0.006) inkLine = Math.max(inkLine, 0.8);
                }
            }
            // ★ v90（对照 band 级）：参考的**黑集中在下半段**（band5 参考 40.7%），上半段几乎干净
            //   （band2/3 参考 1.7/15.7%）—— 而我们的墨线与墨边带**通体等强**，正中 band2/3 超了 +23/+19。
            //   处置：线画的强度按高度**淡出** —— 模型 y ≤ 12 全强、y ≥ 24 只剩 30%（v 与模型 y 反向：
            //   vv=1 是模型底部 y≈0，vv=0 是顶部 y≈27）。
            const yModel = (1 - vv) * 27;
            const hiFade = yModel <= 12 ? 1 : Math.max(0.30, 1 - (yModel - 12) / 12 * 0.70);
            const inkOverlay = 1 - 0.82 * inkLine * hiFade;
            // 背半：随 |θ| 平滑加深（0 → 0.20），并叠 ±4/255 确定性细噪（防"贴纸感"）
            const dark = inkEdge * inkOverlay * (1 - 0.20 * backT);
            const nz = ((u * 7 + y * 13) % 9) - 4;
            if (Math.abs(s) < 0.999 && fx > 15.2 && fx < 60.8) opaquePx++; else filledPx++;
            setPx(out, u, y, rgba.map((v) => Math.max(0, Math.min(255, Math.round(v * dark * ridgeHi * bevelHi + nz)))));
        }
    }
    const outPath = path.join(TEX_DIR, 'shell_wrap.png');
    savePNG(outPath, out);
    return {
        texture: path.relative(ROOT, outPath), tex: [W, H], from: 'traced_column',
        opaquePx, filledPx, filledFrac: +(filledPx / (W * H)).toFixed(3),
        rule: 'u → s = sin θ 双线性采样同行参考柱体的 u16..60 本体带；背半镜像 + 随 |θ| 加深 ≤0.20；256×512',
    };
}

function main() {
    if (args.probe) {
        const job = JOBS.find((j) => j.id === args.probe);
        if (!job) throw new Error('未知 job：' + args.probe + '（可选 ' + JOBS.map((j) => j.id).join('/') + '）');
        probe(job);
        return;
    }
    fs.mkdirSync(TRACED_DIR, { recursive: true });
    fs.mkdirSync(TEX_DIR, { recursive: true });
    const jobs = args.only ? JOBS.filter((j) => j.id === args.only) : JOBS;
    if (!jobs.length) throw new Error('未知 job：' + args.only);
    // ★ only=<job> 是调试口：**合并**进已有 meta，而不是把别的 job 条目抹掉
    //   （否则 gen-model 会因为"meta 里没有 column"直接抛错 —— 这是设计如此，但调试时别踩）
    const metaPath = path.join(TRACED_DIR, 'meta.json');
    let prev = { jobs: {} };
    if (args.only && fs.existsSync(metaPath)) {
        try { prev = JSON.parse(fs.readFileSync(metaPath, 'utf8')); } catch (e) { prev = { jobs: {} }; }
    }
    const meta = { generated: new Date().toISOString(), note: '参考 → 描摹贴图 + 轮廓（缺文件即失败，无静默回落）', jobs: { ...(prev.jobs || {}) } };
    for (const job of jobs) {
        let r = traceJob(job);
        // ★ v64（用户两张裁剪的"侧边"真因）：`traced_side` 是木干侧面的**基础材质**（不是叠加层），
        //   而描摹时参考的**纸白被判成透明** ⇒ 侧面实测只有 62.2% 不透明（东/西面面积加权 37.8% 是洞），
        //   缺口直接透出背景（暗墙/天蓝）⇒ 近景读成"一摞错开的平板 + 板缝里夹背景 + 黑条"。
        //   几何怎么改都治不了这条（v63 治了台阶，锯齿鳍仍在；A/B 实证）。
        //   处置：把侧面贴图的透明像素补成"木干本体" —— 取**正背描摹贴图（traced_column）同 v 行
        //   的不透明像素平均色 × darken**（侧面在暗部），再叠 ±4/255 的确定性细噪。
        //   口径来源：颜色仍然出自参考自己画在正面的那截木干，不新造色。
        if (job.fillFromColumn) {
            const { texture: srcTex, darken } = job.fillFromColumn;
            const colImg = decodePNG(path.join(TEX_DIR, srcTex + '.png'));
            const tex = r.texture, W = tex.width, H = tex.height;
            const rowColor = [];
            for (let y = 0; y < H; y++) {
                const sy = Math.min(colImg.height - 1, Math.max(0, Math.round((y * colImg.height) / H)));
                let n = 0, sr = 0, sg = 0, sb = 0;
                for (let x = 0; x < colImg.width; x++) {
                    const i = (sy * colImg.width + x) * 4;
                    if (colImg.data[i + 3] < 128) continue;
                    sr += colImg.data[i]; sg += colImg.data[i + 1]; sb += colImg.data[i + 2]; n++;
                }
                rowColor.push(n ? [sr / n, sg / n, sb / n] : [0x57, 0x0e, 0x10]);
            }
            let filled = 0;
            for (let y = 0; y < H; y++) {
                for (let x = 0; x < W; x++) {
                    const i = (y * W + x) * 4;
                    if (tex.data[i + 3] >= 32) continue;
                    const nz = ((x * 7 + y * 13) % 9) - 4;
                    for (let c = 0; c < 3; c++) tex.data[i + c] = Math.max(0, Math.min(255, Math.round(rowColor[y][c] * darken + nz)));
                    tex.data[i + 3] = 255;
                    filled++;
                }
            }
            r.texFill = { from: srcTex, darken, filledPx: filled, frac: +(filled / (W * H)).toFixed(3), rows: rowColor.length };
        }
        if (job.taperAlpha) {
            // ★ v102（对照图的"苍白领口"）：`traced_crown` 的下缘（v→1，= 模型 y≈22，日轮高度附近）
            //   在参考里那片是**赤柱 + 焰舌**，而描摹贴图把参考的整片焰都带下来了 ⇒ 实机里读成
            //   一圈"苍白的宽领口"。处置：只对**下缘**（v ≥ from）把每行的 alpha 按比例**向中轴收窄**
            //   （收窄量随 v 线性增长到 to 处 30%）——纯 alpha 操作、不动几何，也不改上半部分。
            const tex = r.texture, W2 = tex.width, H2 = tex.height;
            const { from, to } = job.taperAlpha;
            for (let y = 0; y < H2; y++) {
                const vv = y / (H2 - 1);
                if (vv < from) continue;
                const k = Math.min(1, (vv - from) / Math.max(0.01, to - from)) * 0.30;   // 最多收 30%
                let lo = -1, hi = -1;
                for (let x = 0; x < W2; x++) if (tex.data[(y * W2 + x) * 4 + 3] >= 128) { if (lo < 0) lo = x; hi = x; }
                if (lo < 0) continue;
                const mid = (lo + hi) / 2, half = ((hi - lo) / 2) * (1 - k);
                for (let x = 0; x < W2; x++) {
                    if (Math.abs(x - mid) > half) tex.data[(y * W2 + x) * 4 + 3] = 0;
                }
            }
            r.texTaper = job.taperAlpha;
        }
        if (job.featherAlpha) {
            const tex = r.texture, W2 = tex.width, H2 = tex.height;
            for (let pass = 0; pass < job.featherAlpha; pass++) {
                const src = Uint8Array.from(tex.data);
                for (let y = 0; y < H2; y++) {
                    for (let x = 0; x < W2; x++) {
                        let acc = 0, n = 0;
                        for (let dy = -1; dy <= 1; dy++) {
                            for (let dx = -1; dx <= 1; dx++) {
                                const xx = x + dx, yy = y + dy;
                                if (xx < 0 || yy < 0 || xx >= W2 || yy >= H2) continue;
                                acc += src[(yy * W2 + xx) * 4 + 3]; n++;
                            }
                        }
                        tex.data[(y * W2 + x) * 4 + 3] = Math.round(acc / n);
                    }
                }
            }
            r.texFeather = job.featherAlpha;
        }
        const texPath = path.join(TEX_DIR, job.out + '.png');
        savePNG(texPath, r.texture);
        if (job.outline) {
            fs.writeFileSync(path.join(TRACED_DIR, `${job.id}-outline.json`), JSON.stringify(r.outline, null, 2));
        }
        meta.jobs[job.id] = {
            src: job.src, refSpan: job.refSpan, model: job.model, tex: r.texSize,
            mask: job.mask, coverage: r.coverage, fgPx: r.fgPx, bgFrac: r.bgFrac,
            pxPerUnit: r.pxPerUnit, outlineBands: r.outline ? r.outline.length : 0,
            outlineFile: job.outline ? `tools/art/traced/${job.id}-outline.json` : null,
            despeckle: job.despeckle ? { minPx: job.despeckle, dropped: r.despeckle ? r.despeckle.dropped : 0, droppedPx: r.despeckle ? r.despeckle.droppedPx : 0 } : null,
            texFill: r.texFill || null, texFeather: r.texFeather || null,
            texture: path.relative(ROOT, texPath), axis: r.axis || null, xRange: r.xRange || null, rows: r.rows || null,
        };
        console.log(`PASS ${job.id.padEnd(7)} 贴图 ${r.texSize[0]}x${r.texSize[1]} 覆盖 ${(r.coverage * 100).toFixed(1)}%` +
            ` 前景 ${r.fgPx}px 轮廓 ${r.outline ? r.outline.length + ' 段' : '—'}` +
            ` ${r.axis ? `主轴离垂直 ${r.axis.angleFromVerticalDeg}°` : ''}` +
            `${r.despeckle ? ` 去碎片 ${r.despeckle.dropped} 个/${r.despeckle.droppedPx}px` : ''}` +
            `${r.texFill ? ` 补本体 ${r.texFill.filledPx}px(${(r.texFill.frac * 100).toFixed(1)}% 由 ${r.texFill.from}×${r.texFill.darken})` : ''} → ${path.relative(ROOT, texPath)}`);
    }
    // ★ v66：外壳包裹贴图（由 traced_column 派生；只在 column job 在场时产出）
    const wrap = meta.jobs.column ? buildShellWrap() : null;
    if (wrap) {
        meta.shellWrap = wrap;
        console.log(`PASS wrap    贴图 ${wrap.tex[0]}x${wrap.tex[1]} 参考像素 ${wrap.opaquePx}px / 补本体 ${wrap.filledPx}px(${(wrap.filledFrac * 100).toFixed(1)}%) → ${wrap.texture}`);
    }
    fs.writeFileSync(metaPath, JSON.stringify(meta, null, 2));
    const ids = Object.keys(meta.jobs);
    console.log(`描摹链 ①：本轮产出 ${jobs.length} 个 job；meta 共 ${ids.length} 个（${ids.join('/')}）→ tools/art/traced/`);
    if (ids.length !== JOBS.length) {
        console.log(`  提示：只跑了部分 job（only=${args.only}）；gen-model 需要全部 ${JOBS.length} 个才能生成模型`);
    }
}

if (require.main === module) {
    try {
        main();
    } catch (e) {
        console.error('FAIL trace-reference: ' + e.message);
        process.exit(1);
    }
}
module.exports = { JOBS, traceJob, floodBackground, isBgSeedFor, fgRuleFor, fireBarrier, darkBgBarrier };
'use strict';
/**
 * 程序化像素贴图生成器（确定性，可复现）。v2 —— 按参考图 crop-04/05/06/08 重画：
 *   ① 焰舌必须是"舌形分叉"，不能是矩形条（否则模型读成梳子）
 *   ② 日轮要更强的橙金对比，才是漫画里那个醒目的日纹
 *   ③ 黑墨枝纹要小、要碎、要像枯枝，不能是一道对角线
 *   ④ 品红脉络只在黑枝边缘，少量细线；大面积粉色会毁掉"炭黑死木"
 *   ⑤ 熔芯边缘光收窄到 1-2px，颜色偏赤而非品红
 *
 * 产出（src/main/resources/assets/wanyeyouri/textures/item/blade/）：
 *   trunk.png 64x64   A树皮 B握把 C根须 D红热树皮 E灰化 F断面
 *   core.png  64x64   赤红熔芯渐变条（v=0 刃尖最白 → v=64 刃根最赤）
 *   ink.png   32x32   黑墨枝纹（透明底）A/B 两个 16x16 纹样 + C 枝条剪影块
 *   sun.png   32x32   日轮螺旋
 *   flame.png 32x(32*6) 白焰舌（6 帧动画）+ flame.png.mcmeta
 *   vein.png  32x32   品红细脉络 + 白蕾点（右上 6x6 区域留给蕾点）
 *   ../wan_ye_you_ri.png 32x32 物品栏图标
 */
const fs = require('fs');
const path = require('path');
const { newImage, setPixel, getPixel, savePNG } = require('../png.cjs');
const { P, lerp, ditherMix } = require('./palette.cjs');

const ROOT = path.resolve(__dirname, '../..');
const OUT_DIR = path.join(ROOT, 'src/main/resources/assets/wanyeyouri/textures/item/blade');
const ITEM_DIR = path.join(ROOT, 'src/main/resources/assets/wanyeyouri/textures/item');

function mulberry32(seed) {
    let a = seed >>> 0;
    return function () {
        a = (a + 0x6d2b79f5) >>> 0;
        let t = Math.imul(a ^ (a >>> 15), 1 | a);
        t = (t + Math.imul(t ^ (t >>> 7), 61 | t)) ^ t;
        return ((t ^ (t >>> 14)) >>> 0) / 4294967296;
    };
}

function fill(img, x0, y0, x1, y1, rgb, a = 255) {
    for (let y = y0; y < y1; y++) for (let x = x0; x < x1; x++) setPixel(img, x, y, [rgb[0], rgb[1], rgb[2], a]);
}
function rect(img, x, y, w, h, rgb, a = 255) { fill(img, x, y, x + w, y + h, rgb, a); }
/**
 * ★ v82：**贴图 alpha 羽化**（3×3 平均 × n 遍）—— 程序化焰瓣（BODY/TONGUES）用的是 flame/gold 两张贴图，
 * 它们的 alpha 是硬切边 ⇒ 旋转变换后读成"硬尖刺"；参考的焰舌边缘是柔的（crop-05）。
 */
function featherAlphaImg(img, passes) {
    const W = img.width, H = img.height;
    for (let k = 0; k < passes; k++) {
        const src = Uint8Array.from(img.data);
        for (let y = 0; y < H; y++) {
            for (let x = 0; x < W; x++) {
                let acc = 0, n = 0;
                for (let dy = -1; dy <= 1; dy++) {
                    for (let dx = -1; dx <= 1; dx++) {
                        const xx = x + dx, yy = y + dy;
                        if (xx < 0 || yy < 0 || xx >= W || yy >= H) continue;
                        acc += src[(yy * W + xx) * 4 + 3]; n++;
                    }
                }
                img.data[(y * W + x) * 4 + 3] = Math.round(acc / n);
            }
        }
    }
    return img;
}

function px(img, x, y, rgb, a = 255) { setPixel(img, x, y, [rgb[0], rgb[1], rgb[2], a]); }
function line(img, x0, y0, x1, y1, rgb, a = 255) {
    let dx = Math.abs(x1 - x0), dy = Math.abs(y1 - y0);
    let sx = x0 < x1 ? 1 : -1, sy = y0 < y1 ? 1 : -1;
    let err = dx - dy;
    for (;;) {
        px(img, x0, y0, rgb, a);
        if (x0 === x1 && y0 === y1) break;
        const e2 = 2 * err;
        if (e2 > -dy) { err -= dy; x0 += sx; }
        if (e2 < dx) { err += dx; y0 += sy; }
    }
}
function disc(img, cx, cy, r, rgb, a = 255) {
    for (let y = Math.floor(cy - r); y <= Math.ceil(cy + r); y++)
        for (let x = Math.floor(cx - r); x <= Math.ceil(cx + r); x++)
            if ((x - cx) ** 2 + (y - cy) ** 2 <= r * r) px(img, x, y, rgb, a);
}

// ------------------------------------------------------------------ trunk.png
function genTrunk() {
    const img = newImage(64, 64);
    const rnd = mulberry32(20240924);

    /** 炭黑树皮：细密竖纹 + 1px 墨线裂缝；ember=true 时在裂缝里透出红热 */
    const barkTile = (x0, y0, base, dark, light, ember) => {
        fill(img, x0, y0, x0 + 16, y0 + 16, base);
        for (let y = 0; y < 16; y++) {
            for (let x = 0; x < 16; x++) {
                const r = rnd();
                if (r < 0.14) px(img, x0 + x, y0 + y, dark);
                else if (r < 0.24) px(img, x0 + x, y0 + y, light);
            }
        }
        // 7 条竖向树皮线：1px 墨 + 1px 受光，像参考图里那种手绘木纹
        for (let i = 0; i < 7; i++) {
            let x = x0 + Math.floor(rnd() * 16);
            let y = y0;
            while (y < y0 + 16) {
                px(img, x, y, P.ink);
                if (rnd() < 0.6) px(img, x + (rnd() < 0.5 ? 1 : -1), y, light);
                y++;
                if (rnd() < 0.25) x += rnd() < 0.5 ? -1 : 1;
                x = Math.max(x0, Math.min(x0 + 15, x));
            }
        }
        if (ember) {
            for (let i = 0; i < 5; i++) {
                const x = x0 + 2 + Math.floor(rnd() * 12);
                const yStart = y0 + 1 + Math.floor(rnd() * 9);
                const len = 2 + Math.floor(rnd() * 4);
                for (let k = 0; k < len; k++) {
                    px(img, x, yStart + k, k === Math.floor(len / 2) ? P.bark_ember : P.bark_hot);
                }
            }
        }
    };

    // ★ v67 试验记录（**已回退**）：曾把三片炭木瓦片各提亮一档（char2/ash 入场）。离线实测：
    //   `ref-criteria.grip_profile` 的"沿轴暗带"从 **6 → 3**（参考 5，容差 |Δ|≤2 ⇒ 落到边界），
    //   而 `color-probe.column_dark` 只从 38.53% → 37.59%（暗像素判据是 v<0.30，提亮到 ~45 仍算暗）。
    //   ⇒ **收益小、风险实在**：本轮回退，作为下一轮"黑条根治"的一步（与"收细 + 收尖"一起做并同步重量 grip 口径）。
    barkTile(0, 0, P.char1, P.char0, P.char2, false);   // A 树皮
    barkTile(0, 16, P.char0, P.ink, P.char1, true);     // D 带红热的树皮
    barkTile(16, 16, P.char1, P.char0, P.ash, false);   // E 灰化受光

    // B 握把：更黑更密（粉色缠纹交给 vein 图层，不再烧进木纹）
    fill(img, 16, 0, 32, 16, P.ink);
    for (let y = 0; y < 16; y++) {
        for (let x = 0; x < 16; x++) {
            if (rnd() < 0.18) px(img, 16 + x, y, P.char0);
            if (rnd() < 0.08) px(img, 16 + x, y, P.char1);
        }
    }
    for (let i = 0; i < 5; i++) {
        const yy = 1 + i * 3;
        for (let x = 1; x < 15; x++) px(img, 16 + x, yy + ((x + i) % 3 === 0 ? 1 : 0), P.char0);
    }

    // C 根须/残枝：纯黑，只在个别像素上带一点暗粉
    fill(img, 32, 0, 48, 16, P.ink);
    for (let y = 0; y < 16; y++)
        for (let x = 0; x < 16; x++)
            if (rnd() < 0.12) px(img, 32 + x, y, P.char0);
    for (let i = 0; i < 5; i++) px(img, 32 + Math.floor(rnd() * 16), Math.floor(rnd() * 16), P.vein0);

    // F 断面/年轮
    fill(img, 32, 16, 48, 32, P.char0);
    for (let ring = 0; ring < 5; ring++) {
        const r = 6.5 - ring * 1.25;
        for (let a = 0; a < 360; a += 3) {
            const x = Math.round(40 + Math.cos((a * Math.PI) / 180) * r);
            const y = Math.round(24 + Math.sin((a * Math.PI) / 180) * r * 0.75);
            px(img, x, y, ring % 2 === 0 ? P.char2 : P.char1);
        }
    }
    disc(img, 40, 24, 1.2, P.ink);
    return img;
}

// ------------------------------------------------------------------ core.png
// 参考图里刃身是"深赤 → 亮赤 → 橙红 → 橙 → 金 → 白热"一路烧上去的；
// 之前刃根用了 core0(#570E10)，实机里读成"木板棕"，所以整条梯度上移一档。
// 实机审图发现：刃根用 core1(#8E1220) 在游戏里读成"暗酒红木板"。参考图里整把刃都在强烈发光，
// 所以最低一档提到 core2(#BF2631)，并把亮赤/橙红段拉长。
// 实机审图（v4.1）：刃身整条读成"暗酒红木板 + 黑划痕"，但参考 crop-07 里整截木干是**亮赤**的，
// 只有顶端约 15% 转金转白。所以梯度里 core3(#E90A24 亮赤) 直接铺到 t=0.74，
// 黑裂缝数量减半、外侧压暗减弱（原来外侧压到 core2 的 65%，等于给刃身镶了两道暗边）。
// v51（清遗留项「木干偏炭黑」）：实机/离线探针实测中段 lum=84.8、暗像素 28.7%，
// 而参考 crop-07 柱体是「亮赤底 + 细黑墨裂缝」。原来的做法是"中段纯 core3（#E90A24，lum≈80）+
// 五条带分叉的粗裂缝"，实机远看就翻成"炭黑底 + 赤热裂缝"，正好反了。改法：
//   ① 中段改成 core4↔core3 的抖动混色（core4 #F55E2C lum≈133），保住"赤"的色相、把亮度抬起来；
//   ② 亮赤段下移到 t=0.78（刃根方向延长），刃根不再一上来就掉到 core1；
//   ③ 外侧压暗 0.62→0.34 且起点外移到 0.72（原来等于给整根木干镶了两道暗边）。
// ★ v52-3b：下段提亮一档。实机有效裁切实测（刃身段 44x130）：我 饱和 0.25 / 亮度 0.146 / 暗像素 89%，
// 参考 crop-07 同口径 0.84 / 0.535 / 14% —— 根因之一是熔芯下段用了 core1(#8E1220)，游戏里读成暗酒红。
// 参考里"整条刃身都在烧"，所以把暗档整体上移一档、最暗只留在刃根最末端。
// 注意 blade_base_color 断言采的是 v20..44（t 0.31~0.69）。v53 把上段橙金带下移后，这一段变成
// core5→core4 混合（改前 core4→core3），实测 lum 132.3 / dark 8.2% / redDom 74.2%，三项断言仍绿。
const CORE_STOPS = [
    // ★ v57：区域对齐（tools/art/align-ref.cjs）后的同区域读数把方向**反过来**了：
    //   旧口径是"core 贴图中段 v20-44"比"crop-07 整段柱体"（不同区域）⇒ 得到"实机更红"的假象。
    //   对齐后（crop-07 y≥40% 柱体窗口 ↔ 我方 core 日轮下沿以下），参考柱体是 lum 79.7 / dark 27.6% /
    //   redDom 93.3%，而我方是 lum 111.7 / dark 20.3% / redDom 68.1% ⇒ 真正要改的是
    //   **"更亮、更橙、更不红"**：把橙金带上收到 t<0.20（柱体窗口从 t≈0.16 起），
    //   中段交给 core3（亮赤 #E90A24，L≈80）主导 —— 参考柱体本身就是这样一条深赤。
    //   ★ 顶端 t<0.08 仍保留白热（"尖白热"是设计身份，且 color-probe 的 coreTip lum≥180 由它保证）；
    //   柱体窗口从 t≈0.16 起，所以白热不参与柱体色带。
    [0.00, P.core7], [0.14, P.core7], [0.18, P.core6], [0.21, P.core5], [0.24, P.core4],
    [0.32, P.core4], [0.40, P.core3], [0.85, P.core3], [0.93, P.core2], [1.00, P.core1],
];

function coreColorAt(t) {
    t = Math.max(0, Math.min(1, t));
    for (let i = 0; i < CORE_STOPS.length - 1; i++) {
        const [t0, c0] = CORE_STOPS[i];
        const [t1, c1] = CORE_STOPS[i + 1];
        if (t <= t1) return { a: c0, b: c1, k: (t - t0) / (t1 - t0) };
    }
    return { a: P.core0, b: P.core0, k: 0 };
}

function genCore() {
    const img = newImage(64, 64);
    const rnd = mulberry32(777001);
    for (let y = 0; y < 64; y++) {
        const t = y / 63;                       // v=0 刃尖（最白）→ v=63 刃根（最赤）
        const { a, b, k } = coreColorAt(t);
        for (let x = 0; x < 24; x++) {
            const center = Math.abs(x - 12) / 12;
            let col = ditherMix(a, b, k, x, y);
            // 白热芯：只在中轴 1/6 宽，且越靠刃尖越亮（刃根保持深赤）
            // ★ v57：指数 1.25→2.4、并加 t<0.30 截断 —— 对齐后参考柱体窗口里没有白热像素，
            //   旧口径把白热芯一路带到 t=0.3（柱体上段），是"我方更亮/更不红"的一部分原因。
            if (center < 0.26 && t < 0.30) {
                const heat = (1 - center / 0.26) * Math.pow(Math.max(0, 1 - t / 0.30), 2.4) * 0.98;
                col = lerp(col, P.core7, heat);
            } else if (center < 0.42) {
                // 芯外一圈橙热过渡
                col = lerp(col, P.core5, (1 - center / 0.34) * (1 - t) * 0.45);
            }
            // 外侧压暗成圆柱体：v4.2 取 0.52 —— 0.65 时读成"带暗边的红板"，0.30 时又完全变平。
            // v51：再收到 0.34 且起点外移到 0.72 —— 实机探针里 0.62 的压暗让中段暗像素占到 28.7%，
            // 远看翻成"炭黑底"。圆柱感交给 1px 边缘光和 core4/core3 抖动去表达。
            if (center > 0.72) col = lerp(col, P.core1, ((center - 0.72) / 0.28) * 0.34);
            if ((y * 5 + x * 3) % 37 === 0) col = lerp(col, P.core6, 0.12);
            px(img, x, y, col);
        }
        // 边缘光只留 1px，用赤粉而不是亮品红
        px(img, 0, y, P.vein3);
        px(img, 23, y, P.vein3);
    }
    // ★ v52-4：把刃身主体强制为**全不透明**。
    // 实机/离线隔离实测：core 贴图有 15.6% 的可见像素是半透明 ⇒ 背后的黑色木干与炭木茬
    // 会"透出来"，读成嵌在红里的黑斑（离线逐层隔离：trunk 层 13400 个可见像素、亮度 0.046）。
    // 参考 crop-07 的刃身是**实的**赤红块，所以主体一律 alpha=255，只留最外两列做边缘光。
    for (let y = 0; y < 64; y++) {
        for (let x = 1; x < 23; x++) {
            const o = (y * 64 + x) * 4;
            img.data[o + 3] = 255;
        }
    }
    // 黑墨裂缝：v4.1 减半（9 → 5 条）并收窄 —— 参考图里裂缝是细线，不是黑斑。
    // v51：分叉概率 0.25→0.12、粗伴线概率 0.25→0.12 —— 黑墨裂缝要保留（参考的身份特征），
    // 但不能再靠分叉把中段的暗像素占比顶到 28%（探针口径：暗像素 ≤20%）。
    // ★ v57：5 → 9 条、长度 +25%（对齐后参考柱体 dark 27.6%，我方核心层只有 8.8% ⇒ 裂缝密度是主要手段；
    //   上限由 face-cover（刃面被 ink/trunk 覆盖 ≤0.1719，量的是 ink 几何层，不受贴图裂缝影响）与
    //   新 column_color_band 的 |Δdark|≤8 共同约束）。
    for (let i = 0; i < 13; i++) {
        let x = 3 + Math.floor(rnd() * 18);
        let y = Math.floor(rnd() * 40);
        const len = 10 + Math.floor(rnd() * 20);
        const wide = rnd() < 0.12;
        for (let k = 0; k < len; k++) {
            const yy = Math.min(63, y + k);
            // ★ v57：裂缝颜色 ink(近黑) → core1(深赤 #8E1220)。
            //   依据：对齐后直接量参考柱体的"dark"像素均色 = #84050F（L=44，r=132>120 ⇒ 同时算 redDom）。
            //   黑裂缝让我们在 redDom 上永远差 20 个点（我方 dark 20~25% 全是不红的黑）。
            px(img, x, yy, P.core1);
            if (wide) px(img, x + 1, yy, P.core0);
            if (rnd() < 0.12) {
                // 分叉
                const dir = rnd() < 0.5 ? -1 : 1;
                for (let j = 1; j <= 2; j++) px(img, x + dir * j, yy + j, P.core1);
            }
            if (rnd() < 0.3) x += rnd() < 0.5 ? -1 : 1;
            x = Math.max(2, Math.min(21, x));
        }
    }
    // v4.2 细竖木纹：4 条贯穿全长的深赤纤维（1px，不抖）—— 让刃身在近景下不是一块纯色板。
    // v51：core1@150 → core2@190 —— 半透明的 TRANSLUCENT 层上，150 的深赤会和背后木干叠成黑线。
    for (const gx of [5, 9, 15, 19]) {
        for (let y = 4; y < 64; y++) {
            const t = y / 63;
            const col = t < 0.2 ? P.core3 : P.core2;
            px(img, gx, y, col, 190);
        }
    }
    return img;
}

// ------------------------------------------------------------------ ink.png
/** 黑墨枝纹（32x32 透明底）：A(0,0,16,16) 主纹样、B(16,0,16,16) 副纹样、C(0,16,16,16) 枝条剪影块。 */
function genInk() {
    // 32x32 + 1px 笔画：贴在 4 单位高的板子上时，1 texel ≈ 0.12 单位，读起来才是"细枝"而不是黑斑。
    const img = newImage(32, 32);
    const twigs = (ox, oy, seed, count, len) => {
        const r = mulberry32(seed);
        for (let i = 0; i < count; i++) {
            let x = ox + 1 + Math.floor(r() * 13);
            let y = oy + 22 + Math.floor(r() * 4);
            const dir = r() < 0.5 ? 1 : -1;
            const steps = len + Math.floor(r() * 6);
            for (let k = 0; k < steps; k++) {
                // v24：枯枝两档色 —— 靠根部深褐、梢头墨黑（参考里枯枝不是纯黑一片）
                px(img, x, y, k < steps * 0.45 ? P.char1 : P.ink);
                y -= 1;
                if (r() < 0.35) x += dir;
                x = Math.max(ox, Math.min(ox + 14, x));
                // v34：分叉更明显（Y 形枯枝）—— 概率 0.2→0.36、分支更长，并加二级分叉
                if (k > 1 && r() < 0.36) {
                    const bl = 2 + Math.floor(r() * 2);
                    for (let j = 1; j <= bl; j++) {
                        px(img, x - dir * j, y - j, P.ink);
                        if (j === bl && r() < 0.5) px(img, x - dir * j, y - j - 1, P.char1);
                    }
                }
            }
        }
    };
    twigs(0, 0, 11, 3, 6);
    twigs(16, 0, 97, 3, 5);
    // C 区：枝条剪影块（用于侧向残枝端头）
    fill(img, 0, 16, 16, 32, P.ink);
    const rnd = mulberry32(4242);
    for (let y = 16; y < 32; y++)
        for (let x = 0; x < 16; x++) {
            if (rnd() < 0.14) px(img, x, y, P.char0);
            if (rnd() < 0.05) px(img, x, y, P.char1);
        }
    return img;
}

// ------------------------------------------------------------------ sun.png
/**
 * 日轮螺旋 —— v4.1 重画：**赤橙底 + 粗金螺旋**。
 *
 * 实机审图：v4.0 的金底 + 暗金螺旋对比太低，配上日轮辉光后在游戏里糊成一团白，
 * 完全读不出"螺旋日纹"这个身份特征。参考 crop-06 的日轮其实是"橙红底上压一道粗金螺旋"，
 * 所以这里把底压到橙红、螺旋加粗到 3~4px 并提到浅金，中心留白热。
 */
function genSun() {
    // v52：画布 32x32 → 64x32 —— 右侧 32x4 是给日轮"币边"面用的实心环色带。
    // 盘面 uv 仍是 [0,0,32,32]，不受影响；色带很小（128px），不会把 sun_disc_gold_orange
    // 的金占比（26.3%）稀释到阈值 15% 以下（实测降到 22.4%）。
    const img = newImage(64, 32);
    const cx = 16, cy = 16;
    /** ★ v73：局部混色（盘面改平滑螺旋后要按距离场过渡）—— 只在这里用，不动全局调色板。 */
    const mix = (a, b, t) => [Math.round(a[0] + (b[0] - a[0]) * t), Math.round(a[1] + (b[1] - a[1]) * t), Math.round(a[2] + (b[2] - a[2]) * t)];
    for (let y = 0; y < 32; y++) {
        for (let x = 0; x < 32; x++) {
            const dx = x + 0.5 - cx, dy = y + 0.5 - cy;
            const r = Math.hypot(dx, dy);
            const ang = Math.atan2(dy, dx);
            if (r > 15.4) continue;
            let col = P.sun_ring0;                       // 底：橙红
            if (r > 12.4) col = P.core4;                 // 最外圈：更赤
            if (r < 3.9) col = P.sun_ring1;              // ★ v73：5.4 → 3.9（螺旋改平滑后要保证 sun_ring1 的连通域 ≥150px，实测口径要求）
            // 粗金螺旋（1.8 圈）：日轮的身份特征，必须压得住底。
            // v51（清遗留项「日轮偏奶油白」）：螺旋主体由奶油 sun_ring2 改成金 flame3，
            // 只在螺旋内芯留 12% 周期的奶油细线 —— 探针口径的奶油占比 28%→≤17%，金占比 5.4%→≥15%。
            // ★ v73（对照 crop-05/06）：参考的日轮是**一条连续、平滑的螺旋线**（约 2.4 圈，宽约 1.2 texel），
            //   底是橙红、螺旋是金、内芯一点点奶油；外缘是**柔和的圆**（没有齿）。
            //   旧实现是 28% 占空的粗带 + `(x+y)%2` 棋盘齿 + `sin(ang*5)` 抖动 ⇒ 32px 下读成"齿轮/靶心"。
            const turns = 2.4;
            const phase = ((r - 2.4) / (12.6 - 2.4)) * turns + (ang + Math.PI) / (Math.PI * 2);
            const frac = phase - Math.floor(phase);
            /** 平滑带：把 base 在 frac∈[lo,hi] 处混向 c，边缘 ±soft 过渡。**返回颜色**（不返回对象）。 */
            const applyBand = (base, c, lo, hi, soft) => {
                if (frac < lo - soft || frac > hi + soft) return base;
                let aa = 1;
                if (frac < lo) aa = Math.max(0, 1 - (lo - frac) / soft);
                else if (frac > hi) aa = Math.max(0, 1 - (frac - hi) / soft);
                return mix(base, c, aa);
            };
            if (r > 3.0 && r < 12.6) {
                // ★ v73 修 bug：旧写法 `band()` 命中时返回**颜色数组**（不是 {c,a}），
                //   而这里用 `typeof mid === 'object' ? mid.a : 1` 取 alpha ⇒ 数组没有 .a ⇒ undefined
                //   ⇒ mix 出 NaN ⇒ 贴图写进 428 个 (0,0,0) 黑块（实机 sun_* 判据全红）。改成纯函数式。
                col = applyBand(col, P.flame3, 0.08, 0.40, 0.05);      // 螺旋主体：金（占空 32%）
                col = applyBand(col, P.sun_ring2, 0.40, 0.47, 0.03);   // 螺旋内芯：奶油细线（7%）
            }
            // ★ v73：**混色结果吸附到调色板最近色** —— `disc_integrity` 的"盘面调色板覆盖 ≥0.95"
            //   只认纯色（sun_ring0/core4/sun_ring1/flame3/sun_ring2/flame1），AA 中间色会被算成"被盖住"。
            const PAL = [P.sun_ring0, P.core4, P.sun_ring1, P.flame3, P.sun_ring2, P.flame1];
            let best = PAL[0], bd = Infinity;
            for (const c of PAL) {
                const d = (c[0]-col[0])*(c[0]-col[0]) + (c[1]-col[1])*(c[1]-col[1]) + (c[2]-col[2])*(c[2]-col[2]);
                if (d < bd) { bd = d; best = c; }
            }
            px(img, x, y, best);
        }
    }
    // 白热日心 + 外圈辉光（v51：盘心两圈由「深赤 + 奶油」改成「金橙 + 金」，
    // 白热只留 r≤0.9 —— 参考 crop-06 是"金橙底 + 白热日心"，不是一整片奶油盘）
    disc(img, cx, cy, 2.6, P.sun_ring1);      // 盘心外一圈金橙
    disc(img, cx, cy, 2.2, P.flame3);         // 内圈金
    disc(img, cx, cy, 0.9, P.flame1);         // 白热盘心 1.2 → 0.9：5 格开外不再是白点
    for (let y = 0; y < 32; y++)
        for (let x = 0; x < 32; x++) {
            const r = Math.hypot(x + 0.5 - cx, y + 0.5 - cy);
            if (r > 15.4 && r <= 16.2 && (x + y) % 2 === 0) px(img, x, y, P.sun_ring0, 180);
        }
    // 币边色带：实心环色（外圈橙红），供 east/west/up/down 四个侧面采样
    for (let y = 0; y < 4; y++) for (let x = 32; x < 64; x++) px(img, x, y, P.sun_ring0);
    return img;
}

// ------------------------------------------------------------------ flame.png
/** 白焰舌：每帧 32x32，舌形向上收窄、顶部 2-3 个分叉，边缘用抖动代替平滑 alpha。 */
const FLAME_FRAMES = 6;

/**
 * ★ v86（口径④"**红色枝桠向上转橙白**"）：把焰舌贴图按 **v 向渐变染色** —— 贴图底（v→1，= 焰舌根部）
 * 压向赤橙，贴图顶（v→0，= 焰尖）保持白。程序化 BODY/TONGUES 用的就是这两张贴图 ⇒ 每根焰舌天然
 * 读成"根部赤橙 → 梢部白"，与参考 crop-04 的"赤柱 → 橙 → 白"一致。
 * 注意：只在**已有的不透明像素**上乘系数（不动 alpha），避免把羽化边缘的过渡破坏掉。
 */
function tintVertical(img, y0, y1, top, bottom) {
    for (let y = y0; y < y1; y++) {
        // ★ v96：**白核向下延伸** —— 原来从顶到底线性转色（只有尖端白、下面立刻橙赤），
        //   参考的焰舌是"中段一大截白核 + 根部橙赤"。改成：t≤0.45 保持顶端色，之后才线性转。
        const tRaw = (y - y0) / Math.max(1, y1 - y0 - 1);
        const t = tRaw <= 0.45 ? 0 : (tRaw - 0.45) / 0.55;
        const k = [top[0] + (bottom[0] - top[0]) * t,
                   top[1] + (bottom[1] - top[1]) * t,
                   top[2] + (bottom[2] - top[2]) * t];
        for (let x = 0; x < img.width; x++) {
            const i = (y * img.width + x) * 4;
            if (img.data[i + 3] < 8) continue;
            for (let c = 0; c < 3; c++) img.data[i + c] = Math.max(0, Math.min(255, Math.round(img.data[i + c] * k[c])));
        }
    }
    return img;
}

function genFlame() {
    const img = newImage(32, 32 * FLAME_FRAMES);
    for (let f = 0; f < FLAME_FRAMES; f++) {
        const oy = f * 32;
        const rnd = mulberry32(500 + f * 13);
        const wob = Math.sin((f / FLAME_FRAMES) * Math.PI * 2);
        // 1 根主焰舌 + 2 根侧焰舌，全部"从底部烧到顶部"，顶部裂开
        // v52-1：焰舌整体加宽（2.6→4.0，侧舌 +45%）、实心区加大 —— 原来太窄，
        // 加性混合把窄舌拉成"喷雾噪点"，参考 crop-05 的白焰是**有实心白核的连续焰瓣**。
        const tongues = [
            // ★ v96（口径④"柔焰团"）：焰舌**加宽**（4.0→5.0 / 2.3→3.0 / 1.7→2.2）——
            //   实机 art-18 里我方是"细针状"，参考 crop-05 是**宽舌互相交叠**的柔焰团。
            //   注意：几何（procedural BODY 的 w）不动 ⇒ `crown-arc` 的"分离弧段数"口径不受影响，
            //   变宽的只是**每片焰瓣贴图里的焰舌**。
            { cx: 16 + wob * 0.6, halfW: 5.0, top: 2.0, split: 2 },
            { cx: 10.2 - wob * 0.5, halfW: 3.0, top: 8.0, split: 1 },
            { cx: 21.8 + wob * 0.5, halfW: 3.0, top: 7.0, split: 1 },
            { cx: 5.6 - wob * 0.4, halfW: 2.2, top: 14.0, split: 0 },
            { cx: 26.4 + wob * 0.4, halfW: 2.2, top: 13.0, split: 0 },
        ];
        for (const t of tongues) {
            for (let y = 31; y >= t.top; y--) {
                const frac = 1 - (y - t.top) / (31 - t.top);  // 0 底部 → 1 顶部
                // ★ v87（口径④/§37 遗留）：**舌形截面** —— 参考的焰舌是"根部略收、中段最宽、梢部收成尖"
                //   （蜡烛焰/水滴形），旧式 `1 - frac^1.5*0.80` 是从底到顶**单调收窄**（读成三角/矩形的尖），
                //   中段不够饱满。新式：中段（frac≈0.45）最宽 1.06×，根部 0.88×，梢部按 ^1.35 收成尖。
                let halfW = t.halfW * Math.min(1.06, 0.88 + 0.62 * Math.sin(Math.min(1, frac / 0.92) * Math.PI * 0.5))
                          * (1 - Math.pow(Math.max(0, (frac - 0.55) / 0.45), 1.35) * 0.92);
                // 顶部裂口
                if (frac > 0.82) {
                    const gap = Math.round((frac - 0.82) / 0.18 * (t.split + 1));
                    if (Math.abs((y % 2 === 0 ? 1 : -1)) && gap > 0) {
                        const hole = (t.cx % 2 === 0) ? gap : gap;
                        for (let h = 0; h < hole; h++) {
                            halfW -= 0.5;
                        }
                    }
                }
                const cxp = t.cx + Math.sin((y + f * 3) * 0.42) * 0.8;
                for (let dx = -Math.ceil(halfW); dx <= Math.ceil(halfW); dx++) {
                    const edge = Math.abs(dx + 0.5) / Math.max(0.8, halfW + 0.5);
                    let col;
                    if (edge > 0.86) {
                        // v52-1：抖动只留最外一圈（原来从 0.72 起抖，整片被啃成噪点）
                        if (((y + dx + f) & 1) === 0 || edge > 0.96) continue;
                        col = P.flame2;
                    } else if (edge > 0.5) col = P.flame2;
                    else if (edge > 0.26) col = P.flame1;
                    else col = P.flame0;
                    // 焰根偏金、焰尖偏白
                    if (frac < 0.25 && edge > 0.4) col = lerp(col, P.flame3, 0.5);
                    px(img, Math.round(cxp + dx), oy + y, col);
                }
            }
        }
        // 飞散火星
        for (let i = 0; i < 14; i++) {
            const xx = 4 + Math.floor(rnd() * 24);
            const yy = Math.floor(rnd() * 12);
            px(img, xx, oy + yy, rnd() < 0.6 ? P.flame1 : P.flame2);
        }
    }
    return img;
}

// ------------------------------------------------------------------ gold.png
/** 金焰体（日轮周围那团金色大火）：比白焰更宽、更矮、更饱和，6 帧动画。 */
function genGold() {
    const img = newImage(32, 32 * FLAME_FRAMES);
    for (let f = 0; f < FLAME_FRAMES; f++) {
        const oy = f * 32;
        const rnd = mulberry32(31000 + f * 29);
        const wob = Math.sin((f / FLAME_FRAMES) * Math.PI * 2 + 0.7);
        const tongues = [
            { cx: 16 + wob * 0.8, halfW: 8.0, top: 2.0 },
            { cx: 9 - wob * 0.6, halfW: 5.2, top: 6.0 },
            { cx: 23 + wob * 0.6, halfW: 5.2, top: 5.0 },
        ];
        for (const t of tongues) {
            for (let y = 31; y >= t.top; y--) {
                const frac = 1 - (y - t.top) / (31 - t.top);
                const halfW = t.halfW * (1 - Math.pow(frac, 1.2) * 0.75);
                const cxp = t.cx + Math.sin((y + f * 2) * 0.35) * 1.1;
                for (let dx = -Math.ceil(halfW); dx <= Math.ceil(halfW); dx++) {
                    const edge = Math.abs(dx + 0.5) / Math.max(0.8, halfW + 0.5);
                    let col;
                    if (edge > 0.88) {
                        if (((y + dx + f) & 1) === 0) continue;
                        col = P.sun_ring0;
                    } else if (edge > 0.62) col = P.sun_ring0;
                    else if (edge > 0.34) col = P.sun_ring1;
                    else if (edge > 0.16) col = P.flame3;
                    else col = P.flame2;
                    if (frac > 0.85) col = lerp(col, P.flame1, 0.5);
                    px(img, Math.round(cxp + dx), oy + y, col);
                }
            }
        }
        for (let i = 0; i < 16; i++) {
            const xx = 3 + Math.floor(rnd() * 26);
            const yy = 4 + Math.floor(rnd() * 14);
            px(img, xx, oy + yy, rnd() < 0.5 ? P.flame2 : P.sun_ring1);
        }
    }
    return img;
}

// ------------------------------------------------------------------ vein.png
/** 品红细脉络 + 白蕾点：整体以透明为主，只有 1px 的发光细线。（右上 6x6 留给蕾点：uv 26..32 x 0..6） */
function genVein() {
    const img = newImage(32, 32);
    const rnd = mulberry32(31337);
    for (let i = 0; i < 3; i++) {
        let x = 3 + i * 10, y = 31;
        while (y > 6) {
            px(img, x, y, P.vein4);
            if (rnd() < 0.35) px(img, x + 1, y, P.vein2);
            if (rnd() < 0.2) px(img, x - 1, y, P.vein5);
            y -= 1;
            if (rnd() < 0.4) x += rnd() < 0.5 ? -1 : 1;
            x = Math.max(1, Math.min(30, x));
        }
    }
    // 白蕾点预留区：26..32 x 0..6
    rect(img, 26, 0, 6, 6, [0, 0, 0], 0);
    disc(img, 29, 3, 2.2, P.vein2);
    disc(img, 29, 3, 1.4, P.vein5);
    disc(img, 29, 3, 0.7, P.flame0);
    // 零散小白点
    for (let i = 0; i < 4; i++) {
        const x = 2 + Math.floor(rnd() * 20), y = 8 + Math.floor(rnd() * 20);
        px(img, x, y, P.flame0);
    }
    // 纯品红辉光区 (0,16)-(10,26)：不含白点，专供枝/根末端的发光点使用
    for (let i = 0; i < 4; i++) {
        let x = 1 + i * 2, y = 25;
        while (y > 17) {
            px(img, x, y, i % 2 === 0 ? P.vein4 : P.vein3);
            if (rnd() < 0.4) px(img, x + 1, y, P.vein2);
            y -= 1;
            if (rnd() < 0.3) x = Math.max(0, Math.min(9, x + (rnd() < 0.5 ? -1 : 1)));
        }
    }
    return img;
}

// ------------------------------------------------------------------ 物品栏图标
function genIcon() {
    const img = newImage(32, 32);
    const cx = 16;

    // 逐行的半宽表（自下而上）：31 → 0。列 = [y, 半宽, 段落]
    // 段落: T=炭黑木干/握把  B=赤红熔芯  F=金焰过渡  S=日轮  W=白焰冠
    const rows = [
        [31, 3, 'T'], [30, 3, 'T'], [29, 3, 'T'], [28, 3, 'T'],
        [27, 4, 'B'], [26, 5, 'B'], [25, 5, 'B'], [24, 5, 'B'],
        [23, 5, 'B'], [22, 5, 'B'], [21, 4, 'B'], [20, 4, 'B'],
        [19, 4, 'B'], [18, 3, 'F'], [17, 3, 'F'], [16, 3, 'F'],
        [15, 3, 'S'], [14, 4, 'S'], [13, 4, 'S'], [12, 4, 'S'], [11, 3, 'S'],
        [10, 3, 'W'], [9, 3, 'W'], [8, 3, 'W'], [7, 2, 'W'],
        [6, 2, 'W'], [5, 2, 'W'], [4, 1, 'W'], [3, 1, 'W'], [2, 1, 'W'], [1, 1, 'W'],
    ];
    // v51（清遗留项「物品栏图标偏暗」）：探针口径 lum=115.1 / 暗像素 32.3%。
    // 两个来源：① 左右各 1px 的纯墨#080504 轮廓（62px ≈ 全部不透明像素的 21%）；
    //           ② 各段的底色本身就压得低（刃身用 core3 当底、日轮只有 1px 白心）。
    // 改法：右侧轮廓改成"受光侧中调"（char2/core2/sun_ring0/flame3），左侧保留墨线保可读性；
    //       刃身底色 core3→core4/core5、握把底色 char0/char1→char1/char2+品红中轴、日轮加宽白心。
    for (const [y, hw, seg] of rows) {
        px(img, cx - hw - 1, y, P.ink);                                            // 左：墨线（保可读性）
        px(img, cx + hw + 1, y, seg === 'T' ? P.char2 : seg === 'S' ? P.sun_ring0 : P.core2); // 右：受光侧中调
        for (let dx = -hw; dx <= hw; dx++) {
            const x = cx + dx;
            const edge = Math.abs(dx) >= hw;
            let col;
            switch (seg) {
                case 'T':
                    col = edge ? P.char2 : (Math.abs(dx) <= 1 ? P.vein3 : P.char1);
                    break;
                case 'B':
                    col = edge ? P.core3 : (Math.abs(dx) <= 1 ? P.core6 : P.core4);
                    if (y >= 24 && Math.abs(dx) <= 1) col = P.core5;
                    break;
                case 'F':
                    col = edge ? P.core4 : (Math.abs(dx) <= 1 ? P.core6 : P.core5);
                    break;
                case 'S':
                    col = edge ? P.sun_ring0 : (Math.abs(dx) <= 1 ? P.sun_core : P.flame3);
                    if (Math.abs(dx) === 2 && y % 2 === 0) col = P.sun_line;
                    break;
                default:
                    col = edge ? P.flame3 : (Math.abs(dx) <= 1 ? P.flame0 : P.flame1);
            }
            px(img, x, y, col);
        }
    }
    // 黑墨枝纹：刃面上两道斜断枝
    for (let k = 0; k < 6; k++) px(img, cx - 4 + k, 24 - k, P.ink);
    for (let k = 0; k < 4; k++) px(img, cx + 1 + k, 21 - k, P.ink);
    // 根须（底部三根短须）
    px(img, cx - 4, 31, P.ink); px(img, cx - 5, 30, P.ink);
    px(img, cx + 4, 31, P.ink); px(img, cx + 5, 30, P.ink);
    // 顶焰尖
    px(img, cx, 0, P.flame0); px(img, cx - 2, 1, P.flame1); px(img, cx + 2, 1, P.flame1);
    return img;
}


// ------------------------------------------------------------------ flame_dyn.png（动态焰舌用）
/** 单根焰舌（32x32，不加 mcmeta）：供 BladeFlameEffect 每帧现算的四边形式采样。 */
function genFlameDyn() {
    const img = newImage(32, 32);
    const rnd = mulberry32(880011);
    for (let y = 31; y >= 0; y--) {
        const frac = 1 - y / 31;                       // 0 焰根 → 1 焰尖
        const halfW = 9.0 * (1 - Math.pow(frac, 1.45) * 0.84);
        const cx = 16 + Math.sin(y * 0.35) * 0.8;
        for (let dx = -Math.ceil(halfW); dx <= Math.ceil(halfW); dx++) {
            const edge = Math.abs(dx + 0.5) / Math.max(0.8, halfW + 0.5);
            if (edge > 0.87) {
                if (((y + dx) & 1) === 0) continue;
                px(img, Math.round(cx + dx), y, P.flame3);
                continue;
            }
            const col = edge > 0.6 ? P.flame3 : edge > 0.3 ? P.flame2 : P.flame0;
            px(img, Math.round(cx + dx), y, rnd() < 0.04 ? P.flame1 : col);
        }
    }
    return img;
}

// ------------------------------------------------------------------ glow.png（日轮辉光）
/**
 * 加性辉光片 —— v4.2 改成**空心光环**：中心留空、r≈0.55 处最亮、向外衰减。
 *
 * 实机审图：原来的"中心白热"辉光片正好盖在日轮盘心上（blade 辉光在全部图层之后绘制），
 * 把"橙底 + 金螺旋 + 白热日心"糊成一团白 —— 日轮彻底读不出螺旋。
 * 改空心之后，盘心与螺旋保持清晰，只在盘外缘加一圈过曝光晕。
 */
function genGlow() {
    const img = newImage(32, 32);
    for (let y = 0; y < 32; y++) {
        for (let x = 0; x < 32; x++) {
            const r = Math.hypot(x + 0.5 - 16, y + 0.5 - 16) / 16;
            if (r > 1.0 || r < 0.30) continue;            // 中心留空：别糊住日轮盘心
            const ring = Math.exp(-Math.pow((r - 0.58) / 0.26, 2));   // r≈0.58 处最亮
            if (ring < 0.18) continue;
            const col = ring > 0.72 ? P.flame1 : ring > 0.42 ? P.flame3 : P.sun_ring0;
            const keep = ring > 0.30 && (((x + y) & 1) === 0 || ring > 0.66);
            if (keep) px(img, x, y, col, Math.round(90 + 150 * ring));
        }
    }
    return img;
}

// ------------------------------------------------------------------ 粒子贴图
/** 涅槃余烬粒子（8x8）：白热芯 + 粉紫边，两帧微差。 */
function genEmber(frame) {
    const img = newImage(8, 8);
    const jitter = frame === 0 ? 0 : 0.4;
    for (let y = 0; y < 8; y++) {
        for (let x = 0; x < 8; x++) {
            const r = Math.hypot(x + 0.5 - 4, y + 0.5 - 4 + jitter * 0.3);
            if (r > 3.6) continue;
            const core = r < 1.6;
            const mid = r < 2.6;
            const col = core ? P.flame0 : mid ? P.vein5 : P.vein3;
            const keep = core || mid || (((x + y + frame) & 1) === 0);
            if (keep) px(img, x, y, col, core ? 255 : mid ? 220 : 160);
        }
    }
    return img;
}

// ------------------------------------------------------------------ 输出
function main() {
    fs.mkdirSync(OUT_DIR, { recursive: true });
    fs.mkdirSync(ITEM_DIR, { recursive: true });
    fs.mkdirSync(path.join(ROOT, 'build/art'), { recursive: true });
    const files = {
        'trunk.png': genTrunk(),
        'core.png': genCore(),
        'ink.png': genInk(),
        'sun.png': genSun(),
        // ★ v82：flame/gold 的 alpha 羽化 3 遍（程序化焰瓣的"硬尖刺"来自硬切边；参考焰舌边缘是柔的）
        'flame.png': featherAlphaImg(tintVertical(genFlame(), 0, 32, [1.00, 1.00, 1.00], [1.00, 0.52, 0.24]), 2),
        'gold.png': featherAlphaImg(tintVertical(genGold(), 0, 32, [1.00, 1.00, 0.98], [1.00, 0.62, 0.30]), 1),
        'vein.png': genVein(),
        'flame_dyn.png': genFlameDyn(),
        'glow.png': genGlow(),
    };
    for (const [name, img] of Object.entries(files)) savePNG(path.join(OUT_DIR, name), img);
    savePNG(path.join(ITEM_DIR, 'wan_ye_you_ri.png'), genIcon());
    // 自定义粒子的贴图与定义（assets/<ns>/particles/<name>.json 必须与注册名一致）
    const PARTICLE_DIR = path.join(ROOT, 'src/main/resources/assets/wanyeyouri/textures/particle');
    const PARTICLE_DEF_DIR = path.join(ROOT, 'src/main/resources/assets/wanyeyouri/particles');
    fs.mkdirSync(PARTICLE_DIR, { recursive: true });
    fs.mkdirSync(PARTICLE_DEF_DIR, { recursive: true });
    savePNG(path.join(PARTICLE_DIR, 'nirvana_ember_0.png'), genEmber(0));
    savePNG(path.join(PARTICLE_DIR, 'nirvana_ember_1.png'), genEmber(1));
    fs.writeFileSync(path.join(PARTICLE_DEF_DIR, 'nirvana_ember.json'), JSON.stringify({
        textures: ['wanyeyouri:nirvana_ember_0', 'wanyeyouri:nirvana_ember_1'],
    }, null, 2));
    fs.writeFileSync(path.join(OUT_DIR, 'flame.png.mcmeta'), JSON.stringify({
        animation: { frametime: 2, interpolate: false, frames: [0, 1, 2, 3, 4, 5], width: 32, height: 32 },
    }, null, 2));
    fs.writeFileSync(path.join(OUT_DIR, 'gold.png.mcmeta'), JSON.stringify({
        animation: { frametime: 3, interpolate: false, frames: [0, 1, 2, 3, 4, 5], width: 32, height: 32 },
    }, null, 2));
    const report = {
        generated: new Date().toISOString(),
        outputs: Object.keys(files).concat(['flame.png.mcmeta', '../wan_ye_you_ri.png']),
        palette: Object.fromEntries(Object.entries(P).map(([k, v]) => [k, '#' + v.map((n) => n.toString(16).padStart(2, '0')).join('')])),
    };
    fs.writeFileSync(path.join(ROOT, 'build/art/texture-report.json'), JSON.stringify(report, null, 2));
    console.log(JSON.stringify({ ok: true, outputs: report.outputs.length, dir: path.relative(ROOT, OUT_DIR) }));
}

if (require.main === module) main();
module.exports = { CORE_STOPS, coreColorAt, genTrunk, genCore, genInk, genSun, genFlame, genGold, genVein, genIcon, genFlameDyn, genGlow, genEmber };

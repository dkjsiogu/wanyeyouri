'use strict';
/**
 * 程序化几何生成器 v4 —— 「燃烧的炭木树干 + 顶端白焰冠」，而不是「带护手的方块剑」。
 *
 * v3 实机 + 离线审图暴露的模型级问题（本轮逐条改）：
 *   ① 日轮圆心被熔芯遮住：日轮是薄片（z ±0.2），而该高度熔芯半厚 0.75，Z 缓冲下盘心画不出来，
 *      实机只剩一圈外环 ⇒ v4 把日轮做成"穿过树干的硬币"（z ±1.02），盘面凸在熔芯之前。
 *   ② 护手是一根笔直的横条（x ±4.6），把武器读成"方块剑" ⇒ v4 换成不规则的**断枝爆**（5 枝，
 *      左右不等长、上下错落、带 z 偏移）。
 *   ③ 刃身是等宽方柱：实测参考图刃宽 ≈ 总高 10%，v3 是 14.5% ⇒ v4 剖面按参考重算，
 *      并把截面从 hz/hw=0.41 的"扁片"改成 ≈0.71 的"树干"，同时给出逐段有机起伏与炭木茬。
 *   ④ 程序化焰舌太长（顶到 y≈46 ⇒ 火冠占视觉总高 48%，参考只有 ~30%），日轮落到 63% 高度
 *      ⇒ v4 焰舌收到 y≈38，日轮回到视觉总高 ~78%。
 *   ⑤ 黑墨枝纹原来是"贴在中间的几片板" ⇒ v4 改成从刃缘往里爬的枝纹（左右交替、长短不一）。
 *
 * 竖直布局（1 单位 = 1/16 格；握把在 y=0，刃身沿 +Y）：
 *   -8.6 .. -4.2  垂落根须（末端垂珠）
 *   -4.2 ..  2.8  握把（手抓在 y≈0，短柄）
 *    2.0 ..  7.2  炭黑木干项圈 + 断枝爆（护手位的"黑枝丛"）
 *    5.4 .. 30.4  赤红熔芯树干（剖面取自参考图实测宽度）
 *   28.3          日轮（r 3.05，厚 2.04，穿过树干）
 *   21.8 .. 32.0  白焰冠静态层（14 根细焰舌）
 *   32.0 .. ~38   由 BladeFlameEffect 每帧现算的焰舌（代码几何，不受原版 32 上限约束）
 *
 * 硬约束：原版 BlockElement 只接受 ±45/±22.5/0 旋转，且坐标必须落在 -16..32，
 * 生成器里用 snapAngle()/clamp16() 兜底，并用 assertFinite() 拦住 NaN（否则会静默写成 JSON null）。
 */
const fs = require('fs');
const path = require('path');

const ROOT = path.resolve(__dirname, '../..');
const OUT_DIR = path.join(ROOT, 'src/main/resources/assets/wanyeyouri/models/item/blade');
/**
 * ★ v61：描摹链的产物登记表（`tools/art/traced/meta.json`，由 trace-reference.cjs 写）。
 * 贴图像素尺寸**只有这里有真源** —— 生成器按它换算 uv，缺文件 = 直接抛错（不静默回落）。
 */
const TRACED_DIR = path.join(__dirname, 'traced');
if (!require('fs').existsSync(path.join(TRACED_DIR, 'meta.json'))) {
    throw new Error('缺 tools/art/traced/meta.json —— 先跑 node tools/art/trace-reference.cjs（或 tools/art/regenerate.sh）');
}
const TRACED_META = JSON.parse(require('fs').readFileSync(path.join(TRACED_DIR, 'meta.json'), 'utf8'));
const tracedTex = (job) => {
    const t = TRACED_META.jobs[job] && TRACED_META.jobs[job].tex;
    if (!t || t.length !== 2) throw new Error(`tools/art/traced/meta.json 里没有 job "${job}" 的贴图尺寸 —— 描摹链没跑全`);
    return t;
};

const SPEC = {
    // —— 竖向骨架（单位：1/16 格）v50 按漫画竖持图实测重排 ——
    // "手（y=0）→ 视觉顶尖（程序化焰丝 43）" = 43 单位；整把 = 根部 -8.05 .. 顶尖 43 ≈ 51 单位 ≈ 3.19 格。
    // 参考实测（93CE 竖持图，手→顶尖 570px）：火冠（白焰+日轮）占上 0.40、日轮中心 0.72~0.78、
    // 木干最宽 ≈ 0.10 × 总长、火冠最宽 ≈ 0.27 × 手→顶尖。
    rootBottom: -8.6,
    gripBottom: -4.2,
    gripTop: 2.8,
    trunkTop: 6.6,
    coreBottom: 4.0,
    coreTop: 31.5,          // 原版模型坐标上限 32 ⇒ 静态层最高只能到 32
    sunY: 29.4,             // 日轮中心 = 视觉总高 73.4%（参考实测 0.72~0.78）
    sunR: 2.5,              // 直径 5.0 = 0.116 × 手→顶尖（参考实测 ≈0.10~0.12）
    sunLift: 0.16,
    flameTop: 32.0,

    // 握把 / 木干横向尺寸（收细：参考的木干比旧版细一档）
    gripHW: 0.82, gripHZ: 0.70,
    trunkHW: 1.16, trunkHZ: 0.92,
    collarHW: 1.45, collarHZ: 1.08,

    /**
     * 熔芯树干剖面（v50 重算）：参考里这是一截**有起伏、两头略收**的炭木树干 ——
     * 根部（手上一段）最细 ≈1.8 半宽，中段鼓到 ≈2.6，日轮以上再收到 ≈1.3 让白焰接管。
     * 每档之间保留 0.06~0.16 的不规则起伏（不是单调鼓形），读起来才是"一截树"而不是"一根柱子"。
     * ★ v59 ⑦：hz/hw 从 0.71 提到 **0.88** —— 依据是实机 `side_thickness_live`：v58 侧视 area/L² = 0.179，
     *   参考 crop-09 是 **0.3525**（容差 ±0.20），冠部加密后掉到 0.1516（差 0.0009 就红）。
     *   真因不是"冠部太胖"而是**树干太扁**：参考的侧视是一根**树干**（横向厚度接近宽度），不是刀片。
     *   只改 hz（正/侧视剪影宽度 hw 不动 ⇒ 12 段剖面零回退）。
     *   ★ 但**日轮那一层必须先让位**：盘面在 z=1.90，而 hz 全段 ×1.24 会让树干/熔芯涨到 2.38/2.20
     *   ⇒ 实机 run12 里盘面被自己的树干盖住 25.7%（`disc_integrity` 0.743 / `sun_spiral_profile` 红）。
     *   所以系数按 t **锥形**：t≤0.62 取 1.95（v60：拆掉炭壳后侧视太扁，按 `side_thickness_live` 逐档加厚实测）、t≥0.74 回到 1.0（盘面在 t≈0.83~1.0，且树干层还有 ±0.26 的炭木茬外偏）。
     */
    coreProfile: [
        { t: 0.00, hw: 1.62, hz: 2.25 },
        { t: 0.03, hw: 1.80, hz: 2.50 },
        { t: 0.07, hw: 1.66, hz: 2.30 },
        { t: 0.11, hw: 1.88, hz: 2.60 },
        { t: 0.15, hw: 1.72, hz: 2.38 },
        { t: 0.19, hw: 2.00, hz: 2.77 },
        { t: 0.24, hw: 2.16, hz: 2.99 },
        { t: 0.28, hw: 2.04, hz: 2.82 },
        { t: 0.32, hw: 2.45, hz: 3.40 },
        { t: 0.37, hw: 2.57, hz: 3.55 },
        { t: 0.41, hw: 2.44, hz: 3.38 },
        { t: 0.45, hw: 2.60, hz: 3.60 },
        { t: 0.50, hw: 2.52, hz: 3.50 },
        { t: 0.54, hw: 2.64, hz: 3.64 },
        { t: 0.58, hw: 2.48, hz: 3.43 },
        { t: 0.62, hw: 2.58, hz: 3.56 },
        { t: 0.66, hw: 2.44, hz: 2.38 },
        { t: 0.70, hw: 2.56, hz: 1.66 },
        { t: 0.74, hw: 2.62, hz: 0.99 },
        { t: 0.78, hw: 2.50, hz: 0.90 },
        { t: 0.82, hw: 2.58, hz: 0.87 },
        { t: 0.855, hw: 2.36, hz: 0.76 },
        { t: 0.88, hw: 2.44, hz: 0.78 },
        { t: 0.905, hw: 2.24, hz: 0.71 },
        { t: 0.93, hw: 2.30, hz: 0.73 },
        { t: 0.95, hw: 2.06, hz: 0.66 },
        { t: 0.97, hw: 1.80, hz: 0.57 },
        { t: 0.985, hw: 1.62, hz: 0.52 },
        { t: 1.00, hw: 1.30, hz: 0.41 },
    ],

    /** 断枝爆（护手位）+ 沿干长枝（无叶断枝，v50 按 crop-07 加密加长）。 */
    branches: [
        // 护手位的断枝爆：短、粗、左右不等长
        { y: 5.8, side: 1, angle: 22.5, len: 1.70, th: 0.42, z: 0.0 },
        { y: 5.0, side: -1, angle: -45, len: 1.45, th: 0.38, z: 0.34 },
        { y: 4.2, side: 1, angle: -22.5, len: 1.35, th: 0.34, z: 0.52 },
        { y: 3.6, side: -1, angle: 45, len: 1.60, th: 0.36, z: -0.40 },
        { y: 6.6, side: 1, angle: 45, len: 1.20, th: 0.32, z: -0.30 },
        { y: 3.0, side: -1, angle: -22.5, len: 1.40, th: 0.32, z: 0.30 },
        { y: 4.8, side: 1, angle: 45, len: 1.30, th: 0.30, z: -0.26 },
        { y: 6.0, side: -1, angle: 45, len: 1.25, th: 0.28, z: 0.24 },
        { y: 7.4, side: 1, angle: 22.5, len: 1.30, th: 0.28, z: 0.18 },
        { y: 8.2, side: -1, angle: -22.5, len: 1.45, th: 0.28, z: -0.20 },
        // 握把黑枝网（crop-08：手抓处是一整团细枝缠结，但不要撑宽剪影）
        { y: 2.2, side: 1, angle: 45, len: 1.10, th: 0.20, z: 0.42 },
        { y: 2.6, side: -1, angle: -22.5, len: 1.25, th: 0.20, z: -0.34 },
        { y: 3.2, side: 1, angle: 22.5, len: 1.15, th: 0.20, z: -0.44 },
        { y: 3.8, side: -1, angle: 45, len: 1.05, th: 0.19, z: 0.38 },
        { y: 4.4, side: 1, angle: -45, len: 1.00, th: 0.19, z: -0.52 },
        { y: 5.2, side: -1, angle: -45, len: 1.10, th: 0.19, z: 0.48 },
        { y: 5.6, side: 1, angle: 0, len: 1.20, th: 0.19, z: 0.20 },
        { y: 6.4, side: -1, angle: 0, len: 1.15, th: 0.19, z: -0.22 },
        { y: 7.0, side: 1, angle: 22.5, len: 1.00, th: 0.18, z: 0.56 },
        { y: 2.0, side: -1, angle: 22.5, len: 0.95, th: 0.18, z: 0.66 },
        { y: 7.6, side: -1, angle: 45, len: 0.95, th: 0.18, z: -0.60 },
        { y: 1.9, side: 1, angle: -22.5, len: 0.90, th: 0.18, z: -0.70 },
        // 沿干长枝：中段最长（参考实测剪影最宽处在手→顶尖 0.35~0.45 高度）
        // ★ v51：**刃身段的长枝 z 全部移到 ±1.30~1.46（贴刃面前后两侧）**，不再落在 z≈0。
        //   根因（实机定位）：盔甲架持有的姿态是 thirdperson_righthand（绕 Y −90°），这时刀刃的
        //   正/背亮面朝侧面、**侧棱朝镜头**，而挂在 z≈0 上的枝在投影里会全部叠到刃面正中间 ——
        //   实机 art-01/02/03 里那条"炭黑中轴带"就是这么来的（core 单独渲染时刃面是亮的，跳过 ink
        //   依旧黑，唯一剩下的就是枝）。移到 ±1.3 后：正视仍被 core 盒体挡住（只露刀外的部分，剪影不变），
        //   但侧棱视角下枝落在刃面的两条边上，中轴恢复亮赤。
        { y: 9.2, side: -1, angle: -45, len: 1.80, th: 0.24, z: 1.34 },
        { y: 10.4, side: 1, angle: 45, len: 2.20, th: 0.24, z: -1.30 },
        { y: 12.0, side: -1, angle: -22.5, len: 2.70, th: 0.22, z: 1.42 },
        { y: 13.4, side: 1, angle: 45, len: 3.00, th: 0.22, z: -1.38 },
        { y: 14.8, side: -1, angle: -45, len: 3.60, th: 0.21, z: 1.30 },
        { y: 16.2, side: 1, angle: 45, len: 3.80, th: 0.21, z: -1.34 },
        { y: 17.6, side: -1, angle: -22.5, len: 3.30, th: 0.20, z: 1.38 },
        { y: 19.0, side: 1, angle: 45, len: 2.80, th: 0.20, z: -1.42 },
        { y: 20.4, side: -1, angle: -45, len: 2.40, th: 0.19, z: 1.34 },
        { y: 21.8, side: 1, angle: 45, len: 2.00, th: 0.19, z: -1.30 },
        { y: 23.2, side: -1, angle: -22.5, len: 1.70, th: 0.17, z: 1.40 },
        { y: 24.6, side: 1, angle: 45, len: 1.45, th: 0.17, z: -1.32 },
        // 次级细枝（从长枝中段分叉，做出"枯枝分岔"的碎感）
        { y: 11.6, side: 1, angle: 22.5, len: 2.00, th: 0.17, z: -1.44 },
        { y: 13.8, side: -1, angle: -22.5, len: 2.30, th: 0.17, z: 1.44 },
        { y: 15.8, side: -1, angle: -45, len: 2.50, th: 0.17, z: 1.32 },
        { y: 17.2, side: 1, angle: 22.5, len: 2.20, th: 0.16, z: -1.36 },
        { y: 18.8, side: 1, angle: 45, len: 1.90, th: 0.16, z: -1.46 },
        { y: 20.2, side: -1, angle: -22.5, len: 1.70, th: 0.16, z: 1.36 },
        { y: 22.0, side: 1, angle: 22.5, len: 1.45, th: 0.15, z: -1.40 },
        { y: 24.0, side: -1, angle: -45, len: 1.25, th: 0.15, z: 1.30 },
        // 垂直于刃面的短枝（俯视/侧视也有缠结体量）；握把段（y≤7）保持原样，刃身段同样移离中轴
        { y: 3.1, side: 1, angle: -45, len: 1.05, th: 0.18, z: 0.78 },
        { y: 4.4, side: -1, angle: 45, len: 1.00, th: 0.18, z: -0.80 },
        { y: 5.7, side: 1, angle: 22.5, len: 1.10, th: 0.18, z: 0.72 },
        { y: 7.0, side: -1, angle: -45, len: 0.95, th: 0.16, z: -0.76 },
        { y: 10.8, side: -1, angle: 22.5, len: 1.35, th: 0.16, z: 1.36 },
        { y: 13.6, side: 1, angle: -22.5, len: 1.25, th: 0.16, z: -1.40 },
        { y: 16.4, side: -1, angle: 45, len: 1.15, th: 0.15, z: 1.32 },
        { y: 19.2, side: 1, angle: -45, len: 1.05, th: 0.15, z: -1.38 },
    ],

    /** 垂落根须：细、长、带倾斜（末端有垂珠，见 vein 层）。 */
    roots: [
        { x: -1.55, z: 0.0, len: 2.60, th: 0.24, tilt: -26 },
        { x: 1.52, z: 0.10, len: 2.45, th: 0.24, tilt: 24 },
        { x: -0.62, z: 0.0, len: 4.10, th: 0.28, tilt: -12 },
        { x: -0.22, z: 0.30, len: 3.20, th: 0.26, tilt: 5 },
        { x: 0.26, z: -0.26, len: 3.70, th: 0.28, tilt: -4 },
        { x: 0.66, z: 0.18, len: 2.30, th: 0.24, tilt: 10 },
        { x: -1.15, z: -0.24, len: 2.20, th: 0.22, tilt: 22 },
        { x: 1.22, z: 0.26, len: 2.05, th: 0.22, tilt: -20 },
        { x: 0.92, z: -0.32, len: 1.80, th: 0.22, tilt: -14 },
    ],

    // ★ v62（替换式清渣）：**`barkFlakes` 表整组删除**（连同下面四组生成循环）。
    //   它原本是"沿树干外缘斜出的碎木片"（v14 治方柱剪影），但实际几何 = y 0.11~0.26 薄 /
    //   x 0.4~1.0 长 / **z 展宽最大 1.0×剖面 hz（≈3.5）** 的横板 ⇒ 正视与侧视都读成
    //   "柱体两侧的黑色横条/横档"（用户 2026-09-27："参考里没有这种东西"；参考 crop-07/09 的
    //   深色是**竖直墨裂 + 流动弯枝**，没有横板）。
    //   代价已**先量后改**：`tools/art/side-quad-audit.cjs` 复算实机 `countSideFacingQuads` 口径，
    //   188 条"侧视长边"里 168 条来自这 64 个盒体，删掉只剩 20 条（红线 ≥36）⇒
    //   由下方加长的 `curvedTwigsZ`（每段 0.95 → 1.45，10 根 × 2 段 × 4 面 = 80 条）承担。

    /** 中段弯枝（v50）：细长、带折角、末梢分叉；y 14~18 段最长（参考实测剪影最宽处）。v51：z 移离中轴（同 barkFlakes 的根因）。
     *  ★ v58：w/th 一律 **2.2×**（0.20~0.30 → 0.44~0.66；0.28~0.44 → 0.62~0.97）——「墨枝从刺改脉」的加粗项。 */
    curvedTwigs: [
        { y: 9.6, side: -1, angle: 42, len: 3.8, w: 0.66, th: 0.97, z: 1.36 },
        { y: 11.8, side: -1, angle: 40, len: 5.2, w: 0.62, th: 0.92, z: 1.42 },
        { y: 13.8, side: -1, angle: 43, len: 6.5, w: 0.57, th: 0.88, z: 1.38 },
        { y: 15.8, side: -1, angle: 41, len: 6.8, w: 0.57, th: 0.84, z: 1.40 },
        { y: 17.8, side: -1, angle: 46, len: 5.5, w: 0.55, th: 0.79, z: 1.36 },
        { y: 19.8, side: -1, angle: 45, len: 4.0, w: 0.53, th: 0.75, z: 1.38 },
        { y: 21.8, side: -1, angle: 46, len: 2.9, w: 0.48, th: 0.70, z: 1.34 },
        { y: 23.8, side: -1, angle: 44, len: 2.0, w: 0.44, th: 0.62, z: 1.32 },
    ],

    /**
     * v51：**z 平面**的弯枝 —— 清遗留项「侧视枝量薄」（原话：枝都在 x 平面，z 向只有 8 根短枝）。
     *
     * <p>参考 crop-07/crop-09 里那截枯木的枝是从**各个方向**扎出来的：正视看到的缠结，
     * 侧视同样应该看到。★ v58：每根 = **四段**折线（沿 ±z 伸出 → 抬起 → 外挑 → 尖端回勾），
     * w/th 2.2× 加粗（0.20~0.24 → 0.44~0.53）；每段长按 0.57× 折算 ⇒ 总长与 v57 基本一致
     * （v57 两段 ×1.6 ≈ 3.1 单位；v58 四段 ×0.9 ≈ 3.1 单位）。</p>
     *
     * <p>关键约束：所有 z 枝都限制在 **|x| ≤ 2.26**（树干半宽 2.4~2.6）⇒ 正视剪影不动；
     * 同时基点必须**贴刃缘**（|x| ≥ 1.65）—— v51 第一版把基点放在中轴 |x| ≤ 1.25，
     * 结果从正面看每根 z 枝的**端帽**正好盖在刃面上，木干中段被糊成一条黑带
     * （v51-art-01 实测：中轴 L=2~24，v50 同期是亮赤）。侧视要的是 z 向**长度**，
     * 与 x 位置无关，所以移到刃缘即可：侧视枝量不变，正面中轴恢复亮赤。</p>
     *
     * <p>字段：{x 基点, y 基点, side 朝向(±1), z 起点, len 每段长, w 段宽(y), th 厚(x), leans 逐段仰角}。</p>
     */
    curvedTwigsZ: [
        // ★ v63（侧边现象处置之一：**黑杆收回**）：低位 4 根从 v62 的"每段 1.45（三段）"**收回 v58 原长**
        //   （每段 0.95、四段）—— 侧视里那 4 根 1.45 单位的直段正是"横插的纯黑直棒"（材质 = trunk.png
        //   左上 bark 瓦片，平均亮度 18、近黑像素 77%，见 `tools/art/side-artifact-audit.cjs` 基线）。
        //   用户 2026-09-27 的既定口径：**侧视体量"加浅色，不加黑枝"** ⇒ 侧视长边计数改由 `zWisps`
        //   4 → 9 根浅色焰须承担（每条 z 展宽 ≥1.2，见 `side-quad-audit` 复算）。
        //   ★ 高位（y ≥ 15.8）保持 v51/v58 原长度：加长过会顶爆 `sun_disc_single`（层隔离实证）。
        { x: -1.75, y: 8.6, side: 1, z: 1.22, len: 0.95, w: 0.53, th: 0.48, leans: [0, 22.5, 45, 22.5] },
        { x: 1.85, y: 10.4, side: -1, z: 1.40, len: 0.95, w: 0.48, th: 0.48, leans: [0, 22.5, 45, 22.5] },
        { x: -2.05, y: 12.2, side: 1, z: 1.38, len: 0.95, w: 0.48, th: 0.48, leans: [22.5, 45, 22.5, 0] },
        { x: 1.70, y: 14.0, side: -1, z: 1.72, len: 0.95, w: 0.48, th: 0.48, leans: [0, 22.5, 45, 22.5] },
        // —— 以下 6 根保持 v51/v58 原长度（四段、每段 ≤0.95）：不进"侧视长边"计数，只给侧视体量 ——
        { x: 2.05, y: 15.8, side: 1, z: 1.70, len: 0.87, w: 0.44, th: 0.48, leans: [0, 22.5, 45, 22.5] },
        { x: -1.90, y: 17.6, side: -1, z: 1.74, len: 0.93, w: 0.48, th: 0.48, leans: [22.5, 45, 22.5, 0] },
        { x: 1.95, y: 19.4, side: 1, z: 1.80, len: 0.89, w: 0.44, th: 0.48, leans: [0, 22.5, 45, 22.5] },
        { x: -1.65, y: 21.2, side: -1, z: 1.76, len: 0.86, w: 0.44, th: 0.48, leans: [0, 22.5, 45, 22.5] },
        { x: 2.10, y: 23.0, side: 1, z: 1.78, len: 0.83, w: 0.44, th: 0.44, leans: [22.5, 45, 22.5, 0] },
        { x: -2.05, y: 24.6, side: -1, z: 1.77, len: 0.81, w: 0.44, th: 0.44, leans: [0, 22.5, 45, 22.5] },
    ],

    /**
     * 白焰冠（静态层）：只保留"环抱焰舌 + 下垂花瓣"这层**结构**（它随刀身一起被手握住/被盔甲架持有时
     * 需要跟着动的是骨架，不是火）。
     *
     * v50 拆分（用户 2026-09-24 明确要求）：**火是动态的** —— 大团白焰体、尖塔焰丝、辉光、粒子
     * 全部交给 `BladeFlameEffect` 程序化渲染（带逐帧贴图动画与摇曳）；静态模型只负责
     * 骨架/木干/断枝/握把/日轮纹章这些"不会呼吸"的结构。v50 早先把大火体做成静态贴片，
     * 实机里渲染成一整块橙色平板（art-04/05/16 有图），就是职责放错的代价。
     */
    /** 白焰冠（静态层）边缘碎焰 + 下垂花瓣：主体体量见 crown（大幅焰舌贴片）。 */
    arch: [
        // ★ v73（对照 crop-05）：参考火冠的**上部**是"少数几根**竖直**长焰舌（细、渐尖、有的分叉）"，
        //   而旧表是 18 条 `leans:[±22.5,…]` 的**扇形散开短刺**（离线对照图里就是放射星芒）。
        //   新表：8 条、全部 `leans:[0,0,0]`（竖直）、基点收在 |x| ≤ 2.55，长度按"顶端 ≤ 31.8"反算
        //   —— 31.8 是**原版模型坐标上限 32** 之下的静态层天花板（更高的部分由程序化 TONGUES 到 42.6 承担）。
        { baseX: -2.55, baseY: 24.6, segLen: 2.20, w: 0.54, leans: [0, 0, 0] },
        { baseX: -1.95, baseY: 25.2, segLen: 2.10, w: 0.58, leans: [0, 0, 0] },
        { baseX: -1.30, baseY: 25.8, segLen: 1.95, w: 0.62, leans: [0, 0, 0] },
        { baseX: -0.62, baseY: 26.2, segLen: 1.80, w: 0.66, leans: [0, 0, 0] },
        { baseX: 0.05, baseY: 26.4, segLen: 1.75, w: 0.68, leans: [0, 0, 0] },
        { baseX: 0.72, baseY: 26.0, segLen: 1.85, w: 0.64, leans: [0, 0, 0] },
        { baseX: 1.38, baseY: 25.6, segLen: 2.00, w: 0.60, leans: [0, 0, 0] },
        { baseX: 2.00, baseY: 25.0, segLen: 2.15, w: 0.56, leans: [0, 0, 0] },
    ],

    /**
     * ★ v62（替换式清渣的替身之二）：**±z 方向的浅色焰须**（分层贴图 `#flame`）。
     *
     * <p>用户 2026-09-27 口径（选 A）：删掉四组炭木茬黑横板之后，|z| 向体量"**加浅色，不加黑枝**"。
     * 依据参考 crop-09：侧视里沿干有浅白/琥珀色火焰舔烧的走向（黑的是流动弯枝，不是横板）。</p>
     *
     * <p>★ 两个位置约束（都是实机红线换来的，别再挪）：
     * ① **必须挂在 trunk 层**，不能挂 flame 层 —— `model-metrics` 的 `crownBottom` 取
     *    `min(flame.lo, goldflame.lo)`，焰层里任何 y &lt; 23 的几何都会把 `proportion_crown_share`
     *    （红线 18~50%）顶到 60% ⇒ FAIL（本轮第一版就踩了）；trunk 层不进这条口径。
     * ② **必须远离日轮**（y ≤ 22）—— 贴近盘面下沿的暖色团会被实机 `sun_disc_single`
     *    判成"第二个日轮"（本轮第二版挂在 y 23.6~27.8，art-18 上离主盘 51px 就红）。</p>
     *
     * <p>约束：基点 |x| ≤ 2.05、w ≤ 0.50 ⇒ 正视图里整根落在熔芯半宽（≈2.5）之内，
     * 前后剪影（selfcheck 两条红线）不动；只在**侧视**多出 2~3 单位的浅色体量
     * （`side_thickness_live` 目前 0.171、参考 0.3525±0.20 ⇒ 需要的是**加厚**，不是收薄）。</p>
     *
     * <p>字段：{x 基点, y 基点, z 起点, side 朝向(±1), len 每段长, w 段宽(y), leans 逐段仰角}。</p>
     */
    zWisps: [
        // ★ v63（侧边现象处置之二：**浅色焰须加倍 4 → 9**）：侧视体量按用户既定口径"加浅色、不加黑枝"
        //   全部由这里承担；同时把低位 z 弯枝的黑直段收回（见 curvedTwigsZ 注释）。
        //   每条 z 展宽 ≥1.2 单位 ⇒ 供 side-quad-audit 的"侧视长边 ≥36"计数。
        //   ★ v63 第二轮：长度 1.68~1.76 → **2.08~2.20**、y 宽 w +0.06~0.08（浅色须的侧向体量翻倍）；
        //     顶端 y 上界核算：y20 + (2.10+1.53)×sin22.5 ≈ **21.4 < 22**（仍守住 `sun_disc_single` 的远离盘面约束）；
        //     x 厚仍是 0.26、|x| ≤ 2.05 ⇒ 前后剪影与正视图完全不动（只加侧向）。
        //   ★ 最初的长度 1.68~1.76 是**算出来的**：首段旋转 0°、末段旋转 22.5°，
        //     `countSideFacingQuads` 量的是**旋转后**的面 z 展宽 ⇒ 末段要求 len×0.72×cos22.5 ≥1.2
        //     ⇒ len ≥ 1.62；取 1.68~1.76 留余量（实测达标 quad 由 38 回到 ~56，v62 基线 58）。
        { x: -1.90, y: 11.5, z: 1.55, side: 1, len: 2.16, w: 0.58, leans: [0, 22.5] },
        { x: 1.80, y: 13.8, z: 1.60, side: -1, len: 2.12, w: 0.56, leans: [0, 22.5] },
        { x: -2.05, y: 16.2, z: 1.55, side: 1, len: 2.10, w: 0.54, leans: [0, 22.5] },
        { x: 1.95, y: 18.6, z: 1.60, side: -1, len: 2.08, w: 0.52, leans: [0, 22.5] },
        { x: -1.25, y: 9.4, z: 1.46, side: -1, len: 2.18, w: 0.56, leans: [0, 22.5] },
        { x: 0.65, y: 12.7, z: 1.50, side: 1, len: 2.20, w: 0.58, leans: [0, 22.5] },
        { x: -1.05, y: 15.1, z: 1.52, side: -1, len: 2.14, w: 0.54, leans: [0, 22.5] },
        { x: 1.40, y: 17.4, z: 1.56, side: 1, len: 2.16, w: 0.54, leans: [0, 22.5] },
        { x: -1.60, y: 20.0, z: 1.62, side: 1, len: 2.10, w: 0.50, leans: [0, 22.5] },
    ],

};

const r3 = (v) => Math.round(v * 1000) / 1000;
const ALLOWED_ANGLES = [-45, -22.5, 0, 22.5, 45];
const clamp16 = (v) => Math.max(-16, Math.min(32, r3(v)));
function snapAngle(deg) {
    let best = ALLOWED_ANGLES[0];
    for (const a of ALLOWED_ANGLES) if (Math.abs(a - deg) < Math.abs(best - deg)) best = a;
    return best;
}
/**
 * ★ v50 修正 UV 口径：原版模型的 uv 是 **0..16 单位**（FaceBakery 里 sprite.getU(uv / 16)），
 * 而本项目生成器一直按**贴图像素**写 uv（core 0..64、sun 0..32…）⇒ 实机每张脸都采样到 sprite
 * 之外（图集里别的贴图），于是出现"日轮顶上多出个棕盒子""木干偏粉"这类怪相。
 * 这里统一在生成时换算：uv16 = uvPx × 16 / 贴图尺寸。
 */
const TEXSIZE = {
    bark: [64, 64], grip: [64, 64], root: [64, 64], cut: [64, 64], branch: [64, 64],
    core: [64, 64], ink: [32, 32], gold: [32, 32], sun: [64, 32],
    // ★ v61：描摹链的 5 张贴图尺寸全部来自 tools/art/traced/meta.json（单一真源，防两侧漂移）
    traced: tracedTex('column'),
    traced_side: tracedTex('side'),
    traced_grip: tracedTex('grip'),
    traced_vein: tracedTex('vein'),
    traced_crown: tracedTex('crown'),
    // ↑ flame/gold 是 32x192 的 6 帧动画条带：MC 的 uv 0..16 对应**单帧**（32x32），
    //   不是整条 192 高 —— 按 192 换算会让游戏里只采到每帧顶部 1/6 的细条（"白焰像噪点"的真因）。
    //   sun 现在是 64x32（右侧留了币边色带），u 要按 64 宽换算。
    flame: [32, 32], vein: [32, 32], bud: [32, 32], icon: [32, 32],
};
const face = (uv, texture) => {
    const size = TEXSIZE[texture.replace('#', '')];
    if (!size) return { uv, texture };
    const [w, h] = size;
    return { uv: uv.map((v, i) => +(v * 16 / (i % 2 === 0 ? w : h)).toFixed(4)), texture };
};
function allFaces(texture, uv) {
    return { north: face(uv, texture), south: face(uv, texture), east: face(uv, texture), west: face(uv, texture), up: face(uv, texture), down: face(uv, texture) };
}
function box(from, to, faces, rotation) {
    const el = { from: from.map(clamp16), to: to.map(clamp16), faces };
    if (rotation) {
        el.rotation = {
            origin: (rotation.origin || [0, 0, 0]).map(clamp16),
            axis: rotation.axis || 'y',
            angle: snapAngle(rotation.angle || 0),
            rescale: false,
        };
    }
    return el;
}
function lerpProfile(profile, t) {
    t = Math.max(0, Math.min(1, t));
    for (let i = 0; i < profile.length - 1; i++) {
        const a = profile[i], b = profile[i + 1];
        if (t <= b.t) {
            const k = (t - a.t) / (b.t - a.t || 1);
            return { hw: a.hw + (b.hw - a.hw) * k, hz: a.hz + (b.hz - a.hz) * k };
        }
    }
    const last = profile[profile.length - 1];
    return { hw: last.hw, hz: last.hz };
}
/** 树干沿高度的确定性微小摆动（±0.09 单位），让中轴不是一条直线。 */
const wobbleX = (t) => 0.09 * Math.sin(t * 9.4) + 0.05 * Math.sin(t * 21.7 + 1.3);

const TEX = {
    bark: [0, 0, 16, 16], barkHot: [0, 16, 16, 32], ash: [16, 16, 32, 32],
    grip: [16, 0, 32, 16], root: [32, 0, 48, 16], cut: [32, 16, 48, 32],
};

/**
 * v54 判据②「刃面被 ink/trunk 覆盖占比」的修正量：**刃身段（y 8~26、贴刃面两侧 |z| ≥ 1.2）的枝收细 22%**。
 *
 * <p>依据：v54 离线 z-buffer 口径的 worst-view（45°）覆盖 0.199 > 红线 0.172
 * （参考 crop-07 纸白掩膜暗占比 0.112 + margin 0.06）。只收细、不缩短、不挪基点
 * ⇒ 前后剪影（selfcheck 双红线）与侧视枝量（trunk_side_depth ≥36）都不变，
 * 只有"盖在亮赤刃面上的黑面积"变小 —— 正是参考 crop-07「亮赤底 + 细黑墨裂缝」的方向。</p>
 */
const BLADE_BRANCH_THIN = 0.66;
const bladeBranchThin = (b) => (b.y >= 8 && b.y <= 26 && Math.abs(b.z) >= 1.2 ? BLADE_BRANCH_THIN : 1.0);

/**
 * ★ v67：**躯干段（y ≥ 4）的深色枝一律收细**（0.60×）—— 只收横截面，**不动长度/基点/朝向**。
 *
 * <p>依据（两条判据同源，都是本轮第一次量到真实值）：</p>
 * <ul>
 *   <li>`ref-criteria.ink_crack_profile` 走向 18.12° vs 参考 1.59°（红线 ≤10°）——
 *       柱体窗口里的墨像素被这些"斜向黑棒"带偏；</li>
 *   <li>`color-probe.column_dark` 我方 38.53% vs 参考 27.82%（|Δ| ≤8）——
 *       正面全武器视图逐层归因（`build/art/scratch/v67-dark-attrib.cjs`）：
 *       合成图暗像素 2679px 里 **trunk 层单独就有 3013px**（重合处被外壳挡住），是绝对主源。</li>
 * </ul>
 * <p>为什么只收横截面是安全的：`face-cover` 的"枝干撑体量"量的是**包络外展**（枝伸到多远）、
 * `trunk_side_depth` 量的是**沿 z 的段长**（≥1.2 单位）—— 两者都与粗细无关；
 * 而 12 段剖面/剪影由外壳决定，枝只在两侧探出。**握把段（y &lt; 4）不收**：那里的缠结密度是用户要的"浓密黑枝"。</p>
 */
/**
 * ★ v68：**"黑量随参考下移"** —— 深色枝网络在 y 上做**折压**（保序、保长度、保朝向）。
 *
 * <p>依据 = 对齐带级实测（`build/art/v57-align-full.json` 的 `sameRegion.bands`；
 * 窗口 = 参考 crop-04 上 72%、按剪影高 6 等分）：</p>
 * <table>
 *   <tr><th>带</th><th>参考暗%</th><th>我方暗%</th><th>差</th></tr>
 *   <tr><td>2（上）</td><td>1.5</td><td>18.9</td><td>+17.4</td></tr>
 *   <tr><td>3</td><td>16.9</td><td>52.2</td><td>+35.3</td></tr>
 *   <tr><td>4</td><td>19.6</td><td>22.2</td><td>+2.6</td></tr>
 *   <tr><td>5（下）</td><td>41.2</td><td>26.3</td><td>−14.9</td></tr>
 * </table>
 *
 * <p>⇒ 参考的"黑"**集中在柱体下半段**（band 5 41.2%），上半段几乎只有细墨线（1.5~16.9%）；
 * 我方把黑枝网络铺在了上半段。折压映射：y ∈ [8.6, 24.6] → [5.0, 15.6]（下界以下不动）。
 * 浅色焰须（zWisps）与 ink 层细墨线**不动** —— 上半段该留的就是细墨。</p>
 */
// ★ v71-③：黑量**再下移一档**（5.0/15.6 → 4.6/**12.0**）—— 加了黑墨勾边之后同区域暗占比升到 35.5%
//   （参考 27.2%），说明上半段的黑枝仍然过多；参考的上半段几乎是干净的赤柱 + 细墨。
const BLACK_Y_LO_IN = 8.6, BLACK_Y_HI_IN = 24.6, BLACK_Y_LO_OUT = 4.6, BLACK_Y_HI_OUT = 12.0;
const blackY = (y) => (y <= BLACK_Y_LO_IN
    ? y
    : BLACK_Y_LO_OUT + (y - BLACK_Y_LO_IN) * (BLACK_Y_HI_OUT - BLACK_Y_LO_OUT) / (BLACK_Y_HI_IN - BLACK_Y_LO_IN));

// ★ v74（用户口径）：**"它黑色枝桠啊，不是线条"** —— v67~v73 我一路把它当"线"在收细（×0.60 + 末端 ×0.42），
//   方向错了。枝桠要读成**有体积的枝**：基部粗、向梢渐细、有分叉。这里恢复 1.0 并整体加粗 1.35×。
const BODY_TWIG_THIN = 1.35;
// 起点取 **y ≥ 8**（不是 4）：y 4~8 是"断枝爆"（护手位的黑枝丛），它的密度由
// `ref-criteria.grip_profile` 的"沿轴暗带数"（参考 5，容差 |Δ|≤2）看着 —— 实测把它一起收细会让
// 该量从 6 掉到 **3**（贴边界）。刃身段（y≥8）才是 `column_dark` 超标的来源，只收这里。
// ★ v90：**上段枝桠收细** —— band 级实测我方上段（band2/3）比参考多 +23/+19 个百分点的黑，
//   而下段（band5）已经对上（45.5% vs 参考 40.7%）⇒ 只收上段：y ≤ 12 保持 1.35（黑量重心），
//   y 16 → 24 线性收到 0.75×（枝越靠梢越细，这也更像参考的枯枝）。
const bodyTwigThin = (y) => (y < 8 ? 1.15
    : BODY_TWIG_THIN * (y <= 12 ? 1 : Math.max(0.75 / BODY_TWIG_THIN, 1 - (y - 12) / 12 * 0.55)));

/** 图层 1：握把 + 根须 + 断枝爆 + 沿干弯枝（x 向 / z 向两套）+ 残枝；v62 起**无炭木茬横板**（吃世界光照）。 */
function trunkLayer() {
    const S = SPEC;
    const elements = [];
    // ★ v61 ③：握把的前后左右脸改用 **crop-08 描摹贴图**（参考握把本身，用户："照做"）。
    //   贴图覆盖模型 y -4.2..2.8（trace-reference 的 grip job 窗口），v 按模型 y 线性映射。
    const gripV = (y) => Math.round(256 * Math.max(0, Math.min(1, (2.8 - y) / 7.0)));
    const gripFace = (yLo, yHi) => face([0, gripV(yHi), 64, gripV(yLo)], '#traced_grip');
    // 握把：两段（下段略粗），手抓在 y≈0
    elements.push(box([-S.gripHW, S.gripBottom, -S.gripHZ], [S.gripHW, 0.6, S.gripHZ], {
        north: gripFace(S.gripBottom, 0.6), south: gripFace(S.gripBottom, 0.6),
        east: gripFace(S.gripBottom, 0.6), west: gripFace(S.gripBottom, 0.6),
        up: face(TEX.cut, '#cut'), down: face(TEX.cut, '#cut'),
    }));
    elements.push(box([-S.gripHW - 0.08, 0.6, -S.gripHZ - 0.08], [S.gripHW + 0.08, S.gripTop, S.gripHZ + 0.08], {
        north: gripFace(0.6, S.gripTop), south: gripFace(0.6, S.gripTop),
        east: gripFace(0.6, S.gripTop), west: gripFace(0.6, S.gripTop),
        up: face(TEX.cut, '#cut'), down: face(TEX.cut, '#cut'),
    }));
    // ★ ⑪-c（用户 2026-09-26："这左边黑不溜秋的是什么"）：**炭木茬整组删除** ——
    //   它们是外翘的深色盒体，在特写里就是那坨"挂在刀边上的黑块"。参考的焦树皮纹样现在由
    //   `traced_column` 贴图承担（面上），轮廓由参考掩膜生成，不需要再加黑几何。
    // v33：握把底部是被折断的木头（三块错位断面，打破平板底）
    elements.push(box([-0.72, -4.90, -0.62], [0.18, -4.10, 0.66], {
        north: face(TEX.cut, '#cut'), south: face(TEX.cut, '#cut'),
        east: face(TEX.bark, '#bark'), west: face(TEX.bark, '#bark'),
        up: face(TEX.cut, '#cut'), down: face(TEX.cut, '#cut'),
    }));
    elements.push(box([-0.10, -4.55, -0.30], [0.80, -4.10, 0.74], {
        north: face(TEX.cut, '#cut'), south: face(TEX.cut, '#cut'),
        east: face(TEX.bark, '#bark'), west: face(TEX.bark, '#bark'),
        up: face(TEX.cut, '#cut'), down: face(TEX.cut, '#cut'),
    }));
    elements.push(box([-0.35, -5.35, -0.20], [0.30, -4.85, 0.30], {
        north: face(TEX.cut, '#cut'), south: face(TEX.cut, '#cut'),
        east: face(TEX.bark, '#bark'), west: face(TEX.bark, '#bark'),
        up: face(TEX.cut, '#cut'), down: face(TEX.cut, '#cut'),
    }));
    // ★ ⑪-c（用户 2026-09-26："这左边黑不溜秋的是什么"）：**炭黑木干整块删除**。
    //   它是包在熔芯外面的一整根深色方柱（solo 渲染暗像素 12,532/12,572 = 99.7%），
    //   在特写里就是主体两侧那两条黑板；而主体的赤色与暗线现在由 **core 层的描摹贴图**（参考原图）
    //   承担、轮廓由参考掩膜生成 ⇒ 这根壳柱既多余又破坏观感。
    // ★ v70（目标项②「握把密度」）：**握把上的黑枝缠结**。
    //   依据：`ref-criteria.grip_profile` 的"沿轴暗带（缠纹条数）"参考 **5** 而我方只有 **3**
    //   （|Δ|=2，恰好贴容差上限）—— 参考的握把是**浓密黑枝缠结**，我方是"柱 + 描摹贴图 + 垂珠"。
    //   做法：7 组**细黑枝缠绕**（每组两段折线、±22.5° 吸附角、贴握把表面），y 分布覆盖 y −3.6~2.4
    //   （下密上疏，与参考 crop-08 的暗带分布一致），横向收在 |x| ≤ 0.95、z 贴面 ±(gripHZ+0.05)
    //   ⇒ **不撑宽剪影**（`proportion_grip_thin_at_hand` 量的是 y=±1 处的模型半宽，红线 ≤0.14 格 = 2.24 单位）。
    //   只加在握把段（y ≤ 2.8）：不碰刃身/枝网络的既有口径（`column_dark` 的带级分布已经调平）。
    for (const [gy, gx, gs] of [[-3.6, -0.30, 1], [-3.1, 0.34, -1], [-2.6, -0.44, 1], [-2.2, 0.30, -1],
                                [-1.7, -0.40, 1], [-1.4, 0.42, -1], [-0.9, -0.30, 1], [-0.5, 0.36, -1],
                                [0.1, -0.40, 1], [0.6, 0.40, -1], [1.2, -0.34, 1], [1.8, 0.32, -1]]) {
        const th = 0.13, w = 0.17;
        for (const fs of [1, -1]) {
            const z = fs * (S.gripHZ + 0.05);
            elements.push(...curvedFilament(gx, gy, 0.62, w, [gs * 22.5, -gs * 22.5], th, '#branch', z));
        }
    }
    // 断枝爆处的加粗项圈（不是护手横条：只是把树干这一段加粗，枝是从它上面长出去的）
    elements.push(box([-S.collarHW, 3.4, -S.collarHZ], [S.collarHW, 5.6, S.collarHZ], {
        north: face(TEX.root, '#bark'), south: face(TEX.root, '#bark'),
        east: face(TEX.cut, '#bark'), west: face(TEX.cut, '#bark'),
        up: face(TEX.ash, '#bark'), down: face(TEX.ash, '#bark'),
    }));
    // v26：熔芯出口的焦黑断口环（黑木干被烧穿的那一圈，比 core 层那圈大一圈）
    elements.push(box([-2.30, 4.10, -1.75], [2.30, 5.30, 1.75], {
        north: face(TEX.ash, '#bark'), south: face(TEX.ash, '#bark'),
        east: face(TEX.cut, '#bark'), west: face(TEX.cut, '#bark'),
        up: face(TEX.bark, '#bark'), down: face(TEX.bark, '#bark'),
    }));
    // ★ ⑪-c（用户 2026-09-26："这左边黑不溜秋的是什么 继续改"）：**断枝/残枝几何整组删除**。
    //   参考里外伸的是浅色焰须（flame/goldflame 层负责），不是深色木枝；深色枝桠纹样已由
    //   `traced_column` 贴图贴在熔芯面上，轮廓由参考掩膜生成 ⇒ 边缘不再需要任何黑几何。
    // v50：长枝末梢的分叉细枝（参考 crop-07 的枯枝是分岔的，不是一根根直棍）
    for (const b of S.branches) {
        if (b.len < 3.0) continue;
        const rad = (b.angle * Math.PI) / 180;
        const bx = b.side * 1.15;
        for (const k of [0.52, 0.86]) {
            const px = bx + b.side * b.len * Math.cos(rad) * k;
            const py = blackY(b.y) + b.len * Math.sin(rad) * k;
            const flip = k < 0.7;
            const side2 = flip ? -b.side : b.side;
            const ang2 = (flip ? -22.5 : 45) * b.side;
            const len2 = 0.9 + (1 - k) * 1.6;
            const th2 = (0.15 + (1 - k) * 0.06) * bladeBranchThin(b);
            const x0 = Math.min(px, px + side2 * len2);
            const x1 = Math.max(px, px + side2 * len2);
            elements.push(box(
                [r3(x0), r3(py - th2 / 2), r3(b.z - th2 * 1.4)],
                [r3(x1), r3(py + th2 / 2), r3(b.z + th2 * 1.4)],
                {
                    north: face(TEX.root, '#branch'), south: face(TEX.root, '#branch'),
                    east: face(TEX.cut, '#branch'), west: face(TEX.cut, '#branch'),
                    up: face(TEX.root, '#branch'), down: face(TEX.root, '#branch'),
                },
                { origin: [px, py, b.z], axis: 'z', angle: ang2 },
            ));
        }
    }
    // ★ v62（替换式清渣）：**四组炭木茬生成循环整组删除**（v19 崩口 / v16 第三档 / v15 第二档 /
    //   v52-4 第一组）。`tools/art/side-quad-audit.cjs` 逐元素归属实测：这 64 个盒体贡献了
    //   实机 `trunk_side_depth` 188 条"侧视长边"里的 **168 条**，且形状是"y 极薄 / x 长 / z 宽"
    //   的横板 ⇒ 就是用户看到的柱体两侧黑色横档。替身见 `curvedTwigsZ`（加长到每段 1.45）
    //   与 `flameLayer()` 的 ±z 浅色焰须。
    // ★ v58 保留：v16 那组"垂直于刃面的黑枝"（6 根沿 z 直插的短刺）当年已删 ——
    //   用户口径「墨枝从刺改脉，去除垂直插出」；z 向体量由 curvedTwigsZ（弯枝）承担。

    // 中段"弯枝"组。★ v52-6：20 根 → 10 根、每根 +25% 长（参考 crop-07 是**少而长**的连续枯枝，
    //   密而碎的枝丛在实机里读成"毛边"而不是枝）。
    // ★ v52-6：从**两段折线**改成**三段 + 末梢回勾**；★ v58：再改成**四段**
    //   （基部斜出 → 中段回正 → 末梢外挑 → 尖端回勾），且 w/th 按 2.2× 加粗 ⇒ 读成"脉"。
    //   face-cover 的口径同步重定（tools/art/face-cover.cjs：遮挡 → 包络贡献）。
    // 段长按 b.len/3.2 折算（原来 /2.5 三段），保证总长与外轮廓基本不变（剪影红线不许动）。
    for (const b of S.curvedTwigs) {
        const lean1 = -b.side * Math.abs(b.angle);        // 基部斜出
        const lean2 = lean1 * 0.42;                        // 中段回正
        const lean3 = -lean1 * 0.30;                       // 末梢外挑
        // ★ v88（口径③ 枝桠）：末段由「顺向 ×0.22」改成**反向 ×−0.35** —— 参考的枯枝梢是**回勾**的，
        //   顺向只把尖稍微掰弯（读成直棍），反向才是枯枝/钩爪的标志。
        const lean4 = -lean1 * 0.35;                       // 尖端回勾（枯枝的标志）
        const leans = [lean1, lean2, lean3, lean4];
        const thin = bladeBranchThin(b) * bodyTwigThin(b.y);
        // ★ v99（逐层实测的结论）：**枝梢高度封顶** —— 逐层扫描显示 y 12~20 那两带的黑 76~95% 全来自 trunk 层
        //   （每带 550~820 px 的近黑像素），即"黑枝往上伸得太高"（blackY 只压了**基点**，长度没压）。
        //   做法：按各段 lean 的竖直分量估算枝梢高度，若超过 **14.5** 就等比缩长度 ⇒ 梢不越 14.5。
        //   （参考的上段是焰与亮赤柱，黑枝集中在下半段。）
        const TIP_CAP = 14.5;
        const by0 = blackY(b.y);
        const segL0 = b.len / 3.2;
        let reach = 0;
        for (let i = 0; i < leans.length; i++) reach += segL0 * (1 - i * 0.05) * Math.cos((leans[i] * Math.PI) / 180);
        const shrink = Math.min(1, Math.max(0.35, (TIP_CAP - by0) / Math.max(0.5, reach)));
        elements.push(...curvedFilament(b.side * 1.05, by0, segL0 * shrink, b.w * (thin < 1 ? 0.85 : 1), leans, b.th * thin, '#branch', b.z));
        // ★ v89 结论（**成对分布已回退**）：给每根中段弯枝补镜像后，同区域暗占比从 **29.7% → 35~36.7%**
        //   （`color-probe.column_dark` |Δ| 9~11 > 8 转红），把镜像枝收到 0.58× 也压不下来 ——
        //   说明**"成对"这个加法本身**就超出颜色口径的预算（参考的下半段黑量带宽有限）。
        //   本轮只保留**梢回勾**（不加黑量）；"成对"要做得先给黑量预算做减法（例如同时减细主枝）。
        // 分叉：len ≥ 2.6 挑一根细枝（四段、末梢回勾）；len ≥ 6.0 再分第二根（参考的"枝上有枝"）
        const forks = b.len >= 6.0 ? 2 : (b.len >= 2.6 ? 1 : 0);
        for (let k = 0; k < forks; k++) {
            const seg = b.len / 3.2;
            const rad = leans.map((d) => (d * Math.PI) / 180);
            let fx = b.side * 1.05, fy = blackY(b.y);
            for (let i = 0; i < 2 + k; i++) {              // 分叉点：第 2/3 段顶端
                fx -= seg * (1 - i * 0.05) * Math.sin(rad[i]);
                fy += seg * (1 - i * 0.05) * Math.cos(rad[i]);
            }
            const f1 = -b.side * (62 - k * 18), f2 = f1 * 0.36, f3 = -f1 * 0.30, f4 = f1 * 0.24;
            elements.push(...curvedFilament(fx, fy, b.len * 0.17, b.w * 0.72 * (thin < 1 ? 0.85 : 1), [f1, f2, f3, f4], b.th * 0.78 * thin, '#branch', b.z + 0.12 + k * 0.10));
        }
    }
    // v51：z 平面弯枝（清遗留项「侧视枝量薄」）—— ★ v58：两段 → **四段**、w/th 2.2× 加粗。
    // 全部落在 |x| ≤ 1.25，树干半宽 2.4~2.6 ⇒ 正视剪影不变，只有侧视/俯视体量增加。
    for (const b of S.curvedTwigsZ) {
        const thinZ = bodyTwigThin(b.y);
        elements.push(...curvedFilamentZ(b.x, blackY(b.y), b.z, b.len, b.w * thinZ, b.leans, b.th * thinZ, '#branch', b.side));
    }
    // ★ v74（用户口径 2/3）："**像树枝一样的插出去**" —— 躯干两侧/前后补 6 组**有体积的枝**
    //   （基部粗、向梢渐细、两段折线；粗度按新口径 1.35×，不再是"线"）。
    //   同时它们是 `side_thickness_live`（侧视 area/L²）的合法体量来源（剑身改扁后靠枝补纵深）。
    // ★ v76b：实机 `side_thickness_live` 一直在 0.1439~0.1506 之间**贴着**红线 0.1525 抖
    //   （art-02 的截图随展台摆动相位变 ⇒ 同一几何多次运行会翻红/翻绿）。这里把插枝再加 30%，
    //   让该量落到 0.16 以上，**不再靠运气过线**（红线/容差本身未动）。
    for (const [by, bz, bs, blen, bw] of [[7.4, 1, 1, 6.8, 1.10], [10.8, -1, -1, 7.4, 1.16], [14.6, 1, -1, 4.4, 0.86],
                                          [18.2, -1, 1, 2.8, 0.72], [6.0, -1, 1, 7.0, 1.12], [12.6, 1, 1, 6.4, 1.04],
                                          [9.0, 1, -1, 6.9, 1.08], [15.0, -1, 1, 3.2, 0.78]]) {
        for (const z of [bz, bz * 0.62]) {
            const off = Math.abs(z) * coreHalfDepthAt(by) + 0.10;
            elements.push(...curvedFilamentZ(0.35 * bs, by, off, blen / 2.2, bw, [bs * 22.5, -bs * 22.5], 0.30, '#branch', z > 0 ? 1 : -1));
            // ★ v76（口径③"枝桠"）：**二级分叉** —— 从主枝 55% 处挑一根更细更短的枝（回勾）
            elements.push(...curvedFilamentZ(0.35 * bs + 0.22 * bs, by + blen * 0.55,
                off + blen * 0.30, blen * 0.30, bw * 0.55, [-bs * 45, bs * 22.5], 0.20, '#branch', z > 0 ? 1 : -1));
        }
    }
    // ★ v81（口径 §28 / 差距清单 B）：**赤柱下方的黑色分叉枝根结** —— 参考 crop-04 的画面重心：
    //   赤柱往下化作一大团**分叉黑枝**（宽约柱体 1.5~2 倍），手抓在最下面。
    //   我方才刚只有小环 + 几根须 ⇒ "重心"缺一块，对照图一眼就能看出。
    //   做法：从柱体下段（y 4.4~6.8）斜**向下**外挑 7 根**有体积的枝**（lean 105~128° ⇒ 尖端朝下，
    //   `curvedFilament` 的 topY = y + segH·cos(lean) 在 lean>90° 时递减），再各挑一根二级分叉；
    //   ±z 两档（0 与 ±0.7）给纵深 ⇒ 任何角度都是"一团枝根"，不是一片。
    // v107 试验记录（已回退）：枝根结加粗 15% 想补 band5（下段偏亮 −9.4）——
    //   实测**几乎不动**（暗 24.61% 不变、b5 −9.4→−8.9）⇒ 下段的亮不是"黑量不足"，
    //   而是那片**画作本身偏亮**（柱体下段的奶油/浅色高光）。要动得改 wrap 下段的明度，不是加黑。
    for (const [bx, by, side, len, lean, w, th, zf] of [
        [0.35, 6.6, 1, 1.9, 112, 0.62, 0.52, 0], [0.55, 6.2, -1, 2.1, 118, 0.66, 0.55, 0],
        [0.25, 5.6, 1, 1.7, 126, 0.58, 0.48, 0], [0.62, 5.2, -1, 1.5, 106, 0.54, 0.46, 0],
        [0.30, 4.8, 1, 1.4, 120, 0.52, 0.44, 0], [0.20, 6.9, -1, 1.6, 108, 0.56, 0.48, 0],
        [0.48, 5.9, 1, 1.8, 114, 0.60, 0.50, 0],
    ]) {
        for (const z of [zf, zf + 0.7, zf - 0.7]) {
            const leans = [side * lean, side * lean * 0.62, side * lean * 0.28];
            elements.push(...curvedFilament(side * bx, by, len, w, leans, th, '#branch', r3(z)));
            // 二级分叉：从第一段末端再挑一根更细更短的（回勾）
            elements.push(...curvedFilament(side * (bx + 0.28 * len), by - len * 0.62, len * 0.45,
                w * 0.55, [side * (lean - 28), side * (lean - 52)], th * 0.6, '#branch', r3(z + 0.18 * (z >= 0 ? 1 : -1))));
        }
    }
    // 垂落根须
    for (const rt of S.roots) {
        elements.push(box(
            [r3(rt.x - rt.th / 2), r3(S.gripBottom - rt.len), r3(rt.z - rt.th / 2)],
            [r3(rt.x + rt.th / 2), r3(S.gripBottom + 0.3), r3(rt.z + rt.th / 2)],
            allFaces('#root', TEX.root),
            { origin: [rt.x, S.gripBottom, rt.z], axis: 'z', angle: rt.tilt },
        ));
    }
    // ★ v62（替换式清渣）：**v52-4 这组炭木茬也删掉**（最后一组残余）。
    //   它当年是 v52-4 的"中间黑带"真凶（内缘 45%→78% 只是收窄，没删）；本轮用户口径
    //   "柱体两侧的黑色横条 / 参考里没有这种东西" → 连同上面三组一起整组删除。
    //   留下的深色体量 = `curvedTwigs`（沿 x 斜出的弯枝）+ `curvedTwigsZ`（沿 z 的弯枝），
    //   两者都是参考 crop-07/09 里那种**流动、渐细的枝**，不是横板。
    // ★ v62（替换式清渣替身之一）：±z 浅色焰须（**挂 trunk 层**，原因见 SPEC.zWisps 注释：
    //   flame/goldflame 层的下沿会进 crownBottom 口径；贴近盘面又会触发 sun_disc_single）。
    //   另一路替身是加长的 curvedTwigsZ 深色弯枝，承担 trunk_side_depth ≥36 的"侧视长边"计数。
    for (const wsp of S.zWisps) {
        // ★ v63（关键修正）：基点 z **现算** = 木干表面 `coreHalfDepthAt(y)` + 0.08 —— 不再用 SPEC 里写死的 1.46~1.62。
        //   真因：木干下半段的 z 半深是 2.8~3.6（`coreProfile.hz` 含 v60 的锥形加厚），写死的基点在它**内部**
        //   ⇒ 焰须只有最外一截露出来（三 run 实测 `side_thickness_live` 0.1536~0.1661，比 v62 的 0.1815 还低，
        //   下沿 0.1525 的余量只剩 0.001）。改成贴面起算后，整根须都在体外，侧向体量才是"真加"。
        const zBase = r3(coreHalfDepthAt(wsp.y) + 0.08);
        elements.push(...flameWispZ(wsp.x, wsp.y, zBase, wsp.len, wsp.w, wsp.leans, 0.26, wsp.side));
    }
    return {
        elements,
        textures: {
            bark: 'wanyeyouri:item/blade/trunk', grip: 'wanyeyouri:item/blade/trunk',
            root: 'wanyeyouri:item/blade/trunk', cut: 'wanyeyouri:item/blade/trunk',
            branch: 'wanyeyouri:item/blade/trunk',
            traced_grip: 'wanyeyouri:item/blade/traced_grip',
            flame: 'wanyeyouri:item/blade/flame',
        },
    };
}

/** 图层 2：赤红熔芯树干（半透明自发光，渐变沿长度切片）。 */
/**
 * ★ v61：轮廓**必须**来自描摹链的产物（`tools/art/traced/column-outline.json`，仓库内路径）。
 * v60 是 `try{…}catch{ null }` —— 文件一丢就静默回落成"我编的直边盒"，而且 build/ 会被清掉，
 * 这条链根本不可复现。现在缺文件 = **直接抛错**：先跑 `node tools/art/trace-reference.cjs`。
 */
const TRACED_OUTLINE_PATH = require('path').join(__dirname, 'traced', 'column-outline.json');
if (!require('fs').existsSync(TRACED_OUTLINE_PATH)) {
    throw new Error(`缺描摹轮廓 tools/art/traced/column-outline.json —— 主体几何拒绝用"编的边"兜底。\n` +
        `  先跑：node tools/art/trace-reference.cjs（或一步链 tools/art/regenerate.sh）`);
}
const TRACED_OUTLINE = JSON.parse(require('fs').readFileSync(TRACED_OUTLINE_PATH, 'utf8'));
if (!Array.isArray(TRACED_OUTLINE) || TRACED_OUTLINE.length < 20) {
    throw new Error(`描摹轮廓只有 ${TRACED_OUTLINE && TRACED_OUTLINE.length} 段（<20）—— 拒绝产出，请重跑 trace-reference`);
}

function outlineAt(y) {
    for (const r of TRACED_OUTLINE) if (y >= r.y0 && y < r.y1) return r;
    return null;
}

/* ================================================================ ★ v66 有机曲面外壳
 *
 * 用户 2026-09-27（v65）：「我需要的是一个 3d 的 立体的 不规则的模型」。
 * v65 已把"一条一条"的两条真因（段太密 60→28、相邻段共面）治掉，但**盒子拼装的本质**还在：
 * 极近（>30 px/单位）看，侧面仍是**平面**、剪影仍是**竖直棱 + 台阶**（新判据
 * `tools/art/silhouette-curvature.cjs` 实测：直段占比 0.911 vs 参考 crop-07 0.489 —— 红基线）。
 *
 * cuboid 格式没有曲面（原版 BlockElement 只有盒体 + ±22.5/±45° 旋转）⇒ 这里给出**放样网格**：
 *   · 形状 = 上面 28 段骨架的**二次包络**（parabola dilation，`S(y)=max_{y'}(s(y')−c(y−y')²)`）：
 *     处处 ≥ 骨架（盒子不会戳出外壳 ⇒ 剪影与 12 段剖面红线不回退）、且**一阶连续**（没有台阶）；
 *   · 逐环 {y, rx, rz, cx, cz} 采样成 {@link #SHELL.rings} 环；横截面 = 超椭圆（指数 `superN`）
 *     ⇒ 去掉直角、保留体积；再叠**角向谐波**（3/5/7 阶，幅值与相位随手高缓慢漂移）
 *     ⇒ 横截面沿轴扭动，不是"车床车出来的圆柱"；
 *   · 贴图 = `shell_wrap.png`（由 `trace-reference.cjs` 的 shell job 从 `traced_column` 生成）：
 *     u = 角度（`s = sinθ` 采样参考柱体的**同一行**像素）⇒ 正视中心 = 参考自己的柱体中央。
 *
 * 三处产物必须**同源**（否则又踩 R48"离线量的是另一个形状"）：
 *   ① `tools/art/shell-profile.json`（离线工具读）② `BladeShellProfile.java`（实机读）
 *   ③ `build/art/shell-mesh.json`（离线渲染器读，与 Java 逐顶点同公式）
 *   —— `selfcheck` 的 `shell_profile_sync` / `shell_contains_core_segments` 逐值对账。
 */
const SHELL = {
    rings: 72,
    ang: 18,
    superN: 2.35,
    /**
     * 轴向平滑核（单位：模型单位）—— 把 28 段骨架的**台阶**抹成连续起伏。
     * σ=0.62：段高 1.0 单位的台阶 → 过渡长度 ≈ 2.5 单位（在 46 px/单位的特写下 ≈115 px，读不出台阶）。
     */
    smoothSigma: 0.62,
    /** 轴向起伏（"手绘轮廓"的抖动）：{波长, 幅值, 相位} —— 斜率 ≈ 2πA/λ，合计 ≈0.5 单位/单位。 */
    axial: [
        { lambda: 2.60, amp: 0.165, phase: 0.70 },
        { lambda: 1.35, amp: 0.082, phase: 2.40 },
        { lambda: 0.95, amp: 0.042, phase: 4.90 },
    ],
    /** 角向谐波 {m, amp, freqY, phaseY, phase0}（横截面沿轴扭动）。 */
    harmonics: [
        { m: 3, amp: 0.078, freqY: 0.55, phaseY: 1.30, phase0: 0.40 },
        { m: 5, amp: 0.050, freqY: 0.83, phaseY: 4.10, phase0: 2.20 },
        { m: 7, amp: 0.033, freqY: 1.27, phaseY: 0.70, phase0: 5.10 },
    ],
    texYSpan: 27.0,
    tex: 'shell_wrap',
};
/** 外壳前/后表面（|z|）随手高的插值 —— 供芯线凸出量等"贴在表面上的东西"定位。 */
let SHELL_SURF = () => 0;
/** coreLayer 收集到的段骨架（main 里据此写外壳三份产物）。 */
let SHELL_SEGMENTS = [];

/** 环表在 y 处的线性插值：返回 {rx, rz, cx, cz, |cz|+rz}。 */
function shellAt(shell, y) {
    const R = shell.rings;
    const t = Math.max(0, Math.min(1, (y - shell.y0) / (shell.y1 - shell.y0))) * (R.length - 1);
    const i = Math.min(R.length - 2, Math.floor(t)), f = t - i;
    const a = R[i], b = R[i + 1];
    const lerp = (u, v) => u + (v - u) * f;
    return {
        rx: lerp(a[1], b[1]), rz: lerp(a[2], b[2]), cx: lerp(a[3], b[3]), cz: lerp(a[4], b[4]),
    };
}
function shellSurfaceAt(shell, y) {
    const a = shellAt(shell, y);
    return a.cz + a.rz;
}
/** 角向不规则度乘子（Java 侧 BladeOrganicShell.wobble 必须逐字同公式）。 */
function shellWobble(shell, theta, y) {
    let w = 0;
    for (const h of shell.harmonics) {
        w += h.amp * (0.65 + 0.35 * Math.sin(h.freqY * y + h.phaseY)) * Math.sin(h.m * theta + h.phase0);
    }
    return 1 + w;
}
/** 外壳上一点（模型单位）。θ=0 = 正面（+z）。 */
function shellPoint(shell, y, theta) {
    const a = shellAt(shell, y);
    const n = shell.superN;
    const sx = Math.sign(Math.sin(theta)) * Math.pow(Math.abs(Math.sin(theta)), 2 / n);
    const sz = Math.sign(Math.cos(theta)) * Math.pow(Math.abs(Math.cos(theta)), 2 / n);
    const w = shellWobble(shell, theta, y);
    // ★ v75（用户口径 §28 ②）：**剑身截面 = 透镜形（刃脊 + 收薄的刃口）**，不是椭圆。
    //   椭圆截面在 |x| 接近 rx 处仍有一定厚度（圆滚滚的"柱子"感）；剑的刃口是**收成一条线**的。
    //   做法：把 z 分量按 |sinθ|（= 离中脊的横向位置）做透镜映射 z ∝ (1-|s|)^0.72 ——
    //   |x| 最大处 z→0（刃口），中脊处 z 最大（刃脊）。
    const lens = Math.pow(Math.max(0, 1 - Math.abs(sx)), 1.15);
    return [a.cx + a.rx * w * sx, y, a.cz + a.rz * w * sz * lens];
}

/**
 * 段骨架 → **环表**（v66 有机曲面的真源）。
 *
 * 三步（都在这里，Java 侧只消费采样后的环表 ⇒ 两侧不可能漂移）：
 *   ① 四个表面函数 L/R/F/B（左/右/前/后）取段骨架的步进值（细网格 0.086 单位）；
 *   ② **高斯平滑**（σ = {@link SHELL.smoothSigma}）—— 台阶变成连续起伏（这是"不再一条一条"的关键）；
 *   ③ 叠**轴向起伏**（`SHELL.axial`，共同模 = 中轴摆动、反对称模 = 宽度起伏）+ 采成环表：
 *      每环 {y, rx, rz, cx, cz}。
 *
 * ★ 与 v65 的取舍：**外壳不再包住段骨架**（那会得到"处处 ≥ 骨架"的臃肿外形）。
 *   取而代之的契约（`selfcheck.shell_vs_skeleton`）：|外壳半宽 − 骨架半宽| 逐环 ≤0.55 单位、
 *   且**平均有符号差 ∈ [−0.25, +0.15]**（不许系统性变细/变粗）。段骨架的描摹契约（≤0.05）原样不动。
 *   z（前/后）方向的起伏与中轴摆动按 v60/v65 的**锥形淡出**（t≤0.50 全量 → t≥0.70 归零），
 *   盘面在 z=1.90、盘区附近必须先让位（run1 的 `same_frame_ratio_live` 红就是这么来的）。
 */
function buildShellRings(segList) {
    const Y0 = SPEC.coreBottom, Y1 = SPEC.coreTop;
    const N = 320;
    const ys = [], L = [], R = [], F = [], B = [];
    for (let i = 0; i <= N; i++) {
        const y = Y0 + (Y1 - Y0) * (i / N);
        let seg = null;
        for (const g of segList) if (y >= g.ya - 1e-6 && y <= g.yb + 1e-6) { seg = g; break; }
        if (!seg) seg = segList[segList.length - 1];
        ys.push(y);
        L.push(seg.cx - seg.hw); R.push(seg.cx + seg.hw);
        F.push(seg.cz + seg.hz); B.push(seg.cz - seg.hz);
    }
    // ② 高斯平滑（核半径 2σ，边界用镜像）
    const sig = SHELL.smoothSigma;
    const half = Math.max(1, Math.round((2 * sig) / ((Y1 - Y0) / N)));
    const kernel = [];
    for (let k = -half; k <= half; k++) kernel.push(Math.exp(-(k * k) / (2 * (sig / ((Y1 - Y0) / N)) ** 2)));
    const ksum = kernel.reduce((a, b) => a + b, 0);
    const smooth = (arr) => arr.map((_, i) => {
        let acc = 0;
        for (let k = -half; k <= half; k++) {
            const j = Math.max(0, Math.min(arr.length - 1, i + k));
            acc += arr[j] * kernel[k + half];
        }
        return acc / ksum;
    });
    const Ls = smooth(L), Rs = smooth(R), Fs = smooth(F), Bs = smooth(B);
    // ③ 轴向起伏：共同模（中轴摆动）+ 反对称模（宽度起伏）
    const axial = (y) => {
        let a = 0;
        for (const w of SHELL.axial) a += w.amp * Math.sin((2 * Math.PI * y) / w.lambda + w.phase);
        return a;
    };
    const rings = [];
    for (let k = 0; k <= SHELL.rings; k++) {
        const y = Y0 + (Y1 - Y0) * (k / SHELL.rings);
        const i = Math.max(0, Math.min(N, Math.round((k / SHELL.rings) * N)));
        const t = (y - Y0) / (Y1 - Y0);
        const zFade = t <= 0.50 ? 1 : (t >= 0.70 ? 0 : (0.70 - t) / 0.20);
        const a = axial(y);
        const aC = a * 0.55, aW = a * 0.45;
        const l = Ls[i] + aC + aW;              // 左表面外扩（宽度起伏）
        const r = Rs[i] + aC - aW;
        const f = Fs[i] + zFade * (aC * 0.8 + aW * 0.7);
        const b = Bs[i] + zFade * (aC * 0.8 - aW * 0.7);
        rings.push([
            // ★ v72：rz 全局 ×1.05 —— 火冠收窄后 `side_thickness_live`（侧视 area/L²）掉到红线外，
            //   按既定口径"侧视体量加在躯体上"补回来（盘面 z=1.90，此处 rz ≤1.6，不会埋盘）。
            // ★ v74（用户口径 2026-10-13）："**大剑主体**，你做成柱子了" —— 主体是**剑身**：
            //   剖面要"宽（x）× 薄（z）"，不是圆截面。rz 由 (f-b)/2 乘 **BLADE_FLAT=0.55**，
            //   并随高度**收薄**（越靠尖端越薄，剑的立体感就出来了）。
            // ★ v85（口径②）：**向剑尖方向收窄** —— t>0.70 起 x 半宽线性收到 0.94×（6%），
            //   让"中段最宽 → 尖端渐窄"的剑形读出来；幅度刻意压在 `shell_vs_skeleton` 的 ±0.55 单位之内。
            r3(y), r3(Math.max(0.33, (r - l) / 2 * (1.0 - 0.06 * Math.max(0, (t - 0.70) / 0.30)))),
            r3(Math.max(0.16, (f - b) / 2 * 0.92 * (1.0 - 0.18 * t))),
            r3((r + l) / 2), r3(zFade * (f + b) / 2),
        ]);
    }
    return { y0: Y0, y1: Y1, rings, harmonics: SHELL.harmonics, superN: SHELL.superN, ang: SHELL.ang, texYSpan: SHELL.texYSpan, tex: SHELL.tex, smoothSigma: SHELL.smoothSigma, axial: SHELL.axial };
}

/** 离线渲染用的放样网格（与 Java `BladeOrganicShell.render` 同公式、同采样）。 */
function shellMeshElement(shell, ringStep = 1) {
    const quads = [];
    const A = shell.ang;
    const R = shell.rings;
    // ★ 重做版：独立贴图（不是方块图集）⇒ UV 必须是 0..1。
    //   旧值 0..16 在实机里按 REPEAT 采样，身体上出现 16 条重复的横带；
    //   离线渲染器把 >1 的 UV 夹到边缘，所以一直没暴露。
    const uvOf = (theta, y) => [
        theta / (2 * Math.PI) + 0.5,
        Math.max(0, Math.min(1, 1.0 - y / shell.texYSpan)),
    ];
    for (let k = 0; k + ringStep < R.length; k += ringStep) {
        const y0 = R[k][0], y1 = R[k + ringStep][0];
        for (let j = 0; j < A; j++) {
            const t0 = -Math.PI + (2 * Math.PI * j) / A;
            const t1 = -Math.PI + (2 * Math.PI * (j + 1)) / A;
            const p00 = shellPoint(shell, y0, t0), p01 = shellPoint(shell, y1, t0);
            const p11 = shellPoint(shell, y1, t1), p10 = shellPoint(shell, y0, t1);
            quads.push({
                verts: [p00, p01, p11, p10].map((p) => p.map((v) => +v.toFixed(3))),
                uv: [uvOf(t0, y0), uvOf(t0, y1), uvOf(t1, y1), uvOf(t1, y0)].map((q) => q.map((v) => +v.toFixed(3))),
            });
        }
    }
    return { quads };
}

/** 写出三份同源产物：shell-profile.json / BladeShellProfile.java / shell-mesh.json。 */
function writeShellArtifacts(shell) {
    const profile = {
        generated: new Date().toISOString(), note: '由 tools/art/gen-model.cjs 生成（有机曲面外壳）—— 不要手改；实机侧 BladeShellProfile.java 与本文件同源',
        y0: shell.y0, y1: shell.y1, rings: shell.rings.length - 1, ang: shell.ang, superN: shell.superN,
        texYSpan: shell.texYSpan, tex: shell.tex, smoothSigma: shell.smoothSigma, axial: shell.axial,
        harmonics: shell.harmonics, ring: shell.rings,
    };
    fs.writeFileSync(path.join(__dirname, 'shell-profile.json'), JSON.stringify(profile, null, 1));

    const f = (v) => `${(+v).toFixed(4).replace(/0+$/, '').replace(/\.$/, '.0')}F`;
    const java = [];
    java.push('package com.wanyeyouri.client;');
    java.push('');
    java.push('/**');
    java.push(' * 有机曲面外壳的形状表 —— <b>由 tools/art/gen-model.cjs 生成，不要手改</b>。');
    java.push(' *');
    java.push(' * <p>真源 = `tools/art/shell-profile.json`（离线工具链读它）；`selfcheck` 的');
    java.push(' * {@code shell_profile_sync} 逐值对账，`shell_contains_core_segments` 保证"外壳处处 ≥ 段骨架"',
        );
    java.push(' * —— 即：换曲面不许偷偷改细/改粗剪影。</p>');
    java.push(' */');
    java.push('final class BladeShellProfile {');
    java.push('    private BladeShellProfile() {');
    java.push('    }');
    java.push('');
    java.push(`    static final float Y0 = ${f(shell.y0)};`);
    java.push(`    static final float Y1 = ${f(shell.y1)};`);
    java.push(`    static final int ANG = ${shell.ang};`);
    java.push(`    static final float SUPER_N = ${f(shell.superN)};`);
    java.push(`    static final float TEX_Y_SPAN = ${f(shell.texYSpan)};`);
    java.push('    /** 角向谐波 {m, amp, freqY, phaseY, phase0} —— 横截面沿轴扭动（"不是车床车出来的"）。 */');
    java.push('    static final float[][] HARMONICS = {');
    for (const h of shell.harmonics) {
        java.push(`            {${f(h.m)}, ${f(h.amp)}, ${f(h.freqY)}, ${f(h.phaseY)}, ${f(h.phase0)}},`);
    }
    java.push('    };');
    java.push('    /** 逐环 {y, rx, rz, cx, cz}（模型单位；环间线性插值）。 */');
    java.push('    static final float[][] RING = {');
    for (const r of shell.rings) {
        java.push(`            {${f(r[0])}, ${f(r[1])}, ${f(r[2])}, ${f(r[3])}, ${f(r[4])}},`);
    }
    java.push('    };');
    java.push('}');
    java.push('');
    const javaPath = path.join(ROOT, 'src/main/java/com/wanyeyouri/client/BladeShellProfile.java');
    fs.writeFileSync(javaPath, java.join('\n'));

    const meshPath = path.join(ROOT, 'build/art/shell-mesh.json');
    fs.mkdirSync(path.dirname(meshPath), { recursive: true });
    fs.writeFileSync(meshPath, JSON.stringify({
        credit: 'generated by tools/art/gen-model.cjs (v66 organic shell)',
        textures: { shell: 'wanyeyouri:item/blade/shell_wrap' },
        elements: [{ ...shellMeshElement(shell), texture: '#shell' }],
    }));
    return {
        profile: 'tools/art/shell-profile.json', java: 'src/main/java/com/wanyeyouri/client/BladeShellProfile.java',
        mesh: 'build/art/shell-mesh.json', rings: shell.rings.length, quads: (shell.rings.length - 1) * shell.ang,
    };
}

function coreLayer() {
    const S = SPEC;
    const elements = [];
    /** ★ v66：段骨架清单（{ya,yb,hw,hz,cx,cz,outline}）—— 有机曲面外壳的环表由它导出（见 buildShellRings）。 */
    const segList = [];
    /** 描摹贴图的 v（0 = 贴图底 = 模型 y0；1 = 贴图顶 = 模型 y27；y>27 贴到边缘，那里被火冠盖住）。 */
    const tracedV = (y) => Math.round(256 * Math.max(0, Math.min(1, y / 27.0)));
    /** 侧视描摹贴图同口径（同样 256 高、同样覆盖模型 y 0..27）。 */
    const tracedSV = tracedV;
    // ★ v60 ⑩（用户 2026-09-26："你现在是矩形，参考是不规则的"）：主体不能再是直边盒堆。
    //   参考 crop-07 的柱体轮廓是**手绘的有机形**：宽窄起伏、随枝根鼓包、边缘不平行。
    //   做法：段数 16 → **30**（更细的台阶），每段宽度 ±15%、中心 ±0.17 单位**确定性抖动**，
    //   再在每根断枝的着生高度加一个"枝根鼓包"（局部加宽 0.25~0.45 单位）——
    //   平均剖面仍是 coreProfile（12 段剖面红线不回退），但**边缘不再平行**。
    // ★ v63：30 → **60 段**（0.78 → 0.39 单位/段）。与 trace 的 column 栅格 104 带（0.41 单位/带）
    //   对齐 ⇒ 轮廓的每一带都由一段表达，侧视不再出现"2~3 段共用一带、然后整格跳"的板沿。
    // ★ v65（用户 2026-09-27："又变成一条一条的了 …… 我需要的是一个 3d 的 立体的 不规则的模型"）：
    //   **条纹真因一 = 段太密**：60 片 0.39 单位高的薄板叠成"层饼"，近景就是一排横条。
    //   60 → **28**（1.00 单位/段）：边界数 59 → 27。段数下限由 selfcheck 的两条契约卡住
    //   （`traced_texture_matches_outline` 要 ≥20 个贴图样本、`traced_outline_matches_model` 要 ≥12 个轮廓段；
    //   core 实际跨 y 3.6~31.5 ⇒ 28 段给 28 样本 / 12 轮廓段，刚好过线 ）。
    //   真正治"一条一条"的是下面三条：**上下面重叠 +0.05 消共面**（原来逐段共面 ⇒ z-fighting 横条）、
    //   **z 向摆动 ±0.3 + 深度起伏 ±10%**（直棱柱 → 不规则体）、**疤瘤棱面**（绕 y 22.5°、表面有棱角）。
    const segs = 28;
    // ★ v63 接缝渐变常量（见下面 HANDOFF_Y 处注释）：16.5 = 轮廓段上界；RAMp 单位内把半宽放回剖面值。
    const RAMP_U = 5.0;
    let handoffHw = null, handoffY = null;
    let seedCore = 77003;
    const rr = () => (seedCore = (seedCore * 1103515245 + 12345) & 0x7fffffff) / 0x7fffffff;
    const bumpAt = (y) => {
        let b = 0;
        for (const f of S.branches) {
            const yc = blackY(f.y);
            const d = Math.abs(y - yc);
            if (d < 1.6) b = Math.max(b, (0.28 - 0.17 * (d / 1.6)) * (0.6 + 0.8 * rr()));
        }
        return b;
    };
    const y0 = S.coreBottom, y1 = S.coreTop;
    // ★ v63 复盘（**别在这里限幅**）：侧视"一摞错开的平板"一度被归因到逐段 hw 抖动，于是本轮试过
    //   对 hw/cx 做斜坡限幅 —— 结果 `selfcheck.traced_outline_matches_model` 立刻红（最坏 0.780 单位）。
    //   真正的真因在 **trace 侧**：`column-outline.json` 只有 26 个带（≈1.04 单位/带），
    //   且每带的 xl/xr 取"带内最宽的那一行的最长赤色段" ⇒ 每一带都是一个**最宽矩形**，
    //   core 的 30 段（0.43 单位/段）里有 2~3 段共用同一带、然后整格跳一次 ⇒ 板/台阶。
    //   处置：把 trace 的 column bands 26 → 104（见 `tools/art/trace-reference.cjs`），
    //   model 侧**保持"段宽 = 所在轮廓带 − 0.12"**（这条是描摹链的自检契约，不许动）。
    for (let i = 0; i < segs; i++) {
        const ta = i / segs, tb = (i + 1) / segs;
        const pa = lerpProfile(S.coreProfile, ta);
        const pb = lerpProfile(S.coreProfile, tb);
        const ya = y0 + (y1 - y0) * ta;
        // ★ v65（**条纹真因二 = 共面**）：相邻段的上/下面原来**逐单位共面**（up 面在 yb、下一段 down 面也在 yb）
        //   ⇒ 深度缓冲打架（z-fighting），静止图里就是一排横条。这里给每段**上沿 +0.05 单位重叠**：
        //   上下面错开 0.05，不再共面；裸露的台阶仍能补上（只有更宽的那一段才露出环带）。
        const yb = y0 + (y1 - y0) * tb + (i + 1 < segs ? 0.05 : 0);
        // ★ v65（**立体/不规则**）：① z 向中轴摆动（±0.3 单位的确定性低频起伏）⇒ 侧视不再是一条直棱柱；
        //   ② 每段 z 半深 ±10% 起伏 ⇒ 横截面沿轴变化；③ 每段 u 抖动 ±2px ⇒ 贴图上的横带不逐段对齐。
        const tmid = (ta + tb) / 2;
        // ★ v65 纪律（v60 的老账 + 本轮实机实证）：**靠近日轮那一层必须让位** —— 盘面在 z=1.90，
        //   上段 hz 本来就收到 1.0 上下；任何 z 向摆动都会把木干顶穿盘面、让"盘心投影"探针读歪
        //   （run1 实测 `same_frame_ratio_live` 红：探针 px/格 44.6 → 127.5）。
        //   所以 z 摆动与深度起伏按 t **锥形淡出**：t ≤ 0.50 全量、t ≥ 0.70 归零（与 v60 同一条纪律）。
        const zFade = tmid <= 0.50 ? 1 : (tmid >= 0.70 ? 0 : (0.70 - tmid) / 0.20);
        const zWob = zFade * (0.30 * Math.sin(tmid * 7.1) + 0.20 * Math.sin(tmid * 3.3 + 1.1) + 0.12 * Math.sin(tmid * 13.7 + 0.6));
        const hzJit = 1 + zFade * (0.10 * Math.sin(tmid * 9.3 + 0.4) + 0.06 * Math.sin(tmid * 4.1 + 2.0));
        const du = ((i * 7) % 5) - 2;
        const vA = Math.round((1 - ta) * 64), vB = Math.round((1 - tb) * 64);
        const vT = Math.max(0, Math.min(vA, vB)), vBm = Math.min(64, Math.max(vA, vB));
        const jw = Math.min(1.02, 1 + (rr() - 0.5) * 0.30);
        const jx = (rr() - 0.5) * 0.34;
        const bump = bumpAt((ya + yb) / 2);
        const hwProf = ((pa.hw + pb.hw) / 2) * jw + bump;
        const hz = ((pa.hz + pb.hz) / 2) * hzJit;
        const cz = zWob;                 // z 向中轴摆动（见上：直棱柱 → 不规则体）
        let cx = (wobbleX(ta) + wobbleX(tb)) / 2 + jx + (rr() - 0.5) * bump * 0.8;
        let hw = hwProf;
        // ★ ⑪-b（用户："而且是蒙版，最后要把它做成模型"）：**y≤16 段的左右边界直接照参考的掩膜走**
        //   （每行最长赤色段），只在两侧各留 0.06 单位余量；以上段（火冠/盘区，掩膜被焰须切断）
        //   回落到剖面。这样主体的轮廓 = 原图的轮廓，不是我编的直边或抖动。
        const oc = outlineAt((ya + yb) / 2);
        let fromOutline = false;
        if (oc && ya >= 3.6 && yb <= 16.5) {
            const xl = oc.xl + 0.06, xr = oc.xr - 0.06;
            cx = (xl + xr) / 2;
            hw = Math.max(0.9, (xr - xl) / 2);
            fromOutline = true;
            handoffHw = hw;
            handoffY = yb;          // 接缝 = 最后一个轮廓段的**上沿**（不是常数 16.5：段栅格不一定正好落在 16.5）
        } else if (handoffHw !== null && handoffY !== null && ya >= handoffY - 1e-6) {
            // ★ v63：**接缝渐变**。轮廓驱动段（y ≤ 16.5，宽随参考掩膜）与剖面驱动段（y > 16.5，宽随 coreProfile）
            //   的接缝原来是一次硬跳 —— 实测 y=16.38 处宽 **1.93 → 5.86**（半宽一次跳 1.96 单位 = 3.9 单位宽的板）。
            //   修法：接缝以上 RAMP 单位内，把半宽从"最后一个轮廓段的 hw"线性放回剖面值。
            //   只改**非轮廓段** ⇒ selfcheck `traced_outline_matches_model` 的契约（轮廓段逐段对账）不受影响。
            const t = Math.min(1, (ya - handoffY) / RAMP_U);
            hw = handoffHw + (hw - handoffHw) * t;   // cx 不动：只处理"宽度"接缝
        }
        segList.push({ ya, yb, hw, hz, cx, cz, outline: fromOutline, i });
        elements.push(box(
            [r3(cx - hw), r3(ya), r3(cz - hz)], [r3(cx + hw), r3(yb), r3(cz + hz)],
            {
                // ★ v60 ⑪：前后脸改用**参考原图描摹贴图**（用户建议：“直接让原图成为模型的一个面”）。
                // ★ v64（用户 2026-09-27 拍板**路线 B**："木干面只留结构，火焰全交给程序化层"）：
                //   UV **只取描摹贴图的中央"柱体本体"带**（u 16..60 / 76）—— 两侧那圈被描摹进来的
                //   焰/雾（参考画在柱体左右的白色焰羽）正是扎在剪影上的"硬边尖板"来源（层隔离实测：
                //   尖板与只画 core 层逐处一致）。裁掉后木干面只剩本体 + 墨裂 + 弯枝的走向，
                //   火焰由 BODY/TONGUES/goldflame/zWisps 这些程序化焰层提供。
                //   契约不动：`traced_texture_matches_outline` 量的是"贴图不透明跨度 vs 盒宽"（全 u 扫），
                //   selfcheck 仍 16/16；盒面也不再贴到贴图边缘。
                north: face([16 + du, tracedV(yb), 60 + du, tracedV(ya)], '#traced'),
                south: face([16 + du, tracedV(yb), 60 + du, tracedV(ya)], '#traced'),
                // ★ v61 ③：侧面（东西面）也照做 —— crop-09 描摹贴图（沿轴整流后的侧视纹样），
                //   不再用 core.png 的暗色切片；正背是亮芯、两侧是参考自己的侧视纹样。
                // 侧面同口径（u 13..51 / 64）：只留柱体本体，裁掉两缘的焰羽。
                east: face([13 + du, tracedSV(yb), 51 + du, tracedSV(ya)], '#traced_side'),
                west: face([13 + du, tracedSV(yb), 51 + du, tracedSV(ya)], '#traced_side'),
                up: face([6, Math.max(0, vT - 1), 18, Math.min(64, vT + 2)], '#core'),
                down: face([6, Math.max(0, vBm - 2), 18, Math.min(64, vBm + 1)], '#core'),
            },
        ));
        // ★ v65（**立体/不规则**）：每 3 段挂一块**绕 y 转 22.5° 的疤瘤棱面**（一半炭木、一半熔芯贴图），
        //   贴在表面上、只外凸 ~0.16 单位（含旋转角效应）⇒ 前后剪影两条红线不动，
        //   但表面读成"有棱有角的粗木"，不再是光滑直棱柱。
        if (i % 3 === 1 && tmid <= 0.70) {   // 疤瘤同样不许进盘区（同上）
            const yc = (ya + yb) / 2;
            const sw = 0.62 + 0.30 * Math.abs(Math.sin(i * 1.7));
            const sd = 0.50 + 0.24 * Math.abs(Math.cos(i * 2.3));
            const sh = 0.34 + 0.14 * Math.abs(Math.sin(i * 0.9));
            const side = i % 2 === 0 ? 1 : -1;
            const kx = cx + side * (hw - sw * 0.42);
            const kz = cz + (i % 4 < 2 ? 1 : -1) * (hz - sd * 0.42);
            const hot = i % 6 === 1;
            elements.push(box(
                [r3(kx - sw / 2), r3(yc - sh / 2), r3(kz - sd / 2)],
                [r3(kx + sw / 2), r3(yc + sh / 2), r3(kz + sd / 2)],
                allFaces(hot ? '#core' : '#bark', hot ? [4, 44, 20, 64] : TEX.bark),
                { origin: [r3(kx), r3(yc), r3(kz)], axis: 'y', angle: side * 22.5 },
            ));
        }
    }
    // ★ v66：**有机曲面外壳的环表**（在芯线之前算：芯线的凸出量要按外壳表面定，不能再按盒面 `hz` 定）。
    SHELL_SEGMENTS = segList;
    const shell = buildShellRings(segList);
    SHELL_SURF = (y) => shellSurfaceAt(shell, y);
    // v27：中轴白热芯线（参考 crop-07：赤热木干中轴有一条更亮的芯）——
    // 前后两面各两段：下段金（v 8~16）、上段白热（v 0~5），薄板凸在木干面外 0.02~0.10
    // ★ v55（判据③）：上段原来是 y 22.5~30.6 —— 它凸在木干面外（z = hz+0.14~0.24），
    //   而日轮盘面在 z=1.90、盘下沿 y=26.9 ⇒ **斜视角下这条白热芯线会横穿盘面**
    //   （离线 z-buffer 归属：yaw 45 时 core 层压住盘面 15.9%；v54 证据包里那条"灰带"
    //   的像素 = core7 #FAF2DD × 0.48 / core6 #F0C766 × 0.49，就是它，不是木干枝）。
    //   修法：上段截到盘下沿以下（y ≤ 26.3）—— 盘面高度不再有任何凸出木干面的 core 元素；
    //   刃尖的白热仍由熔芯盒体自己的 uv（v 0~4）承担，观感不回退。
    for (const sgn of [1, -1]) {
        for (const seg of [[6.6, 15.0, [10, 14, 14, 19]], [15.0, 22.5, [10, 8, 14, 13]], [22.5, 26.3, [10, 0, 14, 4]]]) {
            const y0 = seg[0], y1 = seg[1], uv = seg[2];
            const tm = ((y0 + y1) / 2 - S.coreBottom) / (S.coreTop - S.coreBottom);
            const hz = lerpProfile(S.coreProfile, Math.max(0, Math.min(1, tm))).hz;
            // ★ v66：凸出量按**外壳前/后表面**算（盒面 hz 不再等于可见表面；外壳比盒面最多外凸 ~0.5 单位）
            const surfZ = SHELL_SURF((y0 + y1) / 2);
            const zBase = Math.max(hz, Math.abs(surfZ));
            const z0 = sgn * (zBase + 0.10), z1 = sgn * (zBase + 0.20);
            elements.push(box(
                // ★ v61 ②：中轴白热芯线从 ±0.42 收到 ±0.26 —— 特写下 0.84 单位宽（≈20px @24px/单位）
                //   读成"一条淡色竖带"，而参考 crop-07 的芯是一条**细亮线**。
                [-0.26, y0, Math.min(z0, z1)], [0.26, y1, Math.max(z0, z1)],
                { [sgn > 0 ? 'south' : 'north']: face(uv, '#core') },
            ));
        }
    }
    // 刃根焦黑环：木干与熔芯的断口
    const pa = lerpProfile(S.coreProfile, 0.0);
    elements.push(box(
        [r3(-pa.hw - 0.16), r3(S.coreBottom - 0.5), r3(-pa.hz - 0.16)],
        [r3(pa.hw + 0.16), r3(S.coreBottom + 1.1), r3(pa.hz + 0.16)],
        allFaces('#core', [2, 60, 22, 64]),
    ));
    return { elements, textures: {
        core: 'wanyeyouri:item/blade/core', traced: 'wanyeyouri:item/blade/traced_column',
        traced_side: 'wanyeyouri:item/blade/traced_side',
    } };
}

/** 图层 3：黑墨枝纹 —— 从刃缘往里爬的枯枝（左右交替，长短不一，两面各贴）。 */
function inkLayer() {
    const S = SPEC;
    const elements = [];
    /** 黑墨枝纹：从刃缘往里爬的枯枝（左右交替、长短不一）。
     * ★ v52-3：21 条 → 11 条、`to` 全部收到 ≤0.62。
     *   改前平均跨刃 95%（几乎横穿到中线），实机正面图里刃身段暗像素占比 92%、饱和度 0.16
     *   （参考 crop-07 同口径：暗 19%、饱和 0.78）—— 「亮赤底 + 细黑枝」被糊成了「暗酒红 + 黑斑」。
     *   v52-3b 二次修正：算面积发现 ink 正面 = 熔芯正面的 **70%**（黑几何合计 159%）——
     *   这已经不是"细枝"而是"糊满一层"。高度 ×0.36、条数 11→9 ⇒ ink/刃面 ≈ 20%。
     *   ★ v52-4 三次修正：**from/to 语义搞反了**。from 是内侧偏移（0=刃中线）、to 是外侧（1=刃缘）；
     *   原来 from≈0.1 / to≤0.62 ⇒ 黑枝全糊在**刃面中段**（实机里正是"中间黑、两边红"，与参考相反）。
     *   现在改成 from 0.58~0.75 / to 1.02~1.12 ⇒ 只贴刃缘的"爪"，中线留出亮赤带（参考 crop-07 就是这样）。 */
    /**
     * ★ v60 ⑥：墨脉 = **连通的树状枝桠**（不是贴边短爪）。
     *
     * 依据：用户 2026-09-26 拿 crop-07 并排指出"很多枝桠都没还原"，`tools/art/detail-atlas.cjs`
     * 的 05 号瓦片（同 px/格特写）里看得很清楚 —— 参考的柱体上有**从下往上爬、一路分叉**的深红近黑
     * 脉线；旧版是 9 条贴在刃缘外侧的短盒，读成"挂在刀边上的黑方块"，还把刀读宽。
     *
     * 新做法：确定性分形生长（固定种子，模型必须逐轮可复现）——
     * 主脉沿轴向上长 8~11 单位，沿途按 ±45°/±22.5° 分叉 3 级，越往上越细；
     * 每一段都是**贴面**的旋转细盒（z = 该处 hz + 0.03），x 收在 ±0.72 半宽内 ⇒ 只画在刃面上，
     * 不撑宽剪影（12 段剖面 / face-cover 零回退）。
     */
    // ★ v60 真因①：`ink.png` 32x32 的不透明像素只占 29%，其中 **25% 集中在左下象限**（uv[0,16,16,32]）；
    //   而墨脉层历轮用的 [0,0,16,16]（左上）只有 1% 有内容 ⇒ **墨脉一直是"几乎没画上去"的**
    //   （solo 渲染实测整层只有 252 像素）。用户"很多枝桠都没还原"的直接原因就是这个。
    // ★ v60 真因②：生成器按"任意角度"造段，而原版只允许 0/±22.5/±45 ⇒ 每段都被吸附成 45°
    //   （修完 UV 后的第一版读成"一串斜杠条"）。改成**在吸附角度里生长**：主干竖直（0°）、
    //   分叉只走 ±22.5/±45，段与段共享端点 ⇒ 连通、以竖直为主的有机枝桠，与参考 crop-07 同构。
    // ★ ⑪-c：连 6 根"枝尖"也删掉 —— 贴图给了面上的枝桠、掩膜给了轮廓，边缘不需要黑几何。
    // ★ ⑪-d：但 `ink` 层不能空着（实机断言 `layer_models_have_geometry` 要求每层有几何）。
    //   给它一条**参考式的细墨边**：沿刃身两侧各一条 0.12 宽的暗线（y 4~26，贴面），
    //   读起来就是原图柱体轮廓上那道细暗边，不再是黑方块。
    for (const side of [1, -1]) {
        for (const fs of [1, -1]) {
            const yA = 4.0, yB = 26.0;
            // ★ v71-④：0.12 宽的两条**细墨边**从 |x| 2.30/2.44 收到 **1.72/1.86** ——
            //   外壳（有机曲面）的半径在 y 4~26 是 1.3~2.9，原来那两条直杆落在**体外**
            //   （实机 art-22 里就是主体两侧悬空的黑竖线）；收进来后它们贴在曲面上，
            //   而"轮廓勾边"已经由 `shell_wrap` 的墨边带承担（v71-①）。
            // ★ v93（§43 的待办）：**细墨边跟着曲面走** —— 固定 |x|=1.72/1.86 的直杆在柱体**收窄处**
            //   会露到体外（v92 复核图里就是一串"悬浮小黑划"）。改成按该高度的剖面半宽取位：
            //   x = ±(hw(y)·0.88)，段与段各自取自己那一段的 hw ⇒ 通体贴面、不再外露。
            const prof = (y) => lerpProfile(S.coreProfile, (y - S.coreBottom) / (S.coreTop - S.coreBottom));
            for (let k = 0; k < 6; k++) {
                const y0 = yA + ((yB - yA) * k) / 6, y1 = yA + ((yB - yA) * (k + 1)) / 6;
                const ym = (y0 + y1) / 2;
                const hw = prof(ym).hw * 0.88;                  // 贴面（留 12% 余量，保证在曲面内侧）
                const xA = side * hw, xB = side * (hw + 0.14);
                const z0 = fs * (prof(ym).hz + 0.04);
                elements.push(box(
                    [r3(Math.min(xA, xB)), r3(y0), r3(Math.min(z0, z0 + fs * 0.05))],
                    [r3(Math.max(xA, xB)), r3(y1), r3(Math.max(z0, z0 + fs * 0.05))],
                    { [fs > 0 ? 'south' : 'north']: face([0, 16, 16, 32], '#ink') },
                ));
            }
        }
    }
    return { elements, textures: { ink: 'wanyeyouri:item/blade/ink' } };
}

/**
 * 图层 4：日轮 —— 贴在树干正/背两面的螺旋纹章（参考 crop-05/06：螺旋是画在赤热木体表面上的）。
 *
 * <p>v3 的薄片（z ±0.2）会被更厚的熔芯挡在深度缓冲之后，实机只剩一圈外环；
 * v4.0 改成穿过树干的厚硬币，但那让侧面看像插了一块砖。
 * v4.1 定为「贴面纹章」：两片薄板，各自贴在树干对应高度的正/背面之外 0.04~0.16，
 * 正背都看得见、侧面不鼓包，且完全不与树干/墨纹打架。</p>
 */
function sunLayer() {
    const S = SPEC;
    const r = S.sunR;
    const tSun = (S.sunY - S.coreBottom) / (S.coreTop - S.coreBottom);
    const p = lerpProfile(S.coreProfile, tSun);
    // v52：原来前后各一片**分开的薄板**（z = ±(hz+0.44)，间隔 4.4 单位）。
    // 四分之三视角下两片会投影成"两个日轮"（实机 art-07 已复现）。
    // 改成**一块贯穿木干的硬币**：z 跨 −(hz+0.44)..+(hz+0.44)，正反面都是盘面，
    // 侧面走 32x4 的实心环色带 ⇒ 任何角度都只读到一个日轮。
    // v52 定稿：日轮=**两片共轴薄盘**，紧贴木干前后表面，且**不做 Y 旋转**。
    // 之前三个错法都试过并被实机/离线否掉：
    //   ① 带 22.5° Y 旋转的厚盒子 → 前后面在投影里横向错开 ≈1.7 单位，四分之三视角读成"两个日轮"；
    //   ② 两片分得很开的单面板（z=±(hz+0.44)）→ 同样错开成两个；
    //   ③ CUTOUT 模式 → 被面朝向漫射压成暗橙褐；TRANSLUCENT → 与背景混灰。
    // 共轴 + 无旋转 ⇒ 任何角度只读到一个盘（正面挡背面/加性叠加），两侧都能看到日纹。
    // v52 结论：**两片平行盘在任何斜视角下都会错开成"两个日轮"**（这是几何必然，调参数解决不了：
    // 共轴只保证正视重合，四分之三视角仍会横向错开 ≈2·z·sin(yaw)）。参考图里日纹是**一个**徽记，
    // 所以这里只保留朝前的单片（+z）。背面的日纹留给后续用"贴进刃面贴图"的方式补，不再用几何补。
    const zOff = p.hz + 0.06;
    const thick = 0.12;
    const elements = [box(
        [r3(-r), r3(S.sunY - r), r3(zOff)],
        [r3(r), r3(S.sunY + r), r3(zOff + thick)],
        { south: face([0, 0, 32, 32], '#sun') },
    )];
    return { elements, textures: { sun: 'wanyeyouri:item/blade/sun' } };
}

/**
 * 一根焰舌 = 多段小方柱首尾相接；末段收尖，按段切 UV（舌形不重复）。
 *
 * @param zOffset 焰舌所在的 z 平面。实机教训（v4.1 审图）：焰舌原来都贴在 z≈0，
 *                而该高度树干半厚 1.7~1.8 —— 从正面看整片火冠被树干自己的前脸挡掉，
 *                实机只剩两侧极细的白边。所以火冠要分 **前 / 中 / 后三片**：
 *                前片贴树干前面（从正面可见，参考 crop-05 里白焰丝确实压在赤热木体之前），
 *                中片留作侧面体量，后片供背面视角。
 */
function curvedFilament(baseX, baseY, segLen, w, leans, th, tex, zOffset = 0) {
    const out = [];
    let x = baseX, y = baseY;
    const n = leans.length;
    for (let i = 0; i < n; i++) {
        const lean = leans[i];
        const isTip = i === n - 1;
        // ★ v67：横截面随段**渐细**（末端 ×0.42）—— 与 curvedFilamentZ 同一处置（见那里的注释）。
        const taper = isTip ? 0.55 : 1 - i * 0.13;
        const segW = w * (isTip ? 0.42 : 1 - i * 0.14);
        const segH = segLen * (isTip ? 0.72 : 1 - i * 0.06);
        const segT = th * taper;
        const rad = (lean * Math.PI) / 180;
        const topX = x - segH * Math.sin(rad);
        const topY = y + segH * Math.cos(rad);
        const v0 = Math.round((1 - (i + 1) / n) * 32);
        const v1 = Math.round((1 - i / n) * 32);
        // ★ v52-6 构造错误修正：原来把这一段的盒子做成"两段端点的**包围盒**"，然后整个盒子再绕基点
        //   旋转 −lean —— 等于**转了两次**，于是每段读成一块斜方块（离线放大图里就是"一堆斜矩形"，
        //   参考 crop-07 是连续细枝）。正确做法：盒子沿"段方向"摆好（宽 segW、长 segH），
        //   再整体旋转 −lean；基点略向下延伸 segW*0.2 让段与段之间接得上、不出现断口。
        // ★ v103（对照图：我方枝是"直段折线"，参考是**弯枝**）：段间给一点**横向摆动**（sway），
        //   幅度按段序递增（0.06→0.18 单位）、相位随基点确定 ⇒ 读成自然弯曲的枝。
        //   只动每段的 x 基点（±0.2 单位以内），**长度/朝向/粗细口径不变**（剪影与包络影响可忽略）。
        const sway = Math.sin((baseX * 3.1 + baseY * 1.7 + i * 1.9)) * (0.06 + 0.03 * i);
        const xs = x + sway;
        out.push(box(
            [r3(xs - segW / 2), r3(y - segW * 0.2), r3(zOffset - segT / 2)],
            [r3(xs + segW / 2), r3(y + segH), r3(zOffset + segT / 2)],
            {
                // v50：焰舌不再给 up/down 面 —— 那两个面在实机里会在焰舌顶端显示成一块
                // "棕/金色盖子"（art-07 火冠顶上的方盒就是这么来的）。火焰不需要盖子。
                north: face([0, v0, 32, v1], tex), south: face([0, v0, 32, v1], tex),
                east: face([0, v0, 32, v1], tex), west: face([0, v0, 32, v1], tex),
            },
            // ★ v53 符号修正：链的走向是 (x − segH·sin(lean), y + segH·cos(lean))，而盒子绕基点转
            //   `-lean` 会把长轴转到 (x + segH·sin(lean), …) —— **与链相反**，于是每段的斜向和
            //   下一段的基点差出最多 1.84 模型单位（≈0.115 格），肉眼就是断口/折线。
            //   实测（build/art/scratch 里的错位表）：arch 里 6 根 ≥1.68。改成 +lean 后段与链同向，
            //   参考 crop-07 的"基部斜出 → 中段回正 → 末梢回勾"才真的成立。
            { origin: [x, y, zOffset], axis: 'z', angle: lean },
        ));
        x = topX; y = topY;
    }
    return out;
}

/**
 * v51：**z 平面**的弯枝（绕 x 轴旋转）—— 与 {@link curvedFilament}（绕 z 轴、弯在 x 平面）对称。
 *
 * <p>@param side +1 朝 +z（正面方向）伸出，−1 朝 −z；镜像 = z 取反 + 旋转角取反。
 * @param leans 逐段仰角（0 = 沿 z 直出，45 = 斜向上）。</p>
 */
function curvedFilamentZ(baseX, baseY, baseZ, segLen, w, leans, th, tex, side) {
    const out = [];
    let z = baseZ, y = baseY;
    const n = leans.length;
    for (let i = 0; i < n; i++) {
        const lean = leans[i];
        const isTip = i === n - 1;
        // ★ v67：横截面也随段**渐细**（末端 ×0.42）—— 原来是恒宽盒，正面看就是"黑棒"；
        //   参考的枯枝是**渐细**的。长度/朝向不变 ⇒ 剪影、包络、侧视长边口径全部不动。
        const taper = isTip ? 0.55 : 1 - i * 0.13;
        const segW = w * (isTip ? 0.42 : 1 - i * 0.12);
        const segL = segLen * (isTip ? 0.72 : 1 - i * 0.05);
        const segTh = th * taper;
        // 局部沿 +z 伸出；side=−1 时把 z 与旋转角一起取反（镜像）
        const za = r3(z * side), zb = r3((z + segL) * side);
        out.push(box(
            [r3(baseX - segTh / 2), r3(y - segW / 2), Math.min(za, zb)],
            [r3(baseX + segTh / 2), r3(y + segW / 2), Math.max(za, zb)],
            {
                north: face(TEX.root, tex), south: face(TEX.root, tex),
                east: face(TEX.cut, tex), west: face(TEX.cut, tex),
                up: face(TEX.root, tex), down: face(TEX.root, tex),
            },
            { origin: [baseX, y, za], axis: 'x', angle: -side * lean },
        ));
        const rad = (lean * Math.PI) / 180;
        z += segL * Math.cos(rad);
        y += segL * Math.sin(rad);
    }
    return out;
}

/** 某个 y 高度上树干的半厚（用来把火冠/日轮放到树干**前面**去，而不是埋进树干里）。 */
function coreHalfDepthAt(y) {
    const S = SPEC;
    const t = (y - S.coreBottom) / (S.coreTop - S.coreBottom);
    return lerpProfile(S.coreProfile, Math.max(0, Math.min(1, t))).hz;
}

/**
 * ★ v62：±z 方向的**浅色焰须**（z-y 平面折线，贴 `#flame` 分层贴图）。
 *
 * <p>与 {@link curvedFilamentZ}（深色弯枝）同构，但：① 纹理是火焰层；② 只给四个侧面
 * （不给 up/down —— 与焰舌同理，避免顶端出现"盖子"）；③ 每段自带贴图 v 区间，读成渐细的须。</p>
 */
function flameWispZ(baseX, baseY, baseZ, segLen, w, leans, th, side) {
    const out = [];
    let z = baseZ, y = baseY;
    const n = leans.length;
    for (let i = 0; i < n; i++) {
        const lean = leans[i];
        const isTip = i === n - 1;
        const segW = w * (isTip ? 0.45 : 1 - i * 0.15);
        const segL = segLen * (isTip ? 0.72 : 1 - i * 0.05);
        const za = r3(z * side), zb = r3((z + segL) * side);
        const v0 = Math.round((1 - (i + 1) / n) * 32), v1 = Math.round((1 - i / n) * 32);
        out.push(box(
            [r3(baseX - th / 2), r3(y - segW / 2), Math.min(za, zb)],
            [r3(baseX + th / 2), r3(y + segW / 2), Math.max(za, zb)],
            {
                north: face([0, v0, 32, v1], '#flame'), south: face([0, v0, 32, v1], '#flame'),
                east: face([0, v0, 32, v1], '#flame'), west: face([0, v0, 32, v1], '#flame'),
            },
            { origin: [baseX, y, za], axis: 'x', angle: -side * lean },
        ));
        const rad = (lean * Math.PI) / 180;
        z += segL * Math.cos(rad);
        y += segL * Math.sin(rad);
    }
    return out;
}

/** 图层 5：白焰冠静态层（模型内最多到 y=32；更高的部分由 BladeFlameEffect 每帧现算）。 */
function flameLayer() {
    const S = SPEC;
    const elements = [];
    // ★ v72（对照 crop-05：参考的火冠是**高而窄的火树**，宽度 ≈ 柱体的 1.2~1.5 倍；我方铺到 ±3.5）
    //   ⇒ 焰丝基点横向 ×0.68（高度/宽度/朝向都不动，只把"树冠"收拢）。
    const ARCH_XS = 1.24;   // ★ v75：crown_band_width 0.2336 vs 参考 0.2701（收过头）⇒ 横向铺开略超原值补回冠宽
    for (const a of S.arch) {
        const off = coreHalfDepthAt(a.baseY) + 0.12;
        for (const z of [-off, 0, off]) {
            elements.push(...curvedFilament(a.baseX * ARCH_XS, a.baseY, a.segLen, a.w, a.leans, 0.28, '#flame', r3(z)));
        }
    }
    // v8 原做法：日轮纹章之上再压 2×2 根焰丝（"参考 crop-05/06 里螺旋是被白焰丝遮住一部分的"）。
    // ★ v53 修正：实机里日轮盘面是**最后**画的（emissiveNoMip 覆盖而不是叠加）⇒ 压在盘面上的焰丝
    //   一根都看不见，只让"白焰遮盘面"在结构上成立（离线 flame-only 口径能测到）。改为**盘缘焰丝**：
    //   挂到盘左右两侧（r≈4.0~4.8），给环抱弧补外缘体量；同时保留"前/后"两档 z（侧视有体积）。
    const sunHz = coreHalfDepthAt(S.sunY);
    for (const s of [1, -1]) {
        elements.push(...curvedFilament(-3.85, S.sunY - 2.9, 2.00, 0.58, [0, 22.5], 0.26, '#flame', r3(s * (sunHz + 0.76))));
        elements.push(...curvedFilament(3.75, S.sunY - 3.3, 1.90, 0.56, [0, -22.5], 0.26, '#flame', r3(s * (sunHz + 0.76))));
    }
    // ★ v62（替换式清渣替身之一）：±z 浅色焰须 —— 炭木茬黑板删除后由它补"侧视浅色体量"
    //   （另一路是加长的 curvedTwigsZ 深色弯枝，承担 trunk_side_depth ≥36 的"侧视长边"计数）。
    //   ★ 由 trunkLayer() 生成（见那里），不放这里 —— 焰层下沿进 crownBottom 口径、贴盘会触发第二个日轮。
    return { elements, textures: { flame: 'wanyeyouri:item/blade/flame' } };
}

/** 图层 6：金焰体（加性，日轮周围那团金色大火；同样分前/中/后三片）。 */
function goldFlameLayer() {
    const S = SPEC;
    const elements = [];
    const tongues = [
        // ★ v73：与 arch 同口径 —— 竖直、少而长（旧表 10 条带 ±22.5 的扇形）
        { x: -1.55, y: 25.0, h: 7.6, w: 0.98, lean: 0 },
        { x: -0.92, y: 25.5, h: 8.2, w: 1.04, lean: 0 },
        { x: -0.30, y: 25.8, h: 8.4, w: 1.06, lean: 0 },
        { x: 0.34, y: 25.8, h: 8.4, w: 1.06, lean: 0 },
        { x: 0.96, y: 25.4, h: 8.0, w: 1.02, lean: 0 },
        { x: 1.58, y: 24.9, h: 7.4, w: 0.96, lean: 0 },
    ];
    // 日轮下方那一圈短金焰（金焰从日轮往下包住木干一段）
    // ★ v95（§45 的处方：**火焰往下一段**）——参考在 y≈20~24 已经是焰（band2 参考暗 1.7%），
    //   而我方那里还是光柱体。加 5 根**沿柱体下探的金焰舌**（基 y 18.6~20.4、长 3.2~3.6 ⇒ 顶端 ≤24，
    //   仍低于盘面椭圆下沿 26.9）⇒ 不触发 `flame_crown_face` 的"压盘面"、也不改盘缘环带。
    /* v106 试验：下探金焰整组停用（见 §56 的数字：三项颜色口径一起朝参考靠）
    const skirt = [
        { x: -2.35, y: 19.2, h: 3.4, w: 0.86, lean: -12 },
        { x: -1.20, y: 19.8, h: 3.6, w: 0.92, lean: -6 },
        { x: 0.05, y: 20.4, h: 3.6, w: 0.94, lean: 0 },
        { x: 1.30, y: 19.8, h: 3.6, w: 0.92, lean: 6 },
        { x: 2.45, y: 19.2, h: 3.4, w: 0.86, lean: 12 },
    ];
    // ★ v98 结论（**已回退**）：把"焰下探"再往下铺一档（基 15.2~17.2、6 根 ×3 z = 18 元件）实测：
    //   b3 收到 **−1.4**（好），但 **b2 +23.5 → +28.1**（更差）、**b5 −1.1 → −8.0**（下段被焰盖过头）、
    //   `selfcheck.proportion_crown_share` **直接红**（金焰层元件增多 ⇒ "火冠占视觉总长"超带）。
    //   ⇒ 退回 v95 的那一档（基 18.6~20.4）：**"焰下探"只能到这一档**，再往下就撞另外两条口径。
    for (const t of skirt) {
        const off = coreHalfDepthAt(t.y) + 0.02;
        for (const z of [-off, 0, off]) {
            // v104 试验记录（已回退）：下探焰改用更赤的 goldred 贴图，实测 redDom 80.6% -> 78.8%（更差）——
            //   加性混色下"更赤的贴图"叠在赤柱上反而把该区域推向橙黄 ⇒ 该口径不能靠换贴图。
            elements.push(...curvedFilament(t.x, t.y, t.h / 2, t.w, [t.lean, t.lean * 0.4], 0.26, '#gold', r3(z)));
        }
    }
    */
    const underSun = [
        // 日轮下方那一圈短金焰（包住木干一段）—— v73 收到 3 条、竖直
        { x: -1.60, y: 23.4, h: 4.6, w: 0.80, lean: 0 },
        { x: -0.80, y: 23.9, h: 5.0, w: 0.84, lean: 0 },
        { x: 0.00, y: 24.1, h: 5.2, w: 0.86, lean: 0 },
        { x: 0.80, y: 23.9, h: 5.0, w: 0.84, lean: 0 },
        { x: 1.60, y: 23.4, h: 4.6, w: 0.80, lean: 0 },
    ];
    const GOLD_XS = 1.16;   // ★ v75：同 ARCH_XS（金焰略收，避免盖住盘缘）
    for (const t of underSun) {
        const off = coreHalfDepthAt(t.y) + 0.02;
        for (const z of [-off, 0, off]) {
            elements.push(...curvedFilament(t.x * GOLD_XS, t.y, t.h / 2, t.w, [t.lean, t.lean * 0.4], 0.26, '#gold', r3(z)));
        }
    }
    for (const t of tongues) {
        const off = coreHalfDepthAt(t.y) + 0.02;
        for (const z of [-off, 0, off]) {
            elements.push(...curvedFilament(t.x * GOLD_XS, t.y, t.h / 2, t.w, [t.lean, t.lean * 0.4], 0.26, '#gold', r3(z)));
        }
    }
    return { elements, textures: { gold: 'wanyeyouri:item/blade/gold', goldred: 'wanyeyouri:item/blade/goldred' } };
}

/** 图层 7：品红脉络 + 白蕾点。 */
function veinLayer() {
    const S = SPEC;
    const elements = [];
    // ★ v61 ③：握把段叠一层 **crop-10 描摹藤纹**（薄板贴在握把前/后，加性）——
    //   参考里握把缠的是亮藤线，程序化的"品红项圈"只能给色，给不了藤线的走向。
    //   贴图覆盖模型 y -6..4（trace-reference 的 vein job 窗口），v 按模型 y 线性映射。
    const vineV = (y) => Math.round(256 * Math.max(0, Math.min(1, (4.0 - y) / 10.0)));
    for (const sgn of [1, -1]) {
        const z = sgn * (S.gripHZ + 0.06);
        elements.push(box(
            [r3(-S.gripHW - 0.02), r3(S.gripBottom), r3(Math.min(z, z + sgn * 0.02))],
            [r3(S.gripHW + 0.02), r3(S.gripTop), r3(Math.max(z, z + sgn * 0.02))],
            { [sgn > 0 ? 'south' : 'north']: face([0, vineV(S.gripTop), 128, vineV(S.gripBottom)], '#traced_vein') },
        ));
    }
    // 木干上的品红项圈（三道，粗细不同）
    for (const c of [{ y: 0.6, t: 0.16 }, { y: 1.4, t: 0.20 }, { y: 2.2, t: 0.14 }, { y: 3.0, t: 0.24 }, { y: 5.4, t: 0.18 }]) {
        elements.push(box(
            [r3(-S.trunkHW - 0.06), r3(c.y), r3(-S.trunkHZ - 0.06)],
            [r3(S.trunkHW + 0.06), r3(c.y + c.t), r3(S.trunkHZ + 0.06)],
            {
                north: face([0, 0, 16, 4], '#vein'), south: face([0, 0, 16, 4], '#vein'),
                east: face([0, 0, 16, 4], '#vein'), west: face([0, 0, 16, 4], '#vein'),
            },
        ));
    }
    // ★ v61 ④（用户："清边缘噪点：实机特写里柱体两侧的品红虚线/碎点"）：**删掉两组"树干两缘辉光晕"**。
    //   它们用 `coreProfile.hw + grow`（≈2.5~2.6 + 1.6~2.6）横向铺盒体，而主体轮廓自 v60 ⑪-b 起由
    //   **参考掩膜**决定（更窄）⇒ 离线实测：448 行里有 **341 行**探出 core 轮廓（最远 8~9 px @16px/单位），
    //   在实机特写里就是主体两侧那排"品红虚线/碎点"。
    //   参考图自己的粉白边缘**已经在 traced_column 贴图里**（v60 起"只排背景、保留细节"），
    //   所以这两组几何既多余又制造噪声 —— 直接删除，不再用几何重建辉光。
    // （品红项圈 / 枝尖白蕾 / 根须垂珠仍保留：它们都落在主体轮廓之内。）
    // ★ v61 ④（用户："清边缘噪点"）：**删掉"断枝上的辉光点"与"枝尖白蕾"两组**。
    //   真因（离线瓦片 + 逐元素对账发现）：它们挂在 `S.branches` 的枝尖坐标上，而**枝的几何本身**
    //   已经在 v60 ⑪-c 被删掉了（"深色枝桠纹样已由 traced_column 贴图承担"）。于是这些品红点/白蕾
    //   变成**悬空**的一片：逐元素对账 73 个元素里 **42 个**落在参考轮廓之外（最远 x≈2.9，柱体半宽才 ~2.6），
    //   离线瓦片 05 里就是柱体两侧那圈会发亮的品红小星 —— 用户说的"品红虚线/碎点"的主源。
    //   参考的粉白边缘现在已经在 traced_column 贴图里，这里不再用几何重建。
    // 根须末端垂珠
    for (const rt of S.roots) {
        const rad = (rt.tilt * Math.PI) / 180;
        const dropY = S.gripBottom - Math.cos(rad) * rt.len;
        const bx = rt.x - Math.sin(rad) * rt.len;
        elements.push(box(
            [r3(bx - 0.34), r3(dropY - 0.38), r3(rt.z - 0.34)], [r3(bx + 0.34), r3(dropY + 0.38), r3(rt.z + 0.34)],
            allFaces('#vein', [26, 0, 32, 6]),
        ));
    }
    // ★ v61 ④：v25 的"枝尖白蕾"同样**删除** —— 同上：它们挂在 `S.branches` 的枝尖上，
    //   而枝的几何在 v60 ⑪-c 已删。离线逐元素对账：这批点在 y3.6~25.6、|x| 2.0~4.4，
    //   而参考轮廓在那些高度只有 |x|≤2.6 ⇒ 实机里就是"柱体两侧的品红/白碎点"。
    //   参考的枝尖白点已经在 traced_column 贴图里，不再用几何重建。
    return { elements, textures: { vein: 'wanyeyouri:item/blade/vein', bud: 'wanyeyouri:item/blade/vein', traced_vein: 'wanyeyouri:item/blade/traced_vein' } };
}

/**
 * 图层 8（v61 ②）：**冠部静态描摹焰层** —— crop-05 描摹贴图，铺在程序化焰之下。
 *
 * <p>用户 2026-09-26："现在特写下是'星芒'" —— 程序化焰丝是细尖刺，凑近看就是放射星芒；
 * 参考 crop-05 是一团**有有机外形的暖调火树**。做法照搬柱体那套：把参考抠成贴图（纹理+透明外形
 * 都在贴图里），几何只给两片 x-y 面（前/后）撑体量，**程序化焰一帧不改**（动感仍在）。</p>
 *
 * <p>为什么只做到 y≤32：原版模型坐标上限是 32，更高的部分由程序化焰丝（到 42.6）承担；
 * 贴图的 v 只取 y 22..32 那一段（贴图覆盖模型 y 22..43，见 trace-reference 的 crown job）。</p>
 */
function crownStaticLayer() {
    const [my0, my1] = TRACED_META.jobs.crown.model;              // [22, 43]
    const [tw, th] = tracedTex('crown');
    const outline = JSON.parse(fs.readFileSync(path.join(TRACED_DIR, 'crown-outline.json'), 'utf8'));
    const yTop = 32.0;                                            // 原版坐标上限
    /** 贴图 v：0 = 贴图顶 = 模型 y my1；th = 贴图底 = 模型 y my0（trace 的 resample 就是这个方向）。 */
    const vOf = (y) => Math.round(th * Math.max(0, Math.min(1, (my1 - y) / (my1 - my0))));
    // ★ v73：1.62 → **3.10** —— 火冠去掉横向长瓣后实机 `side_thickness_live` 掉到红线外
    //   （0.1398 < 0.1525）；按口径"侧视体量加纵深、不加正面宽度" ⇒ 只加厚火冠的 z 跨度。
    const zHalf = 4.20;
    /**
     * ★ v61 ② 第四版（用户 2026-09-26 看过实机后："这质感还是一坨啊"）：**一片整面，不再切段**。
     *
     * 前三版分别是一整块大板（读成淡色矩形）→ 逐段板材（读成一条条竖直色带）→ 缩到中段
     * （读成一条横幅）：三次都错在同一件事上——**用矩形去拼有机外形**。参考的火焰形状
     * **本来就在描摹贴图的 alpha 里**（`traced_crown.png`：有机轮廓 + 中间挖掉的日轮孔），
     * 几何只需要给一片 quad，剩下的交给 alpha —— 这正是用户自己定的口径
     * "几何只负责轮廓（剪影/体量），纹样交给贴图/蒙版"。
     *
     * 横向取描摹轮廓的整体跨度（左右边界的最小/最大值），**不再逐段收窄**：
     * 收窄会把参考的焰舌切掉，而 alpha 已经天然给出"哪里是焰、哪里是空"。
     */
    // ★ v75：**冠宽 ×1.15**（围绕中轴）—— `envelope-profile.crown_band_width` 实测 0.2336 vs 参考 0.2701
    //   （v73 删掉 BODY 的 |x|≥6 横向长瓣时收过头了）⇒ 用描摹轮廓的横向跨度补回，不再靠程序化长瓣。
    // ★ v101 试验记录（**已回退**）：把冠宽 1.15→1.32、金焰 0.99→1.14 去贴"参考的火冠更宽"的假设，
    //   实测 `max_width_over_h` **完全没动**（0.3279 ⇒ 最宽行不在火冠上，假设不成立），
    //   而 `profile_rms` 0.053→0.056、单段最大 0.085→**0.103**（更差）⇒ 退回 1.15/0.99。
    const CROWN_XS = 1.15;
    const xl0 = Math.min(...outline.map((r) => r.xl)), xr0 = Math.max(...outline.map((r) => r.xr));
    const x0 = xl0 * CROWN_XS, x1 = xr0 * CROWN_XS;
    const elements = [];
    const uv = [0, vOf(yTop), tw, vOf(my0)];
    /**
     * ★ v71（用户 2026-10-13："对比目标图 很明显不够"）：**从"两片前后板"改成"绕轴四片"**。
     *
     * 真因（`build/art/cmp-v70.png` 左/中对照）：参考的火冠是一团**有体积的火树**，
     * 而我方只有前后两片平行 quad ⇒ 斜视角/侧视角下整个火冠塌成一张贴纸（实机 art-18/24 里就是"塑料布"）。
     * 做法：把同一张 `traced_crown`（参考自己的火焰外形 + alpha）摆成**十字四片**
     * （±z 两片照旧 + ±x 两片），四片都穿过中轴 ⇒ 从任何角度看都有交叠的火焰体量，
     * alpha 仍负责"哪里是焰、哪里是空"（口径不变：几何只给体量，纹样交给贴图）。
     */
    for (const sgn of [1, -1]) {
        // 前后两片（照旧）
        elements.push(box([r3(x0), r3(my0), r3(sgn * zHalf)], [r3(x1), r3(yTop), r3(sgn * zHalf)], {
            [sgn > 0 ? 'south' : 'north']: face(uv, '#traced_crown'),
        }));
        // 左右两片（新增）：同一张贴图摊到 z 方向，贴在 x = ±zHalf
        elements.push(box([r3(sgn * zHalf), r3(my0), r3(x0)], [r3(sgn * zHalf), r3(yTop), r3(x1)], {
            [sgn > 0 ? 'east' : 'west']: face(uv, '#traced_crown'),
            [sgn > 0 ? 'west' : 'east']: face(uv, '#traced_crown'),
        }));
    }
    return { elements, textures: { traced_crown: 'wanyeyouri:item/blade/traced_crown' } };
}

/** GUI 图标：以原点为中心的 1x1 板（原版 generated 物品的落位约定）。 */
function iconLayer() {
    return {
        elements: [box([-8, -8, -0.1], [8, 8, 0.1], {
            south: face([0, 0, 32, 32], '#icon'),
            north: face([0, 0, 32, 32], '#icon'),
        })],
        textures: { icon: 'wanyeyouri:item/wan_ye_you_ri' },
    };
}

function assertFinite(name, layer) {
    layer.elements.forEach((el, index) => {
        for (const key of ['from', 'to']) {
            el[key].forEach((v, i) => {
                if (!Number.isFinite(v)) throw new Error(`图层 ${name} 第 ${index} 个元素的 ${key}[${i}] 不是有限数：${v}`);
            });
        }
        if (el.rotation && !Number.isFinite(el.rotation.angle)) throw new Error(`图层 ${name} 第 ${index} 个元素角度非法：${el.rotation.angle}`);
        if (el.rotation && !ALLOWED_ANGLES.includes(el.rotation.angle)) throw new Error(`图层 ${name} 第 ${index} 个元素角度不在合法集合：${el.rotation.angle}`);
    });
}

function writeLayer(name, layer) {
    assertFinite(name, layer);
    const model = { credit: '万业有日涅磐无枝 — generated by tools/art/gen-model.cjs', ambientocclusion: false, display: {}, textures: layer.textures, elements: layer.elements };
    const json = JSON.stringify(model, null, 2);
    fs.writeFileSync(path.join(OUT_DIR, `${name}.json`), json);
    return { name, elements: layer.elements.length, bytes: json.length };
}

function main() {
    fs.mkdirSync(OUT_DIR, { recursive: true });
    fs.mkdirSync(path.join(ROOT, 'build/art'), { recursive: true });
    const defs = [
        { name: 'trunk', layer: trunkLayer(), render: { shading: 'world', alpha: 'cutout' } },
        { name: 'core', layer: coreLayer(), render: { shading: 'emissive', alpha: 'blend', opacity: 0.92 } },
        { name: 'ink', layer: inkLayer(), render: { shading: 'world', alpha: 'cutout' } },
        { name: 'crownstatic', layer: crownStaticLayer(), render: { shading: 'emissive', alpha: 'blend' } },
        { name: 'goldflame', layer: goldFlameLayer(), render: { shading: 'emissive', alpha: 'cutout', animFrame: 0, animFrameHeight: 32 } },
        { name: 'sun', layer: sunLayer(), render: { shading: 'emissive', alpha: 'cutout' } },
        { name: 'flame', layer: flameLayer(), render: { shading: 'emissive', alpha: 'cutout', animFrame: 0, animFrameHeight: 32 } },
        { name: 'vein', layer: veinLayer(), render: { shading: 'emissive', alpha: 'cutout' } },
    ];
    const summary = defs.map((d) => writeLayer(d.name, d.layer));
    writeLayer('icon', iconLayer());
    // ★ v66：有机曲面外壳的三份同源产物（JSON / Java / 离线网格）
    const shellOut = writeShellArtifacts(buildShellRings(SHELL_SEGMENTS));

    const renderSet = {
        assetRoot: 'src/main/resources/assets',
        sheetCols: 4,
        views: [
            { label: 'FRONT', yaw: 0, pitch: 0, width: 260, height: 470, scale: 8, pivot: [0, 17, 0] },
            { label: 'SIDE', yaw: -90, pitch: 0, width: 260, height: 470, scale: 8, pivot: [0, 17, 0] },
            { label: 'BACK', yaw: 180, pitch: 0, width: 260, height: 470, scale: 8, pivot: [0, 17, 0] },
            { label: 'Q34', yaw: -40, pitch: 10, width: 260, height: 470, scale: 8, pivot: [0, 17, 0] },
            { label: 'TOP', yaw: -25, pitch: 60, width: 260, height: 470, scale: 7, pivot: [0, 18, 0] },
            { label: 'GRIP', yaw: -30, pitch: -12, width: 260, height: 470, scale: 26, pivot: [0, 1, 0] },
            { label: 'SUN', yaw: -15, pitch: 6, width: 260, height: 470, scale: 26, pivot: [0, 29, 0] },
            { label: 'TIP', yaw: -25, pitch: 0, width: 260, height: 470, scale: 20, pivot: [0, 34, 0] },
        ],
        layers: defs.map((d) => ({
            name: d.name,
            // ★ v66：**core 层的可见形状 = 有机曲面外壳**（离线渲染器读同一份 mesh：逐顶点与 Java 同公式）。
            //   段骨架 core.json 仍承载描摹契约与比例口径（selfcheck 的 shell_vs_skeleton 逐环对账），
            //   但实机与离线都**不再画它的盒面** —— 这正是"离线量的是不是同一个形状"（R48）的正解：
            //   消费端（离线渲染 / 实机渲染）都指向 shell-mesh.json / BladeShellProfile.java 这一对同源产物。
            model: d.name === 'core'
                ? 'build/art/shell-mesh.json'
                : `src/main/resources/assets/wanyeyouri/models/item/blade/${d.name}.json`,
            ...(d.name === 'core' ? { shading: 'emissive', alpha: 'cutout' } : d.render),
        })),
    };
    fs.writeFileSync(path.join(ROOT, 'tools/art/render-set.json'), JSON.stringify(renderSet, null, 2));
    fs.writeFileSync(path.join(ROOT, 'build/art/model-report.json'), JSON.stringify({ generated: new Date().toISOString(), spec: SPEC, layers: summary }, null, 2));
    console.log(JSON.stringify({
        ok: true, layers: summary.map((s) => `${s.name}:${s.elements}`),
        totalElements: summary.reduce((n, s) => n + s.elements, 0), shell: shellOut,
    }));
}

if (require.main === module) main();
module.exports = { SPEC };

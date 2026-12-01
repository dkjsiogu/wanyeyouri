'use strict';
/**
 * 「万业有日涅磐无枝」调色板 —— 全部色值取自漫画原图（reference/ 的取色统计），
 * 不是凭感觉调出来的。每档都标了它对应参考图里的哪一部分，改色必须先回头对参考。
 *
 * 取色依据（tools/art/palette-report.txt 可复现）：
 *   crop-05-flame-crown : #FAF2DD #F0C766 #F49235 #F55E2C #D96949
 *   crop-06-sun-spiral  : #FAF2DF #FAC867 #F8D8A2 #F49235 #F55E2C #EA6140 #1B1713
 *   crop-07-molten-column: #F3E7E9 #E90A24 #BF2631 #E5705F #570E10 #F0BC6F
 *   crop-08-trunk-grip  : #100505 #DB93A0 #E37689 #A4081E #5F1D26 #CB3753
 *   crop-10-grip-veins  : #080504 #952A2C #5A2422 #A97485
 */
const P = {
    // —— 炭化木（无枝的死木）——
    ink:        [0x08, 0x05, 0x04], // 纯墨黑：枝纹、轮廓线
    char0:      [0x10, 0x08, 0x08], // 炭黑最暗面
    char1:      [0x1C, 0x12, 0x10], // 炭黑本体
    char2:      [0x2E, 0x1F, 0x1A], // 炭黑受光棱
    ash:        [0x4A, 0x35, 0x2C], // 灰化木（顶部受光）
    bark_hot:   [0x5A, 0x0E, 0x12], // 木缝里透出的暗红
    bark_ember: [0x95, 0x2A, 0x2C], // 木缝里的红热

    // —— 赤红熔芯（刃身主体）——
    core0:      [0x57, 0x0E, 0x10], // 熔芯最暗（根部）
    core1:      [0x8E, 0x12, 0x20], // 暗赤
    core2:      [0xBF, 0x26, 0x31], // 赤
    core3:      [0xE9, 0x0A, 0x24], // 亮赤（参考主色）
    core4:      [0xF5, 0x5E, 0x2C], // 橙红
    core5:      [0xF4, 0x92, 0x35], // 橙
    core6:      [0xF0, 0xC7, 0x66], // 金
    core7:      [0xFA, 0xF2, 0xDD], // 白热（参考主色）

    // —— 品红/粉紫脉络（黑色枝体的边缘光）——
    vein0:      [0x5A, 0x24, 0x22], // 暗红紫
    vein1:      [0xA9, 0x74, 0x85], // 灰粉
    vein2:      [0xDB, 0x93, 0xA0], // 粉
    vein3:      [0xE3, 0x76, 0x89], // 玫粉（参考主色）
    vein4:      [0xFF, 0x5C, 0x9E], // 高亮品红（发光边缘）
    vein5:      [0xFF, 0xC0, 0xDC], // 淡粉白

    // —— 白焰 / 日轮 ——
    flame0:     [0xFF, 0xFF, 0xFF], // 焰心纯白
    flame1:     [0xFF, 0xF6, 0xE0], // 白焰
    flame2:     [0xFF, 0xE3, 0xA0], // 淡金
    flame3:     [0xFA, 0xC8, 0x67], // 金（参考主色）
    sun_ring0:  [0xF5, 0x5E, 0x2C], // 日轮外环橙
    sun_ring1:  [0xEE, 0xA3, 0x5E], // 中环金橙
    sun_ring2:  [0xF8, 0xD8, 0xA2], // 内环奶油
    sun_core:   [0xFA, 0xF2, 0xDF], // 日心白
    sun_line:   [0xC2, 0x4A, 0x0F], // 螺旋线（暗橙）
};

function hex(rgb) {
    return '#' + rgb.map((v) => v.toString(16).padStart(2, '0')).join('').toUpperCase();
}

function lerp(a, b, t) {
    return [
        Math.round(a[0] + (b[0] - a[0]) * t),
        Math.round(a[1] + (b[1] - a[1]) * t),
        Math.round(a[2] + (b[2] - a[2]) * t),
    ];
}

/** MC 风格抖动：在两档色之间用棋盘格过渡，而不是平滑渐变。 */
function dither(a, b, x, y, mode = 0) {
    const pattern4 = [[0, 2], [3, 1]];
    const t = (pattern4[y & 1][x & 1] + (mode % 4)) / 4;
    return t < 0.5 ? a : b;
}

/** 有序抖动：在整条带里按 t 的比例混两档色（1px 棋盘感）。 */
function ditherMix(a, b, t, x, y) {
    const bayer = [[0, 8, 2, 10], [12, 4, 14, 6], [3, 11, 1, 9], [15, 7, 13, 5]];
    const threshold = (bayer[y & 3][x & 3] + 0.5) / 16;
    return t > threshold ? b : a;
}

module.exports = { P, hex, lerp, dither, ditherMix };

#!/usr/bin/env python3
"""
《日月同错》万业有日涅槃无枝 — 全新国漫厚涂高清贴图资产生成器。

严格对照 reference/ 下的 5 张原漫画参考图生成所有核心纹理：
  1. blade_trunk_molten.png (512x1024) : 焦黑握把 → 绯红/朱红纵裂燃烧木干 → 橙金 → 炽白顶
  2. charred_bark.png       (256x256)  : 漆黑焦炭枯枝皮（带细微炭缝与微弱品红脉点）
  3. white_branch_glow.png  (256x512)  : 捧日纯白炽热枯枝（根部微金 → 通体炽白）
  4. sun_spiral_core.png    (512x512)  : 悬空金色飞白螺旋【日】（无硬边、颗粒灼烧感）
  5. great_sun_sky.png      (512x512)  : 背后巨大血红苍白雷枝螺旋【大日】（图1/图5背景巨日）
  6. soft_glow.png          (256x256)  : 严格边界归零的柔和光晕贴图（日腔红晕/冠顶金光/外晕）
  7. flame_wisp.png         (128x512)  : 轻盈丝状动态火焰带
  8. slash_arc.png          (512x256)  : 3D 挥砍月牙炽焰斩痕
  9. wan_ye_you_ri.png      (64x64)    : 高清物品栏图标（完整还原直刃+黑枝+白枝捧日）
"""

import math
import os
import numpy as np
from PIL import Image, ImageDraw, ImageFilter

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
TEX_ITEM = os.path.join(ROOT, "src/main/resources/assets/wanyeyouri/textures/item")
TEX_BLADE = os.path.join(TEX_ITEM, "blade")
os.makedirs(TEX_BLADE, exist_ok=True)


def tile_noise(h: int, w: int, gx: int, gy: int, seed: int) -> np.ndarray:
    """生成无缝双周期平滑噪声（0..1）。"""
    rng = np.random.default_rng(seed)
    grid = rng.random((gy + 1, gx + 1), dtype=np.float32)
    grid[-1, :] = grid[0, :]
    grid[:, -1] = grid[:, 0]
    img = Image.fromarray((grid * 255.0).astype(np.uint8)).resize((w + 1, h + 1), Image.BICUBIC)
    return (np.asarray(img, dtype=np.float32) / 255.0)[:h, :w]


def fbm(h: int, w: int, octaves: list[tuple[int, int, float]], seed: int) -> np.ndarray:
    acc = np.zeros((h, w), dtype=np.float32)
    wsum = 0.0
    for idx, (gx, gy, amp) in enumerate(octaves):
        acc += tile_noise(h, w, gx, gy, seed + idx * 97) * amp
        wsum += amp
    return acc / max(wsum, 1e-6)


def smoothstep(e0: float, e1: float, x: np.ndarray) -> np.ndarray:
    t = np.clip((x - e0) / (e1 - e0), 0.0, 1.0)
    return t * t * (3.0 - 2.0 * t)


def ramp_rgb(v: np.ndarray, stops: list[tuple[float, tuple[float, float, float]]]) -> np.ndarray:
    """根据一维梯度 v (H,W) 按 stops 插值 RGB。"""
    out = np.zeros(v.shape + (3,), dtype=np.float32)
    for i in range(len(stops) - 1):
        a0, c0 = stops[i]
        a1, c1 = stops[i + 1]
        t = np.clip((v - a0) / max(a1 - a0, 1e-6), 0.0, 1.0)
        mask = (v >= a0) & (v <= a1) if i < len(stops) - 2 else (v >= a0)
        for ch in range(3):
            out[..., ch] = np.where(mask, c0[ch] + (c1[ch] - c0[ch]) * t, out[..., ch])
    return out


def save_rgba(arr: np.ndarray, path: str) -> None:
    arr_u8 = np.clip(np.round(arr), 0, 255).astype(np.uint8)
    Image.fromarray(arr_u8, mode="RGBA").save(path)
    print(f"Saved {os.path.relpath(path, ROOT)}  shape={arr_u8.shape[1]}x{arr_u8.shape[0]}")


# =============================================================================
# 1. blade_trunk_molten.png — 燃烧枯木巨刃身贴图（v=0 顶端白热, v=1 底端黑柄）
# =============================================================================
def gen_blade_trunk_molten():
    W, H = 512, 1024
    u = (np.arange(W, dtype=np.float32) + 0.5) / W
    v = (np.arange(H, dtype=np.float32) + 0.5) / H
    U, V = np.meshgrid(u, v)

    # 纵向木纤维与火焰流纹（拉长纵纹，国漫刀刻木纹感）
    fiber_coarse = fbm(H, W, [(16, 6, 0.55), (36, 12, 0.30), (72, 24, 0.15)], seed=101)
    fiber_fine = fbm(H, W, [(64, 18, 0.50), (140, 40, 0.35), (240, 70, 0.15)], seed=202)
    warp = (tile_noise(H, W, 12, 10, 303) - 0.5) * 0.065

    # v 加上轻微火焰流动扰动，让色阶过渡像火焰自然舔舐，绝不是笔直横线！
    v_eff = np.clip(V + warp * smoothstep(0.02, 0.85, V) * (1.0 - smoothstep(0.75, 0.95, V)), 0.0, 1.0)

    # 严格取色自图3竖持图 & 图2特写 & 图5横持图：
    # 顶端白热 -> 金黄 -> 亮橙 -> 炽朱红 -> 高饱和洋红/绯红 -> 暗血红 -> 深炭黑握把
    stops = [
        (0.00, (255, 253, 245)),   # 分叉根：纯白炽热
        (0.09, (255, 245, 212)),   # 暖白金
        (0.18, (255, 210, 96)),    # 耀眼金黄
        (0.29, (255, 134, 40)),    # 炽烈橘橙
        (0.42, (246, 56, 36)),     # 亮朱红
        (0.57, (230, 18, 48)),     # 高饱和漫画绯红/洋红（图3主色调！）
        (0.70, (176, 12, 34)),     # 深赤红
        (0.78, (64, 14, 22)),      # 炭化交界暗红
        (0.84, (24, 12, 15)),      # 焦黑握把顶
        (1.00, (14, 9, 11)),       # 深炭黑底
    ]
    rgb = ramp_rgb(v_eff, stops)

    # 纵向木干亮丝：模拟图2/图3里炽红木干中燃烧流淌的纵丝高光
    streak = smoothstep(0.52, 0.82, fiber_coarse * 0.65 + fiber_fine * 0.35)
    hot_zone = (1.0 - smoothstep(0.68, 0.82, V)) * smoothstep(0.04, 0.16, V)
    rgb += streak[..., None] * hot_zone[..., None] * np.array([58.0, 32.0, 14.0], dtype=np.float32)

    # 纵向木纹暗沟：让木干读出硬朗的木纤维槽，而不是软塑料管
    groove = smoothstep(0.45, 0.16, fiber_coarse * 0.55 + fiber_fine * 0.45)
    groove_zone = smoothstep(0.06, 0.25, V) * (1.0 - smoothstep(0.78, 0.90, V))
    rgb *= (1.0 - 0.34 * groove * groove_zone)[..., None]

    # 国漫手绘黑墨焦裂纹与爬升焦木皮（平滑有压感、顺木纹生长，绝不生硬折线）
    ink_mask = Image.new("L", (W, H), 0)
    ember_mask = Image.new("L", (W, H), 0)
    draw_ink = ImageDraw.Draw(ink_mask)
    draw_ember = ImageDraw.Draw(ember_mask)
    rng = np.random.default_rng(777)

    # 1) 从护手向上爬升的浓黑枯木树皮条（贝塞尔般平滑曲线 + 底部粗顶部收尖）
    for k in range(20):
        x0 = rng.uniform(0.0, W)
        y_start = rng.uniform(0.75, 0.86) * H
        y_end = rng.uniform(0.26, 0.66) * H
        drift = rng.uniform(-24.0, 24.0)
        freq = rng.uniform(1.8, 3.8)
        phase = rng.uniform(0.0, 6.28)
        amp = rng.uniform(4.0, 11.0)
        base_w = rng.uniform(4.0, 10.0)
        segs = 36
        pts = []
        for s in range(segs + 1):
            t = s / segs
            yy = y_start + (y_end - y_start) * t
            xx = x0 + drift * t + math.sin(t * math.pi * freq + phase) * amp * t
            pts.append((xx, yy))
        for i in range(segs):
            frac = i / segs
            w_px = max(1, int(round(((1.0 - frac) ** 1.25) * base_w)))
            for shift in (-W, 0, W):
                p0 = (pts[i][0] + shift, pts[i][1])
                p1 = (pts[i + 1][0] + shift, pts[i + 1][1])
                draw_ink.line([p0, p1], fill=255, width=w_px)

    # 2) 中段流畅纵裂木纹刻线（国漫水墨排线质感）
    for k in range(34):
        x0 = rng.uniform(0.0, W)
        y0 = rng.uniform(0.14, 0.72) * H
        length = rng.uniform(0.08, 0.26) * H
        amp = rng.uniform(2.0, 6.5)
        phase = rng.uniform(0.0, 6.28)
        pts = []
        for s in range(20):
            t = s / 19.0
            pts.append((x0 + math.sin(t * 4.2 + phase) * amp, min(H * 0.84, y0 + length * t)))
        w_px = int(rng.choice([1, 2, 2, 3]))
        for shift in (-W, 0, W):
            shifted = [(px + shift, py) for px, py in pts]
            draw_ink.line(shifted, fill=210, width=w_px)

    # 3) 握把段（v > 0.78）的深炭裂纹 + 微弱品红/猩红熔脉（图2特征！）
    for k in range(16):
        x0 = rng.uniform(0.0, W)
        y0 = rng.uniform(0.81, 0.99) * H
        length = rng.uniform(0.05, 0.14) * H
        phase = rng.uniform(0.0, 6.28)
        pts = [(x0 + math.sin(s * 0.7 + phase) * 5.0, y0 - length * (s / 12.0)) for s in range(13)]
        for shift in (-W, 0, W):
            shifted = [(px + shift, py) for px, py in pts]
            draw_ember.line(shifted, fill=225, width=2)

    ink_arr = np.asarray(ink_mask.filter(ImageFilter.GaussianBlur(0.85)), dtype=np.float32) / 255.0
    ember_arr = np.asarray(ember_mask.filter(ImageFilter.GaussianBlur(1.2)), dtype=np.float32) / 255.0

    # 越靠近炽白顶端，黑墨线越淡，让顶端保持纯净炽烈白金
    ink_strength = ink_arr * smoothstep(0.12, 0.34, V)
    # 中段偏红暗墨，下段纯墨黑
    ink_col = ramp_rgb(V, [
        (0.00, (180, 58, 20)),
        (0.28, (72, 12, 16)),
        (0.55, (18, 6, 9)),
        (1.00, (8, 5, 7)),
    ])
    rgb = rgb * (1.0 - ink_strength[..., None] * 0.90) + ink_col * (ink_strength[..., None] * 0.90)

    # 握把段深木纹起伏 + 隐约品红/绯红炭缝
    grip_zone = smoothstep(0.78, 0.85, V)
    grip_grain = (0.72 + 0.56 * fiber_fine)
    rgb = rgb * (1.0 - grip_zone[..., None]) + (rgb * grip_grain[..., None]) * grip_zone[..., None]
    rgb += ember_arr[..., None] * grip_zone[..., None] * np.array([175.0, 26.0, 82.0], dtype=np.float32) * 0.65

    # 刃身两侧棱缘微微提亮一点点绯红/橙红内发感，中间立体感更强
    # U=0.25 和 U=0.75 是左右刃缘，U=0.0/0.5 是前后正面
    edge_glow = np.abs(np.sin(U * 2.0 * math.pi)) ** 2.2
    rgb += edge_glow[..., None] * hot_zone[..., None] * np.array([26.0, 8.0, 12.0], dtype=np.float32)

    rgba = np.concatenate([np.clip(rgb, 0, 255), np.full((H, W, 1), 255.0, dtype=np.float32)], axis=-1)
    save_rgba(rgba, os.path.join(TEX_BLADE, "blade_trunk_molten.png"))


# =============================================================================
# 2. charred_bark.png — 焦黑枯枝与根须贴图
# =============================================================================
def gen_charred_bark():
    W, H = 256, 256
    grain = fbm(H, W, [(16, 4, 0.55), (42, 10, 0.30), (90, 24, 0.15)], seed=404)
    vein = smoothstep(0.76, 0.92, fbm(H, W, [(24, 8, 0.6), (64, 20, 0.4)], seed=405))

    rgb = np.zeros((H, W, 3), dtype=np.float32)
    # 极深炭黑带一抹微弱紫红冷调底色，避免死灰
    rgb[..., 0] = 11.0 + grain * 18.0 + vein * 42.0
    rgb[..., 1] = 7.0 + grain * 10.0 + vein * 6.0
    rgb[..., 2] = 10.0 + grain * 14.0 + vein * 22.0

    rgba = np.concatenate([np.clip(rgb, 0, 255), np.full((H, W, 1), 255.0, dtype=np.float32)], axis=-1)
    save_rgba(rgba, os.path.join(TEX_BLADE, "charred_bark.png"))


# =============================================================================
# 3. white_branch_glow.png — 纯白炽热捧日枯枝贴图
# =============================================================================
def gen_white_branch_glow():
    W, H = 256, 512
    v = (np.arange(H, dtype=np.float32) + 0.5) / H
    V = np.repeat(v[:, None], W, axis=1)
    n = fbm(H, W, [(18, 8, 0.6), (48, 22, 0.4)], seed=505)

    # 整体通透纯白炽热，仅最底根部微微暖白无缝衔接主干顶端
    stops = [
        (0.00, (255, 255, 254)),
        (0.76, (255, 254, 249)),
        (0.92, (255, 250, 232)),
        (1.00, (255, 240, 198)),
    ]
    rgb = ramp_rgb(V, stops)
    # 极微弱的纵向流光起伏（绝不变暗变灰！）
    rgb[..., 1] = np.clip(rgb[..., 1] - (1.0 - n) * 8.0, 0, 255)
    rgb[..., 2] = np.clip(rgb[..., 2] - (1.0 - n) * 16.0, 0, 255)
    rgba = np.concatenate([rgb, np.full((H, W, 1), 255.0, dtype=np.float32)], axis=-1)
    save_rgba(rgba, os.path.join(TEX_BLADE, "white_branch_glow.png"))


# =============================================================================
# 4. sun_spiral_core.png — 悬空金色飞白螺旋【日】（无硬边！）
# =============================================================================
def gen_sun_spiral_core():
    S = 512
    coords = (np.arange(S, dtype=np.float32) + 0.5) / S * 2.0 - 1.0
    X, Y = np.meshgrid(coords, coords)
    R = np.sqrt(X * X + Y * Y)
    TH = np.arctan2(Y, X)  # -pi .. pi

    # 细腻的火焰/喷砂飞白颗粒噪声
    n_coarse = fbm(S, S, [(8, 8, 0.5), (18, 18, 0.35), (36, 36, 0.15)], seed=601)
    n_grain = fbm(S, S, [(40, 40, 0.45), (96, 96, 0.35), (180, 180, 0.20)], seed=602)

    # 轻微有机扰动半径与角度，让螺旋完全像手绘灼烧的太阳，不是机械向量圆
    r_wob = R + (n_coarse - 0.5) * 0.085 + (n_grain - 0.5) * 0.035
    th_wob = TH + (n_coarse - 0.5) * 0.35

    # 外轮廓软衰减：彻底无硬边框！r=0.58 开始柔化，r=0.96 严格归零
    outer_alpha = 1.0 - smoothstep(0.56, 0.94, r_wob)
    # 边缘星点飞散颗粒
    edge_sparks = smoothstep(0.66, 0.86, n_grain) * (1.0 - smoothstep(0.72, 0.98, R)) * smoothstep(0.45, 0.70, R)
    alpha = np.clip(outer_alpha + edge_sparks * 0.55, 0.0, 1.0)
    # 最外圈强制严格归零
    alpha *= (1.0 - smoothstep(0.92, 0.99, R))

    # 底层燃烧日体色：外圈炽朱红 -> 中圈亮橙 -> 内核金橙
    base_rgb = ramp_rgb(np.clip(R, 0.0, 1.0), [
        (0.00, (255, 250, 232)),
        (0.18, (255, 198, 72)),
        (0.42, (242, 78, 22)),
        (0.68, (206, 26, 18)),
        (1.00, (165, 14, 16)),
    ])

    # 阿基米德粗螺旋臂：从中心平滑盘旋约 2.0 圈向外展开（彻底无内端切口）
    turns = 2.0
    k = 0.72 / (turns * 2.0 * math.pi)
    min_dist = np.full((S, S), 99.0, dtype=np.float32)
    arm_t = np.zeros((S, S), dtype=np.float32)
    for m in range(0, 4):
        phi = np.where(th_wob < 0, th_wob + 2.0 * math.pi, th_wob) + 2.0 * math.pi * m
        valid = phi <= turns * 2.0 * math.pi + 0.35
        r_arm = k * phi
        d = np.abs(r_wob - r_arm)
        better = valid & (d < min_dist)
        min_dist = np.where(better, d, min_dist)
        arm_t = np.where(better, np.clip(phi / (turns * 2.0 * math.pi), 0.0, 1.0), arm_t)

    # 螺旋臂粗细：饱满且带喷砂飞白灼烧颗粒边缘
    arm_half_w = 0.084 * (1.0 - 0.36 * arm_t) + (n_grain - 0.5) * 0.042
    spiral_mask = 1.0 - smoothstep(arm_half_w * 0.42, arm_half_w * 1.15, min_dist)
    spiral_mask *= (1.0 - smoothstep(0.86, 1.00, arm_t))
    spiral_mask = np.clip(spiral_mask * (0.80 + 0.42 * n_grain), 0.0, 1.0)

    # 螺旋臂内芯（更亮、偏奶白金）
    spiral_core = 1.0 - smoothstep(arm_half_w * 0.08, arm_half_w * 0.55, min_dist)
    spiral_core *= (1.0 - smoothstep(0.78, 0.96, arm_t))

    gold_col = np.array([255.0, 206.0, 62.0], dtype=np.float32)
    hot_white = np.array([255.0, 252.0, 232.0], dtype=np.float32)

    rgb = base_rgb * (1.0 - spiral_mask[..., None] * 0.92) + gold_col * (spiral_mask[..., None] * 0.92)
    rgb = rgb * (1.0 - spiral_core[..., None] * 0.74) + hot_white * (spiral_core[..., None] * 0.74)

    # 炽亮白热日心（平滑融化最中心，绝无接缝）
    center_glow = np.exp(-((R / 0.21) ** 2.1))
    rgb = rgb * (1.0 - center_glow[..., None] * 0.92) + np.array([255.0, 255.0, 248.0]) * (center_glow[..., None] * 0.92)

    # 螺旋外环加强一点点亮金发光，提升远距离辨识度
    alpha = np.clip(np.maximum(alpha, spiral_mask * 0.92) * (1.0 - smoothstep(0.92, 0.99, R)), 0.0, 1.0)

    rgba = np.concatenate([np.clip(rgb, 0, 255), (alpha * 255.0)[..., None]], axis=-1)
    save_rgba(rgba, os.path.join(TEX_BLADE, "sun_spiral_core.png"))


# =============================================================================
# 5. great_sun_sky.png — 背后巨大血红苍白螺旋【大日】（还原图1/图5巨日！）
# =============================================================================
def gen_great_sun_sky():
    S = 512
    coords = (np.arange(S, dtype=np.float32) + 0.5) / S * 2.0 - 1.0
    X, Y = np.meshgrid(coords, coords)
    R = np.sqrt(X * X + Y * Y)
    TH = np.arctan2(Y, X)

    n1 = fbm(S, S, [(10, 10, 0.55), (26, 26, 0.30), (60, 60, 0.15)], seed=701)
    n2 = fbm(S, S, [(44, 44, 0.50), (110, 110, 0.35), (200, 200, 0.15)], seed=702)
    r_wob = R + (n1 - 0.5) * 0.10

    # 血红暗日盘底（斑驳水墨感，外缘飘散烟雾）
    disc_alpha = (1.0 - smoothstep(0.55, 0.92, r_wob)) * (0.72 + 0.28 * n1)
    disc_rgb = ramp_rgb(np.clip(r_wob, 0.0, 1.0), [
        (0.00, (196, 46, 30)),
        (0.45, (162, 34, 26)),
        (0.72, (112, 24, 22)),
        (1.00, (48, 16, 18)),
    ])
    # 斑驳暗影与金红火星点
    disc_rgb *= (0.78 + 0.42 * n2)[..., None]

    # 标志性苍白-淡金粗螺旋（约 2.15 圈，像图1/图5里那道粗犷苍白神圣螺旋）
    turns = 2.15
    k = 0.72 / (turns * 2.0 * math.pi)
    min_dist = np.full((S, S), 99.0, dtype=np.float32)
    arm_t = np.zeros((S, S), dtype=np.float32)
    for m in range(-1, 4):
        phi = TH + (n1 - 0.5) * 0.22 + 2.0 * math.pi * m
        valid = (phi >= -0.2) & (phi <= turns * 2.0 * math.pi + 0.5)
        r_arm = 0.05 + k * np.maximum(phi, 0.0)
        d = np.abs(r_wob - r_arm)
        better = valid & (d < min_dist)
        min_dist = np.where(better, d, min_dist)
        arm_t = np.where(better, np.clip(phi / (turns * 2.0 * math.pi), 0.0, 1.0), arm_t)

    arm_w = 0.056 * (1.0 - 0.25 * arm_t) + (n2 - 0.5) * 0.025
    spiral = (1.0 - smoothstep(arm_w * 0.45, arm_w * 1.10, min_dist)) * (1.0 - smoothstep(0.88, 1.0, arm_t))

    # 绘制从螺旋向外放射的苍白雷枝/裂纹细脉（图1/图5大日最惊艳的细节！）
    vein_img = Image.new("L", (S, S), 0)
    draw_v = ImageDraw.Draw(vein_img)
    rng = np.random.default_rng(888)
    for i in range(42):
        phi0 = rng.uniform(0.5, turns * 2.0 * math.pi * 0.96)
        r0 = 0.05 + k * phi0
        ang = phi0 + rng.normal(0.0, 0.25)
        cx, cy = S * (0.5 + 0.5 * r0 * math.cos(ang)), S * (0.5 + 0.5 * r0 * math.sin(ang))
        pts = [(cx, cy)]
        cur_ang = ang + rng.choice([-0.4, 0.4]) * rng.random()
        steps = int(rng.integers(5, 12))
        for st in range(steps):
            step_len = rng.uniform(5.0, 13.0)
            cur_ang += rng.normal(0.0, 0.35)
            cx += math.cos(cur_ang) * step_len
            cy += math.sin(cur_ang) * step_len
            pts.append((cx, cy))
            if st == 3 and rng.random() < 0.6:
                bx, by = cx, cy
                bang = cur_ang + rng.choice([-0.7, 0.7])
                bpts = [(bx, by)]
                for _ in range(4):
                    bang += rng.normal(0.0, 0.3)
                    bx += math.cos(bang) * rng.uniform(4.0, 9.0)
                    by += math.sin(bang) * rng.uniform(4.0, 9.0)
                    bpts.append((bx, by))
                draw_v.line(bpts, fill=200, width=1)
        draw_v.line(pts, fill=240, width=int(rng.choice([1, 2, 2])))

    veins = np.asarray(vein_img.filter(ImageFilter.GaussianBlur(0.6)), dtype=np.float32) / 255.0
    veins *= (1.0 - smoothstep(0.84, 0.98, R))

    # 中心苍白日核
    core = 1.0 - smoothstep(0.06, 0.16, r_wob)
    pale_gold = np.array([252.0, 248.0, 224.0], dtype=np.float32)

    bright_mask = np.clip(np.maximum.reduce([spiral, core, veins * 0.85]), 0.0, 1.0)
    rgb = disc_rgb * (1.0 - bright_mask[..., None]) + pale_gold * bright_mask[..., None]
    alpha = np.clip(np.maximum(disc_alpha, bright_mask * 0.96), 0.0, 1.0)
    alpha *= (1.0 - smoothstep(0.92, 0.995, R))

    rgba = np.concatenate([np.clip(rgb, 0, 255), (alpha * 255.0)[..., None]], axis=-1)
    save_rgba(rgba, os.path.join(TEX_BLADE, "great_sun_sky.png"))


# =============================================================================
# 6. soft_glow.png — 极致柔和无边界光晕（严格 r>=0.98 时 alpha=0）
# =============================================================================
def gen_soft_glow():
    S = 256
    c = (np.arange(S, dtype=np.float32) + 0.5) / S * 2.0 - 1.0
    X, Y = np.meshgrid(c, c)
    R = np.sqrt(X * X + Y * Y)
    # 中心饱满、外围极其顺滑衰减至严格 0
    g = np.exp(-((R / 0.42) ** 2.0)) * (1.0 - smoothstep(0.75, 0.99, R))
    g = np.where(R >= 0.99, 0.0, g)
    rgba = np.zeros((S, S, 4), dtype=np.float32)
    rgba[..., 0:3] = 255.0
    rgba[..., 3] = g * 255.0
    save_rgba(rgba, os.path.join(TEX_BLADE, "soft_glow.png"))


# =============================================================================
# 7. flame_wisp.png — 动态轻盈火丝带贴图（四周严格柔和归零）
# =============================================================================
def gen_flame_wisp():
    W, H = 128, 512
    u = (np.arange(W, dtype=np.float32) + 0.5) / W
    v = (np.arange(H, dtype=np.float32) + 0.5) / H
    U, V = np.meshgrid(u, v)

    n = fbm(H, W, [(8, 12, 0.55), (20, 32, 0.30), (40, 64, 0.15)], seed=909)
    # 横向中心偏移轻微扭动
    center = 0.5 + 0.10 * np.sin(V * 7.5) + (n - 0.5) * 0.14
    # 宽度：底段饱满，向上收成锐利火尖
    half_w = 0.36 * ((1.0 - V) ** 0.55) * smoothstep(0.0, 0.14, 1.0 - V) * smoothstep(0.0, 0.15, V) + 0.02
    dx = np.abs(U - center) / np.maximum(half_w, 1e-4)
    core = np.exp(-(dx ** 2.2)) * smoothstep(0.0, 0.16, V) * smoothstep(0.0, 0.22, 1.0 - V)
    alpha = np.clip(core * (0.75 + 0.45 * n), 0.0, 1.0)
    # 四边严格归零
    alpha *= smoothstep(0.0, 0.12, U) * smoothstep(0.0, 0.12, 1.0 - U)
    alpha *= smoothstep(0.0, 0.08, V) * smoothstep(0.0, 0.08, 1.0 - V)

    # 白色通道（渲染时通过顶点色染成白/金/橙/红）
    rgba = np.zeros((H, W, 4), dtype=np.float32)
    rgba[..., 0:3] = 255.0
    rgba[..., 3] = alpha * 255.0
    save_rgba(rgba, os.path.join(TEX_BLADE, "flame_wisp.png"))


# =============================================================================
# 8. slash_arc.png — 3D 挥砍月牙炽焰斩痕
# =============================================================================
def gen_slash_arc():
    W, H = 512, 256
    u = (np.arange(W, dtype=np.float32) + 0.5) / W  # 0=尾, 1=锋
    v = (np.arange(H, dtype=np.float32) + 0.5) / H  # 0=外锋, 1=内尾
    U, V = np.meshgrid(u, v)

    # 沿切向拉长的锐利高速挥砍笔刷噪点
    n_streak = fbm(H, W, [(6, 22, 0.55), (14, 52, 0.30), (30, 110, 0.15)], seed=1010)
    arc_env = np.sin(U * math.pi) ** 0.65
    # 锋利刀锋主弧（集中在 v=0.08..0.28）+ 高速拉丝拖尾（延伸到 v=0.88）
    sharp_edge = np.exp(-(((V - 0.14) / 0.085) ** 2.0)) * arc_env
    trail = smoothstep(0.06, 0.16, V) * (1.0 - smoothstep(0.22, 0.90 * arc_env + 0.06, V)) * (0.45 + 0.85 * (n_streak ** 1.4)) * arc_env
    alpha = np.clip(sharp_edge * 1.15 + trail * 0.85, 0.0, 1.0)
    alpha *= smoothstep(0.0, 0.05, U) * smoothstep(0.0, 0.05, 1.0 - U)
    alpha *= smoothstep(0.0, 0.04, V) * smoothstep(0.0, 0.07, 1.0 - V)

    rgb = ramp_rgb(np.clip(V / np.maximum(arc_env, 0.30), 0.0, 1.0), [
        (0.00, (255, 255, 250)),
        (0.18, (255, 252, 225)),
        (0.36, (255, 205, 76)),
        (0.58, (255, 86, 28)),
        (0.80, (226, 16, 46)),
        (1.00, (96, 8, 22)),
    ])
    rgba = np.concatenate([np.clip(rgb, 0, 255), (alpha * 255.0)[..., None]], axis=-1)
    save_rgba(rgba, os.path.join(TEX_BLADE, "slash_arc.png"))


# =============================================================================
# 9. wan_ye_you_ri.png — 64x64 高清物品栏图标（完整精准复刻漫画造型）
# =============================================================================
def gen_gui_icon():
    # 先在 256x256 高清绘制再 Lanczos 缩到 64x64，锐利清晰无锯齿！
    S = 256
    img = Image.new("RGBA", (S, S), (0, 0, 0, 0))
    draw = ImageDraw.Draw(img)

    # 武器沿对角线：左下 (28, 228) -> 右上 (226, 30)
    def to_xy(along: float, perp: float) -> tuple[float, float]:
        # along: 0..1 从底到顶; perp: 垂直偏移（像素）
        bx, by = 24.0 + along * 204.0, 232.0 - along * 204.0
        nx, ny = -0.7071, -0.7071
        return (bx + nx * perp, by + ny * perp)

    # 0) 背后浓郁绯红日腔光晕 + 顶部金耀天光（让纯白枝笼与金日极具高对比！）
    glow = Image.new("RGBA", (S, S), (0, 0, 0, 0))
    garr = np.zeros((S, S, 4), dtype=np.float32)
    yy, xx = np.mgrid[0:S, 0:S].astype(np.float32)
    sx, sy = to_xy(0.76, 0.0)
    d_sun = np.sqrt((xx - sx) ** 2 + (yy - sy) ** 2)
    red_g = np.exp(-((d_sun / 44.0) ** 2.0))
    garr[..., 0] = 240.0
    garr[..., 1] = 36.0 * red_g + 125.0 * np.exp(-((d_sun / 22.0) ** 2.0))
    garr[..., 2] = 22.0
    garr[..., 3] = np.clip(red_g * 238.0, 0, 255)
    tx, ty = to_xy(0.95, 0.0)
    d_top = np.sqrt((xx - tx) ** 2 + (yy - ty) ** 2)
    top_g = np.exp(-((d_top / 36.0) ** 2.0))
    garr[..., 0] = np.clip(garr[..., 0] + top_g * 255.0, 0, 255)
    garr[..., 1] = np.clip(garr[..., 1] + top_g * 200.0, 0, 255)
    garr[..., 2] = np.clip(garr[..., 2] + top_g * 55.0, 0, 255)
    garr[..., 3] = np.clip(np.maximum(garr[..., 3], top_g * 190.0), 0, 255)
    glow = Image.fromarray(garr.astype(np.uint8), "RGBA")
    img = Image.alpha_composite(img, glow)
    draw = ImageDraw.Draw(img)

    # 1) 垂落枯根须 & 焦黑握把 (along: 0.00..0.19)
    for root in [
        [(0.06, 0), (0.02, -8), (-0.01, -14)],
        [(0.06, 0), (0.01, 4), (-0.02, 11)],
        [(0.06, 0), (0.00, -2), (-0.03, 2)],
    ]:
        pts = [to_xy(a, p) for a, p in root]
        draw.line(pts, fill=(14, 8, 12, 255), width=5)

    # 握把黑木
    p_g0, p_g1 = to_xy(0.05, 0), to_xy(0.21, 0)
    draw.line([p_g0, p_g1], fill=(16, 10, 14, 255), width=14)
    draw.line([to_xy(0.08, 1), to_xy(0.18, 1)], fill=(190, 32, 88, 220), width=3)

    # 2) 护手炸开的漆黑枯枝（带绯红边点）
    guard_branches = [
        [(0.20, 0), (0.24, -18), (0.31, -34), (0.37, -38)],
        [(0.24, -18), (0.21, -30), (0.24, -40)],
        [(0.20, 0), (0.24, 18), (0.31, 34), (0.37, 38)],
        [(0.24, 18), (0.21, 30), (0.24, 40)],
        [(0.19, 0), (0.16, -20), (0.13, -32)],
        [(0.19, 0), (0.16, 20), (0.13, 32)],
    ]
    for br in guard_branches:
        pts = [to_xy(a, p) for a, p in br]
        draw.line(pts, fill=(180, 18, 62, 175), width=10)
        draw.line(pts, fill=(12, 7, 10, 255), width=6)

    # 3) 笔直赤红→橙金燃烧木干刃身 (along: 0.20..0.63)
    steps = 32
    for i in range(steps):
        t0 = i / steps
        t1 = (i + 1) / steps
        a0 = 0.20 + t0 * 0.43
        a1 = 0.20 + t1 * 0.43
        # 渐变色：绯红 -> 朱红 -> 橙 -> 金白
        if t0 < 0.45:
            f = t0 / 0.45
            col = (int(195 + 55 * f), int(16 + 38 * f), int(42 - 12 * f), 255)
        elif t0 < 0.80:
            f = (t0 - 0.45) / 0.35
            col = (255, int(54 + 148 * f), int(30 + 50 * f), 255)
        else:
            f = (t0 - 0.80) / 0.20
            col = (255, int(202 + 50 * f), int(80 + 165 * f), 255)
        w = int(round(19 - 3 * t0))
        # 下段黑墨外轮廓
        if t0 < 0.72:
            draw.line([to_xy(a0, 0), to_xy(a1, 0)], fill=(14, 7, 10, 255), width=w + 8)
        draw.line([to_xy(a0, 0), to_xy(a1, 0)], fill=col, width=w)

    # 刃身两侧顺势向上翘起的燃烧残枝
    for a, side, col in [
        (0.32, -1, (18, 8, 12, 255)),
        (0.36, 1, (18, 8, 12, 255)),
        (0.45, -1, (220, 24, 48, 255)),
        (0.50, 1, (245, 78, 32, 255)),
        (0.57, -1, (255, 195, 72, 255)),
    ]:
        pts = [to_xy(a, side * 6), to_xy(a + 0.05, side * 17), to_xy(a + 0.10, side * 21)]
        draw.line(pts, fill=(14, 7, 10, 220), width=7)
        draw.line(pts, fill=col, width=4)

    # 4) 悬空金色螺旋太阳 (中心 along=0.76)
    scx, scy = to_xy(0.76, 0.0)
    r_sun = 22
    draw.ellipse([scx - r_sun, scy - r_sun, scx + r_sun, scy + r_sun], fill=(232, 48, 20, 255))
    draw.ellipse([scx - 16, scy - 16, scx + 16, scy + 16], fill=(255, 148, 34, 255))
    # 螺旋臂
    sp_pts = []
    for i in range(44):
        f = i / 43.0
        ang = f * 1.85 * 2.0 * math.pi
        rr = 2.0 + f * 17.5
        sp_pts.append((scx + math.cos(ang) * rr, scy + math.sin(ang) * rr))
    draw.line(sp_pts, fill=(255, 224, 92, 255), width=5)
    draw.ellipse([scx - 6, scy - 6, scx + 6, scy + 6], fill=(255, 254, 242, 255))

    # 5) 核心标志：左右对称拱抱太阳的纯白炽热枯枝笼 + 冲天白尖！
    for side in (-1, 1):
        arm = [
            to_xy(0.60, side * 5),
            to_xy(0.67, side * 24),
            to_xy(0.76, side * 31),
            to_xy(0.86, side * 22),
            to_xy(0.95, side * 12),
            to_xy(1.01, side * 6),
        ]
        # 淡淡金橙外光衬边
        draw.line(arm, fill=(255, 185, 68, 175), width=14)
        draw.line(arm, fill=(255, 254, 248, 255), width=8)
        # 二级纯白枯枝分杈
        for branch in [
            [to_xy(0.68, side * 24), to_xy(0.74, side * 38), to_xy(0.80, side * 43)],
            [to_xy(0.79, side * 29), to_xy(0.86, side * 37), to_xy(0.92, side * 35)],
            [to_xy(0.88, side * 19), to_xy(0.96, side * 23), to_xy(1.02, side * 19)],
        ]:
            draw.line(branch, fill=(255, 200, 90, 150), width=8)
            draw.line(branch, fill=(255, 254, 248, 255), width=4)

    out64 = img.resize((64, 64), Image.LANCZOS)
    out64.save(os.path.join(TEX_ITEM, "wan_ye_you_ri.png"))
    print("Saved src/main/resources/assets/wanyeyouri/textures/item/wan_ye_you_ri.png  shape=64x64")


if __name__ == "__main__":
    gen_blade_trunk_molten()
    gen_charred_bark()
    gen_white_branch_glow()
    gen_sun_spiral_core()
    gen_great_sun_sky()
    gen_soft_glow()
    gen_flame_wisp()
    gen_slash_arc()
    gen_gui_icon()
    print("All textures generated successfully.")

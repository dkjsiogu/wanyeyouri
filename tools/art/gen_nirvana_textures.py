#!/usr/bin/env python3
"""
《日月同错》万业有日涅槃无枝 — v2.1 浓墨重彩·活体流火 高清贴图生成器。

严格对照 reference/ 下的 5 张原漫画参考图，深度强化国漫厚涂色彩浓度与流动火焰层次：
  1. blade_trunk_molten.png   (512x1024) : 深炭黑品红脉握把 → 高饱和浓洋红/绯红纵裂燃木 → 浓橙帝王金 → 炽白顶
  2. molten_flow_overlay.png  (256x512)  : 垂直无缝循环的动态沸焰流光膜（实时向上滚动！）
  3. charred_bark.png         (256x256)  : 漆黑焦炭枯枝皮（带浓郁品红炭缝高光）
  4. white_branch_glow.png    (256x512)  : 纯白炽热捧日枯枝（通体炽白，根部微金衔接）
  5. sun_spiral_core.png      (512x512)  : 万业之【日】浓郁版（深血红底 + 帝王炽金飞白螺旋 + 细微苍白日冕脉）
  6. great_sun_sky.png        (512x512)  : 背后巨大血红苍白雷枝螺旋【大日】（更浓血红 + 苍白雷脉）
  7. soft_glow.png            (256x256)  : 严格边界归零的柔和光晕贴图
  8. flame_wisp.png           (128x512)  : 锐利翻涌动态火焰带贴图
  9. slash_arc.png            (512x256)  : 3D 挥砍浓烈月牙炽焰斩痕
 10. ink_fleck.png            (64x64)    : 国漫飘散黑墨星屑贴图
 11. wan_ye_you_ri.png        (64x64)    : 浓色版高清物品栏图标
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
# 1. blade_trunk_molten.png — 浓烈高饱和国漫厚涂燃烧木干
# =============================================================================
def gen_blade_trunk_molten():
    W, H = 512, 1024
    u = (np.arange(W, dtype=np.float32) + 0.5) / W
    v = (np.arange(H, dtype=np.float32) + 0.5) / H
    U, V = np.meshgrid(u, v)

    fiber_coarse = fbm(H, W, [(16, 6, 0.55), (36, 12, 0.30), (72, 24, 0.15)], seed=101)
    fiber_fine = fbm(H, W, [(64, 18, 0.50), (140, 40, 0.35), (240, 70, 0.15)], seed=202)
    warp = (tile_noise(H, W, 12, 10, 303) - 0.5) * 0.075

    v_eff = np.clip(V + warp * smoothstep(0.02, 0.85, V) * (1.0 - smoothstep(0.75, 0.95, V)), 0.0, 1.0)

    # 极致浓郁的漫画图3/图2色彩梯度：
    # 炽白顶 → 滚烫帝王金 → 浓烈熔岩橘橙 → 炸裂血朱红 → 妖艳高饱和洋红/绯红 → 深血炭 → 漆黑柄
    stops = [
        (0.00, (255, 254, 246)),   # 分叉顶：纯白炽热
        (0.08, (255, 244, 198)),   # 暖炽白金
        (0.17, (255, 196, 46)),    # 浓烈帝王金
        (0.28, (255, 104, 14)),    # 滚烫深橘橙
        (0.41, (252, 26, 20)),     # 炸裂浓朱红
        (0.57, (238, 6, 52)),      # 极高饱和国漫洋红/绯红（图3最抓眼的妖艳浓赤！）
        (0.70, (172, 4, 34)),      # 深沉血红
        (0.77, (58, 6, 18)),       # 炭化暗血交界
        (0.83, (18, 6, 11)),       # 漆黑焦木握把
        (1.00, (10, 5, 8)),        # 极深墨黑底
    ]
    rgb = ramp_rgb(v_eff, stops)

    # 纵向炽热流火木纤维亮丝（橙金/品红亮筋，对比度更高！）
    streak = smoothstep(0.50, 0.80, fiber_coarse * 0.62 + fiber_fine * 0.38)
    hot_zone = (1.0 - smoothstep(0.68, 0.81, V)) * smoothstep(0.04, 0.16, V)
    # 下段偏妖红高光，上段偏浓金高光
    streak_col = ramp_rgb(V, [
        (0.00, (80, 72, 45)),
        (0.30, (75, 42, 8)),
        (0.62, (62, 10, 32)),
        (1.00, (30, 4, 16)),
    ])
    rgb += streak[..., None] * hot_zone[..., None] * streak_col

    # 纵向木刻暗沟（更浓郁的深赤/暗紫沟槽，绝不发灰发脏）
    groove = smoothstep(0.46, 0.14, fiber_coarse * 0.55 + fiber_fine * 0.45)
    groove_zone = smoothstep(0.06, 0.24, V) * (1.0 - smoothstep(0.78, 0.90, V))
    rgb[..., 0] *= (1.0 - 0.28 * groove * groove_zone)
    rgb[..., 1] *= (1.0 - 0.52 * groove * groove_zone)
    rgb[..., 2] *= (1.0 - 0.36 * groove * groove_zone)

    # 国漫浓黑水墨焦裂纹与爬升焦木皮
    ink_mask = Image.new("L", (W, H), 0)
    ember_mask = Image.new("L", (W, H), 0)
    draw_ink = ImageDraw.Draw(ink_mask)
    draw_ember = ImageDraw.Draw(ember_mask)
    rng = np.random.default_rng(777)

    for k in range(22):
        x0 = rng.uniform(0.0, W)
        y_start = rng.uniform(0.74, 0.86) * H
        y_end = rng.uniform(0.24, 0.65) * H
        drift = rng.uniform(-24.0, 24.0)
        freq = rng.uniform(1.8, 3.8)
        phase = rng.uniform(0.0, 6.28)
        amp = rng.uniform(4.0, 11.0)
        base_w = rng.uniform(5.0, 11.5)
        segs = 36
        pts = []
        for s in range(segs + 1):
            t = s / segs
            yy = y_start + (y_end - y_start) * t
            xx = x0 + drift * t + math.sin(t * math.pi * freq + phase) * amp * t
            pts.append((xx, yy))
        for i in range(segs):
            frac = i / segs
            w_px = max(1, int(round(((1.0 - frac) ** 1.2) * base_w)))
            for shift in (-W, 0, W):
                draw_ink.line([(pts[i][0] + shift, pts[i][1]), (pts[i + 1][0] + shift, pts[i + 1][1])], fill=255, width=w_px)

    for k in range(38):
        x0 = rng.uniform(0.0, W)
        y0 = rng.uniform(0.13, 0.72) * H
        length = rng.uniform(0.08, 0.28) * H
        amp = rng.uniform(2.0, 6.5)
        phase = rng.uniform(0.0, 6.28)
        pts = [(x0 + math.sin((s / 19.0) * 4.2 + phase) * amp, min(H * 0.84, y0 + length * (s / 19.0))) for s in range(20)]
        w_px = int(rng.choice([1, 2, 2, 3]))
        for shift in (-W, 0, W):
            draw_ink.line([(px + shift, py) for px, py in pts], fill=225, width=w_px)

    # 握把段（v > 0.78）更浓郁的品红/洋红熔脉（图2标志性妖光！）
    for k in range(20):
        x0 = rng.uniform(0.0, W)
        y0 = rng.uniform(0.80, 0.99) * H
        length = rng.uniform(0.05, 0.16) * H
        phase = rng.uniform(0.0, 6.28)
        pts = [(x0 + math.sin(s * 0.7 + phase) * 5.5, y0 - length * (s / 12.0)) for s in range(13)]
        for shift in (-W, 0, W):
            draw_ember.line([(px + shift, py) for px, py in pts], fill=245, width=3)

    ink_arr = np.asarray(ink_mask.filter(ImageFilter.GaussianBlur(0.8)), dtype=np.float32) / 255.0
    ember_arr = np.asarray(ember_mask.filter(ImageFilter.GaussianBlur(1.3)), dtype=np.float32) / 255.0

    ink_strength = ink_arr * smoothstep(0.12, 0.34, V)
    ink_col = ramp_rgb(V, [
        (0.00, (175, 42, 10)),
        (0.28, (54, 6, 10)),
        (0.55, (12, 3, 6)),
        (1.00, (5, 2, 4)),
    ])
    rgb = rgb * (1.0 - ink_strength[..., None] * 0.94) + ink_col * (ink_strength[..., None] * 0.94)

    grip_zone = smoothstep(0.77, 0.84, V)
    grip_grain = 0.70 + 0.56 * fiber_fine
    rgb = rgb * (1.0 - grip_zone[..., None]) + (rgb * grip_grain[..., None]) * grip_zone[..., None]
    rgb += ember_arr[..., None] * grip_zone[..., None] * np.array([245.0, 26.0, 118.0], dtype=np.float32) * 0.85

    # 左右刃缘加强霓虹洋红/亮橙边缘内发感
    edge_glow = np.abs(np.sin(U * 2.0 * math.pi)) ** 2.0
    rgb += edge_glow[..., None] * hot_zone[..., None] * np.array([42.0, 6.0, 24.0], dtype=np.float32)

    rgba = np.concatenate([np.clip(rgb, 0, 255), np.full((H, W, 1), 255.0, dtype=np.float32)], axis=-1)
    save_rgba(rgba, os.path.join(TEX_BLADE, "blade_trunk_molten.png"))


# =============================================================================
# 2. molten_flow_overlay.png — 无缝双周期滚动流火叠加膜（动态沸腾火焰！）
# =============================================================================
def gen_molten_flow_overlay():
    W, H = 256, 512
    # 沿纵轴高度拉长、无缝上下左右循环的丝绸状跃动烈焰流纹（更饱满炽热，动态滚烫感一目了然！）
    n1 = fbm(H, W, [(14, 3, 0.55), (28, 7, 0.30), (56, 14, 0.15)], seed=1201)
    n2 = fbm(H, W, [(22, 5, 0.55), (48, 12, 0.30), (92, 22, 0.15)], seed=1202)
    filaments = smoothstep(0.45, 0.82, n1 * 0.60 + n2 * 0.40)
    alpha = np.clip(filaments ** 1.15 * 0.98, 0.0, 1.0)

    rgba = np.zeros((H, W, 4), dtype=np.float32)
    rgba[..., 0:3] = 255.0
    rgba[..., 3] = alpha * 255.0
    save_rgba(rgba, os.path.join(TEX_BLADE, "molten_flow_overlay.png"))


# =============================================================================
# 3. charred_bark.png — 焦黑枯枝与根须（更深邃漆黑 + 浓品红炭缝）
# =============================================================================
def gen_charred_bark():
    W, H = 256, 256
    grain = fbm(H, W, [(16, 4, 0.55), (42, 10, 0.30), (90, 24, 0.15)], seed=404)
    vein = smoothstep(0.74, 0.90, fbm(H, W, [(24, 8, 0.6), (64, 20, 0.4)], seed=405))

    rgb = np.zeros((H, W, 3), dtype=np.float32)
    rgb[..., 0] = 8.0 + grain * 14.0 + vein * 92.0
    rgb[..., 1] = 4.0 + grain * 7.0 + vein * 8.0
    rgb[..., 2] = 8.0 + grain * 12.0 + vein * 48.0

    rgba = np.concatenate([np.clip(rgb, 0, 255), np.full((H, W, 1), 255.0, dtype=np.float32)], axis=-1)
    save_rgba(rgba, os.path.join(TEX_BLADE, "charred_bark.png"))


# =============================================================================
# 4. white_branch_glow.png — 纯白炽热捧日枯枝
# =============================================================================
def gen_white_branch_glow():
    W, H = 256, 512
    v = (np.arange(H, dtype=np.float32) + 0.5) / H
    V = np.repeat(v[:, None], W, axis=1)
    n = fbm(H, W, [(18, 8, 0.6), (48, 22, 0.4)], seed=505)

    stops = [
        (0.00, (255, 255, 254)),
        (0.76, (255, 254, 248)),
        (0.92, (255, 248, 224)),
        (1.00, (255, 232, 178)),
    ]
    rgb = ramp_rgb(V, stops)
    rgb[..., 1] = np.clip(rgb[..., 1] - (1.0 - n) * 6.0, 0, 255)
    rgb[..., 2] = np.clip(rgb[..., 2] - (1.0 - n) * 14.0, 0, 255)
    rgba = np.concatenate([rgb, np.full((H, W, 1), 255.0, dtype=np.float32)], axis=-1)
    save_rgba(rgba, os.path.join(TEX_BLADE, "white_branch_glow.png"))


# =============================================================================
# 5. sun_spiral_core.png — 万业之【日】浓郁加强版（深血红底 + 帝王金飞白螺旋 + 细微苍白雷脉！）
# =============================================================================
def gen_sun_spiral_core():
    S = 512
    coords = (np.arange(S, dtype=np.float32) + 0.5) / S * 2.0 - 1.0
    X, Y = np.meshgrid(coords, coords)
    R = np.sqrt(X * X + Y * Y)
    TH = np.arctan2(Y, X)

    n_coarse = fbm(S, S, [(8, 8, 0.5), (18, 18, 0.35), (36, 36, 0.15)], seed=601)
    n_grain = fbm(S, S, [(40, 40, 0.45), (96, 96, 0.35), (180, 180, 0.20)], seed=602)

    r_wob = R + (n_coarse - 0.5) * 0.08 + (n_grain - 0.5) * 0.035
    th_wob = TH + (n_coarse - 0.5) * 0.32

    outer_alpha = 1.0 - smoothstep(0.68, 0.95, r_wob)
    edge_sparks = smoothstep(0.56, 0.82, n_grain) * (1.0 - smoothstep(0.76, 0.99, R)) * smoothstep(0.48, 0.74, R)
    alpha = np.clip(outer_alpha + edge_sparks * 0.78, 0.0, 1.0)
    alpha *= (1.0 - smoothstep(0.93, 0.995, R))

    # 极高饱和深血红 → 炙热朱红底层日体（与浓金螺旋形成最强漫画冷暖/明暗碰撞！）
    base_rgb = ramp_rgb(np.clip(R, 0.0, 1.0), [
        (0.00, (255, 252, 232)),
        (0.16, (255, 190, 32)),
        (0.36, (216, 22, 8)),
        (0.66, (176, 8, 10)),
        (0.86, (242, 88, 10)),
        (1.00, (255, 152, 16)),
    ])

    # 饱满粗壮 2.20 圈厚涂帝王金飞白螺旋（直抵日轮外缘 r≈0.83，还原图1/图3/图5万业之【日】！）
    turns = 2.20
    k = 0.83 / (turns * 2.0 * math.pi)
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

    arm_half_w = 0.104 * (1.0 - 0.24 * arm_t) + (n_grain - 0.5) * 0.052
    spiral_mask = 1.0 - smoothstep(arm_half_w * 0.36, arm_half_w * 1.15, min_dist)
    spiral_mask *= (1.0 - smoothstep(0.91, 1.00, arm_t))
    # 颗粒感飞白焦炎笔触
    spiral_mask = np.clip(spiral_mask * (0.78 + 0.50 * n_grain), 0.0, 1.0)

    spiral_core = 1.0 - smoothstep(arm_half_w * 0.05, arm_half_w * 0.50, min_dist)
    spiral_core *= (1.0 - smoothstep(0.76, 0.96, arm_t))

    # 万业专属日轮细节：沿螺旋臂微弱放射的细碎金白雷枝脉络（呼应背后大日！）
    vein_img = Image.new("L", (S, S), 0)
    dv = ImageDraw.Draw(vein_img)
    rng = np.random.default_rng(666)
    for _ in range(34):
        phi0 = rng.uniform(1.0, turns * 2.0 * math.pi * 0.95)
        r0 = k * phi0
        ang = phi0 + rng.normal(0.0, 0.22)
        cx, cy = S * (0.5 + 0.5 * r0 * math.cos(ang)), S * (0.5 + 0.5 * r0 * math.sin(ang))
        pts = [(cx, cy)]
        cang = ang + rng.choice([-0.55, 0.55])
        for _ in range(int(rng.integers(4, 9))):
            cang += rng.normal(0.0, 0.36)
            cx += math.cos(cang) * rng.uniform(4.5, 10.0)
            cy += math.sin(cang) * rng.uniform(4.5, 10.0)
            pts.append((cx, cy))
        dv.line(pts, fill=220, width=1)
    veins = (np.asarray(vein_img.filter(ImageFilter.GaussianBlur(0.5)), dtype=np.float32) / 255.0) * (1.0 - smoothstep(0.80, 0.96, R))

    # 浓郁帝王炽金外臂（外缘转浓橘金）+ 奶白金炽芯
    gold_outer = ramp_rgb(arm_t, [
        (0.00, (255, 224, 72)),
        (0.55, (255, 186, 20)),
        (1.00, (255, 134, 12)),
    ])
    hot_white = np.array([255.0, 250.0, 224.0], dtype=np.float32)

    rgb = base_rgb * (1.0 - spiral_mask[..., None] * 0.96) + gold_outer * (spiral_mask[..., None] * 0.96)
    rgb = rgb * (1.0 - spiral_core[..., None] * 0.72) + hot_white * (spiral_core[..., None] * 0.72)
    rgb = rgb * (1.0 - veins[..., None] * 0.58) + hot_white * (veins[..., None] * 0.58)

    # 耀眼炽白日心
    center_glow = np.exp(-((R / 0.21) ** 2.1))
    rgb = rgb * (1.0 - center_glow[..., None] * 0.94) + np.array([255.0, 255.0, 246.0]) * (center_glow[..., None] * 0.94)

    alpha = np.clip(np.maximum(alpha, np.maximum(spiral_mask * 0.95, veins * 0.6)) * (1.0 - smoothstep(0.92, 0.99, R)), 0.0, 1.0)

    rgba = np.concatenate([np.clip(rgb, 0, 255), (alpha * 255.0)[..., None]], axis=-1)
    save_rgba(rgba, os.path.join(TEX_BLADE, "sun_spiral_core.png"))


# =============================================================================
# 6. great_sun_sky.png — 背后巨大血红苍白雷枝【大日】（更浓烈深血红 + 耀眼苍白雷枝！）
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

    disc_alpha = (1.0 - smoothstep(0.56, 0.92, r_wob)) * (0.76 + 0.24 * n1)
    disc_rgb = ramp_rgb(np.clip(r_wob, 0.0, 1.0), [
        (0.00, (218, 28, 18)),
        (0.45, (176, 18, 18)),
        (0.72, (118, 12, 16)),
        (1.00, (44, 8, 12)),
    ])
    disc_rgb *= (0.76 + 0.44 * n2)[..., None]

    turns = 2.15
    k = 0.72 / (turns * 2.0 * math.pi)
    min_dist = np.full((S, S), 99.0, dtype=np.float32)
    arm_t = np.zeros((S, S), dtype=np.float32)
    for m in range(0, 4):
        phi = np.where(TH < 0, TH + 2.0 * math.pi, TH) + (n1 - 0.5) * 0.22 + 2.0 * math.pi * m
        valid = phi <= turns * 2.0 * math.pi + 0.45
        r_arm = k * phi
        d = np.abs(r_wob - r_arm)
        better = valid & (d < min_dist)
        min_dist = np.where(better, d, min_dist)
        arm_t = np.where(better, np.clip(phi / (turns * 2.0 * math.pi), 0.0, 1.0), arm_t)

    arm_w = 0.058 * (1.0 - 0.24 * arm_t) + (n2 - 0.5) * 0.024
    spiral = (1.0 - smoothstep(arm_w * 0.44, arm_w * 1.08, min_dist)) * (1.0 - smoothstep(0.89, 1.0, arm_t))

    vein_img = Image.new("L", (S, S), 0)
    draw_v = ImageDraw.Draw(vein_img)
    rng = np.random.default_rng(888)
    for i in range(48):
        phi0 = rng.uniform(0.6, turns * 2.0 * math.pi * 0.96)
        r0 = k * phi0
        ang = phi0 + rng.normal(0.0, 0.22)
        cx, cy = S * (0.5 + 0.5 * r0 * math.cos(ang)), S * (0.5 + 0.5 * r0 * math.sin(ang))
        pts = [(cx, cy)]
        cur_ang = ang + rng.choice([-0.4, 0.4]) * rng.random()
        steps = int(rng.integers(5, 13))
        for st in range(steps):
            step_len = rng.uniform(5.0, 13.5)
            cur_ang += rng.normal(0.0, 0.34)
            cx += math.cos(cur_ang) * step_len
            cy += math.sin(cur_ang) * step_len
            pts.append((cx, cy))
            if st == 3 and rng.random() < 0.65:
                bx, by = cx, cy
                bang = cur_ang + rng.choice([-0.7, 0.7])
                bpts = [(bx, by)]
                for _ in range(4):
                    bang += rng.normal(0.0, 0.3)
                    bx += math.cos(bang) * rng.uniform(4.5, 9.5)
                    by += math.sin(bang) * rng.uniform(4.5, 9.5)
                    bpts.append((bx, by))
                draw_v.line(bpts, fill=215, width=1)
        draw_v.line(pts, fill=248, width=int(rng.choice([1, 2, 2])))

    veins = np.asarray(vein_img.filter(ImageFilter.GaussianBlur(0.55)), dtype=np.float32) / 255.0
    veins *= (1.0 - smoothstep(0.85, 0.98, R))

    core = 1.0 - smoothstep(0.07, 0.17, r_wob)
    pale_gold = np.array([254.0, 249.0, 222.0], dtype=np.float32)

    bright_mask = np.clip(np.maximum.reduce([spiral, core, veins * 0.88]), 0.0, 1.0)
    rgb = disc_rgb * (1.0 - bright_mask[..., None]) + pale_gold * bright_mask[..., None]
    alpha = np.clip(np.maximum(disc_alpha, bright_mask * 0.98), 0.0, 1.0)
    alpha *= (1.0 - smoothstep(0.92, 0.995, R))

    rgba = np.concatenate([np.clip(rgb, 0, 255), (alpha * 255.0)[..., None]], axis=-1)
    save_rgba(rgba, os.path.join(TEX_BLADE, "great_sun_sky.png"))


# =============================================================================
# 7. soft_glow.png
# =============================================================================
def gen_soft_glow():
    S = 256
    c = (np.arange(S, dtype=np.float32) + 0.5) / S * 2.0 - 1.0
    X, Y = np.meshgrid(c, c)
    R = np.sqrt(X * X + Y * Y)
    g = np.exp(-((R / 0.43) ** 2.0)) * (1.0 - smoothstep(0.74, 0.99, R))
    g = np.where(R >= 0.99, 0.0, g)
    rgba = np.zeros((S, S, 4), dtype=np.float32)
    rgba[..., 0:3] = 255.0
    rgba[..., 3] = g * 255.0
    save_rgba(rgba, os.path.join(TEX_BLADE, "soft_glow.png"))


# =============================================================================
# 8. flame_wisp.png — 更锐利有枝火动态感的火焰舌带贴图
# =============================================================================
def gen_flame_wisp():
    W, H = 128, 512
    u = (np.arange(W, dtype=np.float32) + 0.5) / W
    v = (np.arange(H, dtype=np.float32) + 0.5) / H
    U, V = np.meshgrid(u, v)

    n = fbm(H, W, [(8, 12, 0.55), (20, 32, 0.30), (40, 64, 0.15)], seed=909)
    center = 0.5 + 0.11 * np.sin(V * 8.0) + (n - 0.5) * 0.14
    half_w = 0.34 * ((1.0 - V) ** 0.62) * smoothstep(0.0, 0.12, 1.0 - V) * smoothstep(0.0, 0.14, V) + 0.018
    dx = np.abs(U - center) / np.maximum(half_w, 1e-4)
    core = np.exp(-(dx ** 2.0)) * smoothstep(0.0, 0.14, V) * smoothstep(0.0, 0.20, 1.0 - V)
    alpha = np.clip(core * (0.78 + 0.45 * n), 0.0, 1.0)
    alpha *= smoothstep(0.0, 0.10, U) * smoothstep(0.0, 0.10, 1.0 - U)
    alpha *= smoothstep(0.0, 0.07, V) * smoothstep(0.0, 0.07, 1.0 - V)

    rgba = np.zeros((H, W, 4), dtype=np.float32)
    rgba[..., 0:3] = 255.0
    rgba[..., 3] = alpha * 255.0
    save_rgba(rgba, os.path.join(TEX_BLADE, "flame_wisp.png"))


# =============================================================================
# 9. slash_arc.png — 更浓烈的国漫炽焰斩痕
# =============================================================================
def gen_slash_arc():
    W, H = 512, 256
    u = (np.arange(W, dtype=np.float32) + 0.5) / W
    v = (np.arange(H, dtype=np.float32) + 0.5) / H
    U, V = np.meshgrid(u, v)

    n_streak = fbm(H, W, [(6, 22, 0.55), (14, 52, 0.30), (30, 110, 0.15)], seed=1010)
    arc_env = np.sin(U * math.pi) ** 0.65
    sharp_edge = np.exp(-(((V - 0.14) / 0.085) ** 2.0)) * arc_env
    trail = smoothstep(0.05, 0.15, V) * (1.0 - smoothstep(0.22, 0.92 * arc_env + 0.06, V)) * (0.50 + 0.85 * (n_streak ** 1.3)) * arc_env
    alpha = np.clip(sharp_edge * 1.2 + trail * 0.90, 0.0, 1.0)
    alpha *= smoothstep(0.0, 0.05, U) * smoothstep(0.0, 0.05, 1.0 - U)
    alpha *= smoothstep(0.0, 0.04, V) * smoothstep(0.0, 0.07, 1.0 - V)

    rgb = ramp_rgb(np.clip(V / np.maximum(arc_env, 0.30), 0.0, 1.0), [
        (0.00, (255, 255, 250)),
        (0.18, (255, 244, 192)),
        (0.36, (255, 186, 36)),
        (0.56, (255, 58, 18)),
        (0.78, (226, 6, 48)),
        (1.00, (92, 4, 18)),
    ])
    rgba = np.concatenate([np.clip(rgb, 0, 255), (alpha * 255.0)[..., None]], axis=-1)
    save_rgba(rgba, os.path.join(TEX_BLADE, "slash_arc.png"))


# =============================================================================
# 10. ink_fleck.png — 飘散国漫水墨星屑贴图（64x64）
# =============================================================================
def gen_ink_fleck():
    S = 64
    c = (np.arange(S, dtype=np.float32) + 0.5) / S * 2.0 - 1.0
    X, Y = np.meshgrid(c, c)
    n = fbm(S, S, [(4, 4, 0.6), (10, 10, 0.4)], seed=1313)
    R = np.sqrt((X * 1.15) ** 2 + (Y * 0.85) ** 2) + (n - 0.5) * 0.45
    alpha = 1.0 - smoothstep(0.45, 0.85, R)
    alpha *= (1.0 - smoothstep(0.85, 0.98, np.sqrt(X * X + Y * Y)))
    rgba = np.zeros((S, S, 4), dtype=np.float32)
    rgba[..., 0] = 14.0
    rgba[..., 1] = 5.0
    rgba[..., 2] = 9.0
    rgba[..., 3] = alpha * 245.0
    save_rgba(rgba, os.path.join(TEX_BLADE, "ink_fleck.png"))


# =============================================================================
# 11. wan_ye_you_ri.png — 64x64 浓色版高清物品栏图标
# =============================================================================
def gen_gui_icon():
    S = 256
    img = Image.new("RGBA", (S, S), (0, 0, 0, 0))

    def to_xy(along: float, perp: float) -> tuple[float, float]:
        bx, by = 24.0 + along * 204.0, 232.0 - along * 204.0
        nx, ny = -0.7071, -0.7071
        return (bx + nx * perp, by + ny * perp)

    glow = Image.new("RGBA", (S, S), (0, 0, 0, 0))
    garr = np.zeros((S, S, 4), dtype=np.float32)
    yy, xx = np.mgrid[0:S, 0:S].astype(np.float32)
    sx, sy = to_xy(0.76, 0.0)
    d_sun = np.sqrt((xx - sx) ** 2 + (yy - sy) ** 2)
    red_g = np.exp(-((d_sun / 46.0) ** 2.0))
    garr[..., 0] = 248.0
    garr[..., 1] = 24.0 * red_g + 128.0 * np.exp(-((d_sun / 22.0) ** 2.0))
    garr[..., 2] = 20.0
    garr[..., 3] = np.clip(red_g * 248.0, 0, 255)
    # 刃身浓郁洋红侧晕
    mx, my = to_xy(0.42, 0.0)
    d_mid = np.sqrt((xx - mx) ** 2 + (yy - my) ** 2)
    mid_g = np.exp(-((d_mid / 34.0) ** 2.0))
    garr[..., 0] = np.clip(garr[..., 0] + mid_g * 240.0, 0, 255)
    garr[..., 2] = np.clip(garr[..., 2] + mid_g * 70.0, 0, 255)
    garr[..., 3] = np.clip(np.maximum(garr[..., 3], mid_g * 135.0), 0, 255)
    # 顶部帝王金耀天光
    tx, ty = to_xy(0.95, 0.0)
    d_top = np.sqrt((xx - tx) ** 2 + (yy - ty) ** 2)
    top_g = np.exp(-((d_top / 38.0) ** 2.0))
    garr[..., 0] = np.clip(garr[..., 0] + top_g * 255.0, 0, 255)
    garr[..., 1] = np.clip(garr[..., 1] + top_g * 195.0, 0, 255)
    garr[..., 2] = np.clip(garr[..., 2] + top_g * 32.0, 0, 255)
    garr[..., 3] = np.clip(np.maximum(garr[..., 3], top_g * 210.0), 0, 255)
    img = Image.alpha_composite(img, Image.fromarray(garr.astype(np.uint8), "RGBA"))
    draw = ImageDraw.Draw(img)

    for root in [
        [(0.06, 0), (0.02, -8), (-0.01, -14)],
        [(0.06, 0), (0.01, 4), (-0.02, 11)],
        [(0.06, 0), (0.00, -2), (-0.03, 2)],
    ]:
        draw.line([to_xy(a, p) for a, p in root], fill=(10, 5, 8, 255), width=5)

    draw.line([to_xy(0.05, 0), to_xy(0.21, 0)], fill=(12, 6, 10, 255), width=14)
    draw.line([to_xy(0.08, 1), to_xy(0.18, 1)], fill=(238, 26, 108, 245), width=4)

    for br in [
        [(0.20, 0), (0.24, -18), (0.31, -34), (0.37, -38)],
        [(0.24, -18), (0.21, -30), (0.24, -40)],
        [(0.20, 0), (0.24, 18), (0.31, 34), (0.37, 38)],
        [(0.24, 18), (0.21, 30), (0.24, 40)],
        [(0.19, 0), (0.16, -20), (0.13, -32)],
        [(0.19, 0), (0.16, 20), (0.13, 32)],
    ]:
        pts = [to_xy(a, p) for a, p in br]
        draw.line(pts, fill=(220, 12, 74, 200), width=11)
        draw.line(pts, fill=(10, 5, 8, 255), width=6)

    steps = 32
    for i in range(steps):
        t0 = i / steps
        t1 = (i + 1) / steps
        a0 = 0.20 + t0 * 0.43
        a1 = 0.20 + t1 * 0.43
        if t0 < 0.45:
            f = t0 / 0.45
            col = (int(215 + 40 * f), int(8 + 26 * f), int(54 - 36 * f), 255)
        elif t0 < 0.80:
            f = (t0 - 0.45) / 0.35
            col = (255, int(34 + 162 * f), int(18 + 26 * f), 255)
        else:
            f = (t0 - 0.80) / 0.20
            col = (255, int(196 + 56 * f), int(44 + 202 * f), 255)
        w = int(round(19 - 3 * t0))
        if t0 < 0.72:
            draw.line([to_xy(a0, 0), to_xy(a1, 0)], fill=(10, 4, 8, 255), width=w + 8)
        draw.line([to_xy(a0, 0), to_xy(a1, 0)], fill=col, width=w)

    for a, side, col in [
        (0.32, -1, (14, 5, 10, 255)),
        (0.36, 1, (14, 5, 10, 255)),
        (0.45, -1, (238, 10, 52, 255)),
        (0.50, 1, (255, 68, 16, 255)),
        (0.57, -1, (255, 192, 38, 255)),
    ]:
        pts = [to_xy(a, side * 6), to_xy(a + 0.05, side * 17), to_xy(a + 0.10, side * 21)]
        draw.line(pts, fill=(10, 4, 8, 225), width=7)
        draw.line(pts, fill=col, width=4)

    scx, scy = to_xy(0.76, 0.0)
    r_sun = 23
    draw.ellipse([scx - r_sun, scy - r_sun, scx + r_sun, scy + r_sun], fill=(210, 18, 12, 255))
    draw.ellipse([scx - 16, scy - 16, scx + 16, scy + 16], fill=(255, 118, 18, 255))
    sp_pts = []
    for i in range(46):
        f = i / 45.0
        ang = f * 2.0 * 2.0 * math.pi
        rr = 2.0 + f * 18.0
        sp_pts.append((scx + math.cos(ang) * rr, scy + math.sin(ang) * rr))
    draw.line(sp_pts, fill=(255, 206, 44, 255), width=5)
    draw.ellipse([scx - 6, scy - 6, scx + 6, scy + 6], fill=(255, 254, 242, 255))

    for side in (-1, 1):
        arm = [
            to_xy(0.60, side * 5),
            to_xy(0.67, side * 24),
            to_xy(0.76, side * 31),
            to_xy(0.86, side * 22),
            to_xy(0.95, side * 12),
            to_xy(1.01, side * 6),
        ]
        draw.line(arm, fill=(255, 140, 28, 195), width=15)
        draw.line(arm, fill=(255, 254, 248, 255), width=8)
        for branch in [
            [to_xy(0.68, side * 24), to_xy(0.74, side * 38), to_xy(0.80, side * 43)],
            [to_xy(0.79, side * 29), to_xy(0.86, side * 37), to_xy(0.92, side * 35)],
            [to_xy(0.88, side * 19), to_xy(0.96, side * 23), to_xy(1.02, side * 19)],
        ]:
            draw.line(branch, fill=(255, 158, 38, 175), width=8)
            draw.line(branch, fill=(255, 254, 248, 255), width=4)

    img.resize((64, 64), Image.LANCZOS).save(os.path.join(TEX_ITEM, "wan_ye_you_ri.png"))
    print("Saved src/main/resources/assets/wanyeyouri/textures/item/wan_ye_you_ri.png  shape=64x64")


if __name__ == "__main__":
    gen_blade_trunk_molten()
    gen_molten_flow_overlay()
    gen_charred_bark()
    gen_white_branch_glow()
    gen_sun_spiral_core()
    gen_great_sun_sky()
    gen_soft_glow()
    gen_flame_wisp()
    gen_slash_arc()
    gen_ink_fleck()
    gen_gui_icon()
    print("All v2.1 vivid textures generated successfully.")

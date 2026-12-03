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
TEX_PARTICLE = os.path.join(ROOT, "src/main/resources/assets/wanyeyouri/textures/particle")
os.makedirs(TEX_BLADE, exist_ok=True)
os.makedirs(TEX_PARTICLE, exist_ok=True)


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
    # 升级为 1024x1024 超清血红焦墨螺旋【大日】+ 有机分形苍白雷枝放射（彻底告别生硬直棍！）
    S = 1024
    coords = (np.arange(S, dtype=np.float32) + 0.5) / S * 2.0 - 1.0
    X, Y = np.meshgrid(coords, coords)
    R = np.sqrt(X * X + Y * Y)
    TH = np.arctan2(Y, X)

    n1 = fbm(S, S, [(12, 12, 0.55), (30, 30, 0.30), (68, 68, 0.15)], seed=701)
    n2 = fbm(S, S, [(48, 48, 0.50), (120, 120, 0.35), (220, 220, 0.15)], seed=702)
    r_wob = R + (n1 - 0.5) * 0.085

    # 日体占半径 0..0.68，外围 0.68..0.97 留给有机弯曲分叉的苍白雷枝与墨烟边缘！
    disc_r = r_wob / 0.72
    disc_alpha = (1.0 - smoothstep(0.66, 0.96, disc_r)) * (0.82 + 0.18 * n1)
    disc_rgb = ramp_rgb(np.clip(disc_r, 0.0, 1.0), [
        (0.00, (206, 20, 16)),
        (0.46, (162, 14, 16)),
        (0.72, (92, 8, 14)),
        (0.86, (20, 5, 10)),
        (1.00, (10, 4, 8)),
    ])
    disc_rgb *= (0.72 + 0.48 * n2)[..., None]

    turns = 2.15
    k = 0.52 / (turns * 2.0 * math.pi)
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

    arm_w = 0.042 * (1.0 - 0.24 * arm_t) + (n2 - 0.5) * 0.017
    spiral = (1.0 - smoothstep(arm_w * 0.42, arm_w * 1.08, min_dist)) * (1.0 - smoothstep(0.89, 1.0, arm_t))

    # 递归绘制精致有机分形苍白雷枝：内部缠绕脉络 + 冲出日轮边缘的 22 股蜿蜒细杈雷枝！
    vein_img = Image.new("L", (S, S), 0)
    draw_v = ImageDraw.Draw(vein_img)
    rng = np.random.default_rng(888)

    def draw_lightning_branch(cx, cy, ang, steps, seg_len, width_px, depth, brightness):
        pts = [(cx, cy)]
        cur_ang = ang
        for st in range(steps):
            t = st / max(1, steps - 1)
            cur_ang += rng.normal(0.0, 0.24)
            step = seg_len * (1.0 - 0.35 * t) * rng.uniform(0.75, 1.25)
            nx = cx + math.cos(cur_ang) * step
            ny = cy + math.sin(cur_ang) * step
            w_cur = max(1, int(round(width_px * (1.0 - 0.72 * t))))
            draw_v.line([(cx, cy), (nx, ny)], fill=int(brightness * (1.0 - 0.25 * t)), width=w_cur)
            if depth > 0 and st >= 2 and st < steps - 1 and rng.random() < 0.42:
                fork_ang = cur_ang + rng.choice([-1.0, 1.0]) * rng.uniform(0.35, 0.78)
                draw_lightning_branch(nx, ny, fork_ang, max(4, steps - st - 1), seg_len * 0.78,
                                      max(1.0, width_px * 0.55), depth - 1, int(brightness * 0.88))
            cx, cy = nx, ny
            pts.append((cx, cy))

    # 1) 内部贯穿螺旋的精细雷脉
    for _ in range(44):
        phi0 = rng.uniform(0.6, turns * 2.0 * math.pi * 0.96)
        r0 = k * phi0
        ang = phi0 + rng.normal(0.0, 0.25)
        cx, cy = S * (0.5 + 0.5 * r0 * math.cos(ang)), S * (0.5 + 0.5 * r0 * math.sin(ang))
        draw_lightning_branch(cx, cy, ang + rng.choice([-0.45, 0.45]), int(rng.integers(7, 13)), 11.0, 2.4, 1, 245)

    # 2) 从最外圈螺旋破体而出、撕裂天穹的 22 股有机分形苍白雷枝（精准还原图1/图5！）
    for i in range(22):
        ang = (2.0 * math.pi * i / 22.0) + rng.uniform(-0.14, 0.14)
        r0 = rng.uniform(0.46, 0.54)
        cx, cy = S * (0.5 + 0.5 * r0 * math.cos(ang)), S * (0.5 + 0.5 * r0 * math.sin(ang))
        long_ray = (i % 2 == 0)
        draw_lightning_branch(
            cx, cy, ang + rng.uniform(-0.22, 0.22),
            int(rng.integers(12, 18)) if long_ray else int(rng.integers(8, 13)),
            14.5 if long_ray else 11.5,
            4.8 if long_ray else 3.0,
            2 if long_ray else 1,
            252
        )

    veins = np.asarray(vein_img.filter(ImageFilter.GaussianBlur(0.8)), dtype=np.float32) / 255.0
    veins *= (1.0 - smoothstep(0.88, 0.985, R))

    core = 1.0 - smoothstep(0.055, 0.13, r_wob)
    pale_gold = np.array([254.0, 248.0, 218.0], dtype=np.float32)

    bright_mask = np.clip(np.maximum.reduce([spiral, core, veins * 0.92]), 0.0, 1.0)
    rgb = disc_rgb * (1.0 - bright_mask[..., None]) + pale_gold * bright_mask[..., None]
    alpha = np.clip(np.maximum(disc_alpha, bright_mask * 0.98), 0.0, 1.0)
    alpha *= (1.0 - smoothstep(0.93, 0.995, R))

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
# 9. slash_arc.png — 1024x256 国漫狂草水墨 × 炽白业火硬边斩痕（彻底告别模糊黄条！）
# =============================================================================
def gen_slash_arc():
    W, H = 1024, 256
    u = (np.arange(W, dtype=np.float32) + 0.5) / W
    v = (np.arange(H, dtype=np.float32) + 0.5) / H
    U, V = np.meshgrid(u, v)

    # 高频纵拉狂草飞白笔刷纹理（沿 U 方向拉丝，像真正高速挥刀撕裂空气的墨锋！）
    n_brush = fbm(H, W, [(4, 34, 0.52), (10, 82, 0.32), (22, 180, 0.16)], seed=1010)
    n_edge = fbm(H, W, [(6, 20, 0.6), (16, 48, 0.4)], seed=1011)

    # 非对称锋利弯月包络：尾细(U=0) → 中前段宽厚饱满(U≈0.68) → 刀尖骤然收成极锐针锋(U=1)
    arc_env = (np.sin(U * math.pi) ** 0.72) * (0.45 + 0.70 * smoothstep(0.05, 0.78, U))
    arc_env = np.clip(arc_env, 0.0, 1.0)

    # 前沿轻微锯齿跃动（像燃烧刀锋的锯齿气刃）
    lead_v = 0.07 + 0.03 * (1.0 - arc_env) + (n_edge - 0.5) * 0.035
    # 尾沿宽度受飞白笔触撕裂，形成干脆利落的硬边火墨拖尾（绝非高斯模糊雾！）
    tail_v = lead_v + arc_env * (0.28 + 0.56 * smoothstep(0.32, 0.72, n_brush))

    # 硬边主斩体掩码（锐利边界，零脏污发灰半透雾）
    in_body = smoothstep(lead_v - 0.012, lead_v + 0.014, V) * (1.0 - smoothstep(tail_v - 0.045, tail_v + 0.025, V))
    # 飞白裂隙：尾段保留凌厉的干笔拉丝透空
    depth_in_arc = np.clip((V - lead_v) / np.maximum(tail_v - lead_v, 0.05), 0.0, 1.0)
    dry_brush = np.where(depth_in_arc > 0.38, smoothstep(0.28, 0.62, n_brush + (1.0 - depth_in_arc) * 0.35), 1.0)
    body_alpha = np.clip(in_body * dry_brush, 0.0, 1.0)

    # 1) 最前缘漆黑狂草水墨钩边（国漫张力的灵魂！）
    ink_front = smoothstep(lead_v - 0.028, lead_v - 0.008, V) * (1.0 - smoothstep(lead_v + 0.006, lead_v + 0.026, V)) * smoothstep(0.06, 0.25, arc_env)
    # 2) 后缘焦黑撕裂墨带（沿着炽红火焰背面拉出狂野墨痕）
    ink_back_zone = smoothstep(0.56, 0.74, depth_in_arc) * (1.0 - smoothstep(0.84, 1.02, depth_in_arc)) * in_body * smoothstep(0.42, 0.72, n_brush)
    # 3) 极锐炽白刀锋线（紧贴前缘墨线内侧，亮到刺眼！）
    white_edge = smoothstep(lead_v + 0.004, lead_v + 0.022, V) * (1.0 - smoothstep(lead_v + 0.055 * (0.5 + 0.7 * arc_env), lead_v + 0.11 * (0.5 + 0.7 * arc_env), V)) * smoothstep(0.08, 0.25, arc_env)

    # 4) 有机飞白墨屑与干笔火星碎点（不规则笔触，绝非呆板直线圆点！）
    n_splat = fbm(H, W, [(16, 48, 0.50), (36, 110, 0.35), (72, 220, 0.15)], seed=2027)
    splat_zone = smoothstep(0.14, 0.35, V) * (1.0 - smoothstep(0.55, 0.96, V)) * smoothstep(0.08, 0.30, arc_env)
    ink_splats = smoothstep(0.73, 0.84, n_splat) * splat_zone
    spark_splats = smoothstep(0.77, 0.87, fbm(H, W, [(22, 64, 0.6), (52, 160, 0.4)], seed=2028)) * smoothstep(0.08, 0.20, V) * (1.0 - smoothstep(0.42, 0.72, V)) * arc_env

    # 高对比国漫配色：纯白刀锋 → 浓帝王金 → 炙热朱红 → 妖艳洋红 → 焦黑墨尾！
    flame_rgb = ramp_rgb(depth_in_arc, [
        (0.00, (255, 255, 252)),
        (0.16, (255, 240, 172)),
        (0.32, (255, 166, 20)),
        (0.54, (248, 34, 16)),
        (0.76, (212, 8, 58)),
        (1.00, (24, 5, 12)),
    ])
    ink_col = np.array([10.0, 4.0, 8.0], dtype=np.float32)
    white_col = np.array([255.0, 254.0, 248.0], dtype=np.float32)
    gold_col = np.array([255.0, 226, 118.0], dtype=np.float32)

    rgb = flame_rgb.copy()
    rgb = rgb * (1.0 - white_edge[..., None]) + white_col * white_edge[..., None]
    ink_mask = np.clip(np.maximum.reduce([ink_front * 0.92, ink_back_zone * 0.85, ink_splats]), 0.0, 1.0)
    rgb = rgb * (1.0 - ink_mask[..., None]) + ink_col * ink_mask[..., None]
    rgb = rgb * (1.0 - spark_splats[..., None]) + gold_col * spark_splats[..., None]

    alpha = np.clip(np.maximum.reduce([body_alpha * 0.96, white_edge, ink_front * 0.92, ink_splats * 0.92, spark_splats]), 0.0, 1.0)
    alpha *= smoothstep(0.0, 0.04, U) * smoothstep(0.0, 0.035, 1.0 - U)
    alpha *= smoothstep(0.0, 0.025, V) * smoothstep(0.0, 0.04, 1.0 - V)

    rgba = np.concatenate([np.clip(rgb, 0, 255), (alpha * 255.0)[..., None]], axis=-1)
    save_rgba(rgba, os.path.join(TEX_BLADE, "slash_arc.png"))


# =============================================================================
# 9B. beam_flame_sheet.png — 1024x512 《日月同错》漫画级锯齿水墨咆哮火柱片（还原图4！）
# =============================================================================
def gen_beam_flame_sheet():
    W, H = 1024, 512
    u = (np.arange(W, dtype=np.float32) + 0.5) / W  # 0=起点(手部/刃身), 1=前方火浪尖端
    v = (np.arange(H, dtype=np.float32) + 0.5) / H  # 0.5=光柱中轴
    U, V = np.meshgrid(u, v)
    dy = np.abs(V - 0.5) * 2.0  # 0=中轴, 1=上下边界

    # 沿 U 方向狂飙拉伸的咆哮火焰湍流（模拟高速喷涌的锯齿状动漫作画火浪！）
    n_flow = fbm(H, W, [(6, 18, 0.50), (14, 42, 0.32), (32, 92, 0.18)], seed=1401)
    n_tongue = fbm(H, W, [(10, 26, 0.55), (24, 60, 0.30), (48, 120, 0.15)], seed=1402)
    # 沿长度方向倾斜向前翻卷的锯齿火舌波
    wave_dir = np.sin((U * 14.0 - dy * 3.8) * math.pi) * 0.5 + 0.5

    # 外廓宽度从起点窄(0.24)猛烈扩张成中后段狂暴宽阔火浪(0.92)，末端裂成多股尖锐火舌！
    base_half = 0.22 + 0.64 * (U ** 0.70) * (1.0 - 0.22 * smoothstep(0.76, 1.0, U))
    jagged_half = base_half * (0.64 + 0.44 * n_flow + 0.24 * wave_dir * smoothstep(0.12, 0.70, U))
    # 末端(U > 0.72)被噪波撕裂成几股尖锐火锋，绝不是平头截断！
    tip_cut = 1.0 - smoothstep(0.70 + 0.26 * n_tongue, 0.84 + 0.15 * n_tongue, U)

    # 锐利硬边动漫作画火焰掩码（边界干脆，彻底杜绝廉价模糊光污染！）
    outer_mask = (1.0 - smoothstep(jagged_half - 0.055, jagged_half + 0.018, dy)) * tip_cut
    mid_half = jagged_half * (0.66 + 0.18 * n_tongue)
    mid_mask = (1.0 - smoothstep(mid_half - 0.05, mid_half + 0.02, dy)) * tip_cut
    core_half = jagged_half * (0.32 + 0.16 * n_flow) * smoothstep(0.04, 0.35, U)
    core_mask = (1.0 - smoothstep(core_half - 0.04, core_half + 0.02, dy)) * tip_cut

    # 有机流线型黑墨火焰裂纹（随火焰湍流自然扭曲拉丝，完全还原图4根部的狂草墨纹，零呆板直线！）
    n_ink_stream = fbm(H, W, [(10, 4, 0.45), (26, 10, 0.35), (56, 22, 0.20)], seed=1455)
    n_ink_warp = fbm(H, W, [(6, 12, 0.6), (14, 28, 0.4)], seed=1456)
    ridge = 1.0 - np.abs(n_ink_stream * 2.0 - 1.0)
    # 两条流动墨脉脊线：起点极浓，顺火焰湍流向前拉成尖锐飞白细丝
    ink_veins = smoothstep(0.84, 0.95, ridge + (n_ink_warp - 0.5) * 0.14)
    ink_veins *= outer_mask * (1.0 - smoothstep(0.28, 0.62, U))
    # 额外加上沿火舌内外分层的手绘黑墨勾线感（只在火焰外层，绝不脏污白热核心！）
    ink_veins *= smoothstep(0.18, 0.45, dy / np.maximum(jagged_half, 0.15))
    # 起点根部漆黑墨冠过渡
    root_ink = (1.0 - smoothstep(0.02, 0.16, U)) * smoothstep(0.32, 0.72, n_tongue) * outer_mask
    ink_veins = np.clip(np.maximum(ink_veins, root_ink * 0.85), 0.0, 1.0)

    # 外缘极细国漫钩边（前半段深黑墨边，后半段焦红硬边，画面极具漫画手绘锋芒！）
    rim_band = smoothstep(jagged_half - 0.068, jagged_half - 0.020, dy) * outer_mask
    rim_ink_weight = rim_band * (1.0 - smoothstep(0.28, 0.56, U))

    # 严格还原图4的国漫色阶：起点霓虹洋红/绯红 → 中段炙热朱红橙 → 末端帝王金白焰！
    outer_rgb = ramp_rgb(U, [
        (0.00, (236, 8, 68)),
        (0.24, (250, 16, 48)),
        (0.48, (255, 76, 12)),
        (0.74, (255, 166, 16)),
        (1.00, (255, 224, 56)),
    ])
    mid_rgb = ramp_rgb(U, [
        (0.00, (255, 38, 72)),
        (0.28, (255, 96, 18)),
        (0.56, (255, 188, 28)),
        (0.82, (255, 240, 126)),
        (1.00, (255, 252, 212)),
    ])
    core_rgb = ramp_rgb(U, [
        (0.00, (255, 178, 120)),
        (0.32, (255, 238, 166)),
        (0.68, (255, 254, 234)),
        (1.00, (255, 255, 250)),
    ])
    ink_col = np.array([11.0, 4.0, 8.0], dtype=np.float32)
    crimson_rim = np.array([186.0, 10.0, 22.0], dtype=np.float32)

    rgb = outer_rgb.copy()
    rgb = rgb * (1.0 - mid_mask[..., None] * 0.88) + mid_rgb * (mid_mask[..., None] * 0.88)
    rgb = rgb * (1.0 - core_mask[..., None] * 0.92) + core_rgb * (core_mask[..., None] * 0.92)
    # 后段边缘用深朱红勾出硬朗火浪层次，前段用漆黑水墨勾边
    rgb = rgb * (1.0 - rim_band[..., None] * 0.55) + crimson_rim * (rim_band[..., None] * 0.55)
    total_ink = np.clip(np.maximum(ink_veins * 0.92, rim_ink_weight * 0.90), 0.0, 1.0)
    rgb = rgb * (1.0 - total_ink[..., None]) + ink_col * total_ink[..., None]

    alpha = np.clip(outer_mask * 0.96, 0.0, 1.0)
    alpha *= smoothstep(0.0, 0.03, U) * smoothstep(0.0, 0.025, 1.0 - U)
    alpha *= smoothstep(0.0, 0.03, V) * smoothstep(0.0, 0.03, 1.0 - V)

    rgba = np.concatenate([np.clip(rgb, 0, 255), (alpha * 255.0)[..., None]], axis=-1)
    save_rgba(rgba, os.path.join(TEX_BLADE, "beam_flame_sheet.png"))


# =============================================================================
# 9C-1. mirage_rift.png — 1024x1024 「万业蜃楼」焦黑墨枝裂隙阵（1:1 还原用户上传图1！）
# =============================================================================
def gen_mirage_rift():
    S = 1024
    c = (np.arange(S, dtype=np.float32) + 0.5) / S * 2.0 - 1.0
    X, Y = np.meshgrid(c, c)
    R = np.sqrt(X * X + Y * Y)
    TH = np.arctan2(Y, X)

    n1 = fbm(S, S, [(10, 10, 0.55), (26, 26, 0.30), (60, 60, 0.15)], seed=3001)
    n2 = fbm(S, S, [(36, 36, 0.55), (96, 96, 0.45)], seed=3002)
    r_wob = R + (n1 - 0.5) * 0.12

    # 1) 柔和但浓郁的国漫绯红/桃红水彩墨雾底晕（复刻上传图1环绕黑枝的粉红绯红雾气！）
    mist_band = np.exp(-(((r_wob - 0.56) / 0.25) ** 2.0)) * (0.65 + 0.55 * n1)
    mist_band *= (1.0 - smoothstep(0.82, 0.98, R))
    # 中心撕裂的微热金橙裂口光核（供剑尖从中破空冲出！）
    center_core = np.exp(-((r_wob / 0.26) ** 2.0)) * (0.85 + 0.25 * n2)

    # 2) 密布盘绕、向外疯狂分杈的漆黑国漫水墨枯枝（PIL 递归绘制，复刻图1墨枝神韵！）
    ink_img = Image.new("L", (S, S), 0)
    di = ImageDraw.Draw(ink_img)
    rng = np.random.default_rng(3030)

    def draw_ink_branch(cx, cy, ang, steps, seg_len, width_px, depth):
        cur_ang = ang
        for st in range(steps):
            t = st / max(1, steps - 1)
            cur_ang += rng.normal(0.0, 0.30)
            step = seg_len * (1.0 - 0.32 * t) * rng.uniform(0.75, 1.25)
            nx = cx + math.cos(cur_ang) * step
            ny = cy + math.sin(cur_ang) * step
            w = max(2, int(round(width_px * (1.0 - 0.72 * t))))
            di.line([(cx, cy), (nx, ny)], fill=252, width=w)
            if depth > 0 and st >= 1 and st < steps - 1 and rng.random() < 0.52:
                fang = cur_ang + rng.choice([-1.0, 1.0]) * rng.uniform(0.38, 0.88)
                draw_ink_branch(nx, ny, fang, max(3, steps - st - 1), seg_len * 0.74, max(2.0, width_px * 0.55), depth - 1)
            cx, cy = nx, ny

    # 环形焦黑裂隙主骨（用平滑连续墨点/圆形笔触绘制，零锯齿方角！）+ 30 股向外炸裂蜿蜒的漆黑墨枝
    for k in range(180):
        a = 2.0 * math.pi * k / 180.0
        rr = 0.34 + 0.032 * math.sin(a * 5.0) + 0.014 * math.cos(a * 9.0)
        px = S * (0.5 + 0.5 * rr * math.cos(a))
        py = S * (0.5 + 0.5 * rr * math.sin(a))
        rad_b = 7.5 + 3.5 * (0.5 + 0.5 * math.sin(a * 11.0))
        di.ellipse([px - rad_b, py - rad_b, px + rad_b, py + rad_b], fill=250)

    for i in range(30):
        a = (2.0 * math.pi * i / 30.0) + rng.uniform(-0.10, 0.10)
        rr = 0.33 + rng.uniform(-0.02, 0.02)
        cx, cy = S * (0.5 + 0.5 * rr * math.cos(a)), S * (0.5 + 0.5 * rr * math.sin(a))
        draw_ink_branch(cx, cy, a + rng.uniform(-0.35, 0.35), int(rng.integers(7, 13)), 22.0, rng.uniform(9.0, 15.0), 2)

    # 3) 大量沿黑枝四周飞散的细长锐利黑墨点/短墨丝（精准还原图1四周墨屑！）
    for _ in range(280):
        a = rng.uniform(0.0, 2.0 * math.pi)
        rr = rng.uniform(0.36, 0.92)
        x0 = S * (0.5 + 0.5 * rr * math.cos(a))
        y0 = S * (0.5 + 0.5 * rr * math.sin(a))
        tang = a + rng.uniform(-0.7, 0.7)
        L = rng.uniform(4.0, 18.0) * (1.15 - 0.5 * rr)
        w = int(rng.choice([2, 3, 4]))
        di.line([(x0, y0), (x0 + math.cos(tang) * L, y0 + math.sin(tang) * L)], fill=int(rng.integers(205, 255)), width=w)

    ink_mask = np.asarray(ink_img.filter(ImageFilter.GaussianBlur(0.55)), dtype=np.float32) / 255.0
    ink_mask *= (1.0 - smoothstep(0.90, 0.99, R))

    # 色彩合成：底绯红桃红雾 + 中心灼热浅橙金裂口 + 绝对深沉漆黑墨枝与飞墨！
    mist_col = np.array([232.0, 56.0, 82.0], dtype=np.float32)
    core_col = np.array([255.0, 178.0, 74.0], dtype=np.float32)
    ink_col = np.array([10.0, 4.0, 7.0], dtype=np.float32)

    base_a = np.clip(mist_band * 0.78 + center_core * 0.72, 0.0, 1.0)
    rgb = mist_col * (1.0 - center_core[..., None]) + core_col * center_core[..., None]
    rgb = rgb * (1.0 - ink_mask[..., None]) + ink_col * ink_mask[..., None]
    alpha = np.clip(np.maximum(base_a, ink_mask * 0.98), 0.0, 1.0)
    alpha *= (1.0 - smoothstep(0.92, 0.995, R))

    rgba = np.concatenate([np.clip(rgb, 0, 255), (alpha * 255.0)[..., None]], axis=-1)
    save_rgba(rgba, os.path.join(TEX_BLADE, "mirage_rift.png"))


# =============================================================================
# 9C-2. mirage_sword_tip.png — 1024x512 「万业蜃楼」极速炽橙剑尖残影（1:1 还原图1/图2！）
# =============================================================================
def gen_mirage_sword_tip():
    W, H = 1024, 512
    u = (np.arange(W, dtype=np.float32) + 0.5) / W  # 0=裂隙根部, 1=极速穿刺剑尖
    v = (np.arange(H, dtype=np.float32) + 0.5) / H
    U, V = np.meshgrid(u, v)
    dy = np.abs(V - 0.5) * 2.0

    # 超高速运动拉丝条纹（沿 U 方向极端拉长，模拟漫画中快到只剩橙金剑尖的速度残影！）
    n_streak = fbm(H, W, [(4, 38, 0.55), (10, 96, 0.30), (20, 210, 0.15)], seed=3101)
    n_fine = fbm(H, W, [(8, 72, 0.6), (18, 160, 0.4)], seed=3102)

    # 饱满锋利的弹头/巨剑尖轮廓：左宽(0.76)平滑收束成极锐利的高速炽橙尖锥(U=0.96)
    cone_half = (0.78 * ((1.0 - np.clip(U, 0.0, 0.98)) ** 0.54)) * (0.78 + 0.36 * n_streak)
    # 根部保留锯齿状速度拉丝尾焰
    root_taper = smoothstep(0.0, 0.14 + 0.12 * n_fine, U)
    body_mask = (1.0 - smoothstep(cone_half - 0.07, cone_half + 0.025, dy)) * root_taper * (1.0 - smoothstep(0.95, 0.995, U))

    # 内部高速白热金芯（与图1中间刺目奶黄白热核心一致！）
    core_half = cone_half * (0.48 + 0.14 * n_fine)
    core_mask = (1.0 - smoothstep(core_half - 0.06, core_half + 0.02, dy)) * root_taper

    # 细密横向速度流光拉丝
    streak_lines = smoothstep(0.54, 0.84, n_fine) * body_mask

    # 色阶严格对标图1/图2：焦橙红边缘 → 炙烈明橙 → 耀眼明黄 → 纯白金高能剑尖核！
    outer_rgb = ramp_rgb(np.clip(dy / np.maximum(cone_half, 0.08), 0.0, 1.0), [
        (0.00, (255, 254, 232)),
        (0.32, (255, 224, 72)),
        (0.65, (255, 146, 18)),
        (0.88, (226, 78, 10)),
        (1.00, (168, 36, 8)),
    ])
    core_rgb = np.array([255.0, 252.0, 224.0], dtype=np.float32)
    rgb = outer_rgb * (1.0 - core_mask[..., None] * 0.78) + core_rgb * (core_mask[..., None] * 0.78)
    rgb = np.clip(rgb + streak_lines[..., None] * np.array([45.0, 35.0, 18.0], dtype=np.float32), 0, 255)

    alpha = np.clip(body_mask * (0.86 + 0.22 * n_streak), 0.0, 1.0)
    alpha *= smoothstep(0.0, 0.03, U) * smoothstep(0.0, 0.02, 1.0 - U)
    alpha *= smoothstep(0.0, 0.03, V) * smoothstep(0.0, 0.03, 1.0 - V)

    rgba = np.concatenate([np.clip(rgb, 0, 255), (alpha * 255.0)[..., None]], axis=-1)
    save_rgba(rgba, os.path.join(TEX_BLADE, "mirage_sword_tip.png"))


# =============================================================================
# 9C. nirvana_ember_0.png & nirvana_ember_1.png — 32x32 锐利针形火星与墨烬碎片（取代粗糙像素方块！）
# =============================================================================
def gen_ember_particles():
    S = 32
    c = (np.arange(S, dtype=np.float32) + 0.5) / S * 2.0 - 1.0
    X, Y = np.meshgrid(c, c)
    # 0号：极细锐利菱形白金火星针（干脆锋利，绝非糊成一团的像素大方块！）
    d0 = np.abs(X) * 2.4 + np.abs(Y) * 1.1
    a0 = np.clip(1.0 - smoothstep(0.32, 0.78, d0), 0.0, 1.0)
    core0 = np.clip(1.0 - smoothstep(0.10, 0.42, d0), 0.0, 1.0)
    rgba0 = np.zeros((S, S, 4), dtype=np.float32)
    rgba0[..., 0] = 255.0
    rgba0[..., 1] = 158.0 + 97.0 * core0
    rgba0[..., 2] = 36.0 + 204.0 * core0
    rgba0[..., 3] = a0 * 255.0
    save_rgba(rgba0, os.path.join(TEX_PARTICLE, "nirvana_ember_0.png"))

    # 1号：不规则灼炭暗红火星碎屑
    d1 = np.sqrt((X * 1.65) ** 2 + (Y * 1.15) ** 2)
    a1 = np.clip(1.0 - smoothstep(0.28, 0.72, d1), 0.0, 1.0)
    rgba1 = np.zeros((S, S, 4), dtype=np.float32)
    rgba1[..., 0] = 255.0
    rgba1[..., 1] = 86.0
    rgba1[..., 2] = 24.0
    rgba1[..., 3] = a1 * 230.0
    save_rgba(rgba1, os.path.join(TEX_PARTICLE, "nirvana_ember_1.png"))


# =============================================================================
# 10. ink_fleck.png — 锐利硬边国漫飞溅黑墨滴与墨丝（64x64，彻底告别模糊黑煤球！）
# =============================================================================
def gen_ink_fleck():
    S = 64
    c = (np.arange(S, dtype=np.float32) + 0.5) / S * 2.0 - 1.0
    X, Y = np.meshgrid(c, c)
    n = fbm(S, S, [(4, 4, 0.6), (12, 12, 0.4)], seed=1319)
    # 细长锐利的斜甩墨锋 + 一颗微小伴随墨滴（硬边干脆，绝非毛茸茸圆球！）
    xr = X * 0.82 + Y * 0.57
    yr = -X * 0.57 + Y * 0.82
    d_main = np.sqrt((xr * 1.15) ** 2 + (yr * 2.85) ** 2) + (n - 0.5) * 0.28
    d_sub = np.sqrt(((X - 0.42) * 3.8) ** 2 + ((Y + 0.32) * 3.2) ** 2)
    a_main = 1.0 - smoothstep(0.46, 0.60, d_main)
    a_sub = 1.0 - smoothstep(0.42, 0.58, d_sub)
    alpha = np.clip(np.maximum(a_main, a_sub), 0.0, 1.0)
    alpha *= (1.0 - smoothstep(0.88, 0.98, np.sqrt(X * X + Y * Y)))
    rgba = np.zeros((S, S, 4), dtype=np.float32)
    rgba[..., 0] = 10.0
    rgba[..., 1] = 4.0
    rgba[..., 2] = 7.0
    rgba[..., 3] = alpha * 248.0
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


# =============================================================================
# 12. v4.0 因果律之罚 / 因果修正扫描线 / 三界橙黑气场 / 三世虚影环（纯原创程序化生成）
# =============================================================================
def gen_v4_causality_and_trirealm_textures():
    # --- 12A. causal_lightning.png (512x1024): 惨白电心 + 苍白青蓝狂暴分形闪电（还原图1/图2！）---
    W, H = 512, 1024
    core_img = Image.new("L", (W, H), 0)
    glow_img = Image.new("L", (W, H), 0)
    speck_img = Image.new("L", (W, H), 0)
    dc = ImageDraw.Draw(core_img)
    dg = ImageDraw.Draw(glow_img)
    ds = ImageDraw.Draw(speck_img)
    rng = np.random.default_rng(4041)

    def draw_bolt(x0, y0, x1, y1, width, depth, jitter):
        pts = [(x0, y0)]
        steps = max(8, int(math.hypot(x1 - x0, y1 - y0) / 26.0))
        cx, cy = x0, y0
        for s in range(1, steps):
            f = s / steps
            tx = x0 + (x1 - x0) * f + rng.normal(0.0, jitter * math.sin(f * math.pi))
            ty = y0 + (y1 - y0) * f
            tx = float(np.clip(tx, 26.0, W - 26.0))
            pts.append((tx, ty))
            if depth > 0 and rng.random() < 0.42:
                side = rng.choice([-1.0, 1.0])
                blen = rng.uniform(90.0, 240.0) * (0.65 ** (2 - depth))
                bx = float(np.clip(tx + side * rng.uniform(55.0, 165.0), 16.0, W - 16.0))
                by = float(np.clip(ty + rng.uniform(40.0, blen), 16.0, H - 16.0))
                draw_bolt(tx, ty, bx, by, max(1.8, width * 0.52), depth - 1, jitter * 0.55)
            cx, cy = tx, ty
        pts.append((x1, y1))
        dg.line(pts, fill=240, width=int(round(width * 3.4)))
        dc.line(pts, fill=255, width=max(2, int(round(width))))

    # 3 股汇聚向底部的苍白青蓝主雷柱 + 密集狂乱分支
    draw_bolt(W * 0.50, 12, W * 0.50, H - 16, 11.5, 2, 48.0)
    draw_bolt(W * 0.28, 22, W * 0.47, H - 24, 7.5, 2, 42.0)
    draw_bolt(W * 0.72, 18, W * 0.53, H - 24, 7.5, 2, 42.0)
    for _ in range(140):
        px = rng.uniform(30, W - 30)
        py = rng.uniform(H * 0.52, H - 18)
        rr = rng.uniform(1.5, 4.2)
        ds.ellipse([px - rr, py - rr, px + rr, py + rr], fill=235)

    core = np.asarray(core_img.filter(ImageFilter.GaussianBlur(1.1)), dtype=np.float32) / 255.0
    halo_near = np.asarray(glow_img.filter(ImageFilter.GaussianBlur(7.5)), dtype=np.float32) / 255.0
    halo_far = np.asarray(glow_img.filter(ImageFilter.GaussianBlur(22.0)), dtype=np.float32) / 255.0
    specks = np.asarray(speck_img, dtype=np.float32) / 255.0

    # 色阶：冰青电晕 (92, 204, 255) -> 惨白青 (205, 244, 255) -> 炽白电核 (255, 255, 255)
    rgb = np.zeros((H, W, 3), dtype=np.float32)
    cyan_far = np.array([76.0, 196.0, 255.0], dtype=np.float32)
    cyan_near = np.array([184.0, 238.0, 255.0], dtype=np.float32)
    white = np.array([255.0, 255.0, 255.0], dtype=np.float32)
    rgb += halo_far[..., None] * cyan_far * 0.85
    rgb = rgb * (1.0 - halo_near[..., None] * 0.75) + cyan_near * (halo_near[..., None] * 0.95)
    rgb = rgb * (1.0 - core[..., None]) + white * core[..., None]
    # 底部伴随极细冷灰炭屑
    ash_col = np.array([28.0, 36.0, 44.0], dtype=np.float32)
    rgb = rgb * (1.0 - specks[..., None] * 0.85) + ash_col * (specks[..., None] * 0.85)

    alpha = np.clip(np.maximum.reduce([core, halo_near * 0.86, halo_far * 0.56, specks * 0.78]), 0.0, 1.0)
    # 左右边缘平滑淡出，上下贯通
    u_fade = smoothstep(0.0, 0.08, np.linspace(0, 1, W, dtype=np.float32)) * smoothstep(0.0, 0.08, np.linspace(1, 0, W, dtype=np.float32))
    alpha *= u_fade[None, :]
    rgba = np.concatenate([np.clip(rgb, 0, 255), (alpha * 255.0)[..., None]], axis=-1)
    save_rgba(rgba, os.path.join(TEX_BLADE, "causal_lightning.png"))

    # --- 12B. causal_scanlines.png (512x512): 因果修正水平银白/淡青全屏扫描丝带（还原图3/4/5！）---
    S = 512
    rng2 = np.random.default_rng(4042)
    scan_rgba = np.zeros((S, S, 4), dtype=np.float32)
    x_grid = np.linspace(0.0, 1.0, S, dtype=np.float32)
    # 生成数十条粗细、透明度、水平拖尾各异的漫画修正扫描横纹
    for _ in range(72):
        y_center = int(rng2.integers(0, S))
        thick = int(rng2.choice([1, 1, 2, 2, 3, 4]))
        amp = rng2.uniform(0.28, 0.92)
        phase = rng2.uniform(0.0, 2.0 * math.pi)
        freq = rng2.uniform(1.0, 4.0)
        horiz_mod = 0.45 + 0.55 * (0.5 + 0.5 * np.sin(x_grid * freq * 2.0 * math.pi + phase))
        for dy in range(-thick, thick + 1):
            yy = (y_center + dy) % S
            fall = 1.0 - abs(dy) / (thick + 1.0)
            a = amp * fall * horiz_mod
            is_cyan = rng2.random() < 0.35
            col = np.array([196.0, 232.0, 255.0] if is_cyan else [242.0, 246.0, 252.0], dtype=np.float32)
            cur_a = scan_rgba[yy, :, 3] / 255.0
            new_a = np.clip(np.maximum(cur_a, a), 0.0, 1.0)
            scan_rgba[yy, :, :3] = col[None, :]
            scan_rgba[yy, :, 3] = new_a * 255.0
    save_rgba(scan_rgba, os.path.join(TEX_BLADE, "causal_scanlines.png"))

    # --- 12C. trirealm_aura.png (512x512): 橙黑配色「万业蜃楼」风格三界立场环（炽橙内环 + 狂草焦黑墨枝！）---
    S = 512
    c = (np.arange(S, dtype=np.float32) + 0.5) / S * 2.0 - 1.0
    X, Y = np.meshgrid(c, c)
    R = np.sqrt(X * X + Y * Y)
    n = fbm(S, S, [(8, 8, 0.55), (24, 24, 0.45)], seed=4043)

    # 中心保留清晰视窗，r=0.58..0.82 为炽烈橙金气场环，外围炸裂焦黑墨枝与飞墨！
    orange_ring = smoothstep(0.46, 0.60, R + (n - 0.5) * 0.12) * (1.0 - smoothstep(0.70, 0.88, R + (n - 0.5) * 0.14))
    hot_core = smoothstep(0.54, 0.62, R + (n - 0.5) * 0.08) * (1.0 - smoothstep(0.65, 0.74, R + (n - 0.5) * 0.08))

    br_img = Image.new("L", (S, S), 0)
    db = ImageDraw.Draw(br_img)
    rng3 = np.random.default_rng(4044)
    for i in range(28):
        a = (2.0 * math.pi * i / 28.0) + rng3.uniform(-0.10, 0.10)
        rr = 0.54
        cx0 = S * (0.5 + 0.5 * rr * math.cos(a))
        cy0 = S * (0.5 + 0.5 * rr * math.sin(a))
        cur_a = a
        for seg in range(int(rng3.integers(5, 9))):
            cur_a += rng3.normal(0.0, 0.34)
            step = rng3.uniform(11.0, 22.0)
            nx0, ny0 = cx0 + math.cos(cur_a) * step, cy0 + math.sin(cur_a) * step
            w0 = max(1, int(round(5.0 - seg * 0.55)))
            db.line([(cx0, cy0), (nx0, ny0)], fill=255, width=w0)
            if seg in (2, 4) and rng3.random() < 0.72:
                fa = cur_a + rng3.choice([-1, 1]) * rng3.uniform(0.45, 0.9)
                db.line([(nx0, ny0), (nx0 + math.cos(fa) * 16, ny0 + math.sin(fa) * 16)], fill=245, width=max(1, w0 - 1))
            cx0, cy0 = nx0, ny0
    for _ in range(160):
        aa = rng3.uniform(0.0, 2.0 * math.pi)
        rr = rng3.uniform(0.56, 0.95)
        px0, py0 = S * (0.5 + 0.5 * rr * math.cos(aa)), S * (0.5 + 0.5 * rr * math.sin(aa))
        r0 = rng3.uniform(1.2, 3.8)
        db.ellipse([px0 - r0, py0 - r0, px0 + r0, py0 + r0], fill=245)

    ink = np.asarray(br_img.filter(ImageFilter.GaussianBlur(0.55)), dtype=np.float32) / 255.0
    ink *= (1.0 - smoothstep(0.90, 0.99, R))

    orange_rgb = np.array([255.0, 124.0, 18.0], dtype=np.float32)
    gold_rgb = np.array([255.0, 232.0, 128.0], dtype=np.float32)
    ink_rgb = np.array([10.0, 5.0, 8.0], dtype=np.float32)

    rgb3 = orange_rgb[None, None, :] * (1.0 - hot_core[..., None]) + gold_rgb[None, None, :] * hot_core[..., None]
    rgb3 = rgb3 * (1.0 - ink[..., None] * 0.96) + ink_rgb[None, None, :] * (ink[..., None] * 0.96)
    alpha3 = np.clip(np.maximum.reduce([orange_ring * 0.84, hot_core * 0.96, ink * 0.96]), 0.0, 1.0)
    alpha3 *= (1.0 - smoothstep(0.92, 0.995, R))
    save_rgba(np.concatenate([np.clip(rgb3, 0, 255), (alpha3 * 255.0)[..., None]], axis=-1),
              os.path.join(TEX_BLADE, "trirealm_aura.png"))

    # --- 12D. temporal_ring.png (256x256): 三世虚影脚下断笔墨环（渲染时按过去靛青/未来琥珀金染色）---
    S = 256
    c = (np.arange(S, dtype=np.float32) + 0.5) / S * 2.0 - 1.0
    X, Y = np.meshgrid(c, c)
    R = np.sqrt(X * X + Y * Y)
    TH = np.arctan2(Y, X)
    n4 = fbm(S, S, [(8, 8, 0.6), (20, 20, 0.4)], seed=4045)
    outer_r = smoothstep(0.76, 0.80, R) * (1.0 - smoothstep(0.86, 0.90, R)) * smoothstep(0.18, 0.45, np.abs(np.sin(TH * 3.0 + 0.4)))
    inner_r = smoothstep(0.56, 0.59, R) * (1.0 - smoothstep(0.63, 0.66, R)) * (0.65 + 0.35 * n4)
    center_g = np.exp(-((R / 0.38) ** 2.2)) * 0.25
    a4 = np.clip(np.maximum.reduce([outer_r * 0.96, inner_r * 0.82, center_g]), 0.0, 1.0)
    rgba4 = np.zeros((S, S, 4), dtype=np.float32)
    rgba4[..., :3] = 255.0
    rgba4[..., 3] = a4 * 255.0
    save_rgba(rgba4, os.path.join(TEX_BLADE, "temporal_ring.png"))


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
    gen_beam_flame_sheet()
    gen_mirage_rift()
    gen_mirage_sword_tip()
    gen_ember_particles()
    gen_ink_fleck()
    gen_gui_icon()
    gen_v4_causality_and_trirealm_textures()
    print("All v4.0 guoman causality, temporal & tri-realm textures generated successfully.")

#!/usr/bin/env python3
"""Procedural manga-grade texture generator for 破迷除信剑 & 假世真界预取身.

Generates 10 crisp, high-contrast hand-inked Chinese manhua textures matching
《日月同错》's signature palettes:
  - 破迷除信剑: dark gunmetal/silver dual-rail mechanical hilt + crimson triskelion rune
    + incandescent crimson->amber->white-gold serrated Borrow-Treasure flame blade.
  - 假世真界预取身: chartreuse-yellow -> phosphor-lime -> emerald-jade spirit flame body
    with sharp dark-ink outlines, spiral emerald retreat vortex, white cracked-glass
    True-World overlay, and horizontal charcoal-ink shear strips.
"""

from pathlib import Path
import math
import numpy as np
from PIL import Image

ROOT = Path(__file__).resolve().parents[2]
TEX_ITEM = ROOT / "src/main/resources/assets/wanyeyouri/textures/item"
TEX_POMI = TEX_ITEM / "pomi"
TEX_POMI.mkdir(parents=True, exist_ok=True)


def smoothstep(e0, e1, x):
    t = np.clip((x - e0) / np.maximum(1e-6, e1 - e0), 0.0, 1.0)
    return t * t * (3.0 - 2.0 * t)


def value_noise(h, w, scale_y, scale_x, seed):
    rng = np.random.default_rng(seed)
    gh = max(2, int(scale_y) + 2)
    gw = max(2, int(scale_x) + 2)
    grid = rng.random((gh, gw), dtype=np.float32)
    ys = np.linspace(0.0, scale_y, h, dtype=np.float32)[:, None]
    xs = np.linspace(0.0, scale_x, w, dtype=np.float32)[None, :]
    y0 = np.floor(ys).astype(np.int32)
    x0 = np.floor(xs).astype(np.int32)
    fy = ys - y0
    fx = xs - x0
    fy = fy * fy * (3.0 - 2.0 * fy)
    fx = fx * fx * (3.0 - 2.0 * fx)
    v00 = grid[y0, x0]
    v10 = grid[y0, x0 + 1]
    v01 = grid[y0 + 1, x0]
    v11 = grid[y0 + 1, x0 + 1]
    return (v00 * (1.0 - fx) + v10 * fx) * (1.0 - fy) + (v01 * (1.0 - fx) + v11 * fx) * fy


def fbm(h, w, base_y, base_x, octaves=4, seed=1):
    total = np.zeros((h, w), dtype=np.float32)
    amp = 0.55
    norm = 0.0
    for i in range(octaves):
        total += amp * value_noise(h, w, base_y * (2 ** i), base_x * (2 ** i), seed + i * 37)
        norm += amp
        amp *= 0.5
    return total / norm


def save_rgba(path: Path, rgba: np.ndarray):
    arr = np.clip(rgba * 255.0, 0, 255).astype(np.uint8)
    Image.fromarray(arr, "RGBA").save(path)
    print(f"wrote {path.relative_to(ROOT)} ({arr.shape[1]}x{arr.shape[0]})")


def gen_pomi_steel_rail():
    h, w = 256, 256
    y = np.linspace(0.0, 1.0, h, dtype=np.float32)[:, None]
    x = np.linspace(0.0, 1.0, w, dtype=np.float32)[None, :]
    grain = fbm(h, w, 24, 6, 4, seed=101)
    # Brushed cool dark-gunmetal steel with crisp specular edge bevels & industrial ribs
    edge_hi = np.exp(-((x - 0.16) / 0.07) ** 2) + np.exp(-((x - 0.84) / 0.07) ** 2)
    center_groove = smoothstep(0.32, 0.44, x) * (1.0 - smoothstep(0.56, 0.68, x))
    ribs = 0.5 + 0.5 * np.sin(y * math.pi * 22.0)
    rib_band = smoothstep(0.75, 0.95, ribs) * 0.16
    base = 0.22 + 0.18 * grain + 0.28 * edge_hi - 0.14 * center_groove + rib_band
    # Crisp dark ink border along outer edges
    ink = (1.0 - smoothstep(0.0, 0.045, x)) + smoothstep(0.955, 1.0, x)
    base = base * (1.0 - 0.82 * np.clip(ink, 0.0, 1.0))

    r = np.clip(base * 0.90 + 0.03, 0.03, 0.92)
    g = np.clip(base * 0.95 + 0.04, 0.04, 0.96)
    b = np.clip(base * 1.06 + 0.06, 0.05, 1.00)
    a = np.ones_like(r)
    save_rgba(TEX_POMI / "pomi_steel_rail.png", np.stack([r, g, b, a], axis=-1))


def gen_pomi_crimson_emblem():
    """Circular dark-steel medallion with glowing crimson Three-Truths triskelion rune."""
    h, w = 256, 256
    yy, xx = np.mgrid[0:h, 0:w].astype(np.float32)
    u = (xx / (w - 1.0)) * 2.0 - 1.0
    v = (yy / (h - 1.0)) * 2.0 - 1.0
    rad = np.hypot(u, v)
    ang = np.arctan2(v, u)

    noise = fbm(h, w, 10, 10, 3, seed=202)
    disc_alpha = 1.0 - smoothstep(0.92, 0.98, rad)

    # Metallic dark gunmetal outer bezel ring (rad 0.72..0.95)
    bezel = smoothstep(0.68, 0.75, rad) * (1.0 - smoothstep(0.89, 0.96, rad))
    bezel_hi = bezel * (0.55 + 0.35 * np.cos(ang + 0.8) + 0.15 * noise)
    outer_ink = smoothstep(0.87, 0.93, rad) * (1.0 - smoothstep(0.95, 0.99, rad))

    # Inner dark obsidian-crimson recessed socket
    inner = 1.0 - smoothstep(0.68, 0.74, rad)

    # Glowing crimson triskelion / triad ring emblem (exact homage to manga guard/pommel!)
    ring = np.exp(-((rad - 0.46) / 0.085) ** 2)
    swirl_angle = 3.0 * ang + rad * 5.2
    spokes = smoothstep(0.28, 0.75, np.cos(swirl_angle)) * smoothstep(0.10, 0.22, rad) * (1.0 - smoothstep(0.55, 0.68, rad))
    core_dot = 1.0 - smoothstep(0.14, 0.22, rad)
    rune = np.clip(ring * 0.95 + spokes * 0.95 + core_dot * 0.85, 0.0, 1.0)
    rune_hot = smoothstep(0.68, 0.98, rune)

    r = np.zeros_like(rad)
    g = np.zeros_like(rad)
    b = np.zeros_like(rad)

    # Dark cavity base
    r += inner * 0.10
    g += inner * 0.04
    b += inner * 0.05

    # Metallic steel bezel
    r = r * (1.0 - bezel) + (0.28 + 0.42 * bezel_hi) * bezel
    g = g * (1.0 - bezel) + (0.31 + 0.44 * bezel_hi) * bezel
    b = b * (1.0 - bezel) + (0.36 + 0.46 * bezel_hi) * bezel

    # Crimson glowing triad rune
    r = np.clip(r + rune * 0.96 + rune_hot * 0.25, 0.0, 1.0)
    g = np.clip(g + rune * 0.18 + rune_hot * 0.48, 0.0, 1.0)
    b = np.clip(b + rune * 0.10 + rune_hot * 0.20, 0.0, 1.0)

    # Dark manga ink rim
    r *= (1.0 - 0.85 * outer_ink)
    g *= (1.0 - 0.85 * outer_ink)
    b *= (1.0 - 0.85 * outer_ink)

    save_rgba(TEX_POMI / "pomi_crimson_emblem.png", np.stack([r, g, b, disc_alpha], axis=-1))


def gen_pomi_flame_blade():
    """512x1024 blazing crimson->orange->white-gold Borrow-Treasure swept-flame Jian blade."""
    h, w = 1024, 512
    # y=0 is needle tip (top), y=1 is guard collar root (bottom)
    y = np.linspace(0.0, 1.0, h, dtype=np.float32)[:, None]
    x = np.linspace(-1.0, 1.0, w, dtype=np.float32)[None, :]
    ax = np.abs(x)

    n1 = fbm(h, w, 12, 6, 4, seed=303)
    n2 = fbm(h, w, 24, 10, 4, seed=309)

    # Sleek needle-sharp Jian core: dramatic flared molten collar root (y=0.88..0.99),
    # slender racing taper to a piercing spear-tip (y=0.015)
    shoulder_flare = 0.28 * np.exp(-((y - 0.94) / 0.055) ** 2)
    base_half_w = 0.018 + 0.165 * np.power(np.clip(y, 0.0, 1.0), 0.72) + shoulder_flare

    # Swept-UPWARD asymmetric manga flame tongues licking along both edges (like wind-whipped fire in uploaded_media_0/6/8!)
    # Use a sawtooth/skewed coordinate: y_shifted = y + ax * 0.34 so every flame barb sweeps sharply UP toward the tip!
    y_swept = y + ax * 0.38
    tongue_l = np.zeros((h, w), dtype=np.float32)
    tongue_r = np.zeros((h, w), dtype=np.float32)
    # Hand-placed asymmetric swept flame tongues (y_center, height, outreach, side)
    tongues = [
        (0.22, 0.055, 0.18, -1), (0.31, 0.065, 0.21, 1),
        (0.45, 0.070, 0.24, -1), (0.56, 0.075, 0.25, 1),
        (0.69, 0.080, 0.27, -1), (0.79, 0.078, 0.26, 1),
        (0.89, 0.068, 0.30, -1), (0.91, 0.062, 0.24, 1),
    ]
    for yc, yh, reach, side in tongues:
        dy = (y_swept - yc) / yh
        # Sharp upward-curving fin: flat underside, long tapered tip sweeping upward!
        fin = np.exp(-np.where(dy < 0.0, (dy * 0.75) ** 2, (dy * 1.95) ** 2)) * reach
        if side < 0:
            tongue_l = np.maximum(tongue_l, fin)
        else:
            tongue_r = np.maximum(tongue_r, fin)
    barbs = np.where(x < 0.0, tongue_l, tongue_r)
    barb_env = smoothstep(0.05, 0.14, y) * (1.0 - smoothstep(0.955, 0.995, y))
    half_w = base_half_w + barbs * barb_env + (n2 - 0.5) * 0.045 * barb_env

    # Signed distance from sculpted flame-blade edge
    d = ax - half_w
    tip_cut = smoothstep(0.010, 0.030, y) * (1.0 - smoothstep(0.980, 0.998, y))
    body_mask = (1.0 - smoothstep(-0.012, 0.014, d)) * tip_cut
    # Crisp hand-inked dark charcoal-vermilion manga line around the entire jagged silhouette
    ink_rim = (smoothstep(-0.038, -0.008, d) * (1.0 - smoothstep(0.005, 0.026, d))) * tip_cut
    outer_glow = (1.0 - smoothstep(0.012, 0.13, d)) * smoothstep(-0.01, 0.025, d) * tip_cut * 0.48

    # Internal heat gradient: scarlet-crimson collar root -> blazing orange-amber -> razor white-gold spine!
    radial_core = 1.0 - np.clip(ax / np.maximum(0.022, base_half_w * 0.92), 0.0, 1.0)
    heat = (1.0 - y) * 0.52 + radial_core * 0.66 + (n1 - 0.5) * 0.18
    heat = np.clip(heat, 0.0, 1.25)

    c1 = smoothstep(0.12, 0.46, heat)
    c2 = smoothstep(0.44, 0.80, heat)
    c3 = smoothstep(0.76, 1.06, heat)

    r = 0.78 + 0.22 * c1
    g = 0.09 + 0.36 * c1 + 0.44 * c2 + 0.11 * c3
    b = 0.04 + 0.05 * c1 + 0.16 * c2 + 0.74 * c3

    # Dark hand-inked outline
    r = r * (1.0 - 0.88 * ink_rim) + 0.10 * ink_rim
    g = g * (1.0 - 0.94 * ink_rim) + 0.02 * ink_rim
    b = b * (1.0 - 0.95 * ink_rim) + 0.02 * ink_rim

    r = np.where(body_mask > 0.05, r, 1.0)
    g = np.where(body_mask > 0.05, g, 0.48)
    b = np.where(body_mask > 0.05, b, 0.12)
    alpha = np.clip(np.maximum(body_mask, outer_glow) + ink_rim * 0.92, 0.0, 1.0)

    save_rgba(TEX_POMI / "pomi_flame_blade.png", np.stack([r, g, b, alpha], axis=-1))


def gen_pomi_slash_arc():
    """512x256 razor-sharp crimson-gold crescent slash wave with black ink outline."""
    h, w = 256, 512
    yy, xx = np.mgrid[0:h, 0:w].astype(np.float32)
    u = xx / (w - 1.0)
    v = (yy / (h - 1.0)) * 2.0 - 1.0  # -1..1

    noise = fbm(h, w, 10, 18, 4, seed=404)
    # Tapered crescent profile along u (0..1)
    arc_curve = -0.35 * np.sin(u * math.pi)
    thickness = 0.42 * np.maximum(0.0, np.sin(u * math.pi)) ** 0.75 + 0.06 * (noise - 0.5)
    dv = (v - arc_curve) / np.maximum(0.04, thickness)

    # Sharp leading edge (dv near -1), feathered trailing fire wisps (dv near +1)
    mask = smoothstep(-1.05, -0.78, dv) * (1.0 - smoothstep(0.35, 1.08 + 0.35 * (noise - 0.5), dv))
    mask *= smoothstep(0.0, 0.08, u) * (1.0 - smoothstep(0.92, 1.0, u))

    # Crisp dark ink leading contour + trailing speedlines
    lead_ink = smoothstep(-1.08, -0.92, dv) * (1.0 - smoothstep(-0.84, -0.68, dv)) * smoothstep(0.02, 0.12, u) * (1.0 - smoothstep(0.88, 0.98, u))
    core = np.exp(-((dv + 0.55) / 0.34) ** 2) * mask
    streaks = smoothstep(0.58, 0.85, fbm(h, w, 6, 36, 3, seed=409)) * mask * 0.35

    r = np.clip(0.95 + 0.05 * core, 0.0, 1.0)
    g = np.clip(0.24 + 0.58 * core + 0.18 * streaks, 0.0, 1.0)
    b = np.clip(0.06 + 0.50 * core * core + 0.12 * streaks, 0.0, 1.0)

    r = r * (1.0 - 0.88 * lead_ink) + 0.06 * lead_ink
    g = g * (1.0 - 0.94 * lead_ink) + 0.02 * lead_ink
    b = b * (1.0 - 0.94 * lead_ink) + 0.02 * lead_ink
    alpha = np.clip(np.maximum(mask, lead_ink * 0.95), 0.0, 1.0)

    save_rgba(TEX_POMI / "pomi_slash_arc.png", np.stack([r, g, b, alpha], axis=-1))


def gen_emerald_spirit_flame():
    """512x512 billowing chartreuse-yellow -> phosphor-lime -> jade-emerald spirit fire plume with sharp inked tongues."""
    h, w = 512, 512
    y = np.linspace(0.0, 1.0, h, dtype=np.float32)[:, None]  # 0=pointed top tips, 1=bottom base
    x = np.linspace(-1.0, 1.0, w, dtype=np.float32)[None, :]

    n1 = fbm(h, w, 6, 6, 4, seed=501)
    n2 = fbm(h, w, 14, 12, 4, seed=507)
    # Organic flame plume composed of 5 rising curved licks (tall central tongue + 4 flanking tongues)
    warp_x = x + (n1 - 0.5) * 0.34 * (1.1 - 0.55 * y) + 0.10 * np.sin(y * 7.5)
    field = np.full((h, w), -1.0, dtype=np.float32)
    licks = [
        (0.00, 0.06, 0.54, 0.96),   # tall central flame peak
        (-0.34, 0.18, 0.34, 0.95),  # left-mid lick
        (0.32, 0.22, 0.33, 0.95),   # right-mid lick
        (-0.62, 0.38, 0.24, 0.92),  # outer left flare
        (0.60, 0.42, 0.23, 0.92),   # outer right flare
    ]
    for cx, y_top, base_w, y_bot in licks:
        t = np.clip((y - y_top) / max(0.05, y_bot - y_top), 0.0, 1.2)
        in_y = smoothstep(y_top - 0.02, y_top + 0.05, y) * (1.0 - smoothstep(y_bot - 0.06, 0.995, y))
        cur_w = base_w * np.power(np.clip(t, 0.0, 1.0), 0.62) * (1.0 + 0.18 * np.sin(t * 9.0 + cx * 5.0))
        local_x = warp_x - cx - 0.12 * np.sin(t * 5.2 + cx * 3.0) * (1.0 - t)
        val = np.where(in_y > 0.01, (cur_w - np.abs(local_x)) * in_y - (1.0 - in_y) * 0.35 + (n2 - 0.5) * 0.06 * in_y, -1.0)
        field = np.maximum(field, val)

    # Signed field: positive inside flame, negative outside
    shape = smoothstep(-0.015, 0.022, field)
    ink_outline = smoothstep(-0.032, -0.002, field) * (1.0 - smoothstep(0.015, 0.048, field))
    outer_halo = smoothstep(-0.14, 0.01, field) * (1.0 - shape) * 0.55

    # Exact manga phosphor-emerald color ramp (uploaded_media_3, 5, 7, 9):
    # Inner hot core: blinding yellow-white (#FFFFB2)
    # Mid body: electric chartreuse-lime (#A6FF3C)
    # Outer skirt & tongue tips: vivid emerald-jade (#28C456 -> #157D40)
    core_heat = np.clip(field * 2.25 + (1.0 - np.abs(warp_x)) * 0.32 + (n2 - 0.5) * 0.22, 0.0, 1.25)
    t1 = smoothstep(0.14, 0.54, core_heat)
    t2 = smoothstep(0.54, 0.98, core_heat)

    r = 0.12 + 0.50 * t1 + 0.38 * t2
    g = 0.58 + 0.38 * t1 + 0.04 * t2
    b = 0.26 - 0.05 * t1 + 0.52 * t2

    # Crisp dark forest-ink hand-drawn contour all the way around every pointed flame tip!
    r = r * (1.0 - 0.90 * ink_outline) + 0.03 * ink_outline
    g = g * (1.0 - 0.84 * ink_outline) + 0.13 * ink_outline
    b = b * (1.0 - 0.90 * ink_outline) + 0.05 * ink_outline

    r = np.where(shape > 0.05, r, 0.38)
    g = np.where(shape > 0.05, g, 0.98)
    b = np.where(shape > 0.05, b, 0.30)
    alpha = np.clip(np.maximum(shape, outer_halo) + ink_outline * 0.95, 0.0, 1.0)
    # Clean bottom fade so overlapping layers blend seamlessly on the player body
    alpha *= (1.0 - smoothstep(0.90, 0.995, y))

    save_rgba(TEX_POMI / "emerald_spirit_flame.png", np.stack([r, g, b, alpha], axis=-1))


def gen_emerald_spiral_vortex():
    """512x512 swirling phosphor-green vortex around the sword hilt (uploaded_media_8 bottom!)."""
    h, w = 512, 512
    yy, xx = np.mgrid[0:h, 0:w].astype(np.float32)
    u = (xx / (w - 1.0)) * 2.0 - 1.0
    v = (yy / (h - 1.0)) * 2.0 - 1.0
    rad = np.hypot(u, v)
    ang = np.arctan2(v, u)

    n = fbm(h, w, 9, 9, 4, seed=606)
    # 5 spiral flame arms curling inward tightly
    spiral_phase = 5.0 * ang + rad * 13.5 + (n - 0.5) * 2.6
    arms = smoothstep(-0.15, 0.55, np.cos(spiral_phase))
    ring_band = smoothstep(0.14, 0.32, rad) * (1.0 - smoothstep(0.72, 0.95, rad))
    # Swirling inner flame eye
    core_swirl = np.exp(-((rad - 0.28) / 0.16) ** 2) * (0.55 + 0.45 * np.cos(3.0 * ang + rad * 10.0))

    mask = np.clip(arms * ring_band + core_swirl * 0.75, 0.0, 1.0)
    hard = smoothstep(0.28, 0.52, mask)
    ink = smoothstep(0.18, 0.32, mask) * (1.0 - smoothstep(0.42, 0.56, mask)) * 0.85
    glow = smoothstep(0.06, 0.36, mask) * 0.48

    hot = smoothstep(0.55, 0.95, mask + (1.0 - rad) * 0.35)
    r = 0.24 + 0.72 * hot
    g = 0.84 + 0.16 * hot
    b = 0.22 + 0.42 * hot

    r = r * (1.0 - 0.85 * ink) + 0.03 * ink
    g = g * (1.0 - 0.78 * ink) + 0.15 * ink
    b = b * (1.0 - 0.85 * ink) + 0.05 * ink
    alpha = np.clip(np.maximum(hard, glow) + ink * 0.8, 0.0, 1.0)

    save_rgba(TEX_POMI / "emerald_spiral_vortex.png", np.stack([r, g, b, alpha], axis=-1))


def gen_false_world_crack():
    """512x512 crisp fine white cracked-glass spatial web (True-World right panel in manga!)."""
    h, w = 512, 512
    rng = np.random.default_rng(707)
    canvas = np.zeros((h, w), dtype=np.float32)

    def draw_seg(x0, y0, x1, y1, thickness, intensity):
        steps = int(max(abs(x1 - x0), abs(y1 - y0)) * 2.0) + 1
        ts = np.linspace(0.0, 1.0, steps)
        xs = x0 + (x1 - x0) * ts
        ys = y0 + (y1 - y0) * ts
        for px, py in zip(xs, ys):
            ix, iy = int(round(px)), int(round(py))
            for dy in range(-thickness, thickness + 1):
                for dx in range(-thickness, thickness + 1):
                    nx, ny = ix + dx, iy + dy
                    if 0 <= nx < w and 0 <= ny < h:
                        dist = math.hypot(dx, dy)
                        val = max(0.0, 1.0 - dist / (thickness + 0.65)) * intensity
                        if val > canvas[ny, nx]:
                            canvas[ny, nx] = val

    # Generate 28 long diagonal hairline spatial fracture streaks + branching micro-cracks
    for _ in range(28):
        x0 = rng.uniform(0, w)
        y0 = rng.uniform(0, h)
        ang = rng.uniform(0, math.tau)
        cur_x, cur_y = x0, y0
        segs = rng.integers(4, 9)
        for s in range(segs):
            length = rng.uniform(35, 115)
            ang += rng.uniform(-0.32, 0.32)
            nx = cur_x + math.cos(ang) * length
            ny = cur_y + math.sin(ang) * length
            draw_seg(cur_x, cur_y, nx, ny, 1 if s < 3 else 0, rng.uniform(0.45, 0.88))
            if rng.random() < 0.45:
                bang = ang + rng.choice([-1.0, 1.0]) * rng.uniform(0.35, 0.95)
                blen = rng.uniform(20, 65)
                draw_seg(nx, ny, nx + math.cos(bang) * blen, ny + math.sin(bang) * blen, 0, rng.uniform(0.28, 0.62))
            cur_x, cur_y = nx, ny

    # Crisp cool icy-white tint
    r = np.full((h, w), 0.92, dtype=np.float32)
    g = np.full((h, w), 0.96, dtype=np.float32)
    b = np.full((h, w), 1.00, dtype=np.float32)
    a = np.clip(canvas, 0.0, 0.92)
    save_rgba(TEX_POMI / "false_world_crack.png", np.stack([r, g, b, a], axis=-1))


def gen_ink_slice_strip():
    """512x256 horizontal charcoal-ink shear brushstrokes (uploaded_media_4 & 5!)."""
    h, w = 256, 512
    y = np.linspace(0.0, 1.0, h, dtype=np.float32)[:, None]
    x = np.linspace(0.0, 1.0, w, dtype=np.float32)[None, :]

    n_horiz = fbm(h, w, 28, 3, 4, seed=808)
    n_fine = fbm(h, w, 64, 6, 3, seed=811)
    # 5 ragged horizontal sheared ink bands
    bands = np.zeros((h, w), dtype=np.float32)
    for cy, half_h, x_shift in [(0.14, 0.075, 0.08), (0.34, 0.095, -0.05), (0.54, 0.085, 0.03),
                                (0.73, 0.090, -0.07), (0.89, 0.065, 0.05)]:
        dy = np.abs(y - cy + (n_horiz - 0.5) * 0.035)
        b_mask = 1.0 - smoothstep(half_h * 0.65, half_h, dy)
        edge_x = smoothstep(0.0 + max(0.0, x_shift), 0.14 + max(0.0, x_shift), x + (n_fine - 0.5) * 0.08) * \
                 (1.0 - smoothstep(0.86 + min(0.0, x_shift), 1.0 + min(0.0, x_shift), x + (n_fine - 0.5) * 0.08))
        bands = np.maximum(bands, b_mask * edge_x)

    # Dry-brush bristle streaks inside each dark charcoal-slate slab
    bristles = smoothstep(0.28, 0.62, n_fine)
    slab_shade = 0.08 + 0.14 * bristles
    rim = smoothstep(0.25, 0.55, bands) * (1.0 - smoothstep(0.70, 0.95, bands))

    r = slab_shade + 0.08 * rim
    g = slab_shade * 1.08 + 0.12 * rim
    b = slab_shade * 1.12 + 0.10 * rim
    a = np.clip(bands * (0.72 + 0.28 * bristles), 0.0, 0.95)
    save_rgba(TEX_POMI / "ink_slice_strip.png", np.stack([r, g, b, a], axis=-1))


def gen_pomi_gui_icon():
    """128x128 crisp diagonal manga icon of 破迷除信剑 (trapezoid steel collar + swept flame barbs)."""
    h, w = 128, 128
    yy, xx = np.mgrid[0:h, 0:w].astype(np.float32)
    u = xx / (w - 1.0)
    v = yy / (h - 1.0)
    ox, oy = 0.13, 0.87
    dx, dy = 0.76, -0.76
    L2 = dx * dx + dy * dy
    s = ((u - ox) * dx + (v - oy) * dy) / L2
    t = ((u - ox) * (-dy) + (v - oy) * dx) / L2
    at = np.abs(t)

    n = fbm(h, w, 12, 12, 3, seed=909)
    rgba = np.zeros((h, w, 4), dtype=np.float32)

    def blend(mask, cr, cg, cb, ca=1.0):
        m = np.clip(mask * ca, 0.0, 1.0)
        out_a = m + rgba[..., 3] * (1.0 - m)
        safe = np.maximum(1e-5, out_a)
        rgba[..., 0] = (cr * m + rgba[..., 0] * rgba[..., 3] * (1.0 - m)) / safe
        rgba[..., 1] = (cg * m + rgba[..., 1] * rgba[..., 3] * (1.0 - m)) / safe
        rgba[..., 2] = (cb * m + rgba[..., 2] * rgba[..., 3] * (1.0 - m)) / safe
        rgba[..., 3] = out_a

    # 1) Warm fiery halo behind blade
    blade_glow = np.exp(-((at / 0.14) ** 2)) * smoothstep(0.28, 0.42, s) * (1.0 - smoothstep(0.90, 1.08, s))
    blend(blade_glow, 1.0, 0.46, 0.10, 0.40)

    # 2) Sleek Borrow-Treasure flame blade with swept-UPWARD asymmetric flame tongues (s in 0.36..1.02)
    bs = np.clip((s - 0.36) / 0.66, 0.0, 1.0)
    bs_swept = bs - at * 1.45  # tilts flame barbs upward toward the blade tip!
    fin_l = np.maximum(
        np.exp(-((bs_swept - 0.24) / 0.075) ** 2) * 0.062,
        np.exp(-((bs_swept - 0.64) / 0.068) ** 2) * 0.048,
    )
    fin_r = np.maximum(
        np.exp(-((bs_swept - 0.44) / 0.070) ** 2) * 0.056,
        np.exp(-((bs_swept - 0.80) / 0.058) ** 2) * 0.038,
    )
    barbs = np.where(t < 0.0, fin_l, fin_r) * smoothstep(0.05, 0.15, bs) * (1.0 - smoothstep(0.86, 0.98, bs))
    bw = (0.055 * (1.0 - bs * 0.78) + 0.036 * np.exp(-((bs - 0.04) / 0.07) ** 2)) + barbs
    bd = at - bw
    b_in = (1.0 - smoothstep(-0.008, 0.008, bd)) * smoothstep(0.35, 0.38, s) * (1.0 - smoothstep(0.97, 1.03, s))
    b_ink = smoothstep(-0.020, -0.004, bd) * (1.0 - smoothstep(0.004, 0.017, bd)) * smoothstep(0.35, 0.38, s) * (1.0 - smoothstep(0.97, 1.03, s))

    core = 1.0 - np.clip(at / np.maximum(0.012, bw * 0.85), 0.0, 1.0)
    heat = bs * 0.45 + core * 0.70 + (n - 0.5) * 0.12
    c1 = smoothstep(0.15, 0.50, heat)
    c2 = smoothstep(0.50, 0.88, heat)
    blend(b_in, 0.88 + 0.12 * c1, 0.18 + 0.52 * c1 + 0.28 * c2, 0.05 + 0.12 * c1 + 0.75 * c2, 1.0)
    blend(b_ink, 0.12, 0.02, 0.02, 0.94)

    # 3) Dual-rail mechanical steel hilt (s in 0.06..0.32)
    hilt_s = smoothstep(0.05, 0.07, s) * (1.0 - smoothstep(0.31, 0.33, s))
    rail = (smoothstep(0.014, 0.020, at) * (1.0 - smoothstep(0.038, 0.045, at))) * hilt_s
    ribs = (1.0 - smoothstep(0.014, 0.022, at)) * smoothstep(0.45, 0.8, np.sin(s * 95.0)) * hilt_s
    hilt_ink = (smoothstep(0.038, 0.045, at) * (1.0 - smoothstep(0.050, 0.057, at))) * hilt_s
    blend(rail, 0.66, 0.72, 0.78, 1.0)
    blend(ribs, 0.30, 0.34, 0.40, 1.0)
    blend(hilt_ink, 0.07, 0.09, 0.12, 1.0)

    # 4) Flared trapezoidal dark-steel guard collar with crimson emblem (uploaded_media_6!)
    gs = (s - 0.345) / 0.055
    guard_w = 0.068 + 0.022 * np.clip(gs + 0.5, 0.0, 1.0)
    guard_box = (1.0 - smoothstep(0.82, 1.02, np.abs(gs))) * (1.0 - smoothstep(guard_w - 0.010, guard_w + 0.008, at))
    guard_ink = (1.0 - smoothstep(0.85, 1.15, np.abs(gs))) * (1.0 - smoothstep(guard_w + 0.002, guard_w + 0.018, at)) * (1.0 - guard_box)
    guard_rune = 1.0 - smoothstep(0.026, 0.038, np.hypot(s - 0.345, t))
    blend(guard_ink, 0.06, 0.07, 0.10, 1.0)
    blend(guard_box, 0.30, 0.34, 0.40, 1.0)
    blend(guard_rune, 1.0, 0.22, 0.12, 1.0)

    # 5) Circular crimson-rune pommel (s ~ 0.035)
    pom_r = np.hypot(s - 0.035, t)
    pom_body = 1.0 - smoothstep(0.048, 0.058, pom_r)
    pom_rune = 1.0 - smoothstep(0.022, 0.032, pom_r)
    blend(pom_body, 0.22, 0.26, 0.32, 1.0)
    blend(pom_rune, 1.0, 0.20, 0.12, 1.0)

    save_rgba(TEX_ITEM / "po_mi_chu_xin.png", rgba)


def gen_false_world_seal_icon():
    """128x128 razor-crisp manga seal icon for 假世真界预取身 (split False/True disc + emerald flame spirit & eye)."""
    h, w = 128, 128
    yy, xx = np.mgrid[0:h, 0:w].astype(np.float32)
    u = (xx / (w - 1.0)) * 2.0 - 1.0
    v = (yy / (h - 1.0)) * 2.0 - 1.0
    rad = np.hypot(u, v)
    n = fbm(h, w, 9, 9, 3, seed=999)

    rgba = np.zeros((h, w, 4), dtype=np.float32)

    def blend(mask, cr, cg, cb, ca=1.0):
        m = np.clip(mask * ca, 0.0, 1.0)
        out_a = m + rgba[..., 3] * (1.0 - m)
        safe = np.maximum(1e-5, out_a)
        rgba[..., 0] = (cr * m + rgba[..., 0] * rgba[..., 3] * (1.0 - m)) / safe
        rgba[..., 1] = (cg * m + rgba[..., 1] * rgba[..., 3] * (1.0 - m)) / safe
        rgba[..., 2] = (cb * m + rgba[..., 2] * rgba[..., 3] * (1.0 - m)) / safe
        rgba[..., 3] = out_a

    # 1) Crisp split disc: left crimson-terracotta False World vs right cold slate-blue True World
    seam = 0.06 * np.sin(v * 15.0) + (n - 0.5) * 0.05
    disc = 1.0 - smoothstep(0.76, 0.82, rad)
    disc_rim = smoothstep(0.73, 0.78, rad) * (1.0 - smoothstep(0.82, 0.87, rad))
    left = (1.0 - smoothstep(seam - 0.025, seam + 0.025, u)) * disc
    right = smoothstep(seam - 0.025, seam + 0.025, u) * disc
    seam_ink = np.exp(-((u - seam) / 0.038) ** 2) * disc
    # Fine diagonal crack line on the cold True World right half
    crack = np.exp(-((u - 0.35 - v * 0.45) / 0.022) ** 2) * right * 0.75

    blend(left, 0.72, 0.26, 0.21, 0.96)
    blend(right, 0.30, 0.38, 0.49, 0.96)
    blend(crack, 0.92, 0.96, 1.0, 0.85)
    blend(seam_ink, 0.05, 0.04, 0.05, 0.98)
    blend(disc_rim, 0.06, 0.14, 0.08, 0.96)

    # 2) Sharp rising 3-tongue phosphor-emerald spirit flame silhouette (clean, unmistakable at 16px!)
    field = np.full((h, w), -1.0, dtype=np.float32)
    for cx, y0, y1, bw in [(0.0, -0.84, 0.68, 0.34), (-0.28, -0.45, 0.64, 0.24), (0.28, -0.38, 0.64, 0.24)]:
        t = np.clip((v - y0) / (y1 - y0), 0.0, 1.0)
        in_y = smoothstep(y0 - 0.03, y0 + 0.06, v) * (1.0 - smoothstep(y1 - 0.10, y1 + 0.05, v))
        cw = bw * np.sin(t * math.pi * 0.78 + 0.12) * (0.45 + 0.75 * t)
        lx = u - cx - 0.07 * np.sin(t * 7.0 + cx * 4.0)
        val = np.where(in_y > 0.01, (cw - np.abs(lx)) * in_y - (1.0 - in_y) * 0.35, -1.0)
        field = np.maximum(field, val)

    f_body = smoothstep(-0.015, 0.025, field)
    f_ink = smoothstep(-0.055, -0.008, field) * (1.0 - smoothstep(0.012, 0.045, field))
    f_hot = np.clip(field * 3.4, 0.0, 1.0)
    blend(f_ink, 0.03, 0.14, 0.05, 0.98)
    blend(f_body, 0.24 + 0.74 * f_hot, 0.86 + 0.14 * f_hot, 0.26 + 0.56 * f_hot * f_hot, 1.0)

    # 3) Piercing emerald eye glyph at heart of flame
    eye_d = np.hypot(u * 0.9, (v - 0.06) * 1.45)
    eye_dark = 1.0 - smoothstep(0.20, 0.25, eye_d)
    eye_ring = np.exp(-((eye_d - 0.15) / 0.04) ** 2)
    eye_core = 1.0 - smoothstep(0.04, 0.08, eye_d)
    blend(eye_dark, 0.03, 0.12, 0.05, 0.88)
    blend(eye_ring, 0.25, 1.0, 0.42, 0.98)
    blend(eye_core, 1.0, 1.0, 0.86, 1.0)

    save_rgba(TEX_ITEM / "false_world_body.png", rgba)


if __name__ == "__main__":
    gen_pomi_steel_rail()
    gen_pomi_crimson_emblem()
    gen_pomi_flame_blade()
    gen_pomi_slash_arc()
    gen_emerald_spirit_flame()
    gen_emerald_spiral_vortex()
    gen_false_world_crack()
    gen_ink_slice_strip()
    gen_pomi_gui_icon()
    gen_false_world_seal_icon()
    print("ALL 10 FALSE-WORLD / PO-MI TEXTURES GENERATED.")

#!/usr/bin/env python3
"""
Procedural High-Res Manga Texture Suite for 「假世真界预取身」 & 「破迷除信剑」 (v2 — Artisan Rebirth).

Strictly matches the painterly 《日月同错》 ink-and-gouache palette:
  - Luminous pale cream-yellow (#FFFFC8 -> #E8FF84) core
  - Delicate spring-chartreuse (#B8F26C) spirit torso
  - Muted painterly sage-jade (#68A470 -> #437652) tattered flame cloak
  - Razor-sharp hand-drawn charcoal-forest ink (#101A14) outlines (NO toxic neon slime!)
  - Organic anti-aliased 1024px torn ink seam, subtle terracotta rock-shard vignette,
    ultra-fine shattered glass refraction web, and organic painterly ink-shear strata.
"""

from pathlib import Path
import math
import numpy as np
from PIL import Image, ImageDraw, ImageFilter

ROOT = Path(__file__).resolve().parents[2]
TEX_ITEM = ROOT / "src/main/resources/assets/wanyeyouri/textures/item"
TEX_POMI = TEX_ITEM / "pomi"
TEX_POMI.mkdir(parents=True, exist_ok=True)


def smoothstep(edge0, edge1, x):
    t = np.clip((x - edge0) / (edge1 - edge0 + 1e-8), 0.0, 1.0)
    return t * t * (3.0 - 2.0 * t)


def value_noise(h, w, scale, seed=0):
    rng = np.random.default_rng(seed)
    gh = max(2, int(math.ceil(h / scale)) + 2)
    gw = max(2, int(math.ceil(w / scale)) + 2)
    grid = rng.random((gh, gw), dtype=np.float32)
    ys = np.linspace(0, gh - 2, h, dtype=np.float32)
    xs = np.linspace(0, gw - 2, w, dtype=np.float32)
    yi = np.floor(ys).astype(np.int32)
    xi = np.floor(xs).astype(np.int32)
    yf = ys - yi
    xf = xs - xi
    sy = yf * yf * (3.0 - 2.0 * yf)
    sx = xf * xf * (3.0 - 2.0 * xf)
    v00 = grid[yi[:, None], xi[None, :]]
    v10 = grid[yi[:, None], xi[None, :] + 1]
    v01 = grid[yi[:, None] + 1, xi[None, :]]
    v11 = grid[yi[:, None] + 1, xi[None, :] + 1]
    top = v00 * (1.0 - sx[None, :]) + v10 * sx[None, :]
    bot = v01 * (1.0 - sx[None, :]) + v11 * sx[None, :]
    return top * (1.0 - sy[:, None]) + bot * sy[:, None]


def fbm(h, w, scales, weights, seed=0):
    acc = np.zeros((h, w), dtype=np.float32)
    wsum = 0.0
    for i, (sc, wt) in enumerate(zip(scales, weights)):
        acc += value_noise(h, w, sc, seed=seed + i * 31) * wt
        wsum += wt
    return acc / max(wsum, 1e-6)


def save_rgba(arr, path):
    out = np.clip(arr * 255.0, 0, 255).astype(np.uint8)
    Image.fromarray(out, mode="RGBA").save(path)
    print(f"  wrote {path.relative_to(ROOT)} ({out.shape[1]}x{out.shape[0]})")


# =============================================================================
# 1. Articulated Player Spirit-Body Skin UV (256x256 = 4x MC 64x64 player UV!)
#    Replaces gray Steve completely: luminous cream-yellow head/chest ->
#    spring chartreuse arms/torso -> painterly sage-jade waist/legs + glowing green manga eyes!
# =============================================================================
def gen_spirit_body_skin():
    S = 512  # 8 pixels per MC UV pixel — razor-crisp even in close-up hero shots!
    k = 8
    img = np.zeros((S, S, 4), dtype=np.float32)

    # Painterly noise field for living flame-gouache brush texture across UV
    n1 = fbm(S, S, [52, 24, 10], [0.55, 0.30, 0.15], seed=701)
    n2 = fbm(S, S, [36, 14], [0.65, 0.35], seed=733)

    # Palette stops (exact 《日月同错》 high-key luminous spirit flame!)
    c_core = np.array([1.00, 1.00, 0.84], dtype=np.float32)    # incandescent warm cream-yellow
    c_lime = np.array([0.86, 0.99, 0.52], dtype=np.float32)    # luminous pale chartreuse
    c_mid  = np.array([0.60, 0.87, 0.48], dtype=np.float32)    # painterly spring green
    c_jade = np.array([0.36, 0.62, 0.43], dtype=np.float32)    # atmospheric sage-jade cloak
    c_deep = np.array([0.20, 0.39, 0.28], dtype=np.float32)    # deep shadow jade fold
    c_ink  = np.array([0.06, 0.11, 0.08], dtype=np.float32)    # hand-inked charcoal-forest line

    def fill_part(ux0, uy0, uw, uh, top_t, bot_t, ink_vein_strength=0.40):
        """Fill a UV rectangle (in MC 64x64 coordinates) with vertical flame gradient + ink strokes."""
        x0, y0 = ux0 * k, uy0 * k
        x1, y1 = (ux0 + uw) * k, (uy0 + uh) * k
        ph, pw = y1 - y0, x1 - x0
        yv = np.linspace(0.0, 1.0, ph, dtype=np.float32)[:, None]
        xv = np.linspace(0.0, 1.0, pw, dtype=np.float32)[None, :]
        ln = n1[y0:y1, x0:x1]
        rn = n2[y0:y1, x0:x1]
        t = top_t * (1.0 - yv) + bot_t * yv + (ln - 0.5) * 0.26
        center_boost = (1.0 - np.abs(xv - 0.5) * 2.0) * 0.14
        t = np.clip(t - center_boost, 0.0, 1.0)

        m1 = smoothstep(0.0, 0.30, t)
        m2 = smoothstep(0.30, 0.64, t)
        m3 = smoothstep(0.64, 0.90, t)
        m4 = smoothstep(0.88, 1.00, t)
        rgb = c_core * (1.0 - m1[..., None]) + c_lime * m1[..., None]
        rgb = rgb * (1.0 - m2[..., None]) + c_mid * m2[..., None]
        rgb = rgb * (1.0 - m3[..., None]) + c_jade * m3[..., None]
        rgb = rgb * (1.0 - m4[..., None]) + c_deep * m4[..., None]

        # Delicate hand-drawn curved ink flame-ripple lines inside shaded jade zones
        ridge = np.abs(np.sin((yv * 5.0 + (rn - 0.5) * 2.4 + xv * 1.2) * math.pi))
        ink_line = (1.0 - smoothstep(0.0, 0.055, ridge)) * ink_vein_strength * smoothstep(0.24, 0.78, t)
        rgb = rgb * (1.0 - ink_line[..., None]) + c_ink * ink_line[..., None]

        # Subtle luminous painterly highlight
        hi = smoothstep(0.66, 0.88, ln) * (1.0 - t * 0.65) * 0.26
        rgb = np.clip(rgb + hi[..., None] * np.array([0.24, 0.26, 0.16], dtype=np.float32), 0.0, 1.0)

        img[y0:y1, x0:x1, :3] = rgb
        img[y0:y1, x0:x1, 3] = 1.0

    # Fill base so no UV seam ever leaks
    fill_part(0, 0, 64, 64, 0.15, 0.65, 0.18)

    # --- HEAD (0..32, 0..16): radiant warm cream-yellow flame head ---
    fill_part(0, 0, 32, 16, 0.00, 0.22, 0.14)
    fill_part(8, 0, 8, 8, 0.00, 0.10, 0.08)
    fill_part(8, 8, 8, 8, 0.00, 0.18, 0.06)

    # --- TORSO (16..40, 16..32): blazing cream-yellow upper chest -> chartreuse -> sage-jade coat ---
    fill_part(16, 16, 24, 16, 0.04, 0.78, 0.36)
    img[32*k:48*k, 16*k:40*k, 3] = 0.0
    img[0:16*k, 32*k:64*k, 3] = 0.0

    # --- RIGHT ARM (40..56, 16..32) & LEFT ARM (32..48, 48..64) ---
    fill_part(40, 16, 16, 16, 0.06, 0.56, 0.32)
    fill_part(32, 48, 16, 16, 0.06, 0.56, 0.32)
    img[32*k:48*k, 40*k:56*k, 3] = 0.0
    img[48*k:64*k, 48*k:64*k, 3] = 0.0

    # --- RIGHT LEG (0..16, 16..32) & LEFT LEG (16..32, 48..64): muted sage-jade coat lower ---
    fill_part(0, 16, 16, 16, 0.46, 0.96, 0.48)
    fill_part(16, 48, 16, 16, 0.46, 0.96, 0.48)
    img[32*k:48*k, 0:16*k, 3] = 0.0
    img[48*k:64*k, 0:16*k, 3] = 0.0

    pil = Image.fromarray(np.clip(img * 255.0, 0, 255).astype(np.uint8), mode="RGBA")
    draw = ImageDraw.Draw(pil, "RGBA")

    # --- Head Front (MC x=8..16, y=8..16 -> px 64..128, 64..128): fierce manga emerald eyes! ---
    # Matching uploaded_media_3 bottom-right inset: sharp slanted black upper lash, crisp white sclera,
    # vibrant emerald iris ring + bright pale-chartreuse core + tiny specular catchlight!
    for side in (-1, 1):
        # Center of each eye on the 64px-wide face (64..128)
        cx = 81 if side < 0 else 111
        cy = 102
        ew = 11  # half-width
        eh = 5   # half-height
        # Slanted almond sclera polygon (angled slightly inward toward nose for fierce gaze!)
        inner_drop = 2
        outer_lift = -2
        if side < 0:
            p_out = (cx - ew, cy + outer_lift)
            p_in  = (cx + ew, cy + inner_drop)
            p_top1 = (cx - ew + 5, cy - eh)
            p_top2 = (cx + ew - 4, cy - eh + 2)
            p_bot1 = (cx - ew + 5, cy + eh)
            p_bot2 = (cx + ew - 4, cy + eh + 1)
        else:
            p_out = (cx + ew, cy + outer_lift)
            p_in  = (cx - ew, cy + inner_drop)
            p_top1 = (cx + ew - 5, cy - eh)
            p_top2 = (cx - ew + 4, cy - eh + 2)
            p_bot1 = (cx + ew - 5, cy + eh)
            p_bot2 = (cx - ew + 4, cy + eh + 1)

        # Bright ivory-mint sclera
        draw.polygon([p_out, p_top1, p_top2, p_in, p_bot2, p_bot1], fill=(240, 255, 224, 255))
        # Vivid emerald iris outer ring + incandescent chartreuse inner ring + white glint
        ix = cx + (1 if side < 0 else -1)
        iy = cy + 1
        draw.ellipse([ix - 5, iy - 5, ix + 5, iy + 5], fill=(26, 148, 56, 255))
        draw.ellipse([ix - 3, iy - 3, ix + 3, iy + 3], fill=(138, 255, 102, 255))
        draw.ellipse([ix - 1, iy - 1, ix + 1, iy + 1], fill=(248, 255, 226, 255))
        draw.point((ix - 2, iy - 2), fill=(255, 255, 255, 255))
        # Crisp bold tapered manga upper eyelid ink stroke
        draw.line([p_out, p_top1, p_top2, p_in], fill=(12, 22, 14, 255), width=3)
        # Subtle delicate lower lid stroke
        draw.line([p_out, p_bot1, p_bot2, p_in], fill=(26, 62, 34, 210), width=1)
        # Fierce thin slanted eyebrow ink flick just above
        by_out = cy - eh - 5
        by_in  = cy - eh - 2
        draw.line([(p_out[0], by_out), (p_in[0], by_in)], fill=(18, 42, 24, 195), width=2)

    # Pure luminous painterly gouache across torso (subtle sunlit cream upper chest fading smoothly into sage-jade waist)
    overlay = Image.new("RGBA", (S, S), (0, 0, 0, 0))
    odraw = ImageDraw.Draw(overlay, "RGBA")
    # Soft diagonal manga flame-shadow flanks on lower torso sides (NO boxy vertical stripes or stiff waist curve!)
    odraw.polygon([(160, 198), (174, 214), (182, 256), (160, 256)], fill=(44, 96, 62, 74))
    odraw.polygon([(224, 198), (210, 214), (202, 256), (224, 256)], fill=(44, 96, 62, 74))
    odraw.rectangle([160, 232, 224, 256], fill=(38, 84, 56, 62))
    overlay = overlay.filter(ImageFilter.GaussianBlur(radius=6))
    pil = Image.alpha_composite(pil, overlay)

    out_path = TEX_POMI / "spirit_body_skin.png"
    pil.save(out_path)
    print(f"  wrote {out_path.relative_to(ROOT)} ({S}x{S})")


# =============================================================================
# 2. Painterly Tattered Jade-Emerald Flame Coat Ribbon (512x512)
#    Matches uploaded_media_3 & 6: graceful wind-swept ragged sage-jade cloth-flame
#    with razor-sharp hand-drawn black-ink outer contour & inner fold lines!
# =============================================================================
def gen_jade_coat_ribbon():
    H, W = 512, 512
    yy, xx = np.mgrid[0:H, 0:W].astype(np.float32)
    u = xx / (W - 1.0)  # 0 = attached waist root (left), 1 = tattered trailing flame tip (right)
    v = yy / (H - 1.0)  # vertical cross-section

    n1 = fbm(H, W, [70, 32, 14, 6], [0.48, 0.28, 0.16, 0.08], seed=811)
    n2 = fbm(H, W, [40, 18, 8], [0.55, 0.30, 0.15], seed=857)

    # Organic wind-swept S-curve centerline + multi-pronged tattered trailing silhouette!
    center = 0.50 + 0.11 * np.sin(u * 4.2 - 0.5) * u + (n1 - 0.5) * 0.14 * (0.3 + 0.7 * u)
    # Taper gently then split into 3 ragged painterly flame tails near u > 0.58
    base_half = 0.32 * (1.0 - 0.55 * (u ** 1.35)) + 0.06 * np.sin(u * 9.0) * (1.0 - u)
    # Add sweeping tattered tongues along top and bottom edges
    lick_top = 0.11 * np.maximum(0.0, np.sin(u * 13.0 + 0.4)) * (0.25 + 0.75 * u)
    lick_bot = 0.12 * np.maximum(0.0, np.sin(u * 11.0 + 2.3)) * (0.25 + 0.75 * u)

    dv = v - center
    half_w = base_half + np.where(dv < 0, lick_top, lick_bot) + (n2 - 0.5) * 0.09
    # Carve dramatic sharp notch cuts into the trailing tip (u > 0.65)
    tip_notch = smoothstep(0.62, 0.96, u) * (0.5 + 0.5 * np.cos((dv * 18.0 + n1 * 3.0) * math.pi)) * 0.20
    eff_half = np.maximum(0.0, half_w - tip_notch)

    # Signed distance inside ribbon (> 0 inside)
    in_u = smoothstep(0.0, 0.06, u) * (1.0 - smoothstep(0.92, 0.995, u))
    d_in = (eff_half - np.abs(dv)) * in_u

    # Hard crisp manga silhouette + dark charcoal-forest hand-inked border!
    alpha = smoothstep(0.002, 0.014, d_in)
    ink_rim = smoothstep(0.002, 0.012, d_in) * (1.0 - smoothstep(0.016, 0.032, d_in))

    # Color progression: bright pale chartreuse at waist root -> painterly sage-jade -> deep smoky emerald tip
    c_root = np.array([0.86, 1.00, 0.56], dtype=np.float32)
    c_mid  = np.array([0.50, 0.80, 0.52], dtype=np.float32)
    c_jade = np.array([0.33, 0.59, 0.42], dtype=np.float32)
    c_dark = np.array([0.19, 0.37, 0.27], dtype=np.float32)
    c_ink  = np.array([0.05, 0.09, 0.07], dtype=np.float32)

    grad = np.clip(u * 1.10 + (n1 - 0.5) * 0.24, 0.0, 1.0)
    rgb = c_root * (1.0 - smoothstep(0.0, 0.38, grad)[..., None]) + c_mid * smoothstep(0.0, 0.38, grad)[..., None]
    rgb = rgb * (1.0 - smoothstep(0.36, 0.74, grad)[..., None]) + c_jade * smoothstep(0.36, 0.74, grad)[..., None]
    rgb = rgb * (1.0 - smoothstep(0.72, 1.0, grad)[..., None]) + c_dark * smoothstep(0.72, 1.0, grad)[..., None]

    # Hand-drawn manga cloth-fold ink streaks sweeping longitudinally along the flowing cloak!
    fold_wave = np.abs(np.sin((dv * 11.0 + u * 2.2 + (n2 - 0.5) * 2.0) * math.pi))
    fold_ink = (1.0 - smoothstep(0.0, 0.065, fold_wave)) * smoothstep(0.18, 0.72, u) * 0.65 * smoothstep(0.02, 0.08, d_in)
    # Subtle pale-lime top rim light catching the upper edge
    top_light = smoothstep(-0.08, -0.22, dv) * (1.0 - u * 0.6) * 0.32
    rgb = np.clip(rgb + top_light[..., None] * np.array([0.38, 0.42, 0.24], dtype=np.float32), 0.0, 1.0)

    ink_mask = np.clip(ink_rim * 0.95 + fold_ink, 0.0, 1.0)
    rgb = rgb * (1.0 - ink_mask[..., None]) + c_ink * ink_mask[..., None]

    rgba = np.zeros((H, W, 4), dtype=np.float32)
    rgba[..., :3] = rgb
    rgba[..., 3] = alpha * 0.94
    save_rgba(rgba, TEX_POMI / "jade_coat_ribbon.png")


# =============================================================================
# 3. Sculptural Sweeping Multi-Tongued Manga Flame Hair & Shoulder Crest (512x512)
#    Replaces skinny needle spikes with rich 3-tongued blazing cream-yellow manga fire wave
#    with razor-crisp black ink contours — breaks the boxy MC head/shoulder silhouette 1:1!
# =============================================================================
def gen_flame_tuft():
    H, W = 512, 512
    yy, xx = np.mgrid[0:H, 0:W].astype(np.float32)
    u = xx / (W - 1.0)
    v = 1.0 - yy / (H - 1.0)  # 0 = wide attached root, 1 = sweeping fiery tips

    n1 = fbm(H, W, [64, 28, 12], [0.55, 0.30, 0.15], seed=907)
    n2 = fbm(H, W, [36, 16], [0.65, 0.35], seed=941)

    # 3 sweeping wind-blown manga flame tongues uniting seamlessly at a broad base (v < 0.35)!
    def tongue_sdf(cx0, sweep, height, base_w, ph):
        t = np.clip(v / max(height, 1e-4), 0.0, 1.2)
        spine = cx0 + sweep * (t ** 1.25) + 0.055 * np.sin(t * 4.8 + ph) * t + (n1 - 0.5) * 0.07 * t
        hw = base_w * np.maximum(0.0, 1.0 - (t ** 0.88)) * (0.85 + 0.25 * np.sin(t * 3.1))
        hw *= np.where(v <= height, 1.0, 0.0)
        return hw - np.abs(u - spine)

    d_left  = tongue_sdf(0.28, -0.10, 0.78, 0.22, 0.4)
    d_main  = tongue_sdf(0.49,  0.14, 0.96, 0.28, 1.5)
    d_right = tongue_sdf(0.70,  0.18, 0.72, 0.22, 2.9)
    # Broad curved base mantle connecting all 3 tongues cleanly so it overlaps the cube top seamlessly!
    base_dome = (0.40 * (1.0 - smoothstep(0.18, 0.48, v)) - np.abs(u - 0.50)) * (1.0 - smoothstep(0.32, 0.50, v))
    d_in = np.maximum(np.maximum(d_left, d_main), np.maximum(d_right, base_dome))
    # Taper softly at very bottom edge so it blends into head/shoulders without a hard flat bar
    d_in *= smoothstep(0.0, 0.05, v)

    alpha = smoothstep(0.002, 0.016, d_in)
    # Crisp hand-drawn manga black ink contour on upper/side flame edges (fading out along attached root v < 0.12!)
    ink_rim = smoothstep(0.002, 0.014, d_in) * (1.0 - smoothstep(0.018, 0.036, d_in)) * smoothstep(0.06, 0.22, v)

    c_white = np.array([1.00, 1.00, 0.86], dtype=np.float32)
    c_yel   = np.array([0.92, 1.00, 0.56], dtype=np.float32)
    c_lime  = np.array([0.62, 0.91, 0.48], dtype=np.float32)
    c_ink   = np.array([0.06, 0.11, 0.08], dtype=np.float32)

    grad = np.clip(v * 0.90 + (n2 - 0.5) * 0.24 - d_in * 1.15, 0.0, 1.0)
    rgb = c_white * (1.0 - smoothstep(0.0, 0.46, grad)[..., None]) + c_yel * smoothstep(0.0, 0.46, grad)[..., None]
    rgb = rgb * (1.0 - smoothstep(0.46, 0.95, grad)[..., None]) + c_lime * smoothstep(0.46, 0.95, grad)[..., None]

    # Delicate internal curved manga flame-hair ink wisps inside the crest
    wisp = np.abs(np.sin((u * 7.5 - v * 2.2 + (n1 - 0.5) * 2.0) * math.pi))
    inner_ink = (1.0 - smoothstep(0.0, 0.045, wisp)) * smoothstep(0.22, 0.72, v) * smoothstep(0.04, 0.10, d_in) * 0.48
    ink_mask = np.clip(ink_rim * 0.94 + inner_ink, 0.0, 1.0)
    rgb = rgb * (1.0 - ink_mask[..., None]) + c_ink * ink_mask[..., None]

    rgba = np.zeros((H, W, 4), dtype=np.float32)
    rgba[..., :3] = rgb
    rgba[..., 3] = alpha * 0.97
    save_rgba(rgba, TEX_POMI / "flame_tuft.png")


# =============================================================================
# 4. Ultra-Crisp 256x1024 Hand-Torn Manga Vertical Seam (false_world_seam.png)
#    Sub-pixel smooth organic torn paper ink rip — ZERO 8-bit staircase pixels!
# =============================================================================
def gen_false_world_seam():
    H, W = 1024, 256
    yy, xx = np.mgrid[0:H, 0:W].astype(np.float32)
    ny = yy / (H - 1.0)
    nx = xx / (W - 1.0)

    # 1D high-detail organic hand-torn curve x_seam(y)
    rng = np.random.default_rng(1201)
    y_norm = np.linspace(0.0, 1.0, H, dtype=np.float32)
    seam_x = np.full(H, 0.50, dtype=np.float32)
    for freq, amp, ph in [(3.5, 0.09, 0.4), (8.2, 0.055, 1.7), (19.0, 0.032, 0.9),
                          (43.0, 0.017, 2.3), (97.0, 0.009, 0.2), (190.0, 0.0045, 1.1)]:
        seam_x += np.sin(y_norm * freq * math.tau + ph) * amp
    # Add sharp paper-tear crinkles via smoothed random walk
    crinkle = rng.normal(0.0, 1.0, H).astype(np.float32)
    kernel = np.array([0.1, 0.2, 0.4, 0.2, 0.1], dtype=np.float32)
    for _ in range(3):
        crinkle = np.convolve(crinkle, kernel, mode="same")
    seam_x += crinkle * 0.018

    dx = nx - seam_x[:, None]  # <0 left (False World), >0 right (True World)
    # Razor-crisp hand-torn black manga ink edge (1:1 uploaded_media_3 & 6 — NO wide green ribbon!)
    ink_half = 0.018 + 0.008 * np.sin(y_norm * 31.0)[:, None] + 0.005 * np.abs(crinkle)[:, None]

    # Pitch-black torn manga paper border
    ink_mask = 1.0 - smoothstep(ink_half * 0.70, ink_half * 1.15, np.abs(dx))
    # Subtle warm terracotta-paper hairline shadow just left of the rip
    left_shadow = smoothstep(-0.14, -ink_half * 0.8, dx) * (1.0 - smoothstep(-ink_half * 0.7, 0.0, dx))
    # Whisper-thin icy-white cracked glass glint hugging right edge of the rip
    right_glint = smoothstep(ink_half * 0.6, ink_half * 1.3, dx) * (1.0 - smoothstep(ink_half * 1.3, 0.075, dx))

    rgba = np.zeros((H, W, 4), dtype=np.float32)
    col_left = np.array([0.62, 0.22, 0.18], dtype=np.float32)
    col_right = np.array([0.86, 0.92, 0.98], dtype=np.float32)
    col_ink = np.array([0.04, 0.03, 0.05], dtype=np.float32)

    a_left = left_shadow * 0.24
    a_right = right_glint * 0.36
    a_ink = ink_mask * 0.98

    rgb = col_left * a_left[..., None] + col_right * a_right[..., None]
    a_bg = np.clip(a_left + a_right, 0.0, 1.0)
    rgb = np.where(a_bg[..., None] > 1e-4, rgb / np.maximum(a_bg[..., None], 1e-4), 0.0)
    out_a = a_ink + a_bg * (1.0 - a_ink)
    out_rgb = (col_ink * a_ink[..., None] + rgb * (a_bg * (1.0 - a_ink))[..., None]) / np.maximum(out_a[..., None], 1e-4)

    rgba[..., :3] = out_rgb
    rgba[..., 3] = out_a
    save_rgba(rgba, TEX_POMI / "false_world_seam.png")


# =============================================================================
# 5. Painterly Crimson-Terracotta False-World Frame & Rock Shards (1024x1024)
#    Replaces ugly flat left margin rectangles with authentic uploaded_media_3 & 6
#    warm dusk-terracotta watercolor wash + hand-inked floating dark-crimson debris shards!
# =============================================================================
def gen_false_world_left_frame():
    H, W = 1024, 1024
    yy, xx = np.mgrid[0:H, 0:W].astype(np.float32)
    u = xx / (W - 1.0)
    v = yy / (H - 1.0)

    n = fbm(H, W, [160, 72, 28], [0.55, 0.30, 0.15], seed=1307)
    # Soft organic watercolor edge wash (richest at top-left & bottom-left, ultra-transparent in center!)
    edge_left = (1.0 - smoothstep(0.0, 0.38, u))
    edge_top = (1.0 - smoothstep(0.0, 0.30, v))
    edge_bot = smoothstep(0.68, 1.0, v)
    wash = np.clip(0.10 + 0.34 * edge_left + 0.28 * edge_top + 0.24 * edge_bot, 0.0, 0.62)
    wash *= (0.82 + 0.32 * n)
    # Feather cleanly toward u=1.0 so NO straight vertical scissor line ever appears behind the wavy rip!
    wash *= (1.0 - smoothstep(0.90, 1.0, u))

    c_warm = np.array([0.74, 0.25, 0.19], dtype=np.float32)   # dusk terracotta-crimson
    c_deep = np.array([0.42, 0.11, 0.10], dtype=np.float32)   # deep shadow rust-red
    depth = np.clip(edge_left * 0.6 + edge_top * 0.6 + edge_bot * 0.5, 0.0, 1.0)
    rgb = c_warm * (1.0 - depth[..., None]) + c_deep * depth[..., None]

    rgba = np.zeros((H, W, 4), dtype=np.float32)
    rgba[..., :3] = rgb
    rgba[..., 3] = wash

    # Add subtle hand-inked floating crimson-rust rock shards & manga dust strokes along outer edges ONLY!
    pil = Image.fromarray(np.clip(rgba * 255.0, 0, 255).astype(np.uint8), mode="RGBA")
    draw = ImageDraw.Draw(pil)
    rng = np.random.default_rng(1411)

    # 16 painterly two-facet shaded terracotta manga rock shards strictly in outer margin corners
    for _ in range(16):
        zone = rng.integers(0, 3)
        if zone == 0:  # left edge
            cx, cy = rng.uniform(20, 145), rng.uniform(40, H - 40)
        elif zone == 1:  # top edge
            cx, cy = rng.uniform(60, W - 100), rng.uniform(18, 115)
        else:  # bottom-left corner
            cx, cy = rng.uniform(28, 300), rng.uniform(H - 135, H - 24)
        rad = rng.uniform(16, 40)
        npts = int(rng.integers(5, 8))
        angs = np.sort(rng.uniform(0, math.tau, npts))
        pts = [(cx + math.cos(a) * rad * rng.uniform(0.62, 1.15),
                cy + math.sin(a) * rad * rng.uniform(0.50, 0.96)) for a in angs]
        # Shadow base rock body
        draw.polygon(pts, fill=(92, 32, 30, 148))
        # Sunlit upper-left facet polygon using centroid split
        split_pts = [pts[0], pts[1], pts[2], (cx + rng.uniform(-4, 4), cy + rng.uniform(-4, 4))]
        draw.polygon(split_pts, fill=(168, 76, 62, 152))
        # Crisp hand-drawn manga outline + ridge line + fine shadow hatch strokes
        draw.polygon(pts, outline=(24, 8, 10, 198))
        draw.line([pts[0], (cx, cy), pts[min(npts - 1, 3)]], fill=(38, 12, 14, 165), width=2)
        for h_i in range(3):
            p_a = pts[(npts // 2 + h_i) % npts]
            draw.line([(cx + (p_a[0] - cx) * 0.25, cy + (p_a[1] - cy) * 0.25),
                       (cx + (p_a[0] - cx) * 0.85, cy + (p_a[1] - cy) * 0.85)],
                      fill=(36, 10, 12, 115), width=1)

    # 44 bold tapered dark-crimson wind-ash brush strokes (1:1 uploaded_media_6 left panel!)
    for _ in range(44):
        cx = rng.uniform(14, W * 0.44)
        cy = rng.uniform(20, H - 20)
        ln = rng.uniform(18, 52)
        ang = rng.uniform(-0.42, 0.36)
        mx = cx + math.cos(ang) * ln * 0.5
        my = cy + math.sin(ang) * ln * 0.5 + rng.uniform(-6, 6)
        x2 = cx + math.cos(ang) * ln
        y2 = cy + math.sin(ang) * ln + rng.uniform(-8, 8)
        draw.polygon([(cx, cy), (mx, my - 2.2), (x2, y2), (mx, my + 2.2)],
                     fill=(88, 18, 16, int(rng.uniform(95, 168))))

    out_path = TEX_POMI / "false_world_left_frame.png"
    pil.save(out_path)
    print(f"  wrote {out_path.relative_to(ROOT)} ({W}x{H})")


# =============================================================================
# 6. Ultra-Fine Shattered Glass Fracture Web (1024x1024 — false_world_crack.png)
#    Replaces chunky spiderweb with razor-thin 1px crystalline glass hairlines + cold facets!
# =============================================================================
def gen_false_world_crack():
    H, W = 1024, 1024
    pil = Image.new("RGBA", (W, H), (0, 0, 0, 0))
    draw = ImageDraw.Draw(pil)
    rng = np.random.default_rng(1523)

    # 3 subtle stress-impact focal nodes casting long crisp hairline glass cracks
    nodes = [(W * 0.14, H * 0.24), (W * 0.68, H * 0.64), (W * 0.28, H * 0.84)]
    for nx, ny in nodes:
        rays = int(rng.integers(9, 14))
        for i in range(rays):
            ang = (i / rays) * math.tau + rng.uniform(-0.22, 0.22)
            x, y = nx, ny
            segs = int(rng.integers(5, 10))
            for s in range(segs):
                step = rng.uniform(45, 130)
                ang += rng.uniform(-0.18, 0.18)
                x2 = x + math.cos(ang) * step
                y2 = y + math.sin(ang) * step
                fade = max(25, int((1.0 - s / (segs + 1.5)) * 175))
                draw.line([(x, y), (x2, y2)], fill=(232, 244, 255, fade), width=1)
                # Tiny secondary splinter branch
                if rng.random() < 0.48:
                    bang = ang + rng.choice([-1.0, 1.0]) * rng.uniform(0.35, 0.85)
                    blen = rng.uniform(18, 56)
                    draw.line([(x2, y2), (x2 + math.cos(bang) * blen, y2 + math.sin(bang) * blen)],
                              fill=(218, 236, 252, int(fade * 0.65)), width=1)
                x, y = x2, y2

    # Fine dust-specks & cold angular glass sheen shards (1:1 uploaded_media_6 right!)
    for _ in range(160):
        px, py = rng.uniform(0, W), rng.uniform(0, H)
        r = rng.uniform(0.8, 2.2)
        draw.ellipse([px - r, py - r, px + r, py + r], fill=(236, 246, 255, int(rng.uniform(45, 125))))

    out_path = TEX_POMI / "false_world_crack.png"
    pil.save(out_path)
    print(f"  wrote {out_path.relative_to(ROOT)} ({W}x{H})")


# =============================================================================
# 7. Painterly Manga Horizontal Ink-Shear Strata (1024x1024 — ink_slice_strata.png)
#    Replaces rectangular barcode bars with authentic uploaded_media_4 & 5 ragged
#    charcoal-ink speed-shear strata + gouache highlight scratches + open central window!
# =============================================================================
def gen_ink_slice_strata():
    H, W = 1024, 1024
    pil = Image.new("RGBA", (W, H), (0, 0, 0, 0))
    draw = ImageDraw.Draw(pil)
    rng = np.random.default_rng(1669)

    def draw_shear_plate(x0, x1, y0, y1, bevel_left, bevel_right, shade_idx, alpha_val):
        """Draw a razor-flat horizontal sheared manga slate-ink plate (1:1 uploaded_media_5!)."""
        if x1 <= x0 + 24 or y1 <= y0 + 6:
            return
        # Slight hand-drawn ink irregularity on top/bottom edges while keeping flat architectural strata feel!
        poly = [
            (x0 + max(0.0, bevel_left), y0),
            (x1 - max(0.0, bevel_right), y0),
            (x1 + (max(0.0, bevel_right * 0.55) if bevel_right >= 0 else bevel_right * 0.6), y1),
            (x0 - (max(0.0, bevel_left * 0.55) if bevel_left >= 0 else bevel_left * 0.6), y1),
        ]
        # Rich charcoal-slate tones matching uploaded_media_5 (#263437 -> #435356 -> #1B2527)
        shades = [(38, 50, 52), (56, 70, 72), (28, 38, 40), (68, 82, 82)]
        r, g, b = shades[shade_idx % len(shades)]
        draw.polygon(poly, fill=(r, g, b, alpha_val))
        # Crisp black hand-inked architectural outlines on top, bottom, and sheared bevel!
        draw.polygon(poly, outline=(10, 14, 15, min(255, alpha_val + 30)))
        draw.line([poly[0], poly[1]], fill=(12, 16, 17, min(255, alpha_val + 35)), width=2)

        # Dense horizontal dry-brush bristle-streaks inside plate AND streaming past sheared tips!
        plate_h = y1 - y0
        streaks = int(max(5, plate_h * 0.42))
        for _ in range(streaks):
            sy = rng.uniform(y0 + 2, y1 - 2)
            # Some streaks stay inside as dry-brush highlights, others shoot past the sheared tip as speed trails!
            if rng.random() < 0.62:
                sx0 = rng.uniform(x0 + 4, x0 + (x1 - x0) * 0.65)
                sx1 = min(x1 - 4, sx0 + rng.uniform(35, (x1 - x0) * 0.55))
                col = (165, 178, 175, int(alpha_val * 0.52)) if rng.random() < 0.58 else (12, 16, 17, int(alpha_val * 0.85))
                draw.line([(sx0, sy), (sx1, sy)], fill=col, width=1)
            else:
                # Speed-tail dry-brush hair streaming horizontally off the sheared edge!
                if x0 <= 4:
                    sx0 = x1 - rng.uniform(10, 45)
                    sx1 = sx0 + rng.uniform(45, 185)
                else:
                    sx1 = x0 + rng.uniform(10, 45)
                    sx0 = sx1 - rng.uniform(45, 185)
                col = (26, 36, 38, int(alpha_val * rng.uniform(0.50, 0.86)))
                draw.line([(sx0, sy), (sx1, sy)], fill=col, width=int(rng.integers(1, 3)))

    # --- 1. Massive Lower-Third Sheared Ground Strata (1:1 uploaded_media_5!) ---
    lower_plates = [
        (-10, 560, 695, 742, 0, 26, 1, 224),
        (510, 1034, 718, 756, 34, 0, 0, 212),
        (-10, 860, 752, 804, 0, 38, 0, 236),
        (165, 1034, 800, 856, 44, 0, 2, 232),
        (-10, 940, 852, 910, 0, 52, 1, 238),
        (120, 1034, 914, 968, 48, 0, 0, 226),
        (-10, 760, 964, 1024, 0, 42, 2, 232),
    ]
    for p in lower_plates:
        draw_shear_plate(*p)

    # Diagonal jagged tectonic fracture cracks cutting across the lower strata (1:1 uploaded_media_5!)
    for (cx0, cy0, cx1, cy1) in [(430, 700, 310, 960), (610, 745, 720, 985), (210, 780, 150, 1010)]:
        draw.line([(cx0, cy0), ((cx0 + cx1) * 0.5 + 14, (cy0 + cy1) * 0.5), (cx1, cy1)],
                  fill=(8, 12, 13, 235), width=3)

    # --- 2. Left-Edge Staggered Architectural Shear Plates (Open dramatic center!) ---
    left_plates = [
        (-10, 320, 130, 166, 0, 18, 3, 188),
        (-10, 280, 186, 216, 0, -14, 1, 182),
        (-10, 415, 290, 342, 0, 32, 0, 218),
        (-10, 455, 348, 408, 0, 38, 1, 228),
        (-10, 385, 458, 508, 0, 28, 2, 224),
        (-10, 480, 524, 588, 0, 42, 0, 232),
        (-10, 430, 610, 668, 0, 30, 1, 226),
    ]
    for p in left_plates:
        draw_shear_plate(*p)

    # --- 3. Right-Edge Staggered Shear Plates (Asymmetric, keeping center & top-right open!) ---
    right_plates = [
        (730, 1034, 240, 276, 22, 0, 1, 192),
        (775, 1034, 340, 380, -18, 0, 3, 184),
        (695, 1034, 485, 534, 34, 0, 0, 218),
        (640, 1034, 575, 636, 40, 0, 2, 228),
        (715, 1034, 650, 696, 28, 0, 1, 214),
    ]
    for p in right_plates:
        draw_shear_plate(*p)

    # --- 4. Crisp Horizontal Wind-Shear Ink Needles Bridging Across Margins ---
    for _ in range(72):
        y = rng.uniform(24, H - 20)
        if 220 < y < 660:
            x0 = rng.uniform(0, 280) if rng.random() < 0.55 else rng.uniform(680, 940)
        else:
            x0 = rng.uniform(0, W - 180)
        ln = rng.uniform(60, 260)
        col = (14, 20, 22, int(rng.uniform(135, 225))) if rng.random() < 0.78 else (210, 222, 218, int(rng.uniform(95, 165)))
        draw.line([(x0, y), (x0 + ln, y)], fill=col, width=int(rng.integers(1, 3)))

    out_path = TEX_POMI / "ink_slice_strata.png"
    pil.save(out_path)
    print(f"  wrote {out_path.relative_to(ROOT)} ({W}x{H})")


# =============================================================================
# 8. Crisp Hand-Inked Spirit Spark Fleck (128x128 — spirit_spark.png)
#    Replaces blurry round glow balls with sharp black-rimmed manga flame flecks!
# =============================================================================
def gen_spirit_spark():
    S = 128
    yy, xx = np.mgrid[0:S, 0:S].astype(np.float32)
    u = (xx / (S - 1.0)) * 2.0 - 1.0
    v = 1.0 - (yy / (S - 1.0)) * 2.0  # -1 bottom, +1 top

    # Tapered diamond/teardrop spark silhouette
    rx = 0.28 * np.maximum(0.0, 1.0 - np.abs(v) ** 0.85) * (1.15 - 0.35 * v)
    d = rx - np.abs(u)
    alpha = smoothstep(0.0, 0.04, d)
    ink = smoothstep(0.0, 0.03, d) * (1.0 - smoothstep(0.04, 0.09, d))

    c_core = np.array([1.00, 1.00, 0.82], dtype=np.float32)
    c_lime = np.array([0.74, 0.98, 0.48], dtype=np.float32)
    c_ink  = np.array([0.07, 0.14, 0.09], dtype=np.float32)

    t = smoothstep(0.05, 0.22, d)
    rgb = c_lime * (1.0 - t[..., None]) + c_core * t[..., None]
    rgb = rgb * (1.0 - ink[..., None] * 0.92) + c_ink * (ink[..., None] * 0.92)

    rgba = np.zeros((S, S, 4), dtype=np.float32)
    rgba[..., :3] = rgb
    rgba[..., 3] = alpha
    save_rgba(rgba, TEX_POMI / "spirit_spark.png")


if __name__ == "__main__":
    print("Generating v2 Artisan Manga Textures for 「假世真界预取身」...")
    gen_spirit_body_skin()
    gen_jade_coat_ribbon()
    gen_flame_tuft()
    gen_false_world_seam()
    gen_false_world_left_frame()
    gen_false_world_crack()
    gen_ink_slice_strata()
    gen_spirit_spark()
    print("Done!")

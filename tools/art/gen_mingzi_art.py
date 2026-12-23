#!/usr/bin/env python3
"""Procedural High-Res Manga Texture Suite for 常世万法仙君 · 姜明子."""

from pathlib import Path
import math
import numpy as np
from PIL import Image, ImageDraw, ImageFilter

ROOT = Path(__file__).resolve().parents[2]
TEX_ITEM = ROOT / "src/main/resources/assets/wanyeyouri/textures/item"
TEX_MINGZI = TEX_ITEM / "mingzi"
TEX_MINGZI.mkdir(parents=True, exist_ok=True)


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
        acc += value_noise(h, w, sc, seed=seed + i * 37) * wt
        wsum += wt
    return acc / max(wsum, 1e-6)


def save_rgba(arr, path):
    out = np.clip(arr * 255.0, 0, 255).astype(np.uint8)
    Image.fromarray(out, mode="RGBA").save(path)
    print(f"  wrote {path.relative_to(ROOT)} ({out.shape[1]}x{out.shape[0]})")


def gen_mingzi_ink_bark():
    H, W = 512, 512
    n_grain = fbm(H, W, [64, 24, 8], [0.50, 0.32, 0.18], seed=101)
    n_fiber = fbm(H, W // 4, [96, 32, 10], [0.55, 0.30, 0.15], seed=113)
    n_fiber = np.repeat(n_fiber, 4, axis=1)
    rng = np.random.default_rng(127)
    speck = rng.random((H, W), dtype=np.float32)

    img = np.zeros((H, W, 4), dtype=np.float32)
    base = 0.035 + 0.065 * smoothstep(0.35, 0.85, n_fiber)
    img[..., 0] = base * 0.95
    img[..., 1] = base * 1.05
    img[..., 2] = base * 1.02

    warm = smoothstep(0.58, 0.88, n_grain) * smoothstep(0.45, 0.82, n_fiber)
    img[..., 0] += warm * 0.24
    img[..., 1] += warm * 0.16
    img[..., 2] += warm * 0.04

    gm = (speck > 0.992).astype(np.float32) * (0.40 + 0.60 * warm)
    c_gold = np.array([0.96, 0.78, 0.30], dtype=np.float32)
    img[..., :3] = img[..., :3] * (1.0 - gm[..., None]) + c_gold * gm[..., None]

    cyan_vein = (1.0 - smoothstep(0.0, 0.035, np.abs(n_fiber - 0.62))) * smoothstep(0.62, 0.88, n_grain) * 0.38
    c_cyan = np.array([0.12, 0.88, 0.72], dtype=np.float32)
    img[..., :3] = np.clip(img[..., :3] + cyan_vein[..., None] * c_cyan, 0.0, 1.0)
    img[..., 3] = 1.0
    save_rgba(img, TEX_MINGZI / "mingzi_ink_bark.png")


def gen_mingzi_cyan_flame_leaf():
    S = 512
    yy, xx = np.mgrid[0:S, 0:S].astype(np.float32)
    u = (xx / (S - 1)) * 2.0 - 1.0
    v = 1.0 - (yy / (S - 1))

    n1 = fbm(S, S, [56, 24, 10], [0.55, 0.30, 0.15], seed=205)
    n2 = fbm(S, S, [34, 14], [0.65, 0.35], seed=239)

    sway = 0.14 * np.sin(v * 4.6 - 0.5) + (n1 - 0.5) * 0.24 * (0.35 + 0.65 * v)
    ux = u - sway

    envelope = np.sin(np.clip(v, 0.0, 1.0) ** 0.72 * math.pi) * 0.74
    lobes = 0.16 * np.sin(v * 15.0 + (n2 - 0.5) * 2.5) * smoothstep(0.12, 0.85, v)
    half_w = np.maximum(0.01, envelope + lobes)

    dist = np.abs(ux) / (half_w + 1e-5)
    vert_gate = smoothstep(0.01, 0.07, v) * (1.0 - smoothstep(0.91, 0.99, v))
    outer_ink = (1.0 - smoothstep(0.96, 1.08, dist)) * vert_gate

    coreness = np.clip((1.0 - dist) * (0.75 + 0.35 * (1.0 - v * 0.45)) + (n1 - 0.5) * 0.25, 0.0, 1.0)
    c_deep = np.array([0.02, 0.36, 0.30], dtype=np.float32)
    c_jade = np.array([0.06, 0.78, 0.62], dtype=np.float32)
    c_mint = np.array([0.46, 0.98, 0.84], dtype=np.float32)
    c_white = np.array([0.92, 1.00, 0.98], dtype=np.float32)
    c_ink = np.array([0.03, 0.05, 0.05], dtype=np.float32)

    m1 = smoothstep(0.05, 0.38, coreness)
    m2 = smoothstep(0.38, 0.72, coreness)
    m3 = smoothstep(0.72, 0.95, coreness)

    rgb = c_deep * (1.0 - m1[..., None]) + c_jade * m1[..., None]
    rgb = rgb * (1.0 - m2[..., None]) + c_mint * m2[..., None]
    rgb = rgb * (1.0 - m3[..., None]) + c_white * m3[..., None]

    ink_strength = smoothstep(0.78, 0.92, dist)
    rgb = rgb * (1.0 - ink_strength[..., None]) + c_ink * ink_strength[..., None]
    alpha = outer_ink

    pil = Image.fromarray(np.clip(np.dstack([rgb, alpha]) * 255.0, 0, 255).astype(np.uint8), mode="RGBA")
    draw = ImageDraw.Draw(pil, "RGBA")
    pts_stem = []
    for step in range(28):
        tv = 0.02 + step * 0.024
        sx = (0.5 + 0.5 * (0.14 * math.sin(tv * 4.6 - 0.5))) * (S - 1)
        sy = (1.0 - tv) * (S - 1)
        pts_stem.append((sx, sy))
    for i in range(len(pts_stem) - 1):
        w_px = max(2, int(9 * (1.0 - i / len(pts_stem))))
        draw.line([pts_stem[i], pts_stem[i + 1]], fill=(10, 14, 13, 248), width=w_px)
        if i in (5, 10, 15, 20):
            side = 1 if (i % 2 == 0) else -1
            bx = pts_stem[i][0] + side * (42 - i)
            by = pts_stem[i][1] - 34
            draw.line([pts_stem[i], (bx, by)], fill=(12, 18, 16, 225), width=max(2, w_px - 2))

    pil.save(TEX_MINGZI / "mingzi_cyan_flame_leaf.png")
    print(f"  wrote {(TEX_MINGZI / 'mingzi_cyan_flame_leaf.png').relative_to(ROOT)} ({S}x{S})")


def gen_mingzi_black_eclipse():
    S = 512
    yy, xx = np.mgrid[0:S, 0:S].astype(np.float32)
    cx = (xx - S * 0.5) / (S * 0.5)
    cy = (yy - S * 0.5) / (S * 0.5)
    r = np.sqrt(cx * cx + cy * cy)
    ang = np.arctan2(cy, cx)

    n = fbm(S, S, [32, 12, 5], [0.55, 0.30, 0.15], seed=307)
    rng = np.random.default_rng(311)
    stipple = rng.random((S, S), dtype=np.float32)

    img = np.zeros((S, S, 4), dtype=np.float32)
    void_mask = 1.0 - smoothstep(0.665, 0.70, r)
    rim_core = np.exp(-((r - 0.695) / 0.026) ** 2)
    corona = np.exp(-np.maximum(0.0, r - 0.69) / 0.095) * (1.0 - smoothstep(0.90, 0.99, r))
    rays = 0.75 + 0.25 * np.sin(ang * 24.0 + n * 5.0)
    stipple_boost = 0.72 + 0.48 * (stipple > 0.55).astype(np.float32)
    gold_glow = np.clip(rim_core * 1.15 + corona * rays * stipple_boost * (0.55 + 0.45 * n), 0.0, 1.0) * (r >= 0.66)

    c_void = np.array([0.015, 0.015, 0.022], dtype=np.float32)
    c_gold_hi = np.array([1.00, 0.93, 0.58], dtype=np.float32)
    c_gold_mid = np.array([0.98, 0.68, 0.18], dtype=np.float32)

    gold_rgb = c_gold_mid * (1.0 - rim_core[..., None]) + c_gold_hi * rim_core[..., None]
    img[..., :3] = c_void * void_mask[..., None] + gold_rgb * gold_glow[..., None] * (1.0 - void_mask[..., None] * 0.88)
    img[..., 3] = np.clip(void_mask + gold_glow, 0.0, 1.0)
    save_rgba(img, TEX_MINGZI / "mingzi_black_eclipse.png")


def gen_mingzi_crimson_sun():
    S = 512
    yy, xx = np.mgrid[0:S, 0:S].astype(np.float32)
    cx = (xx - S * 0.5) / (S * 0.5)
    cy = (yy - S * 0.5) / (S * 0.5)
    r = np.sqrt(cx * cx + cy * cy)
    vy = (yy / (S - 1))

    n = fbm(S, S, [48, 18, 7], [0.55, 0.30, 0.15], seed=409)
    disc = 1.0 - smoothstep(0.76, 0.80, r)
    outer_halo = np.exp(-np.maximum(0.0, r - 0.77) / 0.085) * (1.0 - smoothstep(0.92, 0.99, r)) * 0.55

    t = np.clip(vy * 0.85 + (n - 0.5) * 0.28, 0.0, 1.0)
    c_top = np.array([0.89, 0.24, 0.12], dtype=np.float32)
    c_mid = np.array([0.96, 0.48, 0.16], dtype=np.float32)
    c_bot = np.array([1.00, 0.78, 0.32], dtype=np.float32)
    c_rim = np.array([0.24, 0.12, 0.06], dtype=np.float32)

    m1 = smoothstep(0.0, 0.52, t)
    m2 = smoothstep(0.48, 1.0, t)
    rgb = c_top * (1.0 - m1[..., None]) + c_mid * m1[..., None]
    rgb = rgb * (1.0 - m2[..., None]) + c_bot * m2[..., None]

    rim_ink = np.exp(-((r - 0.78) / 0.014) ** 2) * 0.55
    rgb = rgb * (1.0 - rim_ink[..., None]) + c_rim * rim_ink[..., None]

    img = np.zeros((S, S, 4), dtype=np.float32)
    img[..., :3] = rgb * disc[..., None] + c_bot * outer_halo[..., None] * (1.0 - disc[..., None])
    img[..., 3] = np.clip(disc * 0.94 + outer_halo, 0.0, 1.0)
    save_rgba(img, TEX_MINGZI / "mingzi_crimson_sun.png")


def gen_mingzi_astral_skin():
    S = 512
    k = 8
    img = np.zeros((S, S, 4), dtype=np.float32)
    n1 = fbm(S, S, [48, 20, 8], [0.55, 0.30, 0.15], seed=503)

    c_white = np.array([0.96, 1.00, 0.99], dtype=np.float32)
    c_ice   = np.array([0.66, 0.96, 0.92], dtype=np.float32)
    c_cyan  = np.array([0.32, 0.84, 0.80], dtype=np.float32)

    def fill_uv(ux0, uy0, uw, uh, top_t, bot_t):
        x0, y0 = ux0 * k, uy0 * k
        x1, y1 = (ux0 + uw) * k, (uy0 + uh) * k
        ph, pw = y1 - y0, x1 - x0
        yv = np.linspace(0.0, 1.0, ph, dtype=np.float32)[:, None]
        xv = np.linspace(0.0, 1.0, pw, dtype=np.float32)[None, :]
        ln = n1[y0:y1, x0:x1]
        t = np.clip(top_t * (1.0 - yv) + bot_t * yv + (ln - 0.5) * 0.16 - (1.0 - np.abs(xv - 0.5) * 2.0) * 0.10, 0.0, 1.0)
        m1 = smoothstep(0.0, 0.50, t)
        m2 = smoothstep(0.50, 1.00, t)
        rgb = c_white * (1.0 - m1[..., None]) + c_ice * m1[..., None]
        rgb = rgb * (1.0 - m2[..., None]) + c_cyan * m2[..., None]
        img[y0:y1, x0:x1, :3] = rgb
        img[y0:y1, x0:x1, 3] = 0.92

    fill_uv(0, 0, 64, 64, 0.05, 0.45)
    fill_uv(0, 0, 32, 16, 0.00, 0.25)
    fill_uv(16, 16, 24, 16, 0.05, 0.60)
    fill_uv(40, 16, 16, 16, 0.08, 0.52)
    fill_uv(32, 48, 16, 16, 0.08, 0.52)
    fill_uv(0, 16, 16, 16, 0.30, 0.80)
    fill_uv(16, 48, 16, 16, 0.30, 0.80)
    img[32*k:48*k, 16*k:40*k, 3] = 0.0
    img[0:16*k, 32*k:64*k, 3] = 0.0
    img[32*k:48*k, 40*k:56*k, 3] = 0.0
    img[48*k:64*k, 48*k:64*k, 3] = 0.0
    img[32*k:48*k, 0:16*k, 3] = 0.0
    img[48*k:64*k, 0:16*k, 3] = 0.0

    pil = Image.fromarray(np.clip(img * 255.0, 0, 255).astype(np.uint8), mode="RGBA")
    draw = ImageDraw.Draw(pil, "RGBA")

    for side in (-1, 1):
        cx = 81 if side < 0 else 111
        cy = 101
        ew, eh = 11, 5
        if side < 0:
            pts = [(cx - ew, cy - 1), (cx - ew + 5, cy - eh), (cx + ew - 4, cy - eh + 1),
                   (cx + ew, cy + 2), (cx + ew - 4, cy + eh), (cx - ew + 5, cy + eh)]
        else:
            pts = [(cx + ew, cy - 1), (cx + ew - 5, cy - eh), (cx - ew + 4, cy - eh + 1),
                   (cx - ew, cy + 2), (cx - ew + 4, cy + eh), (cx + ew - 5, cy + eh)]
        draw.polygon(pts, fill=(255, 253, 236, 255))
        ix = cx + (1 if side < 0 else -1)
        iy = cy + 1
        draw.ellipse([ix - 5, iy - 5, ix + 5, iy + 5], fill=(230, 142, 18, 255))
        draw.ellipse([ix - 3, iy - 3, ix + 3, iy + 3], fill=(255, 218, 68, 255))
        draw.ellipse([ix - 1, iy - 1, ix + 1, iy + 1], fill=(255, 255, 240, 255))
        draw.line([pts[0], pts[1], pts[2], pts[3]], fill=(216, 152, 24, 255), width=3)
        draw.line([(pts[0][0], cy - eh - 5), (pts[3][0], cy - eh - 2)], fill=(224, 168, 38, 230), width=2)

    for hx in (70, 76, 94, 102, 118, 123):
        draw.line([(hx, 66), (hx + (2 if hx < 96 else -2), 92)], fill=(238, 188, 64, 195), width=2)

    draw.line([(165, 162), (197, 214)], fill=(176, 108, 14, 255), width=8)
    draw.line([(219, 162), (185, 204)], fill=(176, 108, 14, 255), width=8)
    draw.line([(165, 162), (197, 214)], fill=(255, 216, 72, 255), width=5)
    draw.line([(219, 162), (185, 204)], fill=(255, 216, 72, 255), width=5)
    draw.line([(170, 162), (198, 210)], fill=(255, 246, 190, 235), width=2)
    draw.ellipse([200, 178, 214, 192], outline=(242, 186, 52, 245), width=2)
    draw.rectangle([160, 214, 224, 224], fill=(246, 202, 86, 245))
    draw.rectangle([160, 217, 224, 221], fill=(255, 246, 198, 255))
    draw.line([(186, 224), (178, 255)], fill=(242, 192, 62, 240), width=4)
    draw.line([(198, 224), (206, 255)], fill=(242, 192, 62, 240), width=4)

    draw.rectangle([40*k, 29*k, 56*k, 31*k], fill=(244, 198, 72, 240))
    draw.rectangle([32*k, 61*k, 48*k, 63*k], fill=(244, 198, 72, 240))

    pil.save(TEX_MINGZI / "mingzi_astral_skin.png")
    print(f"  wrote {(TEX_MINGZI / 'mingzi_astral_skin.png').relative_to(ROOT)} ({S}x{S})")


def gen_mingzi_robe_ribbon():
    H, W = 512, 512
    yy, xx = np.mgrid[0:H, 0:W].astype(np.float32)
    u = xx / (W - 1)
    v = yy / (H - 1)

    n = fbm(H, W, [48, 20, 8], [0.55, 0.30, 0.15], seed=607)
    edge_wave = 0.05 * np.sin(u * 9.0 + (n - 0.5) * 2.0) * u
    top_e = 0.10 - 0.06 * u + edge_wave
    bot_e = 0.90 + 0.06 * u + edge_wave
    end_cut = 0.96 - 0.05 * np.sin(v * 11.0 + n * 3.0)

    inside = smoothstep(top_e, top_e + 0.03, v) * (1.0 - smoothstep(bot_e - 0.03, bot_e, v)) * (1.0 - smoothstep(end_cut - 0.04, end_cut, u))

    c_silk = np.array([0.96, 0.99, 1.00], dtype=np.float32)
    c_fold = np.array([0.74, 0.93, 0.98], dtype=np.float32)
    c_gold = np.array([0.98, 0.79, 0.28], dtype=np.float32)

    fold = smoothstep(0.35, 0.78, n) * (0.35 + 0.65 * u)
    rgb = c_silk * (1.0 - fold[..., None]) + c_fold * fold[..., None]

    d_top = np.abs(v - (top_e + 0.07))
    d_bot = np.abs(v - (bot_e - 0.07))
    d_end = np.abs(u - (end_cut - 0.06))
    gold_trim = np.maximum(
        1.0 - smoothstep(0.008, 0.020, np.minimum(d_top, d_bot)),
        (1.0 - smoothstep(0.008, 0.022, d_end)) * inside
    )
    rgb = rgb * (1.0 - gold_trim[..., None]) + c_gold * gold_trim[..., None]

    img = np.dstack([rgb, inside * 0.92])
    save_rgba(img, TEX_MINGZI / "mingzi_robe_ribbon.png")


def gen_sanzhen_seal_array():
    S = 512
    pil = Image.new("RGBA", (S, S), (0, 0, 0, 0))
    draw = ImageDraw.Draw(pil, "RGBA")
    c = S // 2

    gold_bright = (255, 244, 176, 250)
    gold_main   = (248, 202, 78, 235)
    gold_deep   = (218, 152, 36, 190)
    cyan_accent = (128, 255, 224, 210)

    for rad, col, w in [(236, gold_deep, 3), (222, gold_main, 5), (186, gold_bright, 3),
                        (142, gold_main, 4), (92, cyan_accent, 3), (58, gold_bright, 4)]:
        draw.ellipse([c - rad, c - rad, c + rad, c + rad], outline=col, width=w)

    for base_deg, rad, col in [(0, 220, gold_main), (30, 220, gold_deep), (15, 184, cyan_accent)]:
        pts = []
        for k_i in range(3):
            a = math.radians(base_deg + k_i * 120.0)
            pts.append((c + math.cos(a) * rad, c + math.sin(a) * rad))
        draw.polygon(pts, outline=col, width=3)
        pts2 = []
        for k_i in range(3):
            a = math.radians(base_deg + 60.0 + k_i * 120.0)
            pts2.append((c + math.cos(a) * rad, c + math.sin(a) * rad))
        draw.polygon(pts2, outline=col, width=3)

    for i in range(24):
        a = math.radians(i * 15.0)
        x0, y0 = c + math.cos(a) * 190, c + math.sin(a) * 190
        x1, y1 = c + math.cos(a) * 216, c + math.sin(a) * 216
        draw.line([(x0, y0), (x1, y1)], fill=gold_bright, width=3)
        a2 = a + 0.06
        draw.line([(c + math.cos(a2) * 196, c + math.sin(a2) * 196),
                   (c + math.cos(a - 0.06) * 210, c + math.sin(a - 0.06) * 210)], fill=gold_main, width=2)

    for i in range(3):
        a0 = math.radians(i * 120.0)
        prev = None
        for st in range(18):
            t = st / 17.0
            ang = a0 + t * 1.65
            rr = 14.0 + t * 42.0
            pt = (c + math.cos(ang) * rr, c + math.sin(ang) * rr)
            if prev is not None:
                draw.line([prev, pt], fill=gold_bright, width=max(2, int(8 * (1.0 - t * 0.65))))
            prev = pt
    draw.ellipse([c - 14, c - 14, c + 14, c + 14], fill=(255, 252, 220, 255), outline=gold_main, width=3)

    glow = pil.filter(ImageFilter.GaussianBlur(radius=5))
    out = Image.alpha_composite(glow, pil)
    out.save(TEX_MINGZI / "sanzhen_seal_array.png")
    print(f"  wrote {(TEX_MINGZI / 'sanzhen_seal_array.png').relative_to(ROOT)} ({S}x{S})")


def gen_mingzi_pagoda_hilt():
    H, W = 512, 512
    n_hatch = fbm(H // 8, W, [6, 3], [0.65, 0.35], seed=809)
    n_hatch = np.repeat(n_hatch, 8, axis=0)
    n_coarse = fbm(H, W, [48, 16], [0.65, 0.35], seed=821)

    yy = np.linspace(0.0, 1.0, H, dtype=np.float32)[:, None]
    xx = np.linspace(0.0, 1.0, W, dtype=np.float32)[None, :]

    band = np.abs(np.sin(yy * 8.0 * math.pi))
    molding_hi = (1.0 - smoothstep(0.0, 0.14, band)) * 0.75

    edge_hi = smoothstep(0.32, 0.48, np.abs(xx - 0.5))
    hatch_val = smoothstep(0.54, 0.76, n_hatch + edge_hi * 0.25 + molding_hi * 0.35 - n_coarse * 0.18)

    c_black = np.array([0.04, 0.05, 0.06], dtype=np.float32)
    c_slate = np.array([0.16, 0.20, 0.23], dtype=np.float32)
    c_ivory = np.array([0.92, 0.96, 0.98], dtype=np.float32)

    rgb = c_black * (1.0 - smoothstep(0.15, 0.55, hatch_val)[..., None]) + c_slate * smoothstep(0.15, 0.55, hatch_val)[..., None]
    hi_mask = smoothstep(0.68, 0.90, hatch_val)
    rgb = rgb * (1.0 - hi_mask[..., None]) + c_ivory * hi_mask[..., None]

    img = np.dstack([rgb, np.ones((H, W), dtype=np.float32)])
    save_rgba(img, TEX_MINGZI / "mingzi_pagoda_hilt.png")


def gen_mingzi_colossal_blade():
    H, W = 1024, 512
    yy, xx = np.mgrid[0:H, 0:W].astype(np.float32)
    u = (xx / (W - 1)) * 2.0 - 1.0
    v = yy / (H - 1)

    w_body = 0.72 * (1.0 - 0.24 * np.clip(v / 0.84, 0.0, 1.0))
    w_tip = w_body * np.clip((0.99 - v) / 0.15, 0.0, 1.0)
    half_w = np.where(v < 0.84, w_body, w_tip)
    dist = np.abs(u) / (half_w + 1e-5)
    inside = (1.0 - smoothstep(0.95, 1.01, dist)) * (v <= 0.992)

    c_ridge_dark = np.array([0.11, 0.24, 0.30], dtype=np.float32)
    c_steel_cyan = np.array([0.48, 0.75, 0.84], dtype=np.float32)
    c_ice_bright = np.array([0.88, 0.98, 1.00], dtype=np.float32)
    c_pure_white = np.array([1.00, 1.00, 1.00], dtype=np.float32)
    c_ink_edge   = np.array([0.05, 0.10, 0.12], dtype=np.float32)

    bevel = np.where(u < 0.0, 0.78, 0.42)
    fuller = 1.0 - smoothstep(0.0, 0.22, dist)
    bevel_ridge = np.exp(-((dist - 0.24) / 0.035) ** 2)
    razor_edge = smoothstep(0.76, 0.91, dist) * (1.0 - smoothstep(0.92, 0.98, dist))
    ink_outline = smoothstep(0.92, 0.97, dist)

    rgb = c_steel_cyan * (1.0 - bevel[..., None]) + c_ice_bright * bevel[..., None]
    rgb = rgb * (1.0 - fuller[..., None] * 0.82) + c_ridge_dark * (fuller[..., None] * 0.82)
    rgb = rgb * (1.0 - bevel_ridge[..., None] * 0.85) + c_pure_white * (bevel_ridge[..., None] * 0.85)
    rgb = rgb * (1.0 - razor_edge[..., None]) + c_pure_white * razor_edge[..., None]

    dx = u * 1.35
    dy = (v - 0.83) * 2.65
    sr = np.sqrt(dx * dx + dy * dy) + 1e-5
    sang = np.arctan2(dy, dx)
    star_rays = np.power(np.abs(np.cos(sang * 4.0)), 14.0) * np.exp(-sr * 3.2)
    star_diag = np.power(np.abs(np.cos((sang - 0.785) * 4.0)), 18.0) * np.exp(-sr * 4.0) * 0.8
    star_core = np.exp(-(sr / 0.11) ** 2)
    star = np.clip(star_core + star_rays + star_diag, 0.0, 1.0)
    rgb = np.clip(rgb + star[..., None] * c_pure_white, 0.0, 1.0)

    rgb = rgb * (1.0 - ink_outline[..., None]) + c_ink_edge * ink_outline[..., None]

    img = np.dstack([rgb, inside])
    save_rgba(img, TEX_MINGZI / "mingzi_colossal_blade.png")


def gen_mingzi_cyan_cloud():
    S = 512
    yy, xx = np.mgrid[0:S, 0:S].astype(np.float32)
    cx = (xx - S * 0.5) / (S * 0.5)
    cy = (yy - S * 0.5) / (S * 0.5)
    r = np.sqrt(cx * cx + cy * cy)
    ang = np.arctan2(cy, cx)

    n1 = fbm(S, S, [64, 28, 12], [0.55, 0.30, 0.15], seed=907)
    n2 = fbm(S, S, [36, 14], [0.65, 0.35], seed=929)

    swirl = r + 0.14 * np.sin(ang * 5.0 - r * 4.5 + n1 * 3.2) + (n1 - 0.5) * 0.24
    alpha = 1.0 - smoothstep(0.76, 0.90, swirl)

    outer_ink = smoothstep(0.67, 0.77, swirl) * alpha
    scroll_wave = np.abs(np.sin(swirl * 13.0 + ang * 2.0 + n2 * 2.6))
    inner_curl_ink = (1.0 - smoothstep(0.0, 0.09, scroll_wave)) * smoothstep(0.20, 0.65, swirl) * 0.82

    t = np.clip(1.0 - swirl * 1.15 + (n2 - 0.5) * 0.25, 0.0, 1.0)
    c_deep = np.array([0.05, 0.44, 0.36], dtype=np.float32)
    c_jade = np.array([0.20, 0.82, 0.64], dtype=np.float32)
    c_pale = np.array([0.74, 0.99, 0.88], dtype=np.float32)
    c_white = np.array([0.97, 1.00, 0.98], dtype=np.float32)
    c_ink  = np.array([0.04, 0.07, 0.06], dtype=np.float32)

    m1 = smoothstep(0.05, 0.42, t)
    m2 = smoothstep(0.42, 0.76, t)
    m3 = smoothstep(0.76, 0.96, t)
    rgb = c_deep * (1.0 - m1[..., None]) + c_jade * m1[..., None]
    rgb = rgb * (1.0 - m2[..., None]) + c_pale * m2[..., None]
    rgb = rgb * (1.0 - m3[..., None]) + c_white * m3[..., None]

    ink_total = np.clip(outer_ink + inner_curl_ink, 0.0, 1.0)
    rgb = rgb * (1.0 - ink_total[..., None]) + c_ink * ink_total[..., None]

    img = np.dstack([rgb, alpha])
    save_rgba(img, TEX_MINGZI / "mingzi_cyan_cloud.png")


def gen_item_icons():
    S = 128
    pil = Image.new("RGBA", (S, S), (0, 0, 0, 0))
    draw = ImageDraw.Draw(pil, "RGBA")

    for rr in range(44, 34, -1):
        a = int(190 * (1.0 - (rr - 34) / 10.0))
        draw.ellipse([64 - rr, 44 - rr, 64 + rr, 44 + rr], fill=(255, 196, 62, a))
    draw.ellipse([64 - 33, 44 - 33, 64 + 33, 44 + 33], fill=(8, 9, 13, 255), outline=(255, 222, 98, 255), width=2)
    draw.ellipse([64 - 18, 102 - 18, 64 + 18, 102 + 18], fill=(235, 86, 36, 235), outline=(255, 198, 78, 240), width=2)

    leaf_spots = [(22, 68, 16), (18, 40, 15), (34, 20, 13), (106, 68, 16), (110, 40, 15), (94, 20, 13),
                  (42, 86, 13), (86, 86, 13), (64, 112, 14)]
    for lx, ly, lr in leaf_spots:
        pts = [(lx, ly - lr - 5), (lx + lr, ly - 2), (lx + lr * 0.7, ly + lr),
               (lx, ly + lr * 0.8), (lx - lr * 0.7, ly + lr), (lx - lr, ly - 2)]
        draw.polygon(pts, fill=(18, 214, 168, 245), outline=(8, 14, 12, 255))
        pts_in = [(lx, ly - lr), (lx + lr * 0.5, ly), (lx, ly + lr * 0.5), (lx - lr * 0.5, ly)]
        draw.polygon(pts_in, fill=(176, 255, 232, 250))

    branches = [
        [(64, 116), (48, 94), (26, 72), (18, 42), (32, 20)],
        [(64, 116), (80, 94), (102, 72), (110, 42), (96, 20)],
        [(48, 94), (42, 66), (46, 48)],
        [(80, 94), (86, 66), (82, 48)],
    ]
    for br in branches:
        for i in range(len(br) - 1):
            draw.line([br[i], br[i + 1]], fill=(10, 12, 12, 255), width=max(3, 7 - i))

    draw.polygon([(64, 34), (86, 56), (78, 82), (50, 82), (42, 56)],
                 fill=(228, 252, 255, 248), outline=(250, 202, 76, 255))
    draw.rectangle([56, 22, 72, 38], fill=(246, 255, 255, 255), outline=(248, 198, 68, 255), width=2)
    draw.rectangle([59, 29, 62, 31], fill=(255, 196, 36, 255))
    draw.rectangle([66, 29, 69, 31], fill=(255, 196, 36, 255))

    pil.save(TEX_ITEM / "chang_shi_ming_zi.png")
    print(f"  wrote {(TEX_ITEM / 'chang_shi_ming_zi.png').relative_to(ROOT)} (128x128)")

    pil2 = Image.new("RGBA", (S, S), (0, 0, 0, 0))
    d2 = ImageDraw.Draw(pil2, "RGBA")

    d2.ellipse([36, 6, 122, 92], outline=(248, 202, 78, 215), width=3)
    d2.ellipse([46, 16, 112, 82], outline=(255, 240, 168, 185), width=2)

    blade_pts = [(66, 48), (80, 62), (26, 118), (10, 118), (10, 102)]
    d2.polygon(blade_pts, fill=(214, 248, 255, 255), outline=(12, 22, 26, 255))
    d2.line([(73, 55), (16, 112)], fill=(38, 86, 104, 245), width=4)
    d2.line([(69, 51), (14, 106)], fill=(255, 255, 255, 255), width=2)
    d2.line([(12, 110), (28, 110)], fill=(255, 255, 255, 255), width=2)
    d2.line([(20, 102), (20, 118)], fill=(255, 255, 255, 255), width=2)

    for cx, cy, cr in [(66, 56, 20), (50, 48, 14), (80, 70, 14), (56, 66, 13)]:
        d2.ellipse([cx - cr, cy - cr, cx + cr, cy + cr], fill=(32, 218, 172, 250), outline=(10, 16, 14, 255), width=3)
    for cx, cy, cr in [(66, 56, 11), (53, 50, 7), (78, 68, 7)]:
        d2.ellipse([cx - cr, cy - cr, cx + cr, cy + cr], fill=(192, 255, 234, 250))

    hilt_grip = [(98, 14), (114, 30), (88, 56), (72, 40)]
    d2.polygon(hilt_grip, fill=(18, 22, 26, 255), outline=(238, 248, 255, 255))
    guard_pts = [(60, 28), (100, 68), (90, 78), (50, 38)]
    d2.polygon(guard_pts, fill=(14, 18, 22, 255), outline=(230, 244, 252, 255))
    d2.ellipse([100, 8, 120, 28], fill=(20, 24, 28, 255), outline=(245, 250, 255, 255), width=2)
    d2.ellipse([70, 48, 82, 60], fill=(250, 198, 68, 255), outline=(12, 14, 16, 255), width=2)

    pil2.save(TEX_ITEM / "san_zhen_ming_zi_jian.png")
    print(f"  wrote {(TEX_ITEM / 'san_zhen_ming_zi_jian.png').relative_to(ROOT)} (128x128)")


if __name__ == "__main__":
    print("Generating 常世万法仙君 (Chang Shi Ming Zi & San Zhen Ming Zi Jian) textures...")
    gen_mingzi_ink_bark()
    gen_mingzi_cyan_flame_leaf()
    gen_mingzi_black_eclipse()
    gen_mingzi_crimson_sun()
    gen_mingzi_astral_skin()
    gen_mingzi_robe_ribbon()
    gen_sanzhen_seal_array()
    gen_mingzi_pagoda_hilt()
    gen_mingzi_colossal_blade()
    gen_mingzi_cyan_cloud()
    gen_item_icons()
    print("ALL 12 MINGZI TEXTURES GENERATED.")

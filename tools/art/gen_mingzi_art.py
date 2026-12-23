#!/usr/bin/env python3
"""
Painterly Hand-Crafted Manga Texture Suite (v2.4 Material & Brushwork Masterpiece Overhaul)
for 常世万法仙君 · 姜明子 (《日月同错》):
  - Processes bespoke AI-painted Chinese sumi-ink & mineral-gouache master sheets (tools/art/masters/)
    with border-seeded flood-fill background segmentation, white-paper un-matting (zero white fringe),
    foreground RGB dilation into alpha=0 texels (zero GL_LINEAR black soot smudge), seamless torus
    edge crossfading, and cohesive malachite-jade color harmonization.
"""

from pathlib import Path
import math
import numpy as np
from PIL import Image, ImageDraw
try:
    import scipy.ndimage as ndi
except ImportError:
    ndi = None

def _pure_numpy_ext_bg_and_dist(is_paper, lum, chroma):
    from collections import deque
    h, w = is_paper.shape
    ext = np.zeros((h, w), dtype=bool)
    q = deque()
    for x in range(w):
        if is_paper[0, x]: ext[0, x] = True; q.append((0, x))
        if is_paper[h - 1, x] and not ext[h - 1, x]: ext[h - 1, x] = True; q.append((h - 1, x))
    for y in range(h):
        if is_paper[y, 0] and not ext[y, 0]: ext[y, 0] = True; q.append((y, 0))
        if is_paper[y, w - 1] and not ext[y, w - 1]: ext[y, w - 1] = True; q.append((y, w - 1))
    while q:
        cy, cx = q.popleft()
        for ny, nx in ((cy - 1, cx), (cy + 1, cx), (cy, cx - 1), (cy, cx + 1)):
            if 0 <= ny < h and 0 <= nx < w and is_paper[ny, nx] and not ext[ny, nx]:
                ext[ny, nx] = True
                q.append((ny, nx))
    rem = is_paper & (~ext)
    ys, xs = np.where(rem)
    visited = np.zeros((h, w), dtype=bool)
    for sy, sx in zip(ys, xs):
        if visited[sy, sx]: continue
        comp = []
        ring_pts = []
        dq = deque([(sy, sx)])
        visited[sy, sx] = True
        while dq:
            cy, cx = dq.popleft()
            comp.append((cy, cx))
            for ny, nx in ((cy - 1, cx), (cy + 1, cx), (cy, cx - 1), (cy, cx + 1)):
                if 0 <= ny < h and 0 <= nx < w:
                    if rem[ny, nx] and not visited[ny, nx]:
                        visited[ny, nx] = True
                        dq.append((ny, nx))
                    elif not rem[ny, nx]:
                        ring_pts.append((ny, nx))
        if len(comp) >= 10 and ring_pts:
            ry = np.array([pt[0] for pt in ring_pts])
            rx = np.array([pt[1] for pt in ring_pts])
            if lum[ry, rx].mean() < 0.34 and chroma[ry, rx].mean() < 0.14:
                for cy, cx in comp: ext[cy, cx] = True
    fg = ~ext
    dist = np.where(fg, 3.0, 0.0).astype(np.float32)
    b1 = fg & (np.pad(ext, 1)[1:-1, :-2] | np.pad(ext, 1)[1:-1, 2:] | np.pad(ext, 1)[:-2, 1:-1] | np.pad(ext, 1)[2:, 1:-1])
    dist[b1] = 1.0
    e2 = ext | b1
    b2 = fg & (~b1) & (np.pad(e2, 1)[1:-1, :-2] | np.pad(e2, 1)[1:-1, 2:] | np.pad(e2, 1)[:-2, 1:-1] | np.pad(e2, 1)[2:, 1:-1])
    dist[b2] = 2.0
    return ext, fg, dist

def _dilate_rgb_into_transparent(rgb, valid_mask, iters=6):
    out = rgb.copy()
    v = valid_mask.copy()
    for _ in range(iters):
        if v.all(): break
        for dy, dx in ((-1, 0), (1, 0), (0, -1), (0, 1), (-1, -1), (-1, 1), (1, -1), (1, 1)):
            s_v = np.roll(np.roll(v, dy, axis=0), dx, axis=1)
            s_rgb = np.roll(np.roll(out, dy, axis=0), dx, axis=1)
            fill = (~v) & s_v
            if fill.any():
                out = np.where(fill[..., None], s_rgb, out)
                v = v | fill
    return out

ROOT = Path(__file__).resolve().parents[2]
MASTERS = Path(__file__).resolve().parent / "masters"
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
    Image.fromarray(out, mode="RGBA").save(path, optimize=True)
    print(f"  wrote {path.relative_to(ROOT)} ({out.shape[1]}x{out.shape[0]})")


def save_pil(pil_img, path):
    pil_img.save(path, optimize=True)
    print(f"  wrote {path.relative_to(ROOT)} ({pil_img.width}x{pil_img.height})")


def make_seamless_tile(rgb_float, overlap_frac=0.14):
    h, w, c = rgb_float.shape
    ox = max(8, int(w * overlap_frac))
    oy = max(8, int(h * overlap_frac))

    rolled_x = np.roll(rgb_float, w // 2, axis=1)
    cx = w // 2
    band_x = np.abs(np.arange(w, dtype=np.float32) - cx) / ox
    mask_x = np.clip(1.0 - band_x, 0.0, 1.0)
    mask_x = (mask_x * mask_x * (3.0 - 2.0 * mask_x))[None, :, None]
    out = rolled_x * (1.0 - mask_x) + rgb_float * mask_x

    rolled_y = np.roll(out, h // 2, axis=0)
    cy = h // 2
    band_y = np.abs(np.arange(h, dtype=np.float32) - cy) / oy
    mask_y = np.clip(1.0 - band_y, 0.0, 1.0)
    mask_y = (mask_y * mask_y * (3.0 - 2.0 * mask_y))[:, None, None]
    out = rolled_y * (1.0 - mask_y) + out * mask_y
    return out


def _scale_box(img_rgb_u8, box1024):
    H, W = img_rgb_u8.shape[:2]
    return (int(round(box1024[0] * W / 1024)), int(round(box1024[1] * H / 1024)),
            int(round(box1024[2] * W / 1024)), int(round(box1024[3] * H / 1024)))

def extract_painterly_sprite(img_rgb_u8, box, out_size=512, align_bottom=False,
                             vibrance=1.18, shift_to_emerald=0.0, pad_frac=0.90):
    box = _scale_box(img_rgb_u8, box)
    crop = img_rgb_u8[box[1]:box[3], box[0]:box[2]].astype(np.float32) / 255.0
    h, w, _ = crop.shape
    max_c = crop.max(axis=-1)
    min_c = crop.min(axis=-1)
    chroma = max_c - min_c
    lum = 0.299 * crop[..., 0] + 0.587 * crop[..., 1] + 0.114 * crop[..., 2]

    is_paper = (lum > 0.922) & (chroma < 0.068)
    if ndi is not None:
        labeled, ncomp = ndi.label(is_paper)
        border_labels = (
            set(np.unique(labeled[0, :]))
            | set(np.unique(labeled[-1, :]))
            | set(np.unique(labeled[:, 0]))
            | set(np.unique(labeled[:, -1]))
        )
        border_labels.discard(0)
        ext_bg = np.isin(labeled, list(border_labels))
        for lbl in range(1, ncomp + 1):
            if lbl in border_labels:
                continue
            mask = labeled == lbl
            if mask.sum() < 10:
                continue
            ring = ndi.binary_dilation(mask, iterations=2) & (~mask)
            if ring.any():
                if lum[ring].mean() < 0.34 and chroma[ring].mean() < 0.14:
                    ext_bg |= mask
        fg = ~ext_bg
        dist_in = ndi.distance_transform_edt(fg)
    else:
        ext_bg, fg, dist_in = _pure_numpy_ext_bg_and_dist(is_paper, lum, chroma)

    alpha = np.where(ext_bg, 0.0, 1.0).astype(np.float32)
    edge_band = fg & (dist_in <= 2.6)
    aa_cov = np.clip(np.maximum((1.0 - lum) * 1.50, chroma * 2.75), 0.0, 1.0)
    alpha = np.where(edge_band, np.minimum(1.0, np.maximum(aa_cov, smoothstep(0.45, 2.35, dist_in))), alpha)
    alpha = np.where(alpha < 0.16, 0.0, alpha)

    rgb = crop.copy()
    unmatte = (alpha > 0.0) & (alpha < 0.99)
    a_safe = np.maximum(alpha[..., None], 0.16)
    rgb = np.where(unmatte[..., None], np.clip((crop - (1.0 - alpha[..., None])) / a_safe, 0.0, 1.0), rgb)

    if shift_to_emerald > 0.0:
        blue_excess = np.maximum(0.0, rgb[..., 2] - rgb[..., 0])
        rgb[..., 1] = np.clip(rgb[..., 1] + blue_excess * 0.18 * shift_to_emerald, 0.0, 1.0)
        rgb[..., 2] = np.clip(rgb[..., 2] - blue_excess * 0.28 * shift_to_emerald, 0.0, 1.0)

    mean_l = rgb.mean(axis=-1, keepdims=True)
    rgb = np.clip(mean_l + (rgb - mean_l) * vibrance, 0.0, 1.0)

    ys, xs = np.where(alpha > 0.06)
    y0, y1 = max(0, int(ys.min()) - 4), min(h, int(ys.max()) + 5)
    x0, x1 = max(0, int(xs.min()) - 4), min(w, int(xs.max()) + 5)
    sub_rgb = rgb[y0:y1, x0:x1]
    sub_a = alpha[y0:y1, x0:x1]

    valid = sub_a > 0.30
    if valid.any():
        if ndi is not None:
            _, inds = ndi.distance_transform_edt(~valid, return_indices=True)
            sub_rgb = np.where((sub_a > 0.06)[..., None], sub_rgb, sub_rgb[inds[0], inds[1]])
        else:
            sub_rgb = _dilate_rgb_into_transparent(sub_rgb, sub_a > 0.06, iters=6)

    sub_u8 = np.clip(np.dstack([sub_rgb, sub_a]) * 255.0, 0, 255).astype(np.uint8)
    pil_sub = Image.fromarray(sub_u8, mode="RGBA")

    scale = min((out_size * pad_frac) / pil_sub.width, (out_size * pad_frac) / pil_sub.height)
    nw = max(1, int(round(pil_sub.width * scale)))
    nh = max(1, int(round(pil_sub.height * scale)))
    pil_res = pil_sub.resize((nw, nh), Image.Resampling.LANCZOS)

    canvas_arr = np.zeros((out_size, out_size, 4), dtype=np.uint8)
    canvas_arr[..., 0] = 24
    canvas_arr[..., 1] = 148
    canvas_arr[..., 2] = 108
    canvas_arr[..., 3] = 0
    canvas = Image.fromarray(canvas_arr, mode="RGBA")
    ox = (out_size - nw) // 2
    oy = (out_size - nh - int(out_size * 0.015)) if align_bottom else (out_size - nh) // 2
    canvas.paste(pil_res, (ox, oy))

    c_np = np.asarray(canvas).astype(np.float32) / 255.0
    c_valid = c_np[..., 3] > 0.25
    if c_valid.any():
        if ndi is not None:
            _, inds = ndi.distance_transform_edt(~c_valid, return_indices=True)
            c_rgb = c_np[..., :3]
            c_np[..., :3] = np.where((c_np[..., 3] > 0.04)[..., None], c_rgb, c_rgb[inds[0], inds[1]])
        else:
            c_np[..., :3] = _dilate_rgb_into_transparent(c_np[..., :3], c_np[..., 3] > 0.04, iters=6)
    return Image.fromarray(np.clip(c_np * 255.0, 0, 255).astype(np.uint8), mode="RGBA")


def gen_mingzi_ink_bark():
    src = Image.open(MASTERS / "master_ink_bark.webp").convert("RGB").resize((512, 512), Image.Resampling.LANCZOS)
    rgb = np.asarray(src, dtype=np.float32) / 255.0
    rgb = make_seamless_tile(rgb, overlap_frac=0.14)

    lum = 0.299 * rgb[..., 0] + 0.587 * rgb[..., 1] + 0.114 * rgb[..., 2]
    gold_mask = smoothstep(0.08, 0.24, rgb[..., 0] - rgb[..., 2]) * smoothstep(0.28, 0.62, lum)
    cyan_mask = smoothstep(0.08, 0.25, rgb[..., 1] - rgb[..., 0]) * smoothstep(0.25, 0.65, rgb[..., 1])

    rgb_curved = np.power(np.clip(rgb, 0.0, 1.0), 1.28) * 0.88
    rgb_out = np.clip(
        rgb_curved
        + gold_mask[..., None] * np.array([0.28, 0.20, 0.03], dtype=np.float32)
        + cyan_mask[..., None] * np.array([0.04, 0.26, 0.20], dtype=np.float32),
        0.0,
        1.0,
    )
    rng = np.random.default_rng(2026)
    speck = rng.random((512, 512), dtype=np.float32)
    fine_gold = ((speck > 0.992) & (lum < 0.35)).astype(np.float32)
    rgb_out = rgb_out * (1.0 - fine_gold[..., None]) + np.array([1.00, 0.88, 0.42], dtype=np.float32) * fine_gold[..., None]

    save_rgba(np.dstack([rgb_out, np.ones((512, 512), dtype=np.float32)]), TEX_MINGZI / "mingzi_ink_bark.png")


def gen_mingzi_pagoda_hilt():
    raw = Image.open(MASTERS / "master_pagoda_stone.webp").convert("RGB")
    band = raw.crop((0, int(raw.height * 0.386), raw.width, int(raw.height * 0.496))).resize((512, 512), Image.Resampling.LANCZOS)
    rgb = np.asarray(band, dtype=np.float32) / 255.0
    rgb = make_seamless_tile(rgb, overlap_frac=0.14)
    yy = np.linspace(0.0, 1.0, 512, dtype=np.float32)[:, None]
    streak = fbm(32, 512, [4, 2], [0.65, 0.35], seed=881)
    streak = np.repeat(streak, 16, axis=0)
    feibai = smoothstep(0.66, 0.86, streak) * (0.25 + 0.75 * np.power(1.0 - np.abs(yy - 0.5) * 1.6, 0.8))
    rgb = np.power(np.clip(rgb, 0.0, 1.0), 1.45) * 0.72
    rgb = np.clip(rgb + feibai[..., None] * np.array([0.78, 0.82, 0.85], dtype=np.float32), 0.0, 1.0)
    save_rgba(np.dstack([rgb, np.ones((512, 512), dtype=np.float32)]), TEX_MINGZI / "mingzi_pagoda_hilt.png")


def gen_mingzi_cloud_suite():
    sheet_a = np.asarray(Image.open(MASTERS / "master_cloud_sheet_a.webp").convert("RGB"))
    sheet_b = np.asarray(Image.open(MASTERS / "master_cloud_sheet_b.webp").convert("RGB"))

    sp_cluster = extract_painterly_sprite(sheet_a, (0, 512, 530, 1024), 512, vibrance=1.24, pad_frac=0.92)
    save_pil(sp_cluster, TEX_MINGZI / "mingzi_cyan_cloud.png")

    sp_tendril = extract_painterly_sprite(sheet_a, (542, 0, 1024, 512), 512, vibrance=1.24, pad_frac=0.92)
    save_pil(sp_tendril, TEX_MINGZI / "mingzi_cloud_tendril.png")

    sp_wave = extract_painterly_sprite(sheet_b, (512, 0, 1024, 512), 512, vibrance=1.26, pad_frac=0.92)
    save_pil(sp_wave, TEX_MINGZI / "mingzi_cloud_wave.png")

    sp_scroll = extract_painterly_sprite(sheet_b, (512, 512, 1024, 1024), 512, vibrance=1.26, pad_frac=0.92)
    save_pil(sp_scroll, TEX_MINGZI / "mingzi_cloud_scroll.png")

    sp_wisp = extract_painterly_sprite(sheet_a, (540, 512, 1024, 1024), 512, vibrance=1.25, pad_frac=0.88)
    save_pil(sp_wisp, TEX_MINGZI / "mingzi_cloud_wisp.png")

    sp_ribbon = extract_painterly_sprite(sheet_b, (0, 512, 512, 1024), 512, vibrance=1.25, pad_frac=0.90)
    save_pil(sp_ribbon, TEX_MINGZI / "mingzi_cloud_ribbon.png")

    c_atlas_arr = np.zeros((1024, 1024, 4), dtype=np.uint8)
    c_atlas_arr[..., 0] = 24
    c_atlas_arr[..., 1] = 148
    c_atlas_arr[..., 2] = 108
    c_atlas = Image.fromarray(c_atlas_arr, mode="RGBA")
    for sp, (ox, oy) in zip([sp_cluster, sp_tendril, sp_wave, sp_scroll], [(0, 0), (512, 0), (0, 512), (512, 512)]):
        c_atlas.paste(sp, (ox, oy))
    save_pil(c_atlas, TEX_MINGZI / "mingzi_cyan_cloud_atlas.png")

    return sp_cluster, sp_tendril


def gen_mingzi_cyan_flame_suite():
    sheet_f = np.asarray(Image.open(MASTERS / "master_flame_sheet.webp").convert("RGB"))
    boxes = [
        (0, 0, 512, 512),
        (512, 0, 1024, 512),
        (0, 512, 512, 1024),
        (512, 512, 1024, 1024),
    ]
    shifts = [0.65, 0.0, 0.85, 0.0]

    flames = []
    for box, sh in zip(boxes, shifts):
        sp = extract_painterly_sprite(
            sheet_f, box, out_size=512, align_bottom=True, vibrance=1.20, shift_to_emerald=sh, pad_frac=0.93
        )
        flames.append(sp)

    atlas_arr = np.zeros((1024, 1024, 4), dtype=np.uint8)
    atlas_arr[..., 0] = 24
    atlas_arr[..., 1] = 165
    atlas_arr[..., 2] = 122
    atlas = Image.fromarray(atlas_arr, mode="RGBA")
    coords = [(0, 0), (512, 0), (0, 512), (512, 512)]
    for sp, (ox, oy) in zip(flames, coords):
        atlas.paste(sp, (ox, oy))
    save_pil(atlas, TEX_MINGZI / "mingzi_cyan_flame_atlas.png")

    save_pil(flames[0], TEX_MINGZI / "mingzi_cyan_flame_leaf.png")
    return flames[0], flames[1]


def gen_mingzi_black_eclipse():
    S = 512
    yy, xx = np.mgrid[0:S, 0:S].astype(np.float32)
    cx = (xx - S * 0.5) / (S * 0.5)
    cy = (yy - S * 0.5) / (S * 0.5)
    r = np.sqrt(cx * cx + cy * cy)

    n = fbm(S, S, [32, 12, 5], [0.55, 0.30, 0.15], seed=307)
    rng = np.random.default_rng(311)
    stipple = rng.random((S, S), dtype=np.float32)

    img = np.zeros((S, S, 4), dtype=np.float32)
    void_mask = 1.0 - smoothstep(0.67, 0.70, r)
    rim_core = np.exp(-((r - 0.695) / 0.020) ** 2)
    corona = np.exp(-np.maximum(0.0, r - 0.69) / 0.082) * (1.0 - smoothstep(0.88, 0.98, r))
    stipple_boost = 0.68 + 0.52 * (stipple > 0.52).astype(np.float32)
    gold_glow = np.clip(rim_core * 1.15 + corona * stipple_boost * (0.58 + 0.42 * n), 0.0, 1.0) * (r >= 0.665)

    c_void = np.array([0.012, 0.012, 0.018], dtype=np.float32)
    c_gold_hi = np.array([1.00, 0.92, 0.52], dtype=np.float32)
    c_gold_mid = np.array([0.96, 0.64, 0.14], dtype=np.float32)

    gold_rgb = c_gold_mid * (1.0 - rim_core[..., None]) + c_gold_hi * rim_core[..., None]
    img[..., :3] = c_void * void_mask[..., None] + gold_rgb * gold_glow[..., None] * (1.0 - void_mask[..., None] * 0.90)
    img[..., 3] = np.clip(void_mask + gold_glow, 0.0, 1.0)
    save_rgba(img, TEX_MINGZI / "mingzi_black_eclipse.png")


def gen_mingzi_crimson_sun():
    S = 512
    yy, xx = np.mgrid[0:S, 0:S].astype(np.float32)
    cx = (xx - S * 0.5) / (S * 0.5)
    cy = (yy - S * 0.5) / (S * 0.5)
    r = np.sqrt(cx * cx + cy * cy)
    vy = yy / (S - 1)

    n = fbm(S, S, [48, 18, 7], [0.55, 0.30, 0.15], seed=409)
    disc = 1.0 - smoothstep(0.76, 0.80, r)
    outer_halo = np.exp(-np.maximum(0.0, r - 0.77) / 0.080) * (1.0 - smoothstep(0.91, 0.99, r)) * 0.48

    t = np.clip(vy * 0.85 + (n - 0.5) * 0.28, 0.0, 1.0)
    c_top = np.array([0.89, 0.23, 0.11], dtype=np.float32)
    c_mid = np.array([0.96, 0.47, 0.15], dtype=np.float32)
    c_bot = np.array([1.00, 0.78, 0.30], dtype=np.float32)
    c_rim = np.array([0.22, 0.11, 0.05], dtype=np.float32)

    m1 = smoothstep(0.0, 0.52, t)
    m2 = smoothstep(0.48, 1.0, t)
    rgb = c_top * (1.0 - m1[..., None]) + c_mid * m1[..., None]
    rgb = rgb * (1.0 - m2[..., None]) + c_bot * m2[..., None]

    rim_ink = np.exp(-((r - 0.78) / 0.014) ** 2) * 0.55
    rgb = rgb * (1.0 - rim_ink[..., None]) + c_rim * rim_ink[..., None]

    img = np.zeros((S, S, 4), dtype=np.float32)
    img[..., :3] = rgb * disc[..., None] + c_bot * outer_halo[..., None] * (1.0 - disc[..., None])
    img[..., 3] = np.clip(disc * 0.95 + outer_halo, 0.0, 1.0)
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
        img[y0:y1, x0:x1, 3] = 0.94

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

    save_pil(pil, TEX_MINGZI / "mingzi_astral_skin.png")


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
        (1.0 - smoothstep(0.008, 0.022, d_end)) * inside,
    )
    rgb = rgb * (1.0 - gold_trim[..., None]) + c_gold * gold_trim[..., None]
    save_rgba(np.dstack([rgb, inside * 0.92]), TEX_MINGZI / "mingzi_robe_ribbon.png")


def gen_sanzhen_seal_array():
    S = 256
    pil = Image.new("RGBA", (S, S), (0, 0, 0, 0))
    draw = ImageDraw.Draw(pil, "RGBA")
    c = S // 2
    gold_main = (232, 182, 62, 235)
    ink_dark = (12, 16, 18, 255)
    draw.ellipse([c - 64, c - 64, c + 64, c + 64], fill=(16, 20, 22, 210), outline=(180, 142, 48, 190), width=3)
    for i in range(3):
        a0 = math.radians(i * 120.0 - 30.0)
        prev = None
        for st in range(18):
            t = st / 17.0
            ang = a0 + t * 1.45
            rr = 14.0 + t * 38.0
            pt = (c + math.cos(ang) * rr, c + math.sin(ang) * rr)
            if prev is not None:
                draw.line([prev, pt], fill=gold_main, width=max(3, int(11 * (1.0 - t * 0.65))))
            prev = pt
    draw.ellipse([c - 15, c - 15, c + 15, c + 15], fill=gold_main, outline=ink_dark, width=3)
    draw.ellipse([c - 6, c - 6, c + 6, c + 6], fill=ink_dark)
    save_pil(pil, TEX_MINGZI / "sanzhen_seal_array.png")


def gen_mingzi_air_ripple():
    S = 512
    c = S // 2
    rng = np.random.default_rng(701)
    yy, xx = np.mgrid[0:S, 0:S].astype(np.float32)
    r = np.sqrt(((xx - c) / c) ** 2 + ((yy - c) / c) ** 2)
    mist = np.exp(-((r - 0.52) / 0.26) ** 2) * (1.0 - smoothstep(0.84, 0.98, r)) * 0.26
    base_arr = np.zeros((S, S, 4), dtype=np.float32)
    base_arr[..., 0] = 0.84
    base_arr[..., 1] = 0.94
    base_arr[..., 2] = 0.96
    base_arr[..., 3] = mist
    pil = Image.fromarray(np.clip(base_arr * 255.0, 0, 255).astype(np.uint8), mode="RGBA")
    draw = ImageDraw.Draw(pil, "RGBA")
    for arc_i in range(28):
        rad = int(rng.uniform(54, 224))
        a_start = float(rng.uniform(0, 360))
        a_span = float(rng.uniform(28, 95))
        is_ink = arc_i % 3 != 0
        col = (14, 20, 24, int(rng.uniform(135, 225))) if is_ink else (240, 252, 255, int(rng.uniform(120, 190)))
        w = int(rng.uniform(2, 5))
        draw.arc([c - rad, c - rad, c + rad, c + rad], start=a_start, end=a_start + a_span, fill=col, width=w)
    save_pil(pil, TEX_MINGZI / "mingzi_air_ripple.png")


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
    save_rgba(np.dstack([rgb, inside]), TEX_MINGZI / "mingzi_colossal_blade.png")


def gen_item_icons(hero_flame, crown_flame, hero_cloud, hero_tendril):
    S = 128
    pil = Image.new("RGBA", (S, S), (0, 0, 0, 0))
    draw = ImageDraw.Draw(pil, "RGBA")

    for rr in range(42, 33, -1):
        a = int(185 * (1.0 - (rr - 33) / 9.0))
        draw.ellipse([64 - rr, 44 - rr, 64 + rr, 44 + rr], fill=(255, 192, 54, a))
    draw.ellipse([64 - 32, 44 - 32, 64 + 32, 44 + 32], fill=(8, 9, 13, 255), outline=(255, 218, 92, 255), width=2)
    draw.ellipse([64 - 18, 102 - 18, 64 + 18, 102 + 18], fill=(235, 86, 36, 235), outline=(255, 198, 78, 240), width=2)

    f_small = hero_flame.resize((42, 42), Image.Resampling.LANCZOS)
    f_crown = crown_flame.resize((48, 48), Image.Resampling.LANCZOS)
    for ox, oy in [(2, 46), (84, 46), (10, 12), (76, 12), (40, 82)]:
        pil.alpha_composite(f_small, (ox, oy))
    pil.alpha_composite(f_crown, (40, 74))

    branches = [
        [(64, 118), (42, 96), (22, 74), (16, 44), (30, 18)],
        [(64, 118), (86, 96), (106, 74), (112, 44), (98, 18)],
        [(42, 96), (36, 62), (46, 40)],
        [(86, 96), (92, 62), (82, 40)],
        [(22, 74), (6, 58)],
        [(106, 74), (122, 58)],
    ]
    for br in branches:
        for i in range(len(br) - 1):
            draw.line([br[i], br[i + 1]], fill=(10, 12, 12, 255), width=max(2, 7 - i))

    draw.polygon([(64, 34), (86, 56), (78, 82), (50, 82), (42, 56)],
                 fill=(228, 252, 255, 248), outline=(250, 202, 76, 255))
    draw.rectangle([56, 22, 72, 38], fill=(246, 255, 255, 255), outline=(248, 198, 68, 255), width=2)
    draw.rectangle([59, 29, 62, 31], fill=(255, 196, 36, 255))
    draw.rectangle([66, 29, 69, 31], fill=(255, 196, 36, 255))
    save_pil(pil, TEX_ITEM / "chang_shi_ming_zi.png")

    pil2 = Image.new("RGBA", (S, S), (0, 0, 0, 0))
    d2 = ImageDraw.Draw(pil2, "RGBA")

    blade_pts = [(66, 48), (80, 62), (26, 118), (10, 118), (10, 102)]
    d2.polygon(blade_pts, fill=(214, 248, 255, 255), outline=(12, 22, 26, 255))
    d2.line([(73, 55), (16, 112)], fill=(38, 86, 104, 245), width=4)
    d2.line([(69, 51), (14, 106)], fill=(255, 255, 255, 255), width=2)

    cl_mid = hero_cloud.resize((68, 68), Image.Resampling.LANCZOS)
    cl_horn = hero_tendril.resize((54, 54), Image.Resampling.LANCZOS)
    pil2.alpha_composite(cl_horn.transpose(Image.Transpose.FLIP_LEFT_RIGHT), (18, 16))
    pil2.alpha_composite(cl_horn, (58, 44))
    pil2.alpha_composite(cl_mid, (30, 26))

    hilt_grip = [(98, 14), (114, 30), (88, 56), (72, 40)]
    d2.polygon(hilt_grip, fill=(18, 22, 26, 255), outline=(238, 248, 255, 255))
    guard_pts = [(60, 28), (100, 68), (90, 78), (50, 38)]
    d2.polygon(guard_pts, fill=(14, 18, 22, 255), outline=(230, 244, 252, 255))
    d2.ellipse([100, 8, 120, 28], fill=(20, 24, 28, 255), outline=(245, 250, 255, 255), width=2)
    d2.ellipse([72, 50, 80, 58], fill=(232, 184, 62, 255), outline=(12, 14, 16, 255), width=1)
    save_pil(pil2, TEX_ITEM / "san_zhen_ming_zi_jian.png")


if __name__ == "__main__":
    print("Generating v2.4 Masterpiece Painterly Manga Texture Suite for 常世明子 & 三真明子剑...")
    gen_mingzi_ink_bark()
    gen_mingzi_pagoda_hilt()
    hero_cloud, hero_tendril = gen_mingzi_cloud_suite()
    hero_flame, crown_flame = gen_mingzi_cyan_flame_suite()
    gen_mingzi_black_eclipse()
    gen_mingzi_crimson_sun()
    gen_mingzi_astral_skin()
    gen_mingzi_robe_ribbon()
    gen_sanzhen_seal_array()
    gen_mingzi_air_ripple()
    gen_mingzi_colossal_blade()
    gen_item_icons(hero_flame, crown_flame, hero_cloud, hero_tendril)
    print("ALL 20 MINGZI v2.4 MASTERPIECE TEXTURES GENERATED.")

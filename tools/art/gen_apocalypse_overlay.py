#!/usr/bin/env python3
"""Generate 1024x1024 hand-inked manga sakuga radial speedlines & molten crimson heat-shock frame."""

from pathlib import Path
import math
import numpy as np
from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parents[2]
OUT = ROOT / "src/main/resources/assets/wanyeyouri/textures/item/blade/apocalypse_impact_ring.png"


def smoothstep(e0, e1, x):
    t = np.clip((x - e0) / (e1 - e0 + 1e-8), 0.0, 1.0)
    return t * t * (3.0 - 2.0 * t)


def main():
    S = 1024
    yy, xx = np.mgrid[0:S, 0:S].astype(np.float32)
    nx = (xx / (S - 1.0)) * 2.0 - 1.0
    ny = (yy / (S - 1.0)) * 2.0 - 1.0
    r = np.hypot(nx, ny)  # 0 center, ~1.41 corners

    # Subtle crimson-obsidian edge vignette (100% transparent in center r < 0.56!)
    edge = smoothstep(0.56, 1.32, r)
    deep = smoothstep(0.92, 1.40, r)
    c_crimson = np.array([0.82, 0.22, 0.09], dtype=np.float32)
    c_black   = np.array([0.07, 0.02, 0.04], dtype=np.float32)
    rgb = c_crimson * (1.0 - deep[..., None]) + c_black * deep[..., None]

    rgba = np.zeros((S, S, 4), dtype=np.float32)
    rgba[..., :3] = rgb
    rgba[..., 3] = edge * 0.58

    pil = Image.fromarray(np.clip(rgba * 255.0, 0, 255).astype(np.uint8), mode="RGBA")
    draw = ImageDraw.Draw(pil, "RGBA")
    rng = np.random.default_rng(202612)

    cx, cy = S * 0.5, S * 0.5
    # 132 razor-sharp tapered manga sakuga speed-needles converging from screen edges!
    for i in range(132):
        ang = (i / 132.0) * math.tau + rng.uniform(-0.022, 0.022)
        r_inner = S * rng.uniform(0.32, 0.48)
        r_outer = S * 0.78
        half_base = rng.uniform(2.2, 8.5)
        cos_a, sin_a = math.cos(ang), math.sin(ang)
        px_t, py_t = -sin_a, cos_a

        p_tip = (cx + cos_a * r_inner, cy + sin_a * r_inner)
        p_l = (cx + cos_a * r_outer - px_t * half_base, cy + sin_a * r_outer - py_t * half_base)
        p_r = (cx + cos_a * r_outer + px_t * half_base, cy + sin_a * r_outer + py_t * half_base)

        roll = rng.random()
        if roll < 0.62:
            # Pitch-black calligraphy ink speed needle
            col = (12, 4, 8, int(rng.uniform(165, 245)))
        elif roll < 0.86:
            # Molten crimson-orange solar shock streak
            col = (248, 96, 26, int(rng.uniform(115, 195)))
        else:
            # Incandescent white-gold flash needle
            col = (255, 232, 152, int(rng.uniform(135, 215)))
        draw.polygon([p_tip, p_l, p_r], fill=col)

    pil.save(OUT)
    print(f"wrote {OUT.relative_to(ROOT)} ({S}x{S})")


if __name__ == "__main__":
    main()

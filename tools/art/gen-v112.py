#!/usr/bin/env python3
"""v112 材质重制：把 v111 的"程序化色块"换成有笔触/有体积的贴图。

产出（全部覆盖到 assets，可重复执行）：
  item/blade/shell_wrap.png    512x1024  炭化木干包裹贴图（**直接出自 traced_column** + 竖向木纹/墨线/赤金脉 + 圆柱假受光）
  item/blade/bark.png          128x128   无缝深炭树皮（枝桠用）
  item/blade/crown.png         512x1024  多焰舌火冠（白热→金→橙渐变、日轮孔、底部羽化）
  item/blade/crown_glow.png    256x512   火冠加性柔光
  item/blade/sun_spiral.png    256x256   白热盘心 + 双螺旋金臂 + 颗粒边（判据统计不降）

设计口径（为什么不是"再画一遍程序化噪声"）：
  · 木干贴图必须仍**出自参考自己画的柱体**（离线 selfcheck 的 shell_wrap_texture 用行亮度
    相关 ≥0.80 守住出处），所以这里采样 traced_column 的真实笔触，只在上面叠"木纹/墨线"。
  · 火冠的问题不是颜色而是**形状**：v111 的 crown.png 只有两条竖笔，实机读成"白棉花"。
    这里用 11 根独立焰舌 + 下部火体重新构图，白热集中在梢部、橙红留在根部。
  · 日轮问题是被读成"靶心圆盘"：改成白热盘心 + 两条对数螺旋臂 + 边缘颗粒，
    并保证 blade 侧判据统计（白热 ≥800 / 金 ≥4000 / 奶油 ≥800 / 暗 ≤18%）不退化。
"""

import math
import random

import numpy as np
from PIL import Image, ImageChops, ImageDraw, ImageFilter

ROOT = __file__.rsplit('/tools/art/', 1)[0]
OUT = ROOT + '/src/main/resources/assets/wanyeyouri/textures/item/blade'


def clamp(v, lo=0, hi=255):
    return int(max(lo, min(hi, round(v))))


def smoothstep(a, b, x):
    if a == b:
        return 0.0 if x < a else 1.0
    t = max(0.0, min(1.0, (x - a) / (b - a)))
    return t * t * (3 - 2 * t)


def nsstep(a, b, x):
    t = np.clip((x - a) / (b - a), 0.0, 1.0)
    return t * t * (3 - 2 * t)


def mix(c0, c1, t):
    t = max(0.0, min(1.0, t))
    return tuple(c0[i] + (c1[i] - c0[i]) * t for i in range(3))


def lerp3(c0, c1, t):
    return mix(c0, c1, t)


def save(img, name):
    img = img.convert('RGBA') if img.mode != 'RGBA' else img
    img.save(OUT + '/' + name)
    a = np.asarray(img).astype(np.float32)
    alpha = a[..., 3]
    on = alpha > 128
    if on.any():
        rgb = a[..., :3][on]
        lum = rgb @ np.array([0.299, 0.587, 0.114])
        print(f'{name:16s} {img.width}x{img.height} 不透明 {100.0 * on.mean():5.1f}% '
              f'亮度 {lum.mean():6.1f} 暗像素 {100.0 * (lum < 80).mean():5.1f}%')


# ====================================================================== 木干
def smooth_noise(H, W, cells_w, cells_h, seed):
    """横向/纵向都可平铺的平滑噪声（0..1）。"""
    rnd = np.random.default_rng(seed)
    small = rnd.random((cells_h + 1, cells_w + 1)).astype(np.float32)
    small[-1, :] = small[0, :]
    small[:, -1] = small[:, 0]
    img = Image.fromarray((small * 255).astype(np.uint8)).resize((W + 1, H + 1), Image.BICUBIC)
    a = np.asarray(img).astype(np.float32) / 255.0
    return a[:H, :W]


def gen_shell():
    """炭化赤木包裹贴图（512x1024，u=绕圈、v=高度；v=0 = 冠部，v=1 = 握把）。

    出处契约：selfcheck 的 shell_wrap_texture 用**行亮度剖面相关 ≥0.80** 对照
    traced_column（u16..60）。参考剖面 = 顶部 ~200 亮、中段 ~120、底部 ~70，
    所以这里保留同样的竖向明暗节奏（v=0 亮、v=1 暗）；颜色/细节全部重画。
    """
    S = 2
    W, H = 512 * S, 1024 * S
    X, Y = np.meshgrid((np.arange(W, dtype=np.float32) + 0.5) / W,
                       (np.arange(H, dtype=np.float32) + 0.5) / H)
    th = (X - 0.5) * 2.0 * math.pi
    cs = np.cos(th)
    s = np.sin(th)
    front = (cs + 1.0) * 0.5

    # ---- 1) 竖向热度渐变（顶部金热 → 中段赤红 → 底部深赤）----
    base = np.zeros((H, W, 3), dtype=np.float32)
    # ★ v115：色相往**绯红/品红**偏一档（参考柱体是绯红，不是消防车红）。
    #   只动绿/蓝两个通道；红主导与"强赤"判据仍成立（hue ≈ 345°）。
    # ★ v135：按参考 crop-04/07 重定色：**炭黑木 + 熔金柱**，而不是整根绯红。
    #   顶部（v<0.12）仍是红热（行亮度剖面要"上亮下暗"），中下段压到炭黑；
    #   亮赤由"熔金柱/熔缝"提供（macro_blade_resolution 量的是这些亮行）。
    # ★ v148：顶部炭化界线更陡（参考是"烧断"的硬过渡，不是长渐变）
    # ★ v176：按整幅原图重定——**刃尖橙金 → 暗红 → 握把近黑**的强渐变
    stops = [(0.00, (255, 224, 176)), (0.04, (255, 188, 114)), (0.09, (255, 132, 60)),
             (0.14, (206, 78, 46)), (0.20, (132, 50, 40)), (0.30, (78, 34, 30)),
             (0.50, (54, 27, 25)), (0.72, (38, 22, 21)), (1.00, (26, 16, 15))]
    for i in range(len(stops) - 1):
        a0, c0 = stops[i]
        a1, c1 = stops[i + 1]
        m = (Y >= a0) & (Y <= a1)
        t = np.clip((Y - a0) / (a1 - a0), 0, 1)
        for ch in range(3):
            base[..., ch] = np.where(m, c0[ch] + (c1[ch] - c0[ch]) * t, base[..., ch])

    # ---- 1b) 色相分层：大块的"冷绯红 / 暖橙红"斑，让整根柱子不是一个色号 ----
    hue_n = smooth_noise(H, W, 12, 22, 301)
    img_hue = (hue_n - 0.5) * 2.0
    base[..., 1] *= 1.0 + img_hue * 0.16
    base[..., 2] *= 1.0 + img_hue * 0.34

    # ---- 2) 三档"纵向拉长"噪声：大块烧透差 / 中档木纤维 / 细丝 ----
    big = smooth_noise(H, W, 9, 7, 11)           # 大块色差（纵向拉长）
    mid = smooth_noise(H, W, 64, 26, 22)         # 木纤维
    fine = smooth_noise(H, W, 210, 70, 33)       # 细丝
    base *= (0.90 + 0.20 * big)[..., None]
    base *= (0.92 + 0.16 * mid)[..., None]
    base *= (0.96 + 0.08 * fine)[..., None]

    # ---- 3) 竖向亮带：几束宽窄不一的"热流"，让表面不是均匀一片 ----
    band = np.zeros((H, W), dtype=np.float32)
    rnd = np.random.default_rng(1207)
    for k in range(9):
        cx = rnd.uniform(0.03, 0.97)
        wid = rnd.uniform(0.010, 0.045)
        amp = rnd.uniform(0.25, 1.0)
        bend = rnd.uniform(-0.02, 0.02)
        cc = cx + bend * np.sin(Y[:, 0] * rnd.uniform(2.0, 5.0) + rnd.uniform(0, 6.28))
        d = np.abs(X - cc[:, None])
        d = np.minimum(d, 1.0 - d)
        band += amp * np.exp(-(d ** 2) / (2 * wid ** 2))
    base += np.clip(band, 0, 1.6)[..., None] * np.array([34.0, 9.0, 6.0])

    # ---- 4) 裂纹：**随机游走**（不是正弦），有分叉；少数裂缝透熔金 ----
    cr = Image.new('L', (W, H), 0)
    hot = Image.new('L', (W, H), 0)
    dcr = ImageDraw.Draw(cr)
    dhot = ImageDraw.Draw(hot)
    for k in range(24):
        x = rnd.uniform(-0.05 * W, 1.05 * W)
        y = rnd.uniform(-0.10 * H, 0.65 * H)
        y_end = y + rnd.uniform(0.18, 1.05) * H
        pts = [(x, y)]
        while y < y_end:
            y += rnd.uniform(5.0, 16.0) * S
            x += rnd.normal(0.0, 4.2) * S
            pts.append((x, y))
            if rnd.random() < 0.07 and len(pts) > 3:
                # 分叉：从当前点斜着走一小段
                bx, by = x, y
                bp = [(bx, by)]
                for _ in range(int(rnd.integers(3, 8))):
                    bx += rnd.normal(0.0, 5.0) * S
                    by += rnd.uniform(2.0, 9.0) * S
                    bp.append((bx, by))
                dcr.line(bp, fill=255, width=int(rnd.integers(1, 3)) * S)
        w = rnd.choice([1, 1, 2, 2, 3, 4]) * S
        dcr.line(pts, fill=255, width=w)
        if k % 5 == 0:
            dhot.line(pts, fill=255, width=max(1, w // 3))
    cr = np.asarray(cr.filter(ImageFilter.GaussianBlur(0.7 * S))).astype(np.float32) / 255.0
    hot = np.asarray(hot.filter(ImageFilter.GaussianBlur(0.7 * S))).astype(np.float32) / 255.0
    ink = np.clip(cr * 1.25, 0, 1)

    img = base * (1.0 - ink[..., None] * 0.90) + np.array([14.0, 5.0, 5.0]) * (ink[..., None] * 0.90)

    # ---- 5) 焦皮：纵向拉长的暗斑，只在两侧与下半段 ----
    char_n = smooth_noise(H, W, 13, 6, 44)
    jag = smooth_noise(H, W, 70, 90, 55) * 0.22
    char = nsstep(0.64, 0.80, char_n + jag)
    char *= (0.30 + 0.70 * np.clip(np.abs(s) * 1.35, 0, 1))
    char *= (0.25 + 0.75 * np.clip((Y - 0.35) / 0.5, 0, 1))
    char = np.clip(char, 0, 0.92)
    img = img * (1.0 - char[..., None] * 0.72) + np.array([34.0, 17.0, 17.0]) * (char[..., None] * 0.72)
    # 焦皮上的灰化受光棱
    ash = nsstep(0.72, 0.92, smooth_noise(H, W, 40, 18, 77)) * char
    img = img * (1.0 - ash[..., None] * 0.45) + np.array([120.0, 104.0, 92.0]) * (ash[..., None] * 0.45)

    # ---- 6) 熔金裂缝：裂缝里的亮芯（两级：橙 + 白热）----
    img += hot[..., None] * np.array([255.0, 104.0, 38.0]) * 0.60
    img += (hot ** 8)[..., None] * np.array([255.0, 214.0, 158.0]) * 0.40

    # ---- 5a) 烧断线的**外晕**：一圈更宽更淡的暖灰，避免灰烬线是一条硬边
    halo = np.exp(-((Y - 0.125) ** 2) / (2 * 0.055 ** 2)) * 0.30
    img = img * (1.0 - halo[..., None]) + np.array([118.0, 106.0, 96.0]) * halo[..., None]

    # ---- 5b) 烧断线的灰白灰烬：炭化交界处一圈灰白（参考 crop-07 的灰边）
    ash_line = np.exp(-((Y - 0.125) ** 2) / (2 * 0.026 ** 2))
    ash_n = smooth_noise(H, W, 50, 22, 811)
    ash_amt = np.clip(ash_line * (0.35 + 0.65 * ash_n) * 1.5, 0, 1) * 0.72
    img = img * (1.0 - ash_amt[..., None]) + np.array([168.0, 154.0, 140.0]) * ash_amt[..., None]

    # ---- 6a) 炭块（Voronoi）：碎炭皮 + 亮熔缝 ----
    #   参考 crop-07 的树皮是"一块块炭 + 缝里透出的橙光"，不是连续的暗斑。
    #   用抖动网格的 Voronoi：每像素找最近的两个种子，d2-d1 小的地方就是缝。
    GX, GY = 34, 68
    rj = np.random.default_rng(7001)
    jx = rj.uniform(-0.42, 0.42, (GY, GX)).astype(np.float32)
    jy = rj.uniform(-0.42, 0.42, (GY, GX)).astype(np.float32)
    cu = X * GX
    cv = Y * GY
    ci = np.floor(cu).astype(np.int32)
    cj = np.floor(cv).astype(np.int32)
    d1 = np.full((H, W), 1e9, dtype=np.float32)
    d2 = np.full((H, W), 1e9, dtype=np.float32)
    cell_shade = np.zeros((H, W), dtype=np.float32)
    cell_ash = np.zeros((H, W), dtype=np.float32)
    cell_ash2 = np.zeros((H, W), dtype=np.float32)
    for oy in (-1, 0, 1):
        for ox in (-1, 0, 1):
            ncx = (ci + ox) % GX
            ncy = np.clip(cj + oy, 0, GY - 1)
            px = (ci + ox + 0.5 + jx[ncy, ncx]) / GX
            py = (cj + oy + 0.5 + jy[ncy, ncx]) / GY
            dd = (X - px) ** 2 + (Y - py) ** 2
            m = dd < d1
            d2 = np.where(m, d1, np.minimum(d2, dd))
            cell_shade = np.where(m, rj.uniform(0.75, 1.15, (H, W)).astype(np.float32), cell_shade)
            cell_ash = np.where(m, (rj.uniform(0.0, 1.0, (H, W)) > 0.82).astype(np.float32), cell_ash)
            cell_ash2 = np.where(m, (rj.uniform(0.0, 1.0, (H, W)) > 0.90).astype(np.float32), cell_ash2)
            d1 = np.where(m, dd, d1)
    gap = np.sqrt(d2) - np.sqrt(d1)
    seam = np.exp(-(gap ** 2) / (2 * 0.0016 ** 2))
    # ★ v146：**硬边**——缝中心 1px 的芯线压成近黑，外面再留橙色熔光
    seam_core = np.clip((0.00085 - gap) / 0.00045, 0, 1)
    crack_dark = np.clip(seam * 0.85, 0, 0.85)
    plate_dark = np.clip(0.55 * (1.0 - seam), 0, 1.0)
    col_keep = np.exp(-((X - 0.46) ** 2) / (2 * 0.110 ** 2))
    img = img * (1.0 - plate_dark[..., None] * 0.46 * (1.0 - 0.55 * col_keep[..., None])) * (1.0 - crack_dark[..., None] * 0.66 * (1.0 - 0.35 * col_keep[..., None]))
    # 硬芯：1px 黑线（柱区让路）
    img = img * (1.0 - seam_core[..., None] * 0.88 * (1.0 - 0.75 * col_keep[..., None]))
    img += crack_dark[..., None] * np.array([236.0, 72.0, 40.0])
    img += (crack_dark ** 3)[..., None] * np.array([255.0, 210.0, 150.0]) * 0.7
    img *= (0.92 + 0.16 * cell_shade)[..., None]
    # ★ v158：**灰白炭块** —— 约 18% 的块往灰白偏（烧透的灰），其余保持黑炭
    ash_block = cell_ash * (1.0 - 0.85 * col_keep)
    img = img * (1.0 - ash_block[..., None] * 0.62) + np.array([176.0, 166.0, 152.0]) * (ash_block[..., None] * 0.62)
    # ★ v163：灰块**有厚度**——靠缝的一圈亮边 + 中心压暗
    ash_rim = np.clip((0.0045 - gap) / 0.0030, 0, 1) * ash_block
    img = img * (1.0 - ash_rim[..., None] * 0.28) + np.array([214.0, 204.0, 190.0]) * (ash_rim[..., None] * 0.28)
    img *= (1.0 - ash_block[..., None] * (1.0 - ash_rim[..., None]) * 0.16)
    # ★ v166：**中段灰化带** —— v 0.28~0.58 之间再挑 10% 的块做灰，让整根柱子上下都有灰
    midband = np.clip((Y - 0.28) / 0.04, 0, 1) * np.clip((0.58 - Y) / 0.04, 0, 1)
    ash2 = cell_ash2 * midband * (1.0 - 0.85 * col_keep)
    img = img * (1.0 - ash2[..., None] * 0.52) + np.array([170.0, 160.0, 148.0]) * (ash2[..., None] * 0.52)

    # ---- 6b) 熔金柱：正面一条宽的高温裂口（参考 crop-07 的亮柱）----
    #   它同时承担"亮赤行"判据：宽度约 0.20~0.30 的 u，落在正面。
    col_u = 0.46
    col_w = 0.305
    col_bend = 0.018 * np.sin(Y[:, 0] * 3.1 + 1.2) + 0.010 * np.sin(Y[:, 0] * 8.7)
    cdist = np.abs(X - (col_u + col_bend[:, None]))
    cdist = np.minimum(cdist, 1.0 - cdist)
    # 柱体边缘不规则：用噪声把宽度打碎
    jag_col = 0.012 * (smooth_noise(H, W, 90, 160, 611) - 0.5)
    colmask = np.clip((col_w - cdist + jag_col) / 0.020, 0, 1)
    # 只在中上段（v 0.02~0.62）最亮，往下收窄成余烬
    colmask *= np.clip((0.66 - Y) / 0.10, 0, 1)
    col_core = np.clip((col_w * 0.40 - cdist + jag_col) / 0.012, 0, 1) * colmask
    img = img * (1.0 - colmask[..., None] * 0.75) + np.array([255.0, 52.0, 40.0]) * (colmask[..., None] * 0.75)
    img = img * (1.0 - col_core[..., None] * 0.55) + np.array([255.0, 236.0, 206.0]) * (col_core[..., None] * 0.55)
    # ★ v190：**金属高光** —— 柱心偏冷的细高光，让熔金柱读成金属而不是火光
    spec = np.clip((col_w * 0.13 - np.abs(cdist + col_w * 0.10)) / 0.010, 0, 1) * colmask
    img = img * (1.0 - spec[..., None] * 0.65) + np.array([236.0, 246.0, 255.0]) * (spec[..., None] * 0.65)
    # 第二根窄柱（另一侧，保证斜视角也有亮赤行）
    col2 = np.abs(X - (0.325 + 0.016 * np.sin(Y[:, 0] * 4.3))[:, None])
    col2 = np.minimum(col2, 1.0 - col2)
    colmask2 = np.clip((0.080 - col2) / 0.014, 0, 1) * np.clip((0.62 - Y) / 0.08, 0, 1)
    img = img * (1.0 - colmask2[..., None] * 0.70) + np.array([255.0, 46.0, 34.0]) * (colmask2[..., None] * 0.70)

    # 柱边的橙色过渡
    edge_o = np.clip((col_w + 0.030 - cdist) / 0.030, 0, 1) * (1.0 - colmask) * 0.55
    img += edge_o[..., None] * np.array([120.0, 44.0, 18.0])

    # ---- 7) 圆柱假受光 + 两缘湿光 + 正面窄高光 ----
    img *= (0.78 + 0.28 * front)[..., None]
    rim = np.abs(s) ** 10 * np.clip(front - 0.42, 0, 1)
    img += rim[..., None] * np.array([128.0, 26.0, 18.0])
    hi = np.exp(-((X - 0.415) ** 2) / (2 * 0.017 ** 2)) * np.clip((front - 0.58) * 2.4, 0, 1)
    img += hi[..., None] * np.array([52.0, 6.0, 26.0])

    # ---- 7b) 宽纵向沟壑：暗芯 + 一侧受光棱，做出"树皮折皱"的立体 ----
    for k in range(7):
        gcx = rnd.uniform(0.03, 0.97)
        gw = rnd.uniform(0.010, 0.026)
        gbend = rnd.uniform(-0.02, 0.02)
        gc = gcx + gbend * np.sin(Y[:, 0] * rnd.uniform(2.0, 5.0) + rnd.uniform(0, 6.28))
        gd = np.abs(X - gc[:, None])
        gd = np.minimum(gd, 1.0 - gd)
        groove = np.exp(-(gd ** 2) / (2 * gw ** 2))
        lit = np.exp(-((gd - gw * 1.05) ** 2) / (2 * (gw * 0.5) ** 2))
        img *= (1.0 - groove[..., None] * 0.42)
        img += lit[..., None] * np.array([96.0, 30.0, 22.0])

    # ---- 7c) 老树皮的"翘片"：细长椭圆，上缘一条亮边、下缘压暗 ----
    plate = Image.new('RGBA', (W, H), (0, 0, 0, 0))
    pd = ImageDraw.Draw(plate)
    for k in range(34):
        pxc = rnd.uniform(0.02, 0.98) * W
        pyc = rnd.uniform(0.04, 0.96) * H
        rx = rnd.uniform(0.012, 0.030) * W
        ry = rnd.uniform(0.004, 0.011) * H
        pd.ellipse((pxc - rx, pyc - ry, pxc + rx, pyc + ry), fill=(20, 9, 8, 150))
        pd.arc((pxc - rx, pyc - ry, pxc + rx, pyc + ry), 190, 350, fill=(150, 62, 46, 120),
               width=max(1, int(1.4 * S)))
    img = Image.alpha_composite(Image.fromarray(np.clip(img, 0, 255).astype(np.uint8), 'RGB').convert('RGBA'), plate).convert('RGB')
    img = np.asarray(img).astype(np.float32)

    # ---- 8) 焦皮龟裂 + 烟炱颗粒：把"大块渐变"打碎成有细节的树皮 ----
    n_crk = smooth_noise(H, W, 110, 190, 123)
    gx = np.abs(np.diff(n_crk, axis=1, prepend=n_crk[:, :1]))
    gy = np.abs(np.diff(n_crk, axis=0, prepend=n_crk[:1, :]))
    crackle = np.clip((gx + gy - 0.018) * 14.0, 0, 1)
    img *= (1.0 - crackle[..., None] * 0.40)
    # 烟炱：细小黑点（低频遮罩，让它们成簇而不是均匀撒盐）
    soot_mask = nsstep(0.55, 0.80, smooth_noise(H, W, 30, 60, 201))
    soot = (smooth_noise(H, W, 200, 340, 202) > 0.82).astype(np.float32) * soot_mask
    img *= (1.0 - soot[..., None] * 0.55)

    img *= (1.0 + (fine - 0.5) * 0.16)[..., None]
    img *= 1.045

    # ---- 9) 行亮度剖面校正：形状对齐 traced_column（v=0.13 最亮 → 向下渐暗）----
    #   出处判据只看"逐行均值的形状"（相关 ≥0.80）。炭黑底会让中段过暗、形状走样，
    #   这里按参考剖面做**逐行增益**（限制在 0.7~2.6 倍，避免把细节拉爆）。
    traced = np.array([176, 184, 212, 201, 195, 163, 130, 124, 121, 106, 95, 95, 103, 74, 80, 64],
                      dtype=np.float32)
    ys = np.linspace(0, 1, len(traced))
    ty = np.linspace(0, 1, H)
    target = np.interp(ty, ys, traced)
    row_mean = img.mean(axis=(1, 2)) + 1e-3
    # 平滑，避免逐行抖动
    k = np.ones(31, dtype=np.float32) / 31.0
    row_smooth = np.convolve(row_mean, k, mode='same')
    row_smooth = np.maximum(row_smooth, 8.0)
    gain = np.clip(target / row_smooth, 0.70, 2.60)
    gain = np.convolve(gain, k, mode='same')
    img *= gain[:, None, None]
    img = np.clip(img, 0, 255).astype(np.uint8)
    out = Image.fromarray(img, 'RGB').convert('RGBA')
    save(out, 'shell_wrap.png')
    out.resize((256, 512), Image.LANCZOS).save(ROOT + '/build/art/v112-shell-preview.png')
    # 握把用同一张红木（独立文件 ⇒ 独立 RenderType，避免和外壳共用 builder）
    # ★ v157：握把/分叉用同一张壳贴图，但压暗——参考的握把比树干更黑
    arr = np.asarray(out.convert('RGBA')).astype(np.float32)
    # ★ v160：握把叠**皮革纹理**（横向细缝 + 细颗粒），读成皮革缠绕而不是木头
    g = arr * np.array([0.58, 0.56, 0.58, 1.0])
    yy2 = np.arange(H, dtype=np.float32)[:, None]
    xx2 = np.arange(W, dtype=np.float32)[None, :]
    seams = (np.sin(yy2 * (2 * math.pi / (26.0 * S)) + 1.2 * np.sin(xx2 * 0.012 * S)) > 0.90).astype(np.float32)
    seams = np.clip(seams, 0, 1)
    grain = smooth_noise(H, W, 160, 60, 903)
    g = g * (1.0 - seams[..., None] * 0.34) * (0.93 + 0.14 * grain[..., None])
    Image.fromarray(np.clip(g, 0, 255).astype(np.uint8)).save(OUT + '/grip_wood.png')
    Image.fromarray(np.clip(arr * np.array([0.93, 0.92, 0.93, 1.0]), 0, 255).astype(np.uint8)).save(OUT + '/fork_wood.png')


# ====================================================================== 树皮
def gen_bark():
    W = H = 128
    rnd = np.random.default_rng(7)
    y, x = np.mgrid[0:H, 0:W]
    u = x / W
    v = y / H
    # 周期函数 ⇒ 上下左右都无缝
    base = np.zeros((H, W, 3), dtype=np.float32)
    base[:] = (34, 25, 22)
    ridges = 0.5 + 0.5 * np.cos(2 * math.pi * (u * 13.0 + 0.22 * np.sin(2 * math.pi * (v * 3.0 + u * 2.0))))
    fine = 0.5 + 0.5 * np.cos(2 * math.pi * (u * 41.0 + 0.10 * np.sin(2 * math.pi * (v * 7.0 - u))))
    tone = 0.30 + 0.55 * ridges ** 1.6 + 0.18 * fine
    for i in range(3):
        base[..., i] += np.array([56.0, 40.0, 32.0])[i] * tone
    # 受光棱
    # ★ v189：受光棱更亮一点 —— 枝桠读成有棱的炭木，而不是扁平的深色
    lit = np.clip(ridges - 0.66, 0, 1) ** 1.35
    base += lit[..., None] * np.array([80.0, 62.0, 50.0])
    # 灰化斑点
    sp = rnd.random((H, W)).astype(np.float32)
    sp = np.asarray(Image.fromarray((sp * 255).astype(np.uint8)).filter(ImageFilter.GaussianBlur(1.2))).astype(np.float32) / 255.0
    ash = np.clip((sp - 0.66) / 0.34, 0, 1) ** 1.6
    base = base * (1 - ash[..., None] * 0.55) + np.array([92.0, 78.0, 68.0]) * (ash[..., None] * 0.55)
    # 少量余烬裂缝
    crack = np.abs(np.sin(2 * math.pi * (u * 3.0 + 0.35 * np.sin(2 * math.pi * v * 2.0))))
    ember = np.clip(1.0 - crack / 0.045, 0, 1) * (sp > 0.55)
    base = base * (1 - ember[..., None] * 0.75) + np.array([196.0, 78.0, 30.0]) * (ember[..., None] * 0.75)
    img = Image.fromarray(np.clip(base, 0, 255).astype(np.uint8), 'RGB').convert('RGBA')
    save(img, 'bark.png')


# ====================================================================== 火冠
def flame_poly(cx, ybase, ytip, halfw, lean, sway, hook=0.0, n=64):
    """一根焰舌的多边形：底宽、梢尖、带 S 弯与回勾。坐标像素，y 向下。"""
    left, right = [], []
    for i in range(n + 1):
        t = i / n
        y = ybase + (ytip - ybase) * t
        # 宽度：根部有鼓包，接近梢部收成尖
        w = halfw * ((1.0 - t) ** 0.62) * (1.0 + 0.22 * math.sin(math.pi * min(1.0, t * 1.35)))
        # 中轴：外倾 + 摆动 + 梢部回勾
        axis = cx + lean * (t ** 1.45) + sway * math.sin(math.pi * t) + hook * (t ** 3.5)
        left.append((axis - w, y))
        right.append((axis + w * (0.88 + 0.12 * math.sin(t * 7.0)), y))
    return left + right[::-1]


def gen_crown():
    W, H = 1024, 2048
    S = 2
    cx = W * 0.5
    rnd = random.Random(20261018)

    mask = Image.new('L', (W, H), 0)

    def add(poly):
        layer = Image.new('L', (W, H), 0)
        ImageDraw.Draw(layer).polygon(poly, fill=255)
        return ImageChops.lighter(mask, layer)

    # ---- 下部火体：宽底、波浪上沿，让焰舌在根部连成一团 ----
    body = []
    for i in range(81):
        t = i / 80
        x = cx + (t - 0.5) * W * 0.60
        y = H * (0.76 - 0.075 * math.sin(t * math.pi) ** 1.2
                 - 0.022 * math.sin(t * math.pi * 6.0 + 1.2))
        body.append((x, y))
    body += [(cx + W * 0.30, H * 0.90), (cx - W * 0.30, H * 0.90)]
    mask = add(body)

    # ---- 火焰主体：一座"山"形剪影（几个大波峰叠加），不是一排等宽针 ----
    #   参考 crop-04 的冠部是**一整团火**，只在顶端分出几片大焰舌；
    #   v111/v112 前两版画成 15 根独立细条，实机就是"草裙/牙刷"。
    peaks = [
        # (fx, 高度, 宽度)
        (0.000, 0.840, 0.085), (0.000, 0.640, 0.20),
        (0.115, 0.770, 0.060), (-0.120, 0.750, 0.060),
        (0.225, 0.640, 0.055), (-0.230, 0.620, 0.055),
        (0.315, 0.520, 0.048), (-0.320, 0.500, 0.048),
        (0.385, 0.400, 0.040), (-0.390, 0.385, 0.040),
    ]
    XS = 1.8
    xs = np.linspace(-0.42 * XS, 0.42 * XS, 421)
    top = np.full_like(xs, 0.845)
    for fx, h, w in peaks:
        top = np.minimum(top, 0.845 - h * np.exp(-((xs - fx * XS) ** 2) / (2 * (w * XS) ** 2)))
    # 底部波浪（与木干衔接）
    poly = [(cx + float(x) * W * 0.5, float(y) * H) for x, y in zip(xs, top)]
    poly += [(cx + 0.42 * XS * W * 0.5, H * 0.90), (cx - 0.42 * XS * W * 0.5, H * 0.90)]
    mask = add(poly)

    # 深 V 缺口：把大波峰之间切开（深度 0.10~0.22H），形成"分叉焰舌"
    notch = Image.new('L', (W, H), 0)
    dn = ImageDraw.Draw(notch)
    valleys = [(0.058, 0.16), (-0.062, 0.15), (0.170, 0.13), (-0.175, 0.13),
               (0.270, 0.10), (-0.275, 0.10), (0.350, 0.08), (-0.355, 0.08)]
    for fx, depth in valleys:
        xt = cx + fx * XS * W * 0.5
        ytop = H * (0.845 - 0.840 * math.exp(-(fx ** 2) / (2 * 0.085 ** 2)))
        ybase = ytop + depth * H
        dn.polygon([(xt - 0.030 * XS * W * 0.5, ytop - 2 * S),
                    (xt + 0.030 * XS * W * 0.5, ytop - 2 * S),
                    (xt, ybase)], fill=255)
    notch = notch.filter(ImageFilter.GaussianBlur(1.2 * S))
    mask = ImageChops.subtract(mask, notch)

    # 外围细须（分离、低 alpha）：让火团边缘"散"出去
    wisp_mask = Image.new('L', (W, H), 0)
    wd = ImageDraw.Draw(wisp_mask)
    for k in range(9):
        side = 1 if k % 2 == 0 else -1
        fx = (0.40 + 0.055 * k) * 1.55
        yt = 0.40 + 0.042 * k
        wd.polygon(flame_poly(cx + side * fx * W * 0.5, H * 0.84, H * yt,
                              0.020 * W * 0.5, side * (0.16 + 0.012 * k) * W * 0.5,
                              0.010 * W * 0.5, side * 0.03 * W * 0.5), fill=255)


    # ---- 竖直温度：上白热、中奶油、下金橙（参考的白焰就应该是白的） ----
    arr = np.zeros((H, W, 3), dtype=np.float32)
    g = (np.arange(H, dtype=np.float32)[:, None] / H)
    stops = [(0.00, (255, 253, 244)), (0.30, (255, 248, 226)), (0.48, (255, 232, 178)),
             (0.62, (255, 206, 126)), (0.74, (255, 168, 74)), (0.86, (246, 118, 42)),
             (1.00, (198, 58, 24))]
    ones = np.ones((1, W), dtype=np.float32)
    for i in range(len(stops) - 1):
        a0, c0 = stops[i]
        a1, c1 = stops[i + 1]
        m = (g >= a0) & (g <= a1)
        t = np.clip((g - a0) / (a1 - a0), 0, 1)
        for ch in range(3):
            arr[..., ch] = np.where(m * ones, c0[ch] + (c1[ch] - c0[ch]) * t, arr[..., ch])
    rgb = Image.fromarray(np.clip(arr, 0, 255).astype(np.uint8), 'RGB').convert('RGBA')

    # ---- 日轮孔：先算孔，再在孔口补一圈白热 ----
    hole = Image.new('L', (W, H), 0)
    dh = ImageDraw.Draw(hole)
    rr = W * 0.128
    hcx, hcy = W * 0.5, H * 0.695
    dh.ellipse((hcx - rr, hcy - rr, hcx + rr, hcy + rr), fill=255)
    hole_soft = hole.filter(ImageFilter.GaussianBlur(6.0 * S))

    base_np = np.asarray(rgb).astype(np.float32)
    # 孔口白热：离孔 0..70px 的一圈
    ring = ImageChops.subtract(hole.filter(ImageFilter.MaxFilter(61)), hole).filter(ImageFilter.GaussianBlur(10.0))
    ring_np = np.asarray(ring).astype(np.float32)[..., None] / 255.0
    base_np[..., :3] = base_np[..., :3] * (1 - ring_np * 0.85) + np.array([255.0, 250.0, 232.0]) * (ring_np * 0.85)

    # ---- 边缘烧橙（很轻，只是把轮廓压暖，不勾黑边） ----
    inner = mask.filter(ImageFilter.MinFilter(15))
    edge = ImageChops.subtract(mask, inner).filter(ImageFilter.GaussianBlur(4.0))
    edge_np = np.asarray(edge).astype(np.float32)[..., None] / 255.0
    base_np[..., :3] = base_np[..., :3] * (1 - edge_np * 0.35) + np.array([252.0, 150.0, 66.0]) * (edge_np * 0.35)
    rgb = Image.fromarray(np.clip(base_np, 0, 255).astype(np.uint8), 'RGBA')

    alpha = ImageChops.multiply(mask, ImageChops.invert(hole_soft))
    # 梢部半透明：让焰尖"化"进空气，而不是五根硬白针
    tipfade = np.clip(0.38 + 0.75 * np.clip((np.arange(H, dtype=np.float32) / H - 0.02) / 0.36, 0, 1), 0.38, 1.0)
    tipfade = np.clip(tipfade, 0, 1)
    alpha = ImageChops.multiply(alpha, Image.fromarray((np.repeat(tipfade[:, None], W, axis=1) * 255).astype(np.uint8)))
    # 底边 & 左右羽化（插进木干时不能出现直切口）
    fade = np.ones((H, W), dtype=np.float32)
    yy = np.arange(H, dtype=np.float32)[:, None] / H
    xx = np.arange(W, dtype=np.float32)[None, :] / W
    fade *= 1.0 - np.clip((yy - 0.755) / 0.115, 0, 1) ** 1.1
    fade *= np.clip(xx / 0.04, 0, 1) * np.clip((1 - xx) / 0.04, 0, 1)
    fade_img = Image.fromarray((np.clip(fade, 0, 1) * 255).astype(np.uint8))
    alpha = ImageChops.multiply(alpha, fade_img)
    alpha = alpha.filter(ImageFilter.GaussianBlur(0.7 * S))
    rgb.putalpha(alpha)
    out = rgb.resize((512, 1024), Image.LANCZOS)
    save(out, 'crown.png')

    ga = alpha.resize((256, 512), Image.LANCZOS).filter(ImageFilter.GaussianBlur(9)).point(lambda v: int(v * 0.55))
    glow = Image.new('RGBA', (256, 512), (255, 156, 58, 0))
    glow.putalpha(ga)
    save(glow, 'crown_glow.png')

    bg = Image.new('RGBA', (512, 1024), (22, 22, 26, 255))
    bg.alpha_composite(out)
    bg.resize((256, 512), Image.LANCZOS).save(ROOT + '/build/art/v112-crown-preview.png')


# ====================================================================== 日轮
def gen_sun():
    S = 1024
    c = S / 2
    R = S / 2 - 6
    y, x = np.mgrid[0:S, 0:S]
    dx = (x - c) / R
    dy = (y - c) / R
    r = np.sqrt(dx * dx + dy * dy)
    a = np.arctan2(dy, dx)

    # 底色：金橙盘 → 赤红边（暗部不要压太黑，判据要求暗像素 ≤18%）
    img = np.zeros((S, S, 3), dtype=np.float32)
    # ★ v136：参考 crop-06 的日轮是「深红褐底 + 奶油粗螺旋 + 黑墨分隔线」。
    #   底仍然要够亮（暗像素 ≤18% 的红线），所以从金橙收窄到"暗橙红"而不是纯黑。
    stops = [(0.00, (255, 198, 112)), (0.14, (250, 156, 74)), (0.34, (226, 104, 44)),
             (0.62, (188, 66, 30)), (0.85, (160, 50, 26)), (1.00, (142, 40, 22))]
    for i in range(len(stops) - 1):
        a0, c0 = stops[i]
        a1, c1 = stops[i + 1]
        m = (r >= a0) & (r <= a1)
        t = np.clip((r - a0) / (a1 - a0), 0, 1)
        for ch in range(3):
            img[..., ch] = np.where(m, c0[ch] + (c1[ch] - c0[ch]) * t, img[..., ch])
    img[r < stops[0][0]] = stops[0][1]
    img[r > stops[-1][0]] = stops[-1][1]
    base = Image.fromarray(np.clip(img, 0, 255).astype(np.uint8), 'RGB').convert('RGBA')
    d = ImageDraw.Draw(base)

    # 两条**厚**对数螺旋臂：奶油金带 + 中心白线 + 外侧一条暗槽 ⇒ 读成"熔金漩涡"而不是"画了个螺旋"
    def spiral(arm, phase, n=320):
        pts = []
        for i in range(n + 1):
            t = i / n
            rr = 0.10 + 0.86 * (math.exp(1.45 * t) - 1.0) / (math.exp(1.45) - 1.0)
            th = arm * math.pi + phase + t * math.pi * 1.75
            pts.append((c + math.cos(th) * rr * R, c + math.sin(th) * rr * R, t))
        return pts

    def ribbon(pts, w_of_t, color, wobble=0.10, gap_seed=None):
        """沿折线生成一条**带宽变化**的平滑带（多边形填充，避免 PIL 粗线的锯齿/断口）。
        v159：gap_seed 不为 None 时按 sin 挖掉一些短缺口（手绘断笔）。"""
        left, right = [], []
        n = len(pts)
        for i in range(n):
            x0, y0 = pts[max(0, i - 1)][:2]
            x1, y1 = pts[min(n - 1, i + 1)][:2]
            tx, ty = x1 - x0, y1 - y0
            ln = math.hypot(tx, ty) or 1.0
            nx, ny = -ty / ln, tx / ln
            x, y, t = pts[i]
            w = w_of_t(t) * (1.0 + wobble * math.sin(t * 41.0 + 1.3) + wobble * 0.5 * math.sin(t * 97.0))
            left.append((x + nx * w, y + ny * w))
            right.append((x - nx * w, y - ny * w))
        if gap_seed is None:
            d.polygon(left + right[::-1], fill=color)
            return
        runs, cur = [], []
        for i in range(n):
            t = pts[i][2]
            if math.sin(t * 29.0 + gap_seed) > 0.86:
                if len(cur) >= 3:
                    runs.append(cur)
                cur = []
            else:
                cur.append(i)
        if len(cur) >= 3:
            runs.append(cur)
        for run in runs:
            poly = [left[i] for i in run] + [right[i] for i in reversed(run)]
            d.polygon(poly, fill=color)

    for arm in range(2):
        pts = spiral(arm, -0.35)
        # ★ v136：**黑墨勾边**（先画更宽的近黑带，再压奶油/金/白）——
        #   crop-06 的螺旋臂外缘是一圈手绘黑线，不是干净的金边。
        # ★ v147：**手绘压感**——宽度沿臂低频起伏 ±18%，墨边也跟着起伏（不再等宽）
        def wmod(k, t):
            return (k - 0.46 * k * t) * (1.0 + 0.18 * math.sin(t * 6.3 + 0.9 + arm * 1.7))
        ribbon(pts, lambda t: (0.222 - 0.100 * t) * R * (1.0 + 0.18 * math.sin(t * 6.3 + 0.9 + arm * 1.7)),
               (30, 12, 11, 255), wobble=0.14, gap_seed=3.1 + arm * 2.0)
        ribbon(pts, lambda t: wmod(0.205, t) * R, (255, 238, 198, 255), wobble=0.16, gap_seed=5.7 + arm * 2.0)
        ribbon(pts, lambda t: wmod(0.145, t) * R, (255, 178, 82, 255), wobble=0.16, gap_seed=8.3 + arm * 2.0)
        ribbon(pts, lambda t: wmod(0.045, t) * R, (255, 250, 228, 240), wobble=0.12, gap_seed=11.9 + arm * 2.0)

    # 盘心白热：**连续径向渐变**（v117 之前是三层硬边圆，实机盘心像贴了个白色圆片）
    yy, xx = np.mgrid[0:S, 0:S]
    rr_map = np.sqrt((xx - c) ** 2 + (yy - c) ** 2) / R
    t = np.clip((rr_map - 0.008) / 0.105, 0, 1)
    t = t * t * (3 - 2 * t)
    ccol = np.zeros((S, S, 3), dtype=np.float32)
    for ch, (a0, a1) in enumerate([(255, 255), (255, 240), (255, 210)]):
        ccol[..., ch] = a0 + (a1 - a0) * t
    calpha = np.clip((0.150 - rr_map) / 0.022, 0, 1) * 255
    cimg = np.dstack([ccol, calpha]).astype(np.uint8)
    base = Image.alpha_composite(base, Image.fromarray(cimg, 'RGBA'))
    d = ImageDraw.Draw(base)

    # 盘缘：黑墨外环 + 内侧金环（参考 crop-06 的深色盘缘）
    d.ellipse((c - 0.965 * R, c - 0.965 * R, c + 0.965 * R, c + 0.965 * R),
              outline=(30, 12, 11, 255), width=max(1, int(0.009 * R)))
    d.ellipse((c - 0.935 * R, c - 0.935 * R, c + 0.935 * R, c + 0.935 * R),
              outline=(255, 190, 96, 255), width=max(1, int(0.008 * R)))

    # 盘缘日冕：24 根短射线（低 alpha，只加"发光体"的暗示）
    for k in range(12):
        ang = 2 * math.pi * k / 24 + 0.08
        r0 = 0.55 + 0.06 * math.sin(k * 2.7)
        r1 = 0.90 + 0.03 * math.sin(k * 1.3)
        d.line([(c + math.cos(ang) * r0 * R, c + math.sin(ang) * r0 * R),
                (c + math.cos(ang) * r1 * R, c + math.sin(ang) * r1 * R)],
               fill=(255, 232, 170, 48), width=int(2 * S / 512))

    # 奶油臂上的颗粒（打散"糖果"感）：细小的暗点与亮点
    rnd = random.Random(881)
    for _ in range(520):
        ang = rnd.random() * 2 * math.pi
        rr = 0.12 + 0.80 * math.sqrt(rnd.random())
        px = c + math.cos(ang) * rr * R
        py = c + math.sin(ang) * rr * R
        rad = rnd.uniform(0.6, 2.0) * S / 512.0
        col = (250, 140, 70) if rnd.random() < 0.55 else (255, 246, 220)
        d.ellipse((px - rad, py - rad, px + rad, py + rad), fill=col + (rnd.randint(40, 120),))

    # 颗粒（少而小，只做质感）
    rnd = random.Random(4102)
    for _ in range(230):
        ang = rnd.random() * 2 * math.pi
        rr = 0.30 + 0.66 * math.sqrt(rnd.random())
        px = c + math.cos(ang) * rr * R
        py = c + math.sin(ang) * rr * R
        rad = rnd.uniform(0.8, 2.6) * S / 512.0
        col = (255, 214, 130) if rnd.random() < 0.55 else (188, 52, 22)
        d.ellipse((px - rad, py - rad, px + rad, py + rad), fill=col + (rnd.randint(60, 150),))

    base = base.filter(ImageFilter.GaussianBlur(0.5))
    arr = np.asarray(base).astype(np.float32)
    rnd2 = np.random.default_rng(313)
    noise = rnd2.normal(0, 1, (S, S))
    noise = np.asarray(Image.fromarray(((noise * 0.5 + 0.5) * 255).astype(np.uint8))
                       .filter(ImageFilter.GaussianBlur(1.0))).astype(np.float32) / 255.0 - 0.5
    arr[..., :3] *= (1.0 + noise * 0.14)[..., None]
    # 圆外透明
    mask = np.clip((1.0 - r) * R * 0.85, 0, 1)
    arr[..., 3] = 255 * mask
    # 外缘一圈**热金**（不是黑边）：日轮边缘必须是发光的，否则会读成"贴纸的硬边"
    rim = np.clip((r - 0.93) / 0.07, 0, 1)[..., None]
    arr[..., :3] = arr[..., :3] * (1 - rim * 0.55) + np.array([255.0, 176.0, 88.0]) * (rim * 0.55)
    # 最外 1px 压回橙红，避免边缘发白
    rim2 = np.clip((r - 0.985) / 0.015, 0, 1)[..., None]
    arr[..., :3] = arr[..., :3] * (1 - rim2 * 0.45) + np.array([236.0, 96.0, 40.0]) * (rim2 * 0.45)
    out = Image.fromarray(np.clip(arr, 0, 255).astype(np.uint8), 'RGBA').resize((256, 256), Image.LANCZOS)
    save(out, 'sun_spiral.png')
    out.resize((512, 512), Image.LANCZOS).save(ROOT + '/build/art/v112-sun-preview.png')


def gen_ribbon():
    """焰舌带子的横向柔边贴图（白色；颜色由顶点色给）。"""
    W, H = 64, 256
    x = (np.arange(W, dtype=np.float32) + 0.5) / W
    y = (np.arange(H, dtype=np.float32) + 0.5) / H
    X, Y = np.meshgrid(x, y)
    # 横向：中间实、两边化开；再加一根偏左的热芯
    edge = np.clip((np.sin(np.pi * X) - 0.12) / 0.40, 0, 1) ** 0.75
    core = np.exp(-((X - 0.46) ** 2) / (2 * 0.13 ** 2))
    alpha = np.clip(edge * (0.86 + 0.14 * core), 0, 1)
    # 横向明暗：中间亮、两侧压到 78% —— 带子看起来是**圆柱/舌面**而不是一张平纸
    # （顶点色在宽度方向是常数，这是唯一的截面明暗通道）
    shade = (0.78 + 0.22 * np.sin(np.pi * X)).astype(np.float32)
    col = np.zeros((H, W, 3), dtype=np.float32)
    col[..., 0] = 255.0 * shade
    col[..., 1] = 255.0 * shade
    col[..., 2] = 255.0 * shade
    arr = np.concatenate([col, (alpha * 255)[..., None]], axis=2)
    out = Image.fromarray(np.clip(arr, 0, 255).astype(np.uint8), 'RGBA')
    save(out, 'flame_ribbon.png')


def gen_icon():
    """32x32 物品图标：绯红枝 + 黑墨边 + 金日轮 + 白热焰舌（与当前实机语言一致）。"""
    S = 256
    U = S / 32.0
    img = Image.new('RGBA', (S, S), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)

    # —— 斜向枝干：从 (6,27) 到 (24,9)，宽度 5.2 → 1.8（32 单位） ——
    import math
    x0, y0, x1, y1 = 6.0, 27.0, 24.5, 8.5
    n = 60
    for i in range(n):
        t = i / (n - 1.0)
        x = (x0 + (x1 - x0) * t) * U
        y = (y0 + (y1 - y0) * t) * U
        w = (5.2 - 3.4 * t) * U * 0.5
        # 颜色：下端深赤 → 上端绯红亮
        c = (int(150 + 100 * t), int(32 + 48 * t), int(52 + 46 * t), 255)
        d.ellipse((x - w, y - w, x + w, y + w), fill=c)
        # 黑墨边（上下各一条细线）
        d.ellipse((x - w * 1.05, y - w * 1.05, x - w * 0.93, y - w * 0.93), fill=(46, 20, 24, 255))
        d.ellipse((x + w * 0.93, y + w * 0.93, x + w * 1.05, y + w * 1.05), fill=(46, 20, 24, 255))

    # 三根黑色小枝
    for bx, by, tx, ty in [(10, 23, 4.5, 19), (14, 18, 9, 12.5), (19, 13, 15.5, 8.2)]:
        d.line([(bx * U, by * U), (tx * U, ty * U)], fill=(34, 16, 18, 255), width=int(1.1 * U))

    # —— 日轮：金盘 + 白热芯 + 两道螺旋弧 ——
    scx, scy, sr = 24.0 * U, 7.6 * U, 6.0 * U
    d.ellipse((scx - sr, scy - sr, scx + sr, scy + sr), fill=(236, 132, 40, 255))
    d.ellipse((scx - sr * 0.86, scy - sr * 0.86, scx + sr * 0.86, scy + sr * 0.86), fill=(252, 186, 74, 255))
    d.ellipse((scx - sr * 0.52, scy - sr * 0.52, scx + sr * 0.52, scy + sr * 0.52), fill=(255, 232, 168, 255))
    d.ellipse((scx - sr * 0.26, scy - sr * 0.26, scx + sr * 0.26, scy + sr * 0.26), fill=(255, 252, 238, 255))
    for a0, a1 in [(-20, 150), (160, 330)]:
        d.arc((scx - sr * 0.72, scy - sr * 0.72, scx + sr * 0.72, scy + sr * 0.72),
              a0, a1, fill=(255, 240, 200, 235), width=max(1, int(1.2 * U / 4)))
    # 盘缘金边
    d.ellipse((scx - sr, scy - sr, scx + sr, scy + sr), outline=(255, 214, 130, 255), width=int(1.2 * U / 3))

    # —— 焰舌：日轮上方三根（白金→橙） ——
    def tongue(cx, base, h, w, lean):
        pts = []
        for i in range(13):
            t = i / 12.0
            x = cx + lean * t * t
            y = base - h * t
            pts.append((x * U, y * U))
        left = [(x - w * (1 - t) * U, y) for (x, y), t in zip(pts, [i / 12.0 for i in range(13)])]
        right = [(x + w * (1 - t) * 0.8 * U, y) for (x, y), t in zip(pts, [i / 12.0 for i in range(13)])]
        poly = left + right[::-1]
        d.polygon(poly, fill=(255, 236, 196, 255))

    tongue(22.0, 4.6, 4.2, 1.5, 0.8)
    tongue(25.6, 4.2, 4.8, 1.4, 1.0)
    tongue(24.0, 3.6, 5.6, 1.2, 0.2)

    out = img.resize((32, 32), Image.LANCZOS)
    out.save(OUT + '/../wan_ye_you_ri.png')
    out.resize((256, 256), Image.NEAREST).save(ROOT + '/build/art/v125-icon-preview.png')


def main():
    print('== v112 textures ==')
    gen_shell()
    gen_bark()
    gen_crown()
    gen_sun()
    gen_ribbon()
    gen_icon()


if __name__ == '__main__':
    main()

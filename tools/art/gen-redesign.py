#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""Redesign pass: hand-authored assets for the Nirvana Branchless blade.

Outputs (all under src/main/resources/assets/wanyeyouri/textures/):
  item/blade/sun_spiral.png   256x256  golden spiral sun disc (alpha circle)
  item/blade/crown.png        512x1024 traced flame crown, recoloured, sun hole cut
  item/blade/crown_glow.png   256x512  soft additive halo sampled from crown.png
  item/blade/shell_wrap.png   256x512  cylindrical molten-charwood wrap
  item/blade/bark.png          64x64   tileable charred bark for the branch mesh
  textures/item/wan_ye_you_ri.png 32x32 inventory icon

The crown is extracted from the manga panel (reference/derived/crop-05-flame-crown.png)
so the silhouette is the real one, not a procedural starburst.  The sun is drawn
procedurally at 4x and downsampled for a clean, readable spiral.
"""
from PIL import Image, ImageDraw, ImageFilter, ImageChops
import math
import random

ROOT = '/home/dkjsiogu/文档/mod/万业有日涅磐无枝'
OUT = ROOT + '/src/main/resources/assets/wanyeyouri/textures/item/blade'
ITEM = ROOT + '/src/main/resources/assets/wanyeyouri/textures/item'
REF = ROOT + '/reference/derived/crop-05-flame-crown.png'


def clamp(v, lo=0, hi=255):
    return max(lo, min(hi, int(round(v))))


def mix(a, b, t):
    t = max(0.0, min(1.0, t))
    return tuple(clamp(a[i] + (b[i] - a[i]) * t) for i in range(3))


def smoothstep(a, b, x):
    t = max(0.0, min(1.0, (x - a) / (b - a) if b != a else 0.0))
    return t * t * (3 - 2 * t)


# ------------------------------------------------------------------ sun
def gen_sun():
    S = 512
    img = Image.new('RGBA', (S, S), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    cx = cy = S / 2
    R = S / 2 - 6

    # 从外到内的径向底色：外缘暗橙 -> 金 -> 奶油心。不要“靶心”式的深红圈。
    stops = [
        (1.00, (158, 48, 16)),
        (0.965, (224, 92, 24)),
        (0.92, (248, 134, 38)),
        (0.80, (250, 160, 54)),
        (0.65, (252, 190, 90)),
        (0.48, (253, 212, 132)),
        (0.30, (255, 233, 176)),
        (0.16, (255, 245, 212)),
        (0.00, (255, 255, 246)),
    ]
    for i in range(len(stops) - 1):
        r0 = R * stops[i][0]
        r1 = R * stops[i + 1][0]
        d.ellipse((cx - r0, cy - r0, cx + r0, cy + r0), fill=stops[i][1])

    # 细的暗橙外轮廓 + 暖金内环（参考的日轮有一圈被火烤亮的边）
    d.ellipse((cx - R * 0.995, cy - R * 0.995, cx + R * 0.995, cy + R * 0.995), outline=(122, 36, 12), width=5)
    d.ellipse((cx - R * 0.972, cy - R * 0.972, cx + R * 0.972, cy + R * 0.972), outline=(255, 196, 102), width=5)
    d.ellipse((cx - R * 0.955, cy - R * 0.955, cx + R * 0.955, cy + R * 0.955), outline=(245, 128, 40), width=2)

    # 螺旋：2.75 圈，粗、亮、带雕刻感的暗底
    turns = 2.25
    n = 3200
    pts = []
    for i in range(n + 1):
        t = i / n
        th = t * turns * 2 * math.pi
        # 对数螺旋：圈距由内向外越来越大，才不会读成“同心圆靶心”
        r = R * 0.050 * math.exp(0.210 * th)
        pts.append((cx + r * math.cos(th), cy + r * math.sin(th), t))

    def stroke(width_fn, color, alpha=255):
        layer = Image.new('RGBA', (S, S), (0, 0, 0, 0))
        dl = ImageDraw.Draw(layer)
        for i in range(len(pts) - 1):
            t = pts[i][2]
            w = width_fn(t)
            x0, y0, _ = pts[i]
            x1, y1, _ = pts[i + 1]
            dl.line((x0, y0, x1, y1), fill=color + (alpha,), width=max(1, int(w)))
            rr = w / 2
            dl.ellipse((x1 - rr, y1 - rr, x1 + rr, y1 + rr), fill=color + (alpha,))
        img.alpha_composite(layer)

    stroke(lambda t: 26 - 10 * t, (146, 44, 8), 255)       # 雕刻暗槽
    stroke(lambda t: 19 - 7 * t, (248, 178, 66), 255)       # 金主体
    stroke(lambda t: 10 - 3.5 * t, (255, 236, 178), 255)    # 奶油内线
    stroke(lambda t: 4.2 - 1.8 * t, (255, 255, 252), 235)   # 白热反光

    # 盘心大一点的柔光（不是硬白点）
    for r, col in [(R * 0.22, (255, 246, 214)), (R * 0.13, (255, 253, 240)), (R * 0.055, (255, 255, 255))]:
        d.ellipse((cx - r, cy - r, cx + r, cy + r), fill=col)

    # 少量余烬颗粒
    rnd = random.Random(20261017)
    for _ in range(150):
        a = rnd.random() * 2 * math.pi
        rr = R * math.sqrt(rnd.random()) * 0.94
        if rr < R * 0.20:
            continue
        x = cx + rr * math.cos(a)
        y = cy + rr * math.sin(a)
        col = (255, 238, 190) if rnd.random() < 0.5 else (246, 158, 64)
        rad = rnd.uniform(1.0, 3.0)
        d.ellipse((x - rad, y - rad, x + rad, y + rad), fill=col + (rnd.randint(90, 180),))

    # 左下受光、右上稍暗的柔和体积感
    shade = Image.new('RGBA', (S, S), (0, 0, 0, 0))
    dp = shade.load()
    for y in range(S):
        for x in range(S):
            dx = (x - cx) / R
            dy = (y - cy) / R
            rr = math.hypot(dx, dy)
            if rr > 1.0:
                continue
            t = max(0.0, min(1.0, (dx * 0.35 + dy * 0.25)))  # 右下暗
            if t > 0.01:
                dp[x, y] = (0, 0, 0, int(28 * t))
    img.alpha_composite(shade)

    # 圆形 alpha
    mask = Image.new('L', (S, S), 0)
    dm = ImageDraw.Draw(mask)
    dm.ellipse((3, 3, S - 4, S - 4), fill=255)
    mask = mask.filter(ImageFilter.GaussianBlur(1.6))
    out = Image.new('RGBA', (S, S), (0, 0, 0, 0))
    out.paste(img, (0, 0), mask)
    out = out.resize((256, 256), Image.LANCZOS)
    out.save(OUT + '/sun_spiral.png')
    out.resize((512, 512), Image.LANCZOS).save(ROOT + '/build/art/redesign-sun-preview.png')


# ------------------------------------------------------------------ crown
def gen_crown():
    src = Image.open(REF).convert('RGB')
    W, H = src.size
    px = src.load()

    # 1) 只保留真正的白焰芯：亮度高、饱和度低。背景的奶油/橙金一律不要。
    core = Image.new('L', (W, H), 0)
    cp = core.load()
    for y in range(H):
        for x in range(W):
            R, G, B = px[x, y]
            mx = max(R, G, B) / 255.0
            mn = min(R, G, B) / 255.0
            sat = (mx - mn) / max(mx, 1e-6)
            # 白焰是暖白/金白；参考背景的灰云也很亮但 R≈G≈B。
            # 不加暖色门槛会把灰云一起抠下来，三片板上就是一块“灰卡片”。
            warm = (R - B) > 8 or (mx > 0.985 and sat < 0.12)
            if warm and ((mx > 0.905 and sat < 0.22) or (mx > 0.965 and sat < 0.42)):
                cp[x, y] = 255
    # 闭运算补上扫描线造成的小断点，再做连通域过滤
    core = core.filter(ImageFilter.MaxFilter(3)).filter(ImageFilter.MinFilter(3))

    bits = core.load()
    seen = bytearray(W * H)
    keep = bytearray(W * H)
    for y0 in range(H):
        for x0 in range(W):
            idx = y0 * W + x0
            if seen[idx] or bits[x0, y0] < 128:
                continue
            stack = [(x0, y0)]
            seen[idx] = 1
            comp = []
            while stack:
                x, y = stack.pop()
                comp.append((x, y))
                for nx, ny in ((x + 1, y), (x - 1, y), (x, y + 1), (x, y - 1)):
                    if 0 <= nx < W and 0 <= ny < H:
                        ni = ny * W + nx
                        if not seen[ni] and bits[nx, ny] >= 128:
                            seen[ni] = 1
                            stack.append((nx, ny))
            if len(comp) >= 90:
                for (x, y) in comp:
                    keep[y * W + x] = 255
    for y in range(H):
        for x in range(W):
            if bits[x, y] and not keep[y * W + x]:
                bits[x, y] = 0
    core = core.filter(ImageFilter.GaussianBlur(0.7))

    # 2) 内外分层：白热芯 + 金色边缘；再叠暖色光晕
    outer = core.filter(ImageFilter.MaxFilter(7))
    edge = ImageChops.subtract(outer, core).filter(ImageFilter.GaussianBlur(0.9))
    edge = edge.point(lambda v: int(v * 0.80))
    halo = outer.filter(ImageFilter.GaussianBlur(12)).point(lambda v: int(v * 0.34))

    flame = Image.new('RGBA', (W, H), (0, 0, 0, 0))
    fp = flame.load()
    ep = edge.load()
    hp = halo.load()
    for y in range(H):
        for x in range(W):
            a = bits[x, y]
            if a:
                # 白热芯：略带暖白，不要死白
                fp[x, y] = (255, 252, 238, a)
            else:
                e = ep[x, y]
                if e:
                    fp[x, y] = (255, 184, 88, e)
                else:
                    h = hp[x, y]
                    if h:
                        fp[x, y] = (255, 150, 62, h)

    # 3) 放大到 512x1024：先做轮廓/颜色，再放大，边缘更干净
    flame = flame.resize((512, 1024), Image.LANCZOS)

    # 4) 日轮洞（参考源 (225,610)/(450,900)），羽化
    cut = Image.new('L', (512, 1024), 0)
    dc = ImageDraw.Draw(cut)
    scx = 225 / 450 * 512
    scy = 610 / 900 * 1024
    rr = 103
    dc.ellipse((scx - rr, scy - rr, scx + rr, scy + rr), fill=255)
    cut = cut.filter(ImageFilter.GaussianBlur(5))
    inv = ImageChops.invert(cut)

    # 5) 底边和左右边缘羽化：三片板插进木干时不能出现一条直切口
    fade = Image.new('L', (512, 1024), 0)
    fp2 = fade.load()
    for y in range(1024):
        fy = 1.0 - smoothstep(780, 1024, y)
        for x in range(512):
            fx = smoothstep(0, 40, x) * (1.0 - smoothstep(400, 460, x))
            fp2[x, y] = int(255 * fy * fx)
    alpha = ImageChops.multiply(flame.getchannel('A'), inv)
    alpha = ImageChops.multiply(alpha, fade)
    flame.putalpha(alpha)
    flame.save(OUT + '/crown.png')

    # 6) 加性光晕：从 alpha 模糊而来，颜色偏橙金，孔位也保持透明
    galpha = alpha.filter(ImageFilter.GaussianBlur(9)).point(lambda v: int(v * 0.55))
    glow = Image.new('RGBA', (512, 1024), (0, 0, 0, 0))
    glow.putalpha(galpha)
    gp = glow.load()
    for y in range(1024):
        for x in range(512):
            a = gp[x, y][3]
            if a:
                gp[x, y] = (255, 158, 58, a)
    glow.resize((256, 512), Image.LANCZOS).save(OUT + '/crown_glow.png')

    bg = Image.new('RGBA', (512, 1024), (24, 24, 30, 255))
    bg.alpha_composite(flame)
    bg.resize((256, 512), Image.LANCZOS).save(ROOT + '/build/art/redesign-crown-preview.png')


# ------------------------------------------------------------------ shell wrap
def value_noise(w, h, seed, cells_u=16, cells_v=16):
    """Seamless-in-u smooth value noise, bilinear, returns list of w*h floats."""
    rnd = random.Random(seed)
    gw, gh = cells_u, cells_v
    grid = [[rnd.random() for _ in range(gw)] for _ in range(gh + 1)]
    out = [0.0] * (w * h)
    for y in range(h):
        fy = y / (h - 1) * gh
        iy = min(gh - 1, int(fy))
        ty = fy - iy
        ty = ty * ty * (3 - 2 * ty)
        for x in range(w):
            fx = x / w * gw
            ix = int(fx)
            tx = fx - ix
            tx = tx * tx * (3 - 2 * tx)
            x0 = ix % gw
            x1 = (ix + 1) % gw
            a = grid[iy][x0] + (grid[iy][x1] - grid[iy][x0]) * tx
            b = grid[iy + 1][x0] + (grid[iy + 1][x1] - grid[iy + 1][x0]) * tx
            out[y * w + x] = a + (b - a) * ty
    return out


def gen_shell_wrap():
    W, H = 256, 512
    n1 = value_noise(W, H, 9182, 12, 22)
    n2 = value_noise(W, H, 7712, 30, 44)
    n3 = value_noise(W, H, 3121, 64, 96)
    n4 = value_noise(W, H, 5540, 72, 7)   # 竖向拉长的树皮条纹

    char0 = (12, 6, 5)
    char1 = (30, 17, 14)
    char2 = (62, 38, 30)
    ash = (112, 82, 64)
    core0 = (48, 7, 8)
    core1 = (104, 12, 18)
    core2 = (164, 24, 30)
    core3 = (214, 38, 32)
    core4 = (240, 82, 34)
    core5 = (248, 136, 48)
    core6 = (252, 192, 98)
    core7 = (255, 240, 204)
    ember = (255, 146, 44)
    ink = (7, 4, 3)

    # 参考柱体的黑墨枝纹/白热纹：只借它的“线条”，不借它的粉色底
    traced = Image.open(OUT + '/traced_column.png').convert('RGBA')
    TW, TH = traced.size
    tp = traced.load()

    img = Image.new('RGBA', (W, H), (0, 0, 0, 255))
    px = img.load()

    for y in range(H):
        v = y / (H - 1)
        for x in range(W):
            u = (x + 0.5) / W
            th = (u - 0.5) * 2 * math.pi
            s = math.sin(th)
            back = abs(th) > math.pi / 2
            edge = abs(s)

            # ------- 热度：v=0 焰端金白，v=1 握把端深赤
            heat = 1.0 - v
            if heat > 0.86:
                base = mix(core5, core6, (heat - 0.86) / 0.14)
            elif heat > 0.62:
                base = mix(core3, core4, (heat - 0.62) / 0.24)
            elif heat > 0.40:
                base = mix(core2, core3, (heat - 0.40) / 0.22)
            elif heat > 0.20:
                base = mix(core1, core2, (heat - 0.20) / 0.20)
            else:
                base = mix(core0, core1, heat / 0.20)

            # 白热帽只留最上面一小段，不要整块奶油
            cap = smoothstep(0.055, 0.0, v) * (1.0 - 0.55 * edge)
            base = mix(base, core7, cap * 0.62)

            # ------- 圆柱边缘：不规则黑炭皮
            jag = (n1[y * W + x] - 0.5) * 0.20 + (n2[y * W + x] - 0.5) * 0.10
            dark = smoothstep(0.58, 0.94, edge + jag * 0.35)
            streak = n4[y * W + x]
            char_t = dark * 0.80 + max(0.0, streak - 0.55) * 0.45 * (0.35 + 0.65 * dark)
            char_t = max(0.0, min(1.0, char_t))
            base = mix(base, mix(core0, char1, 0.45), char_t * 0.78)
            # 炭皮上的灰化受光棱
            if streak > 0.74 and edge > 0.38:
                base = mix(base, ash, (streak - 0.74) * 1.1 * (0.3 + 0.7 * dark))
            # 最外缘压成近黑，形成焦边
            if edge > 0.90:
                base = mix(base, char0, smoothstep(0.90, 1.0, edge) * 0.72)

            # ------- 竖向木纹/焦裂（按角度和高度弯曲，不是横带）
            grain = math.sin((s * 7.5 + (n1[y * W + x] - 0.5) * 3.0 + v * 1.2) * math.pi)
            grain = 0.5 + 0.5 * grain
            base = mix(base, tuple(int(c * 0.70) for c in base),
                       (0.08 + 0.18 * edge) * (1 - grain) * 0.75)

            # ------- 黑墨裂缝：少而弯，集中在下半段
            crack = 0.0
            for k in range(5):
                cx = 0.18 + 0.64 * ((k + 0.5) / 5)
                amp = 0.045 + 0.018 * (k % 3)
                curl = cx + amp * math.sin(v * (6.0 + k * 1.1) + 1.7 * k)
                d = abs(u - curl)
                d = min(d, 1 - d)
                widow = 0.0060 + 0.0018 * (k % 2)
                if d < widow and v > 0.12:
                    crack = max(crack, 1 - d / widow)
            base = mix(base, ink, crack * 0.84 * (0.45 + 0.55 * (1 - v)))

            # ------- 熔金脉：只在上半段，细、亮，沿木纹向上
            vein = 0.0
            for k in range(5):
                cx = 0.26 + 0.48 * ((k + 0.5) / 5)
                amp = 0.030 + 0.012 * (k % 3)
                curl = cx + amp * math.sin(v * (5.0 + 0.6 * k) + 2.6 * k)
                d = abs(u - curl)
                d = min(d, 1 - d)
                wid = 0.0035 + 0.0016 * (k % 2)
                if d < wid:
                    vein = max(vein, 1 - d / wid)
            vein *= smoothstep(0.58, 0.10, v) * (0.40 + 0.60 * (1 - edge))
            base = mix(base, ember, vein * 0.70)
            base = mix(base, core7, vein * 0.40 * (1 - edge))

            # ------- 细噪点：灰化颗粒，避免大片纯色
            sp = n3[y * W + x]
            if sp > 0.82 and edge > 0.30:
                base = mix(base, ash, (sp - 0.82) * 0.9)
            elif sp < 0.10:
                base = mix(base, char0, (0.10 - sp) * 0.8)

            # ------- 参考柱体的黑墨枝纹（只取暗线，不取粉色底）
            tx = int(max(0, min(TW - 1, 16 + ((s + 1) / 2) * 44)))
            ty = int(max(0, min(TH - 1, v * (TH - 1))))
            tr, tg, tb, ta = tp[tx, ty]
            if ta >= 128:
                tl = (tr * 0.299 + tg * 0.587 + tb * 0.114)
                ink_t = max(0.0, min(1.0, (110.0 - tl) / 110.0))
                # 下半段更强，上半段让给金/白热
                ink_t *= 0.55 + 0.45 * v
                base = mix(base, (9, 5, 4), ink_t * 0.92)
                hot_t = max(0.0, min(1.0, (tl - 218.0) / 37.0))
                base = mix(base, (255, 238, 198), hot_t * 0.22)

            # ------- 大片焦皮：不是只有边缘才黑，参考的柱体正面也有烧焦的斑块
            patch = smoothstep(0.46, 0.74, n2[y * W + x])
            if patch > 0:
                base = mix(base, mix(char1, char2, 0.35), patch * 0.68)
                if n3[y * W + x] > 0.72:
                    base = mix(base, ash, (n3[y * W + x] - 0.72) * 0.9)

            # ------- 握把端：参考的下段是厚炭皮，只在裂缝里透红
            root_char = smoothstep(0.55, 0.88, v) * (0.40 + 0.35 * n2[y * W + x])
            if root_char > 0:
                base = mix(base, mix(char0, char1, 0.55), root_char * 0.62)
            # 下段保留几道红热裂缝
            if v > 0.55:
                root_vein = 0.0
                for k in range(3):
                    cx = 0.30 + 0.40 * ((k + 0.5) / 3)
                    curl = cx + 0.035 * math.sin(v * (11.0 + k * 2.0) + k * 2.1)
                    d = abs(u - curl)
                    d = min(d, 1 - d)
                    if d < 0.006:
                        root_vein = max(root_vein, 1 - d / 0.006)
                base = mix(base, core2, root_vein * smoothstep(0.55, 0.85, v) * 0.55)

            if back:
                base = tuple(int(c * (0.76 + 0.10 * (1 - v))) for c in base)

            px[x, y] = (clamp(base[0]), clamp(base[1]), clamp(base[2]), 255)

    img.save(OUT + '/shell_wrap.png')

    front = img.crop((W // 4, 0, W * 3 // 4, H)).resize((256, 512), Image.LANCZOS)
    front.save(ROOT + '/build/art/redesign-shell-front.png')
    img.resize((128, 256), Image.LANCZOS).save(ROOT + '/build/art/redesign-shell-preview.png')


# ------------------------------------------------------------------ bark
def gen_bark():
    W = H = 64
    img = Image.new('RGBA', (W, H), (0, 0, 0, 255))
    px = img.load()
    n1 = value_noise(W, H, 4401, 8, 8)
    n2 = value_noise(W, H, 991, 24, 24)
    for y in range(H):
        for x in range(W):
            v = n1[y * W + x]
            f = n2[y * W + x]
            # vertical bark ridges
            ridge = 0.5 + 0.5 * math.sin((x / W * 9 + (v - 0.5) * 3.5) * 2 * math.pi)
            base = mix((24, 15, 12), (96, 64, 46), 0.25 + 0.55 * ridge)
            if f > 0.72:
                base = mix(base, (156, 114, 82), (f - 0.72) * 1.7)
            if f < 0.18:
                base = mix(base, (8, 4, 3), (0.18 - f) * 3.0)
            # a few ember fissures
            if v > 0.62 and abs(math.sin((x / W * 4 + y / H * 2) * 2 * math.pi)) > 0.985:
                base = mix(base, (200, 74, 24), 0.7)
            px[x, y] = (clamp(base[0]), clamp(base[1]), clamp(base[2]), 255)
    img.save(OUT + '/bark.png')
    img.resize((256, 256), Image.NEAREST).save(ROOT + '/build/art/redesign-bark-preview.png')


# ------------------------------------------------------------------ icon
def gen_icon():
    """Diagonal fiery branch-sword.  At 16x16 the diagonal silhouette is what
    makes it read as a weapon (a vertical icon kept reading as a bug/torch)."""
    S = 128
    img = Image.new('RGBA', (S, S), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    ink = (8, 5, 4, 255); char = (38, 23, 18, 255); char2 = (82, 50, 36, 255)
    red = (190, 32, 30, 255); red2 = (236, 60, 32, 255); orange = (252, 124, 36, 255)
    gold = (250, 190, 82, 255); cream = (255, 238, 184, 255); white = (255, 255, 250, 255)
    mag = (225, 122, 160, 255); ember = (255, 154, 52, 255)

    d.line((22, 104, 34, 118), fill=ink, width=10)
    d.line((24, 106, 32, 116), fill=char, width=6)
    d.line((26, 108, 30, 114), fill=mag, width=2)
    d.polygon([(18, 108), (24, 120), (30, 120), (26, 112)], fill=char2, outline=ink)

    blade = [(32, 104), (42, 100), (48, 90), (55, 86), (60, 74), (70, 70), (76, 58),
             (86, 52), (96, 36), (104, 20), (110, 18), (112, 26), (102, 44), (94, 60),
             (84, 70), (80, 82), (70, 90), (64, 102), (52, 112), (40, 116)]
    d.polygon(blade, fill=red, outline=ink)
    d.line([(36, 108), (48, 96), (58, 88), (66, 76), (76, 70), (84, 56), (94, 44), (104, 26)], fill=char, width=7)
    d.line([(44, 112), (56, 100), (64, 92), (74, 82), (82, 68), (92, 58), (102, 40)], fill=ink, width=2)
    d.line([(40, 106), (50, 96), (58, 88), (66, 78), (74, 72), (82, 58), (92, 48), (100, 32)], fill=red2, width=10)
    d.line([(42, 106), (52, 96), (60, 88), (68, 78), (76, 72), (84, 58), (94, 48), (102, 32)], fill=orange, width=5)
    d.line([(44, 105), (54, 96), (62, 88), (70, 79), (78, 72), (86, 58), (96, 48), (104, 33)], fill=gold, width=2)
    for a, b in [((52, 94), (58, 84)), ((66, 82), (64, 70)), ((78, 64), (84, 54)),
                 ((88, 50), (86, 40)), ((46, 102), (52, 96))]:
        d.line((a[0], a[1], b[0], b[1]), fill=ink, width=2)
    d.line((58, 90, 40, 86, 30, 92), fill=ink, width=3, joint='curve')
    d.line((66, 78, 50, 70, 42, 72), fill=ink, width=3, joint='curve')
    d.line((76, 64, 66, 50, 58, 52), fill=ink, width=2, joint='curve')
    d.line((84, 54, 92, 42, 98, 44), fill=ink, width=2, joint='curve')

    cx, cy, r = 92, 38, 19
    d.ellipse((cx - r, cy - r, cx + r, cy + r), fill=(146, 52, 16, 255), outline=ink, width=3)
    d.ellipse((cx - r + 3, cy - r + 3, cx + r - 3, cy + r - 3), fill=gold)
    d.ellipse((cx - r + 6, cy - r + 6, cx + r - 6, cy + r - 6), fill=(255, 214, 128, 255))
    for rr, w, col, st, en in [(13, 4, (205, 92, 24, 255), 200, 40),
                               (9, 4, (248, 150, 40, 255), 20, 200),
                               (5, 3, cream, 200, 40)]:
        d.arc((cx - rr, cy - rr, cx + rr, cy + rr), st, en, fill=col, width=w)
    d.ellipse((cx - 3, cy - 3, cx + 3, cy + 3), fill=white)

    flames = [
        [(96, 16), (92, 2), (90, 10), (86, 2), (86, 14), (90, 22)],
        [(102, 20), (106, 4), (108, 14), (114, 8), (110, 24), (104, 26)],
        [(82, 24), (76, 10), (78, 20), (70, 16), (78, 30), (86, 30)],
        [(110, 30), (120, 20), (114, 34), (104, 34)],
    ]
    for f in flames:
        d.polygon([(x, y) for x, y in f], fill=white)
    for f in flames:
        d.line((f[-2][0], f[-2][1], f[-1][0], f[-1][1]), fill=gold, width=2)
    for x, y in [(60, 110), (70, 96), (44, 78), (104, 54), (116, 44), (66, 40)]:
        d.ellipse((x - 2, y - 2, x + 2, y + 2), fill=ember)

    out = img.resize((32, 32), Image.LANCZOS)
    out.save(ITEM + '/wan_ye_you_ri.png')
    out.resize((256, 256), Image.NEAREST).save(ROOT + '/build/art/redesign-icon-preview.png')
    out.resize((16, 16), Image.LANCZOS).resize((256, 256), Image.NEAREST).save(ROOT + '/build/art/redesign-icon-16.png')


if __name__ == '__main__':
    gen_sun()
    gen_crown()
    gen_shell_wrap()
    gen_bark()
    gen_icon()
    print('generated redesign textures')

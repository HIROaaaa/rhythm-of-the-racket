#!/usr/bin/env python3
"""
Generates Phase 3B Minecraft fantasy-storybook layered PNG assets for Spirit Folios.

Outputs under common/src/main/resources/assets/ballsports/textures/folios/:
  - frames/    (256x384 RGBA): card_back, frame_basic, frame_item, frame_gear,
                               frame_status, frame_creature_red, frame_creature_blue,
                               frame_creature_neutral
  - cards/     (256x384 RGBA): 21 gameplay cards + amethyst + dimension (text-free)
  - creatures/ (256x384 RGBA): 8 starter mob portraits (text-free)
  - ores/      (64x64 RGBA):   emerald, redstone, lapis, amethyst crystal badges
"""

import math
import os
import random
from PIL import Image, ImageDraw, ImageFilter

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
OUT_DIR = os.path.join(
    ROOT, "common", "src", "main", "resources", "assets", "ballsports", "textures", "folios"
)

W, H = 256, 384
# Art window spans x:[18..238], y:[22..248]; bottom scroll banner sits in y:[252..354]
ART_CX, ART_CY = 128, 136


def clamp(v, lo=0, hi=255):
    return lo if v < lo else hi if v > hi else int(v)


def lerp_col(c1, c2, t):
    t = max(0.0, min(1.0, t))
    if len(c1) == 4 or len(c2) == 4:
        a1 = c1[3] if len(c1) == 4 else 255
        a2 = c2[3] if len(c2) == 4 else 255
        return (
            clamp(c1[0] + (c2[0] - c1[0]) * t),
            clamp(c1[1] + (c2[1] - c1[1]) * t),
            clamp(c1[2] + (c2[2] - c1[2]) * t),
            clamp(a1 + (a2 - a1) * t),
        )
    return (
        clamp(c1[0] + (c2[0] - c1[0]) * t),
        clamp(c1[1] + (c2[1] - c1[1]) * t),
        clamp(c1[2] + (c2[2] - c1[2]) * t),
        255,
    )


def scale_rgb(c, f):
    a = c[3] if len(c) == 4 else 255
    return (clamp(c[0] * f), clamp(c[1] * f), clamp(c[2] * f), a)


def make_gradient_bg(top_col, mid_col, bot_col, glow_col=None, glow_pos=(128, 132), glow_r=112, seed=1):
    """Creates a rich painterly Minecraft fantasy sky/backdrop with subtle dithered grain and radial aura."""
    rng = random.Random(seed)
    # Render at 128x192 then scale with nearest-neighbor for crisp storybook pixel texture
    sw, sh = W // 2, H // 2
    img = Image.new("RGBA", (sw, sh))
    px = img.load()
    gx, gy = glow_pos[0] / 2.0, glow_pos[1] / 2.0
    gr = max(1.0, glow_r / 2.0)
    for y in range(sh):
        fy = y / float(sh - 1)
        if fy < 0.55:
            base = lerp_col(top_col, mid_col, fy / 0.55)
        else:
            base = lerp_col(mid_col, bot_col, (fy - 0.55) / 0.45)
        for x in range(sw):
            r, g, b, _ = base
            if glow_col is not None:
                d = math.hypot(x - gx, y - gy) / gr
                if d < 1.0:
                    w = (1.0 - d) ** 1.85
                    r = clamp(r + (glow_col[0] - r) * w * 0.72)
                    g = clamp(g + (glow_col[1] - g) * w * 0.72)
                    b = clamp(b + (glow_col[2] - b) * w * 0.72)
            # Subtle pixel-art texture dithering
            jitter = rng.randint(-6, 6) + (((x ^ y) & 1) * 3 - 1)
            px[x, y] = (clamp(r + jitter), clamp(g + jitter), clamp(b + jitter), 255)
    return img.resize((W, H), Image.NEAREST)


def add_radial_glow(img, cx, cy, radius, color, alpha_max=150):
    layer = Image.new("RGBA", img.size, (0, 0, 0, 0))
    d = ImageDraw.Draw(layer)
    steps = 16
    for i in range(steps, 0, -1):
        f = i / float(steps)
        r = radius * f
        a = int(alpha_max * ((1.0 - f) ** 1.6))
        if a <= 0:
            continue
        d.ellipse([cx - r, cy - r, cx + r, cy + r], fill=(color[0], color[1], color[2], a))
    img.alpha_composite(layer)


def add_sparkles(img, color, count=24, seed=42, y_min=28, y_max=238, x_min=24, x_max=232):
    rng = random.Random(seed)
    d = ImageDraw.Draw(img)
    for _ in range(count):
        sx = rng.randint(x_min, x_max)
        sy = rng.randint(y_min, y_max)
        size = rng.choice([2, 3, 4, 6])
        a = rng.randint(140, 245)
        col = (color[0], color[1], color[2], a)
        core = (255, 255, 255, min(255, a + 20))
        if size >= 4:
            d.line([(sx - size, sy), (sx + size, sy)], fill=col, width=2)
            d.line([(sx, sy - size), (sx, sy + size)], fill=col, width=2)
            d.rectangle([sx - 1, sy - 1, sx + 1, sy + 1], fill=core)
        else:
            d.rectangle([sx - 1, sy - 1, sx + 1, sy + 1], fill=col)


def add_vignette(img, strength=110):
    layer = Image.new("RGBA", img.size, (0, 0, 0, 0))
    d = ImageDraw.Draw(layer)
    for k in range(14):
        a = int(strength * ((14 - k) / 14.0) ** 2)
        d.rectangle([k * 2, k * 2, W - 1 - k * 2, H - 1 - k * 2], outline=(6, 10, 16, a), width=2)
    img.alpha_composite(layer)


def draw_pixel_rect(d, x, y, w, h, fill, outline=None, bevel=False):
    d.rectangle([x, y, x + w - 1, y + h - 1], fill=fill)
    if bevel and w >= 6 and h >= 6:
        hi = scale_rgb(fill, 1.28)
        lo = scale_rgb(fill, 0.65)
        d.line([(x, y), (x + w - 1, y)], fill=hi, width=2)
        d.line([(x, y), (x, y + h - 1)], fill=hi, width=2)
        d.line([(x, y + h - 1), (x + w - 1, y + h - 1)], fill=lo, width=2)
        d.line([(x + w - 1, y), (x + w - 1, y + h - 1)], fill=lo, width=2)
    if outline:
        d.rectangle([x, y, x + w - 1, y + h - 1], outline=outline, width=2)


def draw_diamond(d, cx, cy, rx, ry, fill, outline=None):
    pts = [(cx, cy - ry), (cx + rx, cy), (cx, cy + ry), (cx - rx, cy)]
    d.polygon(pts, fill=fill, outline=outline)


def draw_starburst(img, cx, cy, rays, r_in, r_out, color, alpha=85):
    layer = Image.new("RGBA", img.size, (0, 0, 0, 0))
    d = ImageDraw.Draw(layer)
    for i in range(rays):
        a1 = (2 * math.pi * i) / rays
        a2 = a1 + (math.pi / rays) * 0.55
        pts = [
            (cx + math.cos(a1) * r_in, cy + math.sin(a1) * r_in),
            (cx + math.cos(a1) * r_out, cy + math.sin(a1) * r_out),
            (cx + math.cos(a2) * r_out, cy + math.sin(a2) * r_out),
            (cx + math.cos(a2) * r_in, cy + math.sin(a2) * r_in),
        ]
        d.polygon(pts, fill=(color[0], color[1], color[2], alpha))
    img.alpha_composite(layer)


def draw_mountain_horizon(d, y_base, color, seed=10, amp=26):
    rng = random.Random(seed)
    pts = [(0, H)]
    x = 0
    while x <= W + 16:
        pts.append((x, y_base - rng.randint(0, amp)))
        x += 16
    pts.append((W, H))
    d.polygon(pts, fill=color)


def draw_trees_silhouette(d, y_base, color, count=7, seed=19):
    rng = random.Random(seed)
    for _ in range(count):
        tx = rng.randint(18, W - 18)
        th = rng.randint(36, 68)
        tw = rng.randint(18, 30)
        d.rectangle([tx - 3, y_base - 14, tx + 3, y_base + 12], fill=scale_rgb(color, 0.7))
        for tier in range(3):
            ty = y_base - 12 - tier * (th // 4)
            hw = tw * (3 - tier) // 3
            d.polygon([(tx, ty - th // 2), (tx - hw, ty), (tx + hw, ty)], fill=color)


def draw_block_3d(d, cx, cy, size, top_c, left_c, right_c, outline=(18, 16, 22, 255)):
    """Isometric Minecraft cube with crisp shaded faces."""
    dx = int(size * 0.86)
    dy = int(size * 0.48)
    h = int(size * 0.96)
    top = [(cx, cy - dy), (cx + dx, cy), (cx, cy + dy), (cx - dx, cy)]
    left = [(cx - dx, cy), (cx, cy + dy), (cx, cy + dy + h), (cx - dx, cy + h)]
    right = [(cx + dx, cy), (cx, cy + dy), (cx, cy + dy + h), (cx + dx, cy + h)]
    d.polygon(top, fill=top_c, outline=outline)
    d.polygon(left, fill=left_c, outline=outline)
    d.polygon(right, fill=right_c, outline=outline)


def draw_corner_filigree(d, x, y, dx, dy, gold, bright, dark):
    """Ornate corner scrollwork bracket pointing inward along (dx, dy)."""
    pts = [
        (x, y),
        (x + dx * 28, y),
        (x + dx * 22, y + dy * 7),
        (x + dx * 10, y + dy * 7),
        (x + dx * 7, y + dy * 10),
        (x + dx * 7, y + dy * 22),
        (x, y + dy * 28),
    ]
    d.polygon(pts, fill=gold, outline=dark)
    d.line([(x + dx * 3, y + dy * 3), (x + dx * 22, y + dy * 3)], fill=bright, width=2)
    d.line([(x + dx * 3, y + dy * 3), (x + dx * 3, y + dy * 22)], fill=bright, width=2)
    draw_diamond(d, x + dx * 13, y + dy * 13, 5, 5, bright, outline=dark)


# ==============================================================================
# 1. LAYERED FRAMES & CARD BACK (256x384 RGBA)
# ==============================================================================

def build_layered_frame(outer_rgb, mid_rgb, trim_rgb, banner_rgb, accent_rgb, style="basic"):
    """Builds a transparent-window 256x384 ornate frame overlay."""
    img = Image.new("RGBA", (W, H), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)

    dark_edge = (18, 15, 22, 255)
    outer = outer_rgb + (255,)
    mid = mid_rgb + (255,)
    trim = trim_rgb + (255,)
    trim_hi = scale_rgb(trim, 1.28)
    trim_lo = scale_rgb(trim, 0.58)
    banner = banner_rgb + (255,)
    accent = accent_rgb + (255,)

    # Solid frame perimeter leaving art window x:[18..237], y:[22..247] transparent
    # Top bar
    d.rectangle([0, 0, W - 1, 21], fill=outer)
    # Bottom section (banner + footer)
    d.rectangle([0, 248, W - 1, H - 1], fill=outer)
    # Left & right pillars
    d.rectangle([0, 0, 17, H - 1], fill=outer)
    d.rectangle([W - 18, 0, W - 1, H - 1], fill=outer)

    # Subtle stone/metal block brick pattern on outer bezel
    rng = random.Random(hash(style) & 0xFFFF)
    for bx in range(4, W - 4, 16):
        c1 = scale_rgb(mid, rng.uniform(0.86, 1.12))
        d.rectangle([bx, 4, min(W - 5, bx + 13), 16], fill=c1)
        c2 = scale_rgb(mid, rng.uniform(0.86, 1.12))
        d.rectangle([bx, H - 17, min(W - 5, bx + 13), H - 5], fill=c2)
    for by in range(20, H - 20, 16):
        c1 = scale_rgb(mid, rng.uniform(0.86, 1.12))
        d.rectangle([4, by, 13, min(H - 21, by + 13)], fill=c1)
        c2 = scale_rgb(mid, rng.uniform(0.86, 1.12))
        d.rectangle([W - 14, by, W - 5, min(H - 21, by + 13)], fill=c2)

    # Outer double beveled border
    d.rectangle([0, 0, W - 1, H - 1], outline=dark_edge, width=3)
    d.rectangle([3, 3, W - 4, H - 4], outline=trim, width=3)
    d.rectangle([5, 5, W - 6, H - 6], outline=trim_hi, width=1)
    d.rectangle([14, 14, W - 15, H - 15], outline=trim_lo, width=2)

    # Inner art window double gilded border
    d.rectangle([16, 20, W - 17, 249], outline=dark_edge, width=3)
    d.rectangle([17, 21, W - 18, 248], outline=trim, width=2)

    # Style-specific ornaments along pillars
    if style == "gear":
        for ry in [52, 114, 176, 232]:
            for rx in [9, W - 10]:
                d.ellipse([rx - 4, ry - 4, rx + 4, ry + 4], fill=trim_hi, outline=dark_edge)
                d.point((rx - 1, ry - 1), fill=(255, 255, 255, 255))
    elif style == "item":
        for ry in [62, 136, 210]:
            for rx in [9, W - 10]:
                draw_diamond(d, rx, ry, 4, 7, accent, outline=dark_edge)
    elif style == "status":
        for ry in [46, 94, 142, 190, 234]:
            for rx in [9, W - 10]:
                draw_diamond(d, rx, ry, 4, 4, accent, outline=dark_edge)
        # Subtle inner dark purple shadow inside art window corners
        for k in range(8):
            a = int(90 * (8 - k) / 8.0)
            d.rectangle([19 + k, 23 + k, W - 20 - k, 246 - k], outline=(76, 30, 120, a), width=1)
    elif style.startswith("creature"):
        # 3B exclusive double-layer carved golden filigree frame + team shimmer!
        d.rectangle([8, 8, W - 9, H - 9], outline=trim_hi, width=2)
        d.rectangle([12, 12, W - 13, H - 13], outline=accent, width=2)
        # Side sculpted pillars with jewel inlays
        for ry in [74, 136, 198]:
            for rx in [9, W - 10]:
                draw_diamond(d, rx, ry, 6, 9, trim_hi, outline=dark_edge)
                draw_diamond(d, rx, ry, 3, 5, accent)
        # Top center crown crest
        crown = [(104, 18), (112, 6), (120, 13), (128, 3), (136, 13), (144, 6), (152, 18)]
        d.polygon(crown, fill=trim_hi, outline=dark_edge)
        draw_diamond(d, 128, 13, 5, 5, accent, outline=dark_edge)

    # Lower scroll banner plate for crisp bilingual Minecraft font title overlay (NO text baked in!)
    bx1, by1, bx2, by2 = 16, 254, W - 17, 358
    d.rectangle([bx1, by1, bx2, by2], fill=banner, outline=dark_edge, width=2)
    # Parchment / dark velvet inner recessed card plate
    inner_plate = scale_rgb(banner, 0.72)
    d.rectangle([bx1 + 5, by1 + 5, bx2 - 5, by2 - 5], fill=inner_plate, outline=trim, width=2)
    # Horizontal decorative gold separator inside lower banner
    d.line([(bx1 + 14, by1 + 54), (bx2 - 14, by1 + 54)], fill=trim_lo, width=2)
    draw_diamond(d, W // 2, by1 + 54, 6, 4, trim_hi, outline=dark_edge)
    # Ornamental crest at top center of banner divider
    draw_diamond(d, W // 2, 249, 12, 7, trim_hi, outline=dark_edge)
    draw_diamond(d, W // 2, 249, 6, 4, accent)

    # Top-left ore gem socket bezel (card frames only)
    if not style.startswith("creature"):
        cx, cy = 28, 32
        draw_diamond(d, cx, cy, 20, 20, dark_edge)
        draw_diamond(d, cx, cy, 18, 18, trim)
        draw_diamond(d, cx, cy, 14, 14, (20, 26, 36, 235))

    # Corner filigree scrolls on all 4 corners
    draw_corner_filigree(d, 6, 6, 1, 1, trim, trim_hi, dark_edge)
    draw_corner_filigree(d, W - 7, 6, -1, 1, trim, trim_hi, dark_edge)
    draw_corner_filigree(d, 6, H - 7, 1, -1, trim, trim_hi, dark_edge)
    draw_corner_filigree(d, W - 7, H - 7, -1, -1, trim, trim_hi, dark_edge)

    return img


def build_card_back():
    img = make_gradient_bg((14, 44, 48), (18, 62, 58), (11, 28, 36), glow_col=(62, 198, 168), glow_pos=(128, 192), glow_r=135, seed=777)
    d = ImageDraw.Draw(img)
    gold = (224, 178, 88, 255)
    gold_hi = (255, 230, 148, 255)
    gold_lo = (128, 92, 36, 255)
    dark = (14, 18, 24, 255)

    # Subtle diamond damask weave
    for y in range(28, H - 28, 20):
        for x in range(28, W - 28, 20):
            draw_diamond(d, x, y, 7, 7, (26, 84, 78, 95), outline=(14, 42, 40, 110))

    # Outer double gilded grimoire border
    d.rectangle([0, 0, W - 1, H - 1], outline=dark, width=4)
    d.rectangle([4, 4, W - 5, H - 5], outline=gold, width=4)
    d.rectangle([10, 10, W - 11, H - 11], outline=gold_lo, width=2)
    d.rectangle([16, 16, W - 17, H - 17], outline=gold_hi, width=2)
    d.rectangle([22, 22, W - 23, H - 23], outline=(108, 196, 168, 180), width=1)

    # Intricate center compass rose & foliate medallion
    cx, cy = W // 2, H // 2
    draw_starburst(img, cx, cy, 12, 20, 96, (255, 218, 120), alpha=55)
    d = ImageDraw.Draw(img)
    d.ellipse([cx - 66, cy - 66, cx + 66, cy + 66], fill=(15, 36, 44, 235), outline=gold, width=4)
    d.ellipse([cx - 56, cy - 56, cx + 56, cy + 56], outline=gold_hi, width=2)
    # 8-point compass star
    for k in range(8):
        ang = k * math.pi / 4.0
        r_tip = 52 if k % 2 == 0 else 36
        p_tip = (cx + math.cos(ang) * r_tip, cy + math.sin(ang) * r_tip)
        p_l = (cx + math.cos(ang - 0.35) * 16, cy + math.sin(ang - 0.35) * 16)
        p_r = (cx + math.cos(ang + 0.35) * 16, cy + math.sin(ang + 0.35) * 16)
        d.polygon([(cx, cy), p_l, p_tip], fill=gold_hi if k % 2 == 0 else gold)
        d.polygon([(cx, cy), p_tip, p_r], fill=gold if k % 2 == 0 else gold_lo)
    draw_diamond(d, cx, cy, 18, 18, (26, 98, 92, 255), outline=gold_hi)
    draw_diamond(d, cx, cy, 10, 10, (116, 240, 200, 255))
    draw_diamond(d, cx - 2, cy - 2, 4, 4, (255, 255, 240, 255))

    # Top and bottom symmetrical filigree crests
    for y_crest in (72, H - 72):
        draw_diamond(d, cx, y_crest, 34, 10, gold_lo, outline=dark)
        draw_diamond(d, cx, y_crest, 26, 7, gold)
        draw_diamond(d, cx, y_crest, 10, 5, gold_hi)

    # 4 corner ore dots
    corners = [
        (36, 36, (58, 218, 126)),
        (W - 36, 36, (238, 82, 82)),
        (36, H - 36, (78, 148, 255)),
        (W - 36, H - 36, (194, 118, 255)),
    ]
    for ox, oy, col in corners:
        draw_diamond(d, ox, oy, 11, 11, gold, outline=dark)
        draw_diamond(d, ox, oy, 7, 7, col + (255,))
        draw_diamond(d, ox - 2, oy - 2, 2, 2, (255, 255, 255, 255))

    draw_corner_filigree(d, 7, 7, 1, 1, gold, gold_hi, dark)
    draw_corner_filigree(d, W - 8, 7, -1, 1, gold, gold_hi, dark)
    draw_corner_filigree(d, 7, H - 8, 1, -1, gold, gold_hi, dark)
    draw_corner_filigree(d, W - 8, H - 8, -1, -1, gold, gold_hi, dark)
    add_vignette(img, 70)
    return img


# ==============================================================================
# 2. ORE GEM BADGES (64x64 RGBA)
# ==============================================================================

def build_ore_gem(name, core_rgb, hi_rgb, dark_rgb):
    img = Image.new("RGBA", (64, 64), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    cx, cy = 32, 32
    outline = (16, 18, 26, 255)
    core = core_rgb + (255,)
    hi = hi_rgb + (255,)
    lo = dark_rgb + (255,)

    if name == "emerald":
        # Octagonal cut emerald
        pts = [(22, 8), (42, 8), (54, 20), (54, 44), (42, 56), (22, 56), (10, 44), (10, 20)]
        d.polygon(pts, fill=core, outline=outline)
        d.polygon([(22, 8), (42, 8), (38, 18), (26, 18)], fill=hi)
        d.polygon([(10, 20), (22, 8), (26, 18), (18, 26)], fill=scale_rgb(hi, 0.92))
        d.polygon([(42, 56), (54, 44), (46, 38), (38, 46)], fill=lo)
        d.polygon([(22, 56), (42, 56), (38, 46), (26, 46)], fill=lo)
        d.rectangle([22, 20, 42, 44], fill=core, outline=hi, width=2)
        d.polygon([(24, 22), (34, 22), (24, 34)], fill=(235, 255, 244, 220))
    elif name == "redstone":
        # Radiant faceted ruby/redstone cluster
        pts = [(32, 6), (52, 22), (48, 46), (32, 58), (16, 46), (12, 22)]
        d.polygon(pts, fill=core, outline=outline)
        d.polygon([(32, 6), (52, 22), (32, 28)], fill=hi)
        d.polygon([(32, 6), (12, 22), (32, 28)], fill=scale_rgb(hi, 0.88))
        d.polygon([(52, 22), (48, 46), (32, 58), (32, 28)], fill=lo)
        draw_diamond(d, 32, 30, 11, 13, hi)
        draw_diamond(d, 28, 24, 5, 6, (255, 242, 238, 240))
    elif name == "lapis":
        # Royal blue oval sapphire/lapis with gold pyrite flecks
        d.ellipse([10, 8, 54, 56], fill=core, outline=outline, width=3)
        d.pieslice([12, 10, 52, 54], 190, 320, fill=hi)
        d.pieslice([12, 10, 52, 54], 15, 145, fill=lo)
        d.ellipse([19, 17, 45, 47], fill=core, outline=hi, width=2)
        for px, py in [(24, 24), (37, 29), (29, 39), (39, 21)]:
            d.rectangle([px, py, px + 3, py + 3], fill=(250, 214, 108, 255))
        d.ellipse([21, 18, 29, 26], fill=(235, 248, 255, 230))
    else:
        # Amethyst twin crystal shard
        main = [(34, 5), (50, 24), (44, 54), (24, 56), (18, 26)]
        sub = [(16, 18), (28, 32), (24, 55), (10, 48), (8, 30)]
        d.polygon(sub, fill=lo, outline=outline)
        d.polygon(main, fill=core, outline=outline)
        d.polygon([(34, 5), (18, 26), (34, 34)], fill=hi)
        d.polygon([(34, 5), (50, 24), (34, 34)], fill=scale_rgb(core, 1.15))
        d.polygon([(34, 34), (50, 24), (44, 54)], fill=lo)
        d.polygon([(26, 18), (33, 10), (31, 27)], fill=(252, 236, 255, 235))
    return img


# ==============================================================================
# 3. 21+ TEXT-FREE CARD ILLUSTRATIONS (256x384 RGBA)
# ==============================================================================

def draw_sword_blade(d, cx, cy, length, blade_hi, blade_lo, guard_c, grip_c, angle_deg=-42):
    """Draws a crisp pixel-styled diagonal Minecraft sword."""
    rad = math.radians(angle_deg)
    ca, sa = math.cos(rad), math.sin(rad)

    def rot(px, py):
        return (cx + px * ca - py * sa, cy + px * sa + py * ca)

    # Blade upper & lower halves
    tip = rot(length, 0)
    b_top = [rot(-6, -11), rot(length - 18, -11), tip, rot(-6, 0)]
    b_bot = [rot(-6, 0), tip, rot(length - 18, 11), rot(-6, 11)]
    d.polygon(b_top, fill=blade_hi, outline=(18, 22, 30, 255))
    d.polygon(b_bot, fill=blade_lo, outline=(18, 22, 30, 255))
    d.line([rot(-4, 0), rot(length - 8, 0)], fill=(255, 255, 255, 200), width=2)
    # Crossguard
    guard = [rot(-16, -28), rot(-2, -28), rot(-2, 28), rot(-16, 28)]
    d.polygon(guard, fill=guard_c, outline=(18, 16, 20, 255))
    # Grip & pommel
    grip = [rot(-50, -7), rot(-16, -7), rot(-16, 7), rot(-50, 7)]
    d.polygon(grip, fill=grip_c, outline=(18, 16, 20, 255))
    pom = [rot(-62, -11), rot(-48, -11), rot(-48, 11), rot(-62, 11)]
    d.polygon(pom, fill=guard_c, outline=(18, 16, 20, 255))


def build_card_art(kind):
    if kind == "attack":
        img = make_gradient_bg((48, 16, 24), (92, 28, 32), (34, 16, 22), glow_col=(255, 128, 56), glow_pos=(132, 130), glow_r=105, seed=101)
        draw_starburst(img, 128, 132, 10, 18, 118, (255, 146, 62), alpha=68)
        d = ImageDraw.Draw(img)
        draw_mountain_horizon(d, 232, (28, 12, 18, 255), seed=101, amp=22)
        # Dynamic red-gold slash arc behind blade
        d.arc([38, 42, 218, 218], 210, 355, fill=(255, 198, 86, 220), width=9)
        d.arc([48, 52, 208, 208], 220, 345, fill=(255, 92, 62, 200), width=6)
        draw_sword_blade(d, 116, 148, 92, (236, 244, 252, 255), (156, 174, 192, 255), (224, 172, 68, 255), (124, 76, 42, 255))
        add_sparkles(img, (255, 206, 112), 26, seed=101)

    elif kind == "block":
        img = make_gradient_bg((20, 36, 62), (38, 68, 106), (18, 28, 44), glow_col=(118, 198, 255), glow_pos=(128, 132), glow_r=110, seed=102)
        add_radial_glow(img, 128, 132, 94, (130, 210, 255), 95)
        d = ImageDraw.Draw(img)
        draw_mountain_horizon(d, 234, (16, 26, 42, 255), seed=102, amp=18)
        # Classic sturdy oak-and-iron Minecraft shield
        sh = [(74, 58), (182, 58), (182, 152), (128, 212), (74, 152)]
        d.polygon(sh, fill=(166, 114, 62, 255), outline=(22, 18, 22, 255))
        for px in range(86, 178, 16):
            d.line([(px, 64), (px, 162)], fill=(126, 82, 42, 255), width=2)
        # Iron reinforcement rim & cross band
        d.polygon(sh, outline=(196, 212, 228, 255), width=7)
        d.rectangle([76, 108, 180, 124], fill=(176, 192, 210, 255), outline=(24, 28, 36, 255), width=2)
        draw_diamond(d, 128, 116, 18, 22, (74, 168, 244, 255), outline=(255, 224, 126, 255))
        draw_diamond(d, 125, 110, 6, 8, (226, 248, 255, 230))
        # Deflected spark rays
        for ox, oy in [(184, 88), (192, 102), (174, 74)]:
            d.line([(160, 106), (ox, oy)], fill=(255, 236, 148, 235), width=3)
        add_sparkles(img, (186, 232, 255), 20, seed=102)

    elif kind == "golden_apple":
        img = make_gradient_bg((62, 40, 14), (112, 74, 22), (44, 26, 12), glow_col=(255, 224, 96), glow_pos=(128, 134), glow_r=115, seed=103)
        draw_starburst(img, 128, 136, 14, 16, 112, (255, 236, 128), alpha=80)
        add_radial_glow(img, 128, 138, 86, (255, 218, 88), 125)
        d = ImageDraw.Draw(img)
        # Golden apple body (chunky Minecraft faceted apple)
        d.ellipse([66, 84, 144, 198], fill=(244, 188, 36, 255), outline=(74, 42, 10, 255), width=3)
        d.ellipse([112, 84, 190, 198], fill=(244, 188, 36, 255), outline=(74, 42, 10, 255), width=3)
        d.ellipse([72, 90, 184, 196], fill=(252, 206, 54, 255))
        # Rich highlight & golden-orange shading
        d.pieslice([74, 92, 182, 194], 10, 145, fill=(214, 144, 22, 255))
        d.ellipse([86, 102, 124, 136], fill=(255, 246, 176, 240))
        d.rectangle([94, 110, 108, 124], fill=(255, 255, 242, 255))
        # Stem & emerald leaf
        d.polygon([(123, 88), (132, 88), (138, 56), (126, 54)], fill=(122, 74, 34, 255), outline=(36, 22, 12, 255))
        d.polygon([(134, 68), (168, 52), (176, 68), (146, 82)], fill=(78, 206, 108, 255), outline=(22, 68, 34, 255))
        d.line([(138, 72), (166, 60)], fill=(166, 248, 176, 255), width=2)
        add_sparkles(img, (255, 246, 166), 30, seed=103)

    elif kind == "tnt":
        img = make_gradient_bg((58, 18, 14), (112, 34, 20), (36, 12, 12), glow_col=(255, 138, 42), glow_pos=(128, 136), glow_r=115, seed=104)
        draw_starburst(img, 128, 136, 12, 22, 118, (255, 126, 44), alpha=80)
        d = ImageDraw.Draw(img)
        # Isometric TNT block (text-free classic white band + dark pixel dots representing fuse/stripes)
        draw_block_3d(d, 128, 116, 62, (198, 46, 38, 255), (218, 52, 42, 255), (164, 34, 28, 255))
        # White center band on left and right isometric faces
        d.polygon([(75, 134), (128, 164), (128, 188), (75, 158)], fill=(242, 236, 226, 255), outline=(24, 18, 18, 255))
        d.polygon([(181, 134), (128, 164), (128, 188), (181, 158)], fill=(214, 206, 194, 255), outline=(24, 18, 18, 255))
        # Stylized dark dynamite stripes (no letters!)
        for offset in (0.22, 0.50, 0.78):
            lx = int(75 + (128 - 75) * offset)
            ly = int(146 + (176 - 146) * offset)
            d.rectangle([lx - 4, ly - 5, lx + 4, ly + 5], fill=(32, 26, 26, 255))
            rx = int(181 - (181 - 128) * offset)
            d.rectangle([rx - 4, ly - 5, rx + 4, ly + 5], fill=(42, 34, 34, 255))
        # Sizzling fuse & glowing orange-yellow sparks on top
        d.line([(128, 112), (132, 84), (148, 68)], fill=(218, 198, 156, 255), width=5)
        add_radial_glow(img, 150, 66, 34, (255, 224, 88), 210)
        d = ImageDraw.Draw(img)
        draw_diamond(d, 150, 66, 12, 12, (255, 246, 168, 255))
        add_sparkles(img, (255, 196, 86), 28, seed=104)

    elif kind == "milk_bucket":
        img = make_gradient_bg((26, 48, 72), (54, 96, 132), (24, 40, 58), glow_col=(214, 244, 255), glow_pos=(128, 126), glow_r=115, seed=105)
        add_radial_glow(img, 128, 124, 96, (210, 242, 255), 115)
        d = ImageDraw.Draw(img)
        # Cleansing swirl halo
        d.arc([52, 48, 204, 198], 160, 380, fill=(190, 238, 255, 175), width=6)
        # Handle behind bucket
        d.arc([78, 52, 178, 134], 180, 360, fill=(186, 198, 212, 255), width=6)
        # Forged iron bucket body
        body = [(74, 102), (182, 102), (168, 202), (88, 202)]
        d.polygon(body, fill=(168, 178, 192, 255), outline=(28, 34, 44, 255))
        d.polygon([(78, 106), (112, 106), (106, 198), (92, 198)], fill=(214, 224, 236, 255))
        d.polygon([(150, 106), (178, 106), (164, 198), (144, 198)], fill=(116, 126, 142, 255))
        # Luminous creamy milk top oval + splash droplets
        d.ellipse([72, 86, 184, 120], fill=(248, 252, 255, 255), outline=(66, 76, 92, 255), width=3)
        d.ellipse([86, 94, 168, 112], fill=(230, 244, 252, 255))
        for dx, dy, r in [(104, 72, 7), (154, 68, 6), (132, 62, 5)]:
            d.ellipse([dx - r, dy - r, dx + r, dy + r], fill=(248, 252, 255, 235))
        add_sparkles(img, (236, 250, 255), 24, seed=105)

    elif kind == "chest":
        img = make_gradient_bg((42, 26, 18), (82, 52, 26), (30, 18, 12), glow_col=(255, 204, 86), glow_pos=(128, 114), glow_r=115, seed=106)
        draw_starburst(img, 128, 122, 10, 12, 112, (255, 214, 96), alpha=95)
        d = ImageDraw.Draw(img)
        # Glowing treasure beam emerging from slightly open lid
        d.polygon([(74, 118), (182, 118), (206, 46), (50, 46)], fill=(255, 226, 118, 95))
        # Chest base
        draw_pixel_rect(d, 64, 122, 128, 84, (148, 94, 44, 255), outline=(26, 16, 10, 255), bevel=True)
        for py in range(138, 198, 16):
            d.line([(66, py), (190, py)], fill=(96, 56, 24, 255), width=2)
        # Slightly open chest lid
        lid = [(64, 114), (192, 114), (182, 76), (74, 76)]
        d.polygon(lid, fill=(172, 112, 54, 255), outline=(26, 16, 10, 255))
        # Iron straps & gold clasp
        for sx in (82, 162):
            d.rectangle([sx, 78, sx + 12, 204], fill=(82, 86, 94, 255), outline=(20, 22, 26, 255), width=2)
        draw_pixel_rect(d, 116, 110, 24, 32, (242, 194, 68, 255), outline=(36, 24, 10, 255), bevel=True)
        d.rectangle([124, 122, 132, 134], fill=(38, 28, 16, 255))
        add_sparkles(img, (255, 232, 126), 28, seed=106)

    elif kind == "rod":
        img = make_gradient_bg((18, 42, 66), (32, 86, 116), (14, 46, 72), glow_col=(92, 232, 238), glow_pos=(148, 152), glow_r=106, seed=107)
        d = ImageDraw.Draw(img)
        # Shimmering water surface ripples
        d.rectangle([18, 166, W - 18, 248], fill=(22, 92, 126, 255))
        for ry, rx in [(184, 52), (192, 34), (200, 18)]:
            d.arc([152 - rx, ry - 12, 152 + rx, ry + 12], 0, 360, fill=(138, 236, 248, 180), width=2)
        # Curved wooden fishing rod
        rod_pts = [(54, 208), (82, 162), (114, 112), (148, 72), (176, 56)]
        d.line(rod_pts, fill=(132, 82, 42, 255), width=8)
        d.line(rod_pts, fill=(182, 124, 68, 255), width=3)
        # Taut silk line to red-white bobber
        d.line([(176, 56), (168, 116), (154, 174)], fill=(236, 246, 252, 235), width=2)
        d.ellipse([142, 168, 166, 192], fill=(232, 58, 52, 255), outline=(24, 20, 26, 255), width=2)
        d.pieslice([142, 168, 166, 192], 0, 180, fill=(248, 246, 242, 255))
        add_sparkles(img, (152, 244, 255), 22, seed=107)

    elif kind == "enchant":
        img = make_gradient_bg((24, 14, 48), (54, 26, 86), (18, 12, 32), glow_col=(188, 114, 255), glow_pos=(128, 116), glow_r=112, seed=108)
        add_radial_glow(img, 128, 108, 90, (198, 122, 255), 145)
        d = ImageDraw.Draw(img)
        # Obsidian base table with crimson velvet cloth & diamond corners
        draw_block_3d(d, 128, 152, 56, (158, 26, 46, 255), (36, 24, 54, 255), (24, 16, 38, 255))
        for dx, dy in [(-42, 0), (42, 0), (0, -24), (0, 24)]:
            draw_diamond(d, 128 + dx, 152 + dy, 7, 5, (92, 238, 232, 255), outline=(18, 22, 34, 255))
        # Levitating open golden-crimson spellbook
        d.polygon([(82, 102), (128, 116), (128, 86), (92, 74)], fill=(244, 232, 196, 255), outline=(44, 26, 20, 255))
        d.polygon([(174, 102), (128, 116), (128, 86), (164, 74)], fill=(228, 212, 174, 255), outline=(44, 26, 20, 255))
        d.line([(82, 104), (128, 118), (174, 104)], fill=(182, 38, 52, 255), width=5)
        # Floating geometric arcane sigils (non-text abstract dots/lines)
        for rx, ry in [(72, 62), (180, 64), (104, 48), (156, 50), (62, 104), (194, 102)]:
            draw_diamond(d, rx, ry, 5, 5, (146, 248, 255, 225))
        add_sparkles(img, (216, 154, 255), 30, seed=108)

    elif kind == "pearl":
        img = make_gradient_bg((12, 28, 38), (22, 66, 74), (14, 18, 36), glow_col=(56, 224, 192), glow_pos=(128, 134), glow_r=106, seed=109)
        add_radial_glow(img, 128, 134, 96, (66, 236, 202), 145)
        d = ImageDraw.Draw(img)
        # Orbiting violet teleportation rings
        d.arc([44, 88, 212, 182], 15, 345, fill=(198, 104, 255, 195), width=5)
        d.arc([58, 62, 198, 206], 40, 260, fill=(120, 244, 218, 165), width=4)
        # Luminous Ender Pearl sphere
        d.ellipse([72, 78, 184, 190], fill=(12, 56, 56, 255), outline=(8, 26, 28, 255), width=4)
        d.ellipse([80, 86, 176, 182], fill=(22, 114, 106, 255))
        d.ellipse([90, 96, 164, 170], fill=(48, 192, 168, 255))
        d.ellipse([104, 108, 146, 150], fill=(142, 248, 222, 255))
        d.ellipse([100, 100, 122, 122], fill=(236, 255, 250, 255))
        add_sparkles(img, (206, 132, 255), 28, seed=109)

    elif kind in ("healing", "harm", "hunger"):
        palettes = {
            "healing": ((56, 18, 42), (108, 34, 68), (36, 14, 30), (255, 98, 152), (255, 174, 208)),
            "harm": ((42, 12, 34), (78, 20, 56), (26, 10, 24), (186, 38, 92), (232, 108, 178)),
            "hunger": ((26, 38, 16), (56, 78, 28), (20, 28, 12), (134, 182, 54), (188, 226, 98)),
        }
        t_c, m_c, b_c, liq, hi = palettes[kind]
        img = make_gradient_bg(t_c, m_c, b_c, glow_col=hi, glow_pos=(128, 138), glow_r=108, seed=110 + len(kind))
        add_radial_glow(img, 128, 148, 86, liq, 135)
        d = ImageDraw.Draw(img)
        # Glass flask neck & cork
        d.rectangle([110, 58, 146, 96], fill=(184, 208, 226, 220), outline=(28, 36, 48, 255), width=3)
        draw_pixel_rect(d, 106, 48, 44, 16, (162, 114, 66, 255), outline=(34, 22, 14, 255), bevel=True)
        # Round glass bottle belly
        d.ellipse([70, 94, 186, 208], fill=(198, 222, 238, 195), outline=(32, 42, 56, 255), width=4)
        # Glowing potion liquid inside lower 65%
        d.chord([76, 100, 180, 202], 350, 190, fill=liq + (245,))
        d.ellipse([80, 134, 176, 152], fill=hi + (245,))
        # Glass specular reflection
        d.arc([82, 106, 174, 196], 195, 250, fill=(255, 255, 255, 220), width=6)
        # Floating bubbles / effect motes
        for bx, by, br in [(106, 168, 6), (144, 160, 8), (126, 182, 5), (96, 80, 5), (166, 76, 6)]:
            d.ellipse([bx - br, by - br, bx + br, by + br], fill=hi + (210,))
        add_sparkles(img, hi, 24, seed=115 + len(kind))

    elif kind == "web":
        img = make_gradient_bg((26, 22, 40), (46, 42, 68), (18, 16, 28), glow_col=(186, 202, 232), glow_pos=(128, 134), glow_r=102, seed=112)
        d = ImageDraw.Draw(img)
        # Dark dungeon wood corner beams
        d.rectangle([18, 22, 34, 246], fill=(56, 38, 26, 255))
        d.rectangle([222, 22, 238, 246], fill=(56, 38, 26, 255))
        d.rectangle([18, 22, 238, 38], fill=(56, 38, 26, 255))
        cx, cy = 128, 134
        # Radial silk spokes
        for k in range(12):
            ang = k * math.pi / 6.0
            d.line([(cx, cy), (cx + math.cos(ang) * 114, cy + math.sin(ang) * 114)], fill=(224, 234, 246, 215), width=2)
        # Concentric draped spiderweb rings
        for rad in [24, 46, 70, 96]:
            pts = []
            for k in range(13):
                ang = k * math.pi / 6.0
                pts.append((cx + math.cos(ang) * rad, cy + math.sin(ang) * rad))
            d.line(pts, fill=(240, 246, 255, 225), width=2)
        # Moonlit dew drops on silk
        for dx, dy in [(98, 108), (162, 114), (112, 174), (154, 158), (84, 142)]:
            d.ellipse([dx - 4, dy - 4, dx + 4, dy + 4], fill=(196, 238, 255, 245))
        add_sparkles(img, (214, 230, 255), 18, seed=112)

    elif kind == "storm":
        img = make_gradient_bg((16, 20, 42), (34, 40, 74), (16, 18, 34), glow_col=(132, 208, 255), glow_pos=(128, 134), glow_r=112, seed=113)
        add_radial_glow(img, 128, 136, 98, (255, 222, 92), 110)
        d = ImageDraw.Draw(img)
        # Brooding dark thunderclouds across top
        for cx, cy, rx, ry in [(72, 72, 46, 28), (128, 62, 56, 32), (184, 74, 44, 26)]:
            d.ellipse([cx - rx, cy - ry, cx + rx, cy + ry], fill=(42, 48, 72, 255), outline=(22, 26, 44, 255), width=2)
            d.ellipse([cx - rx + 8, cy - ry + 6, cx + rx - 8, cy + ry - 8], fill=(64, 72, 102, 255))
        # Dramatic forked lightning bolt plunging down
        bolt = [(134, 74), (104, 134), (132, 134), (96, 214), (158, 122), (128, 122), (154, 74)]
        d.polygon(bolt, fill=(255, 234, 108, 255), outline=(255, 255, 245, 255))
        d.line([(128, 128), (176, 170)], fill=(156, 236, 255, 235), width=4)
        add_sparkles(img, (255, 244, 152), 26, seed=113)

    elif kind == "crossbow":
        img = make_gradient_bg((34, 28, 22), (66, 54, 38), (24, 20, 18), glow_col=(244, 186, 86), glow_pos=(128, 132), glow_r=104, seed=114)
        add_radial_glow(img, 128, 128, 86, (255, 198, 92), 100)
        d = ImageDraw.Draw(img)
        # Heavy wooden stock & curved steel prod arms
        d.line([(68, 194), (186, 76)], fill=(146, 94, 48, 255), width=16)
        d.line([(68, 194), (186, 76)], fill=(192, 134, 72, 255), width=6)
        d.arc([78, 52, 202, 176], 215, 395, fill=(176, 190, 206, 255), width=10)
        d.arc([82, 56, 198, 172], 215, 395, fill=(236, 244, 252, 255), width=3)
        # Taut bowstring pulled back
        d.line([(92, 74), (104, 156), (176, 162)], fill=(236, 230, 212, 240), width=3)
        # Loaded iron bolt with glowing tip
        d.line([(106, 156), (194, 68)], fill=(214, 224, 236, 255), width=5)
        draw_diamond(d, 196, 66, 11, 11, (255, 224, 108, 255), outline=(42, 28, 14, 255))
        add_sparkles(img, (255, 218, 118), 22, seed=114)

    elif kind == "sword":
        img = make_gradient_bg((14, 44, 58), (24, 88, 108), (12, 30, 46), glow_col=(92, 248, 242), glow_pos=(132, 130), glow_r=115, seed=115)
        draw_starburst(img, 128, 132, 12, 16, 116, (96, 248, 242), alpha=75)
        d = ImageDraw.Draw(img)
        draw_sword_blade(d, 116, 150, 96, (132, 252, 246, 255), (42, 194, 198, 255), (34, 136, 144, 255), (124, 78, 42, 255))
        add_sparkles(img, (162, 255, 252), 30, seed=115)

    elif kind == "trident":
        img = make_gradient_bg((12, 38, 62), (20, 82, 108), (12, 32, 52), glow_col=(78, 244, 224), glow_pos=(128, 126), glow_r=112, seed=116)
        add_radial_glow(img, 128, 116, 94, (78, 244, 224), 125)
        d = ImageDraw.Draw(img)
        # Swirling ocean waves at bottom of art window
        d.arc([24, 164, 148, 250], 180, 355, fill=(46, 162, 196, 210), width=10)
        d.arc([108, 164, 232, 250], 185, 360, fill=(64, 196, 218, 210), width=10)
        # Prismarine Trident shaft & 3 prongs
        teal = (72, 214, 194, 255)
        teal_hi = (162, 252, 238, 255)
        dark = (14, 42, 48, 255)
        d.line([(84, 212), (168, 92)], fill=dark, width=13)
        d.line([(84, 212), (168, 92)], fill=teal, width=7)
        d.line([(84, 212), (168, 92)], fill=teal_hi, width=2)
        # Fork crosspiece
        d.line([(134, 82), (186, 118)], fill=dark, width=12)
        d.line([(134, 82), (186, 118)], fill=teal, width=7)
        # 3 Prongs
        for (x1, y1), (x2, y2) in [((138, 84), (162, 48)), ((160, 100), (192, 54)), ((182, 116), (206, 80))]:
            d.line([(x1, y1), (x2, y2)], fill=dark, width=10)
            d.line([(x1, y1), (x2, y2)], fill=teal_hi, width=5)
        # Crackling channeling lightning arcs
        d.line([(146, 56), (176, 68), (198, 60)], fill=(255, 248, 166, 235), width=3)
        add_sparkles(img, (152, 252, 242), 28, seed=116)

    elif kind == "plate":
        img = make_gradient_bg((16, 40, 56), (30, 74, 96), (16, 30, 44), glow_col=(104, 242, 240), glow_pos=(128, 134), glow_r=110, seed=117)
        add_radial_glow(img, 128, 134, 92, (98, 238, 238), 115)
        d = ImageDraw.Draw(img)
        # Sculpted Diamond Chestplate
        dia = (78, 224, 224, 255)
        dia_hi = (168, 252, 252, 255)
        dia_lo = (36, 154, 168, 255)
        dark = (14, 34, 46, 255)
        # Shoulders & torso silhouette
        body = [
            (58, 72), (104, 72), (112, 92), (144, 92), (152, 72), (198, 72),
            (204, 122), (176, 128), (172, 202), (84, 202), (80, 128), (52, 122)
        ]
        d.polygon(body, fill=dia, outline=dark)
        # Specular chest facets
        d.polygon([(84, 102), (126, 102), (126, 150), (88, 146)], fill=dia_hi)
        d.polygon([(130, 102), (172, 102), (168, 146), (130, 150)], fill=dia_lo)
        d.rectangle([86, 158, 170, 198], fill=dia_lo, outline=dark, width=2)
        # Gold knightly trim & diamond center crest
        d.rectangle([84, 148, 172, 160], fill=(236, 188, 76, 255), outline=dark, width=2)
        draw_diamond(d, 128, 126, 14, 16, (255, 232, 134, 255), outline=dark)
        add_sparkles(img, (176, 255, 255), 26, seed=117)

    elif kind == "totem":
        img = make_gradient_bg((54, 36, 12), (98, 72, 22), (26, 48, 30), glow_col=(255, 226, 92), glow_pos=(128, 132), glow_r=118, seed=118)
        draw_starburst(img, 128, 134, 16, 16, 120, (255, 228, 96), alpha=95)
        add_radial_glow(img, 128, 132, 86, (92, 246, 148), 110)
        d = ImageDraw.Draw(img)
        gold = (242, 194, 58, 255)
        gold_hi = (255, 236, 124, 255)
        gold_lo = (182, 126, 24, 255)
        dark = (42, 26, 8, 255)
        # Wings
        d.polygon([(52, 118), (94, 112), (94, 152), (62, 148)], fill=gold, outline=dark)
        d.polygon([(204, 118), (162, 112), (162, 152), (194, 148)], fill=gold, outline=dark)
        # Head & body of Totem of Undying
        draw_pixel_rect(d, 90, 58, 76, 62, gold, outline=dark, bevel=True)
        draw_pixel_rect(d, 96, 118, 64, 78, gold_lo, outline=dark, bevel=True)
        draw_pixel_rect(d, 108, 132, 40, 44, gold_hi, outline=dark)
        # Iconic glowing emerald eyes & brow
        d.rectangle([98, 78, 118, 94], fill=(42, 226, 112, 255), outline=dark, width=2)
        d.rectangle([138, 78, 158, 94], fill=(42, 226, 112, 255), outline=dark, width=2)
        d.rectangle([102, 82, 108, 88], fill=(214, 255, 224, 255))
        d.rectangle([142, 82, 148, 88], fill=(214, 255, 224, 255))
        d.rectangle([120, 90, 136, 112], fill=gold_lo, outline=dark, width=2)
        add_sparkles(img, (132, 255, 168), 32, seed=118)

    elif kind == "horse":
        img = make_gradient_bg((20, 44, 52), (42, 92, 74), (24, 58, 36), glow_col=(172, 242, 168), glow_pos=(128, 118), glow_r=112, seed=119)
        d = ImageDraw.Draw(img)
        draw_mountain_horizon(d, 212, (22, 54, 42, 255), seed=119, amp=24)
        # Speed wind streaks
        for wy in [86, 114, 150]:
            d.line([(26, wy), (92, wy)], fill=(212, 248, 226, 145), width=3)
        # Noble armored Minecraft warhorse profile
        coat = (146, 92, 50, 255)
        mane = (62, 38, 24, 255)
        gold = (242, 198, 76, 255)
        dark = (28, 18, 14, 255)
        # Body & legs
        draw_pixel_rect(d, 74, 122, 94, 48, coat, outline=dark, bevel=True)
        d.polygon([(82, 168), (96, 168), (82, 214), (68, 210)], fill=coat, outline=dark)
        d.polygon([(148, 168), (164, 168), (182, 210), (168, 214)], fill=coat, outline=dark)
        # Neck & head
        d.polygon([(138, 134), (162, 74), (184, 78), (168, 140)], fill=coat, outline=dark)
        d.polygon([(156, 66), (206, 82), (198, 106), (156, 96)], fill=coat, outline=dark)
        d.polygon([(146, 72), (162, 72), (150, 126), (136, 122)], fill=mane)
        # Golden barding & saddle
        draw_pixel_rect(d, 96, 120, 48, 34, gold, outline=dark, bevel=True)
        d.rectangle([106, 124, 134, 142], fill=(182, 42, 46, 255), outline=dark, width=2)
        d.rectangle([176, 80, 184, 88], fill=(24, 22, 26, 255))
        add_sparkles(img, (212, 252, 186), 20, seed=119)

    elif kind == "camel":
        img = make_gradient_bg((42, 30, 62), (146, 94, 52), (184, 134, 68), glow_col=(255, 214, 122), glow_pos=(128, 96), glow_r=115, seed=120)
        d = ImageDraw.Draw(img)
        # Desert moon & rolling dunes
        d.ellipse([162, 40, 202, 80], fill=(255, 240, 188, 235))
        d.polygon([(18, 248), (18, 198), (94, 182), (176, 204), (238, 186), (238, 248)], fill=(198, 148, 76, 255))
        sand = (212, 166, 94, 255)
        dark = (48, 32, 18, 255)
        # Caravan camel silhouette
        draw_pixel_rect(d, 74, 124, 96, 46, sand, outline=dark, bevel=True)
        d.ellipse([100, 102, 148, 138], fill=sand, outline=dark, width=2)
        # Carpet saddle
        draw_pixel_rect(d, 98, 114, 52, 36, (176, 46, 56, 255), outline=dark, bevel=True)
        d.rectangle([106, 122, 142, 142], fill=(242, 196, 78, 255), outline=dark, width=2)
        # Long curved neck & gentle head
        d.polygon([(156, 144), (174, 144), (190, 92), (172, 90)], fill=sand, outline=dark)
        draw_pixel_rect(d, 174, 78, 38, 24, sand, outline=dark, bevel=True)
        # Tall legs
        for lx in (82, 104, 142, 158):
            d.rectangle([lx, 170, lx + 11, 218], fill=scale_rgb(sand, 0.88), outline=dark, width=2)
        add_sparkles(img, (255, 236, 162), 20, seed=120)

    elif kind == "amethyst":
        img = make_gradient_bg((24, 14, 42), (58, 28, 92), (20, 12, 34), glow_col=(206, 124, 255), glow_pos=(128, 134), glow_r=112, seed=121)
        add_radial_glow(img, 128, 136, 98, (198, 112, 255), 145)
        d = ImageDraw.Draw(img)
        # Geode basalt/calcite base
        d.polygon([(44, 224), (72, 178), (186, 178), (212, 224)], fill=(68, 62, 82, 255), outline=(22, 18, 30, 255))
        # Multi-pointed glowing amethyst crystals
        crystals = [
            [(108, 186), (128, 52), (154, 186)],
            [(76, 190), (88, 92), (118, 190)],
            [(142, 190), (176, 86), (188, 190)],
            [(58, 196), (62, 126), (92, 196)],
        ]
        for idx, poly in enumerate(crystals):
            col = (196, 108, 252, 255) if idx == 0 else (154, 72, 224, 255)
            d.polygon(poly, fill=col, outline=(28, 14, 48, 255))
            d.line([poly[0], poly[1]], fill=(246, 214, 255, 240), width=3)
        add_sparkles(img, (238, 182, 255), 32, seed=121)

    else:  # dimension
        img = make_gradient_bg((42, 14, 26), (62, 24, 82), (18, 38, 44), glow_col=(186, 96, 255), glow_pos=(128, 134), glow_r=118, seed=122)
        add_radial_glow(img, 128, 134, 98, (192, 92, 255), 150)
        d = ImageDraw.Draw(img)
        # Obsidian portal archway
        d.rectangle([62, 54, 194, 214], fill=(28, 18, 42, 255), outline=(14, 10, 20, 255), width=4)
        # Swirling purple-gold-emerald tri-dimension rift inside portal
        d.rectangle([82, 74, 174, 194], fill=(108, 36, 184, 255))
        d.ellipse([90, 84, 166, 184], fill=(168, 72, 248, 255))
        d.ellipse([104, 100, 152, 168], fill=(232, 148, 255, 255))
        d.ellipse([116, 116, 140, 152], fill=(255, 244, 255, 255))
        add_sparkles(img, (226, 152, 255), 32, seed=122)

    add_vignette(img, 55)
    return img


# ==============================================================================
# 4. 8 TEXT-FREE CREATURE PORTRAITS (256x384 RGBA)
# ==============================================================================

def build_creature_art(trait):
    if trait == "creeper":
        img = make_gradient_bg((14, 34, 38), (24, 72, 52), (12, 30, 26), glow_col=(96, 224, 255), glow_pos=(128, 124), glow_r=115, seed=201)
        add_radial_glow(img, 128, 122, 96, (92, 224, 255), 130)
        d = ImageDraw.Draw(img)
        draw_trees_silhouette(d, 236, (14, 36, 28, 255), count=8, seed=201)
        # Charged Creeper electric aura halo
        d.ellipse([54, 46, 202, 196], outline=(126, 238, 255, 195), width=5)
        # Torso & mossy pixel head
        draw_pixel_rect(d, 86, 170, 84, 78, (54, 148, 56, 255), outline=(16, 36, 18, 255), bevel=True)
        draw_pixel_rect(d, 72, 62, 112, 112, (74, 186, 72, 255), outline=(18, 42, 20, 255), bevel=True)
        # Mossy pixel patches
        rng = random.Random(201)
        for _ in range(42):
            px = rng.randint(76, 172)
            py = rng.randint(66, 162)
            col = rng.choice([(52, 146, 54, 255), (106, 212, 94, 255), (38, 118, 44, 255)])
            d.rectangle([px, py, px + 10, py + 10], fill=col)
        # Iconic Creeper face
        face = (16, 24, 18, 255)
        d.rectangle([90, 86, 114, 110], fill=face)
        d.rectangle([142, 86, 166, 110], fill=face)
        d.rectangle([114, 110, 142, 134], fill=face)
        d.rectangle([102, 122, 154, 146], fill=face)
        d.rectangle([102, 146, 118, 162], fill=face)
        d.rectangle([138, 146, 154, 162], fill=face)
        # Electric lightning crackle
        d.line([(56, 98), (74, 116), (62, 136)], fill=(176, 246, 255, 245), width=3)
        d.line([(198, 92), (182, 112), (196, 134)], fill=(176, 246, 255, 245), width=3)
        add_sparkles(img, (148, 242, 255), 26, seed=201)

    elif trait == "skeleton":
        img = make_gradient_bg((16, 24, 48), (34, 54, 92), (18, 24, 40), glow_col=(182, 216, 255), glow_pos=(172, 74), glow_r=96, seed=202)
        d = ImageDraw.Draw(img)
        # Full moon backdrop
        d.ellipse([146, 38, 206, 98], fill=(234, 244, 255, 235))
        draw_mountain_horizon(d, 232, (20, 28, 46, 255), seed=202, amp=26)
        bone = (224, 226, 222, 255)
        bone_lo = (164, 168, 166, 255)
        dark = (22, 26, 34, 255)
        # Ribcage torso
        d.rectangle([98, 162, 158, 242], fill=dark)
        for ry in range(170, 232, 14):
            d.rectangle([92, ry, 164, ry + 8], fill=bone, outline=dark, width=2)
        d.rectangle([120, 162, 136, 242], fill=bone_lo)
        # Skull
        draw_pixel_rect(d, 78, 66, 100, 96, bone, outline=dark, bevel=True)
        d.rectangle([92, 96, 116, 114], fill=dark)
        d.rectangle([140, 96, 164, 114], fill=dark)
        d.rectangle([100, 102, 108, 108], fill=(138, 226, 255, 255))
        d.rectangle([148, 102, 156, 108], fill=(138, 226, 255, 255))
        d.polygon([(128, 114), (120, 128), (136, 128)], fill=bone_lo)
        d.rectangle([96, 136, 160, 148], fill=dark)
        for tx in range(104, 154, 12):
            d.line([(tx, 136), (tx, 148)], fill=bone, width=2)
        # Drawn wooden bow & arrow on right
        d.arc([152, 84, 224, 212], 275, 85, fill=(148, 96, 48, 255), width=8)
        d.line([(186, 86), (174, 148), (186, 210)], fill=(236, 242, 248, 225), width=2)
        d.line([(164, 148), (226, 148)], fill=(228, 236, 246, 255), width=4)
        add_sparkles(img, (206, 232, 255), 22, seed=202)

    elif trait == "enderman":
        img = make_gradient_bg((14, 8, 26), (36, 16, 62), (12, 8, 22), glow_col=(214, 96, 255), glow_pos=(128, 118), glow_r=112, seed=203)
        add_radial_glow(img, 128, 116, 88, (206, 86, 255), 140)
        d = ImageDraw.Draw(img)
        obs = (20, 18, 26, 255)
        obs_hi = (42, 34, 56, 255)
        # Tall slender obsidian torso & long arms
        draw_pixel_rect(d, 96, 146, 64, 102, obs, outline=obs_hi)
        d.rectangle([62, 148, 86, 246], fill=obs, outline=obs_hi, width=2)
        d.rectangle([170, 148, 194, 246], fill=obs, outline=obs_hi, width=2)
        # Iconic Enderman head
        draw_pixel_rect(d, 78, 52, 100, 94, obs, outline=obs_hi, bevel=True)
        # Piercing glowing magenta eyes
        d.rectangle([86, 94, 118, 108], fill=(246, 178, 255, 255))
        d.rectangle([138, 94, 170, 108], fill=(246, 178, 255, 255))
        d.rectangle([96, 96, 108, 106], fill=(198, 42, 238, 255))
        d.rectangle([148, 96, 160, 106], fill=(198, 42, 238, 255))
        # Grass block held in hands
        draw_pixel_rect(d, 92, 186, 72, 54, (132, 92, 56, 255), outline=(28, 20, 14, 255), bevel=True)
        d.rectangle([92, 186, 164, 204], fill=(88, 172, 66, 255), outline=(24, 52, 20, 255), width=2)
        add_sparkles(img, (226, 118, 255), 34, seed=203)

    elif trait == "golem":
        img = make_gradient_bg((42, 58, 72), (88, 114, 102), (48, 66, 46), glow_col=(255, 224, 146), glow_pos=(128, 114), glow_r=115, seed=204)
        d = ImageDraw.Draw(img)
        stone = (206, 202, 192, 255)
        stone_lo = (156, 152, 144, 255)
        vine = (72, 158, 64, 255)
        dark = (38, 36, 36, 255)
        # Massive iron shoulders & torso
        draw_pixel_rect(d, 46, 144, 164, 104, stone, outline=dark, bevel=True)
        d.rectangle([82, 152, 174, 214], fill=stone_lo, outline=dark, width=2)
        # Sculpted Iron Golem head & brow
        draw_pixel_rect(d, 82, 54, 92, 94, stone, outline=dark, bevel=True)
        d.rectangle([84, 78, 172, 92], fill=stone_lo)
        # Glowing red-amber eyes & big stone nose
        d.rectangle([94, 92, 114, 104], fill=(42, 24, 24, 255))
        d.rectangle([142, 92, 162, 104], fill=(42, 24, 24, 255))
        d.rectangle([98, 95, 110, 102], fill=(226, 74, 58, 255))
        d.rectangle([146, 95, 158, 102], fill=(226, 74, 58, 255))
        draw_pixel_rect(d, 118, 94, 20, 42, stone_lo, outline=dark, bevel=True)
        # Creeping emerald vines on shoulder & head
        for vx, vy, vw, vh in [(84, 58, 20, 26), (52, 150, 28, 38), (156, 164, 24, 34)]:
            d.rectangle([vx, vy, vx + vw, vy + vh], fill=vine, outline=(26, 68, 24, 255), width=2)
        # Vibrant red poppy held gently in right foreground
        d.line([(178, 236), (186, 184)], fill=(58, 154, 52, 255), width=5)
        d.ellipse([172, 164, 202, 192], fill=(236, 46, 46, 255), outline=(62, 14, 14, 255), width=2)
        d.ellipse([182, 174, 192, 184], fill=(38, 24, 24, 255))
        add_sparkles(img, (255, 236, 164), 20, seed=204)

    elif trait == "villager":
        img = make_gradient_bg((42, 30, 22), (86, 62, 36), (34, 44, 32), glow_col=(92, 238, 146), glow_pos=(128, 144), glow_r=112, seed=205)
        d = ImageDraw.Draw(img)
        # Warm bookshelf & lantern backdrop
        for sx in (32, 196):
            d.rectangle([sx, 48, sx + 28, 212], fill=(78, 52, 30, 255), outline=(32, 20, 12, 255), width=2)
        skin = (206, 152, 118, 255)
        robe = (42, 134, 72, 255)
        gold = (238, 192, 72, 255)
        dark = (34, 22, 16, 255)
        # Emerald robe & gold trader sash
        draw_pixel_rect(d, 64, 152, 128, 96, robe, outline=dark, bevel=True)
        d.polygon([(98, 152), (158, 152), (144, 224), (112, 224)], fill=(122, 76, 42, 255), outline=dark)
        d.rectangle([94, 152, 162, 166], fill=gold, outline=dark, width=2)
        # Iconic Villager tall head & nose
        draw_pixel_rect(d, 86, 52, 84, 102, skin, outline=dark, bevel=True)
        # Unibrow & bright emerald eyes
        d.rectangle([94, 88, 162, 98], fill=(82, 52, 34, 255))
        d.rectangle([98, 98, 116, 110], fill=(246, 250, 246, 255))
        d.rectangle([140, 98, 158, 110], fill=(246, 250, 246, 255))
        d.rectangle([106, 98, 116, 110], fill=(42, 172, 78, 255))
        d.rectangle([140, 98, 150, 110], fill=(42, 172, 78, 255))
        draw_pixel_rect(d, 118, 106, 20, 38, scale_rgb(skin, 0.9), outline=dark, bevel=True)
        # Glowing emerald crystal held in front
        draw_diamond(d, 128, 198, 20, 24, (58, 232, 126, 255), outline=(14, 58, 30, 255))
        draw_diamond(d, 124, 190, 8, 10, (198, 255, 218, 245))
        add_sparkles(img, (132, 255, 172), 26, seed=205)

    elif trait == "witch":
        img = make_gradient_bg((28, 16, 48), (58, 28, 86), (22, 42, 32), glow_col=(226, 96, 255), glow_pos=(156, 182), glow_r=102, seed=206)
        add_radial_glow(img, 164, 184, 68, (242, 86, 224), 155)
        d = ImageDraw.Draw(img)
        skin = (196, 152, 128, 255)
        cloak = (74, 34, 106, 255)
        hat = (34, 24, 42, 255)
        dark = (18, 12, 24, 255)
        # Violet cloak
        draw_pixel_rect(d, 66, 160, 124, 88, cloak, outline=dark, bevel=True)
        # Head
        draw_pixel_rect(d, 88, 92, 80, 74, skin, outline=dark, bevel=True)
        d.rectangle([96, 114, 160, 122], fill=(64, 40, 32, 255))
        d.rectangle([100, 122, 116, 132], fill=(166, 56, 216, 255))
        d.rectangle([140, 122, 156, 132], fill=(166, 56, 216, 255))
        draw_pixel_rect(d, 120, 124, 16, 30, scale_rgb(skin, 0.9), outline=dark)
        # Tall pointed Witch Hat with emerald buckle
        d.polygon([(52, 96), (204, 96), (178, 80), (78, 80)], fill=hat, outline=dark)
        d.polygon([(82, 84), (174, 84), (146, 32), (118, 42)], fill=hat, outline=dark)
        d.rectangle([88, 72, 168, 84], fill=(42, 146, 74, 255), outline=dark, width=2)
        d.rectangle([118, 70, 138, 86], fill=(232, 192, 74, 255), outline=dark, width=2)
        # Bubbling magenta potion vial in right foreground
        d.ellipse([142, 170, 188, 216], fill=(236, 72, 212, 245), outline=(32, 18, 44, 255), width=3)
        d.rectangle([158, 154, 172, 174], fill=(204, 224, 242, 235), outline=dark, width=2)
        d.ellipse([152, 180, 164, 192], fill=(255, 218, 252, 235))
        add_sparkles(img, (238, 136, 255), 28, seed=206)

    elif trait == "zombie":
        img = make_gradient_bg((16, 28, 34), (32, 58, 62), (16, 32, 26), glow_col=(118, 224, 134), glow_pos=(128, 120), glow_r=108, seed=207)
        d = ImageDraw.Draw(img)
        # Moonlit graveyard mist & gravestones
        d.ellipse([40, 38, 84, 82], fill=(214, 236, 228, 210))
        d.rectangle([188, 172, 220, 238], fill=(74, 84, 92, 255), outline=(26, 30, 36, 255), width=2)
        z_skin = (92, 146, 76, 255)
        z_dark = (58, 102, 50, 255)
        tunic = (48, 144, 146, 255)
        dark = (18, 28, 22, 255)
        # Teal tunic torso & outstretched arms
        draw_pixel_rect(d, 78, 158, 100, 90, tunic, outline=dark, bevel=True)
        draw_pixel_rect(d, 44, 162, 42, 34, z_skin, outline=dark, bevel=True)
        draw_pixel_rect(d, 170, 162, 42, 34, z_skin, outline=dark, bevel=True)
        # Classic Zombie head
        draw_pixel_rect(d, 78, 60, 100, 98, z_skin, outline=dark, bevel=True)
        d.rectangle([78, 60, 178, 82], fill=z_dark)
        # Hollow dark eyes with faint eerie green glow
        d.rectangle([92, 102, 118, 116], fill=(18, 26, 20, 255))
        d.rectangle([138, 102, 164, 116], fill=(18, 26, 20, 255))
        d.rectangle([102, 106, 110, 112], fill=(166, 252, 132, 255))
        d.rectangle([146, 106, 154, 112], fill=(166, 252, 132, 255))
        d.rectangle([108, 132, 148, 144], fill=(42, 68, 38, 255))
        add_sparkles(img, (148, 244, 136), 22, seed=207)

    else:  # warden
        img = make_gradient_bg((6, 18, 28), (12, 46, 62), (8, 16, 26), glow_col=(48, 242, 232), glow_pos=(128, 154), glow_r=118, seed=208)
        add_radial_glow(img, 128, 178, 78, (54, 248, 238), 180)
        d = ImageDraw.Draw(img)
        sculk = (14, 46, 60, 255)
        bone = (214, 202, 168, 255)
        cyan = (52, 244, 234, 255)
        dark = (6, 14, 22, 255)
        # Looming Warden body & glowing soul ribcage
        draw_pixel_rect(d, 52, 142, 152, 106, sculk, outline=dark, bevel=True)
        d.ellipse([96, 156, 160, 222], fill=(22, 164, 174, 255), outline=cyan, width=3)
        d.ellipse([108, 168, 148, 210], fill=(142, 255, 248, 255))
        for ry in [164, 184, 204]:
            d.rectangle([76, ry, 108, ry + 10], fill=bone, outline=dark, width=2)
            d.rectangle([148, ry, 180, ry + 10], fill=bone, outline=dark, width=2)
        # Warden armored head & open sculk maw
        draw_pixel_rect(d, 76, 62, 104, 84, sculk, outline=dark, bevel=True)
        d.rectangle([90, 96, 166, 134], fill=(12, 24, 34, 255), outline=bone, width=3)
        for tx in range(98, 160, 14):
            d.rectangle([tx, 96, tx + 8, 106], fill=bone)
            d.rectangle([tx, 124, tx + 8, 134], fill=bone)
        # Vibrating cyan sculk tendrils (antlers/ears)
        for side in (-1, 1):
            bx = 128 + side * 52
            pts = [(bx, 86), (bx + side * 34, 48), (bx + side * 24, 42), (bx + side * 14, 68), (bx + side * 36, 76), (bx + side * 28, 92)]
            d.polygon(pts, fill=cyan, outline=dark)
        # Concentric sonic wave rings radiating softly
        d.arc([78, 138, 178, 238], 0, 360, fill=(102, 252, 244, 125), width=3)
        add_sparkles(img, (86, 252, 244), 32, seed=208)

    add_vignette(img, 55)
    return img


def main():
    subdirs = ["frames", "cards", "creatures", "ores"]
    for sub in subdirs:
        os.makedirs(os.path.join(OUT_DIR, sub), exist_ok=True)

    # 1. Frames & Card Back
    frames = {
        "card_back": build_card_back(),
        "frame_basic": build_layered_frame((62, 54, 48), (88, 78, 66), (222, 176, 84), (36, 28, 24), (242, 198, 96), "basic"),
        "frame_item": build_layered_frame((30, 42, 68), (48, 68, 104), (192, 206, 224), (20, 28, 44), (96, 174, 255), "item"),
        "frame_gear": build_layered_frame((42, 52, 58), (68, 86, 94), (232, 192, 86), (22, 34, 38), (92, 238, 232), "gear"),
        "frame_status": build_layered_frame((38, 22, 58), (62, 36, 92), (176, 114, 242), (24, 14, 38), (206, 128, 255), "status"),
        "frame_creature_red": build_layered_frame((76, 22, 28), (112, 34, 40), (238, 194, 88), (36, 16, 20), (244, 92, 92), "creature_red"),
        "frame_creature_blue": build_layered_frame((22, 46, 86), (34, 72, 126), (238, 194, 88), (16, 26, 44), (92, 172, 255), "creature_blue"),
        "frame_creature_neutral": build_layered_frame((48, 40, 28), (78, 64, 42), (238, 194, 88), (24, 28, 36), (112, 236, 186), "creature_neutral"),
    }
    for name, img in frames.items():
        img.save(os.path.join(OUT_DIR, "frames", name + ".png"), "PNG")

    # 2. 21 Gameplay Cards + amethyst + dimension
    cards = [
        "attack", "block", "golden_apple", "tnt", "milk_bucket",
        "chest", "rod", "enchant", "pearl", "healing",
        "harm", "web", "hunger", "storm", "crossbow",
        "sword", "trident", "plate", "totem", "horse",
        "camel", "amethyst", "dimension",
    ]
    for c in cards:
        build_card_art(c).save(os.path.join(OUT_DIR, "cards", c + ".png"), "PNG")

    # 3. 8 Starter Creatures
    creatures = ["creeper", "skeleton", "enderman", "golem", "villager", "witch", "zombie", "warden"]
    for t in creatures:
        build_creature_art(t).save(os.path.join(OUT_DIR, "creatures", t + ".png"), "PNG")

    # 4. 4 Ore Gem Badges
    ores = [
        ("emerald", (46, 212, 114), (156, 252, 192), (18, 126, 62)),
        ("redstone", (232, 62, 58), (255, 162, 148), (138, 22, 24)),
        ("lapis", (54, 124, 238), (146, 198, 255), (24, 58, 152)),
        ("amethyst", (184, 96, 246), (238, 188, 255), (102, 38, 158)),
    ]
    for name, c, hi, lo in ores:
        build_ore_gem(name, c, hi, lo).save(os.path.join(OUT_DIR, "ores", name + ".png"), "PNG")

    total = len(frames) + len(cards) + len(creatures) + len(ores)
    print(f"Generated {total} Spirit Folios Phase 3B PNG textures under {OUT_DIR}")


if __name__ == "__main__":
    main()

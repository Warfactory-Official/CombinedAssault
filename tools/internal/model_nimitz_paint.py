"""Paint the Nimitz sheets and write the pack model (geometry: model_nimitz.py, model_nimitz_interior.py).

    python tools/internal/model_nimitz_paint.py             writes the model and textures into the built-in pack
    python tools/internal/model_nimitz_paint.py --out DIR   writes them under DIR/models, DIR/textures instead
"""
import json
import math
import os
import random
import sys

import numpy as np
from PIL import Image, ImageDraw, ImageFont

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
sys.path.insert(0, os.path.dirname(HERE))
import glb  # noqa: E402
import model_nimitz as N  # noqa: E402

ROOT = os.path.dirname(os.path.dirname(HERE))
PACK = os.path.join(ROOT, "src/main/resources/combinedassault_packs/combinedassault/assets/combinedassault")
MODEL = "models/ships/nimitz/nimitz.glb"
TEXDIR = "textures/ships/nimitz"
FONT = "C:/Windows/Fonts/arialbd.ttf"

HULL = (130, 138, 145)       # haze grey
RED = (98, 30, 24)
INK = (24, 25, 26)
WHITE = (220, 222, 218)
YELLOW = (216, 172, 40)
ORANGE = (190, 96, 36)


def font(size):
    try:
        return ImageFont.truetype(FONT, size)
    except OSError:
        return ImageFont.load_default(size)


def noise(img, amount, cell=1, seed=1):
    rng = np.random.default_rng(seed)
    a = np.asarray(img.convert("RGB")).astype(np.int16)
    h, w = a.shape[:2]
    n = rng.integers(-amount, amount + 1, ((h + cell - 1) // cell, (w + cell - 1) // cell))
    n = np.repeat(np.repeat(n, cell, 0), cell, 1)[:h, :w]
    return Image.fromarray(np.clip(a + n[..., None], 0, 255).astype(np.uint8))


def shade(c, k):
    return tuple(max(0, min(255, int(v * k))) for v in c)


def flat(size, colour, grain=3, seed=1, cell=2):
    return noise(Image.new("RGB", (size, size), colour), grain, cell, seed)


# ------------------------------------------------------------------ tiles

def t_hull():
    """16 m of side plating: strakes 2 m deep, butts staggered, a little weeping below some seams."""
    img = flat(256, HULL, 2, 3, 4)
    d = ImageDraw.Draw(img)
    rng = random.Random(7)
    for row in range(8):
        y = row * 32
        for x in range(-96 + rng.randrange(96), 256, 96):
            d.rectangle((x + 1, y + 1, x + 95, y + 31), fill=shade(HULL, rng.uniform(0.975, 1.025)))
        d.line((0, y, 256, y), fill=shade(HULL, 0.9))
        for x in range((row * 48) % 96, 256, 96):
            d.line((x, y, x, y + 32), fill=shade(HULL, 0.92))
    for _ in range(14):
        x, y = rng.randrange(256), rng.randrange(0, 256, 32)
        d.line((x, y + 1, x, y + rng.randrange(6, 26)), fill=shade(HULL, 0.9))
    return noise(img, 2, 2, 11)


def t_red():
    img = flat(256, RED, 4, 5, 4)
    d = ImageDraw.Draw(img)
    for y in range(0, 256, 40):
        d.line((0, y, 256, y), fill=shade(RED, 0.88))
    for x in range(0, 256, 85):
        d.line((x, 0, x, 256), fill=shade(RED, 0.92))
    return img


def t_nonskid():
    return noise(flat(128, (60, 63, 64), 5, 9, 2), 7, 1, 10)


def t_metal():
    img = flat(64, (102, 108, 113), 3, 12, 2)
    d = ImageDraw.Draw(img)
    d.line((0, 0, 64, 0), fill=(116, 122, 127))
    return img


def t_wall():
    """8 m of painted bulkhead: stiffeners every 2 m, seams, rivets."""
    base = (178, 181, 171)
    img = flat(256, base, 2, 13, 2)
    d = ImageDraw.Draw(img)
    for x in range(0, 256, 64):
        d.rectangle((x, 0, x + 3, 256), fill=shade(base, 0.9))
        d.line((x + 4, 0, x + 4, 256), fill=shade(base, 1.06))
        for y in range(8, 256, 20):
            d.point((x + 9, y), fill=shade(base, 0.76))
    for y in (0, 128):
        d.line((0, y, 256, y), fill=shade(base, 0.86))
    rng = random.Random(3)
    for _ in range(9):
        x, y = rng.randrange(0, 240), rng.randrange(0, 240)
        d.rectangle((x, y, x + rng.randrange(8, 20), y + rng.randrange(5, 12)), outline=shade(base, 0.82))
    return img


def t_floor():
    """8 m of hangar deck: non-skid with tie-down sockets on a 2 m grid."""
    base = (88, 91, 92)
    img = noise(flat(256, base, 4, 17, 4), 4, 1, 18)
    d = ImageDraw.Draw(img)
    for x in range(32, 256, 64):
        for y in range(32, 256, 64):
            d.ellipse((x - 5, y - 5, x + 5, y + 5), fill=shade(base, 0.62), outline=shade(base, 1.2))
            d.line((x - 4, y, x + 4, y), fill=shade(base, 1.1))
            d.line((x, y - 4, x, y + 4), fill=shade(base, 1.1))
    rng = random.Random(5)
    for _ in range(26):
        x, y = rng.randrange(256), rng.randrange(256)
        d.line((x, y, x + rng.randrange(-24, 24), y + rng.randrange(-5, 5)), fill=shade(base, 0.88))
    return img


def t_tile():
    base = (96, 108, 112)
    img = flat(128, base, 3, 19, 2)
    d = ImageDraw.Draw(img)
    for k in range(0, 128, 16):
        d.line((k, 0, k, 128), fill=shade(base, 0.86))
        d.line((0, k, 128, k), fill=shade(base, 0.86))
    for x in range(0, 128, 32):
        for y in range(0, 128, 32):
            d.rectangle((x + 1, y + 1, x + 15, y + 15), fill=shade(base, 1.07))
    return noise(img, 3, 1, 20)


def t_overhead():
    base = (92, 95, 93)
    img = flat(256, base, 3, 21, 4)
    d = ImageDraw.Draw(img)
    for x in range(0, 256, 32):
        d.rectangle((x, 0, x + 4, 256), fill=shade(base, 0.72))
        d.line((x + 5, 0, x + 5, 256), fill=shade(base, 1.14))
    for y, w, k in ((30, 14, 1.18), (104, 8, 0.8), (170, 5, 1.35), (182, 4, 0.7), (222, 10, 1.1)):
        d.rectangle((0, y, 256, y + w), fill=shade(base, k))
        for x in range(14, 256, 48):
            d.rectangle((x, y - 1, x + 3, y + w + 1), fill=shade(base, 0.6))
    return img


def t_engdeck():
    """4 m of machinery flat: red deck paint over raised tread bars."""
    base = (104, 58, 46)
    img = flat(128, base, 3, 61, 2)
    d = ImageDraw.Draw(img)
    for row, y in enumerate(range(4, 128, 8)):
        for x in range(4 + (row % 2) * 8, 128, 16):
            if (row + x // 16) % 2:
                d.line((x - 3, y - 2, x + 3, y + 2), fill=shade(base, 1.28))
            else:
                d.line((x - 3, y + 2, x + 3, y - 2), fill=shade(base, 1.28))
    d.line((0, 0, 128, 0), fill=shade(base, 0.75))
    d.line((0, 0, 0, 128), fill=shade(base, 0.75))
    return noise(img, 3, 1, 62)


def t_hazard():
    """0.8 m of warning stripes, repeating either way."""
    img = Image.new("RGB", (64, 64), YELLOW)
    px = img.load()
    for x in range(64):
        for y in range(64):
            if (x + y) % 32 >= 16:
                px[x, y] = (26, 26, 24)
    return noise(img, 3, 1, 64)


def t_cdc():
    """2 m of the darkened operations room: charcoal panelling in 1 m squares."""
    base = (44, 50, 59)
    img = flat(128, base, 3, 66, 2)
    d = ImageDraw.Draw(img)
    for k in (0, 64):
        d.line((k, 0, k, 128), fill=shade(base, 0.72))
        d.line((k + 1, 0, k + 1, 128), fill=shade(base, 1.2))
        d.line((0, k, 128, k), fill=shade(base, 0.72))
    return noise(img, 2, 1, 67)


def t_grate():
    """2 m of bar grating (drawn solid: the model has no cut-outs)."""
    img = Image.new("RGB", (64, 64), (40, 43, 45))
    d = ImageDraw.Draw(img)
    for x in range(0, 64, 4):
        d.line((x, 0, x, 63), fill=(112, 118, 120))
    for y in range(0, 64, 16):
        d.rectangle((0, y, 63, y + 1), fill=(130, 136, 136))
    return noise(img, 3, 1, 63)


# ------------------------------------------------------------------ flight deck

def t_flightdeck():
    W, H, S = 1024, 4096, 2
    (x0, z0), (w, h) = N.DECK_UV

    def P(x, z):
        return ((1 - (x - x0) / w) * W * S, (1 - (z - z0) / h) * H * S)

    px = W * S / w     # pixels per metre
    base = (52, 56, 58)
    img = noise(Image.new("RGB", (W, H), base), 5, 3, 23)
    img = noise(img, 5, 1, 24).resize((W * S, H * S), Image.NEAREST)
    d = ImageDraw.Draw(img)
    rng = random.Random(29)

    def line(a, b, width, colour):
        a, b = np.array(a, float), np.array(b, float)
        if np.linalg.norm(b - a) < 1e-6:
            return
        t = (b - a) / np.linalg.norm(b - a)
        n = np.array((-t[1], t[0])) * width / 2
        d.polygon([P(*(a + n)), P(*(b + n)), P(*(b - n)), P(*(a - n))], fill=colour)

    def dashes(a, b, width, on, off, colour, other=None):
        a, b = np.array(a, float), np.array(b, float)
        length = np.linalg.norm(b - a)
        if length < 1e-6:
            return
        t = (b - a) / length
        s, k = 0.0, 0
        while s < length:
            e = min(s + (on if k % 2 == 0 else off), length)
            c = colour if k % 2 == 0 else other
            if c:
                line(a + t * s, a + t * e, width, c)
            s, k = e, k + 1

    (xa, za), (xb, zb) = N.LANDING
    a, b = np.array((xa, za)), np.array((xb, zb))
    t = (b - a) / np.linalg.norm(b - a)
    n = np.array((t[1], -t[0]))                     # toward port
    half = N.LANDING_HALF
    # rubber laid down where hooks and wheels arrive
    for _ in range(900):
        s = rng.triangular(10, 150, 48)
        off = rng.gauss(0, 3.0)
        p = a + t * s + n * off
        q = p + t * rng.uniform(4, 16)
        line(p, q, rng.uniform(0.12, 0.35), shade(base, rng.uniform(0.55, 0.8)))
    for (cx0, cz0), (cx1, cz1) in N.CATAPULTS:
        for _ in range(70):
            c0, c1 = np.array((cx0, cz0)), np.array((cx1, cz1))
            p = c0 + (c1 - c0) * rng.uniform(0, 0.8) + np.array((rng.gauss(0, 1.8), 0))
            line(p, p + (c1 - c0) / np.linalg.norm(c1 - c0) * rng.uniform(2, 9), 0.18, shade(base, rng.uniform(0.62, 0.85)))
    for _ in range(260):   # oil and patches
        x, z = rng.uniform(-36, 36), rng.uniform(-160, 160)
        r = rng.uniform(0.3, 1.4)
        d.ellipse((*P(x + r, z + r * 0.7), *P(x - r, z - r * 0.7)), fill=shade(base, rng.uniform(0.85, 1.1)))

    # landing area: edge ladders, the ramp, the centre line
    for s in (1, -1):
        e0, e1 = a + n * s * half, b + n * s * half
        line(e0, e1, 0.95, WHITE)
        dashes(e0 + t * 2, e1, 0.45, 1.3, 7.0, shade(base, 0.8), None)
        line(a + n * s * (half - 1.3), b + n * s * (half - 1.3), 0.22, WHITE)
    line(a - n * half, a + n * half, 2.6, WHITE)
    dashes(a - n * half, a + n * half, 2.0, 1.2, 1.2, (170, 40, 30), None)
    dashes(a + t * 3, b, 0.95, 7.5, 7.5, WHITE, YELLOW)
    # foul line along the starboard side of the landing area, red and white
    f0, f1 = a - n * (half + 3.4) + t * 24, b - n * (half + 3.4)
    dashes(f0, f1, 0.5, 2.0, 0.0001, WHITE, None)
    dashes(f0 + t * 1.0, f1, 0.5, 1.0, 1.0, (180, 44, 32), None)
    # scuffed wire seats
    for z in N.WIRES:
        f = (z - za) / (zb - za)
        c = np.array((xa + (xb - xa) * f, z))
        line(c - n * (half + 2.6), c + n * (half + 2.6), 0.35, shade(base, 0.55))
    # catapults
    for i, ((cx0, cz0), (cx1, cz1)) in enumerate(N.CATAPULTS, 1):
        c0, c1 = np.array((cx0, cz0)), np.array((cx1, cz1))
        u = (c1 - c0) / np.linalg.norm(c1 - c0)
        m = np.array((u[1], -u[0]))
        line(c0 - u * 3, c1, 1.7, (86, 90, 92))
        line(c0 - u * 3, c1, 0.42, (14, 15, 16))
        for s in (1, -1):
            line(c0 + m * s * 0.7, c1 + m * s * 0.7, 0.14, (150, 153, 150))
            dashes(c0 + m * s * 3.1, c1 + m * s * 3.1, 0.2, 2.4, 3.2, (172, 174, 168), None)
        line(c1 - u * 1.0, c1, 1.7, (40, 42, 44))
        q = c0 + u * 9 + m * 4.6
        d.text(P(*q), str(i), font=font(int(3.6 * px)), fill=(190, 192, 186), anchor="mm")
    # blast deflector surrounds
    for jx, jz, jw in N.JBDS:
        corners = [(jx - jw / 2 - 0.5, jz - 2.8), (jx + jw / 2 + 0.5, jz - 2.8), (jx + jw / 2 + 0.5, jz + 2.8),
                   (jx - jw / 2 - 0.5, jz + 2.8)]
        for p, q in zip(corners, corners[1:] + corners[:1]):
            dashes(p, q, 0.45, 0.7, 0.7, YELLOW, (22, 22, 22))
    # elevators
    for name in N.ELEVATORS:
        rows = N.clip_elevator(name)
        s = math.copysign(1, rows[0][1])
        outline = [(r[1], r[0]) for r in (rows[0], rows[-1])] + [(r[2] - s * 0.5, r[0]) for r in rows[::-1]]
        for p, q in zip(outline, outline[1:] + outline[:1]):
            line(p, q, 0.75, ORANGE)
            dashes(p, q, 0.4, 0.8, 0.8, (225, 220, 205), None)
    # the bow centre line, safe lines and parking boxes
    dashes((0.8, 22.0), (0.8, 133.0), 0.45, 3.4, 3.0, WHITE, None)
    for x, z, w_, l_ in ((-9.5, 14.0, 6.0, 13.0), (12.0, 92.0, 5.0, 9.0)):
        pts = [(x - w_ / 2, z), (x + w_ / 2, z), (x + w_ / 2, z + l_), (x - w_ / 2, z + l_)]
        for p, q in zip(pts, pts[1:] + pts[:1]):
            line(p, q, 0.25, YELLOW)
    for x, z in ((-27.0, -14.0), (-27.0, 4.0), (-26.0, -138.0), (-6.0, 96.0), (-23.0, 58.0), (24.0, 12.0)):
        r = 3.2
        d.ellipse((*P(x + r, z + r), *P(x - r, z - r)), outline=(168, 170, 164), width=int(0.22 * px))
    # deck edge
    for table, s in ((N.PORT, 1), (N.STBD, -1)):
        for (z_a, x_a), (z_b, x_b) in zip(table, table[1:]):
            line((x_a - s * 0.55, z_a), (x_b - s * 0.55, z_b), 0.35, (176, 178, 172))
    # the hull number, read from aft
    number = Image.new("L", (520, 420), 0)
    nd = ImageDraw.Draw(number)
    nd.text((260, 210), "68", font=font(380), fill=255, anchor="mm", stroke_width=0)
    box = number.getbbox()
    number = number.crop(box)
    wm, hm = 12.0, 15.0
    number = number.resize((int(wm * px), int(hm * H * S / h)), Image.NEAREST)
    grow = np.array(number)
    shifted = grow.copy()
    for dx in (-7, 0, 7):
        for dy in (-7, 0, 7):
            shifted = np.maximum(shifted, np.roll(np.roll(grow, dx, 1), dy, 0))
    edge_ = Image.fromarray(shifted)
    top_left = P(1.4 + wm / 2, 140.0 + hm / 2)
    at = (int(top_left[0]), int(top_left[1]))
    img.paste((20, 20, 22), at, edge_)
    img.paste((214, 216, 212), at, number)
    return img.resize((W, H), Image.LANCZOS)


# ------------------------------------------------------------------ sheets

class Sheet:
    def __init__(self, regions, back):
        self.img = Image.new("RGB", (1024, 1024), back)
        self.regions = regions

    def draw(self, name, fn):
        x, y, w, h = self.regions[name]
        tile = Image.new("RGB", (w, h), (255, 0, 255))
        fn(tile, ImageDraw.Draw(tile), w, h)
        self.img.paste(tile, (x, y))

    def fill(self, name, colour, grain=4):
        def fn(t, d, w, h):
            t.paste(noise(Image.new("RGB", (w, h), colour), grain, 2, len(name) * 7 + w))
        self.draw(name, fn)


def number_art(colour, back):
    def fn(t, d, w, h):
        d.rectangle((0, 0, w, h), fill=back)
        d.text((w / 2 + 3, h / 2 + 3), "68", font=font(int(h * 0.92)), fill=(26, 28, 30), anchor="mm")
        d.text((w / 2 - 1, h / 2 - 1), "68", font=font(int(h * 0.92)), fill=colour, anchor="mm")
    return fn


def text_sign(text, back, ink, size=None):
    def fn(t, d, w, h):
        d.rectangle((0, 0, w, h), fill=back)
        d.rectangle((2, 2, w - 3, h - 3), outline=ink, width=2)
        s = size or int(h * 0.56)
        f = font(s)
        while d.textlength(text, font=f) > w - 14 and s > 8:
            s -= 1
            f = font(s)
        d.text((w / 2, h / 2 + 1), text, font=f, fill=ink, anchor="mm")
    return fn


def stripes(t, d, w, h):
    d.rectangle((0, 0, w, h), fill=YELLOW)
    for x in range(-h, w + h, 32):
        d.polygon([(x, h), (x + 16, h), (x + 16 + h, 0), (x + h, 0)], fill=(26, 26, 24))


def louvres(t, d, w, h):
    d.rectangle((0, 0, w, h), fill=shade(HULL, 0.9))
    d.rectangle((6, 6, w - 7, h - 7), fill=(46, 50, 53), outline=shade(HULL, 1.2), width=3)
    for y in range(16, h - 12, 12):
        d.rectangle((10, y, w - 11, y + 4), fill=shade(HULL, 0.95))


def watertight_door(base):
    def fn(t, d, w, h):
        d.rectangle((0, 0, w, h), fill=shade(base, 0.78))
        d.rounded_rectangle((5, 5, w - 6, h - 6), radius=14, fill=base, outline=shade(base, 0.55), width=3)
        d.rounded_rectangle((12, 12, w - 13, h - 13), radius=10, outline=shade(base, 0.86), width=2)
        for y in (h * 0.2, h * 0.5, h * 0.8):
            d.rectangle((7, y - 3, 17, y + 3), fill=(52, 54, 52))
            d.rectangle((w - 18, y - 3, w - 8, y + 3), fill=(52, 54, 52))
        d.ellipse((w / 2 - 11, h * 0.46 - 11, w / 2 + 11, h * 0.46 + 11), outline=(60, 62, 60), width=4)
    return fn


def exterior_sheet():
    s = Sheet(N.EXT, HULL)
    s.draw("number", number_art(WHITE, HULL))
    s.draw("number_small", number_art(WHITE, HULL))
    s.draw("name", lambda t, d, w, h: (d.rectangle((0, 0, w, h), fill=HULL),
                                       d.text((w / 2, h / 2), "NIMITZ", font=font(54), fill=WHITE, anchor="mm")))
    s.draw("glass", lambda t, d, w, h: (d.rectangle((0, 0, w, h), fill=(30, 44, 54)),
                                        d.polygon([(8, h), (30, 0), (42, 0), (20, h)], fill=(58, 78, 92))))
    s.draw("door", watertight_door(shade(HULL, 0.96)))

    def raft(t, d, w, h):
        d.rectangle((0, 0, w, h), fill=(202, 204, 196))
        for x in (20, 62, 106):
            d.rectangle((x, 0, x + 5, h), fill=(52, 54, 54))
        d.line((0, h * 0.5, w, h * 0.5), fill=(160, 162, 156), width=2)
    s.draw("raft", raft)
    s.draw("vent", louvres)

    def radome(t, d, w, h):
        d.rectangle((0, 0, w, h), fill=(206, 208, 202))
        for x in range(0, w, 21):
            d.line((x, 0, x, h), fill=(186, 188, 182))
        for y in range(0, h, 42):
            d.line((0, y, w, y), fill=(188, 190, 184))
    s.draw("radome", radome)

    def mesh(t, d, w, h):
        d.rectangle((0, 0, w, h), fill=(50, 54, 57))
        for x in range(0, w, 10):
            d.line((x, 0, x, h), fill=(132, 138, 140), width=2)
        for y in range(0, h, 16):
            d.line((0, y, w, y), fill=(132, 138, 140), width=2)
        d.rectangle((0, 0, w - 1, h - 1), outline=(160, 165, 166), width=6)
    s.draw("mesh", mesh)

    def array(t, d, w, h):
        d.rectangle((0, 0, w, h), fill=(96, 102, 106))
        for y in range(10, h - 8, 9):
            d.rectangle((10, y, w - 11, y + 4), fill=(150, 156, 156))
            for x in range(18, w - 20, 14):
                d.rectangle((x, y + 1, x + 4, y + 3), fill=(62, 66, 70))
        d.rectangle((0, 0, w - 1, h - 1), outline=(60, 65, 68), width=8)
    s.draw("array", array)
    s.draw("ribs", lambda t, d, w, h: [d.rectangle((x, 0, x + 16, h), fill=shade(HULL, 0.9 if x % 32 else 1.08))
                                       for x in range(0, w, 16)])

    def lights(t, d, w, h):
        d.rectangle((0, 0, w, h), fill=(28, 30, 30))
        for i in range(5):
            d.ellipse((52, 4 + i * 12, 76, 13 + i * 12), fill=(234, 176, 40) if i != 4 else (200, 52, 36))
        for x in (10, 26, 90, 106):
            d.ellipse((x, 26, x + 12, 38), fill=(60, 210, 110))
    s.draw("lights", lights)

    def flag(t, d, w, h):
        for i in range(13):
            d.rectangle((0, i * h / 13, w, (i + 1) * h / 13), fill=(168, 40, 44) if i % 2 == 0 else (224, 224, 220))
        d.rectangle((0, 0, w * 0.45, h * 7 / 13), fill=(34, 52, 104))
        for r in range(5):
            for c in range(6):
                d.point((4 + c * 9, 4 + r * 7), fill=(232, 232, 232))
    s.draw("flag", flag)
    s.draw("hazard", stripes)
    s.fill("crate", (132, 108, 70))
    for name, colour in (("black", (24, 25, 26)), ("yellow", YELLOW), ("red", (162, 40, 30)), ("white", (206, 208, 202)),
                         ("orange", (166, 124, 66)), ("green", (60, 170, 90)), ("grey", (128, 134, 138)),
                         ("darkgrey", (66, 70, 74))):
        s.fill(name, colour, 3)
    return s.img


def interior_sheet():
    s = Sheet(N.INT, (110, 114, 110))
    rng = random.Random(41)

    def console(back, accent):
        def fn(t, d, w, h):
            d.rectangle((0, 0, w, h), fill=back)
            d.rectangle((2, 2, w - 3, h - 3), outline=shade(back, 1.35), width=2)
            for x0 in (10, w // 2 + 6):
                d.rectangle((x0, 10, x0 + w // 2 - 20, 62), fill=(14, 28, 24), outline=(48, 52, 52), width=3)
                for _ in range(14):
                    x, y = rng.randrange(x0 + 8, x0 + w // 2 - 28), rng.randrange(16, 56)
                    d.line((x, y, x + rng.randrange(4, 18), y), fill=accent)
            for row, y in enumerate((74, 92, 110)):
                for x in range(10, w - 14, 16):
                    c = rng.choice([(190, 192, 184), (190, 192, 184), (40, 42, 44), (192, 52, 38), (220, 176, 40),
                                    (70, 170, 90)])
                    d.rectangle((x, y, x + 8, y + 8), fill=c)
        return fn
    s.draw("console", console((92, 98, 100), (90, 200, 130)))
    s.draw("console2", console((70, 80, 90), (220, 170, 60)))

    def scope(t, d, w, h):
        d.rectangle((0, 0, w, h), fill=(66, 70, 72))
        d.ellipse((6, 6, w - 7, h - 7), fill=(10, 30, 22), outline=(150, 154, 150), width=4)
        for r in (18, 34, 50):
            d.ellipse((w / 2 - r, h / 2 - r, w / 2 + r, h / 2 + r), outline=(40, 120, 80))
        d.line((w / 2, h / 2, w - 20, 30), fill=(110, 230, 150), width=2)
        for _ in range(12):
            x, y = rng.randrange(30, 98), rng.randrange(30, 98)
            d.rectangle((x, y, x + 3, y + 2), fill=(150, 250, 180))
    s.draw("scope", scope)

    def chart(t, d, w, h):
        d.rectangle((0, 0, w, h), fill=(206, 214, 206))
        for _ in range(7):
            x, y = rng.randrange(w), rng.randrange(h)
            d.polygon([(x + rng.randrange(-26, 26), y + rng.randrange(-20, 20)) for _ in range(6)], fill=(196, 178, 128),
                      outline=(130, 112, 80))
        for x in range(0, w, 24):
            d.line((x, 0, x, h), fill=(150, 166, 170))
        for y in range(0, h, 24):
            d.line((0, y, w, y), fill=(150, 166, 170))
        d.line((14, 108, 70, 74, 118, 80, 176, 24), fill=(180, 40, 40), width=2)
        d.ellipse((150, 70, 184, 104), outline=(60, 60, 120), width=2)
    s.draw("chart", chart)

    def board(t, d, w, h):
        d.rectangle((0, 0, w, h), fill=(60, 64, 66))
        d.rectangle((5, 5, w - 6, h - 6), fill=(224, 228, 222))
        d.text((12, 10), "FLIGHT SCHEDULE", font=font(13), fill=(30, 34, 90))
        for i, y in enumerate(range(32, h - 14, 14)):
            d.line((10, y + 11, w - 11, y + 11), fill=(160, 166, 166))
            d.text((12, y - 1), "%02d%02d" % (6 + i, (i * 15) % 60), font=font(10), fill=INK)
            for x in range(54, w - 24, 34):
                if rng.random() < 0.75:
                    d.text((x, y - 1), str(rng.randrange(100, 700)), font=font(10),
                           fill=rng.choice([(24, 40, 120), (150, 30, 30), (20, 90, 50)]))
    s.draw("board", board)

    def ouija(t, d, w, h):
        d.rectangle((0, 0, w, h), fill=(40, 62, 52))
        d.rectangle((2, 2, w - 3, h - 3), outline=(170, 150, 100), width=4)

        def P(x, z):
            return (14 + (z + 164) / 331 * (w - 28), h / 2 - x / 80 * (h - 24))
        outline = [P(x, z) for z, x in N.PORT] + [P(x, z) for z, x in N.STBD[::-1]]
        d.polygon(outline, fill=(76, 82, 84), outline=(220, 222, 216))
        (xa, za), (xb, zb) = N.LANDING
        for o in (-11, 11):
            d.line((*P(xa + o, za), *P(xb + o, zb)), fill=(210, 212, 208))
        for (a, b) in N.CATAPULTS:
            d.line((*P(a[0], a[1]), *P(b[0], b[1])), fill=(150, 154, 154))
        x0, x1, z0, z1 = N.LEVELS[0]
        d.rectangle((*P(x1, z0), *P(x0, z1)), fill=(140, 146, 148))
        for x, z in [(-27, -12 + 9 * k) for k in range(5)] + [(-4 - 5 * (k % 2), 60 + 11 * k) for k in range(5)] + \
                [(26, -112), (25, -100), (-26, -100), (-24, -130)]:
            c = P(x, z)
            colour = rng.choice([(230, 220, 90), (230, 220, 90), (220, 90, 70), (110, 200, 230)])
            d.polygon([(c[0] + 6, c[1]), (c[0] - 4, c[1] - 5), (c[0] - 2, c[1]), (c[0] - 4, c[1] + 5)], fill=colour)
    s.draw("ouija", ouija)

    def status(t, d, w, h):
        d.rectangle((0, 0, w, h), fill=(16, 26, 34))
        for x in range(8, w, 40):
            d.line((x, 8, x, h - 8), fill=(60, 120, 150))
        for y in range(8, h, 15):
            d.line((8, y, w - 8, y), fill=(60, 120, 150))
        for x in range(12, w - 30, 40):
            for y in range(11, h - 20, 15):
                if rng.random() < 0.6:
                    d.text((x, y - 1), rng.choice(["AAW", "CAP", "E2C", "SH60", "F18", "RDY", "270", "015", "UP", "HLD"]),
                           font=font(10), fill=rng.choice([(230, 220, 120), (140, 230, 170), (230, 130, 90), (210, 225, 230)]))
    s.draw("status", status)

    def lockers(t, d, w, h):
        d.rectangle((0, 0, w, h), fill=(104, 112, 112))
        for x in range(0, w, 32):
            d.rectangle((x + 2, 3, x + 29, h - 4), fill=(138, 146, 144), outline=(84, 90, 90))
            for y in (12, 17, 22):
                d.line((x + 8, y, x + 23, y), fill=(80, 86, 86), width=2)
            d.rectangle((x + 22, h // 2, x + 26, h // 2 + 8), fill=(58, 62, 62))
            d.rectangle((x + 8, 32, x + 22, 38), fill=(210, 210, 196))
    s.draw("lockers", lockers)
    s.draw("door", watertight_door((150, 156, 148)))

    def firebox(t, d, w, h):
        d.rectangle((0, 0, w, h), fill=(178, 181, 171))
        d.rectangle((6, 6, w - 7, h - 7), fill=(172, 40, 30), outline=(96, 22, 18), width=3)
        for r in (30, 22, 14):
            d.ellipse((w / 2 - r, h / 2 - r + 6, w / 2 + r, h / 2 + r + 6), outline=(222, 214, 190), width=5)
        d.text((w / 2, 17), "FIRE", font=font(15), fill=(240, 240, 232), anchor="mm")
    s.draw("firebox", firebox)

    def folds(base, step, k):
        def fn(t, d, w, h):
            d.rectangle((0, 0, w, h), fill=base)
            for x in range(0, w, step):
                d.rectangle((x, 0, x + step // 3, h), fill=shade(base, 1 + k))
                d.rectangle((x + step // 2, 0, x + step // 2 + 3, h), fill=shade(base, 1 - k))
        return fn
    s.draw("blanket", lambda t, d, w, h: (d.rectangle((0, 0, w, h), fill=(42, 58, 94)),
                                          d.rectangle((0, h - 30, w, h - 18), fill=(190, 192, 196)),
                                          [d.line((0, y, w, y + rng.randrange(-5, 6)), fill=(34, 48, 80)) for y in range(10, h, 14)]))
    s.draw("curtain", folds((54, 92, 96), 16, 0.22))

    def table(t, d, w, h):
        d.rectangle((0, 0, w, h), fill=(168, 170, 162))
        for x in (8, 70):
            for y in (14, 74):
                d.rounded_rectangle((x, y, x + 50, y + 38), radius=7, fill=(112, 86, 62), outline=(80, 62, 44), width=2)
                d.ellipse((x + 8, y + 8, x + 28, y + 28), fill=(220, 218, 206))
                d.ellipse((x + 33, y + 10, x + 43, y + 20), fill=(150, 40, 34))
    s.draw("table", table)

    def menu(t, d, w, h):
        d.rectangle((0, 0, w, h), fill=(24, 34, 30))
        d.rectangle((3, 3, w - 4, h - 4), outline=(188, 160, 90), width=3)
        d.text((w / 2, 16), "TODAY'S CHOW", font=font(16), fill=(236, 220, 150), anchor="mm")
        for i, line in enumerate(("SLIDERS  .  FRIES", "CHICKEN WHEELS", "RED DEATH  .  RICE", "BUG JUICE")):
            d.text((w / 2, 36 + i * 14), line, font=font(11), fill=(214, 224, 216), anchor="mm")
    s.draw("menu", menu)

    def galley(t, d, w, h):
        d.rectangle((0, 0, w, h), fill=(150, 156, 158))
        for x in range(4, w - 40, 55):
            d.rectangle((x, 8, x + 49, h - 10), fill=(176, 182, 184), outline=(102, 108, 112), width=2)
            d.rectangle((x + 10, 18, x + 39, 24), fill=(70, 74, 78))
            d.line((x + 6, h - 30, x + 44, h - 30), fill=(212, 216, 218), width=3)
    s.draw("galley", galley)

    def plot(t, d, w, h):
        d.rectangle((0, 0, w, h), fill=(12, 24, 36))
    s.draw("plot", plot)

    def patch(t, d, w, h):
        d.rectangle((0, 0, w, h), fill=(178, 181, 171))
        d.ellipse((6, 6, w - 7, h - 7), fill=(30, 40, 86), outline=(214, 176, 60), width=6)
        d.polygon([(30, 78), (64, 30), (98, 78), (64, 66)], fill=(214, 216, 214))
        d.text((w / 2, 96), "VFA-68", font=font(16), fill=(232, 196, 80), anchor="mm")
    s.draw("patch", patch)
    for n_, text in enumerate(("HANGAR BAY 1", "HANGAR BAY 2", "HANGAR BAY 3"), 1):
        s.draw("sign_bay%d" % n_, text_sign(text, (178, 181, 171), (150, 30, 24)))
    s.draw("sign_nosmoke", text_sign("NO SMOKING", (206, 208, 200), (160, 32, 26)))
    s.draw("sign_cdc", text_sign("COMBAT DIRECTION", (30, 36, 60), (226, 196, 90)))
    s.draw("sign_ready", text_sign("READY ROOM 4", (30, 36, 60), (226, 196, 90)))
    s.draw("sign_fdc", text_sign("FLIGHT DECK CONTROL", (214, 176, 44), (26, 26, 24)))
    s.draw("sign_mess", text_sign("MESS DECKS", (30, 36, 60), (226, 224, 214)))
    s.draw("sign_berth", text_sign("BERTHING", (30, 36, 60), (226, 224, 214)))

    def gauges(t, d, w, h):
        d.rectangle((0, 0, w, h), fill=(96, 102, 100))
        for i, x in enumerate(range(8, w - 30, 38)):
            d.ellipse((x, 10, x + 30, 40), fill=(224, 226, 216), outline=(40, 42, 42), width=2)
            a = rng.uniform(-2.6, -0.5)
            d.line((x + 15, 25, x + 15 + 12 * math.cos(a), 25 + 12 * math.sin(a)), fill=(160, 30, 26), width=2)
        for x in range(10, w - 12, 18):
            d.rectangle((x, 56, x + 9, 74), fill=(44, 46, 46))
            d.ellipse((x + 1, 80, x + 8, 87), fill=rng.choice([(196, 56, 40), (80, 180, 100), (224, 180, 50)]))
    s.draw("gauges", gauges)

    def rackface(t, d, w, h):
        d.rectangle((0, 0, w, h), fill=(66, 72, 78))
        for y in range(6, h - 20, 31):
            d.rectangle((6, y, w - 7, y + 26), fill=(110, 118, 122), outline=(40, 44, 48))
            for x in range(14, w - 22, 14):
                d.rectangle((x, y + 6, x + 6, y + 10), fill=rng.choice([(70, 220, 110), (230, 180, 40), (40, 44, 48), (40, 44, 48)]))
            d.rectangle((14, y + 16, w - 15, y + 20), fill=(52, 58, 62))
    s.draw("rack", rackface)

    def vending(t, d, w, h):
        d.rectangle((0, 0, w, h), fill=(150, 34, 30))
        d.rectangle((8, 12, 62, h - 42), fill=(30, 40, 52))
        for y in range(18, h - 56, 22):
            for x in range(12, 58, 12):
                d.rectangle((x, y, x + 8, y + 16), fill=rng.choice([(214, 60, 46), (60, 130, 200), (230, 190, 60), (90, 170, 90)]))
        d.rectangle((68, 30, 88, 90), fill=(200, 200, 190))
        d.rectangle((8, h - 32, 62, h - 12), fill=(40, 26, 24))
    s.draw("vending", vending)

    def tv(t, d, w, h):
        d.rectangle((0, 0, w, h), fill=(28, 30, 32))
        d.rectangle((7, 7, w - 8, h - 8), fill=(60, 100, 140))
        d.rectangle((7, 66, w - 8, h - 8), fill=(40, 62, 80))
        d.polygon([(30, 70), (60, 58), (160, 58), (176, 70)], fill=(120, 128, 134))
        d.polygon([(100, 58), (106, 38), (118, 38), (122, 58)], fill=(96, 104, 110))
    s.draw("tv", tv)
    s.draw("hazard", stripes)
    for name, colour in (("yellow", YELLOW), ("red", (162, 42, 32)), ("black", (30, 31, 32)), ("white", (208, 210, 202)),
                         ("leather", (74, 48, 34)), ("olive", (92, 98, 66)), ("blue", (46, 62, 98)),
                         ("steel", (108, 115, 116))):
        s.fill(name, colour, 4)
    s.draw("wood", lambda t, d, w, h: (d.rectangle((0, 0, w, h), fill=(124, 86, 52)),
                                       [d.line((0, y, w, y + rng.randrange(-3, 4)), fill=(98, 66, 40)) for y in range(4, h, 7)]))
    s.fill("canvas", (130, 120, 86), 8)
    s.fill("mattress", (172, 168, 152), 5)
    s.fill("chain", (62, 56, 52), 14)

    def engine(t, d, w, h):
        """Machinery casing: flanged joints with their bolts, nothing that reads as a streak."""
        base = (124, 120, 112)
        t.paste(noise(Image.new("RGB", (w, h), base), 3, 2, 71))
        for x in range(0, w, 64):
            d.rectangle((x, 0, x + 5, h), fill=shade(base, 0.68))
            d.line((x + 6, 0, x + 6, h), fill=shade(base, 1.18))
            for y in range(6, h, 16):
                d.rectangle((x + 1, y, x + 3, y + 2), fill=shade(base, 1.35))
        for y in (0, h // 2):
            d.line((0, y, w, y), fill=shade(base, 0.84), width=2)
    s.draw("engine", engine)

    def tractor(t, d, w, h):
        d.rectangle((0, 0, w, h), fill=YELLOW)
        d.rectangle((0, h - 34, w, h), fill=(168, 134, 32))
        d.rectangle((12, 30, 62, 78), outline=(140, 110, 26), width=3)
        d.text((118, 52), "NIMITZ 68", font=font(15), fill=(34, 34, 30), anchor="mm")
    s.draw("tractor", tractor)
    s.draw("signs_misc", text_sign("DANGER  KEEP CLEAR", YELLOW, (28, 28, 24)))

    s.draw("mirror", lambda t, d, w, h: (d.rectangle((0, 0, w, h), fill=(30, 38, 44)),
                                         d.polygon([(6, h), (30, 0), (40, 0), (16, h)], fill=(74, 92, 104))))

    def lagging(t, d, w, h):
        d.rectangle((0, 0, w, h), fill=(202, 200, 188))
        for x in range(0, w, 16):
            d.line((x, 0, x, h), fill=(168, 166, 154))
        for y in range(0, h, 21):
            d.line((0, y, w, y), fill=(186, 184, 172))
    s.draw("lagging", lagging)

    def radiation(t, d, w, h):
        d.rectangle((0, 0, w, h), fill=(232, 190, 36))
        c = w / 2
        for a in (90, 210, 330):
            d.pieslice((6, 6, w - 7, h - 7), a - 30, a + 30, fill=(120, 24, 120))
        d.ellipse((c - 10, c - 10, c + 10, c + 10), fill=(232, 190, 36))
        d.ellipse((c - 6, c - 6, c + 6, c + 6), fill=(120, 24, 120))
    s.draw("radiation", radiation)
    for name, text in (("sign_reactor", "REACTOR COMPARTMENT"), ("sign_mmr", "MAIN MACHINERY ROOM"),
                       ("sign_eos", "ENCLOSED OPERATING STATION"), ("sign_cat", "CATAPULT MACHINERY"),
                       ("sign_arrest", "ARRESTING GEAR")):
        s.draw(name, text_sign(text, (214, 176, 44), (26, 26, 24)))
    for name, text in (("sign_sickbay", "SICK BAY"), ("sign_store", "SHIP'S STORE"), ("sign_gym", "FITNESS CENTER"),
                       ("sign_ward", "WARDROOM")):
        s.draw(name, text_sign(text, (30, 36, 60), (226, 224, 214)))
    s.draw("redcross", lambda t, d, w, h: (d.rectangle((0, 0, w, h), fill=(232, 232, 226)),
                                           d.rectangle((w * 0.38, 6, w * 0.62, h - 7), fill=(186, 36, 30)),
                                           d.rectangle((6, h * 0.38, w - 7, h * 0.62), fill=(186, 36, 30))))
    s.draw("wheel", lambda t, d, w, h: d.rectangle((0, 0, w, h), fill=(110, 80, 48)))
    return s.img


def glow_sheet():
    img = Image.new("RGB", (1024, 1024), (0, 0, 0))     # addressed in 1024ths like the others
    d = ImageDraw.Draw(img)
    scale = {k: tuple(v) for k, v in N.GLOW.items()}
    rng = random.Random(53)

    def region(name):
        x, y, w, h = scale[name]
        return x, y, w, h

    for name, colour in (("lamp", (250, 244, 214)), ("red", (214, 48, 36)), ("green", (70, 226, 118)),
                         ("amber", (232, 176, 70)), ("bluelamp", (78, 140, 232))):
        x, y, w, h = region(name)
        d.rectangle((x, y, x + w - 1, y + h - 1), fill=colour)
    x, y, w, h = region("radar")
    d.rectangle((x, y, x + w - 1, y + h - 1), fill=(10, 36, 24))
    for r in (16, 34, 52):
        d.ellipse((x + w / 2 - r, y + h / 2 - r, x + w / 2 + r, y + h / 2 + r), outline=(46, 150, 92))
    d.line((x + w / 2, y + h / 2, x + w - 18, y + 26), fill=(130, 255, 180), width=3)
    for _ in range(16):
        a, b = rng.randrange(x + 24, x + w - 24), rng.randrange(y + 24, y + h - 24)
        d.rectangle((a, b, a + 4, b + 3), fill=(180, 255, 200))
    x, y, w, h = region("screen")
    d.rectangle((x, y, x + w - 1, y + h - 1), fill=(14, 40, 66))
    for k in range(8, w, 20):
        d.line((x + k, y, x + k, y + h), fill=(40, 90, 130))
        d.line((x, y + k, x + w, y + k), fill=(40, 90, 130))
    for _ in range(9):
        a, b = rng.randrange(x + 10, x + w - 20), rng.randrange(y + 10, y + h - 20)
        d.polygon([(a, b + 8), (a + 5, b), (a + 10, b + 8)], outline=rng.choice([(120, 230, 255), (255, 190, 80), (255, 90, 70)]))
    for name, back, ink in (("blue", (16, 52, 96), (130, 200, 255)), ("plot", (10, 44, 58), (110, 230, 220))):
        x, y, w, h = region(name)
        d.rectangle((x, y, x + w - 1, y + h - 1), fill=back)
        for k in range(6, w, 18):
            d.line((x + k, y, x + k, y + h - 1), fill=shade(ink, 0.45))
        for k in range(6, h, 14):
            d.line((x, y + k, x + w - 1, y + k), fill=shade(ink, 0.45))
        d.line((x + 8, y + h - 10, x + 40, y + 24, x + 74, y + 34, x + w - 10, y + 8), fill=ink, width=2)
        for _ in range(10):
            a, b = rng.randrange(x + 6, x + w - 10), rng.randrange(y + 6, y + h - 8)
            d.rectangle((a, b, a + 3, b + 3), fill=ink)
    # ship control display: heading tape, rudder angle, engine order
    x, y, w, h = region("helm")
    d.rectangle((x, y, x + w - 1, y + h - 1), fill=(8, 22, 34))
    d.rectangle((x + 4, y + 4, x + w - 5, y + 30), outline=(70, 190, 200))
    for k in range(12, w - 12, 12):
        d.line((x + k, y + 22, x + k, y + 28), fill=(150, 230, 235))
    d.text((x + w / 2, y + 13), "HDG 274   SOG 18.0", font=font(14), fill=(190, 250, 250), anchor="mm")
    d.arc((x + 14, y + 44, x + 124, y + 154), 180, 360, fill=(110, 220, 150), width=4)
    d.line((x + 69, y + 99, x + 92, y + 62), fill=(250, 200, 70), width=3)
    d.text((x + 69, y + 118), "RUDDER 05 R", font=font(12), fill=(210, 240, 220), anchor="mm")
    for i, (label, level) in enumerate((("P", 0.66), ("PI", 0.64), ("SI", 0.65), ("S", 0.67))):
        bx = x + 148 + i * 26
        d.rectangle((bx, y + 44, bx + 18, y + 136), outline=(70, 190, 200))
        d.rectangle((bx + 3, y + 136 - int(88 * level), bx + 15, y + 134), fill=(80, 200, 130))
        d.text((bx + 9, y + 148), label, font=font(11), fill=(210, 240, 240), anchor="mm")
    # propulsion plant mimic panel
    x, y, w, h = region("mimic")
    d.rectangle((x, y, x + w - 1, y + h - 1), fill=(12, 26, 30))
    for row, yy in enumerate((30, 62, 94)):
        d.line((x + 12, y + yy, x + w - 12, y + yy), fill=(90, 170, 210) if row else (230, 180, 70), width=3)
        for k in range(24, w - 24, 38):
            d.ellipse((x + k - 8, y + yy - 8, x + k + 8, y + yy + 8), outline=(210, 230, 225), width=2)
            d.rectangle((x + k + 13, y + yy - 4, x + k + 21, y + yy + 4),
                        fill=rng.choice([(70, 220, 120), (70, 220, 120), (230, 180, 50), (200, 60, 50)]))
    for k in range(46, w - 20, 76):
        d.line((x + k, y + 30, x + k, y + 94), fill=(110, 130, 140), width=2)
    d.text((x + w / 2, y + 116), "MAIN STEAM  .  FEED  .  ELECTRIC", font=font(12), fill=(190, 220, 220), anchor="mm")
    return img


# ------------------------------------------------------------------ model file

def sheets():
    return {"hull": t_hull(), "red": t_red(), "boot": flat(64, (27, 28, 30), 3, 31), "nonskid": t_nonskid(),
            "engdeck": t_engdeck(), "grate": t_grate(), "hazard": t_hazard(), "cdc": t_cdc(),
            "metal": t_metal(), "flightdeck": t_flightdeck(), "exterior": exterior_sheet(), "wall": t_wall(),
            "hangarfloor": t_floor(), "tile": t_tile(), "overhead": t_overhead(), "interior": interior_sheet(),
            "glow": glow_sheet()}


class Writer:
    def __init__(self):
        self.doc = {"asset": {"version": "2.0", "generator": "tools/internal/model_nimitz_paint.py"}, "scene": 0,
                    "scenes": [{"name": "Scene", "nodes": [0]}], "nodes": [], "meshes": [], "materials": [],
                    "textures": [], "images": [], "samplers": [{"magFilter": 9728, "minFilter": 9728}],
                    "accessors": [], "bufferViews": [], "buffers": [{"byteLength": 0}]}
        self.blob = bytearray()
        self.images = {}
        self.materials = {}

    def accessor(self, array, ctype, kind, target, bounds=False):
        while len(self.blob) % 4:
            self.blob.append(0)
        raw = array.tobytes()
        self.doc["bufferViews"].append({"buffer": 0, "byteOffset": len(self.blob), "byteLength": len(raw), "target": target})
        self.blob += raw
        acc = {"bufferView": len(self.doc["bufferViews"]) - 1, "componentType": ctype, "count": len(array), "type": kind}
        if bounds:
            acc["min"] = [float(v) for v in array.min(axis=0)]
            acc["max"] = [float(v) for v in array.max(axis=0)]
        self.doc["accessors"].append(acc)
        return len(self.doc["accessors"]) - 1

    def image(self, name):
        if name not in self.images:
            self.doc["images"].append({"mimeType": "image/png", "name": "nimitz_" + name, "extras": {
                "resourceLocation": "combinedassault:%s/nimitz_%s.png" % (TEXDIR, name)}})
            self.doc["textures"].append({"sampler": 0, "source": len(self.doc["images"]) - 1})
            self.images[name] = len(self.doc["textures"]) - 1
        return self.images[name]

    def material(self, name):
        if name not in self.materials:
            key = next(k for k in sorted(N.TEXTURES, key=len, reverse=True)
                       if name.startswith("nimitz_%s_" % k))
            tex = self.image(N.TEXTURES[key][0])
            mat = {"name": name, "pbrMetallicRoughness": {"baseColorTexture": {"index": tex}, "metallicFactor": 0.0,
                                                          "roughnessFactor": 0.9}}
            if key in ("glow", "extglow"):
                mat["emissiveTexture"] = {"index": tex}
                mat["emissiveFactor"] = [1.0, 1.0, 1.0]
            self.doc["materials"].append(mat)
            self.materials[name] = len(self.doc["materials"]) - 1
        return self.materials[name]

    def primitive(self, pos, nrm, uv, material):
        # The renderer stitches every sheet addressed inside [0,1] into one atlas, and drops all glow if they do not fit
        # 4096 px: moved over by a whole repeat the picture sheets look the same and only the glow sheet is stitched.
        if material.split("_")[1] in ("ext", "deck", "int"):
            uv = uv + (1.0, 0.0)
        table, index, verts = {}, [], []
        data = np.hstack([pos, nrm, uv]).astype(np.float32)
        keys = np.round(data * 2048).astype(np.int64)
        for i in range(len(data)):
            k = keys[i].tobytes()
            j = table.get(k)
            if j is None:
                j = table[k] = len(verts)
                verts.append(data[i])
            index.append(j)
        verts = np.array(verts, np.float32)
        wide = len(verts) > 65535
        ind = np.array(index, np.uint32 if wide else np.uint16)
        return {"attributes": {"POSITION": self.accessor(verts[:, :3], 5126, "VEC3", 34962, True),
                               "NORMAL": self.accessor(verts[:, 3:6], 5126, "VEC3", 34962),
                               "TEXCOORD_0": self.accessor(verts[:, 6:8], 5126, "VEC2", 34962)},
                "indices": self.accessor(ind, 5125 if wide else 5123, "SCALAR", 34963),
                "material": self.material(material), "mode": 4}

    def box_mesh(self, name, lo, hi):
        c = np.array([[x, y, z] for x in (lo[0], hi[0]) for y in (lo[1], hi[1]) for z in (lo[2], hi[2])], np.float32)
        quads = ((0, 1, 3, 2), (4, 6, 7, 5), (0, 4, 5, 1), (2, 3, 7, 6), (0, 2, 6, 4), (1, 5, 7, 3))
        ind = []
        for q in quads:
            ind += [q[0], q[1], q[2], q[0], q[2], q[3]]
        self.doc["meshes"].append({"name": name, "primitives": [{
            "attributes": {"POSITION": self.accessor(c, 5126, "VEC3", 34962, True)},
            "indices": self.accessor(np.array(ind, np.uint16), 5123, "SCALAR", 34963), "mode": 4}]})
        return len(self.doc["meshes"]) - 1

    def node(self, node, parent=0):
        self.doc["nodes"].append(node)
        i = len(self.doc["nodes"]) - 1
        if parent is not None:
            self.doc["nodes"][parent].setdefault("children", []).append(i)
        return i


def write(model, path):
    w = Writer()
    w.node({"name": "NIMITZ_CVN68_ROOT", "extras": {"combinedassaultRole": "body"}}, parent=None)
    index = {}
    triangles = 0
    for name, rec in model.nodes.items():
        origin = np.array(rec["origin"], float)
        node = {"name": name}
        if np.any(origin):
            node["translation"] = [float(v) for v in origin]
        prims = []
        for material in sorted(rec["prims"]):
            pos, nrm, uv = (np.array(a, float) for a in rec["prims"][material])
            prims.append(w.primitive(pos - origin, nrm, uv, material))
            triangles += len(pos) // 3
        if prims:
            w.doc["meshes"].append({"name": name, "primitives": prims})
            node["mesh"] = len(w.doc["meshes"]) - 1
        index[name] = w.node(node)
    for name, lo, hi, meta, parent in model.hits:
        origin = np.array(model.nodes[parent]["origin"]) if parent else np.zeros(3)
        w.node({"name": name, "mesh": w.box_mesh(name, lo - origin, hi - origin),
                "extras": {"gemrenderHidden": True, "combinedassaultRole": "hit", "combinedassault": meta}},
               parent=index[parent] if parent else 0)
    # the physics hull is a mesh; every other box shares a node with those of its kind, because the renderer gives
    # each node a palette slot and has 256 of them
    groups = {}
    for name, lo, hi, meta in model.colliders:
        if meta.get("main"):
            w.node({"name": name, "mesh": w.box_mesh(name, lo, hi),
                    "extras": {"gemrenderHidden": True, "combinedassaultRole": "collider", "combinedassault": meta}})
            continue
        key = (meta.get("deck", False), meta.get("world", True))
        groups.setdefault(key, []).append([round(float(v), 3) for v in (*lo, *hi)])
    for (deck, world), boxes in sorted(groups.items()):
        label = ("" if world else "interior_") + ("deck" if deck else "solid")
        meta = {"name": label, "boxes": boxes}
        if deck:
            meta["deck"] = True
        if not world:
            meta["world"] = False
        w.node({"name": "collider_" + label,
                "extras": {"gemrenderHidden": True, "combinedassaultRole": "collider", "combinedassault": meta}})
    for name, pos, rotation, scale, extras in model.sockets:
        w.node({"name": name, "translation": list(pos), "rotation": list(rotation), "scale": [scale] * 3,
                "extras": extras})
    if len(w.doc["nodes"]) > 256:
        raise SystemExit("%d nodes: the renderer takes at most 256" % len(w.doc["nodes"]))
    glb.write(path, w.doc, w.blob)
    return triangles, len(model.colliders), len(w.doc["materials"]), len(w.doc["nodes"])


def main():
    out = PACK
    if "--out" in sys.argv:
        out = os.path.abspath(sys.argv[sys.argv.index("--out") + 1])
    model = N.build()
    os.makedirs(os.path.join(out, os.path.dirname(MODEL)), exist_ok=True)
    os.makedirs(os.path.join(out, TEXDIR), exist_ok=True)
    tris, colliders, materials, nodes = write(model, os.path.join(out, MODEL))
    for name, img in sheets().items():
        img.save(os.path.join(out, TEXDIR, "nimitz_%s.png" % name), optimize=True)
    print("triangles %d, colliders %d, materials %d, nodes %d, model %d bytes"
          % (tris, colliders, materials, nodes, os.path.getsize(os.path.join(out, MODEL))))


if __name__ == "__main__":
    main()

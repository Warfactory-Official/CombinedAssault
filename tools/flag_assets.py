"""flag.glb (pole + cloth on 13 column joints), textures/flag/*.png, flag item icons. Run from anywhere."""
import math
import struct
import sys
from pathlib import Path

from PIL import Image, ImageDraw

sys.path.insert(0, str(Path(__file__).parent))
import glb

ASSETS = Path(__file__).parent.parent / "src/main/resources/assets/combinedassault"
COLUMNS = 13
ROWS = 5
SIDES = 6
RADIUS = 0.028  # of cloth height


def model():
    blob, views, accessors = bytearray(), [], []

    def view(data):
        blob.extend(b"\0" * (-len(blob) % 4))
        views.append({"buffer": 0, "byteOffset": len(blob), "byteLength": len(data)})
        blob.extend(data)
        return len(views) - 1

    def accessor(rows, kind, code, component):
        flat = [v for r in rows for v in (r if isinstance(r, tuple) else (r,))]
        a = {"bufferView": view(struct.pack(f"<{len(flat)}{code}", *flat)), "componentType": component,
             "count": len(rows), "type": kind}
        if kind == "VEC3":
            a["min"] = [min(r[i] for r in rows) for i in range(3)]
            a["max"] = [max(r[i] for r in rows) for i in range(3)]
        accessors.append(a)
        return len(accessors) - 1

    def floats(rows, kind):
        return accessor(rows, kind, "f", 5126)

    pos, nor, uv, idx = [], [], [], []
    for i in range(SIDES + 1):
        a = 2 * math.pi * i / SIDES
        for y in (0.0, 1.0):
            pos.append((RADIUS * math.cos(a), y, RADIUS * math.sin(a)))
            nor.append((math.cos(a), 0.0, math.sin(a)))
            uv.append((i / SIDES, 1 - y))
    for i in range(SIDES):
        b = 2 * i
        idx += [b, b + 1, b + 3, b, b + 3, b + 2]
    top = len(pos)
    for i in range(SIDES):
        a = 2 * math.pi * i / SIDES
        pos.append((RADIUS * math.cos(a), 1.0, RADIUS * math.sin(a)))
        nor.append((0.0, 1.0, 0.0))
        uv.append((0.5, 0.0))
    for i in range(1, SIDES - 1):
        idx += [top, top + i + 1, top + i]
    pole = {"attributes": {"POSITION": floats(pos, "VEC3"), "NORMAL": floats(nor, "VEC3"),
                           "TEXCOORD_0": floats(uv, "VEC2")},
            "indices": accessor(idx, "SCALAR", "H", 5123), "material": 0}

    # One layer per side: the shader does not flip normals of back faces.
    pos, nor, uv, joints, weights, idx = [], [], [], [], [], []
    for side in (1.0, -1.0):
        base = len(pos)
        for i in range(COLUMNS):
            for j in range(ROWS):
                v = j / (ROWS - 1)
                pos.append((0.0, -v, 0.0))
                nor.append((0.0, 0.0, side))
                uv.append((i / (COLUMNS - 1), v))
                joints.append((i, 0, 0, 0))
                weights.append((1.0, 0.0, 0.0, 0.0))
        for i in range(COLUMNS - 1):
            for j in range(ROWS - 1):
                a = base + i * ROWS + j
                b, c, d = a + 1, a + ROWS + 1, a + ROWS
                idx += [a, b, c, a, c, d] if side > 0 else [a, c, b, a, d, c]
    cloth = {"attributes": {"POSITION": floats(pos, "VEC3"), "NORMAL": floats(nor, "VEC3"),
                            "TEXCOORD_0": floats(uv, "VEC2"), "JOINTS_0": accessor(joints, "VEC4", "B", 5121),
                            "WEIGHTS_0": floats(weights, "VEC4")},
             "indices": accessor(idx, "SCALAR", "H", 5123), "material": 1}
    identity = tuple(float(i % 5 == 0) for i in range(16))
    bind = floats([identity] * COLUMNS, "MAT4")

    (ASSETS / "textures/effect").mkdir(exist_ok=True)
    steel = Image.new("RGB", (16, 16))
    for x in range(16):
        for y in range(16):
            g = 92 + (x * 7 + y * 13) % 9
            steel.putpixel((x, y), (g, g + 2, g + 4))
    steel.save(ASSETS / "textures/effect/flag_pole.png")

    nodes = [{"name": "pole", "mesh": 0}, {"name": "cloth", "mesh": 1, "skin": 0}]
    nodes += [{"name": f"column_{i}", "translation": [i / (COLUMNS - 1), 1.0, 0.0]} for i in range(COLUMNS)]
    doc = {"asset": {"version": "2.0"}, "scene": 0, "scenes": [{"nodes": list(range(len(nodes)))}], "nodes": nodes,
           "meshes": [{"name": "pole", "primitives": [pole]}, {"name": "cloth", "primitives": [cloth]}],
           "skins": [{"joints": list(range(2, 2 + COLUMNS)), "inverseBindMatrices": bind}],
           "materials": [{"name": "pole", "pbrMetallicRoughness": {"baseColorTexture": {"index": 0}}},
                         {"name": "cloth", "alphaMode": "MASK", "alphaCutoff": 0.1, "extras": {"textureSlot": "flag"}}],
           "textures": [{"source": 0}], "images": [{"mimeType": "image/png",
                       "extras": {"resourceLocation": "combinedassault:textures/effect/flag_pole.png"}}],
           "accessors": accessors, "bufferViews": views, "buffers": [{"byteLength": 0}]}
    glb.write(ASSETS / "models/effect/flag.glb", doc, blob)


W, H = 192, 128
WHITE, BLACK, YELLOW = (232, 232, 226), (28, 29, 31), (226, 178, 38)
RED, ORANGE, GREEN, BLUE, GREY = (168, 38, 40), (214, 104, 30), (48, 110, 62), (38, 74, 138), (112, 116, 118)


def flags():
    out = {}

    def new(name, colour=WHITE):
        out[name] = Image.new("RGB", (W, H), colour)
        return ImageDraw.Draw(out[name])

    for name, colour in dict(white=WHITE, black=BLACK, red=RED, orange=ORANGE, yellow=YELLOW, green=GREEN, blue=BLUE).items():
        new(name, colour)
    d = new("chequered")
    for i in range(6):
        for j in range(4):
            if (i + j) % 2:
                d.rectangle((i * 32, j * 32, i * 32 + 31, j * 32 + 31), fill=BLACK)
    d = new("pinstripes", GREY)
    for j in range(1, 8, 2):
        d.rectangle((0, j * 16, W, j * 16 + 15), fill=WHITE)
    d = new("hazard", YELLOW)
    for x in range(-H, W + H, 64):
        d.polygon([(x, H), (x + 32, H), (x + 32 + H, 0), (x + H, 0)], fill=BLACK)
    d = new("warning", YELLOW)
    d.rectangle((6, 6, W - 7, H - 7), outline=BLACK, width=5)
    d.polygon([(96, 18), (148, 108), (44, 108)], fill=BLACK)
    d.polygon([(96, 34), (134, 100), (58, 100)], fill=YELLOW)
    d.polygon([(90, 50), (102, 50), (99, 80), (93, 80)], fill=BLACK)
    d.ellipse((91, 84, 101, 94), fill=BLACK)
    d = new("wedge", ORANGE)
    d.polygon([(0, 0), (96, 64), (0, 128)], fill=BLACK)
    target = ASSETS / "textures/flag"
    target.mkdir(parents=True, exist_ok=True)
    for name, image in out.items():
        image.quantize(16).save(target / f"{name}.png", optimize=True)


def icons():
    cloth = Image.new("RGBA", (16, 16))
    d = ImageDraw.Draw(cloth)
    d.line((3, 1, 3, 15), fill=(96, 98, 102, 255))
    d.line((4, 1, 4, 15), fill=(62, 64, 68, 255))
    shade = [0, 6, 0, -14, -24, -14, 0, 8, 0, -16]
    for i, s in enumerate(shade):
        drop = (0, 0, 0, 1, 1, 1, 1, 0, 0, 0)[i]
        for y in range(7):
            base = ORANGE if (y < 3) else WHITE if y < 5 else ORANGE
            cloth.putpixel((5 + i, 2 + y + drop), tuple(max(0, min(255, c + s)) for c in base) + (255,))
    cloth.save(ASSETS / "textures/item/cloth_flag.png")
    paint = Image.new("RGBA", (16, 16))
    d = ImageDraw.Draw(paint)
    d.rectangle((0, 2, 15, 13), fill=(92, 98, 84, 255), outline=(58, 62, 54, 255))
    for x, y in ((1, 3), (14, 3), (1, 12), (14, 12)):
        paint.putpixel((x, y), (140, 146, 130, 255))
    d.rectangle((3, 4, 12, 11), fill=ORANGE + (255,))
    d.rectangle((3, 7, 12, 8), fill=WHITE + (255,))
    for x, y in ((3, 4), (12, 11), (9, 5), (6, 10), (12, 4)):
        paint.putpixel((x, y), (92, 98, 84, 255))
    paint.save(ASSETS / "textures/item/painted_flag.png")


model()
flags()
icons()

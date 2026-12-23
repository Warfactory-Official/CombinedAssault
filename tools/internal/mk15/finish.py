"""Mk 15 sheets, model, damage sheets, icon. Order: mount.py."""
import json
import os
import subprocess
import sys

import numpy as np
from PIL import Image, ImageFilter

sys.path[:0] = [os.path.dirname(os.path.dirname(os.path.abspath(__file__))),
                os.path.join(os.path.dirname(os.path.dirname(os.path.abspath(__file__))), "mbt")]
import interior_m1a2_paint as P  # noqa: E402
from interior_m1a2_paint import glb  # noqa: E402

SOURCE = "0b216415"
REL = "src/main/resources/combinedassault_packs/combinedassault/assets/combinedassault"
MODEL = REL + "/models/emplacement/mk15/mk15.glb"
SHEETS = os.path.join(P.PACK, "textures/emplacement/mk15")
NODES = ("body_geometry", "part0_geometry", "part1_geometry", "base_bolt_LA", "base_bolt_LF", "base_bolt_RA", "base_bolt_RF")


def drip(self, count, colour):
    """Run-off streaks from the top edge down."""
    layer = Image.new("L", self.img.size, 0)
    d = P.ImageDraw.Draw(layer)
    w, h = layer.size
    for k in range(count):
        x, top = self.rng.random() * w, (0 if self.rng.random() < 0.6 else self.rng.random() * h * 0.6)
        ln, wide = h * (0.12 + 0.4 * self.rng.random()), P.S * (1 + 2.5 * self.rng.random())
        for s in range(10):
            d.rectangle([x - wide * (1 - s / 14), top + ln * s / 10, x + wide * (1 - s / 14), top + ln * (s + 1) / 10], fill=int(74 * (1 - s / 10)))
    layer = layer.filter(ImageFilter.GaussianBlur(P.S * 0.8))
    self.img.paste(Image.new("RGB", self.img.size, tuple(colour)), (0, 0), layer)
    self.d = P.ImageDraw.Draw(self.img)


P.Canvas.d_drip = drip


def source(work):
    raw = subprocess.run(["git", "show", SOURCE + ":" + MODEL], cwd=P.ROOT, check=True, capture_output=True).stdout
    path = os.path.join(work, "old.glb")
    with open(path, "wb") as f:
        f.write(raw)
    import importlib.util
    spec = importlib.util.spec_from_file_location("mbt", os.path.join(P.ROOT, "tools/internal/mbt/glb.py"))
    mbt = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(mbt)
    np.savez(os.path.join(work, "mount.npz"), **{
        n: np.concatenate([m["P"][m["I"]] for m in mbt.node_mesh(path, n)[2]]) for n in NODES})
    doc, blob = glb.read(path)
    doc["materials"][0]["name"] = "interior_decor"
    glb.write(os.path.join(work, "source.glb"), doc, blob)


def pack(work):
    P.paint_atlas(work, "Arialbd.TTF").save(os.path.join(SHEETS, "mk15.png"), optimize=True)
    with open(os.path.join(work, "layout.json")) as f:
        layout = json.load(f)
    orm = np.full((layout["size"], layout["size"], 3), (255, 205, 14), np.uint8)
    for isl in layout["islands"]:
        x, y, w, h = isl["rect"]
        w, h = (h, w) if isl["turned"] else (w, h)
        if isl["paint"]["s"] == "metal":
            orm[y:y + h, x:x + w] = (255, 138, 122)
    Image.fromarray(orm).save(os.path.join(SHEETS, "mk15_orm.png"), optimize=True)
    tmp = os.path.join(work, "mk15.glb")
    P.splice(work, tmp)
    doc, blob = glb.read(tmp)
    doc["materials"][0]["name"] = "mk15"
    for image, name in zip(doc["images"], ("mk15", "mk15_orm")):
        image["name"] = name
        image["extras"]["resourceLocation"] = "combinedassault:textures/emplacement/mk15/%s.png" % name
    glb.write(os.path.join(P.ROOT, MODEL), doc, blob)
    rel = os.path.relpath(SHEETS, P.ROOT)
    for tool, *args in (("damage_textures.py", rel + "/mk15.png"), ("model_icon.py", "mk15")):
        subprocess.run([sys.executable, os.path.join(P.ROOT, "tools", tool), *args], cwd=P.ROOT, check=True)


if __name__ == "__main__":
    {"source": source, "pack": pack}[sys.argv[1]](os.path.abspath(sys.argv[2]))

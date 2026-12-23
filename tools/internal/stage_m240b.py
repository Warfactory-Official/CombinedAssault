#!/usr/bin/env python3
"""Native M240B kit: `models/weapon/ma/ma_m240b.glb` (stage_ma_kits.py) and its belt link, sheets moved into this pack.

    python3 tools/internal/stage_m240b.py      (from combinedassault/)
"""
import json
import shutil
import struct
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
SHIPPED = ROOT / "src/main/resources/combinedassault_packs/combinedassault/assets/combinedassault"
PACKS = ROOT.parent / "MineAssault/content/packs"
HOSTS = {"ma_gpmg": PACKS / "ma_defaults_gpmg/assets/ma_gpmg", "ma_lmgs": PACKS / "ma_defaults_lmgs/assets/ma_lmgs"}
MODELS = {SHIPPED / "models/weapon/ma/ma_m240b.glb": "m240b.glb", HOSTS["ma_lmgs"] / "models/mag_7.62x51_100_belt_link.glb": "belt_link.glb"}


def main():
    sheets = SHIPPED / "textures/weapon/m240b"
    models = SHIPPED / "models/weapon/m240b"
    sheets.mkdir(parents=True, exist_ok=True)
    models.mkdir(parents=True, exist_ok=True)
    for source, name in MODELS.items():
        blob = source.read_bytes()
        size = struct.unpack("<I", blob[12:16])[0]
        doc = json.loads(blob[20:20 + size])
        for image in doc["images"]:
            host, path = image["extras"]["resourceLocation"].split(":")
            sheet = path.rsplit("/", 1)[1]
            shutil.copyfile(HOSTS[host] / path, sheets / sheet)
            image.pop("uri", None)
            image["extras"]["resourceLocation"] = "combinedassault:textures/weapon/m240b/" + sheet
        text = json.dumps(doc, separators=(",", ":")).encode()
        text += b" " * (-len(text) % 4)
        rest = blob[20 + size:]
        (models / name).write_bytes(struct.pack("<4sII", b"glTF", 2, 20 + len(text) + len(rest)) + struct.pack("<I4s", len(text), b"JSON") + text + rest)


if __name__ == "__main__":
    main()

#!/usr/bin/env python3
"""texpack.py <resources dir> <out dir>: PNG -> lossless WebP bytes under the same .png path. Needs Pillow with libimagequant + webp.
Windows Pillow wheels ship without libimagequant (GPL): there the palette gate is skipped (lossless only, larger jar).

GemRender's NativeImage.read hook decodes them (>= 0.1.25). Writes only files that pass the gates to <out>/<rel>; the rest ship unchanged.
Colour sheets >= LOSSY px: WebP q90, alpha exact, 4096 px 4.5 -> 1.5 MB. Else palette gate: 256-colour quantization kept iff alpha-premultiplied PSNR >= MIN_PSNR (and the PNG was not already a smaller palette).
WebP gate: size < MAX_RATIO of the original PNG, original >= MIN_BYTES.
"""
import io
import os
import shutil
import sys
from concurrent.futures import ThreadPoolExecutor

import numpy as np
from PIL import Image, features

MIN_PSNR = 40.0
MAX_RATIO = 0.9
MIN_BYTES = 4096
LOSSY = 1024
EXACT = ('_paint.png', '_orm.png')  # values, not colours
SKIP = {'pack.png', 'combinedassault_logo.png'}  # launchers read the logo without GemRender
FLAGS = 'textures/flag'  # FlagImages reads the PNG header itself
WORKERS = 8  # a 4096 px sheet costs ~0.5 GB
ROWS = 256


def premultiplied(rgba):
    a = rgba.astype(np.float64)
    return np.concatenate([a[..., :3] * (a[..., 3:] / 255.0), a[..., 3:]], -1)


def error(image, quant):
    a, b = np.asarray(image), np.asarray(quant)
    return sum(((premultiplied(a[y:y + ROWS]) - premultiplied(b[y:y + ROWS])) ** 2).sum() for y in range(0, len(a), ROWS)) / a.size


def webp(image, **mode):
    buf = io.BytesIO()
    image.save(buf, 'WEBP', method=6, exact=True, **(mode or dict(lossless=True, quality=100)))
    return buf.getvalue()


def palettized(image):
    quant = image.quantize(256, method=Image.Quantize.LIBIMAGEQUANT, dither=Image.Dither.NONE).convert('RGBA')
    mse = error(image, quant)
    psnr = 99.0 if mse == 0 else 10 * np.log10(255.0 ** 2 / mse)
    return quant if psnr >= MIN_PSNR else image


def convert(path, palette):
    raw = open(path, 'rb').read()
    if len(raw) < MIN_BYTES:
        return None
    image = Image.open(io.BytesIO(raw)).convert('RGBA')
    if min(image.size) >= LOSSY and not path.endswith(EXACT):
        out = webp(image, quality=90, alpha_quality=100, use_sharp_yuv=True)
    else:
        out = webp(palettized(image) if palette else image)
    return out if len(out) < len(raw) * MAX_RATIO else None


def main(src, out):
    if not features.check('webp'):
        sys.exit('Pillow lacks webp')
    palette = features.check('libimagequant')
    if not palette:
        if sys.platform != 'win32':
            sys.exit('Pillow lacks libimagequant')
        print('texpack: Pillow lacks libimagequant, lossless only')
    shutil.rmtree(out, ignore_errors=True)
    paths = sorted(os.path.join(r, n) for r, _, ns in os.walk(src) for n in ns
                   if n.endswith('.png') and n not in SKIP and FLAGS not in r.replace(os.sep, '/'))
    with ThreadPoolExecutor(min(WORKERS, os.cpu_count())) as pool:
        results = list(pool.map(lambda p: convert(p, palette), paths))
    before = after = converted = 0
    for path, data in zip(paths, results):
        size = os.path.getsize(path)
        before += size
        if data is None:
            after += size
            continue
        dest = os.path.join(out, os.path.relpath(path, src))
        os.makedirs(os.path.dirname(dest), exist_ok=True)
        open(dest, 'wb').write(data)
        after += len(data)
        converted += 1
    print('texpack: %d/%d converted, %.1f -> %.1f MB' % (converted, len(paths), before / 1e6, after / 1e6))


if __name__ == '__main__':
    main(sys.argv[1], sys.argv[2])

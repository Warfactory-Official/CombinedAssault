"""Hand-held items: pixel-faceted glb + atlas, first-person hand clips (wflib HandClip). mm, +Y up.

Item = {part name: Part}; clip track of a part = its name.
"""
import json
import math
import sys
from pathlib import Path

import numpy as np
from PIL import Image

sys.path.insert(0, str(Path(__file__).parent))
import glb

ASSETS = Path(__file__).parents[1] / 'src/main/resources/assets/combinedassault'
# dark -> light: cold shadows, warm lights
STEPS = np.array([(0.42, 0.39, 0.54), (0.55, 0.52, 0.66), (0.69, 0.67, 0.78), (0.83, 0.82, 0.88), (0.95, 0.95, 0.96),
                  (1.05, 1.04, 1.00), (1.15, 1.13, 1.04)])


# ---------- mesh
class Part:
    def __init__(self, pivot=(0, 0, 0), texel=8):
        self.pivot = np.array(pivot, float)
        self.texel = texel
        self.faces = []

    def face(self, pts, colour, paint=None, up=None):
        """Convex, counter-clockwise from outside."""
        p = np.array(pts, float)
        n = np.cross(p[1] - p[0], p[2] - p[0])
        n /= np.linalg.norm(n)
        up = np.array(up if up is not None else (0, 1, 0) if abs(n[1]) < 0.9 else (0, 0, -1), float)
        v = up - n * up.dot(n)
        v /= np.linalg.norm(v)
        u = np.cross(v, n)
        uv = np.stack([p @ u, p @ v], 1)
        uv -= uv.min(0)
        w, h = (max(1, round(s / self.texel)) for s in uv.max(0))
        level = np.full((h, w), 4 if abs(n[0]) > 0.7 else 5 if n[1] > 0.4 else 1 if n[1] < -0.4 else 3)
        y0, y1 = p[:, 1].min(), p[:, 1].max()
        if y1 - y0 > 100:
            level[int(h * 0.8):] -= 1
        if min(w, h) >= 3:
            level[0] += 1
        rgb = np.full((h, w, 3), colour, float)
        if paint:
            paint(rgb, level)
        tex = np.clip(rgb * STEPS[np.clip(level, 0, 6)], 0, 255).astype(np.uint8)
        self.faces.append((p, n, uv / np.maximum(uv.max(0), 1e-6), tex))

    def hull(self, rings, colour, paint=None):
        """Stack of equal-count rings, each counter-clockwise seen from the last one; both ends closed."""
        k = len(rings[0])
        for a, b in zip(rings, rings[1:]):
            for i in range(k):
                j = (i + 1) % k
                self.face([a[i], a[j], b[j], b[i]], colour)
        self.face(rings[0][::-1], colour, paint)
        self.face(rings[-1], colour, paint)

    def box(self, lo, hi, colour):
        (x0, y0, z0), (x1, y1, z1) = lo, hi
        ring = lambda y: [(x0, y, z1), (x1, y, z1), (x1, y, z0), (x0, y, z0)]
        self.hull([ring(y0), ring(y1)], colour)

    def prism(self, sections, colour, sides=6):
        """[(centre, axis, radius)]"""
        rings = []
        for c, axis, r in sections:
            axis = np.array(axis, float) / np.linalg.norm(axis)
            u = np.array((1.0, 0, 0))
            w = np.cross(axis, u)
            rings.append([np.array(c) + r * (u * math.cos(t) + w * math.sin(t))
                          for t in (2 * math.pi * (i + 0.5) / sides for i in range(sides))])
        self.hull(rings, colour)


def pack(every, side):
    faces = sorted((f for p in every.values() for f in p.faces), key=lambda f: (-f[3].shape[0], -f[3].shape[1]))
    sheet, place, x, y, shelf = np.zeros((side, side, 3), np.uint8), {}, 1, 1, 0
    seen = {}
    for f in faces:
        t = f[3]
        key = t.shape, t.tobytes()
        if key not in seen:
            h, w = t.shape[:2]
            if x + w + 1 > side:
                x, y, shelf = 1, y + shelf + 2, 0
            assert y + h + 1 <= side, 'atlas overflow'
            sheet[y - 1:y + h + 1, x - 1:x + w + 1] = np.pad(t, ((1, 1), (1, 1), (0, 0)), 'edge')
            seen[key] = x, y
            x, shelf = x + w + 2, max(shelf, h)
        place[id(f)] = seen[key]
    return sheet, place


def write_model(root, texture, name, every, sheet, place, rest=None):
    """rest: node -> (mm, rotation); a node not in it sits at its pivot. None => single part about its pivot."""
    side = sheet.shape[0]
    blob, views, accessors, meshes, nodes = b'', [], [], [], []

    def add(a, kind, target):
        nonlocal blob
        views.append({'buffer': 0, 'byteOffset': len(blob), 'byteLength': a.nbytes, 'target': target})
        acc = {'bufferView': len(views) - 1, 'componentType': 5126 if a.dtype == np.float32 else 5123, 'count': len(a), 'type': kind}
        if kind == 'VEC3':
            acc |= {'min': a.min(0).tolist(), 'max': a.max(0).tolist()}
        accessors.append(acc)
        blob += a.tobytes() + bytes(-a.nbytes % 4)
        return len(accessors) - 1

    for node, part in every.items():
        pos, nor, tex, idx = [], [], [], []
        for f in part.faces:
            p, n, uv, t = f
            x, y = place[id(f)]
            h, w = t.shape[:2]
            base = len(pos)
            pos += list((p - part.pivot) / 1000)
            nor += [n] * len(p)
            tex += [((x + a * w) / side, (y + (1 - b) * h) / side) for a, b in uv]
            for i in range(1, len(p) - 1):
                idx += [base, base + i, base + i + 1]
        f32 = lambda a: np.array(a, np.float32)
        meshes.append({'name': node, 'primitives': [{'attributes': {'POSITION': add(f32(pos), 'VEC3', 34962),
                       'NORMAL': add(f32(nor), 'VEC3', 34962), 'TEXCOORD_0': add(f32(tex), 'VEC2', 34962)},
                       'indices': add(np.array(idx, np.uint16), 'SCALAR', 34963), 'material': 0}]})
        at = (rest or {}).get(node, (part.pivot, np.eye(3)))
        nodes.append({'name': node, 'mesh': len(meshes) - 1} | ({'translation': (at[0] / 1000).tolist(),
                                                               'rotation': [float(c) for c in quat(at[1])]} if rest is not None else {}))
    doc = {'asset': {'version': '2.0'}, 'scene': 0, 'scenes': [{'nodes': list(range(len(nodes)))}], 'nodes': nodes, 'meshes': meshes,
           'materials': [{'name': texture, 'pbrMetallicRoughness': {'baseColorTexture': {'index': 0}, 'metallicFactor': 0, 'roughnessFactor': 1}}],
           'textures': [{'source': 0, 'sampler': 0}], 'samplers': [{'magFilter': 9728, 'minFilter': 9728, 'wrapS': 33071, 'wrapT': 33071}],
           'images': [{'name': texture, 'uri': f'../../textures/entity/{texture}.png',
                       'extras': {'resourceLocation': f'combinedassault:textures/entity/{texture}.png'}}],
           'accessors': accessors, 'bufferViews': views, 'buffers': [{}]}
    glb.write(root / f'models/item/{name}.glb', doc, blob)
    print(name, 'tris', sum(accessors[m['primitives'][0]['indices']]['count'] // 3 for m in meshes))


# ---------- pose maths
def rot(x=0, y=0, z=0):
    """deg, Ry Rx Rz"""
    x, y, z = map(math.radians, (x, y, z))
    a = np.array([[1, 0, 0], [0, math.cos(x), -math.sin(x)], [0, math.sin(x), math.cos(x)]])
    b = np.array([[math.cos(y), 0, math.sin(y)], [0, 1, 0], [-math.sin(y), 0, math.cos(y)]])
    c = np.array([[math.cos(z), -math.sin(z), 0], [math.sin(z), math.cos(z), 0], [0, 0, 1]])
    return b @ a @ c


def quat(m):
    k = np.array([[m[0, 0] - m[1, 1] - m[2, 2], 0, 0, 0], [m[0, 1] + m[1, 0], m[1, 1] - m[0, 0] - m[2, 2], 0, 0],
                  [m[0, 2] + m[2, 0], m[1, 2] + m[2, 1], m[2, 2] - m[0, 0] - m[1, 1], 0],
                  [m[2, 1] - m[1, 2], m[0, 2] - m[2, 0], m[1, 0] - m[0, 1], m.trace()]]) / 3
    v = np.linalg.eigh(k)[1][:, -1]
    return v if v[3] >= 0 else -v


def matrix(q):
    x, y, z, w = q / np.linalg.norm(q)
    return np.array([[1 - 2 * (y * y + z * z), 2 * (x * y - z * w), 2 * (x * z + y * w)],
                     [2 * (x * y + z * w), 1 - 2 * (x * x + z * z), 2 * (y * z - x * w)],
                     [2 * (x * z - y * w), 2 * (y * z + x * w), 1 - 2 * (x * x + y * y)]])


def hand(along, palm, left=False):
    """wflib ArmViewPose.handFrame"""
    y = np.array(along, float) / np.linalg.norm(along)
    x = np.array(palm, float) * (-1 if left else 1)
    x -= y * x.dot(y)
    x /= np.linalg.norm(x)
    return np.stack([x, y, np.cross(x, y)], 1)


# ---------- clips: view space m
FPS = 60


def sample(keys, t):
    """[(t, (pos, rotation))]: smoothstep between keys."""
    if t <= keys[0][0]:
        return keys[0][1]
    for (a, p), (b, q) in zip(keys, keys[1:]):
        if t <= b:
            s = (t - a) / (b - a)
            s = s * s * (3 - 2 * s)
            qa, qb = quat(p[1]), quat(q[1])
            qb = qb if qa @ qb >= 0 else -qb
            return np.array(p[0]) * (1 - s) + np.array(q[0]) * s, matrix(qa * (1 - s) + qb * s)
    return keys[-1][1]


def on(item, local, scale):
    """Item space (mm, rotation) -> view."""
    return item[0] + item[1] @ (np.array(local[0]) / 1000 * scale), item[1] @ local[1]


def write_clip(root, name, seconds, item, scale, right, left, props, cam=((0, (0, 0, 0)),), sway=None):
    """item: [(t, view pose)]; right, left: [(t, goal, held)], held = in item space; props: track -> [(t, item-space pose)]."""
    hands = {'right': right, 'left': left}
    out = {'fps': FPS, 'duration': seconds, **{k: [] for k in (*hands, *props, 'cam')}}
    row = lambda p, *extra: [round(float(c), 5) for c in (*p[0], *quat(p[1]), *extra)]
    for i in range(round(seconds * FPS) + 1):
        t = i / FPS
        c = sample(item, t)
        if sway:
            dp, dr = sway(t)
            c = c[0] + np.array(dp), c[1] @ rot(*dr)
        for side, keys in hands.items():
            out[side].append(row(sample([(k, on(c, goal, scale) if held else goal) for k, goal, held in keys], t)))
        for track, keys in props.items():
            out[track].append(row(on(c, sample(keys, t), scale), scale))
        ks = [(k, (np.array(v, float), np.eye(3))) for k, v in cam]
        out['cam'].append([round(float(v), 4) for v in sample(ks, t)[0]])
    # quaternion sign continuity: HandClip nlerps raw rows
    for k in (*hands, *props):
        for a, b in zip(out[k], out[k][1:]):
            if sum(x * y for x, y in zip(a[3:7], b[3:7])) < 0:
                b[3:7] = [-v for v in b[3:7]]
    (root / f'hands/{name}.json').write_text(json.dumps(out, separators=(',', ':')))


def write_item(root, name, every, side, rest):
    """Atlas, <name>.glb whole, <name>_<part>.glb per part when there are several."""
    for d in ('models/item', 'textures/entity', 'hands'):
        (root / d).mkdir(parents=True, exist_ok=True)
    atlas = pack(every, side)
    Image.fromarray(atlas[0]).save(root / f'textures/entity/{name}.png')
    write_model(root, name, name, every, *atlas, rest=rest)
    for part in every if len(every) > 1 else ():
        write_model(root, name, f'{name}_{part}', {part: every[part]}, *atlas)


def breathe(t):
    """Idle sway, period 4 s."""
    return (0, 0.004 * math.sin(math.pi * t / 2), 0), (0.7 * math.sin(math.pi * t / 2), 0, 0.8 * math.sin(math.pi * t / 2))

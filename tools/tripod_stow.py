"""Clip `stow` on the SPG-9 tripod models: legs folded back under the head, one bundle along Z. Rerunnable.

    python3 tools/tripod_stow.py            write the four models
"""
import sys
from pathlib import Path

import numpy as np

sys.path.insert(0, str(Path(__file__).resolve().parent))
import glb

MODELS = Path(__file__).resolve().parent.parent / ('src/main/resources/combinedassault_packs/combinedassault/assets/'
                                                  'combinedassault/models/emplacement')
FILES = ('spg9/spg9.glb', 'at_tripod/at_tripod_sit.glb', 'at_tripod/at_tripod_stand.glb', 'at_tripod/at_tripod_prone.glb')
# (leg, foot pad)
LEGS = (('SPG9 Tripod 00', 'SPG9 Tripod 05'), ('SPG9 Tripod 01', 'SPG9 Tripod 06'), ('SPG9 Tripod 02', 'SPG9 Tripod 08'))
PIN = 0.02
SECONDS = 0.6


def bounds(doc, node):
    lo, hi = np.full(3, np.inf), np.full(3, -np.inf)
    for p in doc['meshes'][node['mesh']]['primitives']:
        a = doc['accessors'][p['attributes']['POSITION']]
        lo, hi = np.minimum(lo, a['min']), np.maximum(hi, a['max'])
    t, s = np.array(node.get('translation', (0, 0, 0))), np.array(node.get('scale', (1, 1, 1)))
    return lo * s + t, hi * s + t


def arc(a, b):
    a, b = a / np.linalg.norm(a), b / np.linalg.norm(b)
    q = np.append(np.cross(a, b), 1 + a @ b)
    return q / np.linalg.norm(q)


def turn(q, v):
    return v + 2 * np.cross(q[:3], np.cross(q[:3], v) + q[3] * v)


def stow(path):
    doc, blob = glb.read(path)
    old = [a for a in doc.get('animations', []) if a['name'] == 'stow']
    if old:
        first = min(s[k] for s in old[0]['samplers'] for k in ('input', 'output'))
        view = doc['accessors'][first]['bufferView']
        blob = blob[:doc['bufferViews'][view]['byteOffset']]
        del doc['accessors'][first:], doc['bufferViews'][view:]
        doc['animations'] = [a for a in doc['animations'] if a['name'] != 'stow']
    blob = bytearray(blob)

    def accessor(rows, kind):
        blob.extend(b'\0' * (-len(blob) % 4))
        rows = np.asarray(rows, np.float32)
        doc['bufferViews'].append({'buffer': 0, 'byteOffset': len(blob), 'byteLength': rows.nbytes})
        blob.extend(rows.tobytes())
        entry = {'bufferView': len(doc['bufferViews']) - 1, 'componentType': 5126, 'count': len(rows), 'type': kind}
        if kind == 'SCALAR':
            entry.update(min=[float(rows.min())], max=[float(rows.max())])
        doc['accessors'].append(entry)
        return len(doc['accessors']) - 1

    index = {n.get('name'): i for i, n in enumerate(doc['nodes'])}
    clock = accessor([0, SECONDS], 'SCALAR')
    samplers, channels = [], []
    for leg, pad in LEGS:
        lo, hi = bounds(doc, doc['nodes'][index[leg]])
        foot = np.mean(bounds(doc, doc['nodes'][index[pad]]), 0)
        inner = np.where(np.abs(lo - foot) > np.abs(hi - foot), lo, hi)
        pin = np.array([inner[0] if abs(foot[0]) > PIN else 0, hi[1] - PIN, inner[2] - np.sign(inner[2] - foot[2]) * PIN])
        q = arc(foot - pin, np.array([0, 0, -1.0]))
        for name in (leg, pad):
            node = doc['nodes'][index[name]]
            t = np.array(node.get('translation', (0, 0, 0)), float)
            for path_, rows, kind in (('rotation', [(0, 0, 0, 1), q], 'VEC4'),
                                      ('translation', [t, pin + turn(q, t - pin)], 'VEC3')):
                channels.append({'sampler': len(samplers), 'target': {'node': index[name], 'path': path_}})
                samplers.append({'input': clock, 'output': accessor(rows, kind), 'interpolation': 'LINEAR'})
        print(path.name, leg, 'pin', np.round(pin, 3), 'length', round(float(np.linalg.norm(foot - pin)), 3))
    doc.setdefault('animations', []).append({'name': 'stow', 'samplers': samplers, 'channels': channels})
    glb.write(path, doc, blob)


for f in FILES:
    stow(MODELS / f)

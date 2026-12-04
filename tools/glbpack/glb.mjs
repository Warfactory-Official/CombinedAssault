const MAGIC = 0x46546c67;
const JSON_CHUNK = 0x4e4f534a;
const BIN_CHUNK = 0x004e4942;
const ALLOWED_REQUIRED = new Set(['KHR_mesh_quantization', 'EXT_meshopt_compression']);

export function chunks(buf) {
  if (buf.readUInt32LE(0) !== MAGIC) throw new Error('not a glb');
  const jl = buf.readUInt32LE(12);
  if (buf.readUInt32LE(16) !== JSON_CHUNK) throw new Error('first chunk is not JSON');
  const json = JSON.parse(buf.toString('utf8', 20, 20 + jl));
  let bin = null;
  if (20 + jl < buf.length) {
    if (buf.readUInt32LE(24 + jl) !== BIN_CHUNK) throw new Error('second chunk is not BIN');
    bin = buf.subarray(28 + jl, 28 + jl + buf.readUInt32LE(20 + jl));
  }
  return { json, bin };
}

export function assemble({ json, bin }) {
  const j = Buffer.from(JSON.stringify(json), 'utf8');
  const jp = Buffer.concat([j, Buffer.alloc((4 - (j.length % 4)) % 4, 0x20)]);
  const parts = [Buffer.alloc(20), jp];
  if (bin) {
    const head = Buffer.alloc(8);
    head.writeUInt32LE(bin.length, 0);
    head.writeUInt32LE(BIN_CHUNK, 4);
    parts.push(head, bin);
  }
  const out = Buffer.concat(parts);
  out.writeUInt32LE(MAGIC, 0);
  out.writeUInt32LE(2, 4);
  out.writeUInt32LE(out.length, 8);
  out.writeUInt32LE(jp.length, 12);
  out.writeUInt32LE(JSON_CHUNK, 16);
  return out;
}

const INDEXED_EXTRAS = ['images', 'scenes', 'animations'];

/** gltfpack -ke drops extras outside nodes / materials / meshes; -tr puts a placeholder data: uri on images without one; alphaMode BLEND dropped when baseColor alpha is 1. */
export function restoreExtras(from, to) {
  if (from.extras) to.extras = from.extras;
  if (from.asset?.extras) to.asset.extras = from.asset.extras;
  for (const key of INDEXED_EXTRAS) {
    (from[key] ?? []).forEach((e, i) => {
      if (e.extras && to[key]?.[i]) to[key][i].extras = e.extras;
    });
  }
  (from.materials ?? []).forEach((m, i) => {
    if (m.alphaMode) to.materials[i].alphaMode = m.alphaMode;
    if (m.alphaCutoff !== undefined) to.materials[i].alphaCutoff = m.alphaCutoff;
  });
  (from.images ?? []).forEach((image, i) => {
    if (image.uri === undefined) delete to.images[i].uri;
    if (image.mimeType) to.images[i].mimeType = image.mimeType;
  });
}

const SHAPES = new Set(['collider', 'hit', 'hit_surface']);
const GET = { 5121: ['getUint8', 1], 5123: ['getUint16', 2], 5125: ['getUint32', 4], 5126: ['getFloat32', 4] };

function read(json, bin, index, width) {
  const a = json.accessors[index];
  if (a.sparse || a.bufferView === undefined || a.normalized) throw new Error(`accessor ${index}: sparse / bufferless / normalized`);
  const [get, size] = GET[a.componentType];
  const v = json.bufferViews[a.bufferView];
  const stride = v.byteStride ?? width * size;
  const view = new DataView(bin.buffer, bin.byteOffset + (v.byteOffset ?? 0) + (a.byteOffset ?? 0));
  const out = a.componentType === 5126 ? new Float32Array(a.count * width) : new Uint32Array(a.count * width);
  for (let i = 0; i < a.count; i++) {
    for (let c = 0; c < width; c++) out[i * width + c] = view[get](i * stride + c * size, true);
  }
  return out;
}

/** Shape nodes (collider / hit): gltfpack -vpf 16 moves vertices ~1e-4 => ConvexHull planarity fails. Original positions + indices restored, uncompressed. */
export function restoreShapes(from, fromBin, packed) {
  const to = packed.json;
  const node = new Map(to.nodes.map((n, i) => [n.name, n]));
  const material = new Map((to.materials ?? []).map((m, i) => [m.name, i]));
  const target = to.buffers.findIndex((b) => b.uri === undefined && !b.extensions);
  const parts = [packed.bin];
  let length = packed.bin.length;
  const append = (data, kind) => {
    const pad = (4 - (length % 4)) % 4;
    parts.push(Buffer.alloc(pad), Buffer.from(data.buffer, data.byteOffset, data.byteLength));
    to.bufferViews.push({ buffer: target, byteOffset: length + pad, byteLength: data.byteLength, target: kind });
    length += pad + data.byteLength;
    return to.bufferViews.length - 1;
  };
  for (const n of from.nodes ?? []) {
    if (!SHAPES.has(n.extras?.combinedassaultRole) || n.mesh === undefined) continue;
    const mesh = from.meshes[n.mesh];
    const primitives = mesh.primitives.map((p) => {
      const pos = read(from, fromBin, p.attributes.POSITION, 3);
      const min = [Infinity, Infinity, Infinity];
      const max = [-Infinity, -Infinity, -Infinity];
      pos.forEach((v, i) => {
        min[i % 3] = Math.min(min[i % 3], v);
        max[i % 3] = Math.max(max[i % 3], v);
      });
      to.accessors.push({ bufferView: append(pos, 34962), componentType: 5126, count: pos.length / 3, type: 'VEC3', min, max });
      const out = { attributes: { POSITION: to.accessors.length - 1 }, mode: p.mode };
      if (p.indices !== undefined) {
        const idx = read(from, fromBin, p.indices, 1);
        to.accessors.push({ bufferView: append(idx, 34963), componentType: 5125, count: idx.length, type: 'SCALAR' });
        out.indices = to.accessors.length - 1;
      }
      if (p.material !== undefined) {
        const m = material.get(from.materials[p.material].name);
        if (m === undefined) throw new Error(`shape ${n.name}: material ${from.materials[p.material].name} not kept`);
        out.material = m;
      }
      return out;
    });
    to.meshes.push({ name: mesh.name, primitives, extras: mesh.extras });
    node.get(n.name).mesh = to.meshes.length - 1;
  }
  packed.bin = Buffer.concat(parts);
  to.buffers[target].byteLength = packed.bin.length;
}

/** gltfpack shares a primitive identical across nodes and moves such a node's other primitives onto new unnamed children. Folded back: node list as raw. Before restoreShapes. */
export function refold(from, to) {
  const raw = new Map((from.nodes ?? []).map((n) => [n.name, n]));
  const unnamed = (g, n) => (n.children ?? []).filter((c) => !g.nodes[c].name);
  const folded = new Set();
  for (const n of to.nodes ?? []) {
    const source = n.name ? raw.get(n.name) : undefined;
    if (!source || unnamed(from, source).length) continue;
    const split = unnamed(to, n).filter((c) => Object.keys(to.nodes[c]).join() === 'mesh');
    if (!split.length) continue;
    const meshes = [n.mesh, ...split.map((c) => to.nodes[c].mesh)].filter((m) => m !== undefined).map((m) => to.meshes[m]);
    to.meshes.push({ ...meshes[0], primitives: meshes.flatMap((m) => m.primitives) });
    n.mesh = to.meshes.length - 1;
    n.children = n.children.filter((c) => !split.includes(c));
    if (!n.children.length) delete n.children;
    split.forEach((c) => folded.add(c));
  }
  if (!folded.size) return;
  const index = new Map();
  to.nodes = to.nodes.filter((_, i) => {
    if (folded.has(i)) return false;
    index.set(i, index.size);
    return true;
  });
  const moved = (list) => list.map((i) => index.get(i));
  for (const n of to.nodes) if (n.children) n.children = moved(n.children);
  for (const s of to.scenes ?? []) if (s.nodes) s.nodes = moved(s.nodes);
  for (const s of to.skins ?? []) {
    s.joints = moved(s.joints);
    if (s.skeleton !== undefined) s.skeleton = index.get(s.skeleton);
  }
  for (const a of to.animations ?? []) {
    for (const c of a.channels) if (c.target.node !== undefined) c.target.node = index.get(c.target.node);
  }
}

function local(n) {
  if (n.matrix) return n.matrix;
  const [x, y, z, w] = n.rotation ?? [0, 0, 0, 1];
  const [sx, sy, sz] = n.scale ?? [1, 1, 1];
  const [tx, ty, tz] = n.translation ?? [0, 0, 0];
  return [
    (1 - 2 * (y * y + z * z)) * sx, 2 * (x * y + z * w) * sx, 2 * (x * z - y * w) * sx, 0,
    2 * (x * y - z * w) * sy, (1 - 2 * (x * x + z * z)) * sy, 2 * (y * z + x * w) * sy, 0,
    2 * (x * z + y * w) * sz, 2 * (y * z - x * w) * sz, (1 - 2 * (x * x + y * y)) * sz, 0,
    tx, ty, tz, 1,
  ];
}

const close = (a, b) => a.every((v, i) => Math.abs(v - b[i]) <= 1e-5 * Math.max(1, Math.abs(v)));
const same = (a, b) => JSON.stringify(a) === JSON.stringify(b);

function named(json) {
  const nodes = json.nodes ?? [];
  const parent = new Map();
  nodes.forEach((n, i) => (n.children ?? []).forEach((c) => parent.set(c, i)));
  const out = new Map();
  nodes.forEach((n, i) => {
    if (!n.name) return;
    let p = parent.get(i);
    while (p !== undefined && !nodes[p].name) p = parent.get(p);
    const mesh = n.mesh === undefined ? null : json.meshes[n.mesh];
    out.set(n.name, {
      parent: p === undefined ? null : nodes[p].name,
      hasMesh: mesh !== null && mesh.primitives.length > 0,
      skinned: n.skin !== undefined,
      matrix: local(n),
      extras: n.extras ?? null,
    });
  });
  return out;
}

/** Per animation: longest sampler input; gltfpack collapses constant clips to one key (duration 0). */
export function durations(json) {
  return (json.animations ?? []).map((a) => Math.max(0, ...a.samplers.map((s) => json.accessors[s.input].max?.[0] ?? 0)));
}

/** gltfpack collapses constant clips to one key (duration 0): reason, else null. Coincident / degenerate triangles are dropped on purpose. */
export function lossy(a, b) {
  const da = durations(a);
  const db = durations(b);
  return da.every((d, i) => Math.abs(d - db[i]) < 1e-6) ? null : 'clip duration collapses';
}

export function verify(a, b) {
  const bad = [];
  const required = (b.extensionsRequired ?? []).filter((e) => !ALLOWED_REQUIRED.has(e) && !(a.extensionsRequired ?? []).includes(e));
  if (required.length) bad.push(`new required extensions ${required}`);
  const na = named(a);
  const nb = named(b);
  for (const [name, x] of na) {
    const y = nb.get(name);
    if (!y) bad.push(`node ${name} dropped`);
    else if (x.parent !== y.parent) bad.push(`node ${name} parent ${x.parent} -> ${y.parent}`);
    else if (x.hasMesh !== y.hasMesh || x.skinned !== y.skinned) bad.push(`node ${name} mesh/skin changed`);
    else if (!close(x.matrix, y.matrix)) bad.push(`node ${name} transform changed`);
    else if (!same(x.extras, y.extras)) bad.push(`node ${name} extras changed`);
  }
  for (const name of nb.keys()) if (!na.has(name)) bad.push(`node ${name} added`);
  const count = (g) => (g.nodes ?? []).length;
  if (count(a) !== count(b)) bad.push(`node count ${count(a)} -> ${count(b)}`);
  if ((a.skins ?? []).length !== (b.skins ?? []).length) bad.push('skin count changed');
  const names = (g, k) => (g[k] ?? []).map((e) => e.name ?? null);
  if (!same(names(a, 'animations'), names(b, 'animations'))) bad.push('animation names changed');
  const channels = (g) => (g.animations ?? []).map((x) => x.channels.length);
  if (!same(channels(a), channels(b))) bad.push('animation channel counts changed');
  if (!same(names(a, 'materials'), names(b, 'materials'))) bad.push('material names changed');
  const uris = (g) => (g.images ?? []).map((i) => i.uri ?? null);
  if (!same(uris(a), uris(b))) bad.push('image uris changed');
  if (!same(a.extras ?? null, b.extras ?? null)) bad.push('root extras changed');
  if (!same(a.asset?.extras ?? null, b.asset?.extras ?? null)) bad.push('asset extras changed');
  for (const key of INDEXED_EXTRAS) {
    if (!same((a[key] ?? []).map((e) => e.extras ?? null), (b[key] ?? []).map((e) => e.extras ?? null))) bad.push(`${key} extras changed`);
  }
  const looks = (g) => (g.materials ?? []).map((m) => [m.alphaMode ?? 'OPAQUE', !!m.doubleSided]);
  if (!same(looks(a), looks(b))) bad.push('material alphaMode / doubleSided changed');
  const matExtras = (g) => (g.materials ?? []).map((m) => m.extras ?? null);
  if (!same(matExtras(a), matExtras(b))) bad.push('material extras changed');
  return bad;
}

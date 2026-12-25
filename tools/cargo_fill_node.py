#!/usr/bin/env python3
"""Add or move a cargo_fill box in a .glb: JSON chunk only, every other chunk byte-identical.

cargo_fill_node.py <model.glb> <node name> <parent node> --centre X Y Z --size X Y Z   (model frame, blocks)
"""
import argparse
import json
import struct
import sys

JSON_CHUNK = 0x4E4F534A


def chunks(data):
    magic, version, length = struct.unpack_from("<4sII", data)
    if magic != b"glTF" or version != 2 or length != len(data):
        sys.exit("not a whole glTF 2 binary")
    at = 12
    while at < len(data):
        size, kind = struct.unpack_from("<II", data, at)
        yield kind, data[at + 8:at + 8 + size]
        at += 8 + size


def assemble(parts):
    body = b"".join(struct.pack("<II", len(payload), kind) + payload for kind, payload in parts)
    return struct.pack("<4sII", b"glTF", 2, 12 + len(body)) + body


def one(nodes, name):
    found = [i for i, node in enumerate(nodes) if node.get("name") == name]
    if len(found) > 1:
        sys.exit("node name %s is not unique" % name)
    return found[0] if found else None


def offset(nodes, at):
    """Model-frame position of node at, whose chain must only translate."""
    total = [0.0, 0.0, 0.0]
    while at is not None:
        node = nodes[at]
        if "matrix" in node or node.get("rotation", [0, 0, 0, 1]) != [0, 0, 0, 1] or node.get("scale", [1, 1, 1]) != [1, 1, 1]:
            sys.exit("parent chain node %s rotates or scales" % node.get("name"))
        total = [a + b for a, b in zip(total, node.get("translation", [0, 0, 0]))]
        at = next((i for i, other in enumerate(nodes) if at in other.get("children", ())), None)
    return total


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("model")
    parser.add_argument("name")
    parser.add_argument("parent")
    parser.add_argument("--centre", type=float, nargs=3, required=True)
    parser.add_argument("--size", type=float, nargs=3, required=True)
    args = parser.parse_args()
    if min(args.size) <= 0:
        sys.exit("size must be > 0")
    with open(args.model, "rb") as file:
        parts = list(chunks(file.read()))
    if not parts or parts[0][0] != JSON_CHUNK:
        sys.exit("first chunk is not JSON")
    doc = json.loads(parts[0][1])
    nodes = doc["nodes"]
    parent = one(nodes, args.parent)
    if parent is None:
        sys.exit("no node " + args.parent)
    at = one(nodes, args.name)
    if at is None:
        at = len(nodes)
        nodes.append({"name": args.name})
    elif nodes[at].get("extras", {}).get("combinedassaultRole") != "cargo_fill" or nodes[at].get("children"):
        sys.exit("node %s exists and is not a cargo_fill box" % args.name)
    for node in nodes:
        if at in node.get("children", ()):
            node["children"].remove(at)
            if not node["children"]:
                del node["children"]
    nodes[parent].setdefault("children", []).append(at)
    origin = offset(nodes, parent)
    nodes[at] = {"name": args.name, "translation": [round(c - o, 4) for c, o in zip(args.centre, origin)],
                 "scale": args.size, "extras": {"combinedassaultRole": "cargo_fill", "gemrenderHidden": True}}
    text = json.dumps(doc, separators=(",", ":"), ensure_ascii=False).encode()
    out = assemble([(JSON_CHUNK, text + b" " * (-len(text) % 4))] + parts[1:])
    if list(chunks(out))[1:] != parts[1:]:
        sys.exit("binary chunk changed; nothing written")
    with open(args.model, "wb") as file:
        file.write(out)


if __name__ == "__main__":
    main()

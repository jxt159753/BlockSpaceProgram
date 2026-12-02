"""Regenerate tank and interstage shroud assets and fairing paint with Python 3.10+."""

from pathlib import Path
import json
import math
import struct
import zlib


ROOT = Path(__file__).resolve().parents[2] / "src/main/resources/assets/blockspaceprogram"
SIDES = ("north", "east", "south", "west")
SQUARE = [(0, 0), (1, 0), (1, 1), (0, 1)]
EPS = 1e-7
THICKNESS = 1 / 16


def write(path, content):
    path = ROOT / path
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(content + "\n", encoding="utf-8", newline="\n")


def model(path, data):
    write(path + ".json", json.dumps(data, indent=2))


def texture(name, pixel):
    def chunk(kind, data):
        return struct.pack(">I", len(data)) + kind + data + struct.pack(">I", zlib.crc32(kind + data))

    size = 64
    pixels = bytearray()
    for z in range(size):
        pixels.append(0)
        for x in range(size):
            value = int(pixel((x + 0.5) / size, (z + 0.5) / size))
            pixels.extend((value, value, value, 255))
    header = struct.pack(">IIBBBBB", size, size, 8, 6, 0, 0, 0)
    path = ROOT / f"textures/block/{name}.png"
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_bytes(b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", header) + chunk(b"IDAT", zlib.compress(pixels)) + chunk(b"IEND", b""))


def brushed(x, z):
    return 2 * math.cos(math.tau * x) + 4 * math.sin(math.tau * z * 23) + 2 * math.sin(math.tau * z * 7)


def composite(x, z):
    # Periodic diagonal twill with a finer cross-weave and no border.
    return (213 + 6 * math.cos(math.tau * (6 * x + 6 * z))
            + 3 * math.cos(math.tau * (12 * x - 12 * z))
            + 2 * math.cos(math.tau * 24 * x) * math.cos(math.tau * 24 * z))


def plate(x, z):
    radius = math.hypot(x - 0.5, z - 0.5)
    ring = any(abs(radius - center) < 0.012 for center in (0.11, 0.23, 0.39))
    return (88 if ring else 137) + brushed(x, z)


def circle(mask):
    cx = 1 if mask & 2 else 0 if mask & 8 else 0.5
    cz = 1 if mask & 4 else 0 if mask & 1 else 0.5
    return cx, cz, 1 if mask.bit_count() == 2 else 0.5


def dot(a, b):
    return sum(x * y for x, y in zip(a, b))


def mix(a, b, amount):
    return tuple(x + (y - x) * amount for x, y in zip(a, b))


def section(profile):
    if profile is None:
        return SQUARE
    cx, cz, radius = profile
    polygon = SQUARE
    limit = radius * math.cos(math.pi / 32)
    for step in range(32):
        angle = math.tau * (step + 0.5) / 32
        normal = math.cos(angle), math.sin(angle)
        edge = limit + dot(normal, (cx, cz))
        clipped = []
        for a, b in zip(polygon, polygon[1:] + polygon[:1]):
            da, db = dot(a, normal) - edge, dot(b, normal) - edge
            if da <= EPS:
                clipped.append(a)
            if (da < -EPS and db > EPS) or (da > EPS and db < -EPS):
                clipped.append(mix(a, b, da / (da - db)))
        polygon = clipped
    points = [tuple(round(coord, 7) for coord in point) for point in polygon]
    return [point for index, point in enumerate(points) if point != points[index - 1]]


def boundary(a, b):
    for axis, coord, side in ((0, 0, "west"), (0, 1, "east"), (1, 0, "north"), (1, 1, "south")):
        if a[axis] == coord and b[axis] == coord:
            return side
    return None


def edge_segments(points, mask, curved):
    connections = {side for i, side in enumerate(SIDES) if mask & (1 << i)}
    edges = [(a, b, boundary(a, b)) for a, b in zip(points, points[1:] + points[:1])]
    for i, (_, _, side) in enumerate(edges):
        if side in connections:
            edges = edges[i + 1:] + edges[:i + 1]
            break
    visible = [(a, b, side, math.dist(a, b)) for a, b, side in edges if side not in connections]
    if not visible:
        return
    length = sum(edge[3] for edge in visible)
    scale = max(1, round(length)) / length if curved else 1
    u = 0
    for a, b, side, width in visible:
        du = width * scale
        offset = u % 1 if curved else 0
        if offset + du > 1 + EPS:
            corner = mix(a, b, (1 - offset) / du)
            yield a, corner, side, offset, 1
            yield corner, b, side, 0, offset + du - 1
        else:
            yield a, b, side, offset, min(1, offset + du)
        u += du
        if abs(u - round(u)) < EPS:
            u = round(u)


def outward(a, b):
    return b[1] - a[1], a[0] - b[0]


def unit(vector):
    length = math.hypot(*vector)
    return tuple(value / length for value in vector)


class Obj:
    def __init__(self):
        self.lines = ["mtllib fuel_tank.mtl"]
        self.indices = {prefix: {} for prefix in ("v", "vt", "vn")}
        self.material = None

    def group(self, name):
        self.lines.append(f"g {name}")

    def vertex_index(self, prefix, vector):
        coords = tuple(round(value, 7) for value in vector)
        indices = self.indices[prefix]
        if coords not in indices:
            indices[coords] = len(indices) + 1
            self.lines.append(prefix + " " + " ".join(f"{value:.7g}" for value in coords))
        return indices[coords]

    def face(self, positions, uvs, normals, material):
        if material != self.material:
            self.lines.append(f"usemtl {material}")
            self.material = material
        vertices = []
        for vertex in zip(positions, uvs, normals):
            vertices.append("/".join(str(self.vertex_index(prefix, vector)) for prefix, vector in zip(self.indices, vertex)))
        self.lines.append("f " + " ".join(vertices))


def wall_normals(a, b, side, profile):
    if profile and side is None:
        cx, cz, _ = profile
        na, nb = (unit((x - cx, z - cz)) for x, z in (a, b))
    else:
        na = nb = unit(outward(a, b))
    return [(x, 0, z) for x, z in (na, na, nb, nb)]


def wall(obj, a, b, low, high, u1, u2, normals, material):
    verts = [(x, y, z) for (x, z), y in ((a, low), (a, high), (b, high), (b, low))]
    uv = [(u1, 1 - low), (u1, 1 - high), (u2, 1 - high), (u2, 1 - low)]
    obj.face(verts, uv, normals, material)


def walls(obj, segments, profile, bands, paint):
    lo, hi = (0.125 if bands & 2 else 0), (0.875 if bands & 1 else 1)
    strips = [(lo, hi, paint)]
    if bands & 2:
        strips.insert(0, (0, lo, "band"))
    if bands & 1:
        strips.append((hi, 1, "band"))
    for a, b, side, u1, u2 in segments:
        normals = wall_normals(a, b, side, profile)
        for low, high, material in strips:
            wall(obj, a, b, low, high, u1, u2, normals, material)


def cap(obj, points, profile, top, material):
    def uv(x, z):
        if profile is None:
            return x, z
        cx, cz, radius = profile
        return 0.5 + (x - cx) / (2 * radius), 0.5 + (z - cz) / (2 * radius)

    center = tuple(sum(values) / len(points) for values in zip(*points))
    facets = [points] if len(points) == 4 else [
        [center, *points[i:i + 2], points[(i + 2) % len(points)]] if i + 1 < len(points)
        else [center, points[i], points[0]] for i in range(0, len(points), 2)
    ]
    for facet in facets:
        if top:
            facet = facet[::-1]
        obj.face([(x, int(top), z) for x, z in facet], [uv(x, z) for x, z in facet],
                 [(0, 1 if top else -1, 0)] * len(facet), material)


def inset(point, mask, profile):
    if profile:
        cx, cz, radius = profile
        return mix((cx, cz), point, 1 - THICKNESS / radius)
    x, z = point
    if x == 0 and not mask & 8:
        x += THICKNESS
    if x == 1 and not mask & 2:
        x -= THICKNESS
    if z == 0 and not mask & 1:
        z += THICKNESS
    if z == 1 and not mask & 4:
        z -= THICKNESS
    return x, z


def shroud(obj, segments, profile, mask, key):
    # Share the tank's outer section. Inset only the cavity wall so adjacent panels meet at the seam.
    panels = [(a, b, inset(a, mask, profile), inset(b, mask, profile), side, u1, u2)
              for a, b, side, u1, u2 in segments]
    obj.group(f"shroud_wall_{key}")
    for a, b, inner_a, inner_b, side, u1, u2 in panels:
        normals = wall_normals(a, b, side, profile)
        wall(obj, a, b, 0, 1, u1, u2, normals, "paint")
        inward = [(-x, -y, -z) for x, y, z in reversed(normals)]
        wall(obj, inner_b, inner_a, 0, 1, u2, u1, inward, "inner")
    for side in ("up", "down"):
        obj.group(f"shroud_rim_{key}_{side}")
        top = side == "up"
        for a, b, inner_a, inner_b, _, u1, u2 in panels:
            points = (a, inner_a, inner_b, b)
            uv = ((u1, 0), (u1, THICKNESS), (u2, THICKNESS), (u2, 0))
            if not top:
                points, uv = points[::-1], uv[::-1]
            obj.face([(x, int(top), z) for x, z in points], uv, [(0, 1 if top else -1, 0)] * 4, "inner")


def tank_item(name, textures, paint):
    elements = []
    for low, high, material in ((0, 2, "band"), (2, 14, paint), (14, 16, "band")):
        faces = {side: {"texture": f"#{material}"} for side in SIDES}
        if low == 0:
            faces["down"] = {"texture": "#cap"}
        if high == 16:
            faces["up"] = {"texture": "#cap"}
        elements.append({"from": [0, low, 0], "to": [16, high, 16], "faces": faces})
    model(f"models/item/{name}", {"parent": "minecraft:block/block", "textures": textures, "elements": elements})


def build():
    textures = {name: f"blockspaceprogram:block/fuel_tank_{name}"
                for name in ("paint", "band", "cap", "marked_paint", "marked_cap", "inner")}
    texture("fuel_tank_paint", lambda x, z: 216 + brushed(x, z))
    texture("fuel_tank_band", lambda x, z: 76 + brushed(x, z))
    texture("fuel_tank_rim", lambda x, z: 241 + brushed(x, z))
    texture("fuel_tank_cap", plate)
    texture("fuel_tank_marked_paint", lambda x, z: (73 if abs(z - 0.5) < 1 / 64 else 216) + brushed(x, z))
    texture("fuel_tank_marked_cap", lambda x, z: 53 + brushed(x, z)
            if abs(math.hypot(x - 0.5, z - 0.5) - 0.30) < 0.019 else plate(x, z))
    texture("fuel_tank_inner", lambda x, z: 51 + brushed(x, z))
    texture("fairing_panel", composite)
    write("models/block/fuel_tank.mtl", "\n\n".join(
        f"newmtl {name}\nmap_Kd {sprite}" + ("\nneoforge_TintIndex 0" if name in ("paint", "marked_paint") else "")
        for name, sprite in textures.items()))

    obj = Obj()
    rounded_masks = [mask for mask in range(16) if mask.bit_count() <= 2 and mask not in (5, 10)]
    profiles = {0: None, **{16 | mask: circle(mask) for mask in rounded_masks}}
    # The model data selects wall groups by horizontal mask and end bands, and caps by footprint.
    for profile_id, profile in profiles.items():
        points = section(profile)
        masks = (profile_id & 15,) if profile else range(16)
        for mask in masks:
            segments = list(edge_segments(points, mask, profile is not None))
            if segments:
                key = f"{profile_id | mask:x}"
                for bands in range(4):
                    obj.group(f"wall_{key}_{bands}")
                    walls(obj, segments, profile, bands, "paint")
                    obj.group(f"wall_{key}_{bands}_marked")
                    walls(obj, segments, profile, bands, "marked_paint")
                shroud(obj, segments, profile, mask, key)
        for side in ("up", "down"):
            obj.group(f"cap_{profile_id:x}_{side}")
            cap(obj, points, profile, side == "up", "cap")
            obj.group(f"cap_{profile_id:x}_{side}_marked")
            cap(obj, points, profile, side == "up", "marked_cap")
    write("models/block/fuel_tank.obj", "\n".join(obj.lines))
    model("models/block/fuel_tank", {
        "parent": "minecraft:block/block",
        "loader": "blockspaceprogram:fuel_tank",
        "model": "blockspaceprogram:models/block/fuel_tank.obj",
        "emissive_ambient": False,
        "textures": {"particle": textures["paint"]},
    })
    for name in ("fuel_tank", "separator_tank", "interstage_shroud"):
        model(f"blockstates/{name}", {"variants": {"": {"model": "blockspaceprogram:block/fuel_tank"}}})
    tank_textures = {name: textures[name] for name in ("paint", "band", "cap")}
    tank_item("fuel_tank", {"particle": textures["paint"], **tank_textures}, "paint")
    tank_item("separator_tank", {"particle": textures["paint"], **tank_textures,
                               "marked_paint": textures["marked_paint"]}, "marked_paint")
    item = Obj()
    shroud(item, list(edge_segments(SQUARE, 0, False)), None, 0, "0")
    write("models/block/interstage_shroud_item.obj", "\n".join(item.lines))
    model("models/item/interstage_shroud", {
        "parent": "minecraft:block/block",
        "loader": "neoforge:obj",
        "model": "blockspaceprogram:models/block/interstage_shroud_item.obj",
        "emissive_ambient": False,
        "textures": {"particle": textures["paint"]},
    })


if __name__ == "__main__":
    build()

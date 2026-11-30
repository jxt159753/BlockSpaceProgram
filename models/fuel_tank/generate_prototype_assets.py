"""Generate the two comparable block model sets and their original textures."""

import json
import math
from pathlib import Path
import struct
import sys
import zlib


MOD = "bsp_fuel_tank"
ROOT = Path(sys.argv[1]) / "assets" / MOD
SIDES = ("north", "east", "south", "west")
DIRECTIONS = (*SIDES, "up", "down")
NORMALS = dict(zip(SIDES, ((0, -1), (1, 0), (0, 1), (-1, 0))))
SQUARE = [(0, 0), (1, 0), (1, 1), (0, 1)]
EPS = 1e-7


def write(path, content):
    path = ROOT / path
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(content + "\n", encoding="utf-8")


def model(path, data):
    write(path + ".json", json.dumps(data, separators=(",", ":")))


def texture(name, size, pixel):
    def chunk(kind, data):
        return struct.pack(">I", len(data)) + kind + data + struct.pack(">I", zlib.crc32(kind + data))

    rgba = b"".join(b"\0" + bytes(channel for x in range(size) for channel in pixel(
        (x + 0.5) / size, (z + 0.5) / size)) for z in range(size))
    header = struct.pack(">IIBBBBB", size, size, 8, 6, 0, 0, 0)
    path = ROOT / f"textures/block/{name}.png"
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_bytes(b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", header) + chunk(b"IDAT", zlib.compress(rgba)) + chunk(b"IEND", b""))


def gray(value, alpha=255):
    return (int(value),) * 3 + (alpha,)


def brushed(x, z):
    return 2 * math.cos(math.tau * x) + 4 * math.sin(math.tau * z * 23) + 2 * math.sin(math.tau * z * 7)


def plates(x, z, marked=False):
    radius = math.hypot(x - 0.5, z - 0.5)
    ring = any(abs(radius - center) < 0.012 for center in (0.11, 0.23, 0.39))
    return gray(59 if marked and abs(z - 0.5) < 0.028 else (88 if ring else 137) + brushed(x, z))


def circle(shape, mask):
    neighbors = mask.bit_count()
    if shape == "square" or neighbors >= 3 or mask in (5, 10):
        return None
    cx = 1 if mask & 2 else 0 if mask & 8 else 0.5
    cz = 1 if mask & 4 else 0 if mask & 1 else 0.5
    return cx, cz, 1 if neighbors == 2 else 0.5


def dot(a, b):
    return a[0] * b[0] + a[1] * b[1]


def mix(a, b, amount):
    return tuple(x + (y - x) * amount for x, y in zip(a, b))


def section(profile, method):
    if profile is None:
        return SQUARE
    cx, cz, radius = profile
    count = 16 if method == "json" else 32
    phase = 0 if method == "json" else 0.5
    limit = radius if method == "json" else radius * math.cos(math.pi / count)
    polygon = SQUARE
    for step in range(count):
        angle = math.tau * (step + phase) / count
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
    for index, coord, name in ((0, 0, "west"), (0, 1, "east"), (1, 0, "north"), (1, 1, "south")):
        if a[index] == coord and b[index] == coord:
            return name
    return None


def edge_segments(points, connections, curved):
    edges = [(a, b, boundary(a, b)) for a, b in zip(points, points[1:] + points[:1])]
    for index, (_, _, face) in enumerate(edges):
        if face in connections:
            edges = edges[index + 1:] + edges[:index + 1]
            break
    visible = [(a, b, face, math.dist(a, b)) for a, b, face in edges if face not in connections]
    length = sum(edge[3] for edge in visible)
    stretch = max(1, round(length)) / length if curved else 1
    u = 0
    for a, b, face, width in visible:
        du = width * stretch
        start = 0
        offset = u % 1 if curved else 0
        while offset + du - start > 1 + EPS:
            stop = start + 1 - offset
            yield mix(a, b, start / du), mix(a, b, stop / du), face, offset, 1
            start, offset = stop, 0
        if du - start > EPS:
            yield mix(a, b, start / du), b, face, offset, min(1, offset + du - start)
        u += du
        if abs(u - round(u)) < EPS:
            u = round(u)


def outward(a, b):
    return b[1] - a[1], a[0] - b[0]


def unit(vector):
    length = math.hypot(*vector)
    return tuple(value / length for value in vector)


def json_wall(a, b, boundary_face, u1, u2, low, high, material):
    normal = outward(a, b)
    face = max(SIDES, key=lambda side: dot(normal, NORMALS[side]))
    base = NORMALS[face]
    turn = math.degrees(math.atan2(base[1] * normal[0] - base[0] * normal[1], dot(base, normal)))
    angle = round(turn / 22.5) * 22.5
    if abs(turn - angle) > 0.001:
        raise ValueError(f"Non-vanilla element rotation: {turn}")
    x, z = mix(a, b, 0.5)
    half = math.dist(a, b) / 2
    dx, dz = (half, 0) if face in ("north", "south") else (0, half)
    element = {
        "from": [16 * (x - dx), 16 * low, 16 * (z - dz)],
        "to": [16 * (x + dx), 16 * high, 16 * (z + dz)],
        "faces": {face: {"texture": f"#{material}", "uv": [16 * u1, 16 * (1 - high), 16 * u2, 16 * (1 - low)]}},
    }
    if material == "paint":
        element["faces"][face]["tintindex"] = 0
    if boundary_face:
        element["faces"][face]["cullface"] = boundary_face
    if angle:
        element["rotation"] = {"angle": angle, "axis": "y", "origin": [16 * x, 8, 16 * z]}
    return element


def block_model(elements, cutout=False, cap="cap"):
    result = {
        "parent": "minecraft:block/block",
        "textures": {key: f"{MOD}:block/{value}" for key, value in (
            ("particle", "paint"), ("paint", "paint"), ("band", "band"), ("cap", cap))},
        "elements": elements,
    }
    if cutout:
        result["render_type"] = "minecraft:cutout"
    return result


class Obj:
    def __init__(self):
        self.lines = ["mtllib tank.mtl"]
        self.vertices = 0
        self.material = None

    def face(self, positions, coordinates, normals, material):
        if material != self.material:
            self.lines.append(f"usemtl {material}")
            self.material = material
        for prefix, vectors in (("v", positions), ("vt", coordinates), ("vn", normals)):
            self.lines.extend(prefix + " " + " ".join(f"{value:.8f}" for value in vector) for vector in vectors)
        indices = range(self.vertices + 1, self.vertices + len(positions) + 1)
        self.lines.append("f " + " ".join(f"{i}/{i}/{i}" for i in indices))
        self.vertices += len(positions)

    def wall(self, a, b, boundary_face, u1, u2, low, high, material, profile):
        if profile and boundary_face is None:
            cx, cz, _ = profile
            na, nb = (unit((point[0] - cx, point[1] - cz)) for point in (a, b))
        else:
            na = nb = unit(outward(a, b))
        verts = [(x, y, z) for (x, z), y in ((a, low), (a, high), (b, high), (b, low))]
        uv = [(u1, 1 - low), (u1, 1 - high), (u2, 1 - high), (u2, 1 - low)]
        self.face(verts, uv, [(n[0], 0, n[1]) for n in (na, na, nb, nb)], material)

    def write(self, name):
        write(f"models/block/{name}.obj", "\n".join(self.lines))
        model(f"models/block/{name}", {
            "parent": "minecraft:block/block",
            "loader": "neoforge:obj",
            "model": f"{MOD}:models/block/{name}.obj",
            "automatic_culling": True,
            "shade_quads": True,
            "flip_v": False,
            "textures": {"particle": f"{MOD}:block/paint"},
        })


def walls(method, points, profile, connections, top, bottom, marker=None):
    parts = [] if method == "json" else Obj()
    for a, b, face, u1, u2 in edge_segments(points, connections, profile is not None):
        lo, hi = (0.125 if bottom else 0), (0.875 if top else 1)
        bands = [(lo, hi, "paint")]
        if marker in SIDES and marker == max(SIDES, key=lambda side: dot(outward(a, b), NORMALS[side])):
            bands = [(lo, 15 / 32, "paint"), (15 / 32, 17 / 32, "seam"), (17 / 32, hi, "paint")]
        if bottom:
            bands.insert(0, (0, lo, "band"))
        if top:
            bands.append((hi, 1, "band"))
        for low, high, material in bands:
            if method == "json":
                parts.append(json_wall(a, b, face, u1, u2, low, high, material))
            else:
                parts.wall(a, b, face, u1, u2, low, high, material, profile)
    return parts


def cap_uv(x, z, profile):
    if profile is None:
        return x, z
    cx, cz, radius = profile
    return 0.5 + (x - cx) / (2 * radius), 0.5 + (z - cz) / (2 * radius)


def json_cap(face):
    y = 16 if face == "up" else 0
    return {"from": [0, y, 0], "to": [16, y, 16],
            "faces": {face: {"texture": "#cap", "uv": [0, 0, 16, 16] if face == "up" else [0, 16, 16, 0],
                             "cullface": face}}}


def add_cap(shape, method, side, points, profile, marked):
    if method == "json":
        shape.append(json_cap(side))
        return
    y = 1 if side == "up" else 0
    normal = (0, 1 if y else -1, 0)
    center = tuple(sum(values) / len(points) for values in zip(*points))
    facets = [points] if len(points) == 4 else [
        [center, points[i], points[(i + 1) % len(points)], points[(i + 2) % len(points)]]
        if i + 1 < len(points) else [center, points[i], points[0]]
        for i in range(0, len(points), 2)
    ]
    for quad in facets:
        if y:
            quad = list(reversed(quad))
        shape.face([(x, y, z) for x, z in quad], [cap_uv(x, z, profile) for x, z in quad],
                   [normal] * len(quad), "marked_cap" if marked else "cap")


def masked_cap(name, points, profile):
    def pixel(x, z):
        for a, b in zip(points, points[1:] + points[:1]):
            if dot(outward(a, b), (x - a[0], z - a[1])) > EPS:
                return 0, 0, 0, 0
        return plates(*cap_uv(x, z, profile))
    texture(name, 128, pixel)


def variant(condition):
    return ",".join(f"{key}={str(value).lower()}" for key, value in condition.items())


def tank_model(method, name, points, profile, connected, top, bottom, cap_texture, marker):
    geometry = walls(method, points, profile, connected, top, bottom, marker)
    if top:
        add_cap(geometry, method, "up", points, profile, marker == "up")
    if bottom:
        add_cap(geometry, method, "down", points, profile, marker == "down")
    if method == "json":
        model("models/block/" + name, block_model(geometry, cutout=cap_texture != "cap", cap=cap_texture))
    elif geometry.vertices:
        geometry.write(name)
    else:
        model("models/block/" + name, block_model([]))


def build():
    texture("paint", 64, lambda x, z: gray(216 + brushed(x, z)))
    texture("band", 64, lambda x, z: gray(76 + brushed(x, z)))
    texture("seam", 64, lambda x, z: gray(42 + brushed(x, z)))
    texture("cap", 64, plates)
    texture("marked_cap", 64, lambda x, z: plates(x, z, True))
    write("models/block/tank.mtl", "\n\n".join(
        f"newmtl {name}\nmap_Kd {MOD}:block/{name}" + ("\nneoforge_TintIndex 0" if name == "paint" else "")
        for name in ("paint", "band", "cap", "seam", "marked_cap")))
    item_walls = walls("json", SQUARE, None, set(), True, True)
    model("models/block/tank_item", block_model([*item_walls, json_cap("up"), json_cap("down")]))

    blockstates = {name: {} for name in ("json_tank", "fuel_tank", "separator_tank")}
    generated = set()
    for method, tank in (("json", "json_tank"), ("obj", "fuel_tank")):
        for shape in ("square", "rounded"):
            for mask in range(16):
                condition = {"shape": shape, **{side: bool(mask & (1 << i)) for i, side in enumerate(SIDES)}}
                connections = {side for side in SIDES if condition[side]}
                profile = circle(shape, mask)
                points = section(profile, method)
                cap_texture = "cap"
                if method == "json" and profile:
                    cap_texture = f"cap_round_{mask:x}"
                    masked_cap(cap_texture, points, profile)
                normals = {max(SIDES, key=lambda side: dot(outward(a, b), NORMALS[side]))
                           for a, b, _, _, _ in edge_segments(points, connections, profile is not None)}
                for top in (False, True):
                    for bottom in (False, True):
                        base = f"{method}_{'flat' if profile is None else 'round'}_{mask:x}_{int(top)}{int(bottom)}"
                        parts = condition | {"up": not top, "down": not bottom}
                        if base not in generated:
                            tank_model(method, base, points, profile, connections, top, bottom, cap_texture, None)
                            generated.add(base)
                        blockstates[tank][variant(parts)] = {"model": f"{MOD}:block/{base}"}
                        if method == "obj":
                            visible_markers = normals | ({"up"} if top else set()) | ({"down"} if bottom else set())
                            for face in DIRECTIONS:
                                marked = base
                                if face in visible_markers:
                                    marked = f"{base}_{face}"
                                    if marked not in generated:
                                        tank_model(method, marked, points, profile, connections, top, bottom, cap_texture, face)
                                        generated.add(marked)
                                blockstates["separator_tank"][variant(parts | {"facing": face})] = {"model": f"{MOD}:block/{marked}"}

    # Partial variant keys share one baked model across all 16 BlockColor values.
    for tank, variants in blockstates.items():
        model("blockstates/" + tank, {"variants": variants})
        model("models/item/" + tank, {"parent": f"{MOD}:block/tank_item"})


if __name__ == "__main__":
    build()

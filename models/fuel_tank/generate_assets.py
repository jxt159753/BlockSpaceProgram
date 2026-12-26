"""Regenerate fuel and separator tank assets with Python 3.10+."""

from pathlib import Path
import json
import math
import struct
import zlib


ROOT = Path(__file__).resolve().parents[2] / "src/main/resources/assets/blockspaceprogram"
SIDES = ("north", "east", "south", "west")
SQUARE = [(0, 0), (1, 0), (1, 1), (0, 1)]
EPS = 1e-7
IVORY = (238, 224, 202)
RED = (202, 53, 47)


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
            value = pixel((x + 0.5) / size, (z + 0.5) / size)
            rgb = value if isinstance(value, tuple) else (int(value),) * 3
            pixels.extend((*rgb, 255))
    header = struct.pack(">IIBBBBB", size, size, 8, 6, 0, 0, 0)
    path = ROOT / f"textures/block/{name}.png"
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_bytes(b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", header) + chunk(b"IDAT", zlib.compress(pixels)) + chunk(b"IEND", b""))


def brushed(x, z):
    return 2 * math.cos(math.tau * x) + 4 * math.sin(math.tau * z * 23) + 2 * math.sin(math.tau * z * 7)


def plate(x, z):
    # Adjacent caps form one bolted deck, including the caps on smooth shells.
    u, v = int(x * 64), int(z * 64)
    edge = min(u, v, 63 - u, 63 - v)
    if edge < 3:
        return (89, 180, 151)[edge] + brushed(x, z)
    along = u if edge == min(v, 63 - v) else v
    if 5 <= edge < 8 and 6 <= along % 16 <= 8:
        return 95 if edge < 7 else 200
    return 155 + brushed(x, z)


def split_band(x, z, base):
    # The contact plate keeps its warning colours under all hull paint.
    distance = int(abs(z - 0.5) * 64)
    if distance > 6:
        return base(x, z)
    if distance < 2 or distance == 6:
        return 46 + brushed(x, z)
    return IVORY if (int(x * 64) + distance) % 16 < 6 else RED


def paint(x, z):
    return 216 + brushed(x, z)


def clamp(x, z):
    # The outside eighth of the wall wraps around the actual separation plane.
    u, v = int(x * 64), int(z * 64) % 8
    if v in (0, 7):
        return (44, 38, 47)
    return IVORY if (u + v) % 16 < 6 else RED


def curved_clamp(x, z):
    # Each half of the rounded contact runs from the tangent to the edge.
    # Keep a red plate across the middle instead of mirroring the dark seam.
    depth = int(z * 64)
    if depth < 23:
        return (183, 49, 42) if depth < 19 else (116, 32, 36)
    if depth >= 57:
        return (44, 38, 47)
    return IVORY if (int(x * 64) + depth // 4) % 16 < 6 else RED


def cut_uv(point, cut):
    """Coordinates along the marked edge and inwards from the grid plane."""
    x, z = point
    return {"north": (x, z), "east": (z, 1 - x), "south": (1 - x, 1 - z), "west": (1 - z, x)}[cut]


def contact_section(points, cut):
    # Two neighboring cells can share a cylinder. If its surface stops half
    # a block short of the cut, extend a flat mounting shoe to the actual joint.
    if min(cut_uv(point, cut)[1] for point in points) < EPS:
        return points
    outline = []
    for a, b in zip(points, points[1:] + points[:1]):
        ua, _ = cut_uv(a, cut)
        ub, _ = cut_uv(b, cut)
        keep_a, keep_b = abs(ua - 0.5) >= 0.25, abs(ub - 0.5) >= 0.25
        if keep_a:
            outline.append(a)
        if keep_a != keep_b:
            u = ua if keep_a else ub
            outline.append({"north": (u, 0), "east": (1, u), "south": (1 - u, 1), "west": (0, 1 - u)}[cut])
    return outline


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
    # Flat sides of a mounting shoe lie inside the cell.
    return "shoe" if a[0] == b[0] or a[1] == b[1] else None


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


def side_cut(obj, a, b, side, profile, cut):
    # Wrap the clamp over the outer eighth of either adjacent wall. Split existing
    # segments at the inner edge; no overlay, intersecting surfaces or dye tint.
    ua, da = cut_uv(a, cut)
    ub, db = cut_uv(b, cut)
    normals = wall_normals(a, b, side, profile)
    # Only a flat end has room for a face plate. On a curved end carry
    # the striped edge around the whole arc so it reads in side view.
    if side == cut:
        wall(obj, a, b, 0, 1, ua, ub, normals, "marked_paint")
    else:
        material = "clamp"
        if side is None:
            da, db = da * 8, db * 8
            material = "curved_clamp"
        verts = [(x, y, z) for (x, z), y in ((a, 0), (a, 1), (b, 1), (b, 0))]
        obj.face(verts, [(0, da), (1, da), (1, db), (0, db)], normals, material)


def walls(obj, segments, profile, bands, cut=None):
    if cut in SIDES:
        # Every profile must reach the start of its clamp, including half cylinders.
        nearest = min(cut_uv(point, cut)[1] for a, b, *_ in segments for point in (a, b))
        assert abs(nearest) < EPS, (profile, cut, nearest)
    lo, hi = (0.125 if bands & 2 else 0), (0.875 if bands & 1 else 1)
    strips = [(lo, hi, "paint")]
    if bands & 2:
        strips.insert(0, (0, lo, "clamp" if cut == "down" else "band"))
    if bands & 1:
        strips.append((hi, 1, "clamp" if cut == "up" else "band"))
    for a, b, side, u1, u2 in segments:
        if cut in SIDES:
            da, db = cut_uv(a, cut)[1], cut_uv(b, cut)[1]
            if min(da, db) < 0.125 - EPS:
                if max(da, db) <= 0.125 + EPS:
                    side_cut(obj, a, b, side, profile, cut)
                    continue
                fraction = (0.125 - da) / (db - da)
                split = mix(a, b, fraction)
                middle = u1 + fraction * (u2 - u1)
                if da < db:
                    side_cut(obj, a, split, side, profile, cut)
                    a, u1 = split, middle
                else:
                    side_cut(obj, split, b, side, profile, cut)
                    b, u2 = split, middle
        normals = wall_normals(a, b, side, profile)
        for low, high, material in strips:
            wall(obj, a, b, low, high, u1, u2, normals, "band" if side == "shoe" else material)


def cap(obj, points, profile, top, material, cut=None):
    def uv(x, z):
        if cut:
            return cut_uv((x, z), cut)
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


def tank_item(name, textures):
    elements = []
    upper = "clamp" if "clamp" in textures else "band"
    for low, high, material in ((0, 2, "band"), (2, 14, "paint"), (14, 16, upper)):
        faces = {side: {"texture": f"#{material}"} for side in SIDES}
        if low == 0:
            faces["down"] = {"texture": "#cap"}
        if high == 16:
            faces["up"] = {"texture": "#marked_cap" if "marked_cap" in textures else "#cap"}
        elements.append({"from": [0, low, 0], "to": [16, high, 16], "faces": faces})
    model(f"models/item/{name}", {"parent": "minecraft:block/block", "textures": textures, "elements": elements})


def build():
    textures = {name: f"blockspaceprogram:block/fuel_tank_{name}"
                for name in ("paint", "band", "cap", "marked_paint", "marked_cap", "clamp", "curved_clamp", "edge_cap")}
    texture("fuel_tank_paint", paint)
    texture("fuel_tank_band", lambda x, z: 76 + brushed(x, z))
    texture("fuel_tank_rim", lambda x, z: 241 + brushed(x, z))
    texture("fuel_tank_cap", plate)
    texture("fuel_tank_marked_paint", lambda x, z: split_band(x, z, paint))
    texture("fuel_tank_marked_cap", lambda x, z: split_band(x, z, plate))
    texture("fuel_tank_clamp", clamp)
    texture("fuel_tank_curved_clamp", curved_clamp)
    # Smooth shells tile in four-metre intervals. Keep the narrow rim free of dark borders.
    texture("fuel_tank_smooth_clamp", lambda x, z: IVORY if int(64 * (x + z)) % 4 < 2 else RED)
    texture("fuel_tank_edge_cap", lambda x, z: clamp(x, z) if z < 0.125 else plate(x, z))
    write("models/block/fuel_tank.mtl", "\n\n".join(
        f"newmtl {name}\nmap_Kd {sprite}" + ("\nneoforge_TintIndex 0" if name == "paint" else "")
        for name, sprite in textures.items()))

    obj = Obj()
    rounded_masks = [mask for mask in range(16) if mask.bit_count() <= 2 and mask not in (5, 10)]
    profiles = {0: None, **{16 | mask: circle(mask) for mask in rounded_masks}}
    # The model data selects wall groups by horizontal mask and end bands, and caps by footprint.
    for profile_id, profile in profiles.items():
        points = section(profile)
        contacts = {cut: contact_section(points, cut) for cut in SIDES}
        masks = (profile_id & 15,) if profile else range(16)
        for mask in masks:
            segments = list(edge_segments(points, mask, profile is not None))
            if segments:
                key = f"{profile_id | mask:x}"
                for bands in range(4):
                    obj.group(f"wall_{key}_{bands}")
                    walls(obj, segments, profile, bands)
                    # A separator never connects through its marked face.
                    cuts = [side for i, side in enumerate(SIDES) if not mask & (1 << i)]
                    if bands & 1:
                        cuts.append("up")
                    if bands & 2:
                        cuts.append("down")
                    for cut in cuts:
                        obj.group(f"wall_{key}_{bands}_{cut}")
                        outline = contacts.get(cut, points)
                        exposed = segments if outline is points else list(edge_segments(outline, mask, True))
                        walls(obj, exposed, profile, bands, cut)
        for side in ("up", "down"):
            obj.group(f"cap_{profile_id:x}_{side}")
            cap(obj, points, profile, side == "up", "cap")
            obj.group(f"cap_{profile_id:x}_{side}_marked")
            cap(obj, points, profile, side == "up", "marked_cap")
            for cut in SIDES:
                obj.group(f"cap_{profile_id:x}_{side}_{cut}")
                cap(obj, contacts[cut], profile, side == "up", "edge_cap", cut)
    write("models/block/fuel_tank.obj", "\n".join(obj.lines))
    model("models/block/fuel_tank", {
        "parent": "minecraft:block/block",
        "loader": "blockspaceprogram:fuel_tank",
        "model": "blockspaceprogram:models/block/fuel_tank.obj",
        "emissive_ambient": False,
        "textures": {"particle": textures["paint"]},
    })
    for name in ("fuel_tank", "separator_tank"):
        model(f"blockstates/{name}", {"variants": {"": {"model": "blockspaceprogram:block/fuel_tank"}}})
    tank_textures = {name: textures[name] for name in ("paint", "band", "cap")}
    tank_item("fuel_tank", {"particle": textures["paint"], **tank_textures})
    tank_item("separator_tank", {"particle": textures["paint"], **tank_textures,
                                "marked_cap": textures["marked_cap"], "clamp": textures["clamp"]})


if __name__ == "__main__":
    build()

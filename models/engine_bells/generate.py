"""Generate the opt-in bell-engine models, pixel textures, and trial templates."""

from dataclasses import dataclass
import json
from math import cos, pi, radians, sin, sqrt, tan, tau
from pathlib import Path
import random
import struct
import sys
import zlib


MOD = "blockspaceprogram"
BASE = Path(__file__).resolve().parents[2] / "src/main/resources"
MATERIALS = {
    "alloy": (105, 112, 119),
    "steel": (78, 89, 96),
    "rim": (150, 145, 135),
    "copper": (160, 96, 62),
    "graphite": (54, 57, 66),
    "liner": (68, 60, 58),
    "throat": (88, 59, 44),
}


def subtract(a, b):
    return tuple(x - y for x, y in zip(a, b))


def cross(a, b):
    return (a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0])


def unit(v):
    length = sqrt(sum(x * x for x in v))
    return tuple(x / length for x in v)


def lerp(a, b, fraction):
    return tuple(x + (y - x) * fraction for x, y in zip(a, b))


@dataclass(frozen=True)
class Vertex:
    position: tuple
    uv: tuple
    normal: tuple

    def between(self, other, fraction):
        return Vertex(lerp(self.position, other.position, fraction), lerp(self.uv, other.uv, fraction),
                      lerp(self.normal, other.normal, fraction))


class Mesh:
    def __init__(self, center_x, center_z):
        self.center_x = center_x
        self.center_z = center_z
        self.faces = []

    def face(self, material, *vertices):
        self.faces.append((material, vertices))

    def ring(self, y, radius, slope, v, sides, inside=False):
        ring = []
        sign = -1 if inside else 1
        for i in range(sides + 1):
            angle = tau * i / sides
            x, z = cos(angle), sin(angle)
            ring.append(Vertex((self.center_x + radius * x, y, self.center_z + radius * z),
                               (i / sides, v), unit((sign * x, sign * slope, sign * z))))
        return ring

    def join(self, first, second, material, reverse=False):
        for i in range(len(first) - 1):
            face = (first[i], first[i + 1], second[i + 1], second[i])
            self.face(material, *(face[::-1] if reverse else face))

    def disk(self, y, radius, sides, material, up):
        normal = (0, 1 if up else -1, 0)
        center = Vertex((self.center_x, y, self.center_z), (.5, .5), normal)
        points = [Vertex(v.position, (.5 + .5 * cos(tau * i / sides), .5 + .5 * sin(tau * i / sides)), normal)
                  for i, v in enumerate(self.ring(y, radius, 0, 0, sides))]
        for i in range(0, sides, 2):
            rim = points[i:i + 3]
            self.face(material, center, *(rim[::-1] if up else rim))

    def cylinder(self, top, bottom, radius, sides, material):
        self.join(self.ring(top, radius, 0, 0, sides), self.ring(bottom, radius, 0, 1, sides), material)
        self.disk(top, radius, sides, material, up=True)
        self.disk(bottom, radius, sides, material, up=False)

    def lip(self, y, bore, outer, sides, material):
        def band(radius, v):
            return [Vertex(vertex.position, vertex.uv, (0, -1, 0))
                    for vertex in self.ring(y, radius, 0, v, sides)]

        self.join(band(bore, 0), band(outer, 1), material, reverse=True)

    def pipe(self, points, radius, material, sides=6):
        rings = []
        for i, center in enumerate(points):
            tangent = unit(subtract(points[min(i + 1, len(points) - 1)], points[max(0, i - 1)]))
            right = unit(cross((0, 0, 1), tangent))
            forward = cross(tangent, right)
            ring = []
            for j in range(sides + 1):
                angle = tau * j / sides
                normal = tuple(x * cos(angle) + y * sin(angle) for x, y in zip(right, forward))
                position = tuple(x + radius * n for x, n in zip(center, normal))
                ring.append(Vertex(position, (j / sides, i / (len(points) - 1)), normal))
            rings.append(ring)
        for a, b in zip(rings, rings[1:]):
            self.join(a, b, material)
        ring = rings[-1]
        tip = Vertex(points[-1], (.5, .5), tangent)
        for a, b in zip(ring, ring[1:]):
            self.face(material, tip, Vertex(a.position, a.uv, tangent), Vertex(b.position, b.uv, tangent))

    def write(self, path, size, cell=(0, 0, 0)):
        positions, uvs, normals = {}, {}, {}

        def index(values, entry):
            key = tuple(round(value, 7) for value in entry)
            return values.setdefault(key, len(values) + 1)

        lines = []
        current = None
        for material, face in self.faces:
            if material != current:
                lines.append(f"usemtl {material}")
                current = material
            indices = []
            for vertex in face:
                position = tuple((p - lower) / axis for p, lower, axis in zip(vertex.position, cell, size))
                assert all(-1e-7 <= value <= 1 + 1e-7 for value in position), (path.name, position)
                # The display renderer stretches each axis independently. Store the normal before that transform.
                normal = unit(tuple(n * axis for n, axis in zip(vertex.normal, size)))
                v = index(positions, position)
                vt = index(uvs, vertex.uv)
                vn = index(normals, normal)
                indices.append(f"{v}/{vt}/{vn}")
            lines.append("f " + " ".join(indices))
        attributes = [f"{kind} " + " ".join(f"{x:.7f}" for x in entry)
                      for kind, values in (("v", positions), ("vt", uvs), ("vn", normals)) for entry in values]
        write_text(path, "\n".join(["mtllib engine_bells.mtl", *attributes, *lines]) + "\n")
        return len(positions), 4 * len(self.faces)


def bell_profile(length, throat, bore, throat_angle):
    """Quadratic Bezier in axial distance and radius, with prescribed endpoint tangents."""
    start, end = tan(radians(throat_angle)), tan(radians(8))
    axial_control = (bore - throat - end * length) / (start - end)
    assert 0 < axial_control < length
    radius_control = throat + start * axial_control

    def sample(axial_fraction):
        distance = length * axial_fraction
        t = distance / (axial_control + sqrt(axial_control ** 2 + (length - 2 * axial_control) * distance))
        u = 1 - t
        radius = u * u * throat + 2 * u * t * radius_control + t * t * bore
        slope = (u * (radius_control - throat) + t * (bore - radius_control)) / (
            u * axial_control + t * (length - axial_control))
        return length - distance, radius, slope

    return sample


def add_bell(mesh, length, bore, throat, angle, *, vacuum=False, compact=False, shell_scale=1):
    sample = bell_profile(length, throat, bore, angle)
    sides = 24
    wall = (0.020 if vacuum else 0.031) * bore * shell_scale
    # An upper reinforcement band and a raised rolled edge both follow the bell profile.
    stations = ((0, 0), (.18, 0), (.24, 0), (.26, .036), (.30, .036), (.32, 0),
                (.55, 0), (.78, 0), (.975, 0), (.984, .030), (1, .030))
    inner = (0, .24, .55, .78, 1)
    if compact:
        stations = ((0, 0), (.18, 0), (.26, .036), (.32, .036), (.36, 0), (.68, 0), (.975, 0), (1, .030))
        inner = (0, .18, .68, 1)
    if vacuum:
        stations = sorted((*stations, (1 / 3, 0)))
    previous = None
    start = 0
    for t, ridge in stations:
        y, radius, slope = sample(t)
        ring = mesh.ring(y, radius + wall + ridge * bore * shell_scale, slope, t, sides)
        if previous is not None:
            material = "rim" if .26 <= t <= (.36 if compact else .32) or t >= .984 else "alloy"
            if vacuum and start >= 1 / 3 and material != "rim":
                material = "graphite"
            mesh.join(previous, ring, material)
        previous = ring
        start = t

    previous = None
    for t in inner:
        y, radius, slope = sample(t)
        ring = mesh.ring(y, radius, slope, t, sides, inside=True)
        if previous is not None:
            mesh.join(previous, ring, "throat" if t <= .24 else "liner", reverse=True)
        previous = ring
    mesh.lip(0, bore, bore + wall + .030 * bore * shell_scale, sides, "rim")
    mesh.disk(length, throat + wall, sides, "throat", up=False)
    return sample


@dataclass(frozen=True)
class Engine:
    name: str
    english: str
    chinese: str
    size: tuple
    diameter: float
    length: float
    angle: int
    thrust: int
    vacuum_isp: int
    sea_level_isp: int
    mass: int


ENGINES = (
    Engine("small_engine", "Small Engine", "小型发动机", (1, 1, 1), .8, .53, 45, 12000, 320, 250, 25),
    Engine("sea_level_engine", "Sea Level Engine", "海平面发动机", (1, 2, 1), .85, 1.05, 30, 45000, 300, 275, 70),
    Engine("medium_engine", "Medium Engine", "中型发动机", (2, 3, 2), 1.8, 2.05, 30, 150000, 310, 280, 280),
    Engine("vacuum_engine", "Vacuum Engine", "真空发动机", (3, 3, 3), 2.8, 2.25, 30, 70000, 390, 150, 160),
    Engine("large_engine", "Large Engine", "大型发动机", (3, 2, 3), 2 * sqrt(5.0625 / pi), 1.32, 48, 80000, 350, 235, 220),
)


def finished_engine(engine):
    width, height, depth = engine.size
    cx, cz = width / 2, depth / 2
    length, diameter = engine.length, engine.diameter
    bore = diameter / 2
    mesh = Mesh(cx, cz)
    profile = add_bell(mesh, length, bore, diameter * .11, engine.angle,
                       vacuum=engine.name == "vacuum_engine", compact=engine.name == "small_engine")
    head = height - length

    def y(fraction):
        return length + head * fraction

    mesh.cylinder(y(.21), y(0), diameter * .127, 16, "steel")
    mesh.cylinder(y(.68), y(.16), diameter * .15, 16, "copper")
    mesh.cylinder(y(.90), y(.66), diameter * .168, 16, "rim")
    mesh.cylinder(height, y(.88), min(width * .46, diameter * .36), 16, "steel")

    px, pz = cx + diameter * .30, cz + diameter * .075
    pump = Mesh(px, pz)
    pump.cylinder(y(.82), y(.28), diameter * .079, 8, "steel")
    pump.cylinder(y(.62), y(.53), diameter * .09, 8, "rim")
    mesh.faces.extend(pump.faces)
    for side, material in ((1, "alloy"), (-1, "copper")):
        z = cz + side * diameter * .114
        offset = .045 if side > 0 else -.045
        mesh.pipe(((px, y(.76), pz + diameter * offset), (px, y(.84), z),
                   (cx + diameter * .115, y(.84), z), (cx + diameter * .079, y(.70), z)),
                  diameter * .025, material)

    # The exhaust hugs the asymmetric side of the bell and stops above its outlet.
    exhaust = [(px, y(.38), pz), (px + diameter * .025, y(.11), cz)]
    for t in (.40, .74):
        py, radius, _ = profile(t)
        exhaust.append((min(cx + radius + diameter * .06, width - diameter * .035), py, cz))
    mesh.pipe(exhaust, diameter * .025, "graphite")
    return mesh


def clip(face, axis, edge, sign):
    result = []
    for a, b in zip(face, (*face[1:], face[0])):
        da, db = sign * (a.position[axis] - edge), sign * (b.position[axis] - edge)
        if da >= 0:
            result.append(a)
        if da * db < 0:
            result.append(a.between(b, da / (da - db)))
    return result


def modular_piece(mesh, x, z):
    piece = Mesh(x + .5, z + .5)
    for material, face in mesh.faces:
        for axis, edge, sign in ((0, x, 1), (0, x + 1, -1), (2, z, 1), (2, z + 1, -1)):
            if face:
                face = clip(face, axis, edge, sign)
        if len(face) < 3:
            continue
        # The OBJ loader accepts triangles and quads. Only a clipped polygon with >4 corners needs a fan.
        polygons = [face] if len(face) <= 4 else [(face[0], a, b) for a, b in zip(face[1:], face[2:])]
        for poly in polygons:
            if any(sum(n * n for n in cross(subtract(a.position, poly[0].position),
                                            subtract(b.position, poly[0].position))) > 1e-18
                   for a, b in zip(poly[1:], poly[2:])):
                piece.face(material, *poly)
    return piece


def write_text(path, content):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(content, encoding="utf-8", newline="\n")


def write_json(path, data):
    write_text(path, json.dumps(data, indent=2, ensure_ascii=False) + "\n")


def model(assets, name, obj, **settings):
    write_json(assets / "models" / (name + ".json"), {
        "loader": "neoforge:obj", "model": f"{MOD}:models/{obj}.obj",
        "automatic_culling": False, "emissive_ambient": False,
        "textures": {"particle": f"{MOD}:block/engine_bells/alloy"},
        **settings,
    })


def texture(path, material, rgb):
    size = 32
    rng = random.Random(material)
    rows = []
    for y in range(size):
        row = bytearray([0])
        for x in range(size):
            mark = (x % 4 == 0) * -15 + (x % 4 == 1) * 8 if material == "copper" else 0
            if material == "alloy":
                mark += (y in (1, 14, 27)) * 13 - (y in (2, 15, 28)) * 12
            if material == "graphite":
                mark += (x % 8 == 0) * -9 + (y // 4 % 2) * 4
            if material == "rim":
                mark += (y % 4 == 1) * 17 - (y % 4 == 3) * 14
            if material in ("liner", "throat"):
                mark += (x % 4 == 0) * -9 + (x // 4 % 2) * 5
            grain = rng.randint(-5, 5)
            row.extend(max(0, min(255, channel + mark + grain)) for channel in rgb)
        rows.append(row)

    def chunk(kind, data):
        return struct.pack(">I", len(data)) + kind + data + struct.pack(">I", zlib.crc32(kind + data))

    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_bytes(b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">2I5B", size, size, 8, 2, 0, 0, 0))
                     + chunk(b"IDAT", zlib.compress(b"".join(rows))) + chunk(b"IEND", b""))


def generate(out):
    assets, data = out / "assets" / MOD, out / "data" / MOD
    for name, rgb in MATERIALS.items():
        texture(assets / "textures/block/engine_bells" / (name + ".png"), name, rgb)
    library = "\n".join(f"newmtl {name}\nmap_Kd {MOD}:block/engine_bells/{name}\n" for name in MATERIALS)
    for prefix in ("part", "block"):
        write_text(assets / "models" / prefix / "engine_bells/engine_bells.mtl", library)

    english, chinese = (json.loads((BASE / "assets" / MOD / "lang" / (locale + ".json")).read_text(encoding="utf-8"))
                        for locale in ("en_us", "zh_cn"))
    for engine in ENGINES:
        width, height, depth = engine.size
        obj = f"part/engine_bells/{engine.name}"
        path = assets / "models" / (obj + ".obj")
        vertices, baked = finished_engine(engine).write(path, engine.size)
        assert vertices <= (800 if engine.name == "small_engine" else 3000)
        model(assets, f"part/{engine.name}", obj)
        print(f"{engine.name}: {vertices} positions, {baked} baked vertices, outlet {engine.diameter:.5f}, "
              f"length/diameter {engine.length / engine.diameter:.3f}")
        if engine.name == "large_engine":
            continue  # Existing display model ID, template, plume, and recipe are identical for old and new stacks.

        key = f"part_template.{MOD}.{engine.name}"
        english[key], chinese[key] = engine.english, engine.chinese
        write_json(data / "part_template" / (engine.name + ".json"), {
            "name": {"translate": key, "fallback": engine.english}, "size": list(engine.size),
            "connectors": [{"kind": "stack", "center": [width / 2, height, depth / 2], "normal": "up",
                            "width": width, "height": depth}],
            "engines": [{"outlet": {"position": [width / 2, 0, depth / 2], "face": "down"},
                         "performance": {"thrust": engine.thrust, "vacuum_specific_impulse": engine.vacuum_isp,
                                         "sea_level_specific_impulse": engine.sea_level_isp},
                         "exit_area": pi * (engine.diameter / 2) ** 2}],
            "properties": {"mass": engine.mass, "impact_resistance": 12},
            "display_model": f"{MOD}:part/{engine.name}",
        })
        # Temporary shapeless recipes for the trial, each with a separate unlock command.
        ingredient = {"small_engine": "copper_ingot", "sea_level_engine": "iron_ingot",
                      "medium_engine": "iron_block", "vacuum_engine": "copper_block"}[engine.name]
        write_json(data / "recipe" / (engine.name + ".json"), {
            "type": f"{MOD}:part_template", "category": "equipment", "template": f"{MOD}:{engine.name}",
            "ingredients": [{"item": "minecraft:blast_furnace"}, {"item": "minecraft:" + ingredient}],
        })
    for locale, translations in (("en_us", english), ("zh_cn", chinese)):
        write_json(assets / "lang" / (locale + ".json"), translations)

    chamber = Mesh(.5, .5)
    chamber.cylinder(1, .84, .40, 16, "steel")
    chamber.cylinder(.84, .21, .27, 16, "copper")
    chamber.cylinder(.21, 0, .192, 16, "steel")
    obj = "block/engine_bells/chamber"
    chamber.write(assets / "models" / (obj + ".obj"), (1, 1, 1))
    model(assets, "block/combustion_chamber", obj, parent="minecraft:block/block", ambientocclusion=False)

    for size, angle in ((1, 30), (2, 57), (3, 70)):
        bell = Mesh(size / 2, size / 2)
        bore = (size - .12) / 2
        add_bell(bell, 1, bore, .17, angle, shell_scale=.55)
        for x in range(size):
            for z in range(size):
                obj = f"block/engine_bells/nozzle_{size}_{x}_{z}"
                modular_piece(bell, x, z).write(assets / "models" / (obj + ".obj"), (1, 1, 1), (x, 0, z))
                model(assets, obj, obj, ambientocclusion=False)


if __name__ == "__main__":
    generate(Path(sys.argv[1]))

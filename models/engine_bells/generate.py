"""Regenerate the finished and modular engine models and textures with Python 3.10+.

From the repository root: python models/engine_bells/generate.py
To regenerate the #340 prototypes: python models/engine_bells/generate.py --chamber-squares
The generated assets are checked in. Gradle does not run this script.
"""

import argparse
from dataclasses import dataclass
import json
from math import cos, pi, radians, sin, sqrt, tan, tau
from pathlib import Path
import random
import struct
import zlib


MOD = "blockspaceprogram"
ASSETS = Path(__file__).resolve().parents[2] / "src/main/resources/assets" / MOD
MATERIALS = {
    "alloy": (105, 112, 119),
    "steel": (78, 89, 96),
    "rim": (150, 145, 135),
    "copper": (160, 96, 62),
    "graphite": (54, 57, 66),
    "liner": (68, 60, 58),
    "throat": (88, 59, 44),
    "plum": (73, 48, 65),
    "foil": (207, 157, 67),
    "brass": (163, 120, 64),
    "cooling_tubes": (120, 130, 140),
    "soot": (42, 40, 39),
    "quilt": (171, 183, 187),
    "manifold": (125, 164, 169),
    "medium_extension": (59, 77, 83),
    "frost": (201, 217, 218),
    "frame": (53, 68, 80),
    "cluster_bronze": (111, 83, 65),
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

    def box(self, lower, upper, material):
        x0, y0, z0 = lower
        x1, y1, z1 = upper
        points = ((x0, y0, z0), (x1, y0, z0), (x1, y1, z0), (x0, y1, z0),
                  (x0, y0, z1), (x1, y0, z1), (x1, y1, z1), (x0, y1, z1))
        uv = ((0, 0), (1, 0), (1, 1), (0, 1))
        for indices in ((0, 3, 2, 1), (4, 5, 6, 7), (0, 1, 5, 4),
                        (3, 7, 6, 2), (0, 4, 7, 3), (1, 2, 6, 5)):
            quad = [points[i] for i in indices]
            normal = unit(cross(subtract(quad[1], quad[0]), subtract(quad[2], quad[0])))
            self.face(material, *(Vertex(point, tex, normal) for point, tex in zip(quad, uv)))

    def sphere(self, y, radius, material, sides=12):
        rings = []
        for i in range(1, 5):
            angle = pi * i / 5
            rings.append(self.ring(y + radius * cos(angle), radius * sin(angle),
                                   cos(angle) / sin(angle), i / 5, sides))
        for a, b in zip(rings, rings[1:]):
            self.join(a, b, material)
        for i, (end, ring) in enumerate(((1, rings[0]), (-1, rings[-1]))):
            pole = Vertex((self.center_x, y + end * radius, self.center_z), (.5, i), (0, end, 0))
            for a, b in zip(ring, ring[1:]):
                self.face(material, pole, *((b, a) if end > 0 else (a, b)))

    def torus(self, y, radius, tube, material):
        previous = None
        for j in range(9):
            angle = tau * j / 8
            radial, vertical = cos(angle), sin(angle)
            r = radius + tube * radial
            ring = []
            for i in range(25):
                theta = tau * i / 24
                dx, dz = cos(theta), sin(theta)
                position = (self.center_x + r * dx, y + tube * vertical, self.center_z + r * dz)
                ring.append(Vertex(position, (i / 24, j / 8), (radial * dx, vertical, radial * dz)))
            if previous:
                self.join(previous, ring, material, reverse=True)
            previous = ring

    def pipe(self, points, radius, material, sides=6, tip_material=None):
        tangents = [unit(subtract(points[min(i + 1, len(points) - 1)], points[max(0, i - 1)]))
                    for i in range(len(points))]
        axis = min((2, 0, 1), key=lambda axis: max(abs(t[axis]) for t in tangents))
        reference = tuple(int(i == axis) for i in range(3))
        rings = []
        for i, (center, tangent) in enumerate(zip(points, tangents)):
            right = unit(cross(reference, tangent))
            forward = cross(tangent, right)
            ring = []
            for j in range(sides + 1):
                angle = tau * j / sides
                normal = tuple(x * cos(angle) + y * sin(angle) for x, y in zip(right, forward))
                position = tuple(x + radius * n for x, n in zip(center, normal))
                ring.append(Vertex(position, (j / sides, i / (len(points) - 1)), normal))
            rings.append(ring)
        end_material = tip_material or material
        for i, (a, b) in enumerate(zip(rings, rings[1:])):
            self.join(a, b, end_material if i == len(rings) - 2 else material)
        ring = rings[-1]
        tangent = tangents[-1]
        tip = Vertex(points[-1], (.5, .5), tangent)
        for a, b in zip(ring, ring[1:]):
            self.face(end_material, tip, Vertex(a.position, a.uv, tangent), Vertex(b.position, b.uv, tangent))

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


STANDARD_SHELL = ((0, 0, "alloy"), (.18, 0, "alloy"), (.24, 0, "alloy"), (.26, .036, "rim"),
                  (.30, .036, "rim"), (.32, 0, "rim"), (.55, 0, "alloy"), (.78, 0, "alloy"),
                  (.975, 0, "alloy"), (.984, .030, "rim"), (1, .030, "rim"))
COMPACT_SHELL = ((0, 0, "alloy"), (.18, 0, "alloy"), (.26, .036, "rim"), (.32, .036, "rim"),
                 (.36, 0, "rim"), (.68, 0, "alloy"), (.975, 0, "alloy"), (1, .030, "rim"))


def coat(shell, outer):
    return tuple((t, ridge, outer if material == "alloy" else material) for t, ridge, material in shell)


def add_bell(mesh, length, bore, throat, angle, *, shell, compact=False, wall_ratio=.031, shell_scale=1):
    sample = bell_profile(length, throat, bore, angle)
    sides = 24
    wall = wall_ratio * bore * shell_scale
    previous = None
    for t, ridge, material in shell:
        y, radius, slope = sample(t)
        ring = mesh.ring(y, radius + wall + ridge * bore * shell_scale, slope, t, sides)
        if previous is not None:
            mesh.join(previous, ring, material)
        previous = ring

    previous = None
    inner = (0, .18, .68, 1) if compact else (0, .24, .55, .78, 1)
    for t in inner:
        y, radius, slope = sample(t)
        ring = mesh.ring(y, radius, slope, t, sides, inside=True)
        if previous is not None:
            mesh.join(previous, ring, "throat" if t <= .24 else "liner", reverse=True)
        previous = ring
    _, lip_ridge, lip_material = shell[-1]
    mesh.lip(0, bore, bore + wall + lip_ridge * bore * shell_scale, sides, lip_material)
    mesh.disk(length, throat + wall, sides, "throat", up=False)
    return sample


@dataclass(frozen=True)
class EngineModel:
    name: str
    size: tuple
    diameter: float
    length: float
    angle: int


def pressure_fed(engine):
    mesh = Mesh(.5, .5)
    length = engine.length
    bore = engine.diameter / 2
    add_bell(mesh, length, bore, .088, engine.angle, shell=coat(COMPACT_SHELL, "plum"), compact=True)
    mesh.join(mesh.ring(.69, .136, 0, 0, 16), mesh.ring(length, .101, .19, 1, 16), "plum")
    mesh.cylinder(.72, .665, .205, 16, "steel")
    mesh.join(mesh.ring(.8, .216, 0, 0, 16), mesh.ring(.691, .229, 0, 1, 16), "foil")
    mesh.disk(.8, .216, 16, "foil", up=True)
    for x in (.367, .633):
        valve = Mesh(x, .52)
        valve.sphere(.875, .097, "brass")
        mesh.faces.extend(valve.faces)
        mesh.pipe(((x, .875, .52), (x, .836, .52), ((.5 + x) / 2, .708, .52)), .027, "brass")
    for angle in (pi / 2, 7 * pi / 6, 11 * pi / 6):
        dx, dz = cos(angle), sin(angle)
        x, z = .5 + .365 * dx, .5 + .365 * dz
        mesh.pipe(((.5 + .13 * dx, .617, .5 + .13 * dz), (x, .974, z)), .018, "rim")
        mesh.box((x - .035, .962, z - .035), (x + .035, 1, z + .035), "rim")
    return mesh


def gas_generator(engine):
    width, height, depth = engine.size
    diameter, length = engine.diameter, engine.length
    cx, cz = width / 2, depth / 2
    bore = diameter / 2
    mesh = Mesh(cx, cz)
    shell = coat(STANDARD_SHELL, "cooling_tubes")
    profile = add_bell(mesh, length, bore, diameter * .11, engine.angle, shell=shell)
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
    for t in (.40, .69, .77):
        py, radius, _ = profile(t)
        exhaust.append((min(cx + radius + diameter * .06, width - diameter * .035), py, cz))
    mesh.pipe(exhaust, diameter * .025, "graphite", tip_material="soot")
    for dx, dz in ((-1, 0), (0, 1)):
        base = (cx + .292 * dx, y(.91), cz + .292 * dz)
        pivot = (cx + .155 * dx, y(.40), cz + .155 * dz)
        mesh.pipe((base, lerp(base, pivot, .62)), .039, "steel", sides=8)
        mesh.pipe((lerp(base, pivot, .5), pivot), .021, "rim", sides=8)
    return mesh


def manifold_engine(engine):
    mesh = Mesh(1, 1)
    length = engine.length
    bore = engine.diameter / 2
    joint = .36
    stations = sorted((*STANDARD_SHELL, (joint, 0, "alloy")))
    shell = tuple((t, ridge, ("cooling_tubes" if t <= joint else "medium_extension") if material == "alloy" else material)
                  for t, ridge, material in stations)
    profile = add_bell(mesh, length, bore, .198, engine.angle, shell=shell)
    ring_y, radius, _ = profile(joint)
    tube = engine.diameter * .06
    ring_radius = radius + .05
    mesh.torus(ring_y, ring_radius, tube, "manifold")
    mesh.cylinder(2.84, length, .267, 16, "copper")
    for y in (2.18, 2.36, 2.54, 2.72):
        mesh.cylinder(y + .052, y, .292, 16, "rim")
    mesh.box((.63, 2.82, .65), (1.37, 3, 1.35), "steel")
    pump = Mesh(1.50, 1.04)
    pump.cylinder(2.79, 2.22, .224, 12, "quilt")
    pump.cylinder(2.87, 2.75, .183, 12, "steel")
    mesh.faces.extend(pump.faces)
    mesh.pipe(((1.5, 2.54, 1.04), (1.27, 2.58, 1.04), (1.19, 2.72, 1.04)), .066, "steel")
    mesh.pipe(((1.51, 2.37, 1.04), (1.68, 2.10, 1.04), (1.70, ring_y + .28, 1.04),
               (1 + ring_radius, ring_y, 1.04)), .072, "manifold", sides=8)
    return mesh


def expander_engine(engine):
    mesh = Mesh(1.5, 1.5)
    shell = ((0, 0, "copper"), (.083, 0, "copper"), (.094, .032, "rim"), (.111, .032, "rim"),
             (.122, 0, "rim"), (.24, 0, "graphite"), (.375, 0, "graphite"), (.388, .021, "steel"),
             (.398, .021, "steel"), (.409, 0, "steel"), (.55, 0, "graphite"), (.639, 0, "graphite"),
             (.650, .021, "steel"), (.661, .021, "steel"), (.672, 0, "steel"), (.78, 0, "graphite"),
             (.848, 0, "graphite"), (.860, .020, "steel"), (.871, .020, "steel"), (.882, 0, "steel"),
             (.975, 0, "graphite"), (.984, .030, "rim"), (1, .030, "rim"))
    length = engine.length
    add_bell(mesh, length, engine.diameter / 2, .308, engine.angle, shell=shell, wall_ratio=.019)
    mesh.cylinder(5.12, length, .28, 16, "copper")
    mesh.cylinder(5.26, 5.08, .303, 16, "rim")
    mesh.cylinder(5.65, 5.22, .25, 16, "steel")
    mesh.cylinder(5.71, 5.58, .279, 16, "frost")
    mesh.cylinder(6, 5.68, .251, 12, "steel")
    for side in (-1, 1):
        x = 1.5 + side * .18
        mid = 1.5 + side * .385
        z = 1.5 + side * .135
        mesh.pipe(((x, 5.93, z), (mid, 5.76, z), (mid, 5.38, z),
                   (1.5 + side * .28, 5.12, z), (x, 5.10, z)), .065, "frost", sides=8)
    return mesh


def quad_engine(engine):
    mesh = Mesh(1.5, 1.5)
    mesh.box((.15, 1.92, .15), (2.85, 2, 2.85), "frame")
    mesh.box((1.35, 1.83, .15), (1.65, 1.92, 2.85), "steel")
    mesh.box((.15, 1.83, 1.35), (1.35, 1.92, 1.65), "steel")
    mesh.box((1.65, 1.83, 1.35), (2.85, 1.92, 1.65), "steel")
    mesh.cylinder(1.91, 1.51, .26, 16, "frame")
    mesh.cylinder(1.76, 1.68, .303, 16, "rim")
    shell = coat(COMPACT_SHELL, "cluster_bronze")
    for x, z in ((.75, .75), (2.25, .75), (.75, 2.25), (2.25, 2.25)):
        chamber = Mesh(x, z)
        add_bell(chamber, engine.length, engine.diameter / 2, .132, engine.angle, shell=shell, compact=True)
        chamber.cylinder(1.78, engine.length, .171, 16, "copper")
        chamber.cylinder(1.93, 1.75, .216, 12, "frame")
        mesh.faces.extend(chamber.faces)
        pump = (1.5 + (x - 1.5) * .19, 1.79, 1.5 + (z - 1.5) * .19)
        elbow = (1.5 + (x - 1.5) * .8, 1.825, 1.5 + (z - 1.5) * .8)
        mesh.pipe((pump, elbow, (x, 1.67, z)), .052, "cluster_bronze", sides=8)
    return mesh


def write_text(path, content):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(content, encoding="utf-8", newline="\n")


def write_json(path, data):
    write_text(path, json.dumps(data, indent=2, ensure_ascii=False) + "\n")


def write_model(name, obj, *, assets=ASSETS, **settings):
    write_json(assets / "models" / (name + ".json"), {
        "loader": "neoforge:obj",
        "model": f"{MOD}:models/{obj}.obj",
        "automatic_culling": False,
        "emissive_ambient": False,
        "textures": {"particle": f"{MOD}:block/engine_bells/alloy"},
        **settings,
    })


def clip(face, axis, edge, sign):
    result = []
    for a, b in zip(face, (*face[1:], face[0])):
        da = sign * (a.position[axis] - edge)
        db = sign * (b.position[axis] - edge)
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
        # NeoForge's OBJ loader supports triangles and quads.
        polygons = [face] if len(face) <= 4 else [(face[0], a, b) for a, b in zip(face[1:], face[2:])]
        for poly in polygons:
            if any(sum(n * n for n in cross(subtract(a.position, poly[0].position),
                                            subtract(b.position, poly[0].position))) > 1e-18
                   for a, b in zip(poly[1:], poly[2:])):
                piece.face(material, *poly)
    return piece


def generate_modular(library):
    models = ASSETS / "models"
    write_text(models / "block/engine_bells/engine_bells.mtl", library)
    chamber = Mesh(.5, .5)
    chamber.cylinder(1, .84, .40, 16, "steel")
    chamber.cylinder(.84, .21, .27, 16, "copper")
    chamber.cylinder(.21, 0, .192, 16, "steel")
    obj = "block/engine_bells/chamber"
    chamber.write(models / (obj + ".obj"), (1, 1, 1))
    write_model("block/combustion_chamber", obj, parent="minecraft:block/block", ambientocclusion=False)

    for size, angle in ((1, 30), (2, 57), (3, 70)):
        bell = Mesh(size / 2, size / 2)
        bore = (size - .12) / 2
        add_bell(bell, 1, bore, .17, angle, shell=STANDARD_SHELL, shell_scale=.55)
        positions = vertices = 0
        for x in range(size):
            for z in range(size):
                obj = f"block/engine_bells/nozzle_{size}_{x}_{z}"
                count, baked = modular_piece(bell, x, z).write(models / (obj + ".obj"), (1, 1, 1), (x, 0, z))
                positions += count
                vertices += baked
                write_model(obj, obj, ambientocclusion=False)
        print(f"modular {size}x{size}: {positions} positions, {vertices} baked vertices, outlet {2 * bore:.5f}")


def chamber_head(size, variant):
    center = size / 2
    head = Mesh(center, center)
    radius = .15 * (size - .12) if variant == "a" else (size - .2) / 2
    shoulder = .30 if variant == "a" else .35
    slope = (.17 - radius) / shoulder
    neck = head.ring(0, .17, slope, 1, 24)
    lower = head.ring(shoulder, radius, slope, .65, 24)
    head.join(lower, neck, "copper")
    body_top = .70 if variant == "a" else 1
    head.join(head.ring(body_top, radius, 0, 0, 24), head.ring(shoulder, radius, 0, .65, 24), "copper")
    if variant == "b":
        head.disk(1, radius, 24, "copper", up=True)
        return head

    injector_radius = radius + .032
    injector_rings = [head.ring(y, r, slope, v, 24) for y, r, slope, v in (
        (.94, radius * .36, 3, 0),
        (.89, radius * .85, 1.9, .24),
        (.79, injector_radius, .30, .58),
        (.69, injector_radius, 0, 1),
    )]
    for upper, bottom in zip(injector_rings, injector_rings[1:]):
        head.join(upper, bottom, "steel")
    head.disk(.94, radius * .36, 24, "steel", up=True)
    head.lip(.69, radius, injector_radius, 24, "rim")

    for side in ((1,) if size == 2 else (-1, 1)):
        pump_x = center + side * (1.68 * radius + .085)
        pump_radius = radius * .60
        pump = Mesh(pump_x, center)
        pump.cylinder(.71, .29, pump_radius, 12, "steel")
        pump.cylinder(.75, .69, pump_radius + .018, 12, "rim")
        pump.cylinder(.34, .28, pump_radius + .018, 12, "frame")
        head.faces.extend(pump.faces)
        for sign, material in ((-1, "alloy"), (1, "brass")):
            z = center + sign * pump_radius * .53
            head.pipe(((pump_x, .72, z), (pump_x, .83, z),
                       (pump_x - side * .09, .92, z),
                       (center + side * radius * .46, .92, z),
                       (center + side * radius * .29, .90, z)),
                      .029 if size == 2 else .037, material)

    edge, inner = .025, size - .025
    rim = .10
    for x0, z0, x1, z1 in (
        (edge, edge, inner, edge + rim), (edge, inner - rim, inner, inner),
        (edge, edge + rim, edge + rim, inner - rim), (inner - rim, edge + rim, inner, inner - rim),
        (edge + rim, center - .038, inner - rim, center + .038),
        (center - .038, edge + rim, center + .038, center - .038),
        (center - .038, center + .038, center + .038, inner - rim),
    ):
        head.box((x0, .93, z0), (x1, 1, z1), "frame")
    return head


def generate_chamber_squares():
    assets = Path(__file__).resolve().parents[2] / "experiments/chamber-squares/resources/assets" / MOD
    for variant in ("a", "b"):
        for size in (2, 3):
            head = chamber_head(size, variant)
            positions = vertices = 0
            for x in range(size):
                for z in range(size):
                    obj = f"block/engine_bells/head_{variant}_{size}_{x}_{z}"
                    count, baked = modular_piece(head, x, z).write(assets / "models" / (obj + ".obj"),
                                                                  (1, 1, 1), (x, 0, z))
                    positions += count
                    vertices += baked
                    write_model(obj, obj, assets=assets, ambientocclusion=False)
            assert positions <= {2: 1500, 3: 3000}[size], (variant, size, positions)
            print(f"head {variant.upper()} {size}x{size}: {positions} positions, {vertices} baked vertices")


def texture(path, material, rgb):
    size = 32
    rng = random.Random(material)
    rows = []
    for y in range(size):
        row = bytearray([0])
        for x in range(size):
            mark = (x % 4 == 0) * -15 + (x % 4 == 1) * 8 if material == "copper" else 0
            if material == "cooling_tubes":
                mark += (-28, -10, 11, 17)[x % 4] + (y in (2, 29)) * -9
            if material == "foil":
                fold = (x + y * 2 + (y // 5) * 3) % 11
                mark += (-41, 27, 12, 0, 0, -8, -12, -9, 0, 12, 25)[fold]
            if material == "quilt":
                rise, fall = (x + y) % 8, (x - y) % 8
                mark += -35 if 0 in (rise, fall) else 20 - 4 * (rise + fall)
            if material == "frost":
                mark += (y in (5, 6, 17, 18, 29, 30)) * -17 + (x % 5 == 1) * 8
            if material == "frame":
                mark += (x in (2, 29) or y in (2, 29)) * 26
            if material == "cluster_bronze":
                mark += (x % 8 == 0) * -16 + (y % 16 == 9) * 13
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


def generate():
    for name, rgb in MATERIALS.items():
        texture(ASSETS / "textures/block/engine_bells" / (name + ".png"), name, rgb)
    library = "\n".join(f"newmtl {name}\nmap_Kd {MOD}:block/engine_bells/{name}\n" for name in MATERIALS)
    models = ASSETS / "models/part"
    write_text(models / "engine_bells/engine_bells.mtl", library)

    engines = (
        (EngineModel("small_engine", (1, 1, 1), .8, .53, 45), pressure_fed),
        (EngineModel("sea_level_engine", (1, 2, 1), .85, 1.05, 30), gas_generator),
        (EngineModel("medium_engine", (2, 3, 2), 1.8, 2.05, 30), manifold_engine),
        (EngineModel("vacuum_engine", (3, 6, 3), 2.8, 4.55, 30), expander_engine),
        (EngineModel("large_engine", (3, 2, 3), 1.2, 1.42, 30), quad_engine),
    )
    for engine, build in engines:
        name = engine.name
        count, baked = build(engine).write(models / "engine_bells" / (name + ".obj"), engine.size)
        assert count <= (800 if name == "small_engine" else 3000), (name, count)
        write_model(f"part/{name}", f"part/engine_bells/{name}")
        print(f"{name}: {count} positions, {baked} baked vertices, outlet {engine.diameter:.5f}, "
              f"length/diameter {engine.length / engine.diameter:.3f}")
    generate_modular(library)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--chamber-squares", action="store_true")
    if parser.parse_args().chamber_squares:
        generate_chamber_squares()
    else:
        generate()

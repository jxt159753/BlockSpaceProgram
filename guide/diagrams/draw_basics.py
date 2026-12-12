"""Generate the ten spaceflight basics diagrams with Pillow and DejaVu Sans Bold.

Run python guide/diagrams/draw_basics.py to regenerate both sizes.
Coordinates and text sizes are in pixels on the 256 px Patchouli canvas.
"""

import math
from pathlib import Path

from PIL import Image, ImageDraw, ImageFont


ROOT = Path(__file__).resolve().parents[2]
BOOK = ROOT / "src/main/resources/assets/blockspaceprogram/textures/gui/guide/basics"
WIKI = ROOT / "wiki/images/basics"
SIZE = 256
SCALE = 4
BG = "#102039"
PLANET = "#365c7c"
RIM = "#759bb8"
GRID = "#637b98"
INK = "#e8f4ff"
CYAN = "#61dee9"
GOLD = "#ffcf68"
PURPLE = "#d7a9ff"
GREEN = "#b3ef85"
CORAL = "#ffa59e"


def at(center, radius, angle):
    angle = math.radians(angle)
    return center[0] + radius * math.cos(angle), center[1] + radius * math.sin(angle)


def ellipse(center, radii, start=0, end=360):
    rx, ry = radii
    steps = max(1, math.ceil(abs(end - start) / 2))
    return [
        (x, center[1] + (y - center[1]) * ry / rx)
        for x, y in (at(center, rx, start + (end - start) * i / steps) for i in range(steps + 1))
    ]


def curve(*points):
    """Sample one cubic Bezier curve."""
    samples = []
    for step in range(41):
        t = step / 40
        u = 1 - t
        weights = (u ** 3, 3 * t * u ** 2, 3 * t ** 2 * u, t ** 3)
        x = sum(weight * point[0] for weight, point in zip(weights, points))
        y = sum(weight * point[1] for weight, point in zip(weights, points))
        samples.append((x, y))
    return samples


class Diagram:
    def __init__(self):
        self.image = Image.new("RGB", (SIZE * SCALE,) * 2, BG)
        self.draw = ImageDraw.Draw(self.image)

    @staticmethod
    def point(point):
        return tuple(round(coord * SCALE) for coord in point)

    def line(self, points, color, width=5):
        self.draw.line([self.point(p) for p in points], fill=color, width=round(width * SCALE), joint="curve")

    def polygon(self, points, color):
        self.draw.polygon([self.point(p) for p in points], fill=color)

    def disk(self, center, radius, color, outline=None, width=3):
        x, y = center
        box = [self.point((x - radius, y - radius)), self.point((x + radius, y + radius))]
        self.draw.ellipse(box, fill=color, outline=outline, width=width * SCALE)

    def body(self, center, radius, color=PLANET):
        self.disk(center, radius, color, RIM)

    def ring(self, center, radius, color=GRID, width=3):
        self.line(ellipse(center, (radius, radius)), color, width)

    def dashed_ring(self, center, radius, color=RIM):
        for angle in range(0, 360, 12):
            self.line(ellipse(center, (radius, radius), angle, angle + 6), color, 3)

    def arrowhead(self, point, previous, color, size=13):
        heading = math.degrees(math.atan2(point[1] - previous[1], point[0] - previous[0]))
        self.polygon([point, at(point, size, heading + 150), at(point, size, heading - 150)], color)

    def arrow(self, start, end, color, width=5, size=13):
        self.line([start, end], color, width)
        self.arrowhead(end, start, color, size)

    def arrow_on(self, points, color, fraction=0.7, size=14):
        index = max(1, round((len(points) - 1) * fraction))
        self.arrowhead(points[index], points[index - 1], color, size)

    def path(self, points, color, width=5, fraction=0.7):
        self.line(points, color, width)
        self.arrow_on(points, color, fraction)

    def dot(self, point, color=INK):
        self.disk(point, 5, color, BG, 1)

    def label(self, point, value, color=INK, size=25):
        font = ImageFont.truetype("DejaVuSans-Bold.ttf", size * SCALE)
        self.draw.text(
            self.point(point), value, font=font, fill=color, anchor="mm",
            stroke_width=2 * SCALE, stroke_fill=BG,
        )

    def save(self, slug):
        self.image.resize((SIZE, SIZE), Image.Resampling.LANCZOS).save(BOOK / f"{slug}.png", optimize=True)
        self.image.resize((768, 768), Image.Resampling.LANCZOS).save(
            WIKI / f"{slug}.webp", lossless=True, method=6,
        )


def projectile_orbit(d):
    center = (128, 139)
    top = at(center, 96, 270)
    d.body(center, 69)
    d.polygon([(98, 85), top, (145, 69), (169, 88)], PLANET)
    d.line([(98, 85), top, (145, 69), (169, 88)], RIM, 3)
    full_orbit = ellipse(center, (96, 96), -90, 270)
    d.path(full_orbit, CYAN, fraction=0.28)
    d.arrow_on(full_orbit, CYAN, fraction=0.71)
    d.path(curve(top, (145, 43), (158, 55), (157, 77)), CORAL)
    d.path(curve(top, (175, 43), (201, 72), (190, 109)), GOLD, fraction=0.8)
    d.dot(top)


def apsides(d):
    d.body((78, 128), 20)
    old = ellipse((107, 128), (58, 49))
    new = ellipse((137, 128), (88, 68))
    d.line(old, CYAN, 4)
    d.line(new, GOLD)
    d.arrow((49, 126), (49, 92), GREEN)
    d.dot((49, 128))
    d.dot((165, 128), CYAN)
    d.dot((225, 128), GOLD)
    d.label((43, 158), "Pe")
    d.label((160, 152), "Ap", CYAN)
    d.label((218, 105), "Ap", GOLD)


def burn_directions(d):
    d.polygon([(24, 152), (119, 86), (232, 116), (139, 184)], "#263f59")
    d.line([(24, 152), (119, 86), (232, 116), (139, 184), (24, 152)], GRID, 3)
    ship = (129, 132)
    for start, end, color in (
        ((69, 116), (190, 148), GREEN),
        ((81, 167), (175, 97), CYAN),
        ((129, 58), (129, 206), PURPLE),
    ):
        d.arrow(ship, start, color, 6, 16)
        d.arrow(ship, end, color, 6, 16)
    d.polygon([(143, 135), (119, 139), (123, 126)], INK)


def ascent_paths(d):
    d.polygon([(18, 218), (238, 218), (238, 240), (18, 240)], PLANET)
    d.line([(18, 218), (238, 218)], RIM, 3)
    d.line([(32, 218), (59, 218)], INK, 6)
    d.line([(18, 147), (238, 147)], GRID, 2)
    start = (46, 214)
    d.path(curve(start, (56, 129), (123, 94), (235, 98)), CYAN)
    gold = curve(start, (42, 143), (43, 105), (42, 84)) + curve((42, 84), (43, 49), (83, 41), (231, 49))
    d.path(gold, GOLD, fraction=0.82)
    d.dot(start)


def hohmann_transfer(d):
    center = (128, 128)
    d.body(center, 25)
    d.ring(center, 53, CYAN, 4)
    d.ring(center, 96, RIM, 4)
    d.path(ellipse((149.5, 128), (74.5, 71), 180, 360), GOLD)
    for x, offset in ((75, -30), (224, 30)):
        d.arrow((x, 128), (x, 128 + offset), GREEN)
        d.dot((x, 128))


def transfer_window(d):
    center = (128, 128)
    d.body(center, 21)
    d.ring(center, 54, CYAN, 3)
    d.ring(center, 96)
    lead = at(center, 96, -88)
    depart = at(center, 54, 0)
    arrival = at(center, 96, 180)
    d.line([at(center, 24, -88), lead], GRID, 2)
    d.line([at(center, 24, 0), depart], GRID, 2)
    d.path(ellipse((107, 128), (75, 72), 0, -180), GOLD, fraction=0.8)
    d.path(ellipse(center, (96, 96), -88, -180), CYAN, width=4)
    d.line(ellipse(center, (33, 33), 0, -88), INK, 3)
    d.label((169, 102), "88°", size=23)
    d.disk(lead, 8, CYAN, INK)
    d.disk(arrival, 8, CYAN, INK)
    d.dot(depart, GOLD)


def sphere_of_influence(d):
    center = (128, 133)
    d.dashed_ring(center, 95)
    d.body(center, 23)
    pe = (129, 72)
    flyby = curve((16, 192), (48, 186), (68, 72), pe) + curve(pe, (180, 72), (191, 176), (241, 192))
    d.path(flyby, CYAN, fraction=0.88)
    d.path(ellipse((129, 143), (62, 71), -90, 270), GOLD, fraction=0.5)
    d.dot(pe)
    d.label((128, 25), "SOI")
    d.label((128, 53), "Pe")


def inclination(d):
    center = (128, 135)
    d.body(center, 19)
    d.line(ellipse(center, (87, 32)), CYAN, 4)
    d.line(ellipse(center, (87, 74), 180, 360), GOLD, 4)
    d.path(ellipse(center, (87, 74), 0, 180), GOLD, width=4)
    d.line([(39, 135), (217, 135)], GRID, 2)
    d.arrow((215, 135), (215, 89), PURPLE, 6, 16)
    for point, label_at, label in (((41, 135), (37, 163), "DN"), ((215, 135), (219, 163), "AN")):
        d.dot(point)
        d.label(label_at, label)


def rendezvous(d):
    center = (128, 131)
    d.body(center, 26)
    for radius, start, color in ((59, 142, CYAN), (96, 71, GOLD)):
        d.ring(center, radius)
        d.path(ellipse(center, (radius, radius), start, -35), color, fraction=0.57)
        d.dot(at(center, radius, start), color)
        d.disk(at(center, radius, -35), 6, color, INK, 2)
    d.line([at(center, 67, -35), at(center, 88, -35)], INK, 2)


def reentry(d):
    ground = curve((0, 228), (76, 175), (180, 175), (256, 228))
    atmosphere = curve((0, 158), (76, 99), (180, 99), (256, 158))
    base = [(256, 256), (0, 256)]
    d.polygon(atmosphere + base, "#244964")
    d.polygon(ground + base, PLANET)
    d.line(atmosphere, GRID, 3)
    d.line(ground, RIM, 3)
    d.path(curve((14, 35), (75, 69), (99, 150), (100, 187)), CORAL, fraction=0.85)
    d.path(curve((54, 37), (123, 67), (149, 119), (178, 191)), GOLD, fraction=0.84)
    d.path(curve((99, 36), (136, 92), (199, 177), (240, 108)), CYAN, fraction=0.85)


def main():
    BOOK.mkdir(parents=True, exist_ok=True)
    WIKI.mkdir(parents=True, exist_ok=True)
    for draw in (
        projectile_orbit, apsides, burn_directions, ascent_paths, hohmann_transfer,
        transfer_window, sphere_of_influence, inclination, rendezvous, reentry,
    ):
        diagram = Diagram()
        draw(diagram)
        diagram.save(draw.__name__.replace("_", "-"))


if __name__ == "__main__":
    main()

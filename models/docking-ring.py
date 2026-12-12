"""Draw the continuous steel and brass face for smooth docking ports."""
import math
from pathlib import Path

from PIL import Image

SIDES = 128
ROOT = Path(__file__).resolve().parents[1] / "src/main/resources/assets/blockspaceprogram/textures/block"
BANDS = [(0.39, "#232c38"), (0.43, "#647b90"), (0.46, "#263443"), (0.53, "#516377"),
         (0.56, "#9aacc0"), (0.61, "#2b3546"), (0.64, "#846034"), (0.67, "#ffdf90"),
         (0.79, "#d9a557"), (0.82, "#92642e"), (0.84, "#242e42"), (0.94, "#526379"),
         (0.96, "#8ea1b2"), (0.98, "#37445a"), (1.1, "#1d2632")]


def paint(x, y):
    dx = (2 * x + 1) / SIDES - 1
    dy = (2 * y + 1) / SIDES - 1
    radius = math.hypot(dx, dy)
    sector = math.atan2(dy, dx) * 8 / math.pi
    bolt = math.hypot(radius - 0.89, (sector - round(sector)) * 0.35)
    if bolt < 0.032:
        return "#b6cad3" if bolt < 0.016 else "#202932"
    if abs(sector % 2 - 0.5) < 0.025 and 0.60 < radius < 0.96:
        return "#30374a"
    if 0.70 < radius < 0.75 and abs(sector % 4 - 2) < 0.16:
        return "#ffe99f"
    return next(color for end, color in BANDS if radius < end) if radius < 1 else "#1d2632"


if __name__ == "__main__":
    image = Image.new("RGB", (SIDES, SIDES))
    for row in range(SIDES):
        for col in range(SIDES):
            image.putpixel((col, row), tuple(bytes.fromhex(paint(col, row)[1:])))
    image.save(ROOT / "docking_ring.png")

"""Draw the flight deck target, illuminated edge strips and recessed base plate."""
import math
from pathlib import Path

from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parents[1] / "src/main/resources/assets/blockspaceprogram/textures/block"


def plate():
    image = Image.new("RGB", (16, 16), "#17212a")
    paint = ImageDraw.Draw(image)
    paint.rectangle((1, 1, 14, 14), fill="#2f3d46")
    paint.line([(0, 14), (0, 0), (14, 0)], fill="#8397a2")
    paint.line([(1, 14), (1, 1), (14, 1)], fill="#42535e")
    for x in (1, 14):
        for y in (1, 14):
            paint.point((x, y), fill="#9cabb3")
    return image, paint


def top():
    image, paint = plate()
    for y in range(1, 15):
        for x in range(1, 15):
            distance = math.hypot(x - 7.5, y - 7.5)
            if 5.2 < distance <= 6.6:
                paint.point((x, y), fill="#65f5a7" if y < 8 else "#3cdc78")
    for x in (2, 13):
        for y in (2, 13):
            paint.point((x, y), fill="#ffd482")
    paint.rectangle((5, 5, 5, 10), fill="#efffff")
    paint.rectangle((10, 5, 10, 10), fill="#efffff")
    paint.rectangle((6, 7, 9, 8), fill="#efffff")
    return image


def side():
    image, paint = plate()
    paint.rectangle((0, 1, 15, 3), fill="#162630")
    for x in (1, 9):
        paint.line((x, 2, x + 5, 2), fill="#65f5a7")
    paint.rectangle((2, 6, 13, 12), fill="#1a2631")
    paint.rectangle((3, 7, 12, 12), fill="#4c5b66")
    for x in (4, 6, 8, 10):
        paint.line((x, 8, x, 10), fill="#202d35")
        paint.point((x, 11), fill="#8495a2")
    return image


def bottom():
    image, paint = plate()
    paint.rectangle((3, 3, 12, 12), outline="#17212a")
    paint.rectangle((4, 4, 11, 11), outline="#536976")
    return image


for surface in (top, side, bottom):
    surface().save(ROOT / f"landing_target_{surface.__name__}.png")

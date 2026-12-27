"""Draw the original hatch frame, beveled blade and closed inventory icon."""
import math
from pathlib import Path
from PIL import Image

ROOT = Path(__file__).resolve().parents[1] / "src/main/resources/assets/blockspaceprogram/textures/block"
GOLD = ["#332c26", "#795125", "#ffe897", "#efb952", "#cb8d35", "#9c6729", "#482f1d", "#252a31"]
STEEL = ["#b9c7ce", "#82919b", "#303b46", "#414b55", "#495765", "#556370", "#364450", "#18242c"]


def draw(name, paint):
    image = Image.new("RGB", (16, 16))
    for y in range(16):
        for x in range(16):
            image.putpixel((x, y), tuple(bytes.fromhex(paint(x, y)[1:])))
    image.save(ROOT / f"iris_{name}.png")


def frame(x, y):
    if x in (2, 13) and y in (7, 8):
        return "#56402a"
    return GOLD[y // 2]


def blade(x, y):
    if x < 2:
        return STEEL[x]
    return STEEL[2 if y == 15 or x == 15 else 3 + x // 6]


def icon(x, y):
    rim = min(x, y, 15 - x, 15 - y)
    if rim < 2:
        return GOLD[3 if rim else 5]
    angle = math.atan2(y - 7.5, x - 7.5) * 4 / math.pi
    return blade(int((angle % 1) * 16), 6)


draw("frame", frame)
draw("blade", blade)
draw("hatch", icon)

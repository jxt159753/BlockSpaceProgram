"""Generate the four original 16 px titanium sprites with Pillow."""
from pathlib import Path
from random import Random

from PIL import Image, ImageColor

TEXTURES = Path(__file__).resolve().parents[1] / "src/main/resources/assets/blockspaceprogram/textures"

# The exposed metal has a blue-violet oxide rim and a narrow silver highlight.
METAL = ("#282439", "#4c416a", "#67548e", "#8276ac", "#919ad0", "#b3c8e5", "#ddf0ff", "#fafaff")


def ore(deep):
    rng = Random(663 if deep else 456)
    image = Image.new("RGB", (16, 16))
    stone = (("#303035", "#3c3b43", "#47464d", "#514f56", "#626066") if deep else
             ("#606060", "#6e6c6b", "#7d7d7d", "#888988", "#969794"))
    for y in range(16):
        shade = rng.randrange(1, 4)
        for x in range(16):
            # Elongated seams on deepslate, shorter chips in the upper layer.
            if rng.randrange(6 if deep else 3) == 0:
                shade = rng.randrange(1, 4)
            tone = shade + rng.choice((-1, 0, 0, 0, 1))
            if deep and y % 4 == 3 and x % 7 != 0:
                tone //= 2
            image.putpixel((x, y), ImageColor.getrgb(stone[tone]))
    chips = [(2, 1, (" 54", "6742", "431 ")), (10, 2, ("6 ", "42")),
             (5, 6, ("  65", " 674", "5431", "31  ")), (12, 6, (" 5 ", "663", "32 ")),
             (0, 9, ("64", "2 ")), (9, 11, (" 56 ", "6753", "442 ", "21  ")),
             (3, 13, ("64", "31")), (14, 12, ("6", "3"))]
    for left, top, sprite in chips:
        for dy, row in enumerate(sprite):
            for dx, pixel in enumerate(row):
                if pixel.isdigit():
                    image.putpixel((left + dx, top + dy), ImageColor.getrgb(METAL[int(pixel)]))
    image.save(TEXTURES / "block" / ("deepslate_titanium_ore.png" if deep else "titanium_ore.png"))


def sprite(name, rows):
    image = Image.new("RGBA", (16, 16))
    assert len(rows) == 16 and all(len(row) <= 16 for row in rows)
    for y, row in enumerate(rows):
        for x, pixel in enumerate(row):
            if pixel != ".":
                image.putpixel((x, y), ImageColor.getcolor(METAL[int(pixel)], "RGBA"))
    image.save(TEXTURES / "item" / (name + ".png"))


if __name__ == "__main__":
    ore(False)
    ore(True)
    sprite("raw_titanium", [
        "",
        "......0000",
        ".....065430",
        "....075533000",
        "..006664220650",
        ".0761321107540",
        ".0654300566430",
        ".0442017655420",
        "..011065444310",
        ".065044331210",
        "0754312100430",
        "0532100075530",
        ".02106555420",
        "..000433210",
        ".....00000",
        "",
    ])
    sprite("titanium_ingot", [
        "",
        "",
        ".........0000",
        ".......0077650",
        ".....0077666540",
        "...007765556630",
        ".00776555665430",
        "076655566542220",
        "065556654322110",
        "04666543221100",
        "044543221100",
        ".032221100",
        "..011100",
        "...000",
        "",
        "",
    ])

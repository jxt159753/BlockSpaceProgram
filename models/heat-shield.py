"""Generate the original carbon tiles, retaining band and inventory icon for a heat shield."""
from math import hypot
from pathlib import Path
from random import Random

from PIL import Image, ImageDraw

TEXTURES = Path(__file__).resolve().parents[1] / "src/main/resources/assets/blockspaceprogram/textures"


def carbon(variation):
    return 64 + variation, 56 + variation, 55 + variation


def cap():
    rng = Random(602)
    image = Image.new("RGB", (128, 128), "#17191d")
    draw = ImageDraw.Draw(image)
    # Stagger the seams so the central tile covers the stagnation point.
    for row in range(-5, 6):
        for col in range(-6, 7):
            x, y = 63 + col * 14 + (row % 2) * 7, 63 + row * 12
            shade = rng.randint(-8, 10) - int(hypot(x - 63, y - 63) / 6)
            outline = [(x - 6, y - 3), (x, y - 7), (x + 6, y - 3),
                       (x + 6, y + 3), (x, y + 7), (x - 6, y + 3)]
            draw.polygon(outline, fill=carbon(shade))
            draw.line(outline[5:] + outline[:3], fill=carbon(shade + 17))
            draw.line(outline[3:], fill=carbon(shade - 11))
    for y in range(128):
        for x in range(128):
            r = hypot(x - 63.5, y - 63.5)
            if r > 62.5:
                image.putpixel((x, y), (28, 27, 30))
            elif r > 60.5:
                image.putpixel((x, y), (95, 78, 71))
            elif r > 59:
                image.putpixel((x, y), (21, 20, 23))
            noise = rng.randint(-5, 5)
            image.putpixel((x, y), tuple(c + noise for c in image.getpixel((x, y))))
    return image


def band():
    rng = Random(603)
    image = Image.new("RGB", (32, 16))
    draw = ImageDraw.Draw(image)
    for col in range(4):
        for row in range(2):
            x, y = col * 8, row * 6 + 4
            value = rng.randint(-8, 5)
            draw.rectangle((x, y, x + 7, y + 5), fill="#1e1c21")
            draw.rectangle((x + 1, y, x + 7, y + 4), fill=carbon(value))
            draw.line([(x + 1, y), (x + 1, y + 4)], fill=carbon(value + 15))
    for y, color in enumerate(["#25272c", "#93908b", "#585b5d", "#171a21"]):
        draw.line([(0, y), (31, y)], fill=color)
    for x in (3, 19):
        draw.rectangle((x, 1, x + 1, 2), fill="#38393e")
        draw.point((x, 1), fill="#cbc1ac")
    for x in range(32):
        for y in range(4, 16):
            noise = rng.randint(-4, 4)
            image.putpixel((x, y), tuple(c + noise for c in image.getpixel((x, y))))
    return image


def icon():
    palette = dict(k="#14141c", s="#797977", a="#bcb4a1", c="#4c4543",
                   b="#322e34", t="#524f54", l="#635652", d="#25252e", r="#937a65")
    lines = [
        "................", "................", ".....kkkkkk.....", "...ksaaaaaask...",
        ".kaskddddddksak.", "kaskbbbbbbbbksak", "ksassssssssssask", "kcbksaaaaaaskbck",
        "klbckkkkkkkkcbck", "klbclbclbclbcbck", ".kclcbclbclbcbk.", "..krbbbbbbbbbk..",
        "...kkrrccbbkk...", ".....kkkkkk.....", "................", "................"
    ]
    image = Image.new("RGBA", (16, 16))
    draw = ImageDraw.Draw(image)
    for y, line in enumerate(lines):
        for x, symbol in enumerate(line):
            if symbol != ".":
                draw.point((x, y), fill=palette[symbol])
    return image


if __name__ == "__main__":
    cap().save(TEXTURES / "block/heat_shield.png")
    band().save(TEXTURES / "block/heat_shield_skirt.png")
    icon().save(TEXTURES / "item/heat_shield.png")

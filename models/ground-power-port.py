"""Generate the original ground port's pixel art and block models. Run with Python and Pillow."""
import json
from pathlib import Path
from PIL import Image, ImageDraw

ASSETS = Path(__file__).resolve().parents[1] / "src/main/resources/assets/blockspaceprogram"
ID = "ground_power_port"
BASE = f"blockspaceprogram:block/{ID}"
INK, SHADOW, STEEL, EDGE, GLEAM = "#111c2c", "#2a394a", "#50647a", "#889bb1", "#d9e5ed"
RUST, COPPER, GOLD = "#884333", "#d77942", "#ffc078"


def sprite(size, color):
    image = Image.new("RGB", size, color)
    draw = ImageDraw.Draw(image)
    return image, draw


def save(image, name):
    # Block sprites are square. Repeat edge texels outside the visible UVs for mipmaps.
    tile = Image.new("RGB", (16, 16))
    for x in range(16):
        for y in range(16):
            tile.putpixel((x, y), image.getpixel((min(x, image.width - 1), min(y, image.height - 1))))
    tile.save(ASSETS / "textures/block" / f"{ID}_{name}.png")


def textures():
    # Steel foundation with recessed corner bolts and a copper bus bar.
    image, pen = sprite((16, 16), INK)
    pen.rectangle((1, 1, 14, 14), STEEL, EDGE)
    pen.rectangle((3, 3, 12, 12), SHADOW, INK)
    for x in (1, 13):
        for y in (1, 13):
            pen.rectangle((x, y, x + 1, y + 1), SHADOW)
            pen.point((x, y), GLEAM)
    save(image, "base")
    image, pen = sprite((16, 5), SHADOW)
    pen.line((0, 0, 15, 0), EDGE)
    pen.line((0, 4, 15, 4), INK)
    for x in (1, 11):
        pen.rectangle((x, 1, x + 3, 3), RUST)
        pen.line((x, 1, x + 3, 1), GOLD)
        pen.line((x, 2, x + 3, 2), COPPER)
    for x in (6, 8):
        pen.line((x, 1, x, 3), INK)
        pen.point((x + 1, 3), STEEL)
    save(image, "band")
    image, pen = sprite((12, 12), SHADOW)
    pen.rectangle((1, 1, 10, 10), INK, EDGE)
    for x in (2, 9):
        for y in (2, 9):
            pen.point((x, y), GLEAM)
    for y, (x0, x1) in enumerate([(6, 7), (5, 6), (4, 6), (3, 8), (5, 7), (5, 6), (4, 5), (4, 4)], 2):
        pen.line((x0, y, x1, y), GOLD if y < 6 else COPPER)
    save(image, "lid")
    for active in (False, True):
        image, pen = sprite((12, 7), STEEL)
        pen.rectangle((0, 0, 11, 6), outline=SHADOW)
        pen.line((0, 0, 11, 0), EDGE)
        for x in (1, 9):
            pen.rectangle((x, 1, x + 1, 5), RUST)
            pen.line((x, 1, x, 5), COPPER)
            pen.point((x, 1), GOLD)
        pen.rectangle((3, 1, 8, 5), INK)
        pen.line((3, 5, 8, 5), EDGE)
        pen.rectangle((4, 2, 7, 3), "#20e4bd" if active else SHADOW)
        pen.line((4, 2, 7, 2), "#afffec" if active else STEEL)
        save(image, "on" if active else "off")


def cuboid(lo, hi, surface, trim):
    faces = {}
    for face in ("up", "down", "east", "west", "north", "south"):
        texture = surface if face == "up" else "#base" if face == "down" else trim
        width = hi[0] - lo[0]
        height = width if face in ("up", "down") else hi[1] - lo[1]
        faces[face] = {"uv": [0, 0, width, height], "texture": texture}
        if lo[1] == 0 and face != "up":
            faces[face]["cullface"] = face
    return {"from": lo, "to": hi, "faces": faces}


def write(path, data):
    (ASSETS / f"{path}.json").write_text(json.dumps(data, indent=2) + "\n", encoding="utf-8", newline="\n")


def models():
    write("models/block/" + ID, {
        "parent": "minecraft:block/block",
        "textures": {"particle": "#band", "base": BASE + "_base", "band": BASE + "_band",
                     "lid": BASE + "_lid", "lamp": BASE + "_off"},
        "elements": [cuboid([0, 0, 0], [16, 5, 16], "#base", "#band"),
                     cuboid([2, 5, 2], [14, 12, 14], "#lid", "#lamp")]
    })
    write(f"models/block/{ID}_charging", {"parent": BASE, "textures": {"lamp": BASE + "_on"}})
    write("models/item/" + ID, {"parent": BASE})
    write("blockstates/" + ID, {"variants": {
        "charging=false": {"model": BASE}, "charging=true": {"model": BASE + "_charging"}}})


if __name__ == "__main__":
    textures()
    models()

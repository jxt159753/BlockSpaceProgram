"""Generate the original static joint models and their 16×16 textures."""

import json
from pathlib import Path

from PIL import Image, ImageDraw


ASSETS = Path(__file__).resolve().parents[1] / "src/main/resources/assets/blockspaceprogram"
DARK = "#202932"
STEEL = "#526878"
EDGE = "#7b92a0"
LIGHT = "#a6bec7"
COPPER = "#c78449"
COPPER_LIGHT = "#f3ba77"
COPPER_DARK = "#795039"


def texture():
    image = Image.new("RGB", (16, 16), DARK)
    draw = ImageDraw.Draw(image)
    draw.rectangle((1, 1, 14, 14), fill=STEEL)
    draw.line([(1, 14), (1, 1), (14, 1)], fill=LIGHT)
    draw.line([(2, 14), (14, 14), (14, 2)], fill=EDGE)
    for x, y in ((3, 3), (12, 3), (3, 12), (12, 12)):
        draw.point((x, y), fill=DARK)
        draw.point((x, y - 1), fill=LIGHT)
    return image, draw


def save_texture(image, name):
    image.save(ASSETS / f"textures/block/{name}.png")


def save_json(path, value):
    (ASSETS / f"{path}.json").write_text(json.dumps(value, indent=2) + "\n", encoding="utf-8")


def model(name, output):
    block = "blockspaceprogram:block/"
    textures = {face: block + "joint_side" for face in ("down", "up", "west", "east", "particle")}
    textures.update({"north": block + output, "south": block + "joint_mount"})
    save_json(f"models/block/{name}", {"parent": "minecraft:block/cube", "textures": textures})


def variant(model_name, x, y):
    state = {"model": f"blockspaceprogram:block/{model_name}"}
    if x:
        state["x"] = x
    if y:
        state["y"] = y
    return state


def main():
    side, draw = texture()
    draw.rectangle((3, 6, 12, 9), fill=DARK)
    draw.line([(4, 6), (11, 6)], fill=EDGE)
    draw.line([(5, 8), (10, 8)], fill=COPPER)
    save_texture(side, "joint_side")

    mount, draw = texture()
    draw.rectangle((5, 5, 10, 10), fill=DARK)
    draw.rectangle((6, 6, 9, 9), fill=EDGE)
    draw.line([(6, 6), (9, 6)], fill=LIGHT)
    save_texture(mount, "joint_mount")

    bearing, draw = texture()
    draw.ellipse((1, 1, 14, 14), fill=DARK)
    draw.ellipse((2, 2, 13, 13), fill=COPPER_DARK)
    draw.ellipse((3, 3, 12, 12), fill=COPPER)
    draw.arc((3, 3, 12, 12), 175, 325, fill=COPPER_LIGHT)
    draw.ellipse((5, 5, 10, 10), fill=DARK)
    draw.ellipse((6, 6, 9, 9), fill=LIGHT)
    save_texture(bearing, "bearing_output")

    hinge, draw = texture()
    draw.rectangle((1, 5, 14, 10), fill=DARK)
    draw.line([(1, 8), (14, 8)], fill=COPPER_LIGHT)
    for x0, x1 in ((2, 4), (6, 9), (11, 13)):
        draw.rectangle((x0, 6, x1, 10), fill=COPPER_DARK)
        draw.rectangle((x0, 7, x1, 9), fill=COPPER)
        draw.line([(x0, 7), (x1, 7)], fill=COPPER_LIGHT)
    save_texture(hinge, "hinge_output")
    save_texture(hinge.transpose(Image.Transpose.ROTATE_90), "hinge_output_vertical")

    # Models face north. Track where the texture's horizontal and vertical axes land after rotation.
    facings = {
        "north": (0, 0, "z", "x"),
        "east": (0, 90, "x", "z"),
        "south": (0, 180, "z", "x"),
        "west": (0, 270, "x", "z"),
        "up": (270, 0, "y", "x"),
        "down": (90, 0, "y", "x"),
    }
    bearing_states = {}
    hinge_states = {}
    for facing, (x, y, normal, horizontal) in facings.items():
        bearing_states[f"facing={facing}"] = variant("bearing", x, y)
        for axis in "xyz":
            visible = next(other for other in "xyz" if other != normal) if axis == normal else axis
            hinge_states[f"axis={axis},facing={facing}"] = variant("hinge" if visible == horizontal else "hinge_vertical", x, y)

    model("bearing", "bearing_output")
    model("hinge", "hinge_output")
    model("hinge_vertical", "hinge_output_vertical")
    save_json("blockstates/bearing", {"variants": bearing_states})
    save_json("blockstates/hinge", {"variants": hinge_states})
    for name in ("bearing", "hinge"):
        save_json(f"models/item/{name}", {"parent": f"blockspaceprogram:block/{name}"})


if __name__ == "__main__":
    main()

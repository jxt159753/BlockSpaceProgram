"""Generate rotary and linear joint models, their block textures and the telescoping sleeves."""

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


def linear_textures():
    strut, draw = texture()
    for margin, color in enumerate([DARK, COPPER_LIGHT, COPPER, COPPER_DARK, DARK, EDGE, LIGHT], 1):
        draw.ellipse((margin, margin, 15 - margin, 15 - margin), fill=color)
    save_texture(strut, "strut_output")

    carriage, draw = texture()
    draw.rectangle((2, 5, 13, 10), fill=DARK)
    for x, dx in ((2, 1), (13, -1)):
        for y in range(3):
            draw.line([(x + y * dx, 7 - y), (x + (y + 1) * dx, 7 - y)], fill=COPPER_LIGHT)
            draw.line([(x + y * dx, 8 + y), (x + (y + 1) * dx, 8 + y)], fill=COPPER)
    draw.rectangle((6, 6, 9, 9), fill=STEEL)
    draw.rectangle((7, 7, 8, 8), fill=LIGHT)
    save_texture(carriage, "carriage_output")
    save_texture(carriage.transpose(Image.Transpose.ROTATE_90), "carriage_output_vertical")

    cap, draw = texture()
    draw.rectangle((4, 4, 11, 11), fill=DARK)
    draw.rectangle((5, 5, 10, 10), fill=COPPER_DARK)
    draw.line([(5, 10), (5, 5), (10, 5)], fill=COPPER)
    draw.rectangle((7, 7, 8, 8), fill=DARK)
    save_texture(cap, "slide_rail_end")

    for mask in range(4):
        track = Image.new("RGB", (16, 16), DARK)
        draw = ImageDraw.Draw(track)
        for x, color in enumerate([STEEL, DARK, LIGHT, EDGE, STEEL, DARK, COPPER_DARK, COPPER,
                                   COPPER_DARK, DARK, DARK, LIGHT, EDGE, STEEL, DARK, STEEL]):
            draw.line([(x, 0), (x, 15)], fill=color)
        for bit, y, dy in ((1, 0, 1), (2, 15, -1)):
            if mask & bit:
                continue
            for i, color in enumerate([DARK, COPPER_LIGHT, COPPER_DARK, DARK]):
                draw.line([(0, y + dy * i), (15, y + dy * i)], fill=color)
            for x in (2, 12):
                draw.line([(x, y + dy), (x + 1, y + dy)], fill=DARK)
        save_texture(track, f"slide_rail_{mask}")

    # One eight-pixel material band per sleeve and collar. Highlights repeat around the circumference.
    metal = Image.new("RGB", (48, 48), DARK)
    draw = ImageDraw.Draw(metal)
    bands = [(STEEL, EDGE, LIGHT), (EDGE, LIGHT, "#dae7ed"), (LIGHT, "#d2e3e9", "#f4fcff"),
             (COPPER_DARK, COPPER, COPPER_LIGHT), (DARK, STEEL, LIGHT), (COPPER_DARK, COPPER, COPPER_LIGHT)]
    for row, palette in enumerate(bands):
        y = row * 8
        for x in range(48):
            tone = [0, 0, 1, 1, 1, 2, 2, 1, 1, 1, 1, 0][x % 12]
            draw.line([(x, y + 1), (x, y + 6)], fill=palette[tone])
        draw.line([(0, y + 1), (47, y + 1)], fill=palette[2])
        draw.line([(0, y + 6), (47, y + 6)], fill=palette[0])
    metal.save(ASSETS / "textures/entity/telescopic_strut.png")


def main():
    linear_textures()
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
    model("telescopic_strut", "strut_output")
    model("rail_carriage", "carriage_output")
    model("rail_carriage_vertical", "carriage_output_vertical")
    save_json("blockstates/telescopic_strut", {"variants": {
        key: dict(state, model="blockspaceprogram:block/telescopic_strut") for key, state in bearing_states.items()
    }})
    save_json("blockstates/rail_carriage", {"variants": {
        key: dict(state, model=state["model"].replace("hinge", "rail_carriage")) for key, state in hinge_states.items()
    }})
    save_json("models/block/slide_rail", {
        "parent": "minecraft:block/cube_column",
        "textures": {"side": "blockspaceprogram:block/slide_rail_0", "end": "blockspaceprogram:block/slide_rail_end"},
    })
    save_json("blockstates/slide_rail", {"variants": {
        "axis=x": variant("slide_rail", 90, 90),
        "axis=y": variant("slide_rail", 0, 0),
        "axis=z": variant("slide_rail", 90, 0),
    }})

    for name in ("bearing", "hinge", "telescopic_strut", "rail_carriage", "slide_rail"):
        save_json(f"models/item/{name}", {"parent": f"blockspaceprogram:block/{name}"})


if __name__ == "__main__":
    main()

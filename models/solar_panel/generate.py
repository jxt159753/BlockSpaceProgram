"""Regenerate the solar panel textures and Blockbench sources (requires Pillow).

Export both .bbmodel files as Java Block/Item Models in Blockbench for Minecraft 1.21.1.
"""

from base64 import b64encode
import json
from pathlib import Path
from uuid import NAMESPACE_URL, uuid5

from PIL import Image, ImageDraw


MODELS = Path(__file__).resolve().parents[1]
TEXTURES = MODELS.parent / "src/main/resources/assets/blockspaceprogram/textures/block"
FACES = ("north", "east", "south", "west", "up", "down")


def draw_textures():
    cells = Image.new("RGB", (32, 32), "#9AA3AE")
    paint = ImageDraw.Draw(cells)
    paint.rectangle((1, 1, 30, 30), fill="#B8C0CC")
    cells_bounds = ((1, 7), (9, 15), (17, 22), (24, 30))
    for top, bottom in cells_bounds:
        for left, right in cells_bounds:
            paint.rectangle((left, top, right, bottom), fill="#142141")
            paint.rectangle((left + 1, top + 1, right - 1, bottom - 1), fill="#263A76")
            paint.line((left + 1, top + 1, right - 1, top + 1), fill="#405CA3")
            # A thin collector connects each cell to the silver bus.
            paint.line((left + 3, top, left + 3, bottom), fill="#6379AF")
            for x in (left, right):
                for y in (top, bottom):
                    paint.point((x, y), fill="#8B9FB3")

    # Both exposed faces generate power. Retain a thin brace on the rear cell array.
    back = cells.copy()
    paint = ImageDraw.Draw(back)
    paint.rectangle((0, 15, 31, 16), fill="#75808D")
    paint.rectangle((15, 0, 16, 31), fill="#75808D")
    paint.rectangle((14, 14, 17, 17), fill="#A6AFB9")
    for point in ((2, 2), (29, 2), (2, 29), (29, 29)):
        paint.point(point, fill="#555F69")

    edge = Image.new("RGB", (32, 32), "#94A0AB")
    paint = ImageDraw.Draw(edge)
    paint.rectangle((0, 4, 31, 28), fill="#74818E")
    paint.line((0, 26, 31, 26), fill="#556170", width=3)
    for x in (2, 29):
        paint.rectangle((x - 1, 10, x + 1, 22), fill="#B8C0CC")

    # Brass hinge along the edge from which the wing extends.
    hinge = Image.new("RGB", (32, 32), "#734426")
    paint = ImageDraw.Draw(hinge)
    paint.rectangle((0, 4, 31, 23), fill="#E7953B")
    paint.rectangle((0, 6, 31, 11), fill="#FFDB82")
    for x in (1, 10, 19, 28):
        paint.rectangle((x, 0, x + 2, 31), fill="#394557")
        paint.rectangle((x, 4, x + 1, 18), fill="#8999AC")

    paths = {}
    for name, sprite in {"cells": cells, "back": back, "edge": edge, "hinge": hinge}.items():
        path = TEXTURES / f"solar_panel_{name}.png"
        sprite.save(path, optimize=True)
        paths[name] = path
    return paths


def write_model(name, normal, lit, unlit, textures):
    def object_id(object_name):
        return str(uuid5(NAMESPACE_URL, f"blockspaceprogram:{name}/{object_name}"))

    slots = {key: index for index, key in enumerate(textures)}

    def cube(cube_name, start, end, materials):
        return {
            "name": cube_name, "type": "cube", "box_uv": False, "from": start, "to": end, "origin": [8, 8, 8],
            "faces": {face: {"uv": [0, 0, 16, 16], "texture": slots[materials[face]]}
                      if face in materials else {"uv": [0, 0, 0, 0], "texture": None} for face in FACES},
            "uuid": object_id(cube_name), "export": True, "visibility": True,
        }

    elements = []
    for layer in range(3):
        start, end = [0, 0, 0], [16, 16, 16]
        start[normal], end[normal] = 5 + 2 * layer, 7 + 2 * layer
        materials = dict.fromkeys(FACES, "edge")
        materials[lit], materials[unlit] = "cells", "back"
        if layer == 1:
            del materials["north"]  # The hinge fills this face.
        elements.append(cube(f"Panel {layer + 1}", start, end, materials))
    start, end = [0, 0, 0], [16, 16, 2]
    start[normal], end[normal] = 7, 9
    elements.append(cube("Hinge", start, end, dict.fromkeys(FACES, "hinge")))

    project = {
        "meta": {"format_version": "5.0", "model_format": "java_block", "box_uv": False},
        "name": name, "parent": "minecraft:block/block", "java_block_version": "1.21.1",
        "resolution": {"width": 16, "height": 16}, "elements": elements,
        "outliner": [element["uuid"] for element in elements],
        "textures": [
            {
                "name": path.name, "path": f"assets/blockspaceprogram/textures/block/{path.name}", "folder": "block",
                "namespace": "blockspaceprogram", "id": key, "uv_width": 16, "uv_height": 16,
                "particle": key == "hinge", "internal": True, "uuid": object_id(key),
                "source": "data:image/png;base64," + b64encode(path.read_bytes()).decode("ascii"),
            }
            for key, path in textures.items()
        ],
    }
    (MODELS / f"{name}.bbmodel").write_text(json.dumps(project, indent=2) + "\n", encoding="utf-8")


if __name__ == "__main__":
    textures = draw_textures()
    write_model("solar_panel", 1, "up", "down", textures)
    write_model("solar_panel_side", 0, "east", "west", textures)

"""Original 5 by 5 grid, hinge accents and brushed metal atlas. Run with Python 3 and Pillow."""
import json
import random
from pathlib import Path

from PIL import Image, ImageDraw

ASSETS = Path(__file__).resolve().parents[1] / 'src/main/resources/assets/blockspaceprogram'
rng = random.Random(582)
image = Image.new('RGB', (64, 64))
draw = ImageDraw.Draw(image)
# Draw an actual bevel on each edge of the frame. Only these strips are mapped to its front faces.
for y in range(64):
    grain = rng.randint(-4, 4)
    for x in range(64):
        edge = min(x, y, 63 - x, 63 - y)
        value = (120, 80, 71, 42, 94)[min(edge, 4)] + grain + rng.randint(-6, 6)
        image.putpixel((x, y), (value - 9, value, value + 9))
for i in (2, 17, 46, 61):
    for edge in (2, 61):
        for x, y in ((i, edge), (edge, i)):
            draw.rectangle((x - 1, y - 1, x, y), fill='#28313b')
            image.putpixel((x - 1, y - 1), (185, 192, 195))
for i in range(28):
    x = rng.randrange(1, 62)
    y = rng.choice((0, 1, 2, 60, 61, 63))
    draw.line((x, y, x + 1, y), fill='#99a4ab')
# A pair of brass hinge sleeves along the lower edge.
for x in (7, 48):
    for i, color in enumerate(('#4b321b', '#dc9c48', '#99582d', '#502f23')):
        draw.line((x, 60 + i, x + 8, 60 + i), fill=color)
image.save(ASSETS / 'textures/block/grid_fin.png')


def save(path, value):
    (ASSETS / path).write_text(json.dumps(value, indent=2) + '\n', encoding='utf-8')


elements = []


def coords(*values):
    return [round(16 * value, 5) for value in values]


def bar(x0, y0, x1, y1, depth, ends):
    inset = (0.15 - depth) / 2
    front = coords(x0, 1 - y1, x1, 1 - y0)
    sides = coords(0.25, 0.125, 0.375, 0.875)
    faces = {side: {'uv': front if side in ('north', 'south') else sides, 'texture': '#metal'}
             for side in ('north', 'south', *ends)}
    elements.append({'from': coords(x0, y0, 0.85 + inset), 'to': coords(x1, y1, 1 - inset), 'faces': faces})


w = 0.06
thickness = 0.025
# Only faces that can be seen through the grid or from the outside are needed.
for x in (0, 1 - w):
    bar(x, 0, x + w, 1, 0.15, ('east', 'west', 'up', 'down'))
for y in (0, 1 - w):
    bar(w, y, 1 - w, y + w, 0.15, ('up', 'down'))
gap = (1 - 2 * w - 4 * thickness) / 5
for col in range(5):
    x = w + col * (gap + thickness)
    if col:
        bar(x - thickness, w, x, 1 - w, 0.134, ('east', 'west'))
    for row in range(1, 5):
        y = w + row * (gap + thickness)
        bar(x, y - thickness, x + gap, y, 0.118, ('up', 'down'))
save('models/block/grid_fin.json', {
    'parent': 'minecraft:block/block',
    'textures': {'particle': '#metal', 'metal': 'blockspaceprogram:block/grid_fin'},
    'elements': elements
})
save('models/item/grid_fin.json', {
    'parent': 'blockspaceprogram:block/grid_fin',
    'display': {'gui': {'rotation': [18, -26, 0], 'translation': [2.35, 1.7, 0], 'scale': [0.86] * 3}}
})
save('blockstates/grid_fin.json', {
    'variants': {f'facing={side}': {'model': 'blockspaceprogram:block/grid_fin', 'y': i * 90}
                 for i, side in enumerate(('north', 'east', 'south', 'west'))}
})

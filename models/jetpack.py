"""Original item sprite, casing, exhaust and status lamp for the EVA pack."""
import math
from pathlib import Path
from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parents[1] / 'src/main/resources/assets/blockspaceprogram/textures'
STEEL, PALE, DARK, GOLD, CYAN = '#728594', '#dee8e8', '#273347', '#df9738', '#6cfdff'


def save(image, area, name):
    (ROOT / area).mkdir(exist_ok=True)
    image.save(ROOT / area / f'{name}.png')


icon = Image.new('RGBA', (16, 16))
draw = ImageDraw.Draw(icon)
draw.rounded_rectangle((4, 1, 11, 13), 2, fill=PALE, outline=DARK)
draw.rectangle((6, 4, 9, 6), fill=DARK)
draw.line((7, 5, 8, 5), fill=CYAN)
draw.rectangle((5, 9, 10, 10), fill=GOLD)
for x in (1, 11):
    draw.rounded_rectangle((x, 3, x + 3, 12), 1, fill=STEEL, outline=DARK)
    draw.line((x + 1, 4, x + 1, 9), fill=PALE)
    draw.rectangle((x, 11, x + 3, 12), fill=GOLD)
    draw.rectangle((x, 13, x + 3, 14), fill=DARK)
    draw.line((x + 1, 14, x + 2, 14), fill=CYAN)
save(icon, 'item', 'jetpack')

case = Image.new('RGB', (64, 32), STEEL)
draw = ImageDraw.Draw(case)
draw.rectangle((0, 0, 19, 14), fill=DARK)
draw.rectangle((0, 16, 17, 30), fill=STEEL)
draw.rectangle((20, 0, 31, 10), fill=PALE)
draw.rectangle((20, 6, 31, 7), fill=GOLD)
draw.rectangle((26, 2, 30, 4), fill=DARK)
draw.line((27, 3, 29, 3), fill=CYAN)
draw.rectangle((24, 16, 31, 18), fill=CYAN)
draw.rectangle((32, 0, 45, 10), fill=PALE)
for y in (3, 8, 9, 14, 16, 23):
    draw.line((32, y, 45, y), fill=GOLD if y in (8, 14) else DARK)
draw.rectangle((32, 20, 45, 24), fill=DARK)
draw.rectangle((37, 20, 39, 22), fill=CYAN)
save(case, 'entity', 'jetpack')

flame = Image.new('RGBA', (16, 16))
for y in range(16):
    for x in range(16):
        d = math.hypot(x - 7.5, y - 7.5) / 8
        flame.putpixel((x, y), (255, 255, 255, int(255 * max(0, 1 - d * d) ** 2)))
save(flame, 'particle', 'jetpack_flame')

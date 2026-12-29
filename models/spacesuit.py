"""Original EVA suit sprites and humanoid armor UV maps. Run with Pillow."""
from pathlib import Path

from PIL import Image, ImageColor, ImageDraw

ROOT = Path(__file__).resolve().parents[1] / 'src/main/resources/assets/blockspaceprogram/textures'
ARMOR = ROOT / 'models/armor'
ARMOR.mkdir(parents=True, exist_ok=True)

COLORS = dict(zip('KDSMPWOBGHCT', (
    '#182338', '#35445b', '#60788d', '#96b2c0', '#d6e5ea', '#f6fcf8',
    '#f18a2c', '#9e4526', '#ffc957', '#fff4b8', '#54dfee', '#277c9f')))


def sprite(part, rows):
    image = Image.new('RGBA', (16, 16))
    assert len(rows) == 16
    for y, row in enumerate(rows):
        assert len(row) == 16, row
        for x, code in enumerate(row):
            if code != '.':
                image.putpixel((x, y), ImageColor.getrgb(COLORS[code]))
    image.save(ROOT / 'item' / f'spacesuit_{part}.png')


sprite('helmet', [
    '.....KKKKKK.....',
    '...KKWWWWPPKK...',
    '..KWWPPPPPPMMK..',
    '..KWSDDDDDDSMK..',
    '.KPSKKKKKKKKSMK.',
    '.KDKBHGGGGGBKDK.',
    'KPMKHHGGOOOBKMSK',
    'KOCKHGOOBBBBKCTK',
    'KOMKGOBBDDDDKMBK',
    'KSDKBDDSSSSBKDSK',
    '.KPSKKKKKKKKSMK.',
    '.KMWPPDDDDPPPMK.',
    '..KMDWSCCTSWDMK.',
    '...KSDDDDDDSK...',
    '....KKKKKKKK....',
    '................',
])
sprite('chestplate', [
    '....KK....KK....',
    '..KKWPKKKKPWKK..',
    '.KWWPMDDDDMPWWK.',
    'KWPWPPSSSSPPWPMK',
    'KMMWDDPPPPDDMMSK',
    'KGGMDKKKKKKDMOOK',
    'KOODKSCCTGSKDBBK',
    'KPPDKSDDDDSKDPMK',
    'KWMKPMSSSSMPKPMK',
    'KMDKPWWPPPPMKMDK',
    'KDDKOGGKKGOOKDDK',
    'KSSKDSSCCSSDKSSK',
    '.KKKMPMDDMPMKKK.',
    '....KKKKKKKK....',
    '................',
    '................',
])
sprite('leggings', [
    '................',
    '...KKKKKKKKKK...',
    '..KSSSDKCDSSSK..',
    '..KOOOGDDGOOBK..',
    '..KWWPPPPPPMMK..',
    '..KWPMDMMDSMPK..',
    '..KPWWPKKPWPMK..',
    '..KMPPMKKMPPMK..',
    '..KSDDSKKSDDSK..',
    '..KDPMDKKDPMDK..',
    '..KSMMSKKSMMSK..',
    '..KWPMPKKMPPMK..',
    '..KGGOBKKOGOBK..',
    '..KDDDSKKDDDSK..',
    '...KKKK..KKKK...',
    '................',
])
sprite('boots', [
    '................',
    '................',
    '..KKKKKK..KKKKK.',
    '..KDDDDK.KDDDDK.',
    '..KWPMPK.KWPMPK.',
    '..KGGOOK.KGGOOK.',
    '..KPMMPK.KPMMPK.',
    '..KDTCDK.KDTCDK.',
    '.KWPWPMKKWPWPMK.',
    'KWWPPPMKWWPPPMK.',
    'KMPMMMSKMPMMMSK.',
    'KDDSSSDKDDSSSDK.',
    '.KKKKKK.KKKKKK..',
    '................',
    '................',
    '................',
])

# Two pixels per model unit. Each band wraps continuously around a limb.
outer = Image.new('RGBA', (128, 64))
inner = Image.new('RGBA', outer.size)


def panel(image, x, y, w, h, fill, edge=None, radius=0):
    rect = (x, y, x + w - 1, y + h - 1)
    draw = ImageDraw.Draw(image)
    if radius:
        draw.rounded_rectangle(rect, radius, COLORS[fill], COLORS.get(edge))
    else:
        draw.rectangle(rect, COLORS[fill], COLORS.get(edge))


def bands(image, x, y, w, sections):
    for h, color in sections:
        panel(image, x, y, w, h, color)
        y += h


# Helmet shell, raised ear cups and a curved reflection in the gold visor.
panel(outer, 16, 0, 16, 16, 'W', 'P')
panel(outer, 32, 0, 16, 16, 'D')
bands(outer, 0, 16, 64, [(2, 'W'), (9, 'P'), (2, 'M'), (1, 'P'), (1, 'S'), (1, 'K')])
for x in (0, 32):
    panel(outer, x + 3, 19, 10, 9, 'S', 'D', 2)
    panel(outer, x + 69, 20, 6, 7, 'P', 'M', 1)
    panel(outer, x + 70, 22, 4, 2, 'O')
    panel(outer, x + 71, 24, 2, 1, 'C')
panel(outer, 52, 20, 8, 6, 'D', 'M', 1)
for y in (21, 23):
    panel(outer, 54, y, 4, 1, 'S')
panel(outer, 16, 18, 16, 11, 'D', 'K', 2)
panel(outer, 17, 19, 14, 9, 'B', 'K', 2)
for x in range(12):
    h = min(x, 11 - x, 2)
    bands(outer, 18+x, 20, 1, [(2, 'G'), (1+h, 'O'), (1, 'B'), (3-h, 'D')])
panel(outer, 20, 20, 4, 1, 'H')
panel(outer, 19, 21, 2, 2, 'H')
panel(outer, 26, 21, 1, 1, 'W')
panel(outer, 21, 29, 6, 2, 'K')
panel(outer, 23, 29, 2, 1, 'C')

# Jacket, shoulder straps, chest controls, arm patches, cuffs and gloves.
panel(outer, 40, 32, 32, 8, 'D')
bands(outer, 32, 40, 48, [(2, 'S'), (1, 'M'), (11, 'P'), (1, 'M'), (2, 'P'),
                          (1, 'M'), (2, 'O'), (3, 'D'), (1, 'K')])
for x in (41, 53, 65, 77):
    panel(outer, x, 40, 2, 18, 'S')
    panel(outer, x, 43, 2, 2, 'G')
panel(outer, 43, 45, 10, 9, 'S', 'D', 1)
panel(outer, 44, 46, 8, 4, 'K')
panel(outer, 45, 47, 4, 2, 'C')
panel(outer, 50, 47, 1, 1, 'G')
for x in (45, 48, 50):
    panel(outer, x, 51, 1, 1, 'M')
panel(outer, 45, 58, 6, 5, 'S', 'K')
panel(outer, 47, 60, 2, 1, 'C')
panel(outer, 88, 32, 8, 8, 'W')
panel(outer, 96, 32, 8, 8, 'D')
bands(outer, 80, 40, 32, [(2, 'W'), (2, 'P'), (2, 'O'), (1, 'B'), (4, 'P'), (1, 'M'),
                          (1, 'S'), (1, 'M'), (3, 'P'), (1, 'S'), (2, 'O'), (1, 'K'), (2, 'S'), (1, 'D')])
panel(outer, 81, 47, 6, 5, 'T', 'D', 1)
panel(outer, 83, 48, 2, 3, 'W')
panel(outer, 82, 49, 4, 1, 'W')

# Trousers use the inner layer. Only the waist extends onto the torso.
panel(inner, 32, 58, 48, 6, 'S')
panel(inner, 56, 32, 16, 8, 'D')
panel(inner, 8, 32, 8, 8, 'D')
panel(inner, 16, 32, 8, 8, 'M')
bands(inner, 0, 40, 32, [(1, 'S'), (2, 'M'), (5, 'P'), (1, 'M'), (2, 'S'),
                         (1, 'D'), (1, 'S'), (1, 'M'), (6, 'P'), (2, 'M'), (2, 'S')])
for x in (15, 24):
    panel(inner, x, 40, 1, 24, 'S')
panel(inner, 1, 43, 6, 6, 'M', 'S')
panel(inner, 2, 44, 4, 2, 'W')
panel(inner, 9, 48, 6, 7, 'M', 'D', 1)
panel(inner, 10, 49, 4, 2, 'P')

# Boot collars, ankle latches, reinforced toes and soles.
panel(outer, 16, 32, 8, 8, 'K')
bands(outer, 0, 55, 32, [(1, 'D'), (2, 'O'), (2, 'P'), (1, 'M'), (1, 'S'), (2, 'K')])
panel(outer, 2, 57, 4, 4, 'S', 'D')
panel(outer, 3, 58, 2, 1, 'C')
panel(outer, 9, 59, 5, 2, 'W')
# Shade both sides of the seam where the mirrored boot meshes overlap.
for x in (14, 24):
    bands(outer, x, 55, 2, [(1, 'K'), (2, 'B'), (3, 'S'), (1, 'D'), (2, 'K')])
for index, image in enumerate((outer, inner), 1):
    image.save(ARMOR / f'spacesuit_layer_{index}.png')

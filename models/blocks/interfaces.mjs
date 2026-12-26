import { Tile, ink, dark, steel, silver, white, gold, orange, red, shade } from './pixel.mjs';

// Signed distance from the centre of the seal, in pixels. A filled port has
// the same outer track as an open one, with flush plates across its centre.
function track(mask, x, y) {
    const u = x - 15.5, v = y - 15.5;
    if (mask === 0) return Math.max(Math.abs(u), Math.abs(v), (Math.abs(u) + Math.abs(v)) / 1.414) - 10;
    if (mask === 15) return Infinity;
    if ([5, 7, 13].includes(mask)) return u;
    if ([10, 11, 14].includes(mask)) return v;
    const a = mask & 2 ? u : -u;
    const b = mask & 4 ? v : -v;
    if (!(mask & 5)) return Math.hypot(Math.min(0, a), b);
    if (!(mask & 10)) return Math.hypot(a, Math.min(0, b));
    return Math.max(-a, -b, (10 - a - b) / 1.414);
}

function dockingFace(mask) {
    const t = new Tile(dark);
    const trim = [ink, silver, white, 0xb6c7d3, steel, 0x354557];
    t.rect(0, 0, 31, 31, (x, y) => {
        const edge = Math.min(mask & 1 ? 32 : y, mask & 2 ? 32 : 31 - x,
            mask & 4 ? 32 : 31 - y, mask & 8 ? 32 : x);
        if (edge < trim.length) return trim[edge];
        const seam = Math.min(y, 31 - y, x, 31 - x);
        return seam === 0 ? 0x1f2b3a : seam === 1 ? steel : 0x435265;
    });
    if (mask === 0) {
        t.plate(6, 6, 25, 25, ink, -15, 5);
        t.plate(10, 10, 21, 21, 0x394c60, -32, 3);
        t.line(15, 10, 15, 21, ink);
        t.line(16, 10, 16, 21, steel);
    } else if (mask === 15) {
        t.plate(1, 1, 30, 30, 0x485a6b, 12, 2);
        t.bolts([4, 26], [4, 25]);
    } else {
        t.bolts([6, 24], [6, 23]);
    }
    // Silver seat, black elastomer and a chamfered gold contact strip.
    const layers = [0xffd35c, 0xffe999, 0xfbb337, 0xb35e1b, 0x613919, ink, ink, 0x8094a8];
    for (let y = 0; y < 32; y++) for (let x = 0; x < 32; x++) {
        const d = Math.floor(Math.abs(track(mask, x, y)) * (mask ? 1 : 1.6));
        if (d < layers.length) t.pixels[y][x] = layers[d];
    }
    if (!mask) {
        t.bolts([2, 28], [2, 27]);
        for (const x of [0, 28]) t.plate(x, 12, x + 3, 19, white);
        for (const y of [0, 28]) t.plate(12, y, 19, y + 3, white);
    }
    // Keyways are on the outside of the assembly. No cross-bars over a joint.
    for (let side = 0; side < 4; side++) {
        if (mask & (1 << side) || !mask) continue;
        for (let x = 11; x <= 20; x++) for (let y = 0; y < 7; y++) {
            const color = x === 11 || x === 20 ? ink : y < 3 ? dark : y < 5 ? white : steel;
            const u = side === 1 || side === 2 ? 31 - y : y;
            if (side % 2) t.pixels[x][u] = color;
            else t.pixels[u][x] = color;
        }
    }
    return t;
}

// Each address uses the top, right, bottom and left bits in face-local UV order.
dockingFace(0).save('docking_interface_front');
const atlas = new Tile(ink, 128);
for (let mask = 1; mask < 16; mask++) {
    atlas.paste(dockingFace(mask), (mask % 4) * 32, (mask >> 2) * 32);
}
atlas.save('docking_interface_links');

// A red and ivory band wraps over the actual separation edge on all four sides.
const clamp = (x, y) => (x + y) % 8 < 3 ? 0xffedcf : 0xd63833;

function collar(name, paint, accent) {
    const t = new Tile();
    t.plate(0, 0, 31, 4, steel);
    t.plate(0, 1, 31, 3, accent, 22);
    if (name === 'separation_interface') t.rect(0, 0, 31, 3, clamp);
    t.plate(0, 6, 31, 24, paint, 32, 1);
    t.plate(0, 26, 31, 31, steel);
    t.rect(0, 29, 31, 30, dark);
    // Four bays around the circumference. The narrow coloured lip always faces out.
    t.plate(7, 9, 24, 21, shade(paint, -30), -34, 2);
    t.plate(9, 11, 22, 19, dark, -22, 1);
    for (const y of [12, 17]) t.plate(11, y, 20, y + 2, steel, 25);
    t.line(11, 15, 20, 15, silver);
    t.bolts([3, 27], [8, 20]);
    t.save(name + '_side');
}

collar('docking_interface', 0xaebfcd, gold);
collar('separation_interface', 0x657285, red);
collar('fairing_base', white, orange);

const back = new Tile();
back.plate(0, 0, 31, 31, steel);
back.plate(2, 2, 29, 29, dark, -20, 3);
back.plate(5, 5, 26, 26, 0x45566b, 22, 2);
back.bolts([7, 23], [7, 22]);
back.plate(11, 13, 20, 18, ink, -16, 1);
for (const x of [13, 15, 17]) back.line(x, 15, x, 16, silver);
back.save('connector_back');

// The release plate is one piece. The impulse is perpendicular to this face.
const split = new Tile();
split.plate(0, 0, 31, 31, steel);
split.plate(1, 1, 30, 30, 0x722433, 32, 2);
split.plate(4, 4, 27, 27, 0x351e28, -18, 4);
split.plate(6, 6, 25, 25, red, 43, 3);
split.plate(10, 10, 21, 21, 0xb12f32, -36, 3);
split.plate(12, 12, 19, 19, 0xd94138, 31, 2);
for (const i of [1, 28]) {
    split.rect(6, i, 25, i + 2, clamp);
    split.rect(i, 6, i + 2, 25, clamp);
}
for (const x of [2, 26]) for (const y of [2, 26]) {
    split.plate(x, y, x + 3, y + 3, dark, -18, 1);
    split.plate(x + 1, y + 1, x + 2, y + 2, silver, 48);
}
split.save('separation_interface_front');

// The jettison axis belongs to the assembly, not to the base's block state.
const base = new Tile();
base.plate(0, 0, 31, 31, white);
base.plate(2, 2, 29, 29, steel, -44, 7);
base.plate(4, 4, 27, 27, 0xb2c0ca, 44, 6);
base.plate(6, 6, 25, 25, dark, -20, 5);
base.plate(8, 8, 23, 23, white, 29, 4);
base.bolts([2, 28], [2, 27]);
base.plate(12, 12, 19, 19, 0xb2c0ca, -22, 2);
base.plate(14, 14, 17, 17, white, 19, 1);
for (const y of [1, 25]) {
    base.plate(12, y, 19, y + 5, orange, 33);
    base.rect(14, y + 2, 17, y + 3, 0x983c23);
}
for (const x of [1, 25]) {
    base.plate(x, 12, x + 5, 19, orange, 33);
    base.rect(x + 2, 14, x + 3, 17, 0x983c23);
}
base.save('fairing_base_front');

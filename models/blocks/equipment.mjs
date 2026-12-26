import { Tile, ink, dark, steel, silver, white, gold, red, shade } from './pixel.mjs';

// The bus bars run from the two polarised terminals to the bank of cells.
function batteryCase() {
    const t = new Tile();
    t.plate(0, 0, 31, 31, dark, 22);
    for (const y of [0, 26]) {
        t.plate(0, y, 31, y + 5, steel, 35);
        t.bolts([2, 28], [y + 1]);
    }
    return t;
}

const bank = batteryCase();
bank.plate(2, 6, 29, 25, ink, -15, 2);
for (const x of [4, 10, 16, 22]) {
    bank.plate(x + 1, 7, x + 4, 24, silver, 22);
    bank.rect(x, 9, x + 5, 22, a => [0x105160, 0x28b7bd, 0x85ffe5, 0x32daba, 0x15928e, 0x123e51][a - x]);
    bank.line(x, 19, x + 5, 19, 0x116776);
}
bank.plate(6, 1, 12, 4, red);
bank.plate(19, 1, 25, 4, dark);
bank.save('battery_front');
const vents = batteryCase();
vents.plate(4, 7, 27, 24, ink, -14, 2);
for (const y of [9, 13, 17, 21]) vents.plate(6, y, 25, y + 2, steel, 24);
vents.save('battery_side');
const poles = new Tile();
poles.plate(0, 0, 31, 31, steel);
poles.plate(2, 2, 29, 29, dark, -25, 3);
poles.bolts([3, 27], [3, 26]);
for (const x of [5, 18]) {
    poles.plate(x, 7, x + 8, 16, x === 5 ? red : 0x161d29, 26, 2);
    poles.plate(x + 1, 8, x + 7, 14, x === 5 ? 0xe9a55d : silver, 45, 1);
    poles.rect(x + 1, 20, x + 7, 21, white);
}
poles.rect(9, 18, 10, 23, white);
poles.faceNorth();
poles.save('battery_top');

// The avionics are omnidirectional. Use shielded boards instead of directional optics.
const core = new Tile();
core.plate(0, 0, 31, 31, white, 31);
core.plate(0, 3, 31, 28, 0xb9c9d5, 20);
core.plate(2, 6, 29, 25, steel, -44, 4);
core.plate(3, 7, 28, 24, ink, -15, 4);
core.plate(5, 9, 26, 22, 0x205c55, 23, 2);
for (const x of [7, 17]) {
    for (let i = 1; i < 8; i += 2) core.line(x + i, 10, x + i, 21, 0xd5ac61);
    core.plate(x, 12, x + 7, 19, dark, 25);
    core.plate(x + 1, 13, x + 6, 18, 0x172129, 13);
    core.pixels[14][x + 2] = silver;
}
core.bolts([2, 28], [2, 27]);
core.save('probe_core_side');

const board = new Tile();
board.plate(0, 0, 31, 31, white);
board.plate(3, 3, 28, 28, 0x245259, -36, 4);
board.bolts([3, 27], [3, 26]);
for (let i = 9; i <= 23; i += 3) {
    board.line(i, 4, i, 27, 0x4a8e87);
    board.line(4, i, 27, i, 0x4a8e87);
    board.rect(i, 6, i + 1, 25, gold);
    board.rect(6, i, 25, i + 1, gold);
}
board.plate(8, 8, 23, 23, ink, 15, 1);
board.plate(11, 11, 20, 20, steel, 28);
board.plate(12, 12, 19, 19, 0x69c4bd, 27);
board.pixels[21][10] = white;
board.save('probe_core_top');
const underside = new Tile();
underside.plate(0, 0, 31, 31, white);
underside.plate(3, 3, 28, 28, silver, -25, 2);
underside.bolts([5, 25], [5, 24]);
for (const x of [8, 18]) {
    underside.plate(x, 8, x + 5, 23, dark, -20);
    for (let y = 10; y < 23; y += 3) underside.line(x + 2, y, x + 3, y, gold);
}
underside.save('probe_core_bottom');

// The isotope capsule has a copper jacket and graphite cooling fins.
const barrel = new Tile(0xc96b35);
for (const x of [1, 11, 21]) barrel.plate(x, 1, x + 9, 30, 0xbe5e37, 53);
for (const y of [4, 24]) barrel.plate(0, y, 31, y + 3, 0xffac58, 49);
barrel.save('radioisotope_generator_barrel');
const fins = new Tile();
for (let y = 0; y < 32; y += 4) fins.plate(0, y, 31, y + 2, 0x414451, 27);
fins.save('radioisotope_generator_fins');
const cap = new Tile();
cap.plate(0, 0, 31, 31, 0xac5b38, 46);
cap.plate(2, 2, 29, 29, dark, 24, 5);
cap.plate(4, 4, 27, 27, gold, 33, 7);
cap.bolts([2, 28], [2, 27]);
for (let y = 5; y <= 26; y++) for (let x = 5; x <= 26; x++) {
    const u = x - 15.5, v = y - 15.5, r = Math.hypot(u, v);
    if (r < 2 || (r > 4 && r < 10 && Math.sin(3 * Math.atan2(v, u)) < 0)) cap.pixels[y][x] = ink;
}
cap.save('radioisotope_generator_cap');

// Both pressure bulkheads fit the same frame and gasket.
for (const glass of [true, false]) {
    const t = new Tile();
    t.plate(0, 0, 31, 31, silver, 26);
    t.plate(2, 2, 29, 29, steel, -25, 4);
    t.plate(3, 3, 28, 28, 0xab7447, 35, 4);
    t.plate(4, 4, 27, 27, dark, -18, 4);
    t.bolts([2, 28], [2, 27]);
    if (glass) {
        t.rect(5, 5, 26, 26, (x, y) => {
            const d = Math.min(x - 5, 26 - x) + Math.min(y - 5, 26 - y);
            if (d < 4) return dark;
            if (x + y === 21 || x + y === 24 || x + y === 25 || x + y === 42) return 0x76bdf6ff;
            return x === 5 || y === 5 ? 0x75223e51 : 0x283baccf;
        });
    } else {
        t.plate(5, 5, 26, 26, 0x8397a8, 28, 4);
        t.plate(8, 8, 23, 23, 0xaebfcb, 30, 3);
        for (const y of [12, 17]) t.plate(10, y, 21, y + 2, 0x8397a8, -24);
    }
    t.save(glass ? 'tank_window' : 'tank_wall');
}

// Staggered hexagonal ceramic tiles interlock across the block boundary.
const shield = new Tile(0x1c1721);
const ceramics = [0x46353a, 0x50383b, 0x3c3035, 0x503d3d];
for (const [i, base] of ceramics.entries()) {
    const cx = (i % 2) * 16 + (i < 2 ? 8 : 0), cy = i < 2 ? 8 : 24;
    for (let y = -10; y <= 10; y++) for (let x = -7; x <= 7; x++) {
        const edge = Math.min(7 - Math.abs(x), 10 - Math.abs(y) - Math.round(2 * Math.abs(x) / 3));
        if (edge < 0) continue;
        const light = edge === 0 ? (y < 0 ? 26 : -13) : (x * 17 + y * 29) % 4;
        shield.pixels[(cy + y + 32) % 32][(cx + x + 32) % 32] = shade(base, light);
    }
}
shield.save('heat_shield');

import { Tile, ink, dark, steel, silver, white, gold, orange, cyan } from './pixel.mjs';

// A blue drafting mat held between two straightedges, with a dimensioned rocket profile.
const table = new Tile();
table.plate(0, 0, 31, 31, silver);
table.plate(2, 2, 29, 29, dark, -24);
table.rect(3, 3, 28, 28, (x, y) => (x + 2) % 5 === 0 || (y + 2) % 5 === 0 ? 0x256dac : 0x194e93);
for (let i = 4; i <= 27; i += 2) {
    table.line(i, 0, i, i % 8 === 0 ? 2 : 1, dark);
    table.line(0, i, i % 8 === 0 ? 2 : 1, i, dark);
}
for (let i = 0; i < 2; i++) {
    const sign = i ? 1 : -1, x = 15 + i;
    table.line(x, 5, x + 3 * sign, 10, white);
    table.line(x + 3 * sign, 10, x + 3 * sign, 22, white);
    table.line(x + 3 * sign, 16, x + 6 * sign, 20, white);
    table.line(x + 6 * sign, 20, x + 6 * sign, 23, white);
    table.line(x + 6 * sign, 23, x + 3 * sign, 21, white);
    table.line(x + sign, 23, x + 2 * sign, 25, cyan);
}
for (const y of [11, 18, 22]) table.line(12, y, 19, y, white);
table.rect(15, 13, 16, 15, cyan);
table.line(13, 25, 18, 25, cyan);
table.line(7, 5, 7, 23, cyan);
for (const y of [5, 11, 18, 23]) table.line(6, y, 8, y, white);
table.faceNorth();
for (const x of [0, 28]) for (const y of [5, 21]) table.plate(x, y, x + 3, y + 5, orange, 40);
table.save('assembly_table_top');

const drawers = new Tile();
drawers.plate(0, 0, 31, 4, silver);
drawers.rect(4, 0, 27, 2, 0x2c7dcd);
drawers.line(5, 0, 26, 0, cyan);
for (const x of [0, 27]) {
    drawers.plate(x, 6, x + 4, 28, steel);
    drawers.plate(x, 28, x + 4, 31, dark, 16);
    drawers.bolts([x + 1], [7, 24]);
}
drawers.plate(6, 7, 25, 14, 0x456689, 27);
drawers.plate(6, 16, 25, 28, 0x344e6c, 25);
for (const y of [9, 18]) {
    drawers.rect(9, y, 22, y + 3, ink);
    drawers.plate(10, y, 21, y + 2, silver);
}
drawers.rect(8, 24, 13, 25, 0x227bca);
drawers.rect(20, 24, 23, 25, orange);
drawers.save('assembly_table_side');

// Only the two long faces open. The ends carry the slide rails and the mat clamps.
drawers.rect(6, 7, 25, 28, 0x344e6c);
drawers.plate(8, 9, 23, 26, dark, -22, 2);
for (const x of [10, 15, 20]) drawers.plate(x, 11, x + 2, 24, 0x46627d, 23);
for (const x of [5, 21]) drawers.plate(x, 0, x + 5, 5, orange, 33);
drawers.save('assembly_table_end');

// A heavy blast grate with centreline brackets, scorched exhaust slots and a braced base.
const hazard = (x, y) => (x + y) % 8 < 4 ? gold : 0x252837;
const pad = new Tile();
pad.plate(0, 0, 31, 31, steel, 22);
pad.plate(2, 2, 29, 29, dark, -28, 3);
pad.plate(5, 5, 26, 26, ink, -16, 3);
for (let y = 8; y <= 24; y += 3) {
    pad.line(7, y, 24, y, steel);
    pad.line(7, y + 1, 24, y + 1, 0x303a49);
}
pad.rect(15, 6, 16, 25, ink);
for (const i of [1, 28]) {
    pad.rect(5, i, 26, i + 2, hazard);
    pad.rect(i, 5, i + 2, 26, hazard);
}
for (const x of [7, 24]) for (const y of [7, 24]) {
    const dx = x === 7 ? 1 : -1, dy = y === 7 ? 1 : -1;
    for (let i = 0; i < 2; i++) {
        pad.line(x, y + i * dy, x + 5 * dx, y + i * dy, white);
        pad.line(x + i * dx, y, x + i * dx, y + 5 * dy, white);
    }
}
pad.bolts([2, 28], [2, 27]);
pad.save('launch_pad_top');

const truss = new Tile();
truss.plate(0, 0, 31, 6, steel);
truss.rect(0, 1, 31, 4, hazard);
truss.plate(0, 27, 31, 31, steel);
for (let y = 9; y < 27; y += 3) truss.line(2, y, 29, y, 0x2e3a44);
for (let x = 0; x < 5; x++) {
    const c = [0x353f50, silver, 0x75869a, 0x75869a, dark][x];
    truss.line(x + 1, 7, x + 13, 26, c);
    truss.line(30 - x, 7, 18 - x, 26, c);
}
for (const x of [0, 27]) truss.plate(x, 7, x + 4, 26, steel, 20);
truss.plate(11, 22, 20, 27, gold);
truss.bolts([1, 29], [8, 23]);
truss.save('launch_pad_side');

// The display sits above a bank of physical keys. Keep the glass green and the case graphite.
const mint = 0x72ffcf, emerald = 0x2caa91;
function consolePanel() {
    const t = new Tile();
    t.plate(0, 0, 31, 31, 0x425361, 28, 1);
    t.plate(2, 2, 29, 22, ink, -20, 2);
    t.rect(4, 4, 27, 20, (x, y) => y % 4 === 0 || x % 4 === 0 ? 0x125452 : 0x0f3d42);
    t.rect(4, 24, 18, 29, ink);
    for (let x = 5; x <= 17; x += 3) {
        t.line(x, 25, x + 1, 25, silver);
        t.line(x, 27, x + 1, 27, steel);
    }
    t.plate(21, 25, 23, 28, silver);
    t.plate(25, 25, 27, 28, orange);
    return t;
}

// Fixed ground-station emblem. Do not draw a ship position, radar sweep or signal meter.
const terminal = consolePanel();
terminal.rect(8, 18, 19, 19, emerald);
terminal.line(13, 14, 11, 17, mint);
terminal.line(14, 14, 16, 17, mint);
for (let x = 0; x < 10; x++) {
    terminal.line(8 + x, 6 + x, 8 + x, 6 + x + Math.round(Math.sqrt(x * (9 - x))), mint);
}
terminal.line(12, 11, 16, 7, mint);
terminal.rect(15, 7, 16, 8, white);
for (const r of [4, 8]) {
    for (let x = 0; x <= r; x++) {
        const y = Math.round(Math.sqrt(r * r - x * x));
        terminal.line(16 + x, 13 - y, 16 + x, 14 - y, emerald);
        terminal.line(16 + y, 13 - x, 17 + y, 13 - x, mint);
    }
}
terminal.save('flight_terminal_side');

const panel = new Tile();
panel.plate(0, 0, 31, 31, 0x425361, 28, 1);
panel.plate(3, 3, 28, 28, dark, -20, 2);
for (let y = 6; y < 21; y += 3) panel.plate(6, y, 25, y + 2, ink, -19);
panel.plate(6, 23, 25, 26, 0x1c847b, 20);
panel.save('flight_terminal_end');

const lid = new Tile();
lid.plate(0, 0, 31, 31, 0x425361, 28, 1);
lid.plate(3, 3, 28, 28, 0x196365, 29, 3);
lid.plate(5, 5, 26, 26, dark, -28, 3);
for (const x of [8, 17]) {
    for (let y = 8; y <= 22; y += 3) lid.plate(x, y, x + 6, y + 2, ink, -26);
}
lid.bolts([2, 28], [2, 27]);
lid.save('flight_terminal_top');

for (const [name, color] of [['assembly_table', steel], ['launch_pad', dark], ['flight_terminal', 0x3b4a56]]) {
    const base = new Tile();
    base.plate(0, 0, 31, 31, color, 19);
    base.plate(4, 4, 27, 27, dark, -18, 2);
    base.bolts([2, 28], [2, 27]);
    for (let y = 8; y <= 24; y += 4) base.plate(8, y, 23, y + 2, ink, -14);
    base.save(name + '_bottom');
}

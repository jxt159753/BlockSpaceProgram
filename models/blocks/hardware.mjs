import { Tile, ink, dark, steel, silver, white, gold, orange, red } from './pixel.mjs';

// The pack is made of a mounting shoe, two folded fabric sections and webbing.
const pack = new Tile();
pack.plate(0, 0, 15, 15, dark, 26);
pack.plate(2, 3, 13, 12, steel, 19);
pack.bolts([3, 11], [6]);
pack.plate(16, 0, 31, 15, 0xd7431b, 29, 1);
pack.plate(18, 2, 29, 13, orange, 25, 1);
for (const y of [5, 10]) {
    pack.line(19, y, 28, y, 0xc24721);
    pack.line(19, y + 1, 28, y + 1, 0xff9954);
}
pack.plate(16, 16, 31, 31, 0x884137, 21);
pack.plate(17, 18, 30, 28, 0xb95226, 21);
pack.rect(16, 22, 31, 24, dark);
pack.plate(21, 20, 26, 26, silver);
pack.rect(22, 22, 25, 24, dark);
pack.plate(0, 16, 15, 31, 0xe7d4a7, 33);
for (let y = 17; y < 31; y += 2) {
    for (const x of [2, 13]) pack.pixels[y][x] = 0x977254;
}
pack.save('parachute');

// Blue fabric with a two-point harness and a central release buckle.
const seat = new Tile();
seat.plate(0, 0, 15, 15, steel, 22);
seat.bolts([1, 13], [1, 12]);
for (const x of [4, 10]) seat.plate(x, 1, x + 1, 14, dark, 17);
seat.plate(0, 16, 15, 18, steel);
seat.line(6, 17, 9, 17, orange);
seat.plate(0, 19, 5, 21, steel);
seat.plate(6, 19, 15, 21, dark);
seat.plate(16, 0, 25, 9, 0x246084, 24);
seat.plate(16, 10, 25, 12, 0x224d6b, 17);
seat.plate(16, 13, 25, 21, dark, 18);
seat.plate(0, 22, 9, 28, 0x246084, 20);
seat.plate(10, 22, 19, 28, steel, 22);
seat.plate(12, 23, 17, 27, dark, -17);
seat.plate(20, 22, 22, 28, dark, 18);
for (const x of [1, 7]) {
    seat.rect(x, 22, x + 1, 28, orange);
    seat.rect(x + 16, 3, x + 17, 9, orange);
}
seat.rect(19, 3, 22, 4, steel);
seat.rect(20, 3, 21, 4, red);
seat.plate(26, 0, 27, 5, silver);
seat.rect(26, 0, 27, 1, orange);
seat.plate(26, 6, 31, 7, steel);
seat.rect(26, 8, 27, 9, silver);
seat.save('command_seat');

// Caution bands on the pivot, machined shaft and a ribbed, nonslip foot.
const mount = new Tile();
mount.plate(0, 0, 15, 15, 0xadbfcb);
mount.plate(3, 3, 12, 12, steel, -22, 2);
mount.bolts([1, 13], [1, 12]);
mount.plate(16, 0, 31, 15, steel);
mount.rect(16, 5, 31, 10, (x, y) => (x + y) % 8 < 4 ? gold : dark);
mount.plate(0, 16, 31, 31, steel);
mount.plate(8, 17, 23, 31, silver);
mount.rect(11, 18, 13, 30, white);
mount.rect(20, 18, 22, 30, 0x8396a1);
mount.save('landing_leg');
const piston = new Tile();
piston.rect(0, 0, 31, 15, (x, y) => [dark, steel, silver, white, silver, silver, steel, dark][(x >> 1) % 8]);
piston.rect(0, 12, 31, 14, orange);
piston.plate(0, 16, 31, 31, dark, 24);
for (let y = 18; y <= 28; y += 4) piston.plate(2, y, 29, y + 2, 0x414d5c, 22);
piston.save('landing_leg_stowed');

// Separate the cool manifold from the four copper nozzles and their dark bores.
const rcs = new Tile(dark);
rcs.plate(0, 0, 11, 11, silver);
rcs.bolts([1, 9], [1, 8]);
rcs.plate(3, 3, 8, 8, steel, -28, 1);
rcs.rect(0, 12, 11, 13, steel);
rcs.plate(13, 0, 18, 5, white);
rcs.rect(15, 2, 16, 3, steel);
rcs.plate(20, 0, 25, 5, 0x74889f);
rcs.plate(27, 0, 30, 2, silver);
rcs.rect(13, 8, 15, 9, gold);
rcs.plate(18, 8, 21, 9, 0xcb6b3b);
rcs.rect(24, 8, 27, 11, ink);
rcs.line(13, 12, 18, 12, 0xf3ba79);
rcs.line(20, 12, 20, 15, 0xd18952);
rcs.rect(22, 13, 27, 14, 0xbd5f31);
rcs.rect(27, 15, 30, 16, 0x382c2c);
rcs.rect(22, 16, 25, 17, 0x733722);
rcs.save('rcs_quad');

// Segments use separate UV strips for the flange, wall, liner and hot lip.
const nozzle = new Tile();
nozzle.plate(0, 0, 31, 7, steel);
nozzle.bolts([2, 9, 21, 28], [2]);
for (let x = 0; x < 32; x += 4) {
    nozzle.plate(x, 8, x + 3, 15, 0x414c61, 22);
    nozzle.line(x, 16, x, 23, 0x252938);
    nozzle.plate(x, 24, x + 3, 28, 0xbe673e, 37);
}
nozzle.rect(0, 29, 31, 31, 0x874733);
nozzle.line(0, 30, 31, 30, 0xffbd74);
nozzle.save('nozzle_segment');

// The placed cone uses a procedural shell. Give its inventory silhouette the same cap and rim.
const cone = new Tile(null);
for (let y = 1; y <= 28; y++) {
    const w = Math.round(1 + 11 * Math.sin((y - 1) * Math.PI / 54));
    cone.rect(16 - w, y, 15 + w, y, y < 6 ? ink : dark);
    if (w > 1) cone.rect(17 - w, y, 14 + w, y, x => {
        const u = (x - 15.5) / w;
        if (y < 6) return u < 0 ? steel : dark;
        if (u < -0.6) return 0xb7c6d1;
        if (u < -0.2) return 0xf6faf9;
        return u < 0.35 ? white : silver;
    });
}
cone.plate(3, 27, 28, 30, steel, 41, 1);
cone.line(6, 28, 19, 28, silver);
cone.save('nose_cone', 'item');

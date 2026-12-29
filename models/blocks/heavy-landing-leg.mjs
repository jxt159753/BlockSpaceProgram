// Run with Node 22+. Keep the stowed parts on the shared sprite so the animated leg replaces them in flight.
import { writeFileSync } from 'node:fs';
import { Tile, ink, dark, steel, silver, white, gold, orange } from './pixel.mjs';

const mount = new Tile();
mount.plate(0, 0, 15, 15, dark, 22);
mount.plate(2, 2, 13, 13, steel, -24, 2);
mount.plate(4, 4, 11, 11, dark, 18, 1);
mount.bolts([1, 13], [1, 12]);
mount.plate(16, 0, 31, 15, 0xbc481c, 32);
mount.plate(17, 1, 30, 14, orange, 30);
mount.rect(16, 6, 31, 9, (x, y) => (x + y) % 8 < 4 ? ink : gold);
mount.bolts([18, 28], [2, 11]);
mount.plate(0, 16, 15, 31, steel);
mount.plate(2, 17, 13, 30, silver, 30, 1);
mount.rect(4, 18, 5, 29, white);
mount.rect(0, 24, 15, 26, dark);
mount.plate(16, 16, 31, 31, dark, 32);
for (const x of [18, 26]) mount.plate(x, 17, x + 3, 30, orange, 32);
mount.save('heavy_landing_leg');

const plate = [0, 0, 8, 8], pivot = [8, 0, 16, 8], shaft = [0, 8, 8, 16], ribs = [8, 8, 16, 16];
const directions = ['north', 'south', 'east', 'west', 'up', 'down'];

function box(from, to, uv, texture = '#metal') {
    const faces = Object.fromEntries(directions.map(face => [face, {texture, uv}]));
    return {from, to, faces};
}

function save(suffix, elements) {
    const metal = 'blockspaceprogram:block/heavy_landing_leg';
    const textures = {particle: metal, metal};
    if (suffix) textures.stowed = 'blockspaceprogram:block/landing_leg_stowed';
    const model = {parent: 'minecraft:block/block', textures, elements};
    const path = new URL('../../src/main/resources/assets/blockspaceprogram/models/block/heavy_landing_leg' +
        suffix + '.json', import.meta.url);
    // Keep coordinates and UV rectangles together on one line.
    const json = JSON.stringify(model, null, 2).replace(/\[[\d.,\s]+\]/g, a => '[' + JSON.parse(a).join(', ') + ']');
    writeFileSync(path, json + '\n');
}

save('', [
    box([0, 12, 0], [16, 16, 16], plate),
    box([1, 9, 1], [15, 12, 15], pivot),
    box([2, 8, 2], [14, 9, 14], ribs),
    box([4, 6, 4], [12, 8, 12], plate),
    box([5.2, 4, 5.2], [10.8, 6, 10.8], shaft),
]);

save('_side', [
    box([0, 0, 12], [16, 16, 16], plate),
    box([1, 1, 8], [15, 15, 12], ribs),
    box([1.5, 11, 1.5], [5.2, 16, 9], pivot),
    box([10.8, 11, 1.5], [14.5, 16, 9], pivot),
    // The pivot pin stays between the orange cheeks as the cylinder swings clear.
    box([4, 13, 0], [12, 15.8, 3.75], shaft),
    box([6, 3, 7.5], [10, 6, 9], shaft),
    box([5.2, 10, 0.2], [10.8, 16, 5.8], plate, '#stowed'),
    box([5.76, 7.6, 0.56], [10.24, 10, 5.04], [4, 1, 12, 7], '#stowed'),
    box([6.2, 5.6, 1], [9.8, 7.6, 4.6], pivot, '#stowed'),
    // Fold the broad octagonal pad upright against the sleeves.
    box([2.4, 2.4, 0], [13.6, 8.8, 2.24], [0, 8, 16, 16], '#stowed'),
    box([4.8, 0, 0], [11.2, 2.4, 2.24], [1, 8, 15, 16], '#stowed'),
    box([4.8, 8.8, 0], [11.2, 11.2, 2.24], [1, 8, 15, 16], '#stowed'),
    {...box([7.2, 4, 4.7], [8.8, 12.5, 6.3], shaft, '#stowed'),
        rotation: {origin: [8, 8.25, 5.5], axis: 'x', angle: -45}},
]);

// Pixel art for the 1.21.1 block models. Run generate.mjs with Node 22+.
import { readFileSync, writeFileSync } from 'node:fs';
import { crc32, deflateSync } from 'node:zlib';

const root = new URL('../../src/main/resources/assets/blockspaceprogram/', import.meta.url);
export const ink = 0x111923, dark = 0x263344, steel = 0x586b80, silver = 0x97adbf, white = 0xdce6e9;
export const gold = 0xffb53d, orange = 0xf07130, red = 0xe5473e, cyan = 0x57efff;

export function shade(rgb, delta) {
    const adjust = x => Math.min(255, Math.max(0, (x & 255) + delta));
    return (adjust(rgb >> 16) << 16) | (adjust(rgb >> 8) << 8) | adjust(rgb);
}

function chunk(type, data) {
    const bytes = Buffer.alloc(12 + data.length);
    bytes.writeUInt32BE(data.length);
    bytes.write(type, 4);
    data.copy(bytes, 8);
    bytes.writeUInt32BE(crc32(bytes.subarray(4, -4)), bytes.length - 4);
    return bytes;
}

export class Tile {
    constructor(fill = ink, size = 32) {
        this.size = size;
        this.pixels = Array.from({length: size}, () => Array(size).fill(fill));
    }

    // Coordinates include both endpoints, in texture space.
    rect(x1, y1, x2, y2, color) {
        for (let y = y1; y <= y2; y++) {
            for (let x = x1; x <= x2; x++) {
                this.pixels[y][x] = typeof color === 'function' ? color(x, y) : color;
            }
        }
    }

    line(x1, y1, x2, y2, color) {
        const n = Math.max(Math.abs(x2 - x1), Math.abs(y2 - y1), 1);
        for (let i = 0; i <= n; i++) {
            this.pixels[Math.round(y1 + (y2 - y1) * i / n)][Math.round(x1 + (x2 - x1) * i / n)] = color;
        }
    }

    // A negative bevel cuts a recess into the case.
    plate(x1, y1, x2, y2, color, bevel = 32, cut = 0) {
        for (let y = y1; y <= y2; y++) {
            const offset = Math.max(0, cut - Math.min(y - y1, y2 - y));
            const left = x1 + offset, right = x2 - offset;
            this.rect(left, y, right, y, shade(color, y === y1 ? bevel : y === y2 ? -bevel : 0));
            this.pixels[y][left] = shade(color, bevel);
            this.pixels[y][right] = shade(color, -bevel);
        }
    }

    bolts(xs, ys) {
        for (const x of xs) for (const y of ys) {
            this.rect(x, y, x + 1, y + 1, dark);
            this.line(x, y + 2, x + 1, y + 2, silver);
            this.pixels[y][x] = steel;
        }
    }

    paste(tile, left, top) {
        tile.pixels.forEach((row, y) => row.forEach((pixel, x) => this.pixels[top + y][left + x] = pixel));
    }

    // On a cube's top face, the first row meets the north-facing front panel.
    faceNorth() {
        this.pixels.reverse().forEach(row => row.reverse());
    }

    save(name, folder = 'block') {
        const header = Buffer.alloc(13);
        header.writeUInt32BE(this.size);
        header.writeUInt32BE(this.size, 4);
        header[8] = 8;
        header[9] = 6;
        const data = Buffer.alloc((this.size * 4 + 1) * this.size);
        let pos = 0;
        for (const row of this.pixels) {
            pos++;
            for (const color of row) {
                // Null is transparent. A nonzero high byte specifies glass opacity.
                data[pos++] = color >> 16;
                data[pos++] = color >> 8;
                data[pos++] = color;
                data[pos++] = color === null ? 0 : (color >>> 24 || 255);
            }
        }
        const png = Buffer.concat([Buffer.from('89504e470d0a1a0a', 'hex'), chunk('IHDR', header),
            chunk('IDAT', deflateSync(data, {level: 9})), chunk('IEND', Buffer.alloc(0))]);
        writeFileSync(new URL('textures/' + folder + '/' + name + '.png', root), png);
    }
}

// Keep the editable textures in sync without changing Blockbench's 0..16 UV coordinates.
export function syncSource(name) {
    const path = new URL('../' + name + '.bbmodel', import.meta.url);
    const original = readFileSync(path, 'utf8');
    const model = JSON.parse(original);
    for (const texture of model.textures) {
        const png = readFileSync(new URL('textures/block/' + texture.name, root));
        texture.source = 'data:image/png;base64,' + png.toString('base64');
        if (texture.width) texture.width = png.readUInt32BE(16);
        if (texture.height) texture.height = png.readUInt32BE(20);
    }
    const indent = original.includes('\n  "') ? 2 : undefined;
    writeFileSync(path, JSON.stringify(model, null, indent) + (original.endsWith('\n') ? '\n' : ''));
}

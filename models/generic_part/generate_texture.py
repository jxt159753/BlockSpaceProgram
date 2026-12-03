"""Generate the original 16 × 16 casing texture for the generic part."""
from pathlib import Path
import struct
import zlib


def pixel(x, y):
    if x in (0, 15) or y in (0, 15):
        return (29, 40, 48)
    if x in (1, 14) or y in (1, 14):
        return (104, 126, 136) if x == 1 or y == 1 else (45, 61, 72)
    if x in (3, 12) and y in (3, 12):
        return (164, 186, 188)
    if 4 <= x <= 11 and y in (5, 10):
        return (39, 54, 62)
    if 5 <= x <= 10 and 6 <= y <= 8:
        return (63, 127, 137) if x in (5, 10) else (83, 156, 163)
    tone = (x * 13 + y * 7) % 9
    return (56 + tone, 75 + tone, 88 + tone)


def chunk(kind, data):
    return struct.pack(">I", len(data)) + kind + data + struct.pack(">I", zlib.crc32(kind + data))


rows = b"".join(b"\x00" + bytes(channel for x in range(16) for channel in pixel(x, y)) for y in range(16))
header = struct.pack(">IIBBBBB", 16, 16, 8, 2, 0, 0, 0)
png = b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", header) + chunk(b"IDAT", zlib.compress(rows)) + chunk(b"IEND", b"")
root = Path(__file__).resolve().parents[2]
(root / "src/main/resources/assets/blockspaceprogram/textures/block/part/generic.png").write_bytes(png)

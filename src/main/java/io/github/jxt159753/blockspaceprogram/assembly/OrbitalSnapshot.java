package io.github.jxt159753.blockspaceprogram.assembly;

import java.util.zip.CRC32C;
import org.jetbrains.annotations.Nullable;

/** An ordered play-channel stream. No part of a snapshot is visible to the renderer before verification. */
final class OrbitalSnapshot {
    private final byte[] data;
    private final int checksum;
    private int written;

    OrbitalSnapshot(int bytes, int checksum) {
        data = new byte[bytes];
        this.checksum = checksum;
    }

    static boolean validSlice(int total, int offset, int length, int maxBytes) {
        return total > 0 && total <= maxBytes && offset >= 0 && offset < total
                && offset % OrbitalEditRules.SNAPSHOT_SLICE == 0
                && length == Math.min(OrbitalEditRules.SNAPSHOT_SLICE, total - offset);
    }

    static int checksum(byte[] bytes) {
        var crc = new CRC32C();
        crc.update(bytes);
        return (int) crc.getValue();
    }

    @Nullable byte[] append(int total, int offset, int digest, byte[] slice) {
        if (written != offset || total != data.length || digest != checksum
                || !validSlice(total, offset, slice.length, data.length)) {
            throw new IllegalArgumentException("Inconsistent orbital snapshot");
        }
        System.arraycopy(slice, 0, data, written, slice.length);
        written += slice.length;
        if (written < total) return null;
        if (checksum(data) != checksum) throw new IllegalArgumentException("Corrupt orbital snapshot");
        return data;
    }
}

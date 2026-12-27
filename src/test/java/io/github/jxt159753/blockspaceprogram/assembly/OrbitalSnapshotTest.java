package io.github.jxt159753.blockspaceprogram.assembly;

import static org.junit.Assert.*;

import java.util.Arrays;
import java.util.Random;
import org.junit.Test;

public class OrbitalSnapshotTest {
    private static final int SLICE = OrbitalEditRules.SNAPSHOT_SLICE;

    @Test
    public void publishesOnlyAfterFinalSliceAndChecksum() {
        var bytes = new byte[99_000];
        new Random(666).nextBytes(bytes);
        int digest = OrbitalSnapshot.checksum(bytes);
        var stream = new OrbitalSnapshot(bytes.length, digest);
        for (int start = 0; start < bytes.length; start += SLICE) {
            var part = Arrays.copyOfRange(bytes, start, Math.min(start + SLICE, bytes.length));
            var result = stream.append(bytes.length, start, digest, part);
            if (start + SLICE < bytes.length) assertNull(result);
            else assertArrayEquals(bytes, result);
        }
    }

    @Test
    public void invalidSizeOrderAndDigestNeverPublish() {
        assertFalse(OrbitalSnapshot.validSlice(0, 0, 0, 10));
        assertFalse(OrbitalSnapshot.validSlice(2, -1, 2, 10));
        assertFalse(OrbitalSnapshot.validSlice(Integer.MAX_VALUE, 0, SLICE, 3 * 1024 * 1024));
        assertFalse(OrbitalSnapshot.validSlice(SLICE + 1, 0, SLICE + 1, SLICE + 1));
        var data = new byte[SLICE + 1];
        int sum = OrbitalSnapshot.checksum(data);
        var stream = new OrbitalSnapshot(data.length, sum);
        assertThrows(IllegalArgumentException.class, () -> stream.append(data.length, SLICE, sum, new byte[1]));
        assertNull(stream.append(data.length, 0, sum, new byte[SLICE]));
        assertThrows(IllegalArgumentException.class, () -> stream.append(data.length, 0, sum, new byte[SLICE]));
        assertThrows(IllegalArgumentException.class, () -> stream.append(data.length, SLICE, sum, new byte[]{1}));
    }
}

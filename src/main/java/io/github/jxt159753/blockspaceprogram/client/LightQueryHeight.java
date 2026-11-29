package io.github.jxt159753.blockspaceprogram.client;

public final class LightQueryHeight {
    private LightQueryHeight() {}

    public static int clamp(int y) {
        // Packed block positions store Y as a signed 12-bit integer.
        return Math.clamp(y, -2048, 2047);
    }
}

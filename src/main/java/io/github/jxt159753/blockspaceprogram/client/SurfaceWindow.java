package io.github.jxt159753.blockspaceprogram.client;

/** A square of complete chunks stored in a toroidal texture, one texel per block column. */
record SurfaceWindow(int chunkX, int chunkZ) {
    static final int RADIUS = 32;
    static final int CHUNKS = RADIUS * 2 + 1;
    static final int SIDE = CHUNKS * 16;

    boolean contains(int x, int z) {
        return Math.abs(x - chunkX) <= RADIUS && Math.abs(z - chunkZ) <= RADIUS;
    }

    static int tile(int chunkX, int chunkZ) {
        return Math.floorMod(chunkZ, CHUNKS) * CHUNKS + Math.floorMod(chunkX, CHUNKS);
    }

    static int texel(int block) {
        return Math.floorMod(block, SIDE);
    }

    int centerX() { return chunkX * 16 + 8; }
    int centerZ() { return chunkZ * 16 + 8; }

    // The shader uses the same body-fixed longitude and latitude as the biome grid.
    // Reduce the center in double precision before passing its longitude to the GPU.
    float longitudeCenter(double circumference) {
        return (float) Math.IEEEremainder(centerX(), circumference);
    }
}

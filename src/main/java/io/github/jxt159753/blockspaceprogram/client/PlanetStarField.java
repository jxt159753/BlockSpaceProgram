package io.github.jxt159753.blockspaceprogram.client;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

final class PlanetStarField {
    static final long SEED = 10842L;
    private static final int FIELD_STARS = 7500;
    private static final int DISK_STARS = 12500;
    private static final int[] MAGNITUDE_WEIGHTS = {50, 28, 14, 6, 2};
    private static final float[] BRIGHTNESS = {0.22F, 0.36F, 0.53F, 0.75F, 1.0F};
    private static final float[] ANGULAR_RADIUS = {0.0011F, 0.0013F, 0.0015F, 0.0018F, 0.0021F};

    private PlanetStarField() {}

    static List<Star> generate(long seed) {
        var random = new Random(seed);
        var stars = new ArrayList<Star>(FIELD_STARS + DISK_STARS);
        for (int i = 0; i < FIELD_STARS; i++) {
            double z = 2 * random.nextDouble() - 1;
            double azimuth = 2 * Math.PI * random.nextDouble();
            stars.add(star(random, azimuth, z, false));
        }
        // Distant stars concentrate near the galactic equator, with a wider bulge towards +X.
        for (int i = 0; i < DISK_STARS; i++) {
            boolean bulge = i % 4 == 0;
            double azimuth = bulge ? random.nextGaussian() * 0.38 : 2 * Math.PI * random.nextDouble();
            double latitude = random.nextGaussian() * (bulge ? 0.16 : 0.095);
            stars.add(star(random, azimuth, Math.sin(latitude), true));
        }
        return List.copyOf(stars);
    }

    private static Star star(Random random, double azimuth, double z, boolean distant) {
        int magnitude = magnitude(random.nextInt(100));
        if (distant) magnitude /= 2;
        double radius = Math.sqrt(1 - z * z);
        return new Star(radius * Math.cos(azimuth), radius * Math.sin(azimuth), z,
                ANGULAR_RADIUS[magnitude] * (distant ? 0.75F : 1), BRIGHTNESS[magnitude], 2 * random.nextFloat() - 1);
    }

    private static int magnitude(int draw) {
        int tier = 0;
        while (draw >= MAGNITUDE_WEIGHTS[tier]) {
            draw -= MAGNITUDE_WEIGHTS[tier++];
        }
        return tier;
    }

    record Star(double x, double y, double z, float angularRadius, float brightness, float warmth) {}
}

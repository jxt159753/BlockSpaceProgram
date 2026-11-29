package io.github.jxt159753.blockspaceprogram.assembly;

import java.util.ArrayList;
import java.util.List;
import org.joml.Vector3dc;

/** Groups the blasts from a single ship in one game tick. */
final class ShipExplosionBatch {
    private static final int MAX_BLASTS = 4;
    private final List<Blast> blasts = new ArrayList<>(MAX_BLASTS);

    static float strength(double dryMass, double fuel) {
        double radius = 3 + dryMass / (1_000 + dryMass) + 4 * (fuel / (250 + fuel));
        // Strength is proportional to volume, so summed blasts grow sublinearly in radius.
        return (float) (radius * radius * radius);
    }

    void add(Vector3dc center, float strength) {
        if (blasts.size() < MAX_BLASTS) {
            blasts.add(new Blast(center, strength));
            return;
        }
        int closest = 0;
        double distance = center.distanceSquared(blasts.getFirst().center());
        for (int index = 1; index < blasts.size(); index++) {
            double candidate = center.distanceSquared(blasts.get(index).center());
            if (candidate < distance) {
                closest = index;
                distance = candidate;
            }
        }
        var blast = blasts.get(closest);
        blasts.set(closest, new Blast(blast.center(), blast.strength() + strength));
    }

    List<Blast> blasts() {
        return List.copyOf(blasts);
    }

    record Blast(Vector3dc center, float strength) {}
}

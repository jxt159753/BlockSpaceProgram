package io.github.jxt159753.blockspaceprogram.facility;

import java.util.List;

public record FacilityLimit(int tier, double maximum) {
    static FacilityLimit resolve(List<? extends Number> limits, int tier, int tierCount) {
        int effectiveTier = Math.min(tier, tierCount);
        int limitIndex = Math.min(effectiveTier, limits.size()) - 1;
        return new FacilityLimit(effectiveTier, limits.get(limitIndex).doubleValue());
    }

    public boolean exceededBy(double amount) {
        return maximum > 0 && amount > maximum;
    }
}

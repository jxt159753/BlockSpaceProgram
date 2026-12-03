package io.github.jxt159753.blockspaceprogram.orbit;

/** The prototype restores a previous tick rate only while it still controls the setting. */
record TrialTickRate(float previous, float applied) {
    static TrialTickRate apply(TrialTickRate current, float tickRate, int multiplier) {
        float previous = current != null && current.owns(tickRate) ? current.previous() : tickRate;
        return new TrialTickRate(previous, 20 * multiplier);
    }

    boolean owns(float tickRate) {
        return tickRate == applied;
    }

    float restore(float tickRate) {
        return owns(tickRate) ? previous : tickRate;
    }
}

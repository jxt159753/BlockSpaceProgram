package io.github.jxt159753.blockspaceprogram.assembly;

/** One sustained vertical speed test per ship. Only the target travels across handoffs. */
public final class GridFinDeployment {
    private static final double THRESHOLD = 2;
    private static final double HOLD_SECONDS = 1;
    private boolean deployed;
    private double heldSeconds;

    GridFinDeployment(boolean deployed) {
        this.deployed = deployed;
    }

    boolean deployed() {
        return deployed;
    }

    void step(boolean atmosphere, double verticalSpeed, boolean landed, double seconds) {
        if (landed) {
            deployed = false;
            heldSeconds = 0;
        } else if (deployed ? verticalSpeed > THRESHOLD : atmosphere && verticalSpeed < -THRESHOLD) {
            heldSeconds += seconds;
            if (heldSeconds >= HOLD_SECONDS - 1.0e-12) {
                deployed = !deployed;
                heldSeconds = 0;
            }
        } else {
            heldSeconds = 0;
        }
    }

    void copyFrom(GridFinDeployment source) {
        deployed = source.deployed;
        heldSeconds = source.heldSeconds;
    }

    /** Advance the linear timeline, so reversing direction mid-stroke does not jump. */
    public static double advance(double phase, boolean deployed, double seconds, double duration) {
        return LandingLegDeployment.advance(phase, deployed, seconds, duration);
    }

    /** Ease both the projected area and the angle through the same fraction of travel. */
    public static double progress(double phase) {
        return phase * phase * (3 - 2 * phase);
    }

    public static double angle(double progress) {
        return progress * (Math.PI / 2);
    }
}

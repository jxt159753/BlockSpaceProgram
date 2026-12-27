package io.github.jxt159753.blockspaceprogram.part;

/** The same bounded plane search as a modular nozzle, with singleton fallback. */
public final class IrisHatchLayout {
    private static final NozzleSquare SINGLE = new NozzleSquare(1, 0, 0);

    private IrisHatchLayout() {}

    public static NozzleSquare group(NozzleSquare.Connections connections) {
        var square = NozzleSquare.find(connections);
        return square == null ? SINGLE : square;
    }

    static boolean open(boolean open, boolean manual, int previous, int current) {
        if (manual) return !open;
        if ((current & ~previous) != 0) return true;
        return open && (current != 0 || previous == 0);
    }

    public static float fraction(float from, boolean opening, float ticks) {
        float remaining = 1 - Math.clamp(ticks * 0.1F, 0, 1);
        return opening ? 1 - (1 - from) * remaining * remaining : from * remaining * remaining;
    }
}

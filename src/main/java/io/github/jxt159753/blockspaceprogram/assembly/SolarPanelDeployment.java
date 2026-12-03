package io.github.jxt159753.blockspaceprogram.assembly;

import java.util.List;
import java.util.Locale;
import java.util.function.DoubleUnaryOperator;

/** Shared timeline and accordion geometry in a wing's extension/normal plane. */
public final class SolarPanelDeployment {
    public static final int SECTIONS = 3;
    public static final double THICKNESS = 0.125;
    private static final double OVERLAP_START = 0.3;

    private SolarPanelDeployment() {}

    public static double progress(double initial, boolean deployed, double elapsed, double duration) {
        return LandingLegDeployment.advance(initial, deployed, elapsed, duration);
    }

    public static List<Section> sections(double progress, double scale, double extendedLength) {
        double step = 1 / (1 + (SECTIONS - 1) * OVERLAP_START);
        double fraction = ease(progress);
        double length = scale + (extendedLength / SECTIONS - scale) * fraction;
        double stackOffset = THICKNESS * scale * (1 - fraction);
        var sections = new Section[SECTIONS];
        double along = 0;
        double normal = 0;
        double angle = 0;
        for (int i = 0; i < SECTIONS; i++) {
            double travel = ease(progress / step - i * OVERLAP_START);
            angle += (i % 2 == 0 ? Math.PI : -Math.PI) * (1 - travel);
            double x = length * Math.cos(angle);
            double y = length * Math.sin(angle);
            sections[i] = new Section(along + x / 2, normal + y / 2 + (i - 1) * stackOffset, angle, length);
            along += x;
            normal += y;
        }
        return List.of(sections);
    }

    private static double ease(double progress) {
        double t = Math.clamp(progress, 0, 1);
        return t * t * (3 - 2 * t);
    }

    public static double averagePower(double from, double to, DoubleUnaryOperator sample) {
        int count = sampleCount(from, to);
        double average = 0;
        for (int i = 0; i < count; i++) {
            average += sample.applyAsDouble(sampleTime(from, to, i, count)) / count;
        }
        return average;
    }

    public static int sampleCount(double from, double to) {
        return to > from ? Math.clamp((int) Math.ceil((to - from) / 10), 1, 64) : 0;
    }

    public static double sampleTime(double from, double to, int index, int count) {
        return from + (index + 0.5) * ((to - from) / count);
    }

    public record Section(double along, double normal, double angle, double length) {}

    public enum Status {
        DEPLOYED, RETRACTED, MOVING;

        public String id() {
            return name().toLowerCase(Locale.ROOT);
        }
    }
}

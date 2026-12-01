package io.github.jxt159753.blockspaceprogram.part;

import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.Locale;

final class TooltipNumbers {
    private TooltipNumbers() {}

    static double toKilo(double value) {
        return value / 1_000;
    }

    static String format(double value) {
        return new DecimalFormat("#,##0.##", DecimalFormatSymbols.getInstance(Locale.ROOT)).format(value);
    }
}

package io.github.jxt159753.blockspaceprogram.assembly;

import io.github.jxt159753.blockspaceprogram.assembly.GroundContact.Box;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Predicate;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaterniondc;
import org.joml.Vector3dc;

/** A ship may rest on the legs or hull of any independently moving segment. */
final class PadContacts {
    private PadContacts() {}

    record Hull(List<Box> cells, Vector3dc origin, Quaterniondc rotation) {}

    static <S> boolean visit(Iterable<S> sections, Predicate<S> visitLegs, Function<S, Hull> hull,
            Function<Box, Iterable<Box>> pads, Predicate<Box> visitPad) {
        for (var section : sections) {
            if (visitLegs.test(section)) return true;
            var part = hull.apply(section);
            // Ignore sub-millimetre solver jitter along the deck and between adjacent feet.
            if (GroundContact.supported(part.cells(), part.origin(), part.rotation(), GroundContact.REACH,
                    pads, 0.001, visitPad)) return true;
        }
        return false;
    }

    static <P, F> boolean obstructs(Iterable<P> plots, @Nullable F replaced, Map<? extends P, F> owners,
            Predicate<P> overlaps) {
        for (var plot : plots) {
            if (replaced != null && owners.get(plot) == replaced) continue;
            if (overlaps.test(plot)) return true;
        }
        return false;
    }
}

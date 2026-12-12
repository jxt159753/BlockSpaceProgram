package io.github.jxt159753.blockspaceprogram.client;

import io.github.jxt159753.blockspaceprogram.orbit.OrbitVector;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalMapForecast;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalMapForecast.Burn;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalMapForecast.Kind;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalMapForecast.Node;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalMapForecast.Track;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

enum OrbitalMapNodeMarker {
    PERIAPSIS("pe"), APOAPSIS("ap"), ASCENDING("an"), DESCENDING("dn");

    private static final double TIME_TOLERANCE = 0.5;
    private final String key;

    OrbitalMapNodeMarker(String key) {
        this.key = key;
    }

    @Nullable
    static OrbitalMapNodeMarker of(Kind kind) {
        return switch (kind) {
            case PERIAPSIS -> PERIAPSIS;
            case APOAPSIS -> APOAPSIS;
            case ASCENDING -> ASCENDING;
            case DESCENDING -> DESCENDING;
            default -> null;
        };
    }

    Component label() {
        return OrbitalMapScreen.text("snap_name." + key);
    }

    Component prompt() {
        return OrbitalMapScreen.text("snap_action." + key);
    }

    static <B> Map<Burn, OrbitalMapNodeMarker> placements(@Nullable OrbitalMapForecast<B> forecast, OrbitVector reference) {
        if (forecast == null || forecast.nodes().isEmpty()) {
            return Map.of();
        }
        var placements = new HashMap<Burn, OrbitalMapNodeMarker>();
        var incoming = forecast.departure();
        for (var node : forecast.nodes()) {
            var marker = near(incoming, node, reference);
            if (marker != null) {
                placements.put(node.burn(), marker);
            }
            incoming = node.after();
        }
        return placements;
    }

    @Nullable
    private static <B> OrbitalMapNodeMarker near(@Nullable Track<B> incoming, Node<B> node, OrbitVector reference) {
        if (incoming == null) {
            return null;
        }
        double seconds = node.burn().seconds();
        var leg = incoming.legs().reversed().stream().filter(candidate -> candidate.from() <= seconds)
                .findFirst().orElse(null);
        if (leg == null || !leg.conic().center().equals(node.center())) {
            return null;
        }

        // The forecast excludes markers at the end of a leg. Check the incoming conic across the burn time.
        var conic = leg.conic();
        double from = Math.max(leg.from(), seconds - TIME_TOLERANCE);
        var normal = node.frame().normal();
        var ascending = reference.cross(normal);
        double crossing = ascending.lengthSquared() < 1e-12 ? Double.NaN
                : Math.atan2(normal.dot(conic.periapsisAxis().cross(ascending)), conic.periapsisAxis().dot(ascending));
        boolean distinctApsides = conic.apoapsis() - conic.periapsis() > conic.periapsis() * 1e-5;
        OrbitalMapNodeMarker nearest = null;
        double smallestGap = Double.POSITIVE_INFINITY;
        for (var marker : values()) {
            double anomaly = switch (marker) {
                case PERIAPSIS -> distinctApsides && conic.periapsis() > conic.surfaceRadius() ? 0 : Double.NaN;
                case APOAPSIS -> distinctApsides && Double.isFinite(conic.period()) ? Math.PI : Double.NaN;
                case ASCENDING -> crossing;
                case DESCENDING -> Math.IEEEremainder(crossing + Math.PI, 2 * Math.PI);
            };
            if (!Double.isFinite(anomaly)) {
                continue;
            }
            double at = conic.timeAtAnomaly(anomaly, from);
            double gap = Math.abs(at - seconds);
            if (gap <= TIME_TOLERANCE && gap < smallestGap && conic.relative(at).position().length() > conic.surfaceRadius()) {
                smallestGap = gap;
                nearest = marker;
            }
        }
        return nearest;
    }
}

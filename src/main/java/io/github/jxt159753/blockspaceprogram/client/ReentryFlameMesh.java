package io.github.jxt159753.blockspaceprogram.client;

import io.github.jxt159753.blockspaceprogram.client.ReentryProjection.Hit;
import io.github.jxt159753.blockspaceprogram.client.ReentryProjection.Surface;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import org.joml.Vector3d;
import org.joml.Vector3dc;

import static io.github.jxt159753.blockspaceprogram.client.ReentryProjection.CELL_SIZE;

/** Converts the sampled surface and its open edges to a bounded render mesh. */
record ReentryFlameMesh(Vector3dc wind, double size, List<ShockQuad> shock, List<Ribbon> wake) {
    static final double SHOCK_RIM = 0.10;
    static final double SHOCK_CORE = 0.27;
    static final int WAKE_SECTIONS = 4;
    private static final int QUADS_PER_RIBBON = 2 * WAKE_SECTIONS;
    // Two projections can be drawn during a direction change.
    private static final int QUAD_LIMIT = 4_000 / (2 * 4);
    private static final int RIBBON_LIMIT = QUAD_LIMIT / (2 * QUADS_PER_RIBBON);

    static ReentryFlameMesh build(Surface surface) {
        long[] keys = surface.cells().keySet().toLongArray();
        Arrays.sort(keys);
        var wake = ribbons(surface, keys);
        var patches = patches(surface, keys);
        int available = QUAD_LIMIT - wake.size() * QUADS_PER_RIBBON;
        if (patches.size() > available / 4) {
            patches.sort(Comparator.comparingInt(Patch::area).reversed());
        }

        var shock = new ArrayList<ShockQuad>();
        for (var patch : patches) {
            if (shock.size() == available) {
                break;
            }
            addShock(surface, patch, shock, available);
        }
        return new ReentryFlameMesh(surface.frame().wind(), surface.size(), List.copyOf(shock), wake);
    }

    private static List<Patch> patches(Surface surface, long[] keys) {
        var patches = new ArrayList<Patch>();
        var used = new LongOpenHashSet();
        // Keep enough vertices for the stagnation highlight without subdividing long flat faces by block.
        int span = Math.max(4, (int) Math.ceil(surface.size() / (16 * CELL_SIZE)));
        for (long key : keys) {
            if (used.contains(key)) {
                continue;
            }
            int x = ReentryProjection.x(key);
            int y = ReentryProjection.y(key);
            Hit face = surface.hit(x, y);
            boolean rim = rim(surface, x, y);
            int right = x + 1;
            int top = y + 1;
            while (right - x < span && samePatch(surface, used, face, rim, right, y)) {
                right++;
            }
            while (top - y < span) {
                int i = x;
                while (i < right && samePatch(surface, used, face, rim, i, top)) {
                    i++;
                }
                if (i != right) {
                    break;
                }
                top++;
            }
            for (int j = y; j < top; j++) {
                for (int i = x; i < right; i++) {
                    used.add(ReentryProjection.key(i, j));
                }
            }
            patches.add(new Patch(x, y, right, top));
        }
        return patches;
    }

    private static boolean samePatch(Surface surface, LongOpenHashSet used, Hit face, boolean rim, int x, int y) {
        return face.coplanar(surface.hit(x, y)) && rim == rim(surface, x, y) && !used.contains(ReentryProjection.key(x, y));
    }

    private static boolean rim(Surface surface, int x, int y) {
        return openCorner(surface, x, y) || openCorner(surface, x + 1, y)
                || openCorner(surface, x, y + 1) || openCorner(surface, x + 1, y + 1);
    }

    private static boolean openCorner(Surface surface, int x, int y) {
        return surface.hit(x - 1, y - 1) == null || surface.hit(x - 1, y) == null
                || surface.hit(x, y - 1) == null || surface.hit(x, y) == null;
    }

    private static void addShock(Surface surface, Patch patch, List<ShockQuad> shock, int budget) {
        var a = shockVertex(surface, patch, patch.left, patch.bottom);
        var b = shockVertex(surface, patch, patch.right, patch.bottom);
        var c = shockVertex(surface, patch, patch.right, patch.top);
        var d = shockVertex(surface, patch, patch.left, patch.top);
        if (a.opacity + b.opacity + c.opacity + d.opacity > 0) {
            shock.add(new ShockQuad(a, b, c, d));
        } else if (shock.size() + 4 <= budget) {
            // A one-cell-wide ridge still needs a bright center and transparent sides.
            double u = (patch.left + patch.right) * 0.5;
            double v = (patch.bottom + patch.top) * 0.5;
            var center = shockVertex(surface, patch, u, v, 1);
            var bottom = shockVertex(surface, patch, u, patch.bottom, 0);
            var right = shockVertex(surface, patch, patch.right, v, 0);
            var top = shockVertex(surface, patch, u, patch.top, 0);
            var left = shockVertex(surface, patch, patch.left, v, 0);
            shock.add(new ShockQuad(a, bottom, center, left));
            shock.add(new ShockQuad(bottom, b, right, center));
            shock.add(new ShockQuad(center, right, c, top));
            shock.add(new ShockQuad(left, center, top, d));
        }
    }

    private static ShockVertex shockVertex(Surface surface, Patch patch, int x, int y) {
        return shockVertex(surface, patch, x, y, openCorner(surface, x, y) ? 0 : 1);
    }

    private static ShockVertex shockVertex(Surface surface, Patch patch, double x, double y, float opacity) {
        double u = x * CELL_SIZE;
        double v = y * CELL_SIZE;
        Hit hit = surface.hit(Math.min((int) Math.floor(x), patch.right - 1), Math.min((int) Math.floor(y), patch.top - 1));
        var point = hit.point(surface.frame(), u, v);
        var wind = surface.frame().wind();
        float facing = (float) Math.sqrt(Math.abs(wind.get(hit.axis())));
        double radius = Math.clamp(surface.size() * 0.42, 0.40, 3.0);
        float peak = (float) Math.exp(-point.distanceSquared(surface.stagnation()) / (radius * radius));
        double gap = Math.fma(opacity, SHOCK_CORE - SHOCK_RIM, SHOCK_RIM);
        return new ShockVertex(point.fma(gap, wind), (float) u, (float) v, facing * opacity, peak);
    }

    private static List<Ribbon> ribbons(Surface surface, long[] keys) {
        var ribbons = new ArrayList<Ribbon>();
        for (long key : keys) {
            int x = ReentryProjection.x(key);
            int y = ReentryProjection.y(key);
            Hit face = surface.hit(x, y);
            addRibbon(surface, ribbons, face, x, y, -1, 0);
            addRibbon(surface, ribbons, face, x, y, 1, 0);
            addRibbon(surface, ribbons, face, x, y, 0, -1);
            addRibbon(surface, ribbons, face, x, y, 0, 1);
        }
        if (ribbons.size() > RIBBON_LIMIT) {
            ribbons.sort(Comparator.comparingDouble(Ribbon::lengthSquared).reversed());
        }
        return List.copyOf(ribbons.subList(0, Math.min(RIBBON_LIMIT, ribbons.size())));
    }

    private static void addRibbon(Surface surface, List<Ribbon> ribbons, Hit face, int x, int y, int dx, int dy) {
        int stepX = Math.abs(dy);
        int stepY = Math.abs(dx);
        if (!edge(surface, face, x, y, dx, dy) || edge(surface, face, x - stepX, y - stepY, dx, dy)) {
            return;
        }
        int endX = x;
        int endY = y;
        while (edge(surface, face, endX + stepX, endY + stepY, dx, dy)) {
            endX += stepX;
            endY += stepY;
        }
        int startU = x + Math.max(0, dx);
        int startV = y + Math.max(0, dy);
        int endU = endX + Math.max(stepX, dx);
        int endV = endY + Math.max(stepY, dy);
        var frame = surface.frame();
        var a = face.point(frame, startU * CELL_SIZE, startV * CELL_SIZE);
        var b = surface.hit(endX, endY).point(frame, endU * CELL_SIZE, endV * CELL_SIZE);
        if (a.distanceSquared(b) > 1e-8) {
            var outward = new Vector3d(frame.span()).mul(dx).fma(dy, frame.rise());
            ribbons.add(new Ribbon(a, b, outward, (float) (startU + startV) * (float) CELL_SIZE));
        }
    }

    private static boolean edge(Surface surface, Hit face, int x, int y, int dx, int dy) {
        return face.coplanar(surface.hit(x, y)) && surface.hit(x + dx, y + dy) == null;
    }

    record ShockVertex(Vector3dc point, float u, float v, float opacity, float peak) {}
    record ShockQuad(ShockVertex a, ShockVertex b, ShockVertex c, ShockVertex d) {}
    record Ribbon(Vector3dc a, Vector3dc b, Vector3dc outward, float u) {
        double lengthSquared() {
            return a.distanceSquared(b);
        }
    }

    private record Patch(int left, int bottom, int right, int top) {
        int area() {
            return (right - left) * (top - bottom);
        }
    }
}

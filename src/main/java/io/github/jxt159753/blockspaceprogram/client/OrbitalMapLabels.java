package io.github.jxt159753.blockspaceprogram.client;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Predicate;
import net.minecraft.network.chat.Component;

final class OrbitalMapLabels {
    private OrbitalMapLabels() {}

    enum Priority { NODE, APPROACH, SOI, APSIS, IMPACT, BODY, SHIP }

    static List<Placed> place(Rect viewport, List<Request> requests, List<Rect> blockers, Predicate<Rect> crossesOrbit) {
        var placed = new ArrayList<Placed>();
        for (var request : requests.stream().sorted(Comparator.comparing(Request::priority)).toList()) {
            Rect best = null;
            for (int i = 0; i < request.positions().size(); i++) {
                // Try the eight sides and corners before covering an orbit with a marker label.
                // A close label on the line is preferable to a detached or missing marker.
                if (i >= 8 && best != null) break;
                var candidate = request.positions().get(i);
                Rect padded = candidate.inflate(2);
                if (viewport.contains(padded) && blockers.stream().noneMatch(padded::overlaps)
                        && placed.stream().noneMatch(label -> padded.overlaps(label.bounds().inflate(2)))) {
                    if (!crossesOrbit.test(padded)) {
                        best = candidate;
                        break;
                    }
                    if (best == null && request.priority() != Priority.BODY) best = candidate;
                }
            }
            if (best != null) placed.add(new Placed(request, best));
        }
        return List.copyOf(placed);
    }

    static List<Rect> around(Rect anchor, int width, int height) {
        var positions = new ArrayList<Rect>(24);
        int x = (anchor.left() + anchor.right() - width) / 2;
        int y = (anchor.top() + anchor.bottom() - height) / 2;
        for (int gap : new int[]{5, 13, 27}) {
            positions.add(Rect.at(x, anchor.bottom() + gap, width, height));
            positions.add(Rect.at(anchor.right() + gap, y, width, height));
            positions.add(Rect.at(x, anchor.top() - gap - height, width, height));
            positions.add(Rect.at(anchor.left() - gap - width, y, width, height));
            positions.add(Rect.at(anchor.right() + gap, anchor.bottom() + gap, width, height));
            positions.add(Rect.at(anchor.right() + gap, anchor.top() - gap - height, width, height));
            positions.add(Rect.at(anchor.left() - gap - width, anchor.top() - gap - height, width, height));
            positions.add(Rect.at(anchor.left() - gap - width, anchor.bottom() + gap, width, height));
        }
        return positions;
    }

    record Request(Component text, Priority priority, int color, List<Rect> positions) {}

    record Placed(Request request, Rect bounds) {
        Component text() {
            return request.text();
        }

        int color() {
            return request.color();
        }
    }

    record Rect(int left, int top, int right, int bottom) {
        static Rect at(int x, int y, int width, int height) {
            return new Rect(x, y, x + width, y + height);
        }

        boolean contains(Rect other) {
            return left <= other.left && top <= other.top && right >= other.right && bottom >= other.bottom;
        }

        boolean contains(double x, double y) {
            return x >= left && x < right && y >= top && y < bottom;
        }

        boolean overlaps(Rect other) {
            return left < other.right && right > other.left && top < other.bottom && bottom > other.top;
        }

        Rect inflate(int pixels) {
            return new Rect(left - pixels, top - pixels, right + pixels, bottom + pixels);
        }
    }
}

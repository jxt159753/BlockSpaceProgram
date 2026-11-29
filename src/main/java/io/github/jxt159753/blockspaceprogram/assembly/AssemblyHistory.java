package io.github.jxt159753.blockspaceprogram.assembly;

import java.util.ArrayDeque;
import java.util.Deque;
import org.jetbrains.annotations.Nullable;

final class AssemblyHistory {
    private static final int MAX_STEPS = 64;
    private final Deque<Step> undo = new ArrayDeque<>();
    private final Deque<Step> redo = new ArrayDeque<>();

    boolean record(ShipDesign before, ShipDesign after, String operation) {
        if (before.equals(after)) {
            return false;
        }
        if (undo.size() == MAX_STEPS) {
            undo.removeFirst();
        }
        undo.addLast(new Step(before, after, operation));
        redo.clear();
        return true;
    }

    ShipDesign undo(ShipDesign current) {
        Step step = undo.pollLast();
        if (step == null) {
            return current;
        }
        redo.addLast(step);
        return step.before();
    }

    ShipDesign redo(ShipDesign current) {
        Step step = redo.pollLast();
        if (step == null) {
            return current;
        }
        undo.addLast(step);
        return step.after();
    }

    String nextUndo() {
        return operation(undo.peekLast());
    }

    String nextRedo() {
        return operation(redo.peekLast());
    }

    void clear() {
        undo.clear();
        redo.clear();
    }

    private static String operation(@Nullable Step step) {
        return step == null ? "" : step.operation();
    }

    private record Step(ShipDesign before, ShipDesign after, String operation) {}
}

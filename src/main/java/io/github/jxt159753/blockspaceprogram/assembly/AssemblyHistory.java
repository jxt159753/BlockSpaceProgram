package io.github.jxt159753.blockspaceprogram.assembly;

import java.util.ArrayDeque;
import java.util.Deque;
import org.jetbrains.annotations.Nullable;

final class AssemblyHistory {
    private static final int MAX_STEPS = 64;
    private final Deque<Step> undo = new ArrayDeque<>();
    private final Deque<Step> redo = new ArrayDeque<>();

    @Nullable
    AssemblyDesignPatch record(ShipDesign before, ShipDesign after, AssemblyDraft.Editor beforeEditor,
            AssemblyDraft.Editor afterEditor, String operation) {
        if (before.equals(after) && beforeEditor.equals(afterEditor)) {
            return null;
        }
        if (undo.size() == MAX_STEPS) {
            undo.removeFirst();
        }
        var forward = AssemblyDesignPatch.between(before, after);
        var backward = AssemblyDesignPatch.between(after, before);
        undo.addLast(new Step(new Change(backward, beforeEditor), new Change(forward, afterEditor), operation));
        redo.clear();
        return forward;
    }

    @Nullable
    Change undo() {
        Step step = undo.pollLast();
        if (step == null) {
            return null;
        }
        redo.addLast(step);
        return step.before();
    }

    @Nullable
    Change redo() {
        Step step = redo.pollLast();
        if (step == null) {
            return null;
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

    record Change(AssemblyDesignPatch patch, AssemblyDraft.Editor editor) {}

    private record Step(Change before, Change after, String operation) {}
}

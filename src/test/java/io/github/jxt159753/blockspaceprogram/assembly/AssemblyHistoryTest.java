package io.github.jxt159753.blockspaceprogram.assembly;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;

import java.util.List;
import java.util.Map;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.neoforged.fml.loading.LoadingModList;
import org.junit.BeforeClass;
import org.junit.Test;

public class AssemblyHistoryTest {
    @BeforeClass
    public static void bootstrap() {
        SharedConstants.tryDetectVersion();
        LoadingModList.of(List.of(), List.of(), List.of(), List.of(), Map.of());
        Bootstrap.bootStrap();
    }

    @Test
    public void restoresEditsAndReportsNextOperationsInOrder() {
        var history = new AssemblyHistory();
        var first = ShipDesign.EMPTY;
        var second = stages(2);
        record(history, first, second, "add_stage");
        record(history, second, first, "remove_stage");

        assertEquals("remove_stage", history.nextUndo());
        assertEquals("", history.nextRedo());
        assertEquals(second, apply(history.undo(), first));
        assertEquals("add_stage", history.nextUndo());
        assertEquals("remove_stage", history.nextRedo());
        assertEquals(first, apply(history.undo(), second));
        assertEquals("", history.nextUndo());
        assertEquals("add_stage", history.nextRedo());
        assertEquals(second, apply(history.redo(), first));
        assertEquals(first, apply(history.redo(), second));
        assertEquals("", history.nextRedo());
    }

    @Test
    public void keepsTheNewestSixtyFourOfSeventyEdits() {
        var history = new AssemblyHistory();
        ShipDesign design = ShipDesign.EMPTY;
        for (int edit = 1; edit <= 70; edit++) {
            ShipDesign next = stages(edit + 1);
            record(history, design, next, "add_stage");
            design = next;
        }

        for (int stage = 70; stage >= 7; stage--) {
            design = apply(history.undo(), design);
            assertEquals(stage, design.stageCount());
        }
        assertEquals("", history.nextUndo());
        assertSame(design, apply(history.undo(), design));
        for (int stage = 8; stage <= 71; stage++) {
            design = apply(history.redo(), design);
            assertEquals(stage, design.stageCount());
        }
        assertEquals("", history.nextRedo());
        assertSame(design, apply(history.redo(), design));
    }

    @Test
    public void replacesRedoOnlyWhenTheDesignChangesAndClearsOnClose() {
        var history = new AssemblyHistory();
        var first = ShipDesign.EMPTY;
        var second = stages(2);
        var third = stages(3);
        record(history, first, second, "add_stage");
        record(history, second, first, "remove_stage");
        assertEquals(second, apply(history.undo(), first));

        assertNull(record(history, second, stages(2), "load"));
        assertEquals("remove_stage", history.nextRedo());
        assertNotNull(record(history, second, third, "add_stage"));
        assertEquals("", history.nextRedo());

        assertEquals(second, apply(history.undo(), third));
        history.clear();
        assertEquals("", history.nextUndo());
        assertEquals("", history.nextRedo());
    }

    private static AssemblyDesignPatch record(AssemblyHistory history, ShipDesign before, ShipDesign after, String operation) {
        return history.record(before, after, AssemblyDraft.Editor.EMPTY, AssemblyDraft.Editor.EMPTY, operation);
    }

    private static ShipDesign apply(AssemblyHistory.Change change, ShipDesign design) {
        return change == null ? design : change.patch().apply(design);
    }

    private static ShipDesign stages(int count) {
        return new ShipDesign(List.of(), List.of(), count);
    }
}

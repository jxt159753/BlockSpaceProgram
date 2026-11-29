package io.github.jxt159753.blockspaceprogram.assembly;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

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
    public void restoresSnapshotsAndReportsNextOperationsInOrder() {
        var history = new AssemblyHistory();
        var first = ShipDesign.EMPTY;
        var second = stages(2);
        history.record(first, second, "add_stage");
        history.record(second, first, "remove_stage");

        assertEquals("remove_stage", history.nextUndo());
        assertEquals("", history.nextRedo());
        assertSame(second, history.undo(first));
        assertEquals("add_stage", history.nextUndo());
        assertEquals("remove_stage", history.nextRedo());
        assertSame(first, history.undo(second));
        assertEquals("", history.nextUndo());
        assertEquals("add_stage", history.nextRedo());
        assertSame(second, history.redo(first));
        assertSame(first, history.redo(second));
        assertEquals("", history.nextRedo());
    }

    @Test
    public void keepsTheNewestSixtyFourOfSeventyEdits() {
        var history = new AssemblyHistory();
        ShipDesign design = ShipDesign.EMPTY;
        for (int edit = 1; edit <= 70; edit++) {
            ShipDesign next = stages(edit + 1);
            history.record(design, next, "add_stage");
            design = next;
        }

        for (int stage = 70; stage >= 7; stage--) {
            design = history.undo(design);
            assertEquals(stage, design.stageCount());
        }
        assertEquals("", history.nextUndo());
        assertSame(design, history.undo(design));
        for (int stage = 8; stage <= 71; stage++) {
            design = history.redo(design);
            assertEquals(stage, design.stageCount());
        }
        assertEquals("", history.nextRedo());
        assertSame(design, history.redo(design));
    }

    @Test
    public void replacesRedoOnlyWhenTheDesignChangesAndClearsOnClose() {
        var history = new AssemblyHistory();
        var first = ShipDesign.EMPTY;
        var second = stages(2);
        var third = stages(3);
        history.record(first, second, "add_stage");
        history.record(second, first, "remove_stage");
        assertSame(second, history.undo(first));

        assertFalse(history.record(second, stages(2), "load"));
        assertEquals("remove_stage", history.nextRedo());
        assertTrue(history.record(second, third, "add_stage"));
        assertEquals("", history.nextRedo());

        assertSame(second, history.undo(third));
        history.clear();
        assertEquals("", history.nextUndo());
        assertEquals("", history.nextRedo());
    }

    private static ShipDesign stages(int count) {
        return new ShipDesign(List.of(), List.of(), count);
    }
}

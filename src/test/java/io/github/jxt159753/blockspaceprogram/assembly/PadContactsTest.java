package io.github.jxt159753.blockspaceprogram.assembly;

import io.github.jxt159753.blockspaceprogram.assembly.GroundContact.Box;
import io.github.jxt159753.blockspaceprogram.assembly.PadContacts.Hull;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.junit.Test;

import static org.junit.Assert.*;

public class PadContactsTest {
    private static final Box PAD = new Box(10, 0, 20, 11, 1, 21);
    private static final Box SECOND = new Box(11, 0, 20, 12, 1, 21);
    private static final Hull ROOT = new Hull(List.of(new Box(0, 2, 0, 1, 3, 1)),
            new Vector3d(10, 1, 20), new Quaterniond());

    private record Segment(Hull hull, Box foot) {}

    private static Hull child(double height) {
        return new Hull(List.of(new Box(0, 0, 0, 1, 1, 1)), new Vector3d(11, height, 20),
                new Quaterniond().rotateZ(Math.PI / 2));
    }

    private static boolean visit(Segment root, Segment child, Predicate<Box> pad) {
        return PadContacts.visit(List.of(root, child),
                section -> section.foot() != null && pad.test(section.foot()),
                Segment::hull, feet -> List.of(PAD, SECOND), pad);
    }

    @Test
    public void aRotatedChildCanTouchThePadOrLiftAwayWithoutMovingTheRoot() {
        var root = new Segment(ROOT, null);
        assertTrue(visit(root, new Segment(child(1), null), PAD::equals));
        assertFalse(visit(root, new Segment(child(1), null), SECOND::equals));
        assertFalse(visit(root, new Segment(child(2), null), PAD::equals));
        assertTrue(visit(root, new Segment(child(2), SECOND), SECOND::equals));
    }

    @Test
    public void fuelingCollectsEverySupportEvenAfterTheFirstHit() {
        var contacts = new HashSet<Box>();
        visit(new Segment(ROOT, SECOND), new Segment(child(1), null), box -> {
            contacts.add(box);
            return false;
        });
        assertEquals(Set.of(SECOND, PAD), contacts);
    }

    @Test
    public void replacingAShipIgnoresAllItsPlotsAndOnlyItsPlots() {
        var replaced = new Object();
        var owners = Map.of("root", replaced, "child", replaced, "other", new Object());
        var own = List.of("root", "child");
        assertFalse(PadContacts.obstructs(own, replaced, owners, plot -> true));
        assertTrue(PadContacts.obstructs(own, null, owners, plot -> true));
        assertTrue(PadContacts.obstructs(List.of("child", "other"), replaced, owners, plot -> true));
        assertTrue(PadContacts.obstructs(List.of("unregistered"), replaced, owners, plot -> true));
        assertFalse(PadContacts.obstructs(List.of("other"), replaced, owners, plot -> false));
    }
}

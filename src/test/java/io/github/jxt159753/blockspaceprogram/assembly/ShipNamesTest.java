package io.github.jxt159753.blockspaceprogram.assembly;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.Test;

public class ShipNamesTest {
    @Test
    public void trimsUnicodeSpacesAndAcceptsMixedLanguageOrEmptyNames() {
        assertEquals(new ShipNames.Validation("逐月一号 A", null), ShipNames.validate(" 　逐月一号 A\u00a0 "));
        assertEquals(new ShipNames.Validation("", null), ShipNames.validate(" 　\u00a0 "));
        assertEquals(new ShipNames.Validation("/say {\"text\":\"A\"}", null),
                ShipNames.validate("/say {\"text\":\"A\"}"));
    }

    @Test
    public void appliesTheLimitToCodePointsAfterTrimming() {
        var name = "航🚀".repeat(16);
        var exact = ShipNames.validate(" " + name + " ");
        assertNull(exact.problem());
        assertEquals(name, exact.name());
        assertEquals(ShipNames.Problem.TOO_LONG, ShipNames.validate(name + "号").problem());
    }

    @Test
    public void rejectsLineBreaksControlsAndFormattingCodes() {
        for (var name : List.of("A\nB", "A\r", "A\u2028B", "A\u2029B", "A\tB", "§aA", "A\uD800")) {
            assertEquals(ShipNames.Problem.INVALID_TEXT, ShipNames.validate(name).problem());
        }
    }

    @Test
    public void displaysAnIdForUnnamedShipsAndDisambiguatesDuplicateNamesByUuid() {
        var first = UUID.fromString("aabb0000-0000-0000-0000-000000000001");
        var second = UUID.fromString("ccdd0000-0000-0000-0000-000000000002");
        var unnamed = UUID.fromString("eeff0000-0000-0000-0000-000000000003");
        var names = new ShipNames.Labels(Map.of(first, "逐月一号", second, "逐月一号", unnamed, ""));
        assertEquals("逐月一号 (aabb0000)", names.get(first).text());
        assertEquals("逐月一号 (ccdd0000)", names.get(second).text());
        assertEquals("eeff0000", names.get(unnamed).text());
        var renamed = new ShipNames.Labels(Map.of(first, "逐月一号", second, "补给船 A", unnamed, ""));
        assertEquals("逐月一号", renamed.get(first).text());
        assertEquals("补给船 A", renamed.get(second).text());
    }
}

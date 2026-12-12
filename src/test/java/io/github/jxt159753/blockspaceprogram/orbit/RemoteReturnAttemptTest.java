package io.github.jxt159753.blockspaceprogram.orbit;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

public class RemoteReturnAttemptTest {
    @Test
    public void detachesBeforeMovingAndCompletesOnceAfterRepeatedTravelVetoes() {
        var attempt = new RemoteReturnAttempt(11);
        var actions = new ArrayList<String>();
        var retries = new ArrayList<Integer>();
        var notices = new ArrayList<Integer>();

        for (int tick = 11; tick <= 50; tick++) {
            int now = tick;
            if (attempt.tryReturn(now, true, () -> actions.add("detach"), () -> {
                actions.add("move");
                retries.add(now);
                return now >= 35;
            })) {
                actions.add("complete");
            }
            if (attempt.noticeDue(now)) {
                notices.add(now);
            }
        }

        assertEquals(List.of(11, 16, 21, 26, 31, 36), retries);
        assertEquals(List.of(31), notices);
        assertEquals(List.of("detach", "move", "detach", "move", "detach", "move",
                "detach", "move", "detach", "move", "detach", "move", "complete"), actions);
    }

    @Test
    public void waitsForDimensionHandoffAndMountVetoBeforeMoving() {
        var attempt = new RemoteReturnAttempt(0);
        var actions = new ArrayList<String>();

        assertFalse(attempt.tryReturn(0, false, () -> actions.add("detach"), () -> actions.add("move")));
        assertEquals(List.of(), actions);
        assertFalse(attempt.tryReturn(1, true, () -> false, () -> actions.add("move")));
        assertEquals(List.of(), actions);
        assertFalse(attempt.tryReturn(5, true, () -> actions.add("detach"), () -> actions.add("move")));
        assertTrue(attempt.tryReturn(6, true, () -> actions.add("detach"), () -> actions.add("move")));
        assertEquals(List.of("detach", "move"), actions);
        assertFalse(attempt.noticeDue(20));
    }

    @Test
    public void manualRecoveryCanRetryBeforeNextScheduledAttempt() {
        var attempt = new RemoteReturnAttempt(0);
        assertFalse(attempt.tryReturn(0, true, () -> true, () -> false));

        attempt.retryNow(2);
        assertTrue(attempt.tryReturn(2, true, () -> true, () -> true));
        attempt.retryNow(3);
        assertFalse(attempt.tryReturn(3, true, () -> true, () -> true));
        assertFalse(attempt.noticeDue(20));
    }
}

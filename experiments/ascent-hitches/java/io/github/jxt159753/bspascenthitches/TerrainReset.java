package io.github.jxt159753.bspascenthitches;

import com.sun.management.ThreadMXBean;
import java.lang.management.ManagementFactory;
import jdk.jfr.Category;
import jdk.jfr.DataAmount;
import jdk.jfr.Event;
import jdk.jfr.Label;
import jdk.jfr.Name;
import jdk.jfr.StackTrace;
import net.minecraft.world.level.Level;

@Name("bsp.AscentTerrainReset")
@Category("BlockSpaceProgram")
@Label("Terrain view reset")
@StackTrace(false)
public final class TerrainReset extends Event {
    private static final ThreadMXBean THREADS =
            ManagementFactory.getThreadMXBean() instanceof ThreadMXBean threads ? threads : null;

    public String operation;
    public String dimension;
    public int sections;
    @DataAmount(DataAmount.BYTES) public long allocatedBytes;

    public static void measure(String operation, Level level, int sections, Runnable reset) {
        if (AscentHitches.active() == null) {
            reset.run();
            return;
        }
        var event = new TerrainReset();
        event.operation = operation;
        event.dimension = level.dimension().location().toString();
        event.sections = sections;
        long before = allocated();
        event.begin();
        try {
            reset.run();
        } finally {
            event.end();
            long after = allocated();
            event.allocatedBytes = before < 0 || after < before ? -1 : after - before;
            event.commit();
        }
    }

    private static long allocated() {
        return THREADS != null && THREADS.isThreadAllocatedMemorySupported() && THREADS.isThreadAllocatedMemoryEnabled()
                ? THREADS.getCurrentThreadAllocatedBytes() : -1;
    }
}

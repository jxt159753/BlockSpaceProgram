import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.Set;
import jdk.jfr.consumer.RecordedEvent;
import jdk.jfr.consumer.RecordedFrame;
import jdk.jfr.consumer.RecordingFile;

/** Emits the JFR events needed for attribution without expanding the entire recording to JSON. */
final class JfrSamples {
    private static final String CLOCK = "bsp.AscentClock";
    private static final String TERRAIN_RESET = "bsp.AscentTerrainReset";
    private static final String MOD_PACKAGE = "io.github.jxt159753.blockspaceprogram.";
    private static final String SABLE_PACKAGE = "dev.ryanhcode.sable.";
    private static final Set<String> SAMPLES = Set.of("jdk.ExecutionSample", "jdk.NativeMethodSample");
    private static final Set<String> BLOCKING = Set.of("jdk.JavaMonitorEnter", "jdk.ThreadPark",
            "jdk.JavaMonitorWait", "jdk.FileRead", "jdk.FileWrite", "jdk.SocketRead");
    private static final Set<String> GLOBAL = Set.of("jdk.GCPhasePause", "jdk.SafepointBegin");

    public static void main(String[] args) throws IOException {
        var path = Path.of(args[0]);
        var origin = origin(path, args[1]);
        var from = origin.plusNanos(Long.parseLong(args[2]));
        var until = origin.plusNanos(Long.parseLong(args[3]));
        long render = Long.parseLong(args[4]);
        long server = Long.parseLong(args[5]);
        System.out.println("kind,start_ns,end_ns,thread,top_method,bsp_method,sable_method,renderer_method,"
                + "operation,dimension,sections,allocated_bytes");
        try (var file = new RecordingFile(path)) {
            while (file.hasMoreEvents()) {
                var event = file.readEvent();
                if (event.getStartTime().isBefore(until) && !event.getEndTime().isBefore(from)) {
                    printEvent(origin, event, render, server);
                }
            }
        }
    }

    private static Instant origin(Path path, String label) throws IOException {
        Instant origin = null;
        try (var file = new RecordingFile(path)) {
            while (file.hasMoreEvents()) {
                var event = file.readEvent();
                if (CLOCK.equals(event.getEventType().getName()) && label.equals(event.getString("label"))) {
                    if (origin != null) {
                        throw new IOException("Several JFR clocks use the label " + label + ". Use unique labels.");
                    }
                    origin = event.getStartTime();
                }
            }
        }
        if (origin == null) {
            throw new IOException("JFR clock not found for " + label);
        }
        return origin;
    }

    private static void printEvent(Instant origin, RecordedEvent event, long render, long server) {
        String kind = event.getEventType().getName();
        boolean sample = SAMPLES.contains(kind);
        boolean global = GLOBAL.contains(kind);
        if (!sample && !global && !BLOCKING.contains(kind) && !TERRAIN_RESET.equals(kind)) {
            return;
        }
        var eventThread = sample ? event.getThread("sampledThread") : event.getThread();
        long id = eventThread == null ? -1 : eventThread.getJavaThreadId();
        String thread = id == render ? "Render thread" : id == server ? "Server thread" : "";
        if (!global && thread.isEmpty()) {
            return;
        }
        String top = "";
        String bsp = "";
        String sable = "";
        String renderer = "";
        var stack = event.getStackTrace();
        if (stack != null && !stack.getFrames().isEmpty()) {
            var frames = stack.getFrames();
            top = method(frames.getFirst());
            if (sample) {
                for (var frame : frames) {
                    String name = method(frame);
                    if (bsp.isEmpty() && name.startsWith(MOD_PACKAGE)) {
                        bsp = name;
                    }
                    if (sable.isEmpty() && name.startsWith(SABLE_PACKAGE)) {
                        sable = name;
                    }
                    if (renderer.isEmpty() && (name.startsWith("net.caffeinemc.mods.sodium.")
                            || name.startsWith("net.irisshaders.iris."))) {
                        renderer = name;
                    }
                }
            }
        }
        long start = Duration.between(origin, event.getStartTime()).toNanos();
        long end = Duration.between(origin, event.getEndTime()).toNanos();
        String terrain = TERRAIN_RESET.equals(kind) ? event.getString("operation") + "," + event.getString("dimension")
                + "," + event.getInt("sections") + "," + event.getLong("allocatedBytes") : ",,,";
        System.out.println(kind + "," + start + "," + end + "," + (global ? "" : thread) + "," + top + "," + bsp + ","
                + sable + "," + renderer + "," + terrain);
    }

    private static String method(RecordedFrame frame) {
        var method = frame.getMethod();
        return method.getType().getName() + "." + method.getName();
    }
}

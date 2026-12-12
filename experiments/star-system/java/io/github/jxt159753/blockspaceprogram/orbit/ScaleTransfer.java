package io.github.jxt159753.blockspaceprogram.orbit;

import com.mojang.logging.LogUtils;
import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import net.minecraft.commands.Commands;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.slf4j.Logger;

/** An isolated warp clock paced by real server ticks. Never modifies the multiplayer world's clock or ships. */
@EventBusSubscriber(modid = BlockSpaceProgram.MOD_ID)
public final class ScaleTransfer {
    private static final Logger LOGGER = LogUtils.getLogger();
    static final ResourceLocation DESTINATION = ResourceLocation.parse("bsp_scale:destination");
    private static ScaleTransfer active;
    private static final int RATE = OrbitalTimeWarp.multiplier(10);
    private final Leg leg;
    private final GuardedClock guarded = new GuardedClock();
    private long start;
    private long tick;
    private int frames;

    private ScaleTransfer(Leg leg) {
        this.leg = leg;
    }

    static Leg leg(OrbitalSystem base) {
        double axis = base.body(OrbitalSystem.MOTHER_PLANET).orbit().elements().semiMajorAxis();
        double mu = base.root().gravitationalParameter();
        double duration = OrbitalPlanner.hohmannTransferSeconds(1.25 * axis, mu);
        // Start in the star's frame. Put the target on the transfer apocenter at exactly half a period.
        double targetAxis = 1.5 * axis;
        double phase = Math.PI - duration * Math.sqrt(mu / Math.pow(targetAxis, 3));
        var target = new Orbit(base.root().id(), OrbitElements.fromSemiMajorAxis(targetAxis, 0, 0, 0, 0, phase, 0));
        var outer = new CelestialBody(DESTINATION, DESTINATION, 32_000, 3.5 * 32_000 * 32_000,
                new CelestialBody.Rotation(1800), 201_056, target);
        var transfer = new Orbit(base.root().id(), OrbitElements.fromSemiMajorAxis(1.25 * axis, 0.2, 0, 0, 0, 0, 0));
        return new Leg(new OrbitalSystem(base.root(), outer), transfer, duration);
    }

    @SubscribeEvent
    public static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("bsp_scale_transfer")
                .requires(source -> source.hasPermission(2))
                .executes(context -> {
                    var system = OrbitalSavedData.get(context.getSource().getServer()).system();
                    if (active != null || !system.root().id().equals(ResourceLocation.parse("bsp_scale:star"))) {
                        return 0;
                    }
                    active = new ScaleTransfer(leg(system));
                    return 1;
                }));
    }

    @SubscribeEvent
    public static void stop(ServerStoppedEvent event) {
        active = null;
    }

    @SubscribeEvent
    public static void tick(ServerTickEvent.Post event) {
        if (active != null && active.advance()) active = null;
    }

    private boolean advance() {
        if (start == 0) {
            start = System.nanoTime();
            return false;
        }
        frames++;
        long next = Math.min(tick + RATE, (long) Math.ceil(leg.duration() * 20));
        if (guarded.rate == RATE && guarded.step(leg, next)) {
            LOGGER.info("Scale transfer guard: frame={} real_ms={} entry_s={} safe_s={} next_rate={}", frames,
                    (System.nanoTime() - start) / 1e6, guarded.entry, guarded.tick / 20.0, guarded.rate);
        }
        // Continue a separate, unperturbed conic to apocenter even after the guard fired.
        tick = next;
        if (tick / 20.0 < leg.duration()) return false;
        LOGGER.info("Scale transfer complete: frames={} real_ms={} duration_s={} guarded={}", frames,
                (System.nanoTime() - start) / 1e6, leg.duration(), guarded.rate < RATE);
        return true;
    }

    static final class GuardedClock {
        long tick;
        int rate = RATE;
        double entry;

        boolean step(Leg leg, long until) {
            long end = Math.min(tick + rate, until);
            var patch = leg.system().nextPatch(leg.transfer(), tick / 20.0, end / 20.0);
            if (patch == null) {
                tick = end;
                return false;
            }
            entry = patch.elements().epochSeconds();
            // stepBefore advances at least one tick. Avoid skipping the boundary when less than a tick remains.
            if ((tick + 1) / 20.0 < entry) tick += OrbitalTimeWarp.stepBefore(tick, (int) (end - tick), entry);
            rate = OrbitalTimeWarp.multiplier(OrbitalTimeWarp.fallbackGear(true));
            return true;
        }
    }

    record Leg(OrbitalSystem system, Orbit transfer, double duration) {}
}

package io.github.jxt159753.blockspaceprogram.compat.computercraft;

import dev.ryanhcode.sable.neoforge.event.ForgeSablePrePhysicsTickEvent;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;

/** Read thrust after BSP computes this substep, before the fuel mass is committed. */
final class SableTrialRecorder {
    private SableTrialRecorder() {}

    static void register() {
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, (ForgeSablePrePhysicsTickEvent event) -> {
            var run = ComputerTrial.active();
            if (run == null || run.ship == null || run.ship.level() != event.getPhysicsSystem().getLevel()) return;
            long before = System.nanoTime();
            var flight = run.ship.flightControl();
            if (flight != null) {
                var sample = flight.telemetry();
                run.deltaV += sample.thrust() / sample.mass() * event.getTimeStep();
            }
            run.integrationNanos += System.nanoTime() - before;
        });
    }
}

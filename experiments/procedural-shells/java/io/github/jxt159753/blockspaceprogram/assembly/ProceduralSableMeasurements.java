package io.github.jxt159753.blockspaceprogram.assembly;

import java.util.ArrayList;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.world.entity.Entity;

final class ProceduralSableMeasurements {
    private ProceduralSableMeasurements() {}

    static int run(CommandSourceStack source, String tag, String action) {
        int seen = 0;
        var entities = new ArrayList<Entity>();
        source.getLevel().getAllEntities().forEach(entities::add);
        for (var entity : entities) {
            if (entity instanceof AssembledShipEntity ship) {
                var flight = ship.activeFlight();
                if (flight != null && (!action.equals("stage") || ship.getTags().contains(tag))) {
                    if (action.equals("stage") && flight.requestStage()) {
                        flight.tickControls();
                    }
                    var active = ship.activeFlight();
                    if (active != null) {
                        ProceduralShellTrials.report(source, ship.getUUID() + " stage=" + ship.activeStage() + " "
                                + active.proceduralMeasurements() + " "
                                + ProceduralShellTrials.describe(source.getLevel(), ship.design()), 1);
                        seen++;
                    }
                }
            } else if (action.equals("state") && entity instanceof ShellDebris debris) {
                ProceduralShellTrials.report(source, "visual fragment " + debris.getUUID() + " position="
                        + debris.position() + " velocity_per_tick=" + debris.getDeltaMovement(), 1);
                seen++;
            }
        }
        return seen;
    }
}
package io.github.jxt159753.blockspaceprogram.assembly;

import io.github.jxt159753.blockspaceprogram.assembly.ShipMilestoneEvent.Stage;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

/** Milestones survive a new physics body and are included in the ship's orbital snapshot. */
public final class ShipMilestoneProgress {
    private static final String SAVE_KEY = "FlightMilestones";
    private static final EnumSet<Stage> BODY_STAGES = EnumSet.of(Stage.KARMAN_LINE, Stage.LEFT_ATMOSPHERE,
            Stage.REENTRY, Stage.ORBIT);

    private final Map<ResourceLocation, EnumSet<Stage>> bodies = new HashMap<>();
    private boolean readyForLiftoff;
    private boolean liftedOff;
    private boolean maxQAnnounced;
    private FlightMilestones.MaxQ maxQ = FlightMilestones.MaxQ.EMPTY;
    @Nullable private ResourceLocation maxQBody;
    @Nullable private ResourceLocation lastSoi;

    void onGround() {
        readyForLiftoff = true;
    }

    boolean liftoff(boolean airborne, double verticalSpeed) {
        if (!FlightMilestones.liftoff(readyForLiftoff && !liftedOff, airborne, verticalSpeed)) {
            return false;
        }
        liftedOff = true;
        return true;
    }

    void samplePressure(ResourceLocation body, double pressure, boolean ascending, double seconds) {
        if (maxQAnnounced) {
            return;
        }
        if (!body.equals(maxQBody)) {
            maxQBody = body;
            maxQ = FlightMilestones.MaxQ.EMPTY;
        }
        maxQ = maxQ.sample(pressure, ascending, seconds);
    }

    double takeMaxQ(ResourceLocation body) {
        if (maxQAnnounced || !body.equals(maxQBody) || !maxQ.confirmed()) {
            return 0;
        }
        maxQAnnounced = true;
        double peak = maxQ.peak();
        maxQ = FlightMilestones.MaxQ.EMPTY;
        maxQBody = null;
        return peak;
    }

    boolean cross(ResourceLocation body, Stage stage, double previous, double altitude, double threshold) {
        var stages = bodies.get(body);
        boolean blocked = stages != null && stages.contains(stage);
        var crossing = FlightMilestones.crossing(previous, altitude, threshold, blocked, stage != Stage.REENTRY);
        if (crossing.blocked() && !blocked) {
            stages(body).add(stage);
        } else if (blocked && !crossing.blocked()) {
            stages.remove(stage);
            if (stages.isEmpty()) {
                bodies.remove(body);
            }
        }
        return crossing.announce();
    }

    public boolean hasOrbit(ResourceLocation body) {
        var stages = bodies.get(body);
        return stages != null && stages.contains(Stage.ORBIT);
    }

    public void markOrbit(ResourceLocation body) {
        stages(body).add(Stage.ORBIT);
    }

    public boolean enterSoi(ResourceLocation body) {
        if (body.equals(lastSoi)) {
            return false;
        }
        lastSoi = body;
        return true;
    }

    void landed() {
        readyForLiftoff = true;
        liftedOff = false;
        maxQAnnounced = false;
        maxQ = FlightMilestones.MaxQ.EMPTY;
        maxQBody = null;
        bodies.values().forEach(stages -> stages.remove(Stage.ORBIT));
        bodies.values().removeIf(EnumSet::isEmpty);
    }

    void merge(ShipMilestoneProgress other) {
        readyForLiftoff |= other.readyForLiftoff;
        liftedOff |= other.liftedOff;
        maxQAnnounced |= other.maxQAnnounced;
        if (maxQAnnounced) {
            maxQ = FlightMilestones.MaxQ.EMPTY;
            maxQBody = null;
        } else if (other.maxQ.peak() > maxQ.peak()
                || (other.maxQ.peak() == maxQ.peak() && other.maxQ.belowPeakSeconds() > maxQ.belowPeakSeconds())) {
            maxQ = other.maxQ;
            maxQBody = other.maxQBody;
        }
        if (lastSoi == null) {
            lastSoi = other.lastSoi;
        }
        other.bodies.forEach((body, stages) -> stages(body).addAll(stages));
    }

    private EnumSet<Stage> stages(ResourceLocation body) {
        return bodies.computeIfAbsent(body, ignored -> EnumSet.noneOf(Stage.class));
    }

    public static ShipMilestoneProgress read(CompoundTag ship) {
        var progress = new ShipMilestoneProgress();
        var tag = ship.getCompound(SAVE_KEY);
        progress.readyForLiftoff = tag.getBoolean("liftoff_ready");
        progress.liftedOff = tag.getBoolean(Stage.LIFTOFF.id());
        progress.maxQAnnounced = tag.getBoolean(Stage.MAX_Q.id());
        if (tag.contains("last_soi")) {
            progress.lastSoi = ResourceLocation.tryParse(tag.getString("last_soi"));
        }
        if (tag.contains("pressure_body")) {
            progress.maxQBody = ResourceLocation.tryParse(tag.getString("pressure_body"));
            progress.maxQ = new FlightMilestones.MaxQ(tag.getDouble("pressure_peak"), tag.getDouble("pressure_below_seconds"));
        }
        var bodyTags = tag.getCompound("bodies");
        for (String key : bodyTags.getAllKeys()) {
            var body = ResourceLocation.tryParse(key);
            var stages = bodyTags.getCompound(key);
            if (body != null) {
                for (Stage stage : BODY_STAGES) {
                    if (stages.getBoolean(stage.id())) {
                        progress.stages(body).add(stage);
                    }
                }
            }
        }
        return progress;
    }

    public void write(CompoundTag ship) {
        var tag = new CompoundTag();
        tag.putBoolean("liftoff_ready", readyForLiftoff);
        tag.putBoolean(Stage.LIFTOFF.id(), liftedOff);
        tag.putBoolean(Stage.MAX_Q.id(), maxQAnnounced);
        if (maxQBody != null && maxQ.peak() > 0) {
            tag.putString("pressure_body", maxQBody.toString());
            tag.putDouble("pressure_peak", maxQ.peak());
            tag.putDouble("pressure_below_seconds", maxQ.belowPeakSeconds());
        }
        if (lastSoi != null) {
            tag.putString("last_soi", lastSoi.toString());
        }
        if (!bodies.isEmpty()) {
            var bodyTags = new CompoundTag();
            bodies.forEach((body, stages) -> {
                var bits = new CompoundTag();
                stages.forEach(stage -> bits.putBoolean(stage.id(), true));
                bodyTags.put(body.toString(), bits);
            });
            tag.put("bodies", bodyTags);
        }
        ship.put(SAVE_KEY, tag);
    }
}

package io.github.jxt159753.blockspaceprogram.orbit;

import com.google.gson.JsonParseException;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.jxt159753.blockspaceprogram.assembly.AssembledShipEntity;
import io.github.jxt159753.blockspaceprogram.assembly.OrbitalShipPropulsion;
import io.github.jxt159753.blockspaceprogram.assembly.ShipNames;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.UUIDUtil;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaterniond;

/**
 * On-rails ship and the state needed to hand it back to local physics.
 * Angular velocity is in inertial axes, in radians per second.
 */
public record OrbitingShip(UUID id, Orbit orbit, Quaterniond orientation, Vec3 angularVelocity, Snapshot snapshot,
                           Optional<ManeuverNode> maneuver, Optional<ManeuverBurn.Progress> maneuverProgress) {
    private static final Codec<Quaterniond> ORIENTATION_CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.DOUBLE.fieldOf("x").forGetter(Quaterniond::x),
            Codec.DOUBLE.fieldOf("y").forGetter(Quaterniond::y),
            Codec.DOUBLE.fieldOf("z").forGetter(Quaterniond::z),
            Codec.DOUBLE.fieldOf("w").forGetter(Quaterniond::w)
    ).apply(instance, Quaterniond::new));
    public static final Codec<OrbitingShip> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            UUIDUtil.CODEC.fieldOf("id").forGetter(OrbitingShip::id),
            Orbit.CODEC.fieldOf("orbit").forGetter(OrbitingShip::orbit),
            ORIENTATION_CODEC.fieldOf("orientation").forGetter(OrbitingShip::orientation),
            Vec3.CODEC.fieldOf("angular_velocity").forGetter(OrbitingShip::angularVelocity),
            CompoundTag.CODEC.fieldOf("ship_data").forGetter(OrbitingShip::shipData),
            ManeuverNode.CODEC.optionalFieldOf("maneuver").forGetter(OrbitingShip::maneuver),
            ManeuverBurn.Progress.CODEC.optionalFieldOf("maneuver_progress").forGetter(OrbitingShip::maneuverProgress)
    ).apply(instance, OrbitingShip::new));

    public OrbitingShip(UUID id, Orbit orbit, Quaterniond orientation, Vec3 angularVelocity, CompoundTag shipData) {
        this(id, orbit, orientation, angularVelocity, shipData, Optional.empty());
    }

    public OrbitingShip(UUID id, Orbit orbit, Quaterniond orientation, Vec3 angularVelocity, CompoundTag shipData,
            Optional<ManeuverNode> maneuver) {
        this(id, orbit, orientation, angularVelocity, shipData, maneuver, Optional.empty());
    }

    public OrbitingShip(UUID id, Orbit orbit, Quaterniond orientation, Vec3 angularVelocity, CompoundTag shipData,
            Optional<ManeuverNode> maneuver, Optional<ManeuverBurn.Progress> maneuverProgress) {
        this(id, orbit, orientation, angularVelocity, Snapshot.capture(shipData, null), maneuver, maneuverProgress);
    }

    public OrbitingShip {
        if (!orientation.isFinite() || !(orientation.lengthSquared() > 0)
                || !Double.isFinite(angularVelocity.lengthSqr())) {
            throw new IllegalArgumentException("Invalid on-rails ship rotation");
        }
        orientation = new Quaterniond(orientation);
        Objects.requireNonNull(snapshot);
    }

    // Keep the large, read-only entity payload shared across charge ticks. These are the only
    // fields that can change on rails and are refreshed on the prepared entity at publication.
    private record Snapshot(CompoundTag body, CompoundTag live) {
        static Snapshot capture(CompoundTag tag, @Nullable Snapshot previous) {
            var body = tag.copy();
            var live = new CompoundTag();
            for (String key : List.of("Fuel", "Electric", "CustomName", "FlightMilestones")) {
                var value = body.get(key);
                if (value != null) {
                    live.put(key, value);
                    body.remove(key);
                }
            }
            return new Snapshot(previous != null && previous.body.equals(body) ? previous.body : body, live);
        }
    }

    /** Ship-local to inertial rotation retained while on rails. */
    @Override
    public Quaterniond orientation() {
        return new Quaterniond(orientation);
    }

    public CompoundTag shipData() {
        return snapshot.body.copy().merge(snapshot.live);
    }

    boolean sameStructure(OrbitingShip other) {
        return snapshot.body == other.snapshot.body;
    }

    boolean samePortGeometry(OrbitingShip other) {
        return sameStructure(other) && Objects.equals(snapshot.live.get("Fuel"), other.snapshot.live.get("Fuel"));
    }

    boolean samePropellant(OrbitingShip other) {
        return samePortGeometry(other) && Objects.equals(snapshot.live.get("Electric"), other.snapshot.live.get("Electric"));
    }

    OrbitingShip charge(OrbitalShipPropulsion propulsion, double seconds, double solar) {
        var live = new CompoundTag();
        propulsion.charge(live, seconds, solar);
        // Unchanged fields stay private and immutable, including the per-node fuel list.
        for (String key : snapshot.live.getAllKeys()) {
            if (!live.contains(key)) live.put(key, snapshot.live.get(key));
        }
        return new OrbitingShip(id, orbit, orientation, angularVelocity, new Snapshot(snapshot.body, live),
                maneuver, maneuverProgress);
    }

    @Nullable
    public UUID ownerId() {
        String key = AssembledShipEntity.SAVED_OWNER_TAG;
        return snapshot.body.hasUUID(key) ? snapshot.body.getUUID(key) : null;
    }

    @Nullable
    public String customNameJson() {
        return snapshot.live.contains("CustomName") ? snapshot.live.getString("CustomName") : null;
    }

    String customName(HolderLookup.Provider registries) {
        var json = customNameJson();
        if (json == null) {
            return "";
        }
        try {
            return ShipNames.customName(Component.Serializer.fromJson(json, registries));
        } catch (JsonParseException error) {
            return "";
        }
    }

    boolean debrisExpired(long gameTime, long lifetimeTicks) {
        long since = AssembledShipEntity.readDebrisSince(snapshot.body);
        return lifetimeTicks > 0 && since >= 0 && gameTime - since >= lifetimeTicks;
    }

    public OrbitingShip withOrbit(Orbit next) {
        return new OrbitingShip(id, next, orientation, angularVelocity, snapshot, maneuver, maneuverProgress);
    }

    OrbitingShip withShipData(CompoundTag next) {
        return new OrbitingShip(id, orbit, orientation, angularVelocity, Snapshot.capture(next, snapshot),
                maneuver, maneuverProgress);
    }

    OrbitingShip withManeuver(Optional<ManeuverNode> next) {
        return new OrbitingShip(id, orbit, orientation, angularVelocity, snapshot, next, Optional.empty());
    }

    OrbitingShip afterBurn(ManeuverBurn.Outcome outcome, CompoundTag data) {
        return new OrbitingShip(id, outcome.orbit(), orientation, angularVelocity, Snapshot.capture(data, snapshot),
                outcome.finished() ? Optional.empty() : maneuver,
                outcome.finished() ? Optional.empty() : Optional.of(outcome.progress()));
    }
}

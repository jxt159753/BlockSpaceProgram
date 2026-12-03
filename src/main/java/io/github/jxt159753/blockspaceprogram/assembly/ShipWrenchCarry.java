package io.github.jxt159753.blockspaceprogram.assembly;

import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaterniond;
import org.joml.Quaterniondc;
import org.joml.Vector3d;

final class ShipWrenchCarry {
    private static final int TIMEOUT_TICKS = 10;
    private static final double UPRIGHT_DOT = Math.cos(Math.toRadians(5));

    final UUID id = UUID.randomUUID();
    final InteractionHand hand;
    final Vec3 grab;
    final double startHeight;
    final double floor;
    final GroundContact.Box bounds;
    final Quaterniond orientation = new Quaterniond();
    @Nullable ServerPlayer operator;
    private final ItemStack wrench;
    private final Quaterniond assembled;
    private final double baseYaw;
    private long expiresAt;
    private float yawOffset;
    float distance;
    Vec3 target;

    ShipWrenchCarry(ServerPlayer operator, InteractionHand hand, Vec3 grab, Vec3 worldGrab, float distance,
            Quaterniondc current, Quaterniond assembled, GroundContact.Box bounds, double floor, long now) {
        this.operator = operator;
        this.hand = hand;
        this.wrench = operator.getItemInHand(hand);
        this.grab = grab;
        this.startHeight = worldGrab.y;
        this.distance = distance;
        this.target = worldGrab;
        this.assembled = assembled;
        this.bounds = bounds;
        this.floor = floor;
        this.baseYaw = ShipCarryMotion.heading(new Quaterniond(current).mul(new Quaterniond(assembled).conjugate()))
                + Math.toRadians(operator.getYRot());
        updateOrientation(operator.getYRot());
        expiresAt = now + TIMEOUT_TICKS;
    }

    boolean canFollow(ServerLevel level, long now) {
        return operator != null && operator.serverLevel() == level && operator.isAlive() && !operator.isSpectator()
                && operator.connection.isAcceptingMessages() && operator.getItemInHand(hand) == wrench
                && ShipWrenchSettings.get(wrench).mode() == ShipWrenchSettings.Mode.CARRY && now < expiresAt;
    }

    void accept(float distance, float yawOffset, long now) {
        if (Float.isFinite(distance) && Float.isFinite(yawOffset)) {
            this.distance = Mth.clamp(distance, 2, 32);
            this.yawOffset = Mth.wrapDegrees(yawOffset);
            expiresAt = now + TIMEOUT_TICKS;
        }
    }

    void updateOrientation(float playerYaw) {
        orientation.rotationY(baseYaw - Math.toRadians(playerYaw + yawOffset)).mul(assembled);
    }

    double clearanceHeight(Quaterniondc current) {
        var up = orientation.transformInverse(0, 1, 0, new Vector3d());
        if (!Double.isFinite(floor) || current.transformInverse(0, 1, 0, new Vector3d()).dot(up) >= UPRIGHT_DOT) {
            return Double.NEGATIVE_INFINITY;
        }
        // Allow room for the lowest corner during the turn from a grounded, tipped pose.
        double lowest = Double.POSITIVE_INFINITY;
        for (int sample = 0; sample <= 4; sample++) {
            new Quaterniond(current).slerp(orientation, sample * 0.25).transformInverse(0, 1, 0, up);
            lowest = Math.min(lowest, bounds.bottom(up) - up.dot(grab.x, grab.y, grab.z));
        }
        return floor + 0.25 - lowest;
    }
}

package io.github.jxt159753.blockspaceprogram.assembly;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;
import org.joml.Vector3dc;

/** A leg transformed into ship coordinates, in node order and then the node's stored leg order. */
public record ShipLandingLeg(int node, int index, Vec3 anchor, Vector3dc down, Vector3dc outward, double travel,
                             double maxTouchdownSpeed, double reach, double splay, double deployTime) {
    static final String SHORT_LEG_MESSAGE = "landing_leg_too_high";

    public boolean sideMounted() {
        return outward.lengthSquared() != 0;
    }

    /** Resolve the original mount for rendering without adding a variant to the saved leg profile. */
    public @Nullable BlockState mountState(ShipDesign design) {
        var owner = design.nodes().get(node);
        if (owner.hull() == null) {
            return null;
        }
        var leg = owner.landingLegs().get(index);
        var center = sideMounted() ? leg.anchor().relative(leg.down(), 0.5).relative(leg.facing(), -0.5) : leg.anchor();
        var material = owner.hull().at(BlockPos.containing(center));
        return material == null ? null : material.state();
    }

    public LandingLegDeployment.Pose deployment(double progress) {
        return LandingLegDeployment.at(progress, down, outward, reach, splay, travel);
    }

    public Vec3 rayStart(Vec3 origin, Vec3 direction) {
        return origin.add(direction.scale(-0.05));
    }

    static boolean tooHigh(ShipDesign design) {
        double bottom = design.bounds().minY;
        for (var leg : mounts(design)) {
            if (leg.sideMounted() && leg.deployment(1).foot(new Vector3d(leg.anchor.x, leg.anchor.y, leg.anchor.z)).y >= bottom) {
                return true;
            }
        }
        return false;
    }

    public static List<ShipLandingLeg> mounts(ShipDesign design) {
        var mounts = new ArrayList<ShipLandingLeg>();
        for (int i = 0; i < design.nodes().size(); i++) {
            var node = design.nodes().get(i);
            var rotation = node.pose().rotation();
            var legs = node.landingLegs();
            for (int j = 0; j < legs.size(); j++) {
                var leg = legs.get(j);
                var down = new Vector3d(rotation.rotate(leg.down()).step());
                var outward = leg.facing() == leg.down() ? new Vector3d() : new Vector3d(rotation.rotate(leg.facing()).step());
                var performance = leg.performance();
                mounts.add(new ShipLandingLeg(i, j, node.point(leg.anchor()), down, outward, performance.travel(),
                        performance.maxTouchdownSpeed(), performance.reach(), performance.splay(),
                        performance.deployTime()));
            }
        }
        return mounts;
    }
}

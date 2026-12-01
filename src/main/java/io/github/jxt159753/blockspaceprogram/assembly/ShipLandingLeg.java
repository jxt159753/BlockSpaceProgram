package io.github.jxt159753.blockspaceprogram.assembly;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;
import org.joml.Vector3dc;

/** A leg transformed into ship coordinates, in node order and then the node's stored leg order. */
public record ShipLandingLeg(int node, int index, Vec3 anchor, Vector3dc down, Vector3dc outward, double travel,
                             double maxTouchdownSpeed, double reach, double splay, double deployTime, float scale) {
    static final String SHORT_LEG_MESSAGE = "landing_leg_too_high";

    public boolean sideMounted() {
        return outward.lengthSquared() != 0;
    }

    public LandingLegDeployment.Pose deployment(double progress) {
        return LandingLegDeployment.at(progress, down, outward, scale, reach, splay, travel);
    }

    public Vec3 rayStart(Vec3 origin, Vec3 direction) {
        return origin.add(direction.scale(-0.05 * scale));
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
            float scale = node.part() == null ? 1 : node.part().scale();
            var rotation = node.pose().rotation();
            var legs = node.landingLegs();
            for (int j = 0; j < legs.size(); j++) {
                var leg = legs.get(j);
                var down = new Vector3d(rotation.rotate(leg.down()).step());
                var outward = leg.facing() == leg.down() ? new Vector3d() : new Vector3d(rotation.rotate(leg.facing()).step());
                var performance = leg.performance();
                mounts.add(new ShipLandingLeg(i, j, node.point(leg.anchor()), down, outward, scale * performance.travel(),
                        performance.maxTouchdownSpeed(), scale * performance.reach(), performance.splay(),
                        performance.deployTime(), scale));
            }
        }
        return mounts;
    }
}

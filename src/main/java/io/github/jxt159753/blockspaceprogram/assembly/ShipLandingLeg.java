package io.github.jxt159753.blockspaceprogram.assembly;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.phys.Vec3;

/** A leg transformed into ship coordinates, in node order and then the node's stored leg order. */
public record ShipLandingLeg(int node, Vec3 foot, Vec3 direction, double travel, double maxTouchdownSpeed, float scale) {
    public static List<ShipLandingLeg> mounts(ShipDesign design) {
        var mounts = new ArrayList<ShipLandingLeg>();
        for (int i = 0; i < design.nodes().size(); i++) {
            var node = design.nodes().get(i);
            float scale = node.part() == null ? 1 : node.part().scale();
            for (var leg : node.landingLegs()) {
                Vec3 direction = Vec3.atLowerCornerOf(node.pose().rotation().rotate(leg.direction()).getNormal());
                mounts.add(new ShipLandingLeg(i, node.point(leg.foot()), direction,
                        scale * leg.performance().travel(), leg.performance().maxTouchdownSpeed(), scale));
            }
        }
        return mounts;
    }
}

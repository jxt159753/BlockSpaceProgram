package io.github.jxt159753.blockspaceprogram.assembly;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

/** Motor state follows surviving links, independently of transient plot IDs. */
final class JointSnapshot {
    private static final String MOTORS = "Motors";

    private JointSnapshot() {}

    static JointMotion[] read(List<ShipJoints.Connection> links, CompoundTag saved) {
        var stored = saved.getList(MOTORS, Tag.TAG_COMPOUND);
        var motors = new JointMotion[links.size()];
        for (int i = 0; i < motors.length; i++) {
            motors[i] = new JointMotion(links.get(i).joint());
            if (stored.size() == motors.length) motors[i].restore(stored.getCompound(i));
        }
        return motors;
    }

    static CompoundTag write(JointMotion[] motors) {
        var tag = new CompoundTag();
        if (motors.length > 0) {
            var list = new ListTag();
            for (var motor : motors) list.add(motor.save());
            tag.put(MOTORS, list);
        }
        return tag;
    }

    static JointFrames frames(ShipDesign design, CompoundTag shipData) {
        var links = ShipJoints.connections(design);
        var motors = read(links, shipData.getCompound("FlightJoints"));
        var positions = new ArrayList<Double>(motors.length);
        for (var motor : motors) positions.add(motor.position());
        return JointFrames.inShip(design, positions);
    }

    /** ShipDesign.subset walks links in their original order, even when a recovered root moves to index zero. */
    static CompoundTag fragment(List<ShipJoints.Connection> links, JointMotion[] motors, int[] indices) {
        var retained = new ArrayList<JointMotion>();
        for (var connection : links) {
            if (indices[connection.base()] >= 0 && indices[connection.active()] >= 0) {
                retained.add(motors[connection.number() - 1]);
            }
        }
        return write(retained.toArray(JointMotion[]::new));
    }

    /** The only new edge in ShipDocking.merge is rigid. Joint axes rotate with the incoming design. */
    static CompoundTag docked(JointMotion[] own, JointMotion[] incoming) {
        var motors = new JointMotion[own.length + incoming.length];
        System.arraycopy(own, 0, motors, 0, own.length);
        System.arraycopy(incoming, 0, motors, own.length, incoming.length);
        return write(motors);
    }
}

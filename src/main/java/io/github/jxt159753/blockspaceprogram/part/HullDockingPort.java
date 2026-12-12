package io.github.jxt159753.blockspaceprogram.part;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;

/** A docking ring captured in the hull node's local block coordinates. */
public record HullDockingPort(Vec3 center, Direction normal, Direction tangent, int size, boolean hollow) {
    static final Codec<HullDockingPort> CODEC = RecordCodecBuilder.<HullDockingPort>create(instance -> instance.group(
            Vec3.CODEC.fieldOf("center").forGetter(HullDockingPort::center),
            Direction.CODEC.fieldOf("normal").forGetter(HullDockingPort::normal),
            Direction.CODEC.fieldOf("tangent").forGetter(HullDockingPort::tangent),
            Codec.intRange(1, DockingRingLayout.MAX_SIZE).fieldOf("size").forGetter(HullDockingPort::size),
            Codec.BOOL.fieldOf("hollow").forGetter(HullDockingPort::hollow)
    ).apply(instance, HullDockingPort::new)).validate(port -> port.normal().getAxis() != port.tangent().getAxis()
            && (!port.hollow() || port.size() >= 3) && PartSummary.finite(port.center().x, port.center().y, port.center().z)
            ? DataResult.success(port) : DataResult.error(() -> "Invalid hull docking port"));

    static List<HullDockingPort> bake(List<HullBlock> blocks, Consumer<DockingRingLayout.Rejected> rejected) {
        var markers = new HashMap<DockingRingLayout.Cell, DockingRingLayout.Face>();
        for (var block : blocks) {
            if (block.state().getBlock() instanceof DockingInterfaceBlock
                    || block.state().getBlock() instanceof PartConnectorBlock marker && marker.kind().dockable()) {
                var pos = block.pos();
                var facing = block.state().getValue(BlockStateProperties.FACING);
                markers.put(new DockingRingLayout.Cell(pos.getX(), pos.getY(), pos.getZ()),
                        DockingRingLayout.Face.valueOf(facing.name()));
            }
        }
        if (markers.isEmpty()) {
            return List.of();
        }
        var occupied = HashSet.<BlockPos>newHashSet(blocks.size());
        blocks.forEach(block -> occupied.add(block.pos()));
        var result = DockingRingLayout.find(markers, cell -> occupied.contains(new BlockPos(cell.x(), cell.y(), cell.z())));
        result.rejected().forEach(rejected);
        return result.ports().stream().map(port -> {
            var normal = Direction.valueOf(port.normal().name());
            return new HullDockingPort(new Vec3(port.x(), port.y(), port.z()), normal, PartConnector.tangent(normal),
                    port.size(), port.hollow());
        }).toList();
    }
}

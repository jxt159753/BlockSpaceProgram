package io.github.jxt159753.blockspaceprogram.part;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.function.UnaryOperator;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

/** Captured tank geometry in node coordinates. Adjacent cells in each vertical column are stored together. */
public record TankCavity(ResourceLocation fuel, double capacityPerCell, List<Column> columns) {
    static final Codec<TankCavity> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            ResourceLocation.CODEC.fieldOf("fuel").forGetter(TankCavity::fuel),
            TankWallProperties.CELL_CAPACITY.fieldOf("capacity_per_cell").forGetter(TankCavity::capacityPerCell),
            Column.CODEC.listOf(1, Integer.MAX_VALUE).fieldOf("columns").forGetter(TankCavity::columns)
    ).apply(instance, TankCavity::new));

    public TankCavity {
        columns = List.copyOf(columns);
    }

    static TankCavity capture(ResourceLocation fuel, double capacityPerCell, Set<BlockPos> cells) {
        var sorted = new ArrayList<>(cells);
        sorted.sort(Comparator.comparingInt((BlockPos pos) -> pos.getX())
                .thenComparingInt(pos -> pos.getZ()).thenComparingInt(pos -> pos.getY()));
        var columns = new ArrayList<Column>();
        var base = sorted.getFirst();
        int height = 1;
        for (int index = 1; index < sorted.size(); index++) {
            var pos = sorted.get(index);
            if (pos.getX() == base.getX() && pos.getZ() == base.getZ() && pos.getY() - base.getY() == height) {
                height++;
            } else {
                columns.add(new Column(base, height));
                base = pos;
                height = 1;
            }
        }
        columns.add(new Column(base, height));
        return new TankCavity(fuel, capacityPerCell, columns);
    }

    public long cellCount() {
        return columns.stream().mapToLong(Column::height).sum();
    }

    public double capacity() {
        return capacityPerCell * cellCount();
    }

    TankCavity rotateYaw(UnaryOperator<BlockPos> rotate) {
        return new TankCavity(fuel, capacityPerCell, columns.stream()
                .map(column -> new Column(rotate.apply(column.base()), column.height())).toList());
    }

    public record Column(BlockPos base, int height) {
        private static final Codec<Column> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                BlockPos.CODEC.fieldOf("base").forGetter(Column::base),
                Codec.intRange(1, Integer.MAX_VALUE).fieldOf("height").forGetter(Column::height)
        ).apply(instance, Column::new));

        public Vec3 center() {
            return Vec3.atCenterOf(base).add(0, (height - 1) * 0.5, 0);
        }
    }
}

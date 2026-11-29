package io.github.jxt159753.blockspaceprogram.assembly;

import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** The supported surface topology, supplied by an optional world compatibility adapter. */
@FunctionalInterface
public interface WorldWrapping {
    WorldWrapping NONE = level -> XAxis.NONE;

    XAxis xAxis(Level level);

    static XAxis in(Level level) {
        return BlockSpaceProgram.worldWrapping().xAxis(level);
    }

    record XAxis(int width) {
        public static final XAxis NONE = new XAxis(0);

        public static XAxis matching(double expectedWidth, int minX, int widthX, boolean loopsZ) {
            return widthX > 0 && widthX == expectedWidth && 2L * minX == -widthX && !loopsZ
                    ? new XAxis(widthX) : NONE;
        }

        public Vec3 fold(Vec3 position) {
            if (width == 0 || position.x >= -width / 2.0 && position.x < width / 2.0) {
                return position;
            }
            double x = Math.IEEEremainder(position.x, width);
            return new Vec3(x >= width / 2.0 ? x - width : x, position.y, position.z);
        }

        public BlockPos fold(BlockPos position) {
            if (width == 0 || position.getX() >= -width / 2 && position.getX() < width / 2) {
                return position;
            }
            int half = width / 2;
            return new BlockPos(Math.floorMod((long) position.getX() + half, width) - half,
                    position.getY(), position.getZ());
        }

        public Vec3 delta(Vec3 from, Vec3 to) {
            return fold(to.subtract(from));
        }

        public Vec3 nearestCopy(Vec3 reference, Vec3 position) {
            if (width == 0) {
                return position;
            }
            Vec3 offset = position.subtract(reference);
            Vec3 nearest = fold(offset);
            return nearest == offset ? position : position.add(nearest.x - offset.x, 0, 0);
        }

        public AABB nearestCopy(Vec3 reference, AABB bounds) {
            if (width == 0) {
                return bounds;
            }
            Vec3 center = bounds.getCenter();
            return bounds.move(nearestCopy(reference, center).x - center.x, 0, 0);
        }
    }
}

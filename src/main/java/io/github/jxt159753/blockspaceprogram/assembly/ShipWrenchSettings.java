package io.github.jxt159753.blockspaceprogram.assembly;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.part.ConnectedHullBlock.Scope;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

public record ShipWrenchSettings(Mode mode, Scope scope, DyeColor color, RotationDirection direction) {
    public static final ShipWrenchSettings DEFAULT = new ShipWrenchSettings(
            Mode.ASSEMBLE, Scope.SINGLE, DyeColor.WHITE, RotationDirection.UP);
    public static final Codec<ShipWrenchSettings> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            StringRepresentable.fromEnum(Mode::values).fieldOf("mode").forGetter(ShipWrenchSettings::mode),
            StringRepresentable.fromEnum(Scope::values).fieldOf("scope").forGetter(ShipWrenchSettings::scope),
            DyeColor.CODEC.fieldOf("color").forGetter(ShipWrenchSettings::color),
            StringRepresentable.fromEnum(RotationDirection::values)
                    .lenientOptionalFieldOf("direction", RotationDirection.UP).forGetter(ShipWrenchSettings::direction)
    ).apply(instance, ShipWrenchSettings::new));

    public static ShipWrenchSettings get(ItemStack stack) {
        return stack.getOrDefault(BlockSpaceProgram.SHIP_WRENCH_SETTINGS, DEFAULT);
    }

    @Nullable
    static ShipWrenchSettings fromIds(int mode, int scope, int color, int direction) {
        var modes = Mode.values();
        var scopes = Scope.values();
        var directions = RotationDirection.values();
        if (mode < 0 || mode >= modes.length || scope < 0 || scope >= scopes.length
                || color < 0 || color >= DyeColor.values().length || direction < 0 || direction >= directions.length) {
            return null;
        }
        return new ShipWrenchSettings(modes[mode], scopes[scope], DyeColor.byId(color), directions[direction]);
    }

    public enum RotationDirection implements StringRepresentable {
        UP("up"), DOWN("down"), FRONT("front"), BACK("back"), LEFT("left"), RIGHT("right");

        private final String name;

        RotationDirection(String name) {
            this.name = name;
        }

        public Direction resolve(Direction horizontal) {
            return switch (this) {
                case UP -> Direction.UP;
                case DOWN -> Direction.DOWN;
                case FRONT -> horizontal;
                case BACK -> horizontal.getOpposite();
                case LEFT -> horizontal.getCounterClockWise();
                case RIGHT -> horizontal.getClockWise();
            };
        }

        public Component label() {
            return Component.translatable("wrench.blockspaceprogram.direction." + name);
        }

        @Override
        public String getSerializedName() {
            return name;
        }
    }

    public enum Mode implements StringRepresentable {
        ASSEMBLE("assemble"), DISASSEMBLE("disassemble"), VIEW("view"), SHAPE("shape"), PAINT("paint"), ROTATE("rotate"),
        EXTRUDE("extrude"), CARRY("carry"), DELETE("delete"), REFUEL("refuel"), FUNCTION("function");

        private final String name;

        Mode(String name) {
            this.name = name;
        }

        public boolean usesScope() {
            return this == VIEW || editsHull();
        }

        public boolean editsHull() {
            return this == SHAPE || this == PAINT || this == ROTATE || this == FUNCTION;
        }

        public boolean targetsCollisionCells() {
            return this == CARRY || this == DELETE || this == REFUEL;
        }

        public Component label() {
            return Component.translatable("wrench.blockspaceprogram.mode." + name);
        }

        @Override
        public String getSerializedName() {
            return name;
        }
    }
}

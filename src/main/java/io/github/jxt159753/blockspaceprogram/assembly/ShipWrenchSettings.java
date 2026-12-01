package io.github.jxt159753.blockspaceprogram.assembly;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.part.ConnectedHullBlock.Scope;
import net.minecraft.network.chat.Component;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

public record ShipWrenchSettings(Mode mode, Scope scope, DyeColor color) {
    public static final ShipWrenchSettings DEFAULT = new ShipWrenchSettings(Mode.ASSEMBLE, Scope.SINGLE, DyeColor.WHITE);
    public static final Codec<ShipWrenchSettings> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            StringRepresentable.fromEnum(Mode::values).fieldOf("mode").forGetter(ShipWrenchSettings::mode),
            StringRepresentable.fromEnum(Scope::values).fieldOf("scope").forGetter(ShipWrenchSettings::scope),
            DyeColor.CODEC.fieldOf("color").forGetter(ShipWrenchSettings::color)
    ).apply(instance, ShipWrenchSettings::new));

    public static ShipWrenchSettings get(ItemStack stack) {
        return stack.getOrDefault(BlockSpaceProgram.SHIP_WRENCH_SETTINGS, DEFAULT);
    }

    @Nullable
    static ShipWrenchSettings fromIds(int mode, int scope, int color) {
        var modes = Mode.values();
        var scopes = Scope.values();
        if (mode < 0 || mode >= modes.length || scope < 0 || scope >= scopes.length
                || color < 0 || color >= DyeColor.values().length) {
            return null;
        }
        return new ShipWrenchSettings(modes[mode], scopes[scope], DyeColor.byId(color));
    }

    public enum Mode implements StringRepresentable {
        ASSEMBLE("assemble"), DISASSEMBLE("disassemble"), VIEW("view"), SHAPE("shape"), PAINT("paint");

        private final String name;

        Mode(String name) {
            this.name = name;
        }

        public boolean usesScope() {
            return this == VIEW || editsHull();
        }

        public boolean editsHull() {
            return this == SHAPE || this == PAINT;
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

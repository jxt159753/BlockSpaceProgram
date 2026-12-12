package io.github.jxt159753.blockspaceprogram.assembly;

import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.part.Part;
import io.github.jxt159753.blockspaceprogram.part.PartConnector;
import io.github.jxt159753.blockspaceprogram.part.PartTooltips;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;

public final class PartItem extends Item {
    public PartItem(Properties properties) {
        super(properties);
    }

    @Override
    public Component getName(ItemStack stack) {
        Part part = stack.get(BlockSpaceProgram.PART_DATA);
        return part == null ? super.getName(stack) : part.name().orElseGet(() -> super.getName(stack));
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        ItemStack stack = context.getItemInHand();
        Part part = stack.get(BlockSpaceProgram.PART_DATA);
        Player player = context.getPlayer();
        if (part == null || player == null || player.isSecondaryUseActive()) {
            return InteractionResult.PASS;
        }

        return WorldPartPlacement.placeOnBlock(context, player, part);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        if (!PartTooltips.appendDescription(tooltip, "part", 2)) {
            return;
        }
        Part part = stack.get(BlockSpaceProgram.PART_DATA);
        if (part == null) {
            return;
        }
        tooltip.add(Component.translatable("item.blockspaceprogram.part.mass", part.properties().mass()));
        tooltip.add(Component.translatable("item.blockspaceprogram.part.impact_resistance", part.properties().impactResistance()));
        if (part.properties().wheelTorque() > 0) {
            tooltip.add(PartTooltips.wheelTorque(part.properties().wheelTorque()));
        }
        if (part.properties().generatorPower() > 0) {
            tooltip.add(PartTooltips.generatorPower(part.properties().generatorPower()));
        }
        if (part.properties().wheelPower() > 0) {
            tooltip.add(PartTooltips.wheelPower(part.properties().wheelPower()));
        }
        part.types().stream().sorted().forEach(type -> tooltip.add(Component.translatable("part_type.blockspaceprogram." + type.getSerializedName())));
        if (!part.engines().isEmpty()) {
            var properties = part.properties();
            tooltip.add(Component.translatable("item.blockspaceprogram.part.thrust", properties.thrust()));
            part.engines().stream().mapToDouble(engine -> engine.performance().gimbalDegrees()).distinct()
                    .forEach(angle -> tooltip.add(PartTooltips.gimbal(angle)));
            tooltip.add(Component.translatable("item.blockspaceprogram.part.specific_impulse",
                    properties.vacuumSpecificImpulse(), properties.seaLevelSpecificImpulse() > 0
                            ? properties.seaLevelSpecificImpulse() : properties.vacuumSpecificImpulse()));
            if (properties.electricPower() > 0) {
                tooltip.add(Component.translatable("item.blockspaceprogram.part.electric_power", properties.electricPower()));
            }
        }
        for (PartConnector connector : part.connectors()) {
            var center = connector.center();
            tooltip.add(Component.translatable("item.blockspaceprogram.part.connector",
                    Component.translatable("connector.blockspaceprogram." + connector.kind().getSerializedName()),
                    Component.translatable("direction.blockspaceprogram." + connector.normal().getName()),
                    connector.faceWidth(), connector.faceHeight(), center.x, center.y, center.z));
        }
        tooltip.addAll(part.fuelTooltips());
    }
}

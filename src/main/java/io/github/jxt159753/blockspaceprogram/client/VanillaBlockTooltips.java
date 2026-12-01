package io.github.jxt159753.blockspaceprogram.client;

import io.github.jxt159753.blockspaceprogram.assembly.HullAssembly;
import io.github.jxt159753.blockspaceprogram.assembly.HullFairings;
import io.github.jxt159753.blockspaceprogram.part.PartTooltips;
import io.github.jxt159753.blockspaceprogram.part.PartType;
import io.github.jxt159753.blockspaceprogram.part.TankWallProperties;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentUtils;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.block.Block;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;

final class VanillaBlockTooltips {
    private static final List<Map.Entry<TagKey<Block>, String>> ROLES = List.of(
            Map.entry(PartType.ENGINE_NOZZLES, "engine_nozzle"),
            Map.entry(PartType.COMMAND_SEATS, "command_seat"),
            Map.entry(PartType.LANDING_LEGS, "landing_leg"),
            Map.entry(TankWallProperties.WALLS, "tank_wall"),
            Map.entry(HullFairings.PANELS, "fairing_panel"),
            Map.entry(HullAssembly.HULL_BOUNDARY, "hull_boundary"),
            Map.entry(HullAssembly.HULL_INTERACTIVE, "hull_interactive"));

    private VanillaBlockTooltips() {}

    static void append(ItemTooltipEvent event) {
        if (!(event.getItemStack().getItem() instanceof BlockItem item)
                || !BuiltInRegistries.BLOCK.getKey(item.getBlock()).getNamespace().equals("minecraft")
                || event.getToolTip().isEmpty()) {
            return;
        }
        var state = item.getBlock().defaultBlockState();
        var roles = new ArrayList<Component>();
        for (var role : ROLES) {
            if (state.is(role.getKey())) {
                roles.add(PartTooltips.text("role." + role.getValue()));
            }
        }
        boolean showDetails = PartTooltips.detailsRequested();
        if (roles.isEmpty() && !showDetails) {
            return;
        }

        var lines = new ArrayList<Component>();
        PartTooltips.appendBlockStats(state, lines);
        if (!roles.isEmpty()) {
            lines.addFirst(ComponentUtils.formatList(roles, Component.literal(" · ").withStyle(ChatFormatting.GRAY)));
            if (!showDetails && lines.size() > 1) {
                lines.subList(1, lines.size()).clear();
                lines.add(PartTooltips.detailsHint());
            }
        } else if (!lines.isEmpty()) {
            lines.addFirst(PartTooltips.text("as_hull"));
        }
        event.getToolTip().addAll(1, lines);
    }
}

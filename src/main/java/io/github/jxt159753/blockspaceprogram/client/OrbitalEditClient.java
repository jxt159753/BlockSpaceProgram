package io.github.jxt159753.blockspaceprogram.client;

import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.assembly.HullAssembly;
import io.github.jxt159753.blockspaceprogram.assembly.OrbitalEditNetworking;
import io.github.jxt159753.blockspaceprogram.assembly.OrbitalEditNetworking.Pending;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

@EventBusSubscriber(modid = BlockSpaceProgram.MOD_ID, value = Dist.CLIENT)
public final class OrbitalEditClient {
    private static final Map<Pending, Long> PENDING = new HashMap<>();

    private OrbitalEditClient() {}

    private static boolean available(Minecraft game) {
        return game.player != null && game.level != null && !game.player.isSpectator()
                && ModList.get().isLoaded("sable") && OrbitalEditNetworking.available(game.player.connection);
    }

    @SubscribeEvent
    public static void place(InputEvent.InteractionKeyMappingTriggered event) {
        var game = Minecraft.getInstance();
        if (!event.isUseItem() || !available(game) || !(game.hitResult instanceof BlockHitResult hit)
                || hit.getType() != HitResult.Type.BLOCK || !game.player.isShiftKeyDown()
                && game.level.getBlockState(hit.getBlockPos()).is(HullAssembly.HULL_INTERACTIVE)) return;
        var hand = event.getHand();
        if (hand == InteractionHand.MAIN_HAND && game.player.getMainHandItem().isEmpty()) hand = InteractionHand.OFF_HAND;
        if (game.player.getItemInHand(hand).getItem() instanceof BlockItem
                && SableOrbitalEditClient.send(game, hit, hand, false)) {
            event.setCanceled(true);
            if (hand != event.getHand()) {
                event.setSwingHand(false);
                game.player.swing(hand);
            }
        }
    }

    @SubscribeEvent
    public static void mine(PlayerInteractEvent.LeftClickBlock event) {
        if (!event.getLevel().isClientSide || event.getAction() != PlayerInteractEvent.LeftClickBlock.Action.START) return;
        var game = Minecraft.getInstance();
        if (available(game) && game.hitResult instanceof BlockHitResult hit && hit.getBlockPos().equals(event.getPos())) {
            SableOrbitalEditClient.send(game, hit, InteractionHand.MAIN_HAND, true);
        }
    }

    public static void pending(Pending pending) {
        var level = Minecraft.getInstance().level;
        if (level == null) return;
        if (pending.show()) PENDING.put(pending, level.getGameTime() + 120);
        else PENDING.remove(new Pending(pending.ship(), pending.cell(), true));
    }

    @SubscribeEvent
    public static void clear(ClientPlayerNetworkEvent.LoggingOut event) {
        PENDING.clear();
    }

    @SubscribeEvent
    public static void draw(RenderLevelStageEvent event) {
        if (PENDING.isEmpty() || event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES) return;
        var game = Minecraft.getInstance();
        if (available(game)) {
            PENDING.values().removeIf(expiry -> expiry <= game.level.getGameTime());
            SableOrbitalEditClient.draw(game, event, PENDING.keySet());
        }
    }
}

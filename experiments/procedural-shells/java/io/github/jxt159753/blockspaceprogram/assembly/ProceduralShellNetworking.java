package io.github.jxt159753.blockspaceprogram.assembly;

import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.part.ProceduralPart;
import io.github.jxt159753.blockspaceprogram.part.ProceduralShellMaterials;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

@EventBusSubscriber(modid = BlockSpaceProgram.MOD_ID)
public final class ProceduralShellNetworking {
    private ProceduralShellNetworking() {}

    @SubscribeEvent
    public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("1").optional().playToServer(TankRequest.TYPE, TankRequest.CODEC, (payload, context) -> {
            if (context.player() instanceof ServerPlayer player && player.containerMenu instanceof AssemblyMenu menu
                    && menu.getType() == BlockSpaceProgram.ASSEMBLY_MENU.get() && menu.containerId == payload.container()
                    && menu.stillValid(player) && player.getAbilities().instabuild && !menu.readOnly()) {
                ProceduralPart shape;
                try {
                    shape = ProceduralPart.tank(payload.bottom(), payload.top(), payload.length(), payload.collision());
                } catch (IllegalArgumentException invalid) {
                    return;
                }
                var item = new ItemStack(BlockSpaceProgram.BAKED_PART.get());
                item.set(BlockSpaceProgram.PART_DATA.get(),
                        shape.bake(ProceduralShellMaterials.get(BlockSpaceProgram.FUEL_TANK.get())));
                if (!player.addItem(item)) {
                    player.displayClientMessage(Component.translatable("procedural_shells.blockspaceprogram.inventory_full"), true);
                }
            }
        });
    }

    public record TankRequest(int container, int bottom, int top, int length, boolean collision) implements CustomPacketPayload {
        public static final Type<TankRequest> TYPE = new Type<>(
                ResourceLocation.fromNamespaceAndPath(BlockSpaceProgram.MOD_ID, "procedural_tank_trial"));
        private static final StreamCodec<FriendlyByteBuf, TankRequest> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, TankRequest::container, ByteBufCodecs.VAR_INT, TankRequest::bottom,
                ByteBufCodecs.VAR_INT, TankRequest::top, ByteBufCodecs.VAR_INT, TankRequest::length,
                ByteBufCodecs.BOOL, TankRequest::collision, TankRequest::new);

        @Override
        public Type<TankRequest> type() {
            return TYPE;
        }
    }
}
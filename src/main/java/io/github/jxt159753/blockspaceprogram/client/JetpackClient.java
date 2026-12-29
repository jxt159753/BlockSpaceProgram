package io.github.jxt159753.blockspaceprogram.client;

import com.mojang.blaze3d.vertex.PoseStack;
import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.assembly.ShipSoundMix;
import io.github.jxt159753.blockspaceprogram.orbit.EvaFlight;
import io.github.jxt159753.blockspaceprogram.orbit.JetpackItem;
import io.github.jxt159753.blockspaceprogram.orbit.SuitOxygen;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RegisterParticleProvidersEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;

@EventBusSubscriber(modid = BlockSpaceProgram.MOD_ID, value = Dist.CLIENT)
public final class JetpackClient {
    private static final ResourceLocation TEXTURE = ResourceLocation.fromNamespaceAndPath(
            BlockSpaceProgram.MOD_ID, "textures/entity/jetpack.png");
    private static final Map<UUID, JetLoop> LOOPS = new HashMap<>();

    private JetpackClient() {}

    @SubscribeEvent
    public static void layers(EntityRenderersEvent.AddLayers event) {
        for (var skin : event.getSkins()) {
            if (event.getSkin(skin) instanceof PlayerRenderer renderer) renderer.addLayer(new PackLayer(renderer));
        }
    }

    @SubscribeEvent
    public static void particles(RegisterParticleProvidersEvent event) {
        event.registerSprite(BlockSpaceProgram.JETPACK_FLAME.get(), (type, level, x, y, z, dx, dy, dz) ->
                new Flame(level, x, y, z, dx, dy, dz));
    }

    @SubscribeEvent
    public static void hud(RegisterGuiLayersEvent event) {
        event.registerAbove(VanillaGuiLayers.AIR_LEVEL, ResourceLocation.fromNamespaceAndPath(BlockSpaceProgram.MOD_ID, "jetpack"),
                (graphics, ticks) -> {
                    var game = Minecraft.getInstance();
                    var player = game.player;
                    if (player == null || game.options.hideGui || !game.gameMode.canHurtPlayer()) return;
                    var pack = player.getItemBySlot(EquipmentSlot.CHEST);
                    if (!(pack.getItem() instanceof JetpackItem item)) return;
                    boolean power = player.getData(BlockSpaceProgram.EVA_STATUS) != EvaFlight.OFF;
                    boolean oxygen = pack.is(BlockSpaceProgram.SPACESUIT_CHESTPLATE.get())
                            && game.gameMode.getPlayerMode() == GameType.SURVIVAL && !RemoteControlClient.active();
                    if (!power && !oxygen) return;
                    int center = graphics.guiWidth() / 2;
                    // Reserve one row above the health bars so suit warnings and item names stay readable.
                    int bars = Math.max(game.gui.leftHeight, game.gui.rightHeight);
                    int y = graphics.guiHeight() - bars + 1;
                    game.gui.leftHeight = game.gui.rightHeight = bars + (oxygen ? 13 : 10);
                    if (oxygen) drawOxygen(graphics, game, center - 91, y - 4, SuitOxygen.read(pack));
                    if (!power) return;
                    int x = oxygen ? center + 10 : center - 40;
                    double fraction = JetpackItem.charge(pack) / JetpackItem.capacity();
                    graphics.fill(x - 1, y - 1, x + 81, y + 5, 0xDB0F1722);
                    graphics.fill(x, y, x + 80, y + 4, 0xEE35404A);
                    graphics.fill(x, y, x + (int) Math.ceil(80 * fraction), y + 4, 0xFF000000 | item.getBarColor(pack));
                });
    }

    private static void drawOxygen(GuiGraphics graphics, Minecraft game, int x, int y, SuitOxygen oxygen) {
        var label = Component.translatable("eva.blockspaceprogram.oxygen_label");
        String time = FlightInstrumentReadouts.burnDuration(oxygen.seconds());
        int color = oxygen.seconds() == 0 ? 0xFFFF655B : oxygen.low() ? 0xFFFFC15E : 0xFF79E6C0;
        int start = x + game.font.width(label) + 5;
        int end = x + 76 - game.font.width(time);
        int filled = (int) Math.ceil((end - start) * (double) oxygen.seconds() / oxygen.capacity());
        graphics.fill(x - 1, y, x + 82, y + 12, 0xDB0F1722);
        graphics.drawString(game.font, label, x + 2, y + 2, color);
        graphics.fill(start, y + 4, end, y + 8, 0xFF35404A);
        graphics.fill(start, y + 4, start + filled, y + 8, color);
        graphics.drawString(game.font, time, end + 3, y + 2, color);
    }

    private static boolean active(AbstractClientPlayer player) {
        return player.isAlive() && !player.isRemoved() && player.level() == Minecraft.getInstance().level
                && player.getItemBySlot(EquipmentSlot.CHEST).getItem() instanceof JetpackItem
                && player.getData(BlockSpaceProgram.EVA_STATUS) == EvaFlight.ACTIVE;
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        var game = Minecraft.getInstance();
        LOOPS.values().removeIf(loop -> loop.player.level() != game.level || loop.player.isRemoved() || loop.isStopped());
        if (game.level == null || game.isPaused()) return;
        for (var player : game.level.players()) {
            if (!active(player)) continue;
            LOOPS.computeIfAbsent(player.getUUID(), id -> {
                var loop = new JetLoop(player);
                game.getSoundManager().play(loop);
                return loop;
            });
            if (player.isInvisible()) continue;
            float yaw = -player.yBodyRot * Mth.DEG_TO_RAD;
            var velocity = player.getDeltaMovement();
            for (int side = -1; side <= 1; side += 2) {
                var nozzle = new Vec3(0.21 * side, 0.68, -0.27).yRot(yaw).add(player.position());
                game.level.addParticle(BlockSpaceProgram.JETPACK_FLAME.get(), nozzle.x, nozzle.y, nozzle.z,
                        velocity.x, velocity.y - 0.075, velocity.z);
            }
        }
    }

    private static final class JetLoop extends AbstractTickableSoundInstance {
        final AbstractClientPlayer player;

        JetLoop(AbstractClientPlayer player) {
            super(BlockSpaceProgram.JETPACK_LOOP.get(), SoundSource.PLAYERS, SoundInstance.createUnseededRandom());
            this.player = player;
            looping = true;
            volume = 0;
            tick();
        }

        @Override
        public void tick() {
            volume = ShipSoundMix.loopVolume(volume, active(player) ? 0.45F : 0);
            if (volume == 0) stop();
            x = player.getX();
            y = player.getY() + 1;
            z = player.getZ();
        }
    }

    private static final class Flame extends TextureSheetParticle {
        Flame(ClientLevel level, double x, double y, double z, double dx, double dy, double dz) {
            super(level, x, y, z);
            setParticleSpeed(dx, dy, dz);
            lifetime = 4;
            quadSize = 0.075F;
            hasPhysics = false;
            friction = 1;
        }

        @Override
        public void tick() {
            super.tick();
            float fraction = age / (float) lifetime;
            setColor(1 - fraction * 0.6F, 1 - fraction * 0.22F, 1);
            setAlpha(Math.max(0, 1 - fraction));
        }

        @Override public int getLightColor(float partialTick) { return 0xF000F0; }
        @Override public ParticleRenderType getRenderType() { return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT; }
    }

    private static final class PackLayer extends RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {
        private final ModelPart pack;

        PackLayer(PlayerRenderer renderer) {
            super(renderer);
            var mesh = new MeshDefinition();
            var body = CubeListBuilder.create()
                    .texOffs(0, 0).addBox(-3, 1, 2, 6, 10, 4)
                    .texOffs(0, 16).addBox(-2.5F, 0.5F, 2.25F, 5, 11, 3)
                    .texOffs(20, 0).addBox(-2.5F, 1.5F, 6, 5, 9, 1)
                    .texOffs(24, 16).addBox(-1.5F, 3.5F, 7, 3, 1, 0.25F);
            for (int side : new int[]{-1, 1}) {
                float x = side * 3.5F;
                body.texOffs(32, 0).addBox(x - 1, 2, 2.5F, 2, 7, 3)
                        .texOffs(32, 12).addBox(x - 1.25F, 8.75F, 2.25F, 2.5F, 2, 3.5F)
                        .texOffs(32, 20).addBox(x - 1, 10.75F, 2.5F, 2, 1, 3);
            }
            mesh.getRoot().addOrReplaceChild("jetpack", body, PartPose.ZERO);
            pack = LayerDefinition.create(mesh, 64, 32).bakeRoot();
        }

        @Override
        public void render(PoseStack pose, MultiBufferSource buffers, int light, AbstractClientPlayer player,
                float swing, float amount, float partialTick, float age, float yaw, float pitch) {
            if (player.isInvisible() || !(player.getItemBySlot(EquipmentSlot.CHEST).getItem() instanceof JetpackItem)) return;
            pose.pushPose();
            getParentModel().body.translateAndRotate(pose);
            pack.render(pose, buffers.getBuffer(RenderType.entityCutoutNoCull(TEXTURE)), light, OverlayTexture.NO_OVERLAY);
            pose.popPose();
        }
    }
}

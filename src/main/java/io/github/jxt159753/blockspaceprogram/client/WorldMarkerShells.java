package io.github.jxt159753.blockspaceprogram.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexFormatElement;
import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.collision.ShipCollisionLayout;
import io.github.jxt159753.blockspaceprogram.part.HeatShieldBlock;
import io.github.jxt159753.blockspaceprogram.part.HeatShieldProfile;
import io.github.jxt159753.blockspaceprogram.part.NoseConeBlock;
import io.github.jxt159753.blockspaceprogram.part.NoseConeLayout.Fit;
import io.github.jxt159753.blockspaceprogram.part.NoseConeLayout.Match;
import io.github.jxt159753.blockspaceprogram.part.NoseConeProfile;
import io.github.jxt159753.blockspaceprogram.part.NoseConeStyles;
import io.github.jxt159753.blockspaceprogram.part.RevolvedProfile;
import io.github.jxt159753.blockspaceprogram.part.ShellMarkerBlock;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongLinkedOpenHashSet;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL30;

/** Keeps fitted world noses and heat shields and shares a GPU mesh between instances of the same shape and paint. */
final class WorldMarkerShells implements AutoCloseable {
    private static final long MESH_BUDGET_NS = 2_000_000;

    private final ClientLevel level;
    private final Long2ObjectMap<BlockState> markers = new Long2ObjectOpenHashMap<>();
    private final Long2ObjectMap<Match> matches = new Long2ObjectOpenHashMap<>();
    private final Long2ObjectMap<Instance> instances = new Long2ObjectOpenHashMap<>();
    private final LongLinkedOpenHashSet pending = new LongLinkedOpenHashSet();
    private final Map<MeshKey, Mesh> meshes = new HashMap<>();
    private final Matrix4f view = new Matrix4f();
    private final Matrix4f localView = new Matrix4f();
    private @Nullable NoseConeStyles.Settings settings;
    private boolean fullNoses;
    private boolean fullShields;
    private boolean iris;
    private boolean reloadMeshes;

    WorldMarkerShells(ClientLevel level) {
        this.level = level;
    }

    void track(long cell, BlockState state) {
        if (!ShellMarkerBlock.isVisible(state)) {
            untrack(cell);
            return;
        }
        if (state != markers.put(cell, state)) {
            pending.add(cell);
        }
    }

    void untrack(long cell) {
        markers.remove(cell);
        matches.remove(cell);
        pending.remove(cell);
        release(instances.remove(cell));
    }

    @Nullable Match match(long cell) {
        return matches.get(cell);
    }

    void setMatch(long cell, @Nullable Match match) {
        if (markers.containsKey(cell)) {
            var previous = match == null ? matches.remove(cell) : matches.put(cell, match);
            if (!Objects.equals(previous == null ? null : previous.fit(), match == null ? null : match.fit())) {
                pending.add(cell);
            }
        }
    }

    void reloadMeshes() {
        reloadMeshes = true;
    }

    void advance(boolean fullNoses, boolean fullShields) {
        var next = NoseConeStyles.client();
        boolean irisNow = BlockSpaceProgram.isIrisShaderPackInUse();
        if (reloadMeshes || iris != irisNow) {
            iris = irisNow;
            reloadMeshes = false;
            close();
            pending.addAll(markers.keySet());
        }
        if (this.fullNoses != fullNoses || this.fullShields != fullShields || !next.equals(settings)) {
            this.fullNoses = fullNoses;
            this.fullShields = fullShields;
            settings = next;
            pending.addAll(markers.keySet());
        }
        long deadline = System.nanoTime() + MESH_BUDGET_NS;
        while (!pending.isEmpty() && System.nanoTime() < deadline) {
            update(pending.removeFirstLong(), next);
        }
    }

    private void update(long cell, NoseConeStyles.Settings settings) {
        var state = markers.get(cell);
        boolean shield = state.getBlock() instanceof HeatShieldBlock;
        boolean fullSize = shield ? fullShields : fullNoses;
        var marker = BlockPos.of(cell);
        var match = fullSize ? matches.get(cell) : null;
        Fit fit = match == null ? null : match.fit();
        double diameter = fit == null ? 1 : fit.diameter();
        double ratio = shield ? 1 : settings.values(NoseConeBlock.appearance(state).style()).lengthRatio();
        double height = shield ? 1 : diameter * ratio;
        if (!fullSize || height > level.getHeight()) {
            fit = null;
            diameter = 1;
            height = Math.min(1, ratio);
        }
        var origin = fit == null ? Vec3.atBottomCenterOf(marker) : new Vec3(fit.x(), fit.y(), fit.z());
        var key = new MeshKey(state, diameter, height, shield && !fullSize);
        var previous = instances.get(cell);
        if (previous != null && previous.mesh.key.equals(key) && previous.origin.equals(origin)) {
            return;
        }
        var mesh = meshes.computeIfAbsent(key, Mesh::new);
        mesh.references++;
        instances.put(cell, new Instance(mesh, origin, marker));
        release(previous);
    }

    private void release(@Nullable Instance instance) {
        if (instance != null && --instance.mesh.references == 0) {
            instance.mesh.buffer.close();
            meshes.remove(instance.mesh.key);
        }
    }

    @Override
    public void close() {
        meshes.values().forEach(mesh -> mesh.buffer.close());
        meshes.clear();
        instances.clear();
    }

    Set<BlockPos> cells(BlockPos pos) {
        var instance = instances.get(pos.asLong());
        return instance == null ? Set.of(pos) : instance.cells();
    }

    void draw(PoseStack poses, Camera camera, Frustum frustum, boolean shadow) {
        if (instances.isEmpty()) {
            return;
        }
        var type = Sheets.cutoutBlockSheet();
        type.setupRenderState();
        var shader = RenderSystem.getShader();
        Mesh bound = null;
        int previousLight = -1;
        try {
            if (shader == null) {
                return;
            }
            var eye = camera.getPosition();
            view.set(RenderSystem.getModelViewMatrix()).mul(poses.last().pose());
            shader.setDefaultUniforms(VertexFormat.Mode.QUADS, view, RenderSystem.getProjectionMatrix(),
                    Minecraft.getInstance().getWindow());
            shader.apply();
            for (var instance : instances.values()) {
                if (!frustum.isVisible(instance.bounds)) {
                    continue;
                }
                var origin = instance.origin;
                localView.set(view).translate((float) (origin.x - eye.x), (float) (origin.y - eye.y),
                        (float) (origin.z - eye.z));
                if (shader.MODEL_VIEW_MATRIX != null) {
                    shader.MODEL_VIEW_MATRIX.set(localView);
                    shader.MODEL_VIEW_MATRIX.upload();
                }
                int light = shadow ? LightTexture.FULL_BRIGHT : instance.light(level);
                var mesh = instance.mesh;
                if (bound != mesh) {
                    mesh.buffer.bind();
                    bound = mesh;
                }
                if (previousLight != light) {
                    GL30.glVertexAttribI2i(mesh.lightAttribute, light & 0xFFFF, light >>> 16);
                    previousLight = light;
                }
                mesh.buffer.draw();
            }
        } finally {
            VertexBuffer.unbind();
            if (bound != null) {
                GL30.glVertexAttribI2i(bound.lightAttribute, 0, 0);
            }
            if (shader != null) {
                shader.clear();
            }
            type.clearRenderState();
        }
    }

    private record MeshKey(BlockState state, double diameter, double height, boolean plate) {}

    private static final class Mesh {
        private final MeshKey key;
        private final RevolvedProfile profile;
        private final VertexBuffer buffer;
        private final int lightAttribute;
        private int references;

        private Mesh(MeshKey key) {
            this.key = key;
            try (var storage = new ByteBufferBuilder(4096)) {
                var vertices = new BufferBuilder(storage, VertexFormat.Mode.QUADS, Sheets.cutoutBlockSheet().format());
                if (key.state().getBlock() instanceof HeatShieldBlock) {
                    profile = key.plate() ? HeatShieldProfile.plate() : HeatShieldProfile.create(key.diameter());
                    ShellMesh.bakeHeatShield(profile, vertices);
                } else {
                    var appearance = NoseConeBlock.appearance(key.state());
                    var control = NoseConeProfile.control(key.diameter(), key.height() / key.diameter());
                    profile = appearance.style().silhouette().tessellate(control);
                    NoseConeMesh.bake(appearance, profile, ShellMesh.sprite("nose_cone_skin"), vertices);
                }
                try (var data = vertices.buildOrThrow()) {
                    lightAttribute = data.drawState().format().getElements().indexOf(VertexFormatElement.UV2);
                    buffer = new VertexBuffer(VertexBuffer.Usage.STATIC);
                    buffer.bind();
                    try {
                        buffer.upload(data);
                        // Light changes independently of the mesh. Set UV2 once for the whole draw.
                        GL30.glDisableVertexAttribArray(lightAttribute);
                    } catch (RuntimeException error) {
                        buffer.close();
                        throw error;
                    } finally {
                        VertexBuffer.unbind();
                    }
                }
            }
        }
    }

    private static final class Instance {
        private final Mesh mesh;
        private final Vec3 origin;
        private final AABB bounds;
        private final BlockPos marker;
        private final BlockPos lightSample;
        private long lightTick = Long.MIN_VALUE;
        private int light;
        private @Nullable Set<BlockPos> cells;

        private Instance(Mesh mesh, Vec3 origin, BlockPos marker) {
            this.mesh = mesh;
            this.origin = origin;
            this.marker = marker;
            double radius = mesh.key.diameter() / 2;
            bounds = new AABB(origin.x - radius, origin.y, origin.z - radius,
                    origin.x + radius, origin.y + mesh.key.height(), origin.z + radius);
            lightSample = mesh.key.state().getBlock() instanceof HeatShieldBlock ? marker.below()
                    : BlockPos.containing(origin.x, bounds.maxY, origin.z);
        }

        private int light(ClientLevel level) {
            long now = level.getGameTime();
            if (lightTick != now) {
                lightTick = now;
                int tipLight = LevelRenderer.getLightColor(level, lightSample);
                int baseLight = LevelRenderer.getLightColor(level, marker);
                light = LightTexture.pack(Math.max(LightTexture.block(tipLight), LightTexture.block(baseLight)),
                        Math.max(LightTexture.sky(tipLight), LightTexture.sky(baseLight)));
            }
            return light;
        }

        private Set<BlockPos> cells() {
            if (cells == null) {
                cells = ShipCollisionLayout.revolvedCells(mesh.profile, origin, Direction.UP, bounds);
            }
            return cells;
        }
    }
}

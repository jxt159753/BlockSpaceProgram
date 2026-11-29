package io.github.jxt159753.blockspaceprogram.client;

import net.minecraft.client.Camera;
import net.minecraft.world.phys.Vec3;

/** Position-only camera for the vanilla occlusion worker's initial section queue. */
public final class OcclusionCamera extends Camera {
    public OcclusionCamera(Vec3 position) {
        setPosition(position);
    }
}

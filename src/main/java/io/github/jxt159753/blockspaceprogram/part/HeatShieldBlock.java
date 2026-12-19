package io.github.jxt159753.blockspaceprogram.part;

import net.minecraft.core.Direction;

/** The underside marker has neither paint nor a selectable style. */
public final class HeatShieldBlock extends ShellMarkerBlock {
    public HeatShieldBlock(Properties properties) {
        super(properties, Direction.DOWN);
    }
}

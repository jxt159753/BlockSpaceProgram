package io.github.jxt159753.blockspaceprogram.client;

import io.github.jxt159753.blockspaceprogram.assembly.AssembledShipEntity;
import net.minecraft.client.Minecraft;
import net.neoforged.neoforge.client.settings.IKeyConflictContext;
import net.neoforged.neoforge.client.settings.KeyConflictContext;

enum FlightKeyContext implements IKeyConflictContext {
    PILOT, PLACEMENT;

    static boolean piloting(Minecraft game) {
        return game.player != null && game.player.getVehicle() instanceof AssembledShipEntity ship
                && ship.isFlyingShip() && ship.getFirstPassenger() == game.player;
    }

    @Override
    public boolean isActive() {
        var game = Minecraft.getInstance();
        return game.screen == null && (this == PILOT) == piloting(game);
    }

    @Override
    public boolean conflicts(IKeyConflictContext other) {
        return this == other || other == KeyConflictContext.IN_GAME || other == KeyConflictContext.UNIVERSAL;
    }
}

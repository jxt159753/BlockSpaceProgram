package io.github.jxt159753.blockspaceprogram.compat.computercraft;

import dan200.computercraft.api.ComputerCraftAPI;
import dan200.computercraft.api.filesystem.Mount;
import dan200.computercraft.api.lua.LuaFunction;
import dan200.computercraft.api.peripheral.IComputerAccess;
import dan200.computercraft.api.peripheral.IPeripheral;
import dan200.computercraft.api.peripheral.PeripheralCapability;
import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;

public final class TestPeripheral implements IPeripheral {
    private final ComputerTrial run;
    private final BlockPos pos;
    private final MinecraftServer server;
    private final Mount mount;
    private final Map<IComputerAccess, String> paths = new ConcurrentHashMap<>();

    static void register(RegisterCapabilitiesEvent event) {
        event.registerBlock(PeripheralCapability.get(), (level, pos, state, entity, side) -> {
            var run = ComputerTrial.active();
            if (run == null || run.computer == null || level != run.computer.getLevel()
                    || !pos.equals(run.computer.getBlockPos().above())) return null;
            return new TestPeripheral(run, pos);
        }, BlockSpaceProgram.COMMAND_SEAT.get());
    }

    private TestPeripheral(ComputerTrial run, BlockPos pos) {
        this.run = run;
        this.pos = pos.immutable();
        server = run.ship.getServer();
        mount = ComputerCraftAPI.createResourceMount(server, BlockSpaceProgram.MOD_ID, "bsp");
    }

    @Override
    public String getType() {
        return "bsp_test_computer";
    }

    @Override
    public boolean equals(IPeripheral other) {
        return other instanceof TestPeripheral port && run == port.run && pos.equals(port.pos);
    }

    @Override
    public void attach(IComputerAccess computer) {
        String path = computer.mount("bsp", mount);
        if (path != null) paths.put(computer, path);
        ComputerTrial.LOG.info("BSP588 attach id={} path={}", computer.getID(), path);
    }

    @Override
    public void detach(IComputerAccess computer) {
        var path = paths.remove(computer);
        if (path != null) computer.unmount(path);
    }

    @LuaFunction(mainThread = true)
    public final int tick() {
        return server.getTickCount();
    }

    @LuaFunction(mainThread = true)
    public final String profile() {
        return run.profile;
    }

    @LuaFunction(mainThread = true)
    public final Map<String, Object> sample() {
        var data = new HashMap<>(run.ascent.telemetry());
        data.put("tick", tick());
        return data;
    }

    @LuaFunction(mainThread = true)
    public final void command(String phase, double pitch, double target, double maxQ, double maxG) {
        run.ascent.set(phase, pitch, target, maxQ, maxG);
    }

    @LuaFunction(mainThread = true)
    public final boolean stage() {
        return run.ascent.stage(run.ship, tick());
    }

    @LuaFunction(mainThread = true)
    public final Map<String, Object> docking() {
        return run.docking == null ? Map.of() : run.docking.telemetry();
    }

    @LuaFunction(mainThread = true)
    public final void velocity(String phase, double x, double y, double z) {
        if (run.docking != null) run.docking.command(phase, x, y, z);
    }

    @LuaFunction(mainThread = true)
    public final void report(IComputerAccess computer, String name, String message) {
        run.report(computer.getID(), tick(), name, message);
    }
}

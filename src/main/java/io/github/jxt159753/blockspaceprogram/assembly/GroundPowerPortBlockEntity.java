package io.github.jxt159753.blockspaceprogram.assembly;

import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.energy.IEnergyStorage;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import org.jetbrains.annotations.Nullable;

public final class GroundPowerPortBlockEntity extends BlockEntity implements IEnergyStorage {
    static final double CAPACITY = 20_000;
    private static final Map<ServerLevel, Set<GroundPowerPortBlockEntity>> PORTS = new IdentityHashMap<>();
    private static Function<GroundPowerPortBlockEntity, ExternalPower> powerFactory = port -> null;
    @Nullable private final ExternalPower externalPower;
    private double joules;

    public interface ExternalPower {
        void load(CompoundTag tag);
        void save(CompoundTag tag);
        void connect();
        void disconnect();
        double drawJoules(double requested);
    }

    public static void registerExternalPower(Function<GroundPowerPortBlockEntity, ExternalPower> factory) {
        powerFactory = factory;
    }

    @Nullable
    public ExternalPower externalPower() {
        return externalPower;
    }

    public GroundPowerPortBlockEntity(BlockPos pos, BlockState state) {
        super(BlockSpaceProgram.GROUND_POWER_PORT_ENTITY.get(), pos, state);
        externalPower = powerFactory.apply(this);
    }

    static void register() {
        NeoForge.EVENT_BUS.addListener((LevelEvent.Unload event) -> {
            if (event.getLevel() instanceof ServerLevel server) PORTS.remove(server);
        });
        NeoForge.EVENT_BUS.addListener((LevelTickEvent.Post event) -> {
            if (!(event.getLevel() instanceof ServerLevel server) || server.getGameTime() % 20 != 0
                    || !server.tickRateManager().runsNormally()) return;
            var ports = PORTS.get(server);
            if (ports == null || ports.isEmpty()) return;
            List<AssembledShipEntity> ships = ModList.get().isLoaded("sable")
                    ? SableShipFlight.groundPowerTargets(server) : List.of();
            for (var port : List.copyOf(ports)) {
                if (!port.isRemoved() && ports.contains(port)) port.transfer(server, ships);
            }
        });
    }

    @Override
    public void onLoad() {
        super.onLoad();
        if (level instanceof ServerLevel server) {
            PORTS.computeIfAbsent(server, ignored -> new LinkedHashSet<>()).add(this);
            if (externalPower != null) externalPower.connect();
        }
    }

    private void unregister() {
        if (level instanceof ServerLevel server) {
            var ports = PORTS.get(server);
            if (ports != null) ports.remove(this);
            if (externalPower != null) externalPower.disconnect();
        }
    }

    @Override
    public void setRemoved() {
        unregister();
        super.setRemoved();
    }

    @Override
    public void onChunkUnloaded() {
        unregister();
        super.onChunkUnloaded();
    }

    private void transfer(ServerLevel server, List<AssembledShipEntity> ships) {
        double limit = ShipServerConfig.GROUND_CHARGE_POWER.get();
        if (externalPower != null && limit > 0 && joules < CAPACITY) {
            double supplied = externalPower.drawJoules(Math.min(limit, CAPACITY - joules));
            if (supplied > 0) {
                joules = Math.min(CAPACITY, joules + supplied);
                setChanged();
            }
        }
        double remaining = Math.min(joules, limit);
        double delivered = 0;
        var center = Vec3.atCenterOf(worldPosition);
        for (var ship : ships) {
            if (remaining <= 0) break;
            var flight = ship.activeFlight();
            if (flight == null) continue;
            double accepted = flight.chargeFromGround(center, remaining);
            delivered += accepted;
            remaining -= accepted;
        }
        boolean charging = delivered > 0;
        if (charging) {
            joules = Math.max(0, joules - delivered);
            setChanged();
        }
        var state = getBlockState();
        if (state.getValue(GroundPowerPortBlock.CHARGING) != charging) {
            server.setBlock(worldPosition, state.setValue(GroundPowerPortBlock.CHARGING, charging), Block.UPDATE_ALL);
        }
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        if (externalPower != null) externalPower.load(tag);
        double stored = tag.getDouble("Joules");
        joules = Double.isFinite(stored) ? Math.clamp(stored, 0, CAPACITY) : 0;
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (externalPower != null) externalPower.save(tag);
        tag.putDouble("Joules", joules);
    }

    @Override
    public int receiveEnergy(int maxReceive, boolean simulate) {
        if (maxReceive <= 0 || isRemoved() || !(level instanceof ServerLevel)) return 0;
        double unit = ShipServerConfig.joulesPerFe();
        int accepted = Math.min(maxReceive, (int) ((CAPACITY - joules) / unit));
        if (!simulate && accepted > 0) {
            joules = Math.min(CAPACITY, joules + accepted * unit);
            setChanged();
        }
        return accepted;
    }

    @Override public int extractEnergy(int maxExtract, boolean simulate) { return 0; }
    @Override public int getEnergyStored() { return (int) (joules / ShipServerConfig.joulesPerFe()); }
    @Override public int getMaxEnergyStored() { return (int) (CAPACITY / ShipServerConfig.joulesPerFe()); }
    @Override public boolean canExtract() { return false; }
    @Override public boolean canReceive() { return true; }
}

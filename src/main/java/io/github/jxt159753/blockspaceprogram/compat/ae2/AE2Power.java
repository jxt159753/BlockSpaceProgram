package io.github.jxt159753.blockspaceprogram.compat.ae2;

import appeng.api.AECapabilities;
import appeng.api.config.AccessRestriction;
import appeng.api.config.Actionable;
import appeng.api.config.PowerMultiplier;
import appeng.api.config.PowerUnit;
import appeng.api.implementations.items.IAEItemPowerStorage;
import appeng.api.networking.GridHelper;
import appeng.api.networking.IGridNode;
import appeng.api.networking.IInWorldGridNodeHost;
import appeng.api.networking.IManagedGridNode;
import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.assembly.GroundPowerPortBlockEntity;
import io.github.jxt159753.blockspaceprogram.assembly.ShipServerConfig;
import io.github.jxt159753.blockspaceprogram.orbit.JetpackItem;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ArmorMaterial;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import org.jetbrains.annotations.Nullable;

public final class AE2Power {
    private AE2Power() {}

    public static JetpackItem jetpack(Holder<ArmorMaterial> material, Item.Properties properties) {
        return new Jetpack(material, properties);
    }

    public static void register(IEventBus modBus) {
        GroundPowerPortBlockEntity.registerExternalPower(GridPort::new);
        modBus.addListener((RegisterCapabilitiesEvent event) -> event.registerBlockEntity(
                AECapabilities.IN_WORLD_GRID_NODE_HOST, BlockSpaceProgram.GROUND_POWER_PORT_ENTITY.get(),
                (port, context) -> (GridPort) port.externalPower()));
    }

    private static double toAE(double joules) {
        return PowerUnit.FE.convertTo(PowerUnit.AE, joules / ShipServerConfig.joulesPerFe());
    }

    private static double toJoules(double ae) {
        return PowerUnit.AE.convertTo(PowerUnit.FE, ae) * ShipServerConfig.joulesPerFe();
    }

    private static final class Jetpack extends JetpackItem implements IAEItemPowerStorage {
        Jetpack(Holder<ArmorMaterial> material, Properties properties) {
            super(material, properties);
        }

        @Override
        public double injectAEPower(ItemStack stack, double amount, Actionable mode) {
            if (stack.isEmpty() || !Double.isFinite(amount) || amount <= 0) return amount;
            double stored = charge(stack);
            double room = toAE(capacity() - stored);
            // The charger batches several ticks of input and expects the unused AE back.
            if (mode == Actionable.MODULATE && room > 0) {
                setCharge(stack, amount >= room ? capacity() : stored + toJoules(amount));
            }
            return Math.max(0, amount - room);
        }

        @Override public double extractAEPower(ItemStack stack, double amount, Actionable mode) { return 0; }
        @Override public double getAEMaxPower(ItemStack stack) { return toAE(capacity()); }
        @Override public double getAECurrentPower(ItemStack stack) { return toAE(charge(stack)); }
        @Override public AccessRestriction getPowerFlow(ItemStack stack) { return AccessRestriction.WRITE; }
        @Override public double getChargeRate(ItemStack stack) { return toAE(chargePower() / 20); }

        @Override
        public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
            super.appendHoverText(stack, context, tooltip, flag);
            var number = new DecimalFormat("#,##0.##", DecimalFormatSymbols.getInstance(Locale.ROOT));
            tooltip.add(Component.translatable("tooltip.blockspaceprogram.jetpack_ae",
                    number.format(getAECurrentPower(stack)), number.format(getAEMaxPower(stack)),
                    PowerUnit.AE.getSymbolName()));
        }
    }

    private static final class GridPort implements GroundPowerPortBlockEntity.ExternalPower, IInWorldGridNodeHost {
        private final GroundPowerPortBlockEntity port;
        private CompoundTag saved = new CompoundTag();
        @Nullable private IManagedGridNode node;

        GridPort(GroundPowerPortBlockEntity port) {
            this.port = port;
        }

        @Override
        public void load(CompoundTag tag) {
            saved = tag.getCompound("ME");
            if (node != null) node.loadFromNBT(saved);
        }

        @Override
        public void save(CompoundTag tag) {
            if (node != null) node.saveToNBT(saved);
            if (!saved.isEmpty()) tag.put("ME", saved.copy());
        }

        @Override
        public void connect() {
            // A newly loaded chunk may not be ticking yet.
            GridHelper.onFirstTick(port, owner -> {
                if (owner.isRemoved() || node != null) return;
                node = GridHelper.createManagedNode(owner, (block, gridNode) -> block.setChanged())
                        .setInWorldNode(true)
                        .setExposedOnSides(EnumSet.allOf(Direction.class))
                        .setVisualRepresentation(BlockSpaceProgram.GROUND_POWER_PORT.get())
                        .setIdlePowerUsage(0);
                node.loadFromNBT(saved);
                node.create(owner.getLevel(), owner.getBlockPos());
            });
        }

        @Override
        public void disconnect() {
            if (node == null) return;
            node.saveToNBT(saved);
            node.destroy();
            node = null;
        }

        @Override
        @Nullable
        public IGridNode getGridNode(Direction side) {
            return node == null ? null : node.getNode();
        }

        @Override
        public double drawJoules(double requested) {
            if (node == null || !node.isActive()) return 0;
            var grid = node.getGrid();
            if (grid == null) return 0;
            double extracted = grid.getEnergyService().extractAEPower(toAE(requested), Actionable.MODULATE,
                    PowerMultiplier.ONE);
            return toJoules(extracted);
        }
    }
}

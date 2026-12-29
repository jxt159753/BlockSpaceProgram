package io.github.jxt159753.blockspaceprogram.orbit;

import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.assembly.SeatPower;
import io.github.jxt159753.blockspaceprogram.assembly.ShipServerConfig;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.List;
import java.util.Locale;
import java.util.WeakHashMap;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ArmorMaterial;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.energy.IEnergyStorage;
import net.neoforged.neoforge.server.ServerLifecycleHooks;

public class JetpackItem extends EvaEquipmentItem {
    private static final WeakHashMap<ItemStack, Intake> INPUTS = new WeakHashMap<>();

    public JetpackItem(Holder<ArmorMaterial> material, Properties properties) {
        super(material, Type.CHESTPLATE, properties);
    }

    public static double capacity() {
        return ShipServerConfig.SPEC.isLoaded() ? ShipServerConfig.JETPACK_CAPACITY.get() : 36000;
    }

    protected static double chargePower() {
        return ShipServerConfig.SPEC.isLoaded() ? ShipServerConfig.JETPACK_CHARGE_POWER.get() : 400;
    }

    public static double charge(ItemStack stack) {
        return stack.getItem() instanceof JetpackItem
                ? clamp(stack.getOrDefault(BlockSpaceProgram.JETPACK_CHARGE, 0.0), capacity()) : 0;
    }

    static double clamp(double charge, double capacity) {
        return Double.isFinite(charge) ? Math.clamp(charge, 0, capacity) : 0;
    }

    protected static void setCharge(ItemStack stack, double joules) {
        double amount = clamp(joules, capacity());
        if (amount == 0) stack.remove(BlockSpaceProgram.JETPACK_CHARGE);
        else stack.set(BlockSpaceProgram.JETPACK_CHARGE, amount);
    }

    @Override
    public void inventoryTick(ItemStack stack, Level level, Entity entity, int slot, boolean selected) {
        if (!level.isClientSide && stack.getOrDefault(BlockSpaceProgram.JETPACK_CHARGE, 0.0) != charge(stack)) {
            setCharge(stack, charge(stack));
        }
    }

    @Override
    public boolean isBarVisible(ItemStack stack) {
        return true;
    }

    @Override
    public int getBarWidth(ItemStack stack) {
        return (int) Math.round(13 * charge(stack) / capacity());
    }

    @Override
    public int getBarColor(ItemStack stack) {
        return charge(stack) < 0.2 * capacity() ? 0xF29437 : 0x59D7FA;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        var number = new DecimalFormat("#,##0.##", DecimalFormatSymbols.getInstance(Locale.ROOT));
        tooltip.add(Component.translatable("tooltip.blockspaceprogram.jetpack_charge", number.format(charge(stack)),
                number.format(capacity())));
        if (stack.is(BlockSpaceProgram.SPACESUIT_CHESTPLATE.get())) {
            var oxygen = SuitOxygen.read(stack);
            tooltip.add(Component.translatable("tooltip.blockspaceprogram.spacesuit_oxygen", oxygen.seconds(), oxygen.capacity()));
        }
        super.appendHoverText(stack, context, tooltip, flag);
    }

    static SeatPower seatDemand(ServerPlayer passenger, double seconds) {
        var pack = passenger.getItemBySlot(EquipmentSlot.CHEST);
        if (!(pack.getItem() instanceof JetpackItem) || seconds <= 0) return SeatPower.NONE;
        double watts = Math.min(ShipServerConfig.JETPACK_CHARGE_POWER.get(), (capacity() - charge(pack)) / seconds);
        return watts > 0 ? new SeatPower(watts, joules -> setCharge(pack, charge(pack) + joules)) : SeatPower.NONE;
    }

    private static int fe(double joules) {
        return (int) Math.floor(joules / ShipServerConfig.joulesPerFe());
    }

    public static IEnergyStorage energy(ItemStack stack) {
        // Capabilities can be queried repeatedly by several sides of a charger in the same tick.
        synchronized (INPUTS) {
            return new Input(stack, INPUTS.computeIfAbsent(stack, ignored -> new Intake()));
        }
    }

    // Count whole FE boundaries crossed this tick. Computing the remainder in joules
    // keeps exact ratios such as 20 J / 7.5 J per FE accurate at the end of a cycle.
    static int chargeLimit(int tick, double watts, double joulesPerFe) {
        double joules = watts / 20;
        int whole = (int) (joules / joulesPerFe);
        double remainder = joules - whole * joulesPerFe;
        if (remainder <= 0 || whole == Integer.MAX_VALUE) return whole;
        long t = Integer.toUnsignedLong(tick);
        return Math.floor((t + 1) * remainder / joulesPerFe) > Math.floor(t * remainder / joulesPerFe)
                ? whole + 1 : whole;
    }

    static final class Intake {
        private int tick = Integer.MIN_VALUE;
        private int used;

        int receive(int now, int max, int room, int limit, boolean simulate) {
            int amount = Math.max(0, Math.min(Math.min(max, room), limit - (tick == now ? used : 0)));
            if (amount > 0 && !simulate) {
                used = (tick == now ? used : 0) + amount;
                tick = now;
            }
            return amount;
        }
    }

    private record Input(ItemStack stack, Intake intake) implements IEnergyStorage {
        @Override
        public int receiveEnergy(int maxReceive, boolean simulate) {
            if (stack.isEmpty()) return 0;
            var server = ServerLifecycleHooks.getCurrentServer();
            int tick = server != null ? server.getTickCount() : 0;
            int limit = chargeLimit(tick, chargePower(), ShipServerConfig.joulesPerFe());
            double stored = charge(stack);
            int accepted = intake.receive(tick, maxReceive, fe(capacity() - stored), limit, simulate);
            if (accepted > 0 && !simulate) setCharge(stack, stored + accepted * ShipServerConfig.joulesPerFe());
            return accepted;
        }

        @Override public int extractEnergy(int maxExtract, boolean simulate) { return 0; }
        @Override public int getEnergyStored() { return fe(charge(stack)); }
        @Override public int getMaxEnergyStored() { return fe(capacity()); }
        @Override public boolean canExtract() { return false; }
        @Override public boolean canReceive() { return true; }
    }
}

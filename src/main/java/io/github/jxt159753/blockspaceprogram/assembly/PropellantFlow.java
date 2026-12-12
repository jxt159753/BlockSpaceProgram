package io.github.jxt159753.blockspaceprogram.assembly;

import java.util.Arrays;

/** Fuel groups and shared electrical supply for successive constant-output burn segments. */
final class PropellantFlow {
    private final double[] fuel;
    private final double[] chemicalFlow;
    private final double[] electricFlow;
    private final double[] power;
    private double electric;
    private double capacity;
    private double flowRate;
    private double generation;
    private double propulsionDemand;
    private double auxiliaryDraw;
    private ElectricalPower.Allocation allocation;

    PropellantFlow(int groups) {
        fuel = new double[groups];
        chemicalFlow = new double[groups];
        electricFlow = new double[groups];
        power = new double[groups];
    }

    void reset(double electric, double capacity) {
        this.electric = electric;
        this.capacity = capacity;
        Arrays.fill(fuel, 0);
        clearEngines();
    }

    void clearEngines() {
        Arrays.fill(chemicalFlow, 0);
        Arrays.fill(electricFlow, 0);
        Arrays.fill(power, 0);
    }

    void addFuel(int group, double amount) {
        fuel[group] += amount;
    }

    void addEngine(int group, double flow, double draw) {
        if (draw > 0) {
            electricFlow[group] += flow;
            power[group] += draw;
        } else {
            chemicalFlow[group] += flow;
        }
    }

    double fuel(int group) {
        return fuel[group];
    }

    double electric() {
        return electric;
    }

    void charge(double joules) {
        electric = Math.min(capacity, electric + joules);
    }

    double flowRate() {
        return flowRate;
    }

    ElectricalPower.Allocation allocation() {
        return allocation;
    }

    private double groupFlow(int group) {
        double scale = allocation == null ? (electric > 0 ? 1 : 0) : allocation.deviceScale();
        return chemicalFlow[group] + scale * electricFlow[group];
    }

    boolean feeding(int group) {
        return fuel[group] > 0 && groupFlow(group) > 0;
    }

    private double propulsionDemand() {
        double demand = 0;
        for (int group = 0; group < fuel.length; group++) {
            if (fuel[group] > 0) {
                demand += power[group];
            }
        }
        return demand;
    }

    ElectricalPower.Allocation allocate(double generation, double control, double additionalDemand) {
        return ElectricalPower.allocate(electric, generation, control, propulsionDemand() + additionalDemand);
    }

    double nextSegment(double limit, double generation, double control, double auxiliaryDemand) {
        var power = allocate(generation, control, auxiliaryDemand);
        return nextSegment(limit, generation, power, auxiliaryDemand * power.deviceScale());
    }

    double nextSegment(double limit, double generation, ElectricalPower.Allocation power, double auxiliaryDraw) {
        this.generation = generation;
        this.auxiliaryDraw = auxiliaryDraw;
        propulsionDemand = propulsionDemand();
        allocation = power;
        flowRate = 0;
        for (int group = 0; group < fuel.length; group++) {
            double flow = groupFlow(group);
            if (fuel[group] > 0 && flow > 0) {
                flowRate += flow;
                limit = Math.min(limit, fuel[group] / flow);
            }
        }
        double deficit = demand() - generation;
        return electric > 0 && deficit > 0 ? Math.min(limit, electric / deficit) : limit;
    }

    double demand() {
        return allocation.controlDraw() + propulsionDemand * allocation.deviceScale() + auxiliaryDraw;
    }

    /** Settle this segment and report when the last group supplying fuel ran dry. */
    boolean consume(double seconds) {
        boolean fuelDepleted = false;
        boolean stillFeeding = false;
        for (int group = 0; group < fuel.length; group++) {
            if (feeding(group)) {
                fuel[group] = remaining(fuel[group], groupFlow(group), seconds);
                fuelDepleted |= fuel[group] == 0;
                stillFeeding |= fuel[group] > 0;
            }
        }
        double net = generation - demand();
        electric = net < 0 ? remaining(electric, -net, seconds) : Math.min(capacity, electric + net * seconds);
        allocation = null;
        return fuelDepleted && !stillFeeding;
    }

    private static double remaining(double amount, double rate, double seconds) {
        return rate > 0 && seconds >= amount / rate ? 0 : Math.max(0, amount - rate * seconds);
    }
}

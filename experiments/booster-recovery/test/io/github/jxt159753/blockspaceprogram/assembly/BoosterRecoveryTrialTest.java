package io.github.jxt159753.blockspaceprogram.assembly;

import io.github.jxt159753.blockspaceprogram.assembly.BoosterRecovery.Observation;
import io.github.jxt159753.blockspaceprogram.assembly.BoosterRecovery.Phase;
import io.github.jxt159753.blockspaceprogram.assembly.BoosterRecovery.Stage;
import java.lang.management.ManagementFactory;
import java.util.Arrays;
import java.util.Locale;
import org.junit.Test;

import static io.github.jxt159753.blockspaceprogram.assembly.BoosterRecovery.RESERVE;
import static io.github.jxt159753.blockspaceprogram.assembly.BoosterRecovery.THRUST;
import static org.junit.Assert.*;

/** Deterministic two-dimensional trajectory trials. This is not a Sable landing test. */
public class BoosterRecoveryTrialTest {
    private static final double TICK = 0.05;
    private static final double STEP = TICK / 2;
    private static final double SEA_LEVEL = 63;
    private static final LandingPrediction.Environment MOTHER = new LandingPrediction.Environment(SEA_LEVEL, SEA_LEVEL,
            SEA_LEVEL + 6000, y -> gravity(y - SEA_LEVEL), y -> density(y - SEA_LEVEL), (x, z) -> SEA_LEVEL);

    private enum Destination { HOME, DOWNRANGE, FORK }

    private static double gravity(double h) {
        double ratio = 60000 / (60000 + h);
        return 9.8 * ratio * ratio;
    }

    private static double density(double h) {
        h = Math.max(0, h);
        return h >= 4000 ? 0 : 1.225 * Math.exp(-h / 1000) * Math.expm1((h - 4000) / 1000) / Math.expm1(-4);
    }

    private record Result(double error, double horizontal, double vertical, double tilt, double used, double legs,
                          double[] phases, double[] fuel, double peakPressure) {
        boolean success(boolean fork) {
            return error <= (fork ? 0.5 : 50) && horizontal <= 2 && vertical <= 2 && tilt <= 5
                    && (fork || legs >= 1.5) && used < RESERVE;
        }
    }

    private static Result fly(int sequence, Destination destination) {
        var stage = new Stage(destination == Destination.FORK);
        double x = 400 + 10 * sequence, h = 2000, vx = 100 + 4 * sequence, vy = Math.sqrt(250 * 250 - vx * vx);
        double tilt = Math.atan2(vx, vy), omega = 0, fuel = RESERVE, legs = 0;
        var phases = new double[Phase.values().length];
        var consumed = new double[phases.length];
        var initial = LandingPrediction.predict(MOTHER, x, h + SEA_LEVEL, 0, vx, vy, 0, stage.area(vx, vy, tilt) / stage.mass(fuel));
        assertNotNull(initial);
        double target = destination == Destination.DOWNRANGE ? Math.rint(initial.x() / 50) * 50 : 0;
        var pilot = new BoosterRecovery(target, RESERVE);
        var impact = initial;
        var aligned = initial;
        int tick = 0;
        double peak = 0;
        while (h > stage.contactHeight() && tick < 3600 && fuel > 0) {
            if (tick % 10 == 0) {
                impact = LandingPrediction.predict(MOTHER, x, h + SEA_LEVEL, 0, vx, vy, 0, stage.area(vx, vy, tilt) / stage.mass(fuel));
                assertNotNull(impact);
                aligned = vy < 0 ? LandingPrediction.predict(MOTHER, x, h + SEA_LEVEL, 0, vx, vy, 0,
                        stage.coastArea() / stage.mass(fuel)) : impact;
                assertNotNull(aligned);
            }
            double pressure = density(h) * (vx * vx + vy * vy) * 0.5;
            peak = Math.max(peak, pressure);
            var action = pilot.command(new Observation(tick * TICK, x, h - stage.contactHeight(), vx, vy, tilt,
                    gravity(h), pressure,
                    THRUST / stage.mass(fuel), fuel, impact.x(), impact.seconds(), aligned.x(), false, false));
            int phase = action.phase().ordinal();
            phases[phase] += TICK;
            if (!stage.fork() && action.legs()) legs += TICK;
            for (int sub = 0; sub < 2 && h > stage.contactHeight(); ++sub) {
                double rate = Math.clamp((action.tilt() - tilt) * 4, -Math.PI / 6, Math.PI / 6);
                omega += Math.clamp(rate - omega, -1.5 * STEP, 1.5 * STEP);
                tilt += STEP * omega;
                double rho = density(h), mass = stage.mass(fuel);
                double thrust = THRUST * action.throttle();
                double isp = 260 - 25 * rho / 1.225;
                double burn = thrust * STEP / (9.80665 * isp);
                consumed[phase] += burn;
                fuel -= burn;
                double drag = rho * stage.area(vx, vy, tilt) * Math.hypot(vx, vy) * 0.5;
                vx += STEP * (thrust * Math.sin(tilt) - drag * vx) / mass;
                vy += STEP * ((thrust * Math.cos(tilt) - drag * vy) / mass - gravity(h));
                x += STEP * vx;
                h += STEP * vy;
            }
            ++tick;
        }
        assertTrue(h <= stage.contactHeight());
        if (stage.fork()) x += Math.sin(tilt);
        return new Result(Math.abs(target - x), Math.abs(vx), Math.abs(vy), Math.abs(Math.toDegrees(tilt)),
                RESERVE - fuel, legs, phases, consumed, peak);
    }

    @Test
    public void tenSeparationsForEachDestination() {
        for (var destination : Destination.values()) {
            int successes = 0;
            for (int i = 0; i < 10; ++i) {
                var r = fly(i, destination);
                if (r.success(destination == Destination.FORK)) successes++;
                System.out.printf(Locale.ROOT,
                        "TRIAL %s %d %.3f %.3f %.3f %.3f %.3f %.3f %.3f %s %s%n", destination, i, r.error,
                        r.horizontal, r.vertical, r.tilt, r.used, r.legs, r.peakPressure / 1000,
                        Arrays.toString(Arrays.stream(r.phases).map(t -> Math.round(t * 100) / 100.0).toArray()),
                        Arrays.toString(Arrays.stream(r.fuel).map(m -> Math.round(m * 100) / 100.0).toArray()));
            }
            System.out.printf("SUCCESSES %s %d/10%n", destination, successes);
            if (destination != Destination.FORK) assertEquals(10, successes);
        }
    }

    private static Observation descent(double time, double height, double pressure, double fuel, boolean landed) {
        return new Observation(time, 0, height, 0, -30, 0, 9.8, pressure, 36, fuel, 0, 12, 0, landed, false);
    }

    @Test
    public void entryBurnHasHysteresisAndLandingTakesPriority() {
        var controller = new BoosterRecovery(0, RESERVE);
        assertEquals(Phase.SEPARATE, controller.command(descent(1.95, 1300, 21000, RESERVE, false)).phase());
        assertEquals(Phase.ENTRY, controller.command(descent(2, 1200, 21000, RESERVE, false)).phase());
        assertEquals(1, controller.command(descent(3, 1100, 11000, 1000, false)).throttle(), 0);
        assertEquals(Phase.COAST, controller.command(descent(4, 1000, 10000, 900, false)).phase());
        assertEquals(Phase.COAST, controller.command(descent(5, 800, 21000, 900, false)).phase());
        assertTrue(controller.command(descent(12, 100, 7000, 900, false)).legs());
        assertEquals(Phase.LAND, controller.command(descent(13, 18, 7000, 900, false)).phase());
        assertEquals(Phase.LANDED, controller.command(descent(15, 0, 0, 850, true)).phase());
        assertEquals(0, controller.command(descent(16, 0, 0, 850, false)).throttle(), 0);
    }

    @Test
    public void fuelExhaustionDoesNotResumeAfterRefueling() {
        var controller = new BoosterRecovery(0, RESERVE);
        assertEquals(Phase.ABORTED, controller.command(descent(3, 1200, 21000, 0, false)).phase());
        assertEquals(Phase.ABORTED, controller.command(descent(4, 1100, 21000, 1000, false)).phase());
    }

    @Test
    public void lossOfAuthorityIsTerminal() {
        var controller = new BoosterRecovery(50, RESERVE);
        var occupied = new Observation(10, 15, 500, 25, -20, 0, 9.8, 7000, 27, 700, 155, 10, 155, false, true);
        assertEquals(Phase.ABORTED, controller.command(occupied).phase());
        var vacant = new Observation(11, 15, 470, 25, -25, 0, 9.8, 8000, 27, 700, 155, 10, 155, false, false);
        assertEquals(0, controller.command(vacant).throttle(), 0);
        assertEquals(Phase.ABORTED, controller.command(vacant).phase());
    }

    @Test
    public void fourControllersWithStaggeredCoastPredictions() {
        var bean = ManagementFactory.getThreadMXBean();
        if (!bean.isCurrentThreadCpuTimeSupported() || !bean.isThreadCpuTimeEnabled()) return;
        var pilots = new BoosterRecovery[4];
        var reports = new LandingPrediction.Impact[4];
        var coast = new LandingPrediction.Impact[4];
        var stage = new Stage(false);
        for (int i = 0; i < 4; ++i) {
            pilots[i] = new BoosterRecovery(0, RESERVE);
            reports[i] = coast[i] = LandingPrediction.predict(MOTHER, i, 4063, 0, 90, -15, 0, 9 / stage.mass(950));
        }
        var nanos = new long[5000];
        double checksum = 0;
        for (int tick = -1000; tick < nanos.length; ++tick) {
            long start = bean.getCurrentThreadCpuTime();
            for (int i = 0; i < 4; ++i) {
                double x = 1000 + i + tick * 0.01;
                if ((tick + 2 * i) % 10 == 0) {
                    reports[i] = LandingPrediction.predict(MOTHER, x, 4063, 0, 90, -15, 0, 9 / stage.mass(950));
                    coast[i] = LandingPrediction.predict(MOTHER, x, 4063, 0, 90, -15, 0, stage.coastArea() / stage.mass(950));
                }
                var action = pilots[i].command(new Observation(30, x, 3995, 90, -15, -1.4, gravity(4000), 0,
                        THRUST / stage.mass(950), 950, reports[i].x(), reports[i].seconds(), coast[i].x(), false, false));
                checksum += action.throttle() + coast[i].x();
            }
            long elapsed = bean.getCurrentThreadCpuTime() - start;
            if (tick >= 0) nanos[tick] = elapsed;
        }
        assertTrue(checksum > 0);
        Arrays.sort(nanos);
        System.out.printf(Locale.ROOT, "RECOVERY CPU ns/tick mean=%.1f median=%d p95=%d max=%d%n",
                Arrays.stream(nanos).average().orElseThrow(), nanos[2500], nanos[4750], nanos[4999]);
    }
}

package io.github.jxt159753.blockspaceprogram.assembly;

import java.util.List;
import org.joml.Vector3d;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class LandingSuspensionTest {
    private static final double TRAVEL = 1.5;
    private static final double LIMIT = 8;
    private static final double SEA_LEVEL_GRAVITY = 9.8;

    @Test
    public void onlySupportingImpulsesCountAndLiftoffClearsGroundedBeforeTheSpringUnloads() {
        var leg = new LandingSuspension.LegContact();
        leg.beginStep();
        leg.record(false, 100, false);
        leg.record(true, 0, false);
        assertFalse(leg.grounded());
        assertFalse(leg.consumeSupport());

        leg.record(true, 100, false);
        assertTrue(leg.grounded());
        assertTrue(leg.consumeSupport());
        leg.beginStep();
        leg.record(true, 20, true);
        assertFalse(leg.grounded());
        assertTrue(leg.consumeSupport());
        leg.beginStep();
        assertFalse(leg.grounded());
        assertFalse(leg.consumeSupport());
    }

    @Test
    public void supportedSpeedRejectsSlipReboundAndLostContactButAllowsRestingSprings() {
        var speed = new LandingSuspension.SupportedSpeed();
        var position = new Vector3d(8, 105, 8);
        var velocity = new Vector3d(0, -0.129879, 0);
        double threshold = 0.05 * 0.05;
        assertTrue(speed.sample(false, position, velocity, 0.01) > threshold);
        assertTrue(speed.sample(true, position, velocity, 0.01) > threshold);
        assertEquals(0, speed.sample(true, position, velocity, 0.01), 0);
        assertTrue(speed.current(true, 0, 0.2, 0) > threshold);
        assertTrue(speed.sample(true, position, velocity.add(0.051, 0, 0), 0.01) > threshold);
        assertTrue(speed.sample(true, position.add(0, 0.001, 0), velocity.mul(0), 0.01) > threshold);
        assertTrue(speed.current(false, 0, -0.1, 0) > threshold);
    }

    @Test
    public void supportsItsShareOfTheWeightAtRest() {
        double mass = 450;
        double seconds = 0.01;
        double compression = LandingSuspension.restCompression(TRAVEL);
        assertTrue(compression >= 0.3 * TRAVEL && compression <= 0.6 * TRAVEL);
        assertEquals(mass * SEA_LEVEL_GRAVITY * seconds, LandingSuspension.normalImpulse(
                compression, compression, TRAVEL, LIMIT, mass, mass, SEA_LEVEL_GRAVITY, 0, seconds), 1.0e-8);
    }

    @Test
    public void arrestsAnEightMeterPerSecondTouchdownWithinTheStroke() {
        assertCushionedTouchdown(TRAVEL, LIMIT, 450);
    }

    @Test
    public void heavyLegsCushionATwelveMeterPerSecondTouchdownInBothOrientations() {
        var side = LandingLegDeployment.at(1, new Vector3d(0, -1, 0), new Vector3d(1, 0, 0), 5, 30, 3);
        assertCushionedTouchdown(side.verticalStroke(), 12, 2500);
        assertCushionedTouchdown(3, 12, 2500);
    }

    private static void assertCushionedTouchdown(double travel, double limit, double mass) {
        double compression = 0;
        double speed = limit;
        double deepest = 0;
        double highestRebound = 0;
        double dt = 0.05 / 2;
        double rest = LandingSuspension.restCompression(travel);
        for (int step = 0; step < 180; step++) {
            speed += SEA_LEVEL_GRAVITY * dt - LandingSuspension.normalImpulse(
                    compression, rest, travel, limit, mass, mass, SEA_LEVEL_GRAVITY, speed, dt) / mass;
            compression += speed * dt;
            deepest = Math.max(deepest, compression);
            if (speed < 0) {
                highestRebound = Math.max(highestRebound, deepest - compression);
            }
        }
        assertTrue(deepest < travel);
        assertTrue(highestRebound <= 0.3);
        assertEquals(rest, compression, 1.0e-3);
    }

    @Test
    public void levelMountsCanStandAcrossAOneBlockStep() {
        var upper = new LandingSuspension.Support(1, TRAVEL);
        var lower = new LandingSuspension.Support(0, TRAVEL);
        double height = LandingSuspension.levelHeight(List.of(lower, lower, upper, upper));
        double upperLength = TRAVEL - upper.compressionAt(height);
        double lowerLength = TRAVEL - lower.compressionAt(height);
        assertTrue(upperLength > 0);
        assertTrue(lowerLength < TRAVEL);
        assertEquals(upper.height() + upperLength, lower.height() + lowerLength, 1.0e-8);
        assertTrue(Double.isNaN(LandingSuspension.levelHeight(
                List.of(lower, new LandingSuspension.Support(2, TRAVEL)))));
    }

    @Test
    public void splayedStrutSupportsItsShareOfTheWeightAtRest() {
        var leg = LandingLegDeployment.at(1, new Vector3d(0, -1, 0), new Vector3d(1, 0, 0), 3, 25, TRAVEL);
        double mass = 450;
        double seconds = 0.025;
        double stroke = leg.verticalStroke();
        double compression = LandingSuspension.restCompression(stroke);
        assertEquals(0.675, compression / leg.vertical(), 1.0e-8);
        assertEquals(mass * SEA_LEVEL_GRAVITY * seconds, LandingSuspension.normalImpulse(
                compression, compression, stroke, LIMIT, mass, mass, SEA_LEVEL_GRAVITY, 0, seconds), 1.0e-8);
    }

    @Test
    public void splayedAndBottomMountsCanLevelAcrossAOneBlockStep() {
        var leg = LandingLegDeployment.at(1, new Vector3d(0, -1, 0), new Vector3d(1, 0, 0), 3, 25, TRAVEL);
        var lower = new LandingSuspension.Support(0, leg.verticalStroke());
        var upper = new LandingSuspension.Support(1, TRAVEL);
        double height = LandingSuspension.levelHeight(List.of(lower, lower, upper, upper));
        assertTrue(lower.compressionAt(height) > 0);
        assertTrue(upper.compressionAt(height) < TRAVEL);
        assertEquals(height, lower.height() + leg.verticalStroke() - lower.compressionAt(height), 1.0e-8);
        assertEquals(height, upper.height() + TRAVEL - upper.compressionAt(height), 1.0e-8);
    }

    @Test
    public void measuresOnlyInwardSpeedAlongTheContactNormal() {
        var normal = new Vector3d(0, 1, 0);
        assertEquals(0, LandingSuspension.touchdownExcess(new Vector3d(15, -7, 0), normal, LIMIT), 0);
        assertEquals(0, LandingSuspension.touchdownExcess(new Vector3d(0, -8, 0), normal, LIMIT), 0);
        assertEquals(2, LandingSuspension.touchdownExcess(new Vector3d(4, -10, 0), normal, LIMIT), 0);
        assertEquals(0, LandingSuspension.touchdownExcess(new Vector3d(0, 10, 0), normal, LIMIT), 0);
    }
}

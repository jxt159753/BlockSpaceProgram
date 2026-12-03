package io.github.jxt159753.blockspaceprogram.assembly;

import java.util.List;
import org.joml.Vector3d;
import org.junit.Test;

import static org.junit.Assert.*;

public class FlightAttitudeDirectionsTest {
    @Test
    public void matchesTheOrbitalAxesForACircularOrbit() {
        var directions = FlightAttitudeDirections.from(new Vector3d(72_000, 0, 0), new Vector3d(0, 0, 750));

        assertNotNull(directions);
        assertEquals(0, directions.normal().distance(0, -1, 0), 1e-9);
        assertEquals(0, directions.antiNormal().distance(0, 1, 0), 1e-9);
        assertEquals(0, directions.radialOut().distance(1, 0, 0), 1e-9);
        assertEquals(0, directions.radialIn().distance(-1, 0, 0), 1e-9);
    }

    @Test
    public void radialOutFollowsTheProjectionOfPositionPerpendicularToVelocity() {
        var position = new Vector3d(72_000, 5_000, 1_300);
        var velocity = new Vector3d(80, 40, 750);
        var directions = FlightAttitudeDirections.from(position, velocity);
        assertNotNull(directions);
        var prograde = velocity.normalize(new Vector3d());
        var projection = new Vector3d(position).fma(-position.dot(prograde), prograde).normalize();

        for (var direction : List.of(directions.normal(), directions.antiNormal(), directions.radialOut(), directions.radialIn())) {
            assertEquals(1, direction.length(), 1e-9);
            assertEquals(0, prograde.dot(direction), 1e-9);
        }
        assertEquals(0, directions.radialOut().distance(projection), 1e-9);
        assertEquals(0, directions.normal().dot(directions.radialOut()), 1e-9);
        assertEquals(-1, directions.normal().dot(directions.antiNormal()), 1e-9);
        assertEquals(-1, directions.radialOut().dot(directions.radialIn()), 1e-9);
    }

    @Test
    public void requiresAtLeastPointOneMetersPerSecondPerpendicularToPosition() {
        var up = FlightAttitudeDirections.SURFACE_UP;
        assertNull(FlightAttitudeDirections.from(up, new Vector3d(0, 150, 0)));
        assertNull(FlightAttitudeDirections.from(up, new Vector3d(0.05, 0, 0)));
        assertNull(FlightAttitudeDirections.from(up, new Vector3d(0.05, 150, 0)));
        assertNull(FlightAttitudeDirections.from(new Vector3d(), new Vector3d(5, 0, 0)));
        assertNotNull(FlightAttitudeDirections.from(up, new Vector3d(0.1, 150, 0)));
    }

    @Test
    public void eastboundSurfaceFlightHasNorthNormalAndUpRadial() {
        var directions = FlightAttitudeDirections.from(FlightAttitudeDirections.SURFACE_UP, new Vector3d(8, 0, 0));
        assertNotNull(directions);
        assertEquals(0, directions.normal().distance(0, 0, -1), 1e-9);
        assertEquals(0, directions.radialOut().distance(0, 1, 0), 1e-9);
    }
}

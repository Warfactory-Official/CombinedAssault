package com.wf.combinedassault.vehicle.collision;

import com.wf.combinedassault.dynamics.PhysicsRig;
import com.wf.combinedassault.dynamics.PhysicsTrace;
import com.wf.combinedassault.dynamics.structure.VehicleCubeOBB;
import com.wf.wflib.geom.api.OBB;
import com.wf.wflib.physics.api.BoxBuffer;
import com.wf.wflib.physics.api.CarrierLink;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class VehicleBodyTest {

    private static final class Fixture implements VehicleBody.Owner {
        final VehicleCubeOBB cube = new VehicleCubeOBB(
                new OBB(new Vector3f(0, 1, 0), new Vector3f(1, 0.5f, 2), new Quaternionf()));
        final CarrierLink carrier = new CarrierLink();
        float step = 1;
        float spin;

        @Override
        public VehicleCubeOBB hullCube() {
            return cube;
        }

        @Override
        public float stepHeight() {
            return step;
        }

        @Override
        public CarrierLink carrier() {
            return carrier;
        }

        @Override
        public PhysicsTrace trace() {
            return null;
        }

        @Override
        public float spin() {
            return spin;
        }

        @Override
        public void recordSweep(PhysicsTrace trace, PhysicsRig rig, int substep, int substeps, Vec3 requested) {
        }
    }

    private static PhysicsRig rigIn(Fixture f, VehicleBody body, Vec3 movement) {
        PhysicsRig rig = new PhysicsRig();
        rig.hull.setCenter(f.cube.obb().center());
        rig.hull.extents().set(f.cube.obb().extents());
        rig.sections = key -> null;
        rig.travelMovement = movement;
        rig.swept = true;
        rig.substeps = body.substeps(movement);
        body.plan(rig.sections, rig.hull.rotation());
        return rig;
    }

    @Test
    void substepsFollowTipDisplacement() {
        Fixture f = new Fixture();
        VehicleBody body = new VehicleBody(f);
        assertEquals(1, body.substeps(Vec3.ZERO));
        assertEquals(4, body.substeps(new Vec3(2, 0, 0)));
        assertEquals(VehicleBody.MAX_SUBSTEPS, body.substeps(new Vec3(1000, 0, 0)));
        f.spin = 1;
        assertTrue(body.substeps(Vec3.ZERO) > 1);
    }

    @Test
    void travelClampsToBudgetKeepingDirection() {
        Vec3 fast = new Vec3(30, -40, 0);
        assertTrue(VehicleBody.overBudget(fast.length()));
        Vec3 clamped = VehicleBody.clampTravel(fast);
        assertEquals(VehicleBody.MAX_TRAVEL, clamped.length(), 1e-9);
        assertEquals(fast.normalize().x, clamped.normalize().x, 1e-9);
        assertSame(Vec3.ZERO, VehicleBody.clampTravel(Vec3.ZERO));
    }

    @Test
    void openWorldPassesFullMovementInSlices() {
        Fixture f = new Fixture();
        VehicleBody body = new VehicleBody(f);
        Vec3 movement = new Vec3(3, -1, 2);
        PhysicsRig rig = rigIn(f, body, movement);
        body.solve(rig);
        assertEquals(rig.substeps * 3, rig.substepMoves.size());
        double x = 0, y = 0, z = 0;
        for (int i = 0; i < rig.substeps; i++) {
            x += rig.substepMoves.getDouble(i * 3);
            y += rig.substepMoves.getDouble(i * 3 + 1);
            z += rig.substepMoves.getDouble(i * 3 + 2);
        }
        assertEquals(movement.x, x, 1e-6);
        assertEquals(movement.y, y, 1e-6);
        assertEquals(movement.z, z, 1e-6);
        assertEquals(movement.x, rig.hull.centerX(), 1e-6);
    }

    @Test
    void skirtIsAboveUndersideAndFadesWhenRolled() {
        Fixture f = new Fixture();
        VehicleBody body = new VehicleBody(f);
        double upright = body.skirt(new Quaternionf());
        assertTrue(upright > -f.cube.obb().extents().y);
        double rolled = body.skirt(new Quaternionf().rotateZ((float) Math.toRadians(60)));
        assertEquals(-f.cube.obb().extents().y, rolled, 1e-9);
    }

    @Test
    void unsprungVehicleKeepsNoStepMargin() {
        Fixture f = new Fixture();
        VehicleBody body = new VehicleBody(f);
        f.step = 0;
        double flat = body.skirt(new Quaternionf());
        f.step = 1;
        assertTrue(body.skirt(new Quaternionf()) > flat);
    }

    private static PhysicsRig rigAmong(Fixture f, VehicleBody body, BoxBuffer world, Vec3 movement) {
        PhysicsRig rig = new PhysicsRig();
        rig.hull.setCenter(f.cube.obb().center());
        rig.hull.extents().set(f.cube.obb().extents());
        rig.refreshAxes();
        rig.setOnGround(true);
        rig.travelMovement = movement;
        rig.swept = true;
        rig.substeps = body.substeps(movement);
        body.plan(world, rig.hull.rotation());
        return rig;
    }

    @Test
    void tallWallStopsTheHullAtItsFace() {
        Fixture f = new Fixture();
        f.step = 0;
        VehicleBody body = new VehicleBody(f);
        BoxBuffer world = new BoxBuffer();
        world.add(5, 0, -5, 6, 4, 5);
        PhysicsRig rig = rigAmong(f, body, world, new Vec3(8, 0, 0));
        body.solve(rig);
        assertTrue(rig.hull.centerX() > 3.5 && rig.hull.centerX() < 4.01, "stopped at " + rig.hull.centerX());
        assertEquals(1, rig.hull.centerY(), 1e-6);
    }

    @Test
    void geometryBelowTheSkirtDoesNotBlock() {
        Fixture f = new Fixture();
        f.step = 0;
        VehicleBody body = new VehicleBody(f);
        BoxBuffer world = new BoxBuffer();
        world.add(5, 0, -5, 6, 0.4, 5);
        PhysicsRig rig = rigAmong(f, body, world, new Vec3(8, 0, 0));
        body.solve(rig);
        assertEquals(8, rig.hull.centerX(), 1e-6);
    }

    @Test
    void sprungHullStepsUpALedgeAnUnsprungOneStopsAt() {
        BoxBuffer world = new BoxBuffer();
        world.add(5, 0, -5, 9, 1.45, 5);
        Fixture unsprung = new Fixture();
        unsprung.step = 0;
        VehicleBody still = new VehicleBody(unsprung);
        PhysicsRig blocked = rigAmong(unsprung, still, world, new Vec3(8, 0, 0));
        still.solve(blocked);
        assertTrue(blocked.hull.centerX() < 4.01, "unsprung at " + blocked.hull.centerX());

        Fixture sprung = new Fixture();
        VehicleBody climbing = new VehicleBody(sprung);
        PhysicsRig over = rigAmong(sprung, climbing, world, new Vec3(8, 0, 0));
        climbing.solve(over);
        assertTrue(over.hull.centerX() > blocked.hull.centerX() + 1, "sprung at " + over.hull.centerX());
        assertTrue(over.hull.centerY() > 1, "lifted to " + over.hull.centerY());
    }
}

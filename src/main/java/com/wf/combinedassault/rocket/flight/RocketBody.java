package com.wf.combinedassault.rocket.flight;

import org.joml.Matrix3d;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.joml.Vector3dc;

/** Free flight of a {@link Stack}. World frame, y up, SI units. */
public final class RocketBody {

    /** Seconds the gimbal takes to reach the asked turn rate, short of its stops. */
    private static final double RESPONSE = 0.5;
    /** Side-on drag coefficient of a cylinder. */
    private static final double SIDE_DRAG = 1.1;

    public final Stack stack;
    /** Origin of part 0. */
    public final Vector3d position = new Vector3d();
    /** Of the centre of mass. */
    public final Vector3d velocity = new Vector3d();
    public final Quaterniond rotation = new Quaterniond();
    /** rad/s. */
    public final Vector3d spin = new Vector3d();
    private double sideLoad;

    public RocketBody(Stack stack) {
        this.stack = stack;
    }

    /** World position of the centre of mass. */
    public Vector3d centre(Vector3d out) {
        return rotation.transform(stack.centre(), out).add(position);
    }

    /** N the air pushed across the axis in the last step. */
    public double sideLoad() {
        return sideLoad;
    }

    /**
     * @param throttle 0..1
     * @param turn     asked turn rate in the rocket's own frame, rad/s; y = roll
     * @param air      kg/m^3
     * @param gravity  m/s^2 down
     */
    public void step(double throttle, Vector3dc turn, double air, double gravity, double dt) {
        accelerate(throttle, turn, air, dt);
        velocity.y -= gravity * dt;
        Vector3d com = centre(new Vector3d()).fma(dt, velocity);
        double angle = spin.length() * dt;
        if (angle > 0) {
            rotation.premul(new Quaterniond().rotationAxis(angle, spin.x, spin.y, spin.z)).normalize();
        }
        position.set(com).sub(rotation.transform(stack.centre(), new Vector3d()));
        burn(throttle, dt);
    }

    /** Engines and air only: {@link #velocity} and {@link #spin} change, the pose does not. */
    public void accelerate(double throttle, Vector3dc turn, double air, double dt) {
        Matrix3d inertia = stack.inertia(new Matrix3d());
        Vector3d own = rotation.transformInverse(spin, new Vector3d());
        Vector3d force = new Vector3d();
        Vector3d torque = new Vector3d();
        push(throttle, turn, inertia, own, force, torque);
        drag(air, force, torque);

        Vector3d momentum = inertia.transform(own, new Vector3d());
        torque.sub(own.cross(momentum, new Vector3d()));
        own.fma(dt, inertia.invert(new Matrix3d()).transform(torque));
        rotation.transform(own, spin);

        velocity.fma(dt / stack.mass(), rotation.transform(force));
    }

    /** Sheds speed toward rest. @param rate m/s^2 */
    public void brake(double rate, double dt) {
        double speed = velocity.length();
        velocity.mul(speed > rate * dt ? 1 - rate * dt / speed : 0);
    }

    /** The centre of mass moves as fuel leaves: {@link #velocity} follows it. */
    public void burn(double throttle, double dt) {
        Vector3d shift = new Vector3d(stack.centre());
        stack.burn(throttle, dt);
        rotation.transform(stack.centre().sub(shift, shift));
        velocity.add(spin.cross(shift, new Vector3d()));
    }

    /** Engines, each at its own foot; the gimbal answers the asked turn and any lopsided thrust. */
    private void push(double throttle, Vector3dc turn, Matrix3d inertia, Vector3d own, Vector3d force, Vector3d torque) {
        Vector3dc c = stack.centre();
        double lift = 0;
        double swing = 0;
        double arm = 0;
        double twist = 0;
        for (Stack.Part p : stack.parts()) {
            double n = p.thrust() * throttle;
            if (n <= 0) {
                continue;
            }
            lift += n;
            double side = n * Math.sin(p.stage.gimbal());
            swing += side;
            arm += side * (c.y() - p.place.y);
            twist += side * Math.max(p.stage.radius() / 2, Math.hypot(p.place.x - c.x(), p.place.z - c.z()));
            torque.add(-(p.place.z - c.z()) * n, 0, (p.place.x - c.x()) * n);
        }
        force.y += lift;
        if (swing <= 0) {
            return;
        }
        Vector3d want = inertia.transform(turn.sub(own, new Vector3d()).div(RESPONSE)).sub(torque);
        torque.y += Math.clamp(want.y, -twist, twist);
        double reach = Math.hypot(want.x, want.z);
        double most = Math.abs(arm);
        if (reach < 1e-9 || most < 1e-9) {
            return;
        }
        double share = Math.min(1, most / reach);
        torque.x += want.x * share;
        torque.z += want.z * share;
        // Torque (x, z) at the foot, arm below the centre: force = (z, -x) / arm.
        double length = arm / swing;
        force.x += want.z * share / length;
        force.z -= want.x * share / length;
    }

    private void drag(double air, Vector3d force, Vector3d torque) {
        sideLoad = 0;
        double speed = velocity.length();
        if (air <= 0 || speed < 1e-6) {
            return;
        }
        Vector3d wind = rotation.transformInverse(velocity, new Vector3d()).negate();
        double along = 0;
        double side = 0;
        double moment = 0;
        for (Stack.Part p : stack.parts()) {
            along += p.stage.dragArea();
            double area = 2 * p.stage.radius() * p.stage.length() * SIDE_DRAG;
            side += area;
            moment += area * (p.place.y + p.stage.length() / 2);
        }
        double half = air * speed / 2;
        Vector3d push = new Vector3d(wind.x * side, wind.y * along, wind.z * side).mul(half);
        sideLoad = Math.hypot(push.x, push.z);
        force.add(push);
        double up = moment / side - stack.centre().y();
        torque.add(up * push.z, 0, -up * push.x);
    }

    /**
     * Lets part {@code index} and what it holds go.
     *
     * @param push N s between the two through the centre of the one let go, along {@code way} (this rocket's frame)
     */
    public RocketBody split(int index, double push, Vector3dc way) {
        Vector3d was = centre(new Vector3d());
        Vector3d place = new Vector3d();
        Quaterniond turn = new Quaterniond();
        RocketBody off = new RocketBody(stack.split(index, place, turn));
        off.rotation.set(rotation).mul(turn);
        off.position.set(rotation.transform(place)).add(position);
        off.velocity.set(velocity);
        off.spin.set(spin);
        Vector3d impulse = rotation.transform(way, new Vector3d()).normalize(push);
        Vector3d at = off.centre(new Vector3d());
        off.part(was, at, impulse);
        part(was, at, impulse.negate());
        return off;
    }

    private void part(Vector3dc was, Vector3dc at, Vector3dc impulse) {
        Vector3d c = centre(new Vector3d());
        velocity.add(spin.cross(c.sub(was, new Vector3d()), new Vector3d())).fma(1 / stack.mass(), impulse);
        Vector3d kick = at.sub(c, new Vector3d()).cross(impulse);
        spin.add(rotation.transform(stack.inertia(new Matrix3d()).invert().transform(rotation.transformInverse(kick))));
    }
}

package com.wf.combinedassault.rocket.flight;

import org.joml.Matrix3d;
import org.joml.Quaterniond;
import org.joml.Quaterniondc;
import org.joml.Vector3d;
import org.joml.Vector3dc;

import java.util.ArrayList;
import java.util.List;

/** Joined stages as one rigid body, in the frame of part 0. */
public final class Stack {

    public static final class Part {
        public final Stage stage;
        /** Part that holds this one; -1 = part 0. */
        int holder;
        final Vector3d place;
        final Quaterniond turn;
        private double fuel;
        /** Share of full thrust the engine can still give. */
        public double health = 1;
        public boolean lit;

        private Part(Stage stage, int holder, Vector3dc place, Quaterniondc turn) {
            this.stage = stage;
            this.holder = holder;
            this.place = new Vector3d(place);
            this.turn = new Quaterniond(turn);
            fuel = stage.fuelMass();
        }

        public double fuel() {
            return fuel;
        }

        public void fuel(double kg) {
            fuel = Math.clamp(kg, 0, stage.fuelMass());
        }

        public double mass() {
            return stage.dryMass() + fuel;
        }

        public int holder() {
            return holder;
        }

        public Vector3dc place() {
            return place;
        }

        public Quaterniondc turn() {
            return turn;
        }

        public double thrust() {
            return lit && fuel > 0 ? stage.thrust() * health : 0;
        }
    }

    private final List<Part> parts = new ArrayList<>();
    private double mass;
    private final Vector3d centre = new Vector3d();
    private final Matrix3d inertia = new Matrix3d();

    public Stack(Stage root) {
        parts.add(new Part(root, -1, new Vector3d(), new Quaterniond()));
        weigh();
    }

    private Stack() {
    }

    /** {@code place}, {@code turn}: in the holder's frame. Returns the new part's index. */
    public int join(Stage stage, int holder, Vector3dc place, Quaterniondc turn) {
        Part on = parts.get(holder);
        parts.add(new Part(stage, holder, on.turn.transform(place, new Vector3d()).add(on.place),
                on.turn.mul(turn, new Quaterniond())));
        weigh();
        return parts.size() - 1;
    }

    public List<Part> parts() {
        return List.copyOf(parts);
    }

    public Part part(int index) {
        return parts.get(index);
    }

    public int size() {
        return parts.size();
    }

    public double mass() {
        return mass;
    }

    public Vector3dc centre() {
        return centre;
    }

    /** About {@link #centre}. */
    public Matrix3d inertia(Matrix3d out) {
        return out.set(inertia);
    }

    public double thrust() {
        double sum = 0;
        for (Part p : parts) {
            sum += p.thrust();
        }
        return sum;
    }

    /** Fuel of the lit engines over {@code dt} seconds. */
    public void burn(double throttle, double dt) {
        boolean burnt = false;
        for (Part p : parts) {
            if (p.thrust() > 0 && throttle > 0) {
                p.fuel = Math.max(0, p.fuel - p.stage.burnRate() * p.health * throttle * dt);
                burnt = true;
            }
        }
        if (burnt) {
            weigh();
        }
    }

    /**
     * Takes part {@code index} and all it holds off this stack. The returned stack is in its own part 0's frame;
     * {@code place} and {@code turn} receive that frame in this stack's.
     */
    public Stack split(int index, Vector3d place, Quaterniond turn) {
        if (index <= 0) {
            throw new IllegalArgumentException("part 0 holds the rest");
        }
        int[] moved = new int[parts.size()];
        int[] stays = new int[parts.size()];
        Stack off = new Stack();
        List<Part> left = new ArrayList<>();
        Part first = parts.get(index);
        place.set(first.place);
        turn.set(first.turn);
        Quaterniond back = first.turn.conjugate(new Quaterniond());
        // A holder always precedes what it holds.
        for (int i = 0; i < parts.size(); i++) {
            Part p = parts.get(i);
            boolean goes = i == index || p.holder >= 0 && moved[p.holder] > 0;
            if (goes) {
                p.holder = i == index ? -1 : moved[p.holder] - 1;
                p.place.sub(place);
                back.transform(p.place);
                back.mul(p.turn, p.turn);
                off.parts.add(p);
                moved[i] = off.parts.size();
            } else {
                p.holder = p.holder < 0 ? -1 : stays[p.holder];
                stays[i] = left.size();
                left.add(p);
            }
        }
        parts.clear();
        parts.addAll(left);
        weigh();
        off.weigh();
        return off;
    }

    /** After a part's fuel was set from outside. */
    public void weigh() {
        mass = 0;
        centre.zero();
        Vector3d at = new Vector3d();
        for (Part p : parts) {
            mass += p.mass();
            centre.fma(p.stage.dryMass(), middle(p, p.stage.length() / 2, at)).fma(p.fuel, middle(p, level(p) / 2, at));
        }
        centre.div(mass);
        inertia.zero();
        for (Part p : parts) {
            Stage s = p.stage;
            double r2 = s.radius() * s.radius();
            add(p, s.dryMass(), s.length() / 2, r2, r2 / 2 + s.length() * s.length() / 12, at);
            double h = level(p);
            add(p, p.fuel, h / 2, r2 / 2, r2 / 4 + h * h / 12, at);
        }
    }

    /** Height of the fuel column, settled at the engine end. */
    private static double level(Part p) {
        return p.stage.fuelMass() > 0 ? p.stage.length() * p.fuel / p.stage.fuelMass() : 0;
    }

    private static Vector3d middle(Part p, double up, Vector3d out) {
        return p.turn.transform(out.set(0, up, 0)).add(p.place);
    }

    /** {@code about} the part's axis, {@code across} it, both per kg at the lump's own centre. */
    private void add(Part p, double kg, double up, double about, double across, Vector3d at) {
        if (kg <= 0) {
            return;
        }
        Vector3d axis = p.turn.transform(new Vector3d(0, 1, 0));
        Vector3d d = middle(p, up, at).sub(centre);
        double own = across + d.lengthSquared();
        double k = about - across;
        inertia.m00 += kg * (own + k * axis.x * axis.x - d.x * d.x);
        inertia.m11 += kg * (own + k * axis.y * axis.y - d.y * d.y);
        inertia.m22 += kg * (own + k * axis.z * axis.z - d.z * d.z);
        double xy = kg * (k * axis.x * axis.y - d.x * d.y);
        double xz = kg * (k * axis.x * axis.z - d.x * d.z);
        double yz = kg * (k * axis.y * axis.z - d.y * d.z);
        inertia.m01 += xy;
        inertia.m10 += xy;
        inertia.m02 += xz;
        inertia.m20 += xz;
        inertia.m12 += yz;
        inertia.m21 += yz;
    }
}

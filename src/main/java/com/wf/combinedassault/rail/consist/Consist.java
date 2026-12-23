package com.wf.combinedassault.rail.consist;

import java.nio.BufferUnderflowException;
import java.nio.ByteBuffer;
import java.util.Arrays;

/**
 * Chain of cars with one longitudinal degree of freedom each. Arrays are the state; step allocates nothing.
 * Positions increase toward the front; car 0 is the head and car i+1 is behind car i.
 */
public final class Consist {

    private static final double G = 9.80665;

    private static final double SLACK = 0.04;
    private static final double COUPLER_K = 2.0e7;
    private static final double COUPLER_C = 1.0e6;
    private static final double BREAK_LOAD = 1.0e6;
    private static final double KINETIC_FRICTION = 0.7;

    private static final double SAND_FACTOR = 1.3;
    private static final double AIR_APPLY_SPEED = 250.0;
    private static final double AIR_RELEASE_SPEED = 150.0;
    private static final double PIPE_SETTLED = 1.0e-3;
    private static final double CYLINDER_FILL_TIME = 3.0;
    private static final double CYLINDER_VENT_TIME = 5.0;
    private static final double RESERVOIR_FOR_FULL_PRESSURE = 0.75;
    private static final double AIR_USE_PER_COMMAND = 0.25;
    private static final double RESERVOIR_RECHARGE_TIME = 20.0;

    private static final double FLANGE_ANGLE = Math.toRadians(70.0);
    private static final double FLANGE_FRICTION = 0.3;
    private static final double NADAL_LIMIT =
            (Math.tan(FLANGE_ANGLE) - FLANGE_FRICTION) / (1.0 + FLANGE_FRICTION * Math.tan(FLANGE_ANGLE));

    private static final double LBF_TO_N = 4.4482216152605;
    private static final double SHORT_TON_TO_KG = 907.18474;
    private static final double MPH_TO_MS = 0.44704;
    private static final double DAVIS_AREA_FT2 = 100.0;
    private static final double DAVIS_AXLES = 4.0;

    private static final double MAX_SUBSTEP = 0.01;
    private static final int MAGIC = 0x434F4E53;
    private static final int VERSION = 1;

    private int n;
    private double[] length;
    private double[] emptyMass;
    private double[] comHeight;
    private double[] gauge;
    private double[] maxBrakeForce;
    private double[] startTraction;
    private double[] power;
    private double[] maxSpeed;
    private double[] adhesiveMass;
    private boolean[] loco;

    private double[] load;
    private double[] mass;
    private double[] effectiveCom;
    private double[] rollA;
    private double[] rollB;
    private double[] rollC;

    private double[] pos;
    private double[] vel;

    private double[] pipe;
    private double[] brakePressure;
    private double[] reservoir;
    private boolean[] tractionSlip;
    private boolean[] brakeSlip;

    private boolean[] broken;
    private double[] couplerForce;
    private double[] lateral;
    private double[] tipRatio;
    private double[] climbRatio;

    private double[] grades = new double[0];
    private double[] curvatures = new double[0];
    private double[] cants = new double[0];

    public Consist(CarSpec[] cars, double headAt, double speed) {
        if (cars == null) {
            throw new IllegalArgumentException("cars=null");
        }
        if (cars.length == 0) {
            throw new IllegalArgumentException("cars.length=0");
        }
        if (!Double.isFinite(headAt)) {
            throw new IllegalArgumentException("headAt=" + headAt);
        }
        if (!Double.isFinite(speed)) {
            throw new IllegalArgumentException("speed=" + speed);
        }
        n = cars.length;
        length = new double[n];
        emptyMass = new double[n];
        comHeight = new double[n];
        gauge = new double[n];
        maxBrakeForce = new double[n];
        startTraction = new double[n];
        power = new double[n];
        maxSpeed = new double[n];
        adhesiveMass = new double[n];
        loco = new boolean[n];
        for (int i = 0; i < n; i++) {
            CarSpec c = cars[i];
            if (c == null) {
                throw new IllegalArgumentException("cars[" + i + "]=null");
            }
            length[i] = c.length();
            emptyMass[i] = c.emptyMass();
            comHeight[i] = c.comHeight();
            gauge[i] = c.gauge();
            maxBrakeForce[i] = c.maxBrakeForce();
            startTraction[i] = c.startTraction();
            power[i] = c.power();
            maxSpeed[i] = c.maxSpeed();
            adhesiveMass[i] = c.adhesiveMass();
            loco[i] = startTraction[i] > 0.0 || power[i] > 0.0 || adhesiveMass[i] > 0.0;
        }
        load = new double[n];
        mass = new double[n];
        effectiveCom = new double[n];
        rollA = new double[n];
        rollB = new double[n];
        rollC = new double[n];
        for (int i = 0; i < n; i++) {
            updateDerived(i);
        }
        pos = new double[n];
        vel = new double[n];
        pos[0] = headAt - 0.5 * length[0];
        for (int i = 1; i < n; i++) {
            pos[i] = pos[i - 1] - 0.5 * (length[i - 1] + length[i]) - 0.5 * SLACK;
        }
        Arrays.fill(vel, speed);
        pipe = new double[n];
        brakePressure = new double[n];
        reservoir = new double[n];
        Arrays.fill(reservoir, 1.0);
        tractionSlip = new boolean[n];
        brakeSlip = new boolean[n];
        broken = new boolean[Math.max(0, n - 1)];
        couplerForce = new double[Math.max(0, n - 1)];
        lateral = new double[n];
        tipRatio = new double[n];
        climbRatio = new double[n];
    }

    private Consist() {
    }

    public double mass(int car) {
        return mass[car];
    }

    /** Cargo mass added to the car's empty mass. */
    public void setLoad(int car, double cargoMass) {
        checkCar(car);
        if (!(cargoMass >= 0.0) || !Double.isFinite(cargoMass)) {
            throw new IllegalArgumentException("mass=" + cargoMass);
        }
        load[car] = cargoMass;
        updateDerived(car);
    }

    private void updateDerived(int i) {
        double m = emptyMass[i] + load[i];
        mass[i] = m;
        // Cargo centroid at 2*comHeight.
        effectiveCom[i] = comHeight[i] * (emptyMass[i] + 2.0 * load[i]) / m;
        // Davis (1926), AREMA: R[lbf/short ton] = 1.3 + 29/W + 0.045*V + 0.0005*A/(4*W)*V^2,
        // W = short tons per axle (4 axles), A = 100 ft^2, V in mph; converted to SI newtons.
        double tons = m / SHORT_TON_TO_KG;
        double w = tons / DAVIS_AXLES;
        rollA[i] = LBF_TO_N * tons * (1.3 + 29.0 / w);
        rollB[i] = LBF_TO_N * tons * 0.045 / MPH_TO_MS;
        rollC[i] = LBF_TO_N * tons * 0.0005 * (DAVIS_AREA_FT2 / (DAVIS_AXLES * w)) / (MPH_TO_MS * MPH_TO_MS);
    }

    /**
     * Advances one tick; the line is read once per car, at the tick's start. Substeps are chosen from the lightest adjacent pair; with reduced mass mu,
     * h &lt;= 0.5*min(mu/C, sqrt(mu/K)) keeps the semi-implicit integration stable, and a 10 ms accuracy cap applies.
     */
    public void step(Line line, Controls controls, double railAdhesion, double dt) {
        if (line == null) {
            throw new IllegalArgumentException("line=null");
        }
        validateControls(controls);
        checkCar(controls.lead);
        if (!(railAdhesion >= 0.0) || !Double.isFinite(railAdhesion)) {
            throw new IllegalArgumentException("railAdhesion=" + railAdhesion);
        }
        if (!(dt > 0.0) || !Double.isFinite(dt)) {
            throw new IllegalArgumentException("dt=" + dt);
        }

        if (grades.length != n) {
            grades = new double[n];
            curvatures = new double[n];
            cants = new double[n];
        }
        for (int i = 0; i < n; i++) {
            grades[i] = line.grade(pos[i]);
            curvatures[i] = line.curvature(pos[i]);
            cants[i] = line.cant(pos[i]);
        }

        double hMax = MAX_SUBSTEP;
        if (n > 1) {
            double muMin = Double.POSITIVE_INFINITY;
            for (int i = 0; i + 1 < n; i++) {
                double mu = mass[i] * mass[i + 1] / (mass[i] + mass[i + 1]);
                if (mu < muMin) {
                    muMin = mu;
                }
            }
            double stable = 0.5 * Math.min(muMin / COUPLER_C, Math.sqrt(muMin / COUPLER_K));
            if (stable < hMax) {
                hMax = stable;
            }
        }
        int substeps = (int) Math.ceil(dt / hMax);
        if (substeps < 1) {
            substeps = 1;
        }
        double h = dt / substeps;

        for (int sub = 0; sub < substeps; sub++) {
            substep(controls, railAdhesion, h);
        }

        for (int g = 0; g + 1 < n; g++) {
            if (!broken[g]) {
                double f = couplerForceAt(g, 0.0);
                if (f > BREAK_LOAD) {
                    broken[g] = true;
                    couplerForce[g] = 0.0;
                } else {
                    couplerForce[g] = f;
                }
            }
        }
        for (int i = 0; i < n; i++) {
            double v = vel[i];
            double curv = curvatures[i];
            double lat = v * v * curv - G * Math.sin(cants[i]);
            lateral[i] = lat;
            tipRatio[i] = Math.abs(lat) / (G * (0.5 * gauge[i]) / effectiveCom[i]);
            // Nadal (1896): (L/V)limit = (tan(beta) - mu)/(1 + mu*tan(beta)), beta = 70 deg, mu = 0.3.
            double front = i > 0 ? couplerForce[i - 1] : 0.0;
            double rear = i + 1 < n ? couplerForce[i] : 0.0;
            // End tangents turn by +/-curvature*length/2, so mean tension F pulls inward by F*length*curvature.
            // m*lateral = wheel lateral + inward coupler lateral.
            double couplerLateral = 0.5 * (front + rear) * length[i] * curv;
            double wheelLateral = mass[i] * lat - couplerLateral;
            climbRatio[i] = Math.abs(wheelLateral) / (mass[i] * G * NADAL_LIMIT);
        }
    }

    private static void validateControls(Controls c) {
        if (c == null) {
            throw new IllegalArgumentException("controls=null");
        }
        if (!(c.throttle >= 0.0 && c.throttle <= 1.0)) {
            throw new IllegalArgumentException("throttle=" + c.throttle);
        }
        if (c.reverser < -1 || c.reverser > 1) {
            throw new IllegalArgumentException("reverser=" + c.reverser);
        }
        if (!(c.trainBrake >= 0.0 && c.trainBrake <= 1.0)) {
            throw new IllegalArgumentException("trainBrake=" + c.trainBrake);
        }
        if (!(c.locoBrake >= 0.0 && c.locoBrake <= 1.0)) {
            throw new IllegalArgumentException("locoBrake=" + c.locoBrake);
        }
    }

    private void substep(Controls controls, double railAdhesion, double h) {
        // Coupler gaps are extrapolated by h so contact entry does not inject spring energy.
        for (int g = 0; g + 1 < n; g++) {
            if (broken[g]) {
                couplerForce[g] = 0.0;
            } else {
                double f = couplerForceAt(g, h);
                if (f > BREAK_LOAD) {
                    broken[g] = true;
                    couplerForce[g] = 0.0;
                } else {
                    couplerForce[g] = f;
                }
            }
        }

        int lead = controls.lead;
        for (int k = 0; k < n; k++) {
            // Far ends first: each car reads its neighbour's pressure from before this substep.
            int i = k < n - 1 - lead ? n - 1 - k : k - (n - 1 - lead);
            double old = pipe[i];
            int from = i > lead ? i - 1 : i + 1;
            double upstream = i == lead ? controls.trainBrake : pipe[from];
            double distance = i == lead ? 0.5 * length[i] : 0.5 * (length[from] + length[i]);
            double waveSpeed = upstream > old ? AIR_APPLY_SPEED : AIR_RELEASE_SPEED;
            double now = old + Math.min(1.0, waveSpeed * h / distance) * (upstream - old);
            if (Math.abs(upstream - now) < PIPE_SETTLED) {
                now = upstream;
            }
            if (now > old) {
                reservoir[i] = Math.max(0.0, reservoir[i] - AIR_USE_PER_COMMAND * (now - old));
            }
            pipe[i] = now;
        }

        for (int i = 0; i < n; i++) {
            double cap = reservoir[i] / RESERVOIR_FOR_FULL_PRESSURE;
            if (cap > 1.0) {
                cap = 1.0;
            }
            double target = pipe[i] * cap;
            double p = brakePressure[i];
            if (p < target) {
                p += h / CYLINDER_FILL_TIME;
                if (p > target) {
                    p = target;
                }
            } else if (p > target) {
                p -= h / CYLINDER_VENT_TIME;
                if (p < target) {
                    p = target;
                }
            }
            brakePressure[i] = p;
            if (pipe[i] == 0.0 && reservoir[i] < 1.0) {
                reservoir[i] += h / RESERVOIR_RECHARGE_TIME;
                if (reservoir[i] > 1.0) {
                    reservoir[i] = 1.0;
                }
            }
        }

        for (int i = 0; i < n; i++) {
            double v = vel[i];
            double absV = Math.abs(v);
            // Curtius-Kniffler: mu = 0.161 + 7.5/(44 + V[km/h]); railAdhesion 1 = dry, sand scales by 1.3.
            double mu = (0.161 + 7.5 / (44.0 + 3.6 * absV)) * railAdhesion;
            if (controls.sand) {
                mu *= SAND_FACTOR;
            }

            double demand = 0.0;
            if (controls.reverser != 0 && controls.throttle > 0.0 && absV <= maxSpeed[i]) {
                double base = absV > 0.0 ? Math.min(startTraction[i], power[i] / absV) : startTraction[i];
                demand = base * controls.throttle * (controls.output == null ? 1 : controls.output[i]);
            }
            double adhesionLimit = mu * adhesiveMass[i] * G;
            double tractionMagnitude;
            if (demand > adhesionLimit) {
                tractionSlip[i] = true;
                tractionMagnitude = KINETIC_FRICTION * adhesionLimit;
            } else {
                tractionSlip[i] = false;
                tractionMagnitude = demand;
            }
            double traction = controls.reverser * tractionMagnitude;

            double brakeFraction = brakePressure[i] + (loco[i] ? controls.locoBrake : 0.0);
            if (brakeFraction > 1.0) {
                brakeFraction = 1.0;
            }
            double brakeDemand = maxBrakeForce[i] * brakeFraction;
            double brakeAdhesionLimit = mu * mass[i] * G;
            double brakeMagnitude;
            if (brakeDemand > brakeAdhesionLimit) {
                brakeSlip[i] = true;
                brakeMagnitude = KINETIC_FRICTION * brakeAdhesionLimit;
            } else {
                brakeSlip[i] = false;
                brakeMagnitude = brakeDemand;
            }

            double grade = grades[i];
            double curv = curvatures[i];
            double coupler = (i > 0 ? couplerForce[i - 1] : 0.0) - (i + 1 < n ? couplerForce[i] : 0.0);
            double driving = -mass[i] * G * grade + traction + coupler;
            // Roeckl: curve resistance 500/R N/kN = 0.5*m*g*|curvature| N.
            double curveResistance = 0.5 * mass[i] * G * Math.abs(curv);
            double rolling = rollA[i] + rollB[i] * absV + rollC[i] * absV * absV;
            double opposing = rolling + curveResistance + brakeMagnitude;
            double m = mass[i];

            if (v == 0.0) {
                if (Math.abs(driving) <= opposing) {
                    vel[i] = 0.0;
                } else {
                    double dir = driving > 0.0 ? 1.0 : -1.0;
                    vel[i] = (driving - dir * opposing) / m * h;
                }
            } else {
                double dir = v > 0.0 ? 1.0 : -1.0;
                double nv = v + (driving - dir * opposing) / m * h;
                if (nv == 0.0 || (nv > 0.0) != (v > 0.0)) {
                    if (Math.abs(driving) <= opposing) {
                        vel[i] = 0.0;
                    } else {
                        double afterDir = driving > 0.0 ? 1.0 : -1.0;
                        vel[i] = (driving - afterDir * opposing) / m * h;
                    }
                } else {
                    vel[i] = nv;
                }
            }
        }
        for (int i = 0; i < n; i++) {
            pos[i] += vel[i] * h;
        }
    }

    private double couplerForceAt(int g, double extrapolate) {
        double rel = vel[g] - vel[g + 1];
        double gap = pos[g] - pos[g + 1] - 0.5 * (length[g] + length[g + 1]) + extrapolate * rel;
        if (gap > SLACK) {
            double f = COUPLER_K * (gap - SLACK) + COUPLER_C * rel;
            return Math.max(0.0, f);
        }
        if (gap < 0.0) {
            double f = COUPLER_K * gap + COUPLER_C * rel;
            return Math.min(0.0, f);
        }
        return 0.0;
    }

    public int size() {
        return n;
    }

    /** Centre chainage of the car. */
    public double position(int car) {
        checkCar(car);
        return pos[car];
    }

    public double speed(int car) {
        checkCar(car);
        return vel[car];
    }

    /** Tension positive, compression negative. */
    public double couplerForce(int gap) {
        checkGap(gap);
        return couplerForce[gap];
    }

    public double brakePressure(int car) {
        checkCar(car);
        return brakePressure[car];
    }

    /** Unbalanced lateral acceleration v^2*curvature - g*sin(cant), signed toward +Z. */
    public double lateral(int car) {
        checkCar(car);
        return lateral[car];
    }

    public boolean slipping(int car) {
        checkCar(car);
        return tractionSlip[car] || brakeSlip[car];
    }

    /** |lateral| / (g*(gauge/2)/effective COM height); 1 means tip. */
    public double tipRatio(int car) {
        checkCar(car);
        return tipRatio[car];
    }

    /** (L/V) / Nadal limit; 1 means wheel climb. */
    public double climbRatio(int car) {
        checkCar(car);
        return climbRatio[car];
    }

    /** Lowest gap whose coupler has broken and is not split yet, or -1. */
    public int partedAt() {
        for (int g = 0; g + 1 < n; g++) {
            if (broken[g]) {
                return g;
            }
        }
        return -1;
    }

    /** Removes the coupler at gap; this keeps cars 0..gap and the returned consist gets the rest. */
    public Consist splitAt(int gap) {
        checkGap(gap);
        int frontN = gap + 1;
        int backN = n - frontN;
        Consist back = new Consist();
        back.n = backN;
        back.length = Arrays.copyOfRange(length, frontN, n);
        back.emptyMass = Arrays.copyOfRange(emptyMass, frontN, n);
        back.comHeight = Arrays.copyOfRange(comHeight, frontN, n);
        back.gauge = Arrays.copyOfRange(gauge, frontN, n);
        back.maxBrakeForce = Arrays.copyOfRange(maxBrakeForce, frontN, n);
        back.startTraction = Arrays.copyOfRange(startTraction, frontN, n);
        back.power = Arrays.copyOfRange(power, frontN, n);
        back.maxSpeed = Arrays.copyOfRange(maxSpeed, frontN, n);
        back.adhesiveMass = Arrays.copyOfRange(adhesiveMass, frontN, n);
        back.loco = Arrays.copyOfRange(loco, frontN, n);
        back.load = Arrays.copyOfRange(load, frontN, n);
        back.mass = Arrays.copyOfRange(mass, frontN, n);
        back.effectiveCom = Arrays.copyOfRange(effectiveCom, frontN, n);
        back.rollA = Arrays.copyOfRange(rollA, frontN, n);
        back.rollB = Arrays.copyOfRange(rollB, frontN, n);
        back.rollC = Arrays.copyOfRange(rollC, frontN, n);
        back.pos = Arrays.copyOfRange(pos, frontN, n);
        back.vel = Arrays.copyOfRange(vel, frontN, n);
        back.pipe = Arrays.copyOfRange(pipe, frontN, n);
        back.brakePressure = Arrays.copyOfRange(brakePressure, frontN, n);
        back.reservoir = Arrays.copyOfRange(reservoir, frontN, n);
        back.tractionSlip = Arrays.copyOfRange(tractionSlip, frontN, n);
        back.brakeSlip = Arrays.copyOfRange(brakeSlip, frontN, n);
        back.lateral = Arrays.copyOfRange(lateral, frontN, n);
        back.tipRatio = Arrays.copyOfRange(tipRatio, frontN, n);
        back.climbRatio = Arrays.copyOfRange(climbRatio, frontN, n);
        int oldGaps = n - 1;
        back.broken = Arrays.copyOfRange(broken, gap + 1, oldGaps);
        back.couplerForce = Arrays.copyOfRange(couplerForce, gap + 1, oldGaps);

        length = Arrays.copyOf(length, frontN);
        emptyMass = Arrays.copyOf(emptyMass, frontN);
        comHeight = Arrays.copyOf(comHeight, frontN);
        gauge = Arrays.copyOf(gauge, frontN);
        maxBrakeForce = Arrays.copyOf(maxBrakeForce, frontN);
        startTraction = Arrays.copyOf(startTraction, frontN);
        power = Arrays.copyOf(power, frontN);
        maxSpeed = Arrays.copyOf(maxSpeed, frontN);
        adhesiveMass = Arrays.copyOf(adhesiveMass, frontN);
        loco = Arrays.copyOf(loco, frontN);
        load = Arrays.copyOf(load, frontN);
        mass = Arrays.copyOf(mass, frontN);
        effectiveCom = Arrays.copyOf(effectiveCom, frontN);
        rollA = Arrays.copyOf(rollA, frontN);
        rollB = Arrays.copyOf(rollB, frontN);
        rollC = Arrays.copyOf(rollC, frontN);
        pos = Arrays.copyOf(pos, frontN);
        vel = Arrays.copyOf(vel, frontN);
        pipe = Arrays.copyOf(pipe, frontN);
        brakePressure = Arrays.copyOf(brakePressure, frontN);
        reservoir = Arrays.copyOf(reservoir, frontN);
        tractionSlip = Arrays.copyOf(tractionSlip, frontN);
        brakeSlip = Arrays.copyOf(brakeSlip, frontN);
        lateral = Arrays.copyOf(lateral, frontN);
        tipRatio = Arrays.copyOf(tipRatio, frontN);
        climbRatio = Arrays.copyOf(climbRatio, frontN);
        broken = Arrays.copyOf(broken, gap);
        couplerForce = Arrays.copyOf(couplerForce, gap);
        n = frontN;
        return back;
    }

    /** The same train facing the other way; car 0 becomes the last, chainages change sign. */
    public void reverse() {
        for (double[] a : new double[][] {length, emptyMass, comHeight, gauge, maxBrakeForce, startTraction, power, maxSpeed,
                adhesiveMass, load, mass, effectiveCom, rollA, rollB, rollC, pos, vel, pipe, brakePressure, reservoir,
                couplerForce, lateral, tipRatio, climbRatio}) {
            for (int i = 0, j = a.length - 1; i < j; i++, j--) {
                double t = a[i];
                a[i] = a[j];
                a[j] = t;
            }
        }
        for (boolean[] a : new boolean[][] {loco, tractionSlip, brakeSlip, broken}) {
            for (int i = 0, j = a.length - 1; i < j; i++, j--) {
                boolean t = a[i];
                a[i] = a[j];
                a[j] = t;
            }
        }
        for (int i = 0; i < n; i++) {
            pos[i] = -pos[i];
            vel[i] = -vel[i];
            lateral[i] = -lateral[i];
        }
    }

    /** Sets every car's speed, m/s. */
    public void push(double speed) {
        Arrays.fill(vel, speed);
    }

    /** Of the whole train's motion, J. */
    public double energy() {
        double sum = 0;
        for (int i = 0; i < n; i++) {
            sum += 0.5 * mass[i] * vel[i] * vel[i];
        }
        return sum;
    }

    /** Leaves every car {@code share} of its speed. */
    public void keep(double share) {
        for (int i = 0; i < n; i++) {
            vel[i] *= share;
        }
    }

    /** Takes {@code by} m/s off car {@code i}, whichever way it rolls. */
    public void slow(int i, double by) {
        vel[i] -= Math.copySign(Math.min(by, Math.abs(vel[i])), vel[i]);
    }

    /** Adds {@code by} m/s, positive toward the head, to car {@code i}. */
    public void nudge(int i, double by) {
        vel[i] += by;
    }

    /** Whether car {@code i} neither tips nor climbs under a side pull {@code height} above the rail; N, {@code up} lifts it. */
    public boolean stands(int i, double side, double up, double height) {
        double weight = mass[i] * G - up;
        return side * height < weight * 0.5 * gauge[i] && side < weight * NADAL_LIMIT;
    }

    /**
     * rad/s about the rail it tips on that just carries car {@code i}, a uniform box, on over the edge of its hull,
     * {@code half} from the middle: it lands on that edge and turns about it from there.
     */
    public double toppling(int i, double half) {
        double high = effectiveCom[i] * effectiveCom[i];
        double arm = half * half + high;
        double own = arm / 3;
        double kept = (own + 0.5 * gauge[i] * half + high) / (own + arm);
        return Math.sqrt(2 * G * (Math.sqrt(arm) - effectiveCom[i]) / (own + arm)) / kept;
    }

    /** Of the car as loaded, above the rail. */
    public double centreHeight(int i) {
        return effectiveCom[i];
    }

    /** Moves the whole train along the track. */
    public void shift(double by) {
        for (int i = 0; i < n; i++) {
            pos[i] += by;
        }
    }

    /** Moves the whole train along the track and stops it. */
    public void stopShifted(double by) {
        for (int i = 0; i < n; i++) {
            pos[i] += by;
            vel[i] = 0;
        }
    }

    /** Of the slowest car, m/s. */
    public double maxSpeed() {
        return Arrays.stream(maxSpeed).limit(n).min().orElseThrow();
    }

    public double head() {
        return pos[0] + 0.5 * length[0];
    }

    public double tail() {
        return pos[n - 1] - 0.5 * length[n - 1];
    }

    public double length(int car) {
        checkCar(car);
        return length[car];
    }

    /** Unbalanced lateral acceleration at which the first car tips or climbs, m/s^2. */
    public double lateralLimit() {
        double limit = G * NADAL_LIMIT;
        for (int i = 0; i < n; i++) {
            limit = Math.min(limit, G * 0.5 * gauge[i] / effectiveCom[i]);
        }
        return limit;
    }

    /** Joins the behind consist at mid slack; velocities, hence momentum, are unchanged by the join. */
    public void couple(Consist behind) {
        if (behind == null) {
            throw new IllegalArgumentException("behind=null");
        }
        if (behind == this) {
            throw new IllegalArgumentException("behind=this");
        }
        int a = n;
        int b = behind.n;
        double shift = (pos[a - 1] - 0.5 * length[a - 1] - 0.5 * SLACK)
                - (behind.pos[0] + 0.5 * behind.length[0]);

        length = concat(length, behind.length);
        emptyMass = concat(emptyMass, behind.emptyMass);
        comHeight = concat(comHeight, behind.comHeight);
        gauge = concat(gauge, behind.gauge);
        maxBrakeForce = concat(maxBrakeForce, behind.maxBrakeForce);
        startTraction = concat(startTraction, behind.startTraction);
        power = concat(power, behind.power);
        maxSpeed = concat(maxSpeed, behind.maxSpeed);
        adhesiveMass = concat(adhesiveMass, behind.adhesiveMass);
        loco = concat(loco, behind.loco);
        load = concat(load, behind.load);
        mass = concat(mass, behind.mass);
        effectiveCom = concat(effectiveCom, behind.effectiveCom);
        rollA = concat(rollA, behind.rollA);
        rollB = concat(rollB, behind.rollB);
        rollC = concat(rollC, behind.rollC);

        double[] newPos = new double[a + b];
        System.arraycopy(pos, 0, newPos, 0, a);
        for (int j = 0; j < b; j++) {
            newPos[a + j] = behind.pos[j] + shift;
        }
        pos = newPos;
        vel = concat(vel, behind.vel);
        pipe = concat(pipe, behind.pipe);
        brakePressure = concat(brakePressure, behind.brakePressure);
        reservoir = concat(reservoir, behind.reservoir);
        tractionSlip = concat(tractionSlip, behind.tractionSlip);
        brakeSlip = concat(brakeSlip, behind.brakeSlip);
        lateral = concat(lateral, behind.lateral);
        tipRatio = concat(tipRatio, behind.tipRatio);
        climbRatio = concat(climbRatio, behind.climbRatio);

        int gaps = a + b - 1;
        boolean[] newBroken = new boolean[gaps];
        double[] newForce = new double[gaps];
        if (a > 1) {
            System.arraycopy(broken, 0, newBroken, 0, a - 1);
            System.arraycopy(couplerForce, 0, newForce, 0, a - 1);
        }
        if (b > 1) {
            System.arraycopy(behind.broken, 0, newBroken, a, b - 1);
            System.arraycopy(behind.couplerForce, 0, newForce, a, b - 1);
        }
        broken = newBroken;
        couplerForce = newForce;
        n = a + b;
    }

    private static double[] concat(double[] x, double[] y) {
        double[] out = new double[x.length + y.length];
        System.arraycopy(x, 0, out, 0, x.length);
        System.arraycopy(y, 0, out, x.length, y.length);
        return out;
    }

    private static boolean[] concat(boolean[] x, boolean[] y) {
        boolean[] out = new boolean[x.length + y.length];
        System.arraycopy(x, 0, out, 0, x.length);
        System.arraycopy(y, 0, out, x.length, y.length);
        return out;
    }

    /** Full state, including brake pipe, reservoir, slip flags and broken couplers. */
    public byte[] toBytes() {
        int size = 3 + 155 * n;
        ByteBuffer buf = ByteBuffer.allocate(size);
        buf.putInt(MAGIC);
        buf.putInt(VERSION);
        buf.putInt(n);
        for (int i = 0; i < n; i++) {
            buf.putDouble(length[i]);
        }
        for (int i = 0; i < n; i++) {
            buf.putDouble(emptyMass[i]);
        }
        for (int i = 0; i < n; i++) {
            buf.putDouble(comHeight[i]);
        }
        for (int i = 0; i < n; i++) {
            buf.putDouble(gauge[i]);
        }
        for (int i = 0; i < n; i++) {
            buf.putDouble(maxBrakeForce[i]);
        }
        for (int i = 0; i < n; i++) {
            buf.putDouble(startTraction[i]);
        }
        for (int i = 0; i < n; i++) {
            buf.putDouble(power[i]);
        }
        for (int i = 0; i < n; i++) {
            buf.putDouble(maxSpeed[i]);
        }
        for (int i = 0; i < n; i++) {
            buf.putDouble(adhesiveMass[i]);
        }
        for (int i = 0; i < n; i++) {
            buf.putDouble(load[i]);
        }
        for (int i = 0; i < n; i++) {
            buf.putDouble(pos[i]);
        }
        for (int i = 0; i < n; i++) {
            buf.putDouble(vel[i]);
        }
        for (int i = 0; i < n; i++) {
            buf.putDouble(pipe[i]);
        }
        for (int i = 0; i < n; i++) {
            buf.putDouble(brakePressure[i]);
        }
        for (int i = 0; i < n; i++) {
            buf.putDouble(reservoir[i]);
        }
        for (int i = 0; i < n; i++) {
            buf.put((byte) (tractionSlip[i] ? 1 : 0));
        }
        for (int i = 0; i < n; i++) {
            buf.put((byte) (brakeSlip[i] ? 1 : 0));
        }
        for (int g = 0; g + 1 < n; g++) {
            buf.put((byte) (broken[g] ? 1 : 0));
        }
        for (int g = 0; g + 1 < n; g++) {
            buf.putDouble(couplerForce[g]);
        }
        for (int i = 0; i < n; i++) {
            buf.putDouble(lateral[i]);
        }
        for (int i = 0; i < n; i++) {
            buf.putDouble(tipRatio[i]);
        }
        for (int i = 0; i < n; i++) {
            buf.putDouble(climbRatio[i]);
        }
        return buf.array();
    }

    public static Consist fromBytes(byte[] data) {
        if (data == null) {
            throw new IllegalArgumentException("data=null");
        }
        try {
            ByteBuffer buf = ByteBuffer.wrap(data);
            int magic = buf.getInt();
            if (magic != MAGIC) {
                throw new IllegalArgumentException("magic=" + magic);
            }
            int version = buf.getInt();
            if (version != VERSION) {
                throw new IllegalArgumentException("version=" + version);
            }
            int count = buf.getInt();
            if (count < 1) {
                throw new IllegalArgumentException("n=" + count);
            }
            Consist c = new Consist();
            c.n = count;
            c.length = readDoubles(buf, count);
            c.emptyMass = readDoubles(buf, count);
            c.comHeight = readDoubles(buf, count);
            c.gauge = readDoubles(buf, count);
            c.maxBrakeForce = readDoubles(buf, count);
            c.startTraction = readDoubles(buf, count);
            c.power = readDoubles(buf, count);
            c.maxSpeed = readDoubles(buf, count);
            c.adhesiveMass = readDoubles(buf, count);
            for (int i = 0; i < count; i++) {
                CarSpec.validate(c.length[i], c.emptyMass[i], c.comHeight[i], c.gauge[i],
                        c.maxBrakeForce[i], c.startTraction[i], c.power[i], c.maxSpeed[i], c.adhesiveMass[i]);
            }
            c.load = readDoubles(buf, count);
            for (int i = 0; i < count; i++) {
                if (!(c.load[i] >= 0.0) || !Double.isFinite(c.load[i])) {
                    throw new IllegalArgumentException("load=" + c.load[i]);
                }
            }
            c.loco = new boolean[count];
            c.mass = new double[count];
            c.effectiveCom = new double[count];
            c.rollA = new double[count];
            c.rollB = new double[count];
            c.rollC = new double[count];
            for (int i = 0; i < count; i++) {
                c.loco[i] = c.startTraction[i] > 0.0 || c.power[i] > 0.0 || c.adhesiveMass[i] > 0.0;
                c.updateDerived(i);
            }
            c.pos = readDoubles(buf, count);
            c.vel = readDoubles(buf, count);
            c.pipe = readDoubles(buf, count);
            c.brakePressure = readDoubles(buf, count);
            c.reservoir = readDoubles(buf, count);
            c.tractionSlip = readBooleans(buf, count);
            c.brakeSlip = readBooleans(buf, count);
            int gaps = count - 1;
            c.broken = readBooleans(buf, gaps);
            c.couplerForce = readDoubles(buf, gaps);
            c.lateral = readDoubles(buf, count);
            c.tipRatio = readDoubles(buf, count);
            c.climbRatio = readDoubles(buf, count);
            if (buf.hasRemaining()) {
                throw new IllegalArgumentException("trailingBytes=" + buf.remaining());
            }
            return c;
        } catch (BufferUnderflowException e) {
            throw new IllegalArgumentException("truncated state", e);
        }
    }

    private static double[] readDoubles(ByteBuffer buf, int count) {
        double[] out = new double[count];
        for (int i = 0; i < count; i++) {
            out[i] = buf.getDouble();
        }
        return out;
    }

    private static boolean[] readBooleans(ByteBuffer buf, int count) {
        boolean[] out = new boolean[count];
        for (int i = 0; i < count; i++) {
            out[i] = buf.get() != 0;
        }
        return out;
    }

    private void checkCar(int car) {
        if (car < 0 || car >= n) {
            throw new IllegalArgumentException("car=" + car);
        }
    }

    private void checkGap(int gap) {
        if (gap < 0 || gap >= n - 1) {
            throw new IllegalArgumentException("gap=" + gap);
        }
    }
}

package com.wf.combinedassault.aircraft.gametest;

import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.aircraft.RotaryWingVehicle;
import com.wf.combinedassault.pack.CommonAssetsManager;
import com.wf.combinedassault.vehicle.control.CockpitInput;
import com.wf.wflib.testkit.api.ForcedChunks;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.Locale;

/** Cockpit mouse -> hull rotation (= first-person view); position pinned, velocity free. */
@PrefixGameTestTemplate(false)
public class HelicopterCyclicGameTest {

    private static final int LANE_X = -4600;
    private static final int SPACING = 48;
    private static final String[] HELIS = {"ah64d", "ah_6", "ch47", "ka52", "kmax", "mh60l", "mi24", "uh1d", "w3"};
    /** Vanilla turn units per degree. */
    private static final double UNITS = 1 / 0.15;
    /** Flick: deg in {@link #FLICK_TICKS} ticks, then a still mouse. */
    private static final float FLICK = 6;
    private static final int FLICK_TICKS = 3;
    private static final int SETTLE = 160;
    private static final int WINDOW = 40;
    private static final int TURN = 60;
    /** Share of the largest step by which consecutive steps may differ: eased in, no dead stop. */
    private static final float JERK = 0.45F;
    /** deg/tick of nose turn over {@link #TURN} ticks from cruise, full stick. */
    private static final float SLOWEST_TURN = 0.7F;

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = "empty", timeoutTicks = 1200)
    public static void cockpitMouseEasesTheHullInAndOut(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Flight[] flights = new Flight[HELIS.length];
        for (int i = 0; i < HELIS.length; i++) {
            flights[i] = new Flight(level, HELIS[i], helper.absolutePos(BlockPos.ZERO).offset(LANE_X - SPACING * i, 80, 0));
        }
        helper.startSequence()
                .thenWaitUntil(() -> {
                    for (Flight f : flights) {
                        helper.assertTrue(f.heli.tickCount > 5, "not ticking");
                    }
                })
                .thenExecute(() -> {
                    for (Flight f : flights) {
                        f.heli.setEnergy(f.heli.energyInfo.capacityUnits());
                        f.heli.toggleEngine(true);
                        f.heli.autopilotControl = true;
                    }
                })
                .thenWaitUntil(() -> {
                    for (Flight f : flights) {
                        f.pin();
                        f.heli.setDeltaMovement(Vec3.ZERO);
                        f.heli.setCollectivePitch(50);
                        helper.assertTrue(f.heli.getPower() >= 99, f.id + " power " + f.heli.getPower());
                    }
                })
                .thenExecuteFor(SETTLE, () -> each(flights, f -> f.fly(0, 0)))
                .thenExecute(() -> each(flights, f -> f.begin("hover")))
                .thenExecuteFor(WINDOW, () -> each(flights, Flight::flick))
                .thenExecute(() -> each(flights, f -> {
                    f.end();
                    f.heli.setDeltaMovement(new Vec3(0, 0, f.heli.maxAirSpeed * 0.8));
                }))
                .thenExecuteFor(10, () -> each(flights, f -> f.fly(0, 2)))
                .thenExecuteFor(SETTLE, () -> each(flights, f -> f.fly(0, 0)))
                .thenExecute(() -> each(flights, f -> f.begin("cruise")))
                .thenExecuteFor(WINDOW, () -> each(flights, Flight::flick))
                .thenExecute(() -> each(flights, f -> {
                    f.end();
                    f.beginTurn();
                }))
                .thenExecuteFor(TURN, () -> each(flights, Flight::turn))
                .thenExecute(() -> each(flights, Flight::endTurn))
                .thenExecuteFor(TURN, () -> each(flights, f -> f.fly(0, 0)))
                .thenExecute(() -> {
                    StringBuilder off = new StringBuilder();
                    each(flights, f -> {
                        CombinedAssault.LOGGER.info("[helicyclic] {} 3 s after the turn: roll {}, slip {}", f.id, f.heli.getZRot(), f.slip());
                        off.append(f.off);
                        f.discard();
                    });
                    helper.assertTrue(off.isEmpty(), off.toString());
                })
                .thenSucceed();
    }

    private static void each(Flight[] flights, java.util.function.Consumer<Flight> action) {
        for (Flight f : flights) {
            action.accept(f);
        }
    }

    private static final class Flight {
        private final ServerLevel level;
        private final String id;
        private final BlockPos at;
        private final RotaryWingVehicle heli;
        private final CockpitInput cockpit = new CockpitInput();
        private final StringBuilder trace = new StringBuilder();
        private final StringBuilder off = new StringBuilder();
        private String phase;
        private float from;
        private float last;
        private float step;
        private float largest;
        private float jerk;
        private float track;
        private float turned;
        private float early;
        private int ticks;

        private Flight(ServerLevel level, String id, BlockPos at) {
            this.level = level;
            this.id = id;
            this.at = at;
            force(true);
            heli = (RotaryWingVehicle) CommonAssetsManager.vehicleDataManager()
                    .getVehicleData(CombinedAssault.modLocation(id)).orElseThrow()
                    .construct(level, Vec3.atBottomCenterOf(at), 0, 0);
            heli.setDisplayId(CombinedAssault.modLocation(id));
            level.addFreshEntity(heli);
        }

        private void pin() {
            heli.setPos(Vec3.atBottomCenterOf(at));
        }

        private void fly(double yawDeg, double pitchDeg) {
            pin();
            cockpit.tickPilot(true);
            cockpit.heliMouse(yawDeg * UNITS, pitchDeg * UNITS);
            heli.controlUnit.stick = true;
            cockpit.takeHeli(heli.controlUnit, heli.yRotSpeedMax, heli.xRotSpeedMax, false);
        }

        private void begin(String phase) {
            this.phase = phase;
            from = last = heli.getXRot();
            ticks = 0;
            step = largest = jerk = 0;
            trace.setLength(0);
            trace.append(String.format(Locale.ROOT, "%s %s speed %.2f/%.2f pitch %.1f:", id, phase,
                    heli.getDeltaMovement().horizontalDistance(), heli.maxAirSpeed, from));
        }

        private void flick() {
            float moved = Mth.wrapDegrees(last - heli.getXRot());
            last = heli.getXRot();
            jerk = Math.max(jerk, Math.abs(moved - step));
            largest = Math.max(largest, Math.abs(moved));
            step = moved;
            if (ticks <= 20) {
                trace.append(String.format(Locale.ROOT, " %.2f", moved));
            }
            fly(0, ticks++ < FLICK_TICKS ? -FLICK / FLICK_TICKS : 0);
        }

        private void end() {
            float moved = Mth.wrapDegrees(from - heli.getXRot());
            CombinedAssault.LOGGER.info("[helicyclic] {} -> {} of {} deg, largest step {}, jerk {}", trace, moved, FLICK, largest, jerk);
            if (Math.abs(moved - FLICK) > FLICK * 0.15F || jerk > largest * JERK || Math.abs(step) > 0.05F) {
                off.append(String.format(Locale.ROOT, "%s %s: %.1f of %.0f deg, jerk %.2f of %.2f, still %.2f/t; ", id, phase, moved, FLICK, jerk, largest, step));
            }
        }

        private void beginTurn() {
            last = heli.getYRot();
            track = track();
            turned = early = 0;
            ticks = 0;
        }

        private void turn() {
            turned += Mth.wrapDegrees(heli.getYRot() - last);
            last = heli.getYRot();
            if (ticks++ == 20) {
                early = turned;
            }
            fly(90, 0);
        }

        private void endTurn() {
            float nose = turned / TURN;
            CombinedAssault.LOGGER.info("[helicyclic] {} turn: first second {} deg, nose {} deg/t, track {} deg/t, bank {}, slip {}, speed {}", id, early, nose,
                    Mth.wrapDegrees(track() - track) / TURN, heli.getZRot(), slip(), heli.getDeltaMovement().horizontalDistance());
            if (nose < SLOWEST_TURN) {
                off.append(String.format(Locale.ROOT, "%s turns %.2f deg/t; ", id, nose));
            }
        }

        private float track() {
            Vec3 v = heli.getDeltaMovement();
            return (float) Math.toDegrees(Mth.atan2(-v.x, v.z));
        }

        private float slip() {
            return Mth.wrapDegrees(heli.getYRot() - track());
        }

        private void discard() {
            heli.discard();
            force(false);
        }

        private void force(boolean forced) {
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    ForcedChunks.set(level, (at.getX() >> 4) + dx, (at.getZ() >> 4) + dz, forced);
                }
            }
        }
    }
}

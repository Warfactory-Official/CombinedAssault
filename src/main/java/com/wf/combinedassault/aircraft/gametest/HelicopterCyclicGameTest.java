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

/** Cockpit mouse -> hull attitude (= first-person view); position pinned, velocity free. */
@PrefixGameTestTemplate(false)
public class HelicopterCyclicGameTest {

    private static final int LANE_X = -4600;
    private static final int SPACING = 48;
    private static final String[] HELIS = {"ah64d", "ah_6", "ch47", "ka52", "mh60l", "mi24", "uh1d", "w3"};
    /** Vanilla turn units per degree. */
    private static final double UNITS = 1 / 0.15;
    private static final float STEP = 10;
    private static final int SETTLE = 160;
    private static final int WINDOW = 60;
    /** Ticks to 90 % of {@link #STEP}; floor = 1 tick input + STEP / x_rot_speed_max. */
    private static final int SLOWEST = 6;

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = "empty", timeoutTicks = 900)
    public static void cockpitMouseTurnsTheViewAtOnce(GameTestHelper helper) {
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
                        helper.assertTrue(f.heli.getPower() >= 99, HELIS[0] + " power " + f.heli.getPower());
                    }
                })
                .thenExecuteFor(SETTLE, () -> each(flights, f -> f.fly(0, 0)))
                .thenExecute(() -> each(flights, f -> f.begin("hover")))
                .thenExecuteFor(WINDOW, () -> each(flights, Flight::sample))
                .thenExecute(() -> each(flights, f -> {
                    f.hover = f.end();
                    f.heli.setDeltaMovement(new Vec3(0, 0, f.heli.maxAirSpeed * 0.8));
                    f.fly(0, 20);
                }))
                .thenExecuteFor(SETTLE, () -> each(flights, f -> f.fly(0, 0)))
                .thenExecute(() -> each(flights, f -> f.begin("cruise")))
                .thenExecuteFor(WINDOW, () -> each(flights, Flight::sample))
                .thenExecute(() -> {
                    StringBuilder slow = new StringBuilder();
                    each(flights, f -> {
                        int cruise = f.end();
                        if (Math.max(f.hover, cruise) > SLOWEST || f.over > 0.01F) {
                            slow.append(String.format(Locale.ROOT, "%s: 90 %% of %.0f deg after %d t hover, %d t cruise, overshoot %.2f; ",
                                    f.id, STEP, f.hover, cruise, f.over));
                        }
                        f.discard();
                    });
                    helper.assertTrue(slow.isEmpty(), slow.toString());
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
        private float from;
        private int ticks;
        private int reached;
        private int hover;
        private float over;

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
            cockpit.tickPilot(true, heli.getXRot(), heli.getYRot());
            cockpit.heliMouse(yawDeg * UNITS, pitchDeg * UNITS, heli.getYRot());
            heli.controlUnit.stick = true;
            heli.controlUnit.xRot = cockpit.heliPitch;
            heli.controlUnit.yRot = cockpit.heliHeading;
        }

        private void begin(String phase) {
            from = heli.getXRot();
            ticks = 0;
            reached = WINDOW;
            trace.setLength(0);
            trace.append(String.format(Locale.ROOT, "%s %s speed %.2f/%.2f collective %.0f accel %.2f pitch %.1f:", id, phase,
                    heli.getDeltaMovement().horizontalDistance(), heli.maxAirSpeed, heli.getCollectivePitch(), heli.xRotSpeedAcceleration, from));
            fly(0, -STEP);
        }

        private void sample() {
            ticks++;
            float moved = Mth.wrapDegrees(from - heli.getXRot());
            if (reached == WINDOW && moved >= STEP * 0.9F) {
                reached = ticks;
            }
            over = Math.max(over, moved - STEP);
            if (ticks <= 24) {
                trace.append(String.format(Locale.ROOT, " %.1f", moved));
            }
            fly(0, 0);
        }

        private int end() {
            CombinedAssault.LOGGER.info("[helicyclic] {} -> t90 {}", trace, reached);
            return reached;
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

package com.wf.combinedassault.vehicle.pose.gametest;

import com.mojang.authlib.GameProfile;
import com.wf.ahf.geometry.Obb;
import com.wf.ahf.rig.HumanoidRig;
import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.ballistics.hit.ModelData;
import com.wf.combinedassault.ballistics.hit.ModelMounts;
import com.wf.combinedassault.pack.CommonAssetsManager;
import com.wf.combinedassault.pack.serialize.GsonUtil;
import com.wf.combinedassault.vehicle.crew.CrewRole;
import com.wf.combinedassault.vehicle.crew.CrewRules;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.combinedassault.vehicle.hands.RiderHand;
import com.wf.combinedassault.vehicle.part.PartUnit;
import com.wf.combinedassault.vehicle.part.SwitchableUnit;
import com.wf.combinedassault.vehicle.part.data.PartUnitData;
import com.wf.combinedassault.vehicle.part.data.PartUnitPojo;
import com.wf.combinedassault.vehicle.pose.SeatPoses;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.lang.reflect.Field;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;
import java.util.function.ToDoubleFunction;

/** Server rig (AHF {@code computeServer}) of a riverine rider: seat pose set per seat, hull pitch carried. */
@PrefixGameTestTemplate(false)
public class SeatPoseGameTest {

    private static final String TEMPLATE = "empty";
    private static final ResourceLocation BOAT = CombinedAssault.modLocation("riverine");

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 100)
    public static void aRiderTakesItsSeatPoseAndTheHullPitch(GameTestHelper helper) {
        BlockPos at = helper.absolutePos(new BlockPos(1, 2, 1));
        AbstractVehicle boat = CommonAssetsManager.vehicleDataManager().getVehicleData(BOAT).orElseThrow()
                .construct(helper.getLevel(), new Vec3(at.getX() + 0.5, at.getY(), at.getZ() + 0.5), 0, 0);
        boat.setDisplayId(BOAT);
        helper.getLevel().addFreshEntity(boat);
        // FakePlayer#startRiding always refuses.
        Player rider = new Player(helper.getLevel(), at, 0, new GameProfile(UUID.randomUUID(), "seat_rider")) {
            @Override
            public boolean isSpectator() {
                return false;
            }

            @Override
            public boolean isCreative() {
                return false;
            }
        };
        rider.moveTo(boat.position());
        try {
            if (!rider.startRiding(boat, true)) {
                helper.fail("the test player could not board");
                return;
            }
            String failure = check(boat, rider);
            if (failure != null) {
                helper.fail(failure);
                return;
            }
        } finally {
            rider.stopRiding();
            boat.discard();
        }
        helper.succeed();
    }

    private static String check(AbstractVehicle boat, Player rider) {
        if (!SeatPoses.set("drive").equals(SeatPoses.of(rider))) {
            return "helm rider pose set " + SeatPoses.of(rider) + ", expected drive";
        }
        HumanoidRig.LocalRig seated = HumanoidRig.computeServer(rider);
        // drive: thigh out front, shin below the knee.
        if (seated.rightLeg.center().z < 0.12 || seated.rightShin.center().y > seated.rightLeg.center().y - 0.05) {
            return "helm legs not seated: thigh " + seated.rightLeg.center() + ", shin " + seated.rightShin.center();
        }
        int stern = -1;
        for (int i = 0; i < boat.seats.size(); i++) {
            if (boat.seats.get(i).partUnit.getId().equals("gun_stern")) {
                stern = i;
            }
        }
        if (stern < 0 || !boat.changeSeat(rider, stern)) {
            return "no stern gun seat to move to (" + stern + ")";
        }
        if (!SeatPoses.set("stand").equals(SeatPoses.of(rider))) {
            return "stern gunner pose set " + SeatPoses.of(rider) + ", expected stand";
        }
        HumanoidRig.LocalRig standing = HumanoidRig.computeServer(rider);
        if (Math.abs(standing.rightLeg.center().z) > 0.06 || standing.rightShin.center().y > 0.3) {
            return "stern gunner legs not standing: thigh " + standing.rightLeg.center() + ", shin "
                    + standing.rightShin.center();
        }
        boat.setXRot(20.0f);
        HumanoidRig.LocalRig pitched = HumanoidRig.computeServer(rider);
        Vec3 level = standing.head.center();
        Vec3 tilted = pitched.head.center();
        double expected = level.y * Math.sin(Math.toRadians(20.0));
        if (Math.abs(Math.abs(tilted.z - level.z) - expected) > 0.05 || Math.abs(tilted.x - level.x) > 0.02) {
            return "hull pitch 20 moved the head " + level + " -> " + tilted + "; expected " + expected + " along z";
        }
        return null;
    }

    /**
     * Riverine {@code crew_1} re-declared {@code prone} (no shipped prone seat): rider gets the prone set; rig lies flat
     * (head and feet within 0.3 m height), head ahead of the feet, head centre within 0.2 m of the standing one
     * ({@code (0, 1.75, 0)}: seat eye = feet + 1.62 unchanged).
     */
    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 100)
    public static void aProneRiderLiesFlat(GameTestHelper helper) throws ReflectiveOperationException {
        BlockPos at = helper.absolutePos(new BlockPos(1, 2, 1));
        AbstractVehicle boat = CommonAssetsManager.vehicleDataManager().getVehicleData(BOAT).orElseThrow()
                .construct(helper.getLevel(), new Vec3(at.getX() + 0.5, at.getY(), at.getZ() + 0.5), 0, 0);
        boat.setDisplayId(BOAT);
        helper.getLevel().addFreshEntity(boat);
        AbstractVehicle.Seat seat = boat.seats.stream().filter(s -> s.partUnit.getId().equals("crew_1")).findFirst()
                .orElseThrow();
        Field data = PartUnit.class.getDeclaredField("data");
        data.setAccessible(true);
        data.set(seat.partUnit, new PartUnitData(GsonUtil.GSON.fromJson("{\"id\":\"crew_1\",\"pose\":\"prone\"}",
                PartUnitPojo.class)));
        Player rider = new Player(helper.getLevel(), at, 0, new GameProfile(UUID.randomUUID(), "prone_rider")) {
            @Override
            public boolean isSpectator() {
                return false;
            }

            @Override
            public boolean isCreative() {
                return false;
            }
        };
        rider.moveTo(boat.position());
        try {
            if (!rider.startRiding(boat, true) || !boat.changeSeat(rider, seat.seatIndex)) {
                helper.fail("the test player could not take crew_1");
                return;
            }
            if (!SeatPoses.set("prone").equals(SeatPoses.of(rider))) {
                helper.fail("crew_1 pose set " + SeatPoses.of(rider) + ", expected prone");
                return;
            }
            HumanoidRig.LocalRig rig = HumanoidRig.computeServer(rider);
            double low = 9, back = 9, front = -9;
            StringBuilder parts = new StringBuilder();
            for (HumanoidRig.LocalRig.Slot slot : HumanoidRig.LocalRig.SLOTS) {
                Obb o = slot.get(rig);
                for (int k = 0; k < 8; k++) {
                    Vec3 c = o.center().add(o.axisX().scale((k & 1) == 0 ? -o.half().x : o.half().x))
                            .add(o.axisY().scale((k & 2) == 0 ? -o.half().y : o.half().y))
                            .add(o.axisZ().scale((k & 4) == 0 ? -o.half().z : o.half().z));
                    low = Math.min(low, c.y);
                    back = Math.min(back, c.z);
                    front = Math.max(front, c.z);
                }
                Vec3 c = o.center();
                double bottom = c.y - Math.abs(o.axisX().y) * o.half().x - Math.abs(o.axisY().y) * o.half().y
                        - Math.abs(o.axisZ().y) * o.half().z;
                parts.append(slot).append(String.format(" (%.2f %.2f %.2f) low %.2f; ", c.x, c.y, c.z, bottom));
            }
            Vec3 head = rig.head.center();
            Vec3 feet = rig.rightShin.center().add(rig.leftShin.center()).scale(0.5);
            String msg = String.format("eye-low %.3f eye-back %.3f front-eye %.3f head %s feet %s | %s",
                    1.62 - low, -back, front, head, feet, parts);
            CombinedAssault.LOGGER.info("prone rig: {}", msg);
            helper.assertTrue(Math.abs(head.y - feet.y) < 0.3 && head.z - feet.z > 1.0
                    && head.distanceTo(new Vec3(0, 1.75, 0)) < 0.2, msg);
        } finally {
            rider.stopRiding();
            boat.discard();
        }
        helper.succeed();
    }

    /**
     * M1A2 driver (pose {@code recline}) under the hull liner: rig OBB corners (vehicle frame) below the liner roof,
     * above the hull floor; head centre within 0.2 m of the seat eye.
     */
    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 100)
    public static void aReclinedTankDriverFitsUnderTheHullRoof(GameTestHelper helper) {
        ResourceLocation id = CombinedAssault.modLocation("m1a2");
        BlockPos at = helper.absolutePos(new BlockPos(1, 2, 1));
        AbstractVehicle tank = CommonAssetsManager.vehicleDataManager().getVehicleData(id).orElseThrow()
                .construct(helper.getLevel(), new Vec3(at.getX() + 0.5, at.getY(), at.getZ() + 0.5), 0, 0);
        tank.setDisplayId(id);
        helper.getLevel().addFreshEntity(tank);
        Player rider = new Player(helper.getLevel(), at, 0, new GameProfile(UUID.randomUUID(), "driver")) {
            @Override
            public boolean isSpectator() {
                return false;
            }

            @Override
            public boolean isCreative() {
                return false;
            }
        };
        rider.moveTo(tank.position());
        helper.startSequence().thenIdle(3).thenExecute(() -> {
            try {
                int seat = tank.seats.stream().filter(s -> s.partUnit.getId().equals("seat")).findFirst().orElseThrow().seatIndex;
                SwitchableUnit<?> hatch = (SwitchableUnit<?>) tank.getPartUnit("driver_hatch").orElseThrow();
                hatch.setOn(true);
                for (int t = 0; t < 60; t++) {
                    tank.clipTracks().tick();
                }
                rider.moveTo(hatch.worldPosition(hatch.getPivotOffset()).subtract(0, 1.5, 0));
                if (!tank.board(rider, seat)) {
                    helper.fail("driver could not board");
                    return;
                }
                tank.positionRider(rider);
                rider.setYBodyRot(tank.getYRot());
                HumanoidRig.LocalRig rig = HumanoidRig.computeServer(rider);
                Vec3 eye = tank.seats.get(seat).partUnit.getSeatOffset();
                double top = -9, bottom = 9;
                StringBuilder parts = new StringBuilder();
                for (HumanoidRig.LocalRig.Slot slot : HumanoidRig.LocalRig.SLOTS) {
                    Obb o = slot.get(rig);
                    double lo = 9, hi = -9;
                    for (int k = 0; k < 8; k++) {
                        Vec3 c = o.center().add(o.axisX().scale((k & 1) == 0 ? -o.half().x : o.half().x))
                                .add(o.axisY().scale((k & 2) == 0 ? -o.half().y : o.half().y))
                                .add(o.axisZ().scale((k & 4) == 0 ? -o.half().z : o.half().z));
                        Vec3 v = local(tank, rider, c);
                        lo = Math.min(lo, v.y);
                        hi = Math.max(hi, v.y);
                    }
                    top = Math.max(top, hi);
                    bottom = Math.min(bottom, lo);
                    Vec3 cv = local(tank, rider, o.center());
                    parts.append(slot).append(String.format(" (%.2f %.2f %.2f) y %.2f..%.2f; ", cv.x, cv.y, cv.z, lo, hi));
                }
                Vec3 head = local(tank, rider, rig.head.center());
                String msg = String.format("top %.3f bottom %.3f head %s eye %s | %s", top, bottom, head, eye, parts);
                CombinedAssault.LOGGER.info("recline rig: {}", msg);
                helper.assertTrue(top < 1.30 && bottom > 0.33 && head.distanceTo(eye) < 0.2, msg);
            } finally {
                rider.stopRiding();
                tank.discard();
            }
        }).thenSucceed();
    }

    /** M113 hull belly / roof top / driver hatch lid underside, vehicle frame (staged model). */
    private static final double M113_BELLY = 0.5075;
    private static final double M113_ROOF = 2.1505;
    private static final double M113_DRIVER_LID = 2.2505;

    /**
     * M113 cabin seats (every seat but the turned-out ones): rig OBB corners inside the hull shell (belly .. roof top;
     * driver: hatch lid), head centre within 0.2 m of the seat eye; bench troops face the aisle.
     */
    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 100)
    public static void m113CabinSeatsFitUnderTheRoof(GameTestHelper helper) {
        cabinSeatsFit(helper, "m113", "rear_door", M113_BELLY, part -> part.equals("driver") ? M113_DRIVER_LID : M113_ROOF);
    }

    /** Lined floor / roof / turret roof, vehicle frame. */
    private static final double SEMPLE_FLOOR = 1.045, SEMPLE_ROOF = 2.76, SEMPLE_TURRET = 3.374;

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 100)
    public static void bobSempleCrewFitsInside(GameTestHelper helper) {
        cabinSeatsFit(helper, "bob_semple", "rear_hatch", SEMPLE_FLOOR, part -> part.equals("turret") ? SEMPLE_TURRET : SEMPLE_ROOF);
    }

    /** Floor / underside of the roof lids over the crew / ceiling over the driver, vehicle frame. */
    private static final double M1129_FLOOR = 0.520, M1129_ROOF = 2.162, M1129_DRIVER_ROOF = 1.960;

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 100)
    public static void m1129CrewFitsInside(GameTestHelper helper) {
        cabinSeatsFit(helper, "m1129", "ramp", M1129_FLOOR, part -> part.equals("driver") ? M1129_DRIVER_ROOF : M1129_ROOF);
    }

    /** Floor / lined roof over the seats, vehicle frame. */
    private static final double KA52_FLOOR = 0.750, KA52_ROOF = 2.560;

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 100)
    public static void ka52CrewFitsInside(GameTestHelper helper) {
        cabinSeatsFit(helper, "ka52", "pilot_door", KA52_FLOOR, part -> KA52_ROOF);
    }

    /** Gunner's floor / pilot's, gunner's and cabin's roof over the seats, vehicle frame. */
    private static final double MI24_FLOOR = 0.675, MI24_PILOT_ROOF = 2.850, MI24_GUNNER_ROOF = 2.355, MI24_CABIN_ROOF = 2.680;

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 100)
    public static void mi24CrewFitsInside(GameTestHelper helper) {
        cabinSeatsFit(helper, "mi24", "cabin_door_l", MI24_FLOOR, part -> part.equals("sighting_system") ? MI24_PILOT_ROOF
                : part.equals("seat2") ? MI24_GUNNER_ROOF : MI24_CABIN_ROOF);
    }

    /** Floor / lined roof over the cabin seats / over the outer edge of the pilots' heads, vehicle frame. */
    private static final double MH60L_FLOOR = 0.705, MH60L_ROOF = 2.440, MH60L_COCKPIT_ROOF = 2.354;

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 100)
    public static void mh60lCrewFitsInside(GameTestHelper helper) {
        cabinSeatsFit(helper, "mh60l", "cabin_door_r", MH60L_FLOOR,
                part -> part.equals("sighting_system") || part.equals("seat2") ? MH60L_COCKPIT_ROOF : MH60L_ROOF);
    }

    private static final double W3_FLOOR = 0.780, W3_ROOF = 2.800, W3_COCKPIT_ROOF = 2.635;

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 100)
    public static void w3CrewFitsInside(GameTestHelper helper) {
        cabinSeatsFit(helper, "w3", "cabin_door_r", W3_FLOOR,
                part -> part.equals("sighting_system") || part.equals("nose_gun") ? W3_COCKPIT_ROOF : W3_ROOF);
    }

    private static final double UH1D_FLOOR = 0.520, UH1D_ROOF = 2.200, UH1D_COCKPIT_ROOF = 2.171;

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 100)
    public static void uh1dCrewFitsInside(GameTestHelper helper) {
        cabinSeatsFit(helper, "uh1d", "cabin_door_r", UH1D_FLOOR,
                part -> part.equals("pilot") || part.equals("copilot") ? UH1D_COCKPIT_ROOF : UH1D_ROOF);
    }

    /** Pilot's floor is higher, gunner's floor / roofs over the two heads, vehicle frame. */
    private static final double AH64D_FLOOR = 1.005, AH64D_PILOT_ROOF = 3.095, AH64D_GUNNER_ROOF = 2.755;

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 100)
    public static void ah64dCrewFitsInside(GameTestHelper helper) {
        cabinSeatsFit(helper, "ah64d", "pilot_door", AH64D_FLOOR,
                part -> part.equals("sighting_system") ? AH64D_PILOT_ROOF : AH64D_GUNNER_ROOF);
    }

    /** Hanging feet of the unposed rig pass the floor; the drawn legs end on their contacts. */
    private static final double HUMVEE_RIG_BOTTOM = 0.110, HUMVEE_ROOF = 1.800;

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 100)
    public static void humveeCrewFitsInside(GameTestHelper helper) {
        cabinSeatsFit(helper, "humvee", "door_rl", HUMVEE_RIG_BOTTOM, part -> HUMVEE_ROOF);
    }

    private static final double FENNEK_RIG_BOTTOM = 0.110, FENNEK_LID = 1.812, FENNEK_ROOF = 1.760;

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 100)
    public static void fennekCrewFitsInside(GameTestHelper helper) {
        cabinSeatsFit(helper, "fennek", "door_l", FENNEK_RIG_BOTTOM, part -> part.equals("driver") ? FENNEK_LID : FENNEK_ROOF);
    }

    private static final double BMP2_RIG_BOTTOM = 0.080, BMP2_ROOF = 1.765, BMP2_TURRET_ROOF = 2.212;

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 100)
    public static void bmp2CrewFitsInside(GameTestHelper helper) {
        cabinSeatsFit(helper, "bmp2", "rear_door_l", BMP2_RIG_BOTTOM,
                part -> part.equals("turret") || part.equals("crew") ? BMP2_TURRET_ROOF : BMP2_ROOF);
    }

    private static void cabinSeatsFit(GameTestHelper helper, String vehicle, String entry, double belly, ToDoubleFunction<String> roofOf) {
        ResourceLocation id = CombinedAssault.modLocation(vehicle);
        BlockPos at = helper.absolutePos(new BlockPos(1, 2, 1));
        AbstractVehicle apc = CommonAssetsManager.vehicleDataManager().getVehicleData(id).orElseThrow()
                .construct(helper.getLevel(), new Vec3(at.getX() + 0.5, at.getY(), at.getZ() + 0.5), 0, 0);
        apc.setDisplayId(id);
        helper.getLevel().addFreshEntity(apc);
        Player rider = new Player(helper.getLevel(), at, 0, new GameProfile(UUID.randomUUID(), "troop")) {
            @Override
            public boolean isSpectator() {
                return false;
            }

            @Override
            public boolean isCreative() {
                return false;
            }
        };
        helper.startSequence().thenIdle(3).thenExecute(() -> {
            StringBuilder log = new StringBuilder();
            boolean ok = true;
            try {
                SwitchableUnit<?> door = (SwitchableUnit<?>) apc.getPartUnit(entry).orElseThrow();
                door.setOn(true);
                for (int t = 0; t < 60; t++) {
                    apc.clipTracks().tick();
                }
                for (AbstractVehicle.Seat seat : apc.seats) {
                    String part = seat.partUnit.getId();
                    if (seat.partUnit.hatch() != null || part.equals("mg")) {
                        continue;
                    }
                    rider.moveTo(door.worldPosition(door.getPivotOffset()).subtract(0, 1.5, 0));
                    if (!apc.board(rider, seat.seatIndex)) {
                        log.append(part).append(": not boarded; ");
                        ok = false;
                        continue;
                    }
                    apc.positionRider(rider);
                    seat.partUnit.applySeatRot(rider);
                    HumanoidRig.LocalRig rig = HumanoidRig.computeServer(rider);
                    Vec3 eye = seat.partUnit.getSeatOffset();
                    double top = -9, bottom = 9;
                    for (HumanoidRig.LocalRig.Slot slot : HumanoidRig.LocalRig.SLOTS) {
                        Obb o = slot.get(rig);
                        for (int k = 0; k < 8; k++) {
                            Vec3 c = o.center().add(o.axisX().scale((k & 1) == 0 ? -o.half().x : o.half().x))
                                    .add(o.axisY().scale((k & 2) == 0 ? -o.half().y : o.half().y))
                                    .add(o.axisZ().scale((k & 4) == 0 ? -o.half().z : o.half().z));
                            double y = local(apc, rider, c).y;
                            top = Math.max(top, y);
                            bottom = Math.min(bottom, y);
                        }
                    }
                    Vec3 head = local(apc, rider, rig.head.center());
                    double rot = Math.toRadians(seat.partUnit.getSeatRot() - apc.getYRot());
                    boolean aisle = !part.startsWith("troop_") || -Math.sin(rot) * eye.x < 0;
                    double roof = roofOf.applyAsDouble(part);
                    boolean fits = top < roof - 0.01 && bottom > belly && head.distanceTo(eye) < 0.2 && aisle;
                    log.append(String.format("%s%s top %.3f bottom %.3f head-eye %.3f rot %.0f; ", fits ? "" : "FAIL ",
                            part, top, bottom, head.distanceTo(eye), Math.toDegrees(rot)));
                    ok &= fits;
                    rider.stopRiding();
                }
            } finally {
                apc.discard();
            }
            CombinedAssault.LOGGER.info("{} cabin: {}", vehicle, log);
            helper.assertTrue(ok, log.toString());
        }).thenSucceed();
    }

    /**
     * Shipped hand contacts: Humvee driver wheel grips + lever, M2 kit spade grips onto the roof seat; wrist targets
     * within reach (vanilla arm 0.586 m) of the seat eye's shoulders.
     */
    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 20)
    public static void humveeHandContactsLoadWithinReach(GameTestHelper helper) {
        ModelData model = CommonAssetsManager.modelData(CombinedAssault.modLocation("humvee")).orElseThrow();
        StringBuilder log = new StringBuilder();
        boolean ok = true;
        String[][] want = {{"driver", "right", null, null}, {"driver", "left", null, null},
                {"driver", "right", RiderHand.SHIFT, null}, {"roof_mount", "right", null, "combinedassault:m2"},
                {"roof_mount", "left", null, "combinedassault:m2"}};
        for (String[] w : want) {
            RiderHand found = null;
            for (RiderHand hand : model.hands()) {
                if (!hand.foot() && hand.part().equals(w[0]) && hand.left() == w[1].equals("left")
                        && Objects.equals(hand.action(), w[2]) && Objects.equals(hand.kit(), w[3])) {
                    found = hand;
                }
            }
            if (found == null) {
                ok = false;
                log.append("missing ").append(String.join("/", Arrays.stream(w).map(String::valueOf).toList())).append("; ");
                continue;
            }
            String eyeNode = w[0].equals("driver") ? "socket_seat_driver" : "socket_seat";
            Vector3f eye = null;
            for (ModelMounts.Link link : model.mounts().links()) {
                if (link.name().equals(eyeNode)) {
                    eye = link.origin();
                }
            }
            Vector3f at = model.mounts().links().get(found.node()).origin();
            Vector3f shoulder = new Vector3f(eye).add(found.left() ? 0.3125f : -0.3125f, -0.245f, 0);
            float reach = shoulder.distance(at);
            ok &= reach < 0.586f * 0.97f;
            log.append(String.format("%s %.3f; ", found.name(), reach));
        }
        helper.assertTrue(ok, log.toString());
        helper.succeed();
    }

    /** Vehicle, seat, lying pose, rest limbs (R / L hand, r / l foot), hand reach (m). */
    private static final Object[][] CREW_CONTACTS = {
            {"m983", "seat0", false, "RLrl", 0.568}, {"m983", "seat1", false, "rl", 0.0}, {"m983", "seat2", false, "rl", 0.0},
            {"kamaz4310", "driver", false, "RLrl", 0.568}, {"kamaz4310", "passenger", false, "rl", 0.0},
            {"kamaz_tanker", "driver", false, "RLrl", 0.568}, {"kamaz_tanker", "rear_left", false, "rl", 0.0},
            {"humvee", "driver", false, "RLrl", 0.568}, {"fennek", "driver", false, "RLrl", 0.65}, {"fennek", "commander", false, "RLrl", 0.65}, {"fennek", "gun", false, "RLrl", 0.65},
            {"m1129", "driver", true, "RLrl", 0.60},
            {"m142", "driver", false, "RLrl", 0.568}, {"tunnelbore", "drill", false, "RLrl", 0.60},
            {"centauro", "driver", false, "RLrl", 0.65}, {"centauro", "turret", false, "RLrl", 0.65}, {"centauro", "commander", false, "RLrl", 0.65}, {"su47", "sighting_system", false, "RLrl", 0.65}, {"rafale", "sighting_system", false, "RLrl", 0.65}, {"f16c", "sighting_system", false, "RLrl", 0.65}, {"mig21", "sighting_system", false, "RLrl", 0.65}, {"f5a", "sighting_system", false, "RLrl", 0.65}, {"tornado", "sighting_system", false, "RLrl", 0.65}, {"tornado", "wso", false, "RL", 0.65}, {"a29", "sighting_system", false, "RLrl", 0.65}, {"a29", "wso", false, "RLrl", 0.65}, {"f35a", "sighting_system", false, "RLrl", 0.65}, {"f22a", "sighting_system", false, "RLrl", 0.65}, {"su33", "sighting_system", false, "RLrl", 0.65}, {"av8b", "sighting_system", false, "RLrl", 0.65}, {"a10", "sighting_system", false, "RLrl", 0.65},
            {"ural_4320", "driver", false, "RLrl", 0.568}, {"ural_4320", "passenger", false, "rl", 0.0},
            {"ural_command", "driver", false, "RLrl", 0.568}, {"ural_command", "passenger", false, "rl", 0.0},
            {"ural_command", "operator_l", false, "RLrl", 0.568}, {"ural_command", "operator_r", false, "RLrl", 0.568},
            {"m113", "driver", false, "RLrl", 0.60}, {"m113", "commander", false, "rl", 0.0},
            {"bmp2", "seat", false, "RLrl", 0.568}, {"bmp2", "commander", false, "RLrl", 0.568},
            {"bmp2", "turret", false, "RLrl", 0.568}, {"bmp2", "crew", false, "RLrl", 0.568},
            {"sa8", "driver", false, "RLrl", 0.65}, {"sa8", "commander", false, "RLrl", 0.65}, {"sa8", "turret", false, "RLrl", 0.65}, {"sa8", "radar_operator", false, "RLrl", 0.65},
            {"avenger", "driver", false, "RLrl", 0.568}, {"avenger", "turret", false, "RLrl", 0.65},
            {"btr60", "driver", false, "RLrl", 0.65}, {"btr60", "commander", false, "RLrl", 0.65}, {"btr60", "turret", false, "RLrl", 0.65},
            {"btr60", "bench_1l", false, "rl", 0.0}, {"btr60", "bench_2r", false, "rl", 0.0},
            {"ju87", "pilot", false, "RLrl", 0.65}, {"ju87", "rear_gun", false, "rl", 0.0}, {"p51d", "pilot", false, "RLrl", 0.65},
            {"c47", "pilot", false, "RLrl", 0.60}, {"c47", "copilot", false, "RLrl", 0.60}, {"c47", "troop_0", false, "rl", 0.0}, {"c47", "troop_17", false, "rl", 0.0},
            {"tos1m", "seat", true, "RLrl", 0.65}, {"tos1m", "turret", false, "RLrl", 0.568}, {"tos1m", "commander", false, "RLrl", 0.568},
            {"m1a2", "seat", true, "RLrl", 0.65}, {"m1a2", "turret", false, "RLrl", 0.568},
            {"merkava", "seat", false, "RLrl", 0.568}, {"merkava", "turret", false, "RLrl", 0.63}, {"leopard_2a4", "seat", true, "RLrl", 0.65}, {"leopard_2a4", "turret", false, "RLrl", 0.65}, {"leopard_2a4", "commander", false, "RLrl", 0.65},
            {"pzh_2000", "seat", true, "RLrl", 0.65}, {"pzh_2000", "turret", false, "RLrl", 0.65}, {"pzh_2000", "commander", false, "RLrl", 0.65},
            {"gepard", "seat", true, "RLrl", 0.65}, {"gepard", "turret", false, "RLrl", 0.65},
           
            {"ch47", "pilot", false, "RLrl", 0.568}, {"ch47", "copilot", false, "RLrl", 0.568}, {"mv22", "pilot", false, "RLrl", 0.65}, {"mv22", "copilot", false, "RLrl", 0.65}, {"mv22", "troop_3", false, "rl", 0.0},
            {"ch47", "door_gun_r", false, "rl", 0.0}, {"ch47", "ramp_gun", false, "rl", 0.0}, {"ch47", "troop_7", false, "rl", 0.0},
            {"ah_6", "sighting_system", false, "RLrl", 0.568}, {"ah_6", "seat2", false, "RLrl", 0.568}, {"ah_6", "seat3", false, "rl", 0.0}, {"ah_6", "seat4", false, "rl", 0.0},
            {"ah64d", "sighting_system", false, "RLrl", 0.70}, {"ah64d", "seat2", false, "RLrl", 0.70},
            {"uh1d", "pilot", false, "RLrl", 0.65}, {"uh1d", "copilot", false, "RLrl", 0.65}, {"uh1d", "seat5", false, "rl", 0.0},
            {"riverine", "helm", false, "RLrl", 0.568}, {"riverine", "gun_stern", false, "RLrl", 0.568}, {"riverine", "gun_bow_port", false, "rl", 0.0}, {"riverine", "gun_bow_starboard", false, "rl", 0.0}, {"riverine", "crew_1", false, "rl", 0.0}, {"riverine", "crew_2", false, "rl", 0.0}, {"osa", "helm", false, "RLrl", 0.60}, {"osa", "gun_fwd", false, "RLrl", 0.60}, {"osa", "gun_aft", false, "RLrl", 0.60}, {"visby", "helm", false, "RLrl", 0.60}, {"visby", "officer", false, "RLrl", 0.60}, {"visby", "gun_57mm", false, "RLrl", 0.60}, {"meko_a200", "helm", false, "RLrl", 0.60}, {"meko_a200", "officer", false, "RLrl", 0.60}, {"meko_a200", "main_gun", false, "RLrl", 0.60}, {"narcosub", "helm", false, "RLrl", 0.60}, {"narcosub", "crew_1", false, "rl", 0.0}, {"lcac", "helm", false, "RLrl", 0.60}, {"lcm3", "helm", false, "RLrl", 0.60}, {"lcm3", "gun_l", false, "rl", 0.0}, {"lcm3", "gun_r", false, "rl", 0.0}, {"lcm3", "deckhand_l", false, "rl", 0.0}, {"ghadir", "helm", false, "RLrl", 0.60}, {"ghadir", "commander", false, "RLrl", 0.60}, {"ghadir", "sonar", false, "RLrl", 0.60}, {"ghadir", "diver_1", false, "rl", 0.0}, {"ghadir", "diver_3", false, "rl", 0.0}, {"ghadir", "bridge", false, "rl", 0.0}, {"lcac", "engineer", false, "rl", 0.0}, {"lcac", "navigator", false, "rl", 0.0}, {"lcac", "loadmaster", false, "rl", 0.0}, {"lcac", "troop_0", false, "rl", 0.0},
            {"c5", "pilot", false, "RLrl", 0.568}, {"c5", "copilot", false, "RLrl", 0.568}, {"beaver", "pilot", false, "RLrl", 0.60}, {"beaver", "copilot", false, "rl", 0.0}, {"beaver", "passenger_0", false, "rl", 0.0}, {"be12", "pilot", false, "RLrl", 0.60}, {"be12", "copilot", false, "RLrl", 0.60}, {"be12", "sighting_system", false, "rl", 0.0}, {"be12", "sensor", false, "rl", 0.0}, {"be12", "radio", false, "rl", 0.0}, {"c5", "troop_0", false, "rl", 0.0}, {"c5", "troop_1", false, "rl", 0.0}, {"c5", "troop_2", false, "rl", 0.0}, {"c5", "troop_3", false, "rl", 0.0}, {"b2a", "sighting_system", false, "RLrl", 0.60}, {"b2a", "commander", false, "RLrl", 0.60}, {"tu95ms", "pilot", false, "RLrl", 0.60}, {"tu95ms", "copilot", false, "RLrl", 0.60}, {"tu95ms", "sighting_system", false, "rl", 0.0}, {"tu95ms", "engineer", false, "rl", 0.0}, {"tu95ms", "tail_turret", false, "RLrl", 0.65}, {"c130j", "pilot", false, "RLrl", 0.60}, {"c130j", "copilot", false, "RLrl", 0.60}, {"c130j", "troop_3", false, "rl", 0.0},
            {"toyota_technical", "driver", false, "RLrl", 0.568}, {"toyota_technical_bmp1", "driver", false, "RLrl", 0.568}, {"toyota_technical_bmp1", "turret", false, "RLrl", 0.568},
            {"toyota_land_cruiser_79", "driver", false, "RLrl", 0.568},
            {"flak36", "gun", false, "RLrl", 0.568},
            {"krupp_c34", "gun", false, "RLrl", 0.60},
            {"oto127", "gun", false, "RLrl", 0.60},
            {"t55", "seat", true, "RLrl", 0.65}, {"t55", "turret", false, "RLrl", 0.65}, {"t55", "commander", false, "RLrl", 0.65},
            {"t90", "seat", true, "RLrl", 0.568}, {"t90", "turret", false, "RLrl", 0.63}};

    /** Rest contacts present, once each; soles within a stretched leg (0.885 m) of the hip. */
    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 20)
    public static void crewContactsLoadWithinReach(GameTestHelper helper) {
        StringBuilder log = new StringBuilder();
        for (Object[] row : CREW_CONTACTS) {
            ModelData model = CommonAssetsManager.modelData(CombinedAssault.modLocation((String) row[0])).orElseThrow();
            Vector3f eye = null;
            Quaternionf facing = null;
            for (ModelMounts.Link link : model.mounts().links()) {
                if (link.name().equals("socket_seat_" + row[1])) {
                    eye = link.origin();
                    facing = link.rotation();
                }
            }
            String limbs = (String) row[3];
            for (int i = 0; i < limbs.length(); i++) {
                char limb = limbs.charAt(i);
                boolean foot = Character.isLowerCase(limb);
                boolean left = Character.toLowerCase(limb) == 'l';
                List<RiderHand> found = model.hands().stream().filter(hand -> hand.kit() == null && hand.action() == null
                        && hand.part().equals(row[1]) && hand.foot() == foot && hand.left() == left).toList();
                if (found.size() != 1) {
                    log.append(row[0]).append('/').append(row[1]).append(' ').append(limb).append(": ").append(found.size())
                            .append(" contacts; ");
                    continue;
                }
                float side = left ? 1 : -1;
                boolean lying = (boolean) row[2];
                Vector3f joint = foot ? new Vector3f(0.119f * side, lying ? -0.47f : -0.95f, lying ? 0.70f : 0)
                        : new Vector3f(0.3125f * side, lying ? -0.20f : -0.245f, lying ? 0.08f : 0);
                float reach = joint.rotate(facing).add(eye).distance(model.mounts().links().get(found.getFirst().node()).origin());
                if (reach > (foot ? 0.885 : (double) row[4])) {
                    log.append(String.format("%s/%s %s %.3f m; ", row[0], row[1], limb, reach));
                }
            }
        }
        helper.assertTrue(log.isEmpty(), log.toString());
        helper.succeed();
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 100)
    public static void bothFeetOfADriverRestOnPedals(GameTestHelper helper) {
        StringBuilder log = new StringBuilder();
        int checked = 0;
        for (ResourceLocation id : CommonAssetsManager.vehicleDataManager().getVehicleData().keySet().stream().sorted().toList()) {
            ModelData model = CommonAssetsManager.modelData(id).orElse(null);
            if (model == null || model.mounts().links().stream().noneMatch(SeatPoseGameTest::pedal)) {
                continue;
            }
            checked++;
            AbstractVehicle vehicle = CommonAssetsManager.vehicleDataManager().getVehicleData(id).orElseThrow()
                    .construct(helper.getLevel(), helper.absoluteVec(Vec3.ZERO), 0, 0);
            vehicle.setDisplayId(id);
            vehicle.initData();
            String seat = vehicle.seats.stream().filter(s -> CrewRules.roles(s).contains(CrewRole.DRIVER)).findFirst()
                    .orElseThrow().partUnit.getId();
            for (boolean left : new boolean[]{false, true}) {
                List<RiderHand> rest = model.hands().stream().filter(hand -> hand.foot() && hand.action() == null
                        && hand.part().equals(seat) && hand.left() == left).toList();
                if (rest.size() != 1 || !pedal(model.mounts().links().get(
                        model.mounts().links().get(rest.getFirst().node()).parent()))) {
                    log.append(id).append('/').append(seat).append(left ? " left " : " right ").append(rest).append("; ");
                }
            }
        }
        helper.assertTrue(checked > 0 && log.isEmpty(), checked + " with pedals; " + log);
        helper.succeed();
    }

    private static boolean pedal(ModelMounts.Link link) {
        return link.name().toLowerCase(Locale.ROOT).startsWith("pedal");
    }

    /** Rig-local point (x right, y up, z front, feet origin, body yaw) -> vehicle frame. */
    private static Vec3 local(AbstractVehicle vehicle, Player rider, Vec3 p) {
        double yaw = Math.toRadians(rider.yBodyRot);
        Vec3 w = rider.position().add(-p.x * Math.cos(yaw) - p.z * Math.sin(yaw), p.y, -p.x * Math.sin(yaw) + p.z * Math.cos(yaw));
        Vector3f v = vehicle.rotYXZ().invert().transform(w.subtract(vehicle.position()).toVector3f());
        return new Vec3(v.x, v.y, v.z);
    }
}

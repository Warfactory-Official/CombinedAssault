package com.wf.combinedassault.walker.gametest;

import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.naval.ShipVehicle;
import com.wf.combinedassault.pack.CommonAssetsManager;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.combinedassault.walker.Gait;
import com.wf.combinedassault.walker.LegUnit;
import com.wf.combinedassault.walker.WalkerVehicle;
import com.wf.wflib.physics.api.DeckFrame;
import com.wf.wflib.physics.api.DeckSnapshot;
import com.wf.wflib.testkit.api.ForcedChunks;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.joml.Vector3d;

import java.util.Locale;

@GameTestHolder(CombinedAssault.MOD_ID)
@PrefixGameTestTemplate(false)
public class WalkerDeckGameTest {
    private static final String POOL = "water_pool";
    private static final int SETTLE = 80;
    /** Ship's way, blocks/tick. */
    private static final double WAY = 0.4;

    @GameTest(template = POOL, batch = "walkerDeck1", timeoutTicks = 900)
    public static void aWalkerWalksAShipDeck(GameTestHelper helper) {
        deck(helper, "walker_quad", 0);
    }

    @GameTest(template = POOL, batch = "walkerDeck2", timeoutTicks = 900)
    public static void aBipedWalksAShipDeck(GameTestHelper helper) {
        deck(helper, "walker_biped", 0);
    }

    @GameTest(template = POOL, batch = "walkerDeck3", timeoutTicks = 900)
    public static void aWalkerWalksAShipUnderWay(GameTestHelper helper) {
        deck(helper, "walker_quad", WAY);
    }

    @GameTest(template = POOL, batch = "walkerDeck4", timeoutTicks = 900)
    public static void aBipedWalksAShipUnderWay(GameTestHelper helper) {
        deck(helper, "walker_biped", WAY);
    }

    @GameTest(template = POOL, batch = "walkerDeck5", timeoutTicks = 900)
    public static void aWalkerWalksAShipGoingAstern(GameTestHelper helper) {
        deck(helper, "walker_quad", -WAY);
    }

    @GameTest(template = POOL, batch = "walkerDeck6", timeoutTicks = 900)
    public static void aBipedWalksAShipGoingAstern(GameTestHelper helper) {
        deck(helper, "walker_biped", -WAY);
    }

    private static void deck(GameTestHelper helper, String name, double way) {
        ServerLevel level = helper.getLevel();
        // Stern away from the rows before: water of a taller arena stands over the deck there.
        float yaw = way == 0 ? 180 : 0;
        // Under way: keel above the naval arenas' leftover water (y 36), else the ship pitches 13 deg.
        ShipVehicle ship = (ShipVehicle) add(helper, "nimitz", yaw, helper.absolutePos(new BlockPos(24, way == 0 ? 13 : 120, 24)).getBottomCenter());
        double height = ship.getY();
        if (way != 0) {
            // Clear of the pool: it is too short to sail in.
            helper.onEachTick(() -> {
                ship.setPos(ship.getX(), height, ship.getZ());
                ship.setDeltaMovement(Vec3.ZERO);
            });
        }
        WalkerVehicle[] walker = new WalkerVehicle[1];
        ArmorStand[] driver = new ArmorStand[1];
        Vec3[] from = new Vec3[1];
        Vec3[] stood = new Vec3[4];
        double[] worst = new double[3];
        int[] tick = {0};
        Vec3[] w0 = new Vec3[1];
        helper.startSequence()
                .thenIdle(40)
                .thenExecute(() -> {
                    DeckSnapshot deck = ship.deckSnapshot();
                    float[] boxes = deck.deckBoxes();
                    int widest = 0;
                    for (int i = 1; i < deck.deckCount(); i++) {
                        // Flight deck: topmost of its size; the widest of all is a cabin floor.
                        float over = boxes[i * 6 + 4] - boxes[widest * 6 + 4];
                        boolean wider = area(boxes, i) > area(boxes, widest);
                        widest = area(boxes, i) > 1000 && (over > 0.1f || over > -0.1f && wider) ? i : widest;
                    }
                    int o = widest * 6;
                    Vector3d at = DeckFrame.toWorld(deck.rotation(), deck.pivotX(), deck.pivotY(), deck.pivotZ(),
                            (boxes[o] + boxes[o + 3]) / 2, boxes[o + 4] + 0.3, (boxes[o + 2] + boxes[o + 5]) / 2, new Vector3d());
                    WalkerVehicle w = (WalkerVehicle) add(helper, name, yaw, new Vec3(at.x, at.y, at.z));
                    walker[0] = w;
                    chunks(level, w.blockPosition(), true);
                    w0[0] = w.position();
                    w.toggleEngine(true);
                    driver[0] = new ArmorStand(level, at.x, at.y + 12, at.z);
                    driver[0].setNoGravity(true);
                    level.addFreshEntity(driver[0]);
                    w.operatorChannel.set(driver[0]);
                })
                .thenWaitUntil(() -> helper.assertTrue(walker[0].gait() != null, "walker not ticking yet"))
                .thenIdle(SETTLE)
                .thenExecute(() -> from[0] = local(ship, walker[0].position()))
                .thenExecuteFor(200, () -> {
                    if (way != 0) {
                        ship.setPos(ship.getX(), ship.getY(), ship.getZ() + way);
                        ship.setYRot(ship.getYRot() + 0.05f);
                    }
                    WalkerVehicle w = walker[0];
                    Gait gait = w.gait();
                    if (tick[0] == 60) {
                        worst[2] = local(ship, w.position()).subtract(from[0]).horizontalDistance();
                        w.controlUnit.forward = true;
                    }
                    worst[0] = Math.max(worst[0], Math.max(Math.abs(w.getXRot()), Math.abs(w.getZRot())));
                    for (int i = 0; i < w.getSuspensionUnits().size(); i++) {
                        Vec3 foot = local(ship, new Vec3(gait.footX(i), gait.footY(i), gait.footZ(i)));
                        boolean planted = ((LegUnit) w.getSuspensionUnits().get(i)).planted();
                        if (stood[i] != null && planted) {
                            worst[1] = Math.max(worst[1], foot.distanceTo(stood[i]));
                        }
                        stood[i] = planted ? foot : null;
                    }
                    tick[0]++;
                })
                .thenExecute(() -> {
                    Vec3 went = local(ship, walker[0].position()).subtract(from[0]);
                    String row = name + " way " + way + " went " + at(ship, walker[0], from[0])
                            + " stood off " + round(worst[2]) + " tilt " + round(worst[0]) + " skate " + round(worst[1]);
                    chunks(level, BlockPos.containing(w0[0]), false);
                    driver[0].discard();
                    walker[0].discard();
                    ship.discard();
                    helper.assertTrue(went.horizontalDistance() > 12 && Math.abs(went.y) < 0.5 && worst[0] < 10 && worst[1] < 0.02 && worst[2] < 0.3, row);
                })
                .thenSucceed();
    }

    private static void chunks(ServerLevel level, BlockPos at, boolean on) {
        for (int x = -3; x <= 3; x++) {
            for (int z = -6; z <= 8; z++) {
                ForcedChunks.set(level, (at.getX() >> 4) + x, (at.getZ() >> 4) + z, on);
            }
        }
    }

    private static AbstractVehicle add(GameTestHelper helper, String name, float yaw, Vec3 at) {
        var id = CombinedAssault.modLocation(name);
        AbstractVehicle vehicle = CommonAssetsManager.vehicleDataManager().getVehicleData(id).orElseThrow().construct(helper.getLevel(), at, 0, yaw);
        vehicle.setDisplayId(id);
        helper.getLevel().addFreshEntity(vehicle);
        vehicle.setEnergy(vehicle.energyInfo.capacityUnits());
        return vehicle;
    }

    private static float area(float[] boxes, int i) {
        int o = i * 6;
        return (boxes[o + 3] - boxes[o]) * (boxes[o + 5] - boxes[o + 2]);
    }

    private static Vec3 local(AbstractVehicle ship, Vec3 at) {
        DeckSnapshot deck = ship.deckSnapshot();
        Vector3d v = DeckFrame.toLocal(deck.inverse(), deck.pivotX(), deck.pivotY(), deck.pivotZ(), at.x, at.y, at.z, new Vector3d());
        return new Vec3(v.x, v.y, v.z);
    }

    private static String at(AbstractVehicle ship, AbstractVehicle walker, Vec3 from) {
        Vec3 v = local(ship, walker.position()).subtract(from);
        return round(v.x) + "/" + round(v.y) + "/" + round(v.z);
    }

    private static String round(double v) {
        return String.format(Locale.ROOT, "%.3f", v);
    }
}

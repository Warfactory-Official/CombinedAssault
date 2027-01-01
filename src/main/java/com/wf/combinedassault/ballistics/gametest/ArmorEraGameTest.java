package com.wf.combinedassault.ballistics.gametest;

import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.ballistics.Ballistics;
import com.wf.combinedassault.ballistics.addon.AddonArmorLayer;
import com.wf.combinedassault.ballistics.addon.IntegralEra;
import com.wf.combinedassault.ballistics.gametest.SmallArmsArmorGameTest.Aim;
import com.wf.combinedassault.ballistics.hit.VehicleHits;
import com.wf.combinedassault.pack.CommonAssetsManager;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.combinedassault.vehicle.gametest.TestLanes;
import com.wf.wflib.armor.api.hull.HullProfile;
import com.wf.wflib.armor.api.hull.HullResult;
import com.wf.wflib.armor.api.hull.PlateLayer;
import com.wf.wflib.armor.api.hull.PlateSpec;
import com.wf.wflib.damage.api.Threat;
import com.wf.wflib.damage.api.ThreatKind;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import com.wf.wflib.platform.ids.Ids;

import java.util.ArrayList;
import java.util.HashMap;

/** Integral ERA arrays, fitted here to a T-90 (no shipped vehicle carries any): walked, spent once, saved, stripped by HE. */
@GameTestHolder(CombinedAssault.MOD_ID)
@PrefixGameTestTemplate(false)
public class ArmorEraGameTest {

    private static final String TEMPLATE = "empty";
    private static final String BATCH = "armorera";
    private static final ResourceLocation T90 = CombinedAssault.modLocation("t90");
    private static final ResourceLocation DART_120 = Ids.parse("wflib:120mm/apfsds");
    private static final ResourceLocation HE_120 = Ids.parse("wflib:120mm/he");
    private static final ResourceLocation HE_30 = Ids.parse("wflib:30x173/he");
    private static final String UFP = "ufp";
    private static final int UFP_CELLS = 28;
    /** Past the lanes of {@code WalkGameTest} (20) and {@code BlastArmorGameTest} (30 to 41). */
    private static final int LANE = 50;

    /** Half of it still passes the UFP (~500 mm at 60 deg). */
    private static final Threat JET = new Threat(ThreatKind.HEAT, 85, 1200);
    private static final Threat TANDEM = new Threat(ThreatKind.TANDEM_HEAT, 85, 900);
    private static final Threat ROD = new Threat(ThreatKind.KINETIC, 120, 2000, 1.0f, 90, 1.0f, 0, 0);

    private static void onLane(GameTestHelper helper, int lane, ResourceLocation id, TestLanes.Body body) {
        SmallArmsArmorGameTest.onLane(helper, lane, id, (seq, v) -> body.run(seq.thenExecute(() -> fitArrays(v.get())), v));
    }

    private static void fitArrays(AbstractVehicle vehicle) {
        HullProfile bare = vehicle.armorProfile;
        HullProfile fitted = new HullProfile();
        fitted.front = bare.front;
        fitted.side = bare.side;
        fitted.rear = bare.rear;
        fitted.top = bare.top;
        fitted.bottom = bare.bottom;
        fitted.ce = bare.ce;
        fitted.parts = bare.parts;
        fitted.zones = bare.zones;
        fitted.wearFloor = bare.wearFloor;
        fitted.plates = new HashMap<>(bare.plates);
        fitted.plates.put(UFP, withArray(bare.plates.get(UFP), UFP_CELLS));
        fitted.validate();
        vehicle.armorProfile = fitted;
    }

    private static PlateSpec withArray(PlateSpec bare, int cells) {
        PlateSpec spec = new PlateSpec();
        spec.slope = bare.slope;
        spec.facing = bare.facing;
        spec.curved = bare.curved;
        spec.los = bare.los;
        spec.hull = bare.hull;
        spec.layers = new ArrayList<>(bare.layers);
        spec.layers.addFirst(new PlateLayer(0, null, 0, "combinedassault:kontakt_5", cells));
        return spec;
    }

    /** Shot at {@code aim} {@code incidence} deg off its normal, tilted horizontally, from 3 m. */
    private static Vec3 direction(Aim aim, double incidence) {
        Vec3 tangent = aim.normal().cross(new Vec3(0, 1, 0)).normalize();
        double a = Math.toRadians(incidence);
        return aim.normal().scale(-Math.cos(a)).add(tangent.scale(Math.sin(a))).normalize();
    }

    /** On the UFP by {@code plate}: first thing the shot meets, clear of a brick's edge (half effect there). */
    private static Aim brick(AbstractVehicle v, Aim plate, Vec3 dir) {
        Vec3 across = plate.normal().cross(new Vec3(0, 1, 0)).normalize();
        Vec3 up = across.cross(plate.normal());
        for (int i = -10; i <= 10; i++) {
            for (int j = -10; j <= 10; j++) {
                Vec3 at = plate.point().add(across.scale(i * 0.05)).add(up.scale(j * 0.05));
                VehicleHits.Hit hit = v.hits().surface(at.subtract(dir.scale(3)), at.add(dir.scale(0.1)));
                if (hit != null && UFP.equals(hit.plate()) && hit.point().distanceTo(at) < 0.02
                        && v.armorProfile.plates.get(UFP).eraEdge(v.hits(), hit.node(), hit.point(), hit.normal()) > 0.25f) {
                    return new Aim(at, plate.normal());
                }
            }
        }
        throw new AssertionError("no open brick on " + UFP);
    }

    private static HullResult resolve(AbstractVehicle v, Aim aim, Vec3 dir, Threat threat) {
        HullResult r = Ballistics.blast(v, aim.point().subtract(dir.scale(3)), dir, aim.point(), threat, 100.0f, null);
        if (r == null) {
            throw new AssertionError("no armour answer at " + aim.point());
        }
        return r;
    }

    /** A 60 deg jet gets the full obliquity effect: Kontakt-5 keeps half of it. The spent brick is a hole. */
    @GameTest(template = TEMPLATE, batch = BATCH, timeoutTicks = 300)
    public static void aJetSpendsTheIntegralBrickItHitsAndTheNextOneGoesThroughMore(GameTestHelper helper) {
        onLane(helper, LANE, T90, (seq, v) -> seq.thenExecute(() -> {
            Aim plate = SmallArmsArmorGameTest.aimPlate(helper, v.get(), UFP);
            Vec3 dir = direction(plate, 60);
            Aim aim = brick(v.get(), plate, dir);
            AddonArmorLayer layer = v.get().addonArmor();
            HullResult live = resolve(v.get(), aim, dir, JET);
            helper.assertTrue(live.walk().eraHits().size() == 1 && UFP.equals(live.walk().eraHits().get(0).plate()),
                    "bricks set off by the jet: " + live.walk().eraHits());
            int cell = live.walk().eraHits().get(0).cell();
            helper.assertTrue(layer.arrayLive(UFP, cell), "resolve spent the brick");
            IntegralEra.commit(v.get(), live.walk(), aim.point());
            helper.assertFalse(layer.arrayLive(UFP, cell), "the committed brick is still live");
            helper.assertTrue(layer.arrayLiveCells(UFP, UFP_CELLS) < UFP_CELLS, "no brick spent");
            HullResult hole = resolve(v.get(), aim, dir, JET);
            helper.assertTrue(hole.walk().eraHits().isEmpty(), "the spent brick set off again");
            float gained = hole.interiorPen() - live.interiorPen();
            helper.assertTrue(Math.abs(gained - JET.penetrationMm() / 2) < 5.0f,
                    "behind the hole " + hole.interiorPen() + " vs behind the brick " + live.interiorPen()
                            + ": the brick should have cost half of " + JET.penetrationMm() + " mm, got " + gained);
        }));
    }

    /** Kontakt class: the precursor spends the brick, the main jet passes untouched. */
    @GameTest(template = TEMPLATE, batch = BATCH, timeoutTicks = 300)
    public static void aTandemPrecursorSpendsTheBrickAndTheMainJetIsUncut(GameTestHelper helper) {
        onLane(helper, LANE + 1, T90, (seq, v) -> seq.thenExecute(() -> {
            Aim plate = SmallArmsArmorGameTest.aimPlate(helper, v.get(), UFP);
            Vec3 dir = direction(plate, 60);
            Aim aim = brick(v.get(), plate, dir);
            HullResult live = resolve(v.get(), aim, dir, TANDEM);
            helper.assertTrue(live.walk().eraHits().size() == 1, "the precursor set off " + live.walk().eraHits());
            IntegralEra.commit(v.get(), live.walk(), aim.point());
            HullResult hole = resolve(v.get(), aim, dir, TANDEM);
            helper.assertTrue(Math.abs(hole.interiorPen() - live.interiorPen()) < 0.5f,
                    "tandem behind the brick " + live.interiorPen() + ", behind the hole " + hole.interiorPen());
        }));
    }

    /** Fully live the plate needs 1 / (1 - 0.3) of what the bare one does against a rod at the declared slope. */
    @GameTest(template = TEMPLATE, batch = BATCH, timeoutTicks = 300)
    public static void theKontaktShareLivesInTheBricksNotInTheFace(GameTestHelper helper) {
        onLane(helper, LANE + 2, T90, (seq, v) -> seq.thenExecute(() -> {
            Aim plate = SmallArmsArmorGameTest.aimPlate(helper, v.get(), UFP);
            Vector3f forward = new Quaternionf(v.get().rotYXZ()).transform(new Vector3f(0, 0, -1));
            Vec3 dir = new Vec3(forward.x, forward.y, forward.z);
            Aim aim = brick(v.get(), plate, dir);
            AddonArmorLayer layer = v.get().addonArmor();
            float whole = resolve(v.get(), aim, dir, ROD).walk().needed();
            for (int c = 0; c < UFP_CELLS; c++) {
                layer.spendArrayCell(UFP, c);
            }
            float bare = resolve(v.get(), aim, dir, ROD).walk().needed();
            helper.assertTrue(Math.abs(whole / bare - 1 / 0.7f) < 0.03f,
                    "needed " + whole + " live, " + bare + " bare: ratio " + whole / bare + ", want " + 1 / 0.7f);
            layer.refillArrays();
            helper.assertTrue(layer.arrayLiveCells(UFP, UFP_CELLS) == UFP_CELLS, "refill left spent bricks");
        }));
    }

    /** A real round through the strike event and {@code DamageSystem}: the dart's hit is final, the brick goes once. */
    @GameTest(template = TEMPLATE, batch = BATCH, timeoutTicks = 300)
    public static void aDartOnTheUfpSpendsBricksThroughTheRealStrikePath(GameTestHelper helper) {
        onLane(helper, LANE + 3, T90, (seq, v) -> seq
                .thenExecute(() -> SmallArmsArmorGameTest.firePlate(helper, v.get(), DART_120, UFP))
                .thenIdle(6).thenExecute(() -> {
                    int live = v.get().addonArmor().arrayLiveCells(UFP, UFP_CELLS);
                    helper.assertTrue(live < UFP_CELLS && live >= UFP_CELLS - 9,
                            "the dart left " + live + " of " + UFP_CELLS + " bricks (one + at most 8 neighbours go)");
                    SmallArmsArmorGameTest.expect(helper, v.get(), "overmatch", "penetration", "partial", "absorbed");
                }));
    }

    /** HE strips an array from its type's HE initiation up: 30 mm leaves Kontakt-5 alone, a 120 mm shell takes a brick. */
    @GameTest(template = TEMPLATE, batch = BATCH, timeoutTicks = 400)
    public static void aBigHeShellStripsAnIntegralBrickAndAnAutocannonShellDoesNot(GameTestHelper helper) {
        onLane(helper, LANE + 4, T90, (seq, v) -> seq
                .thenExecute(() -> SmallArmsArmorGameTest.firePlate(helper, v.get(), HE_30, UFP))
                .thenIdle(8).thenExecute(() -> helper.assertTrue(
                        v.get().addonArmor().arrayLiveCells(UFP, UFP_CELLS) == UFP_CELLS,
                        "30 mm HE set off a Kontakt-5 brick"))
                .thenExecute(() -> SmallArmsArmorGameTest.firePlate(helper, v.get(), HE_120, UFP))
                .thenIdle(8).thenExecute(() -> helper.assertTrue(
                        v.get().addonArmor().arrayLiveCells(UFP, UFP_CELLS) < UFP_CELLS,
                        "120 mm HE left every brick live")));
    }

    /** Spent bricks are saved with the vehicle and ride the sync tag. */
    @GameTest(template = TEMPLATE, batch = BATCH, timeoutTicks = 300)
    public static void spentIntegralBricksSurviveSaveAndLoad(GameTestHelper helper) {
        onLane(helper, LANE + 5, T90, (seq, v) -> seq.thenExecute(() -> {
            AbstractVehicle vehicle = v.get();
            vehicle.addonArmor().markClean();
            vehicle.addonArmor().spendArrayCell(UFP, 3);
            vehicle.addonArmor().spendArrayCell("turret_front", 1);
            helper.assertTrue(vehicle.addonArmor().isDirty(), "a spent brick did not mark the layer for sync");
            CompoundTag saved = vehicle.saveWithoutId(new CompoundTag());
            AbstractVehicle copy = CommonAssetsManager.vehicleDataManager().getVehicleData(T90).orElseThrow()
                    .construct(vehicle.level(), vehicle.position(), 0, 0);
            copy.load(saved);
            helper.assertTrue(!copy.addonArmor().arrayLive(UFP, 3) && !copy.addonArmor().arrayLive("turret_front", 1)
                            && copy.addonArmor().arrayLive(UFP, 4),
                    "reloaded vehicle bricks: ufp live 3/4 = " + copy.addonArmor().arrayLive(UFP, 3) + "/"
                            + copy.addonArmor().arrayLive(UFP, 4));
            AbstractVehicle synced = CommonAssetsManager.vehicleDataManager().getVehicleData(T90).orElseThrow()
                    .construct(vehicle.level(), vehicle.position(), 0, 0);
            synced.addonArmor().load(vehicle.addonArmor().save());
            helper.assertTrue(!synced.addonArmor().arrayLive(UFP, 3), "the sync tag lost the spent brick");
        }));
    }
}

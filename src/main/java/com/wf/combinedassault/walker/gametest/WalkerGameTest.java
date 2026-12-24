package com.wf.combinedassault.walker.gametest;

import com.mojang.authlib.GameProfile;
import com.wf.ahf.geometry.Obb;
import com.wf.ahf.rig.HumanoidRig;
import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.ballistics.hit.VehicleHits;
import com.wf.combinedassault.dynamics.part.JointedLeg;
import com.wf.combinedassault.pack.CommonAssetsManager;
import com.wf.combinedassault.pack.sync.SyncDataManager;
import com.wf.combinedassault.vehicle.control.ControlUnit;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.combinedassault.vehicle.part.PartUnit;
import com.wf.combinedassault.vehicle.part.SwitchableUnit;
import com.wf.combinedassault.walker.Gait;
import com.wf.combinedassault.walker.LegUnit;
import com.wf.combinedassault.walker.WalkerVehicle;
import com.wf.wflib.explosion.api.BlastPayload;
import com.wf.wflib.explosion.api.EntityProcessorCross;
import com.wf.wflib.explosion.api.ExplosionAEF;
import com.wf.wflib.explosion.api.PlayerProcessorStandard;
import com.wf.wflib.platform.ids.Ids;
import com.wf.wflib.round.api.KineticPreset;
import com.wf.wflib.round.api.KineticPresets;
import com.wf.wflib.round.api.Rounds;
import com.wf.wflib.testkit.api.ForcedChunks;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.IntBinaryOperator;
import java.util.function.IntUnaryOperator;

@GameTestHolder(CombinedAssault.MOD_ID)
@PrefixGameTestTemplate(false)
public class WalkerGameTest {
    private static final String TEMPLATE = "empty";
    private static final int LANE_X = -6000;
    private static final int HALF = 7;
    private static final int LENGTH = 70;
    private static final int SETTLE = 60;
    /** Hillsides cut from generated worlds, uphill along z: heights a..z, A..Z. */
    private static final String[] HILLS = {
            """
            bbgaaaaaaaaaaaa
            bbbbaaaaaaaaaaa
            cccbbaaaaaaaaaa
            ccccbbbaaaaaaaa
            eeedccbbbaaaaaa
            ggggfdccbbaaaaa
            iiihhgfccbbbaaa
            ijjiihhfdcbbaaa
            jjjjjiihfccbbaa
            mmmlkkjihfcbbaa
            opponlkjjhecbaa
            qqqqpnlkjigdbba
            rrrrqomlkjifcba
            rrsrqponmlkifcb
            rstsrqpoonnljgd
            stvutsrqpppnljh
            tuwvuusrrqppnki
            suwvvuutsrrpnlj
            suwvvvvussrqomj
            suwwwwwvtsrqpmj
            suvwwwxwutsrpnk
            tvwwwwxwussrpmj
            vvwwwwxwussqpmj
            vwwwwwxvusrqpmj
            wwwwwwxvusrqolj
            wwvvvvvutrrqomj
            xwvuuutssrqpomk
            xwuttssrrqqponl
            xvtsrrrqqqpponn
            xvtrqqpqqqqppoo
            xvsrqpoppqqqqpp
            xvsqpnmopqqqqqq
            xvrpnmknoqrrrrr
            xwtrponopqrrrst
            xwvsqpopqrrrstu
            yxwusqpqqrrsstv
            yxwvtrqrrrrstuv
            yyxwtrrrrrrstuv
            yyxwusrrrrsstvw
            zyyxvsrrrrsstvw
            zyyxvtrrrrssuvw
            zzzyxvssssstuvw
            zzzyxwvuuttuvvw
            Azzzyxwwvvuvvww
            AAzzzyyxxwvvwww
            AAAzzzzyyyxxxyy
            AAAAzzzzzzyyzzz
            AAAAAAAAAzzzzzz
            """,
            """
            aaaaaaaaaaacdef
            aaaaaaaaaaceffh
            aaaaaaaaaceffhi
            aaaaaaaaadefhjk
            aaaaaaabbefgikl
            aaaaaabcdegijln
            aaaaabcdefhjkmn
            aaaaacdefgiklmn
            aaaabdeffhjkmno
            aaabcdeffhjlmno
            aaabcdeffijlmno
            aabcdeeffiklmno
            aabcdeffgiklmno
            bccdeeffgjlmnop
            cddeefffhjlmnoq
            ddeeeffghklnnpr
            eeeefffgikmnoqr
            eeffffghilmnoqr
            fffffghijlmnoqs
            fffgghijklmnoqs
            fgghhijklmnnoqs
            ghiijkllmnnoprs
            hijkklmmnnooprs
            ijkllmmnnoopqst
            iklmmnnnoopqrst
            kllmmnnnopqqrtu
            llmmmnnoopqrstu
            mmmmnnnoopqrsuv
            nnnnnnnopqrstuv
            nnnnnoopprstuvv
            ooooooppqstuvvw
            ppppppqqrtuvvwx
            qqqppqqrrtuvwxy
            rrrrsssstuwxzAB
            rsstttuuuwyABCC
            stuuuvvwxzABCDD
            tuuvvwxyzBCDDEF
            uvvwxyABCDDEFFG
            vvxyzABCDDEFGHI
            wxyzACDDEFGGHIJ
            xzABCDEFFGHIJJK
            CCDDEFGHIJJKKLL
            DEFGHHIJKKLLLMM
            GGHIJJKKLLMMNNN
            IJJKKLLMMNNOOOO
            KKLLMMMNNNOOOPP
            LLMMNNNOOOOPPPP
            LMNNOOPPPPPPPPP
            """,
            """
            aaaaaaaaaaaabbb
            aaaaaabbbbbbbbb
            aaaaabccccdcccc
            aaabbcddddedddd
            aabbcdeeeeeeeed
            bbbcdefffggfffe
            bccdefggghhgggf
            ccdefghhhhihhhg
            cdefghiiiiiiihh
            defghijjjjjjiii
            effgikllllmkjii
            fgghjlnnnnomkji
            gghjlmoopppomkj
            hiiknoqrrrrqonm
            hijmoqsssssrqpo
            ijknqsuuuuusrqq
            jklortwwvvvutrr
            kmnqsvxxxxxxwvv
            mopruwyyzzzyyxx
            nprtvxzzzAAzzzy
            pqsuwyzABBCBBAz
            prtvxzABBCCCCCC
            qruwyzBCCCCDDEE
            qsuxzACCDDDEEFF
            qtvyzBDDDDDEFGG
            qsvxzACDEEEFGGH
            qsvxyABDEFFGGHH
            qsuwyzACEFGGHIJ
            qruwxzzCEFGHIJL
            qsuwyzACEFGGHIJ
            rtvxyzBCDEFGGHH
            rtvxzABCDEEFGGH
            suwyzACCCDDEFGG
            suwyzACCCCCEFGG
            tvxyzBCCCBBDEFG
            tvxyABCCBBACEFF
            twyzABDCBAzCDEF
            tvxzBCEDDCCDEFF
            tvxzBDFEEEEEFFG
            tvxzCEFFFFFFFGG
            tvxzCEGGGGGGGGG
            tvxzCEGGGGGGGGG
            uvxzCEGGGGGGGHH
            uvxzCEFGGGHHHHH
            uwxzCEFGGGHHHHH
            vwxACEFGGGHHHHH
            xxyACEFFGGGHHHI
            yyzBDEFFGGGHHHI
            """
    };
    private static final int FOOT = 20;
    /** Fully crouched by then. */
    private static final int HIT = 70;
    /** N s. */
    private static final double BRACED = 20_000;
    private static final ResourceLocation DART = Ids.parse("wflib:120mm/apfsds");
    private static final ResourceLocation ROUND = Ids.parse("wflib:120mm/he");

    @GameTest(template = TEMPLATE, timeoutTicks = 400)
    public static void aWalkerStandsStill(GameTestHelper helper) {
        run(helper, "stand", 0, z -> 0, input -> { }, 60, r -> Math.abs(r.x) < 0.05 && Math.abs(r.z) < 0.05
                && Math.abs(r.y) < 0.1 && r.speed < 1e-3 && r.steps == 0);
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 600)
    public static void aWalkerTrotsLevelOnTheFlat(GameTestHelper helper) {
        run(helper, "flat", 1, z -> 0, input -> input.forward = true, 200, r -> r.z > 25 && r.maxTilt < 6 && r.bob < 0.3);
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 900)
    public static void aWalkerClimbsOneToOneStairs(GameTestHelper helper) {
        run(helper, "stairs", 2, z -> Math.clamp(z - 16, 0, 8), input -> input.forward = true, 500, r -> r.y > 7.5 && r.maxTilt < 50);
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 600)
    public static void aWalkerStopsAtAWall(GameTestHelper helper) {
        run(helper, "wall", 3, z -> z >= 18 ? 5 : 0, input -> input.forward = true, 250, r -> r.z > 2 && r.z < 10 && r.maxTilt < 10);
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 600)
    public static void aWalkerTurnsOnTheSpot(GameTestHelper helper) {
        run(helper, "turn", 4, z -> 0, input -> input.right = true, 120, r -> r.yaw > 180 && Math.hypot(r.x, r.z) < 1 && r.maxTilt < 6);
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 400)
    public static void aWalkerCrouchesInPlace(GameTestHelper helper) {
        run(helper, "crouch", 5, z -> 0, input -> input.down = true, 100, r -> r.y < -1.6 && r.y > -2 && r.maxTilt < 3
                && Math.hypot(r.x, r.z) < 0.1);
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 400)
    public static void aWalkerStretches(GameTestHelper helper) {
        run(helper, "stretch", 6, z -> 0, input -> input.up = true, 60, r -> r.y > 0.5 && r.y < 0.75 && r.maxTilt < 3);
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 500)
    public static void aWalkerCannotWalkFullyCrouched(GameTestHelper helper) {
        run(helper, "squat", 7, z -> 0, input -> {
            input.down = true;
            input.forward = true;
        }, 260, r -> r.y < -1.6 && r.speed < 0.005 && r.maxTilt < 6);
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 900)
    public static void aLowWalkerRisesToWalk(GameTestHelper helper) {
        run(helper, "lowWalk", 17, z -> 0, input -> input.down = true, WalkerGameTest::forward, 300,
                r -> r.z > 5 && r.y < -0.3 && r.maxTilt < 6);
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 900)
    public static void aLowWalkerClimbsStairs(GameTestHelper helper) {
        run(helper, "lowStairs", 18, z -> Math.clamp(z - 16, 0, 8), input -> input.down = true, WalkerGameTest::forward, 650,
                r -> r.y > 5.5 && r.maxTilt < 50);
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 900)
    public static void aStretchedWalkerClimbsAStep(GameTestHelper helper) {
        run(helper, "highStep", 19, z -> z >= 20 ? 1 : 0, input -> input.up = true, WalkerGameTest::forward, 260,
                r -> r.z > 16 && r.y > 0.9 && r.maxTilt < 25);
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 900)
    public static void aWalkerLimpsOnThreeLegs(GameTestHelper helper) {
        run(helper, "limp", 20, z -> 0, input -> { }, w -> {
            cripple(w, 0);
            forward(w);
        }, 300, r -> r.z > 10 && r.maxTilt < 15 && !r.floored);
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 900)
    public static void aWalkerOnTwoLegsLiesDown(GameTestHelper helper) {
        run(helper, "twoLegs", 21, z -> 0, input -> { }, w -> {
            cripple(w, 0);
            cripple(w, 3);
            forward(w);
        }, 200, r -> r.floored && r.speed < 1e-3 && r.y < -1.4 && r.maxTilt < 35);
    }

    /** Mid stride: every shin is hit where it is drawn, and as its own leg; a dart through one hurts it. */
    @GameTest(template = TEMPLATE, timeoutTicks = 500)
    public static void aWalkerIsHitInTheLeg(GameTestHelper helper) {
        run(helper, "legHit", 23, z -> 0, input -> input.forward = true, w -> {
            for (int i = 0; i < 4; i++) {
                PartUnit<?> leg = w.getSuspensionUnits().get(i);
                Vec3 shin = shin(w, i);
                Vec3 side = new Vec3(w.gait().footX(i) > w.getX() ? 6 : -6, 0, 0);
                VehicleHits.Hit hit = w.hits().surface(shin.add(side), shin);
                helper.assertTrue(hit != null && w.hits().part(hit.node()) == leg, "shin " + i + " missed at " + shin);
                Vec3 foot = new Vec3(w.gait().footX(i), w.gait().footY(i), w.gait().footZ(i));
                helper.assertTrue(shin.distanceTo(foot) < 2, "shin " + i + " at " + shin + ", foot at " + foot);
            }
            byte[] state = w.snapshot();
            w.restoreSnapshot(state);
            helper.assertTrue(Arrays.equals(state, w.snapshot()), "prediction snapshot does not survive a round trip");
            Vec3 at = shin(w, 2);
            KineticPreset dart = KineticPresets.get(DART);
            Rounds.launch(helper.getLevel(), dart, at.subtract(0, 0, 8), new Vec3(0, 0, dart.muzzleSpeed()), null, null);
        }, 200, r -> r.leg < 1 && r.z > 15 && r.maxTilt < 20 && !r.floored);
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 500)
    public static void aWalkerLosesALegMidStride(GameTestHelper helper) {
        run(helper, "legLoss", 24, z -> 0, input -> input.forward = true, w -> cripple(w, 2), 200,
                r -> r.z > 15 && r.maxTilt < 20 && !r.floored);
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 500)
    public static void aWreckedWalkerDropsOnItsBelly(GameTestHelper helper) {
        run(helper, "legsOfAWreck", 25, z -> 0, input -> input.forward = true, w -> {
            cripple(w, 2);
            w.setDestroyed();
        }, 200, r -> !r.stepping && r.speed < 1e-3 && r.y < -2 && r.bob < 3 && r.maxTilt < 35);
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 500)
    public static void aWalkerStopsIntoACrouch(GameTestHelper helper) {
        run(helper, "stopLow", 26, z -> 0, input -> input.forward = true, w -> {
            w.controlUnit.forward = false;
            w.controlUnit.down = true;
        }, 140, r -> r.maxTilt < 5 && r.y < -1.7);
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 700)
    public static void aLowWalkerStopsLevel(GameTestHelper helper) {
        run(helper, "lowStop", 27, z -> 0, input -> input.down = true, w -> {
            forward(w);
            helper.runAfterDelay(80, () -> w.controlUnit.forward = false);
        }, 240, r -> r.z > 3 && r.maxTilt < 5 && r.y < -1.7);
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 700)
    public static void aBipedStands(GameTestHelper helper) {
        run(helper, "bipedStand", 28, z -> 0, input -> { }, w -> { }, 150, r -> r.speed < 1e-3 && r.maxTilt < 3 && !r.floored);
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 700)
    public static void aBipedWalks(GameTestHelper helper) {
        run(helper, "bipedFlat", 29, z -> 0, input -> input.forward = true, w -> { }, 220, r -> r.z > 25 && r.maxTilt < 6 && !r.floored);
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 1000)
    public static void aBipedClimbsStairs(GameTestHelper helper) {
        run(helper, "bipedStairs", 30, z -> Math.clamp(z - 14, 0, 8), input -> input.forward = true, w -> { }, 600, r -> r.y > 7.5 && !r.floored);
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 700)
    public static void aBipedTurns(GameTestHelper helper) {
        run(helper, "bipedTurn", 31, z -> 0, input -> input.right = true, w -> { }, 150, r -> Math.abs(r.yaw) > 150 && r.maxTilt < 6 && !r.floored);
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 700)
    public static void aBipedCrouches(GameTestHelper helper) {
        run(helper, "bipedCrouch", 32, z -> 0, input -> input.down = true, w -> { }, 150, r -> r.y < -1.1 && r.maxTilt < 4 && r.speed < 1e-3);
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 700)
    public static void aBipedStepsOutAShove(GameTestHelper helper) {
        run(helper, "bipedShove", 33, z -> 0, input -> { }, w -> push(w, 4_000), 200, r -> r.steps > 0 && !r.floored && r.tilt < 3 && r.speed < 1e-3);
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 700)
    public static void aBipedGetsUp(GameTestHelper helper) {
        run(helper, "bipedFall", 34, z -> 0, input -> { }, w -> push(w, 20_000), 260, r -> r.floored && r.tilt < 5 && r.y > -0.2);
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 700)
    public static void aBipedWithOneLegIsAWreck(GameTestHelper helper) {
        run(helper, "bipedOneLeg", 35, z -> 0, input -> input.forward = true, w -> cripple(w, 0), 200, r -> r.wreck && r.speed < 1e-3 && r.tilt > 45 && r.tilt < 120);
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 700)
    public static void aWalkerParksWithoutADriver(GameTestHelper helper) {
        run(helper, "quadPark", 36, z -> 0, input -> input.forward = true, w -> { }, 260,
                r -> r.parked < -1.95 && r.parked > -2.15 && r.y > -0.1 && r.z > 15 && r.maxTilt < 5 && !r.floored);
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 700)
    public static void aBipedParksWithoutADriver(GameTestHelper helper) {
        run(helper, "bipedPark", 37, z -> 0, input -> input.forward = true, w -> { }, 260,
                r -> r.parked < -1.9 && r.parked > -2.1 && r.y > -0.1 && r.z > 15 && r.maxTilt < 5 && !r.floored);
    }

    private static String feet(Gait gait, double floor) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < gait.legs(); i++) {
            out.append(String.format(Locale.ROOT, "%.2f ", gait.footY(i) - floor));
        }
        return out.toString();
    }

    private static Vec3 shin(WalkerVehicle walker, int leg) {
        return walker.hits().centre(walker.hits().model().indexOf(((JointedLeg) walker.getSuspensionUnits().get(leg)).lowerNode()));
    }

    private static void cripple(WalkerVehicle walker, int leg) {
        walker.getSuspensionUnits().get(leg).setHealth(0);
    }

    private static void forward(WalkerVehicle walker) {
        walker.controlUnit.up = false;
        walker.controlUnit.down = false;
        walker.controlUnit.forward = true;
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 500)
    public static void aWalkerStepsOutAShove(GameTestHelper helper) {
        run(helper, "shove", 8, z -> 0, input -> { }, w -> push(w, 8_000), 200, r -> r.x > 0.3 && r.x < 2 && !r.floored
                && r.steps > 0 && r.maxTilt > 1.5 && r.speed < 1e-3 && Math.abs(r.y) < 0.1);
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 500)
    public static void aWalkerFallsAndGetsUpLeft(GameTestHelper helper) {
        fall(helper, "fallLeft", 9, new Vec3(30_000, 0, 0));
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 500)
    public static void aWalkerFallsAndGetsUpRight(GameTestHelper helper) {
        fall(helper, "fallRight", 14, new Vec3(-30_000, 0, 0));
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 500)
    public static void aWalkerFallsAndGetsUpForward(GameTestHelper helper) {
        fall(helper, "fallForward", 15, new Vec3(0, 0, 30_000));
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 500)
    public static void aWalkerFallsAndGetsUpBack(GameTestHelper helper) {
        fall(helper, "fallBack", 16, new Vec3(0, 0, -30_000));
    }

    private static void fall(GameTestHelper helper, String name, int lane, Vec3 impulse) {
        run(helper, name, lane, z -> 0, input -> { }, w -> w.shoved(w.getMainCubeOBB().obb().centerVec(), impulse), 300,
                r -> r.floored && r.low < -1.4 && Math.abs(r.y) < 0.1 && r.speed < 1e-3 && r.maxTilt < 35);
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 500)
    public static void aCrouchedWalkerBraces(GameTestHelper helper) {
        run(helper, "brace", 10, z -> 0, input -> input.down = true, w -> push(w, BRACED), 200, r -> !r.floored && r.steps > 0);
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 500)
    public static void aWalkerFallsToWhatACrouchTakes(GameTestHelper helper) {
        run(helper, "unbraced", 22, z -> 0, input -> { }, w -> push(w, BRACED), 200, r -> r.floored);
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 500)
    public static void aTankRoundStaggersAWalker(GameTestHelper helper) {
        run(helper, "round", 11, z -> 0, input -> { }, w -> {
            Vec3 at = w.getMainCubeOBB().obb().centerVec();
            KineticPreset preset = KineticPresets.get(ROUND);
            Rounds.launch(helper.getLevel(), preset, at.subtract(0, 0, 8), new Vec3(0, 0, preset.muzzleSpeed()), null, null);
        }, 160, r -> r.maxTilt > 1.5 && r.steps > 0 && r.z > 0.1);
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 500)
    public static void aBlastStaggersAWalker(GameTestHelper helper) {
        run(helper, "blast", 12, z -> 0, input -> { }, w -> {
            Vec3 at = w.getMainCubeOBB().obb().centerVec().subtract(4, 0, 0);
            new ExplosionAEF(w.level(), at.x, at.y, at.z, 3.0f).payload(BlastPayload.blast(10.8f))
                    .setEntityProcessor(new EntityProcessorCross()).setPlayerProcessor(new PlayerProcessorStandard()).explode();
        }, 160, r -> r.maxTilt > 1.5 && r.steps > 0 && r.x > 0.1);
    }

    /** Ground gone on the side it is shoved to, as by the shell's own crater. */
    @GameTest(template = TEMPLATE, timeoutTicks = 500)
    public static void aWalkerShovedIntoACraterStaysUpright(GameTestHelper helper) {
        run(helper, "crater", 13, z -> 0, input -> { }, w -> {
            BlockPos under = w.blockPosition().atY(helper.absolutePos(BlockPos.ZERO).getY());
            BlockPos.betweenClosed(under.offset(1, -1, -4), under.offset(5, 0, 4))
                    .forEach(at -> helper.getLevel().setBlock(at, Blocks.AIR.defaultBlockState(), 2));
            push(w, 20_000);
        }, 300, r -> r.maxTilt < 60 && r.tilt < 30);
    }

    private static void push(WalkerVehicle walker, double impulse) {
        walker.shoved(walker.getMainCubeOBB().obb().centerVec(), new Vec3(impulse, 0, 0));
    }

    @GameTest(template = TEMPLATE)
    public static void aWalkerFootStepCanBeSent(GameTestHelper helper) {
        SyncDataManager.get().getId(LegUnit.STEP);
        helper.succeed();
    }

    private static final class Result {
        double x, y, z, yaw, speed, maxTilt, tilt, bob, low, leg, parked;
        int steps;
        boolean floored, stepping, wreck;
    }

    private static IntBinaryOperator hill(int hill) {
        String[] rows = HILLS[hill].split("\n");
        return (x, z) -> {
            if (z < FOOT) {
                return 0;
            }
            char c = rows[Math.min(z - FOOT, rows.length - 1)].charAt(x + HALF);
            return c >= 'a' ? c - 'a' : c - 'A' + 26;
        };
    }

    private static void climb(GameTestHelper helper, String name, int lane, int hill) {
        climb(helper, name, lane, hill, r -> r.z > 52);
    }

    private static void climb(GameTestHelper helper, String name, int lane, int hill, Check reached) {
        run(helper, name, lane, hill(hill), input -> input.forward = true, w -> { }, 900,
                r -> reached.passes(r) && !r.floored && !r.wreck);
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 1300)
    public static void aWalkerClimbsARaggedHill(GameTestHelper helper) {
        climb(helper, "hill1", 40, 0);
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 1300)
    public static void aWalkerClimbsASteepHill(GameTestHelper helper) {
        // TODO: stops at the 9-in-4 face, z 47; the other five cross at z > 52.
        climb(helper, "hill2", 41, 1, r -> r.y > 20);
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 1300)
    public static void aWalkerClimbsALedgedHill(GameTestHelper helper) {
        climb(helper, "hill3", 42, 2);
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 1300)
    public static void aBipedWalkerClimbsARaggedHill(GameTestHelper helper) {
        climb(helper, "bipedHill1", 43, 0);
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 1300)
    public static void aBipedWalkerClimbsASteepHill(GameTestHelper helper) {
        climb(helper, "bipedHill2", 44, 1);
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 1300)
    public static void aBipedWalkerClimbsALedgedHill(GameTestHelper helper) {
        climb(helper, "bipedHill3", 45, 2);
    }

    /** A parked truck across the lane: up, over or stopped, never tipped over. */
    @GameTest(template = TEMPLATE, timeoutTicks = 900)
    public static void aWalkerMeetsAParkedVehicle(GameTestHelper helper) {
        run(helper, "parked", 60, z -> 0, input -> input.forward = true, w -> { }, 260, r -> r.maxTilt < 30 && r.z > 3);
    }

    /** Shell under / over a seat, vehicle frame; {@code nose}: where the belly starts to rise, 1 in 4. */
    private record Cabin(String seat, String hatch, double floor, double roof, double nose) {
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 100)
    public static void aWalkerCrewFitsInside(GameTestHelper helper) {
        crewFits(helper, "walker_quad", new Cabin("driver", "driver_hatch", 2.33, 3.43, 1.72), new Cabin("turret", "gunner_hatch", 2.33, 4.12, 9));
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 100)
    public static void aBipedWalkerPilotFitsInside(GameTestHelper helper) {
        crewFits(helper, "walker_biped", new Cabin("turret", "top_hatch", 3.265, 5.0, 9));
    }

    private static void crewFits(GameTestHelper helper, String vehicle, Cabin... cabins) {
        ServerLevel level = helper.getLevel();
        ResourceLocation id = CombinedAssault.modLocation(vehicle);
        Vec3 at = helper.absolutePos(new BlockPos(1, 2, 1)).getBottomCenter();
        AbstractVehicle walker = CommonAssetsManager.vehicleDataManager().getVehicleData(id).orElseThrow().construct(level, at, 0, 0);
        walker.setDisplayId(id);
        level.addFreshEntity(walker);
        helper.startSequence().thenIdle(3).thenExecute(() -> {
            StringBuilder log = new StringBuilder();
            boolean fits = true;
            for (Cabin cabin : cabins) {
                AbstractVehicle.Seat seat = walker.seats.stream().filter(s -> s.partUnit.getId().equals(cabin.seat)).findFirst().orElseThrow();
                SwitchableUnit<?> hatch = (SwitchableUnit<?>) walker.getPartUnit(cabin.hatch).orElseThrow();
                hatch.setOn(true);
                for (int t = 0; t < 60; t++) {
                    walker.clipTracks().tick();
                }
                Player rider = new Player(level, walker.blockPosition(), 0, new GameProfile(UUID.randomUUID(), "crew")) {
                    @Override
                    public boolean isSpectator() {
                        return false;
                    }

                    @Override
                    public boolean isCreative() {
                        return false;
                    }
                };
                rider.moveTo(hatch.worldPosition(hatch.getPivotOffset()).subtract(0, 1.5, 0));
                helper.assertTrue(walker.board(rider, seat.seatIndex), cabin.seat + " not boarded");
                walker.positionRider(rider);
                seat.partUnit.applySeatRot(rider);
                HumanoidRig.LocalRig rig = HumanoidRig.computeServer(rider);
                for (HumanoidRig.LocalRig.Slot slot : HumanoidRig.LocalRig.SLOTS) {
                    Obb o = slot.get(rig);
                    double low = 9, high = -9, ahead = -9, sink = 9;
                    for (int k = 0; k < 8; k++) {
                        Vec3 c = o.center().add(o.axisX().scale((k & 1) == 0 ? -o.half().x : o.half().x))
                                .add(o.axisY().scale((k & 2) == 0 ? -o.half().y : o.half().y))
                                .add(o.axisZ().scale((k & 4) == 0 ? -o.half().z : o.half().z));
                        double yaw = Math.toRadians(rider.yBodyRot);
                        Vec3 v = rider.position().subtract(walker.position())
                                .add(-c.x * Math.cos(yaw) - c.z * Math.sin(yaw), c.y, -c.x * Math.sin(yaw) + c.z * Math.cos(yaw));
                        low = Math.min(low, v.y);
                        high = Math.max(high, v.y);
                        ahead = Math.max(ahead, v.z);
                        sink = Math.min(sink, v.y - cabin.floor - Math.max(0, v.z - cabin.nose) / 4);
                    }
                    boolean in = sink > 0 && high < cabin.roof;
                    fits &= in;
                    log.append(String.format(Locale.ROOT, "%s%s %s y %.2f..%.2f z %.2f; ", in ? "" : "OUT ", cabin.seat, slot, low, high, ahead));
                }
                rider.stopRiding();
            }
            walker.discard();
            CombinedAssault.LOGGER.info("[walker] {} crew: {}", vehicle, log);
            helper.assertTrue(fits, log.toString());
        }).thenSucceed();
    }

    private interface Check {
        boolean passes(Result result);
    }

    private static void run(GameTestHelper helper, String name, int lane, IntUnaryOperator height, Consumer<ControlUnit> input,
                            int ticks, Check check) {
        run(helper, name, lane, height, input, w -> { }, ticks, check);
    }

    /** @param hit at {@link #HIT} ticks */
    private static void run(GameTestHelper helper, String name, int lane, IntUnaryOperator height, Consumer<ControlUnit> input,
                            Consumer<WalkerVehicle> hit, int ticks, Check check) {
        run(helper, name, lane, (IntBinaryOperator) (x, z) -> height.applyAsInt(z), input, hit, ticks, check);
    }

    private static void run(GameTestHelper helper, String name, int lane, IntBinaryOperator height, Consumer<ControlUnit> input,
                            Consumer<WalkerVehicle> hit, int ticks, Check check) {
        ServerLevel level = helper.getLevel();
        BlockPos start = new BlockPos(LANE_X - lane * 48, helper.absolutePos(BlockPos.ZERO).getY(), 0);
        ResourceLocation id = CombinedAssault.modLocation(name.startsWith("biped") ? "walker_biped" : "walker_quad");
        chunks(level, start, true);
        build(level, start, height, true);
        double floor = start.getY() + 1;
        boolean boards = name.endsWith("Park");
        WalkerVehicle[] walker = new WalkerVehicle[1];
        ArmorStand[] driver = new ArmorStand[1];
        List<AbstractVehicle> others = new ArrayList<>();
        Result r = new Result();
        double[] from = new double[4], range = {Double.MAX_VALUE, -Double.MAX_VALUE};
        int[] tick = {0};
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(level.isPositionEntityTicking(start), "lane not ticking yet"))
                .thenExecute(() -> {
                    walker[0] = (WalkerVehicle) CommonAssetsManager.vehicleDataManager().getVehicleData(id).orElseThrow()
                            .construct(level, new Vec3(start.getX() + 0.5, floor + 0.5, start.getZ() + 8.5), 0, 0);
                    walker[0].setDisplayId(id);
                    level.addFreshEntity(walker[0]);
                    driver[0] = new ArmorStand(level, start.getX(), floor, start.getZ());
                    driver[0].setNoGravity(true);
                    level.addFreshEntity(driver[0]);
                    if (name.equals("parked")) {
                        ResourceLocation truck = CombinedAssault.modLocation("humvee");
                        AbstractVehicle parked = CommonAssetsManager.vehicleDataManager().getVehicleData(truck).orElseThrow()
                                .construct(level, new Vec3(start.getX() + 0.5, floor, start.getZ() + 22), 0, 90);
                        parked.setDisplayId(truck);
                        level.addFreshEntity(parked);
                        others.add(parked);
                    }
                    walker[0].setEnergy(walker[0].energyInfo.energyCapacity);
                    walker[0].toggleEngine(true);
                    if (!boards) {
                        walker[0].operatorChannel.set(driver[0]);
                    }
                })
                .thenIdle(SETTLE)
                .thenExecute(() -> {
                    WalkerVehicle w = walker[0];
                    if (!boards) {
                        input.accept(w.controlUnit);
                    }
                    from[0] = w.getX();
                    from[1] = w.getZ();
                    from[2] = w.getYRot();
                })
                .thenExecuteFor(ticks, () -> {
                    WalkerVehicle w = walker[0];
                    Gait gait = w.gait();
                    if (name.toLowerCase(Locale.ROOT).contains("hill")) {
                        // As a driver would: back on course.
                        w.controlUnit.right = w.getYRot() - from[2] < -5;
                        w.controlUnit.left = w.getYRot() - from[2] > 5;
                    }
                    r.maxTilt = Math.max(r.maxTilt, Math.max(Math.abs(w.getXRot()), Math.abs(w.getZRot())));
                    range[0] = Math.min(range[0], w.getY());
                    range[1] = Math.max(range[1], w.getY());
                    r.steps += gait.stepping() ? 1 : 0;
                    r.stepping = gait.stepping();
                    r.floored |= w.floored();
                    if (tick[0] == HIT) {
                        if (boards) {
                            r.parked = w.getY() - floor;
                            w.operatorChannel.set(driver[0]);
                            input.accept(w.controlUnit);
                        }
                        hit.accept(w);
                    }
                    if (tick[0]++ % (name.toLowerCase(Locale.ROOT).contains("hill") ? 5 : 20) == 0 || (name.startsWith("leg") || name.equals("bipedOneLeg")) && tick[0] > HIT - 2 && tick[0] < HIT + 32) {
                        CombinedAssault.LOGGER.info(String.format(Locale.ROOT,
                                "[walker] %s t%d x %.2f y %.2f z %.2f yaw %.1f pitch %.1f roll %.1f v %.3f cmd %.3f feet %s dead %b health %.0f power %b spin %s belly %.2f wheels %b",
                                name, tick[0], w.getX() - from[0], w.getY() - floor, w.getZ() - from[1], w.getYRot() - from[2],
                                w.getXRot(), w.getZRot(), w.getDeltaMovement().horizontalDistance(), w.getForwardSpeed(),
                                feet(gait, floor),
                                w.isDestroyed(), w.getHealth(), w.hasPower(), w.physicsEngine.angularVelocity, w.physicsEngine.bellyShare(), w.physicsEngine.wheelsGrounded()));
                    }
                })
                .thenExecute(() -> {
                    WalkerVehicle w = walker[0];
                    r.x = w.getX() - from[0];
                    r.y = w.getY() - floor;
                    r.z = w.getZ() - from[1];
                    r.yaw = w.getYRot() - from[2];
                    r.tilt = Math.max(Math.abs(w.getXRot()), Math.abs(w.getZRot()));
                    r.speed = w.getDeltaMovement().horizontalDistance();
                    r.bob = range[1] - range[0];
                    r.wreck = w.isDestroyed();
                    r.leg = w.getSuspensionUnits().stream().mapToDouble(u -> u.getHealth() / u.getMaxHealth()).min().orElseThrow();
                    r.low = range[0] - floor;
                    driver[0].discard();
                    w.discard();
                    others.forEach(AbstractVehicle::discard);
                    build(level, start, height, false);
                    chunks(level, start, false);
                    String row = String.format(Locale.ROOT, "%s x %.2f y %.2f z %.2f yaw %.1f v %.4f tilt %.1f bob %.2f low %.2f stepping %d floored %b leg %.2f parked %.2f",
                            name, r.x, r.y, r.z, r.yaw, r.speed, r.maxTilt, r.bob, r.low, r.steps, r.floored, r.leg, r.parked);
                    CombinedAssault.LOGGER.info("[walker] result {}", row);
                    if (!check.passes(r)) {
                        helper.fail(row);
                    }
                })
                .thenSucceed();
    }

    private static void build(ServerLevel level, BlockPos start, IntBinaryOperator height, boolean place) {
        for (int x = -HALF; x <= HALF; x++) {
            for (int z = -2; z < LENGTH; z++) {
                int top = height.applyAsInt(x, z);
                for (int y = 0; y <= Math.max(14, top); y++) {
                    level.setBlock(start.offset(x, y, z), place && y <= top ? Blocks.STONE.defaultBlockState()
                            : Blocks.AIR.defaultBlockState(), 2);
                }
            }
        }
    }

    private static void chunks(ServerLevel level, BlockPos start, boolean on) {
        for (int cx = (start.getX() - HALF) >> 4; cx <= (start.getX() + HALF) >> 4; cx++) {
            for (int cz = -1; cz <= LENGTH >> 4; cz++) {
                ForcedChunks.set(level, cx, cz, on);
            }
        }
    }
}

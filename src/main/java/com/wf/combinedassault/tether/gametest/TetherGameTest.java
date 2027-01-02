package com.wf.combinedassault.tether.gametest;

import com.mojang.authlib.GameProfile;
import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.rocket.RocketVehicle;
import com.wf.combinedassault.tether.Tether;
import com.wf.combinedassault.tether.TetherHold;
import com.wf.wflib.spacesuit.api.SpaceEnvironment;
import com.wf.wflib.spacesuit.api.SpaceSuit;
import com.wf.wflib.spacesuit.api.SpaceSuits;
import com.wf.wflib.testkit.api.ForcedChunks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestSequence;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.joml.Quaternionf;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/** The client's half runs on a server player moved by hand: weightless drift, then {@link TetherHold}. */
@PrefixGameTestTemplate(false)
public class TetherGameTest {

    private static final String TEMPLATE = "empty";
    private static final String SUIT = "combinedassault_tether_test_suit";
    private static final int LANE_X = 34000, LANE_PITCH = 160, HEIGHT = 40;
    private static final int LEFT_SEAT = 1;

    private static final Set<UUID> AIRLESS = ConcurrentHashMap.newKeySet();

    private static final SpaceEnvironment SPACE = new SpaceEnvironment() {
        @Override
        public boolean airless(Player player) {
            return AIRLESS.contains(player.getUUID());
        }

        @Override
        public boolean flying(Player player) {
            return false;
        }

        @Override
        public void stopFlying(ServerPlayer player) {
        }
    };

    public static void fakeSuit() {
        SpaceSuits.SOURCES.register(CombinedAssault.modLocation("tether_gametest"), 0, stack ->
                stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).contains(SUIT) ? new SpaceSuit(600) : null);
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 200)
    public static void aSuitedPlayerLeavingIntoNoAirIsTethered(GameTestHelper helper) {
        run(helper, 0, (seq, lane) -> seq.thenExecute(() -> {
            Player suited = lane.crew(true, true);
            Player bare = lane.crew(false, true);
            Player breathing = lane.crew(true, false);
            lane.leave(bare, 0);
            lane.leave(breathing, 0);
            lane.leave(suited, LEFT_SEAT);
            helper.assertTrue(Tether.holds(lane.ship, suited.getId()), "suited, no air");
            Vec3 hatch = Tether.anchor(lane.ship, 1).subtract(lane.ship.position());
            helper.assertTrue(hatch.y > 4 && hatch.y < 7 && Math.abs(hatch.horizontalDistance() - lane.ship.radius()) < 0.05,
                    "anchor by the hatch, on the hull " + hatch);
            helper.assertTrue(!Tether.holds(lane.ship, bare.getId()), "no suit");
            helper.assertTrue(!Tether.holds(lane.ship, breathing.getId()), "air to breathe");
            helper.assertTrue(lane.ship.reboard(suited, LEFT_SEAT), "boards");
        }).thenIdle(2).thenExecute(() -> helper.assertTrue(lane.ship.tethers().isEmpty(), "seated => unclipped")));
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 200)
    public static void theTetherHoldsAtFullLength(GameTestHelper helper) {
        run(helper, 1, (seq, lane) -> seq.thenExecute(() -> {
            Player player = lane.outside(LEFT_SEAT);
            lane.place(player, 19);
            player.setDeltaMovement(0.5, 0, 0.1);
            TetherHold hold = new TetherHold();
            for (int i = 0; i < 12; i++) {
                lane.drift(player, hold, false);
                helper.assertTrue(lane.distance(player) <= Tether.LENGTH + 1.0e-3, "out " + lane.distance(player));
            }
            Vec3 out = Tether.waist(player, 1).subtract(Tether.anchor(lane.ship, 1)).normalize();
            Vec3 velocity = player.getDeltaMovement();
            helper.assertTrue(lane.distance(player) > Tether.LENGTH - 0.05, "taut " + lane.distance(player));
            helper.assertTrue(Math.abs(velocity.dot(out)) < 0.02 && velocity.z > 0.05, "swings " + velocity);

            // Ship and player a frame of space apart for a tick: nothing pulls.
            Vec3 at = player.position();
            hold.tick(player, Tether.anchor(lane.ship, 1).add(1.0e7, 0, 0), false);
            helper.assertTrue(player.position().equals(at), "yanked to " + player.position());
        }));
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 300)
    public static void theTetherTowsBehindAMovingShip(GameTestHelper helper) {
        Player[] player = new Player[1];
        TetherHold hold = new TetherHold();
        int[] ticks = new int[1];
        run(helper, 2, (seq, lane) -> seq
                .thenExecute(() -> {
                    player[0] = lane.outside(LEFT_SEAT);
                    lane.place(player[0], 19);
                })
                .thenWaitUntil(() -> {
                    int t = ticks[0]++;
                    lane.pose(lane.home.add(-0.4 * t, 0, 0), t * 1.5F);
                    lane.drift(player[0], hold, false);
                    double distance = lane.distance(player[0]);
                    helper.assertTrue(distance <= Tether.LENGTH + 0.05, "tick " + t + " out " + distance);
                    helper.assertTrue(t >= 60, "running");
                })
                .thenExecute(() -> {
                    helper.assertTrue(player[0].getDeltaMovement().x < -0.25, "towed " + player[0].getDeltaMovement());
                    helper.assertTrue(Tether.holds(lane.ship, player[0].getId()), "still on");
                }));
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 600)
    public static void aPlayerReelsInOnTheTetherAndIsSeatedAgain(GameTestHelper helper) {
        Player[] player = new Player[1];
        TetherHold hold = new TetherHold();
        double[] last = {15};
        run(helper, 3, (seq, lane) -> seq
                .thenExecute(() -> {
                    player[0] = lane.outside(LEFT_SEAT);
                    lane.place(player[0], 15);
                    Tether.board(player[0], lane.ship);
                    helper.assertTrue(!player[0].isPassenger(), "seated from 15 blocks");
                })
                .thenWaitUntil(() -> {
                    lane.drift(player[0], hold, true);
                    double distance = lane.distance(player[0]);
                    helper.assertTrue(last[0] - distance <= 0.11, "jumped " + (last[0] - distance));
                    last[0] = distance;
                    helper.assertTrue(distance <= Tether.BOARD_REACH, "reeling, " + distance);
                })
                .thenExecute(() -> {
                    Tether.board(player[0], lane.ship);
                    helper.assertTrue(player[0].getVehicle() == lane.ship
                            && lane.ship.seats.get(LEFT_SEAT).passengerId == player[0].getId(), "back in the seat left");
                    helper.assertTrue(lane.ship.tethers().isEmpty(), "unclipped");
                }));
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 400)
    public static void theTetherGoesWithItsShipOrPlayer(GameTestHelper helper) {
        Player[] player = new Player[3];
        run(helper, 4, (seq, lane) -> seq
                .thenExecute(() -> {
                    for (int i = 0; i < player.length; i++) {
                        player[i] = lane.outside(i);
                        lane.place(player[i], 5);
                    }
                    player[0].discard();
                    lane.place(player[1], 1000);
                })
                .thenIdle(Tether.LOST_TICKS / 2)
                .thenExecute(() -> {
                    helper.assertTrue(!Tether.holds(lane.ship, player[0].getId()), "gone player");
                    helper.assertTrue(Tether.holds(lane.ship, player[1].getId()), "dropped at once when far");
                })
                .thenIdle(Tether.LOST_TICKS)
                .thenExecute(() -> {
                    helper.assertTrue(!Tether.holds(lane.ship, player[1].getId()), "far too long");
                    helper.assertTrue(Tether.holds(lane.ship, player[2].getId()), "near one kept");
                    lane.ship.setDestroyed();
                })
                .thenIdle(2)
                .thenExecute(() -> helper.assertTrue(lane.ship.tethers().isEmpty(), "ship destroyed")));
    }

    private static final class Lane {
        private final ServerLevel level;
        private final List<Player> crew = new ArrayList<>();
        private RocketVehicle ship;
        private Vec3 home;
        private Vec3 posed;
        private float yaw;

        private Lane(ServerLevel level) {
            this.level = level;
        }

        private void pose(Vec3 at, float yawDegrees) {
            posed = at;
            yaw = yawDegrees;
            ship.hold(ship.blockPosition(), at, new Quaternionf().rotateY((float) Math.toRadians(-yawDegrees)));
        }

        private Player crew(boolean suited, boolean airless) {
            Player player = new Player(level, BlockPos.containing(home), 0, new GameProfile(UUID.randomUUID(), "spacewalker")) {
                @Override
                public boolean isSpectator() {
                    return false;
                }

                @Override
                public boolean isCreative() {
                    return false;
                }

                @Override
                public void tick() {
                }
            };
            player.setPos(home);
            if (!level.addFreshEntity(player)) {
                throw new IllegalStateException("fake player not added");
            }
            if (suited) {
                ItemStack suit = new ItemStack(Items.LEATHER_CHESTPLATE);
                CompoundTag mark = new CompoundTag();
                mark.putBoolean(SUIT, true);
                suit.set(DataComponents.CUSTOM_DATA, CustomData.of(mark));
                player.setItemSlot(EquipmentSlot.CHEST, suit);
            }
            if (airless) {
                AIRLESS.add(player.getUUID());
            }
            crew.add(player);
            return player;
        }

        private void leave(Player player, int seat) {
            if (!ship.reboard(player, seat)) {
                throw new IllegalStateException("could not seat");
            }
            player.stopRiding();
        }

        private Player outside(int seat) {
            Player player = crew(true, true);
            leave(player, seat);
            return player;
        }

        /** Waist {@code distance} from the anchor along +X. */
        private void place(Player player, double distance) {
            player.setPos(Tether.anchor(ship, 1).add(distance, -player.getBbHeight() * 0.6, 0));
        }

        private double distance(Player player) {
            return Tether.waist(player, 1).distanceTo(Tether.anchor(ship, 1));
        }

        private void drift(Player player, TetherHold hold, boolean reeling) {
            player.move(MoverType.SELF, player.getDeltaMovement());
            hold.tick(player, Tether.anchor(ship, 1), reeling);
        }

        private void clear() {
            crew.forEach(Player::discard);
            ship.discard();
        }
    }

    private interface Body {
        GameTestSequence run(GameTestSequence seq, Lane lane);
    }

    private static void run(GameTestHelper helper, int index, Body body) {
        SpaceSuits.install(SPACE);
        ServerLevel level = helper.getLevel();
        BlockPos base = new BlockPos(LANE_X + index * LANE_PITCH + 8, helper.absolutePos(BlockPos.ZERO).getY() + HEIGHT, 8);
        Consumer<Boolean> force = forced -> {
            for (int dx = -3; dx <= 3; dx++) {
                for (int dz = -2; dz <= 2; dz++) {
                    ForcedChunks.set(level, (base.getX() >> 4) + dx, (base.getZ() >> 4) + dz, forced);
                }
            }
        };
        force.accept(true);
        Lane lane = new Lane(level);
        GameTestSequence seq = helper.startSequence()
                .thenWaitUntil(ForcedChunks.ticking(level, List.of(new ChunkPos(base))))
                .thenExecute(() -> {
                    lane.home = Vec3.atBottomCenterOf(base);
                    lane.ship = RocketVehicle.bare(level, CombinedAssault.modLocation("soyuz_ship"), lane.home, 0);
                    lane.pose(lane.home, 0);
                })
                .thenIdle(5);
        helper.onEachTick(() -> {
            if (lane.ship != null && !lane.ship.isRemoved()) {
                lane.pose(lane.posed, lane.yaw);
            }
        });
        body.run(seq, lane).thenExecute(() -> {
            lane.clear();
            force.accept(false);
        }).thenSucceed();
    }
}

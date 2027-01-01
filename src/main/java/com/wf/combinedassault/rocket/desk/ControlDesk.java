package com.wf.combinedassault.rocket.desk;

import com.wf.combinedassault.rocket.Mission;
import com.wf.combinedassault.rocket.RocketContent;
import com.wf.combinedassault.rocket.RocketVehicle;
import com.wf.wflib.recon.api.HubIndex;
import com.wf.wflib.recon.api.ReconNet;
import com.wf.wflib.recon.api.ReconOwners;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/** What a desk at a position may do. Server. */
public final class ControlDesk {

    /** Blocks from the desk a rocket may stand to be picked up. */
    public static final double RANGE = 128;
    /** Blocks from the desk its operator may stand. */
    private static final double REACH = 8;
    /** Blocks a recon hub may stand from the desk to carry what it launches. */
    private static final double HUB_RANGE = 192;

    private ControlDesk() {
    }

    /** Rockets this desk offers {@code player}: those in range, and those it already flew. */
    public static List<RocketVehicle> rockets(ServerPlayer player, BlockPos desk) {
        Vec3 at = Vec3.atCenterOf(desk);
        List<RocketVehicle> found = new ArrayList<>(player.serverLevel().getEntities(RocketContent.ROCKET.get(),
                rocket -> rocket.root() == rocket && !rocket.isDestroyed() && rocket.mayCommand(player)
                        && (desk.equals(rocket.mission().desk()) || rocket.position().closerThan(at, RANGE))));
        found.sort(Comparator.comparingDouble(rocket -> rocket.position().distanceToSqr(at)));
        return found;
    }

    /** Someone already flies a stage of this rocket. */
    public static boolean taken(RocketVehicle rocket) {
        return rocket.stages().stream().anyMatch(part -> part.pilot() != null);
    }

    /** @return false if refused */
    public static boolean connect(ServerPlayer player, BlockPos desk, RocketVehicle rocket) {
        ServerLevel level = player.serverLevel();
        if (!level.getBlockState(desk).is(DeskContent.DESK.get()) || !desk.closerToCenterThan(player.position(), REACH)
                || player.isPassenger() || !rockets(player, desk).contains(rocket) || taken(rocket)) {
            return false;
        }
        Mission before = rocket.mission();
        rocket.mission(mission(player, desk));
        if (rocket.seat(player)) {
            return true;
        }
        rocket.mission(before);
        return false;
    }

    private static Mission mission(Player player, BlockPos desk) {
        ServerLevel level = (ServerLevel) player.level();
        UUID owner = ReconOwners.owningEntity(player);
        return new Mission(owner, HubIndex.netFor(level, desk, HUB_RANGE, ReconNet.netId(owner)), station(level, desk), desk);
    }

    /** The nearest hub, else the desk: whoever claims it takes the satellite. */
    private static BlockPos station(ServerLevel level, BlockPos desk) {
        @Nullable BlockPos hub = HubIndex.hubs(level).stream().filter(pos -> pos.closerThan(desk, HUB_RANGE))
                .min(Comparator.comparingDouble(pos -> pos.distSqr(desk))).orElse(null);
        return hub == null ? desk.immutable() : hub.immutable();
    }
}

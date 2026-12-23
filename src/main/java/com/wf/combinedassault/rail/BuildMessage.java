package com.wf.combinedassault.rail;

import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.rail.car.RailCar;
import com.wf.combinedassault.rail.client.BuildScreen;
import com.wf.wflib.rail.api.Alignment;
import com.wf.wflib.rail.api.Routes;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** To the client: opens the drill's routes. {@code state} -1: builds nothing. */
public record BuildMessage(int car, Optional<UUID> building, int state, List<Entry> routes) implements CustomPacketPayload {

    public record Entry(UUID id, String name, int length) {
        static final StreamCodec<RegistryFriendlyByteBuf, Entry> STREAM_CODEC = StreamCodec.composite(UUIDUtil.STREAM_CODEC, Entry::id,
                ByteBufCodecs.stringUtf8(Alignment.MAX_NAME), Entry::name, ByteBufCodecs.VAR_INT, Entry::length, Entry::new);
    }

    /** To the server: builds {@code route}, or stops. */
    public record Set(int car, Optional<UUID> route) implements CustomPacketPayload {
        public static final Type<Set> TYPE = new Type<>(CombinedAssault.modLocation("track_build_set"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Set> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Set::car,
                ByteBufCodecs.optional(UUIDUtil.STREAM_CODEC), Set::route, Set::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }

        void handle(IPayloadContext context) {
            if (context.player() instanceof ServerPlayer player && player.level() instanceof ServerLevel level
                    && level.getEntity(car) instanceof RailCar drill && drill.isDrill()
                    && drill.getBoundingBox().distanceToSqr(player.getEyePosition()) < REACH * REACH) {
                RailTraffic.of(level).ask(rail -> {
                    if (route.isEmpty() || Routes.buildable(player).stream().anyMatch(r -> r.id().equals(route.get()))) {
                        rail.builder().build(drill.getUUID(), route.orElse(null), player.getUUID());
                    }
                });
            }
        }
    }

    public static final Type<BuildMessage> TYPE = new Type<>(CombinedAssault.modLocation("track_build"));
    public static final StreamCodec<RegistryFriendlyByteBuf, BuildMessage> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, BuildMessage::car, ByteBufCodecs.optional(UUIDUtil.STREAM_CODEC), BuildMessage::building,
            ByteBufCodecs.VAR_INT, BuildMessage::state, Entry.STREAM_CODEC.apply(ByteBufCodecs.list()), BuildMessage::routes, BuildMessage::new);

    private static final double REACH = 10;

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    /** Main thread. */
    public static void open(RailLevel rail, ServerPlayer player, RailCar car) {
        TrackBuilder.State state = rail.builder().state(car.getUUID());
        PacketDistributor.sendToPlayer(player, new BuildMessage(car.getId(), Optional.ofNullable(rail.builder().route(car.getUUID())),
                state == null ? -1 : state.ordinal(), Routes.buildable(player).stream().filter(r -> r.points().size() > 1)
                .map(r -> new Entry(r.id(), r.name(), (int) r.compile().centreline().length())).toList()));
    }

    static void show(BuildMessage message, IPayloadContext context) {
        BuildScreen.open(message);
    }
}

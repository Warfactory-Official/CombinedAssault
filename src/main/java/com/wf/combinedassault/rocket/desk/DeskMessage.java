package com.wf.combinedassault.rocket.desk;

import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.rocket.RocketVehicle;
import com.wf.combinedassault.rocket.desk.client.DeskScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.List;

/** To the client: opens a desk's rocket list. */
public record DeskMessage(BlockPos desk, Component report, List<Entry> rockets) implements CustomPacketPayload {

    /** @param presses staging presses so far; 0 = on the pad */
    public record Entry(int entity, Component name, int distance, int presses, boolean taken) {
        static final StreamCodec<RegistryFriendlyByteBuf, Entry> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Entry::entity, ComponentSerialization.STREAM_CODEC, Entry::name,
                ByteBufCodecs.VAR_INT, Entry::distance, ByteBufCodecs.VAR_INT, Entry::presses, ByteBufCodecs.BOOL, Entry::taken,
                Entry::new);
    }

    /** To the server: fly {@code entity} from {@code desk}. */
    public record Connect(BlockPos desk, int entity) implements CustomPacketPayload {
        public static final Type<Connect> TYPE = new Type<>(CombinedAssault.modLocation("desk_connect"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Connect> STREAM_CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, Connect::desk, ByteBufCodecs.VAR_INT, Connect::entity, Connect::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }

        public void handle(IPayloadContext context) {
            if (context.player() instanceof ServerPlayer player && player.level().getEntity(entity) instanceof RocketVehicle rocket
                    && !ControlDesk.connect(player, desk, rocket)) {
                player.displayClientMessage(Component.translatable("tips.combinedassault.rocket.refused"), true);
            }
        }
    }

    public static final Type<DeskMessage> TYPE = new Type<>(CombinedAssault.modLocation("desk"));
    public static final StreamCodec<RegistryFriendlyByteBuf, DeskMessage> STREAM_CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, DeskMessage::desk, ComponentSerialization.STREAM_CODEC, DeskMessage::report,
            Entry.STREAM_CODEC.apply(ByteBufCodecs.list()), DeskMessage::rockets, DeskMessage::new);

    static void open(ServerPlayer player, BlockPos pos) {
        Component report = player.level().getBlockEntity(pos) instanceof ControlDeskBlockEntity desk
                ? desk.report() : Component.empty();
        PacketDistributor.sendToPlayer(player, new DeskMessage(pos, report, ControlDesk.rockets(player, pos).stream()
                .map(rocket -> new Entry(rocket.getId(), rocket.getDisplayName(),
                        (int) Math.sqrt(rocket.distanceToSqr(pos.getCenter())), rocket.presses(), ControlDesk.taken(rocket)))
                .toList()));
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public void show(IPayloadContext context) {
        DeskScreen.open(this);
    }
}

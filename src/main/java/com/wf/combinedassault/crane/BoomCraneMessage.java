package com.wf.combinedassault.crane;

import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** To the server, from the operator's seat of {@code vehicle}. Ways: -1, 0, 1. */
public record BoomCraneMessage(int vehicle, byte slew, byte luff, byte extend, byte hoist, byte act) implements CustomPacketPayload {

    public static final byte STEER = 0, GRAB = 1, OUTRIGGERS = 2;
    public static final Type<BoomCraneMessage> TYPE = new Type<>(CombinedAssault.modLocation("boom_crane"));
    public static final StreamCodec<FriendlyByteBuf, BoomCraneMessage> STREAM_CODEC = StreamCodec.of(
            (buf, m) -> buf.writeVarInt(m.vehicle).writeByte(m.slew).writeByte(m.luff).writeByte(m.extend).writeByte(m.hoist).writeByte(m.act),
            buf -> new BoomCraneMessage(buf.readVarInt(), buf.readByte(), buf.readByte(), buf.readByte(), buf.readByte(), buf.readByte()));

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(BoomCraneMessage m, IPayloadContext context) {
        ServerPlayer player = (ServerPlayer) context.player();
        if (!(player.getVehicle() instanceof AbstractVehicle vehicle) || vehicle.getId() != m.vehicle || !AbstractVehicle.active(player)
                || vehicle.isDestroyed() || vehicle.crane() == null || !vehicle.crane().worksIt(player)) {
            return;
        }
        BoomCrane crane = vehicle.crane();
        Component refusal = switch (m.act) {
            case GRAB -> crane.swap(player.serverLevel());
            case OUTRIGGERS -> crane.toggleOutriggers();
            default -> {
                crane.steer(Integer.signum(m.slew), Integer.signum(m.luff), Integer.signum(m.extend), Integer.signum(m.hoist));
                yield null;
            }
        };
        if (refusal != null) {
            player.displayClientMessage(refusal, true);
        }
    }
}

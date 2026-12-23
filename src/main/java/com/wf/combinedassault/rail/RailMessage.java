package com.wf.combinedassault.rail;

import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.rail.client.ClientRails;
import com.wf.combinedassault.rail.map.RailChange;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;

public record RailMessage(RailChange change) implements CustomPacketPayload {

    public static final Type<RailMessage> TYPE = new Type<>(CombinedAssault.modLocation("rail_change"));
    public static final StreamCodec<RegistryFriendlyByteBuf, RailMessage> STREAM_CODEC = StreamCodec.of((buf, m) -> {
        RailChange c = m.change;
        buf.writeEnum(c.kind()).writeInt(c.edge());
        buf.writeDouble(c.from());
        buf.writeDouble(c.to());
        buf.writeByteArray(c.data());
    }, buf -> new RailMessage(new RailChange(buf.readEnum(RailChange.Kind.class), buf.readInt(), buf.readDouble(),
            buf.readDouble(), buf.readByteArray())));

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    static void handle(RailMessage message, IPayloadContext context) {
        ClientRails.apply(message.change);
    }
}

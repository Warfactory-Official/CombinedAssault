package com.wf.combinedassault.walker;

import com.wf.combinedassault.CombinedAssault;
import com.wf.wflib.platform.ids.Ids;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** {@link Footholds} of the step predicted for input {@code seq}; follows that input. */
record ClientFootholds(int walker, int seq, Footholds footholds) implements CustomPacketPayload {
    static final Type<ClientFootholds> TYPE = new Type<>(Ids.of(CombinedAssault.MOD_ID, "walker_footholds"));
    static final StreamCodec<FriendlyByteBuf, ClientFootholds> STREAM_CODEC = StreamCodec.of((buf, msg) -> {
        buf.writeVarInt(msg.walker);
        buf.writeInt(msg.seq);
        msg.footholds.write(buf);
    }, buf -> new ClientFootholds(buf.readVarInt(), buf.readInt(), Footholds.read(buf)));

    static void handle(ClientFootholds message, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (ctx.player().level().getEntity(message.walker) instanceof WalkerVehicle walker && walker.operatorChannel.get() == ctx.player()) {
                walker.keep(message);
            }
        });
    }

    @Override
    public Type<ClientFootholds> type() {
        return TYPE;
    }
}

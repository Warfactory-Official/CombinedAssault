package com.wf.combinedassault.crane;

import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** To clients: what the crane's parts do not sync themselves. {@code load}: entity id or -1; {@code missile}: {@link com.wf.combinedassault.tow.MissileSling#save}. */
public record BoomCraneState(int vehicle, float extension, float rope, boolean stowed, boolean supported, int load, CompoundTag missile)
        implements CustomPacketPayload {

    public static final Type<BoomCraneState> TYPE = new Type<>(CombinedAssault.modLocation("boom_crane_state"));
    public static final StreamCodec<FriendlyByteBuf, BoomCraneState> STREAM_CODEC = StreamCodec.of(
            (buf, s) -> buf.writeVarInt(s.vehicle).writeFloat(s.extension).writeFloat(s.rope).writeBoolean(s.stowed).writeBoolean(s.supported)
                    .writeInt(s.load).writeNbt(s.missile),
            buf -> new BoomCraneState(buf.readVarInt(), buf.readFloat(), buf.readFloat(), buf.readBoolean(), buf.readBoolean(), buf.readInt(), buf.readNbt()));

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(BoomCraneState s, IPayloadContext context) {
        if (context.player().level().getEntity(s.vehicle) instanceof AbstractVehicle vehicle && vehicle.crane() != null) {
            vehicle.crane().accept(s);
        }
    }
}

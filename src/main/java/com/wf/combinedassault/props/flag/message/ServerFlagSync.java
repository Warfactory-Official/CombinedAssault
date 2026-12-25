package com.wf.combinedassault.props.flag.message;

import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.props.flag.FlagUnit;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.wflib.platform.ids.Ids;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.Optional;

/** One flag's state; {@code tag} empty => gone. */
public record ServerFlagSync(int vehicle, String unit, Optional<CompoundTag> tag) implements CustomPacketPayload {
    public static final Type<ServerFlagSync> TYPE = new Type<>(Ids.of(CombinedAssault.MOD_ID, "server_flag_sync"));
    public static final StreamCodec<RegistryFriendlyByteBuf, ServerFlagSync> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, ServerFlagSync::vehicle, ByteBufCodecs.STRING_UTF8, ServerFlagSync::unit,
            ByteBufCodecs.optional(ByteBufCodecs.TRUSTED_COMPOUND_TAG), ServerFlagSync::tag, ServerFlagSync::new);

    public static ServerFlagSync of(FlagUnit flag) {
        AbstractVehicle vehicle = flag.getVehicle();
        return new ServerFlagSync(vehicle.getId(), flag.getId(), Optional.of(flag.serializeNBT(vehicle.registryAccess())));
    }

    public static ServerFlagSync removed(FlagUnit flag) {
        return new ServerFlagSync(flag.getVehicle().getId(), flag.getId(), Optional.empty());
    }

    public static void handle(ServerFlagSync message, IPayloadContext ctx) {
        if (!(ctx.player().level().getEntity(message.vehicle) instanceof AbstractVehicle vehicle)) {
            return;
        }
        if (message.tag.isEmpty()) {
            vehicle.getDecorationUnits().remove(message.unit);
            return;
        }
        // Same unit when known: cloth motion carries on.
        FlagUnit flag = vehicle.getDecorationUnits().get(message.unit) instanceof FlagUnit known ? known
                : new FlagUnit(message.unit, vehicle);
        flag.deserializeNBT(vehicle.registryAccess(), message.tag.get());
        vehicle.getDecorationUnits().put(message.unit, flag);
    }

    @Override
    public Type<ServerFlagSync> type() {
        return TYPE;
    }
}

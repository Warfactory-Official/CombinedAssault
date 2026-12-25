package com.wf.combinedassault.props.flag.message;

import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.props.PropsContent;
import com.wf.combinedassault.props.flag.FlagItem;
import com.wf.combinedassault.props.flag.FlagPlacement;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.wflib.platform.ids.Ids;
import net.minecraft.ChatFormatting;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.Locale;

/** Aim only: the server traces it again. {@code aspect}: picture width / height, unknown to the server. */
public record ClientFlagPlace(boolean offHand, int vehicle, Vec3 from, Vec3 to, float aspect) implements CustomPacketPayload {
    public static final Type<ClientFlagPlace> TYPE = new Type<>(Ids.of(CombinedAssault.MOD_ID, "client_flag_place"));
    public static final StreamCodec<RegistryFriendlyByteBuf, ClientFlagPlace> STREAM_CODEC = StreamCodec.of((buf, m) -> {
        buf.writeBoolean(m.offHand);
        buf.writeVarInt(m.vehicle);
        buf.writeVec3(m.from);
        buf.writeVec3(m.to);
        buf.writeFloat(m.aspect);
    }, buf -> new ClientFlagPlace(buf.readBoolean(), buf.readVarInt(), buf.readVec3(), buf.readVec3(), buf.readFloat()));

    /** Server trails the client on a moving hull. */
    private static final double ORIGIN_SLACK = 3;

    public static void handle(ClientFlagPlace message, IPayloadContext ctx) {
        ServerPlayer player = (ServerPlayer) ctx.player();
        ItemStack stack = player.getItemInHand(message.offHand ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND);
        // Negated: NaN fails.
        if (!(stack.getItem() instanceof FlagItem) || !stack.has(PropsContent.FLAG_CHOICE.get())
                || !(player.level().getEntity(message.vehicle) instanceof AbstractVehicle vehicle) || !vehicle.inReach(player)
                || !(message.from.distanceTo(player.getEyePosition()) <= ORIGIN_SLACK)
                || !(message.from.distanceTo(message.to) <= FlagPlacement.REACH + 0.1) || !Float.isFinite(message.aspect)) {
            return;
        }
        FlagPlacement.Refusal refusal = FlagPlacement.place(player, stack, vehicle, message.from, message.to, message.aspect);
        if (refusal != null && refusal != FlagPlacement.Refusal.LOCKED) {
            player.displayClientMessage(Component.translatable("flag_refused.combinedassault."
                    + refusal.name().toLowerCase(Locale.ROOT)).withStyle(ChatFormatting.RED), true);
        }
    }

    @Override
    public Type<ClientFlagPlace> type() {
        return TYPE;
    }
}

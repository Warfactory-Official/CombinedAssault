package com.wf.combinedassault.props.flag.message;

import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.props.PropsContent;
import com.wf.combinedassault.props.flag.FlagChoice;
import com.wf.combinedassault.props.flag.FlagImage;
import com.wf.combinedassault.props.flag.FlagItem;
import com.wf.wflib.compat.api.WarforgeCompat;
import com.wf.wflib.platform.ids.Ids;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** Picture for the held flag item. */
public record ClientFlagChoose(boolean offHand, FlagChoice choice) implements CustomPacketPayload {
    public static final Type<ClientFlagChoose> TYPE = new Type<>(Ids.of(CombinedAssault.MOD_ID, "client_flag_choose"));
    public static final StreamCodec<RegistryFriendlyByteBuf, ClientFlagChoose> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.BOOL, ClientFlagChoose::offHand, FlagChoice.STREAM_CODEC, ClientFlagChoose::choice,
            ClientFlagChoose::new);

    public static void handle(ClientFlagChoose message, IPayloadContext ctx) {
        ItemStack stack = ctx.player().getItemInHand(message.offHand ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND);
        if (!(stack.getItem() instanceof FlagItem)) {
            return;
        }
        // Only one's own faction's flag.
        if (message.choice.image() instanceof FlagImage.Faction faction
                && !faction.id().equals(WarforgeCompat.factionOfPlayer(ctx.player().getUUID()))) {
            return;
        }
        stack.set(PropsContent.FLAG_CHOICE.get(), message.choice);
    }

    @Override
    public Type<ClientFlagChoose> type() {
        return TYPE;
    }
}

package com.wf.combinedassault.vehicle.wheel;

import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.vehicle.client.ActionWheelScreen;
import com.wf.wflib.platform.ids.Ids;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.ArrayList;
import java.util.List;

public record ServerOpenActionWheel(int targetId, Component title, List<ActionWheel.Slot> slots)
        implements CustomPacketPayload {

    public static final Type<ServerOpenActionWheel> TYPE = new Type<>(Ids.of(CombinedAssault.MOD_ID, "open_action_wheel"));
    public static final StreamCodec<RegistryFriendlyByteBuf, ServerOpenActionWheel> STREAM_CODEC =
            StreamCodec.of(ServerOpenActionWheel::encode, ServerOpenActionWheel::decode);

    private static void encode(RegistryFriendlyByteBuf buf, ServerOpenActionWheel message) {
        buf.writeVarInt(message.targetId);
        ComponentSerialization.STREAM_CODEC.encode(buf, message.title);
        buf.writeVarInt(message.slots.size());
        for (ActionWheel.Slot s : message.slots) {
            ItemStack.STREAM_CODEC.encode(buf, s.icon());
            ComponentSerialization.STREAM_CODEC.encode(buf, s.label());
            ComponentSerialization.STREAM_CODEC.encode(buf, s.detail());
            ComponentSerialization.OPTIONAL_STREAM_CODEC.encode(buf, java.util.Optional.ofNullable(s.refusal()));
            buf.writeResourceLocation(s.action());
            buf.writeVarInt(s.arg());
        }
    }

    private static ServerOpenActionWheel decode(RegistryFriendlyByteBuf buf) {
        int target = buf.readVarInt();
        Component title = ComponentSerialization.STREAM_CODEC.decode(buf);
        int n = buf.readVarInt();
        List<ActionWheel.Slot> slots = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            slots.add(new ActionWheel.Slot(ItemStack.STREAM_CODEC.decode(buf), ComponentSerialization.STREAM_CODEC.decode(buf),
                    ComponentSerialization.STREAM_CODEC.decode(buf),
                    ComponentSerialization.OPTIONAL_STREAM_CODEC.decode(buf).orElse(null),
                    buf.readResourceLocation(), buf.readVarInt()));
        }
        return new ServerOpenActionWheel(target, title, slots);
    }

    public static void handle(ServerOpenActionWheel message, IPayloadContext context) {
        ActionWheelScreen.open(message.targetId, message.title, message.slots);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

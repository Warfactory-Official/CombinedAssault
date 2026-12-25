package com.wf.combinedassault.rail;

import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.rail.station.Lifting;
import com.wf.combinedassault.tow.CraneHook;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.Locale;

/** To the server: the player at the controls of the crane whose core is at {@code pos}. Ways: -1, 0, 1. */
public record CraneMessage(BlockPos pos, byte bridge, byte trolley, byte hoist, byte act) implements CustomPacketPayload {

    public static final byte STEER = 0, GRAB = 1, LEAVE = 2, MODE = 3;
    /** From the core. */
    public static final double REACH = 40;

    public static final Type<CraneMessage> TYPE = new Type<>(CombinedAssault.modLocation("crane"));
    public static final StreamCodec<RegistryFriendlyByteBuf, CraneMessage> STREAM_CODEC = StreamCodec.composite(BlockPos.STREAM_CODEC, CraneMessage::pos,
            ByteBufCodecs.BYTE, CraneMessage::bridge, ByteBufCodecs.BYTE, CraneMessage::trolley, ByteBufCodecs.BYTE, CraneMessage::hoist,
            ByteBufCodecs.BYTE, CraneMessage::act, CraneMessage::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    void handle(IPayloadContext context) {
        if (!(context.player() instanceof ServerPlayer player) || !(player.level() instanceof ServerLevel level) || !level.isLoaded(pos)
                || !player.isAlive() || player.isSpectator() || pos.distToCenterSqr(player.position()) > REACH * REACH) {
            return;
        }
        RailLevel.onOwner(level, pos, () -> {
            if (!(level.getBlockEntity(pos) instanceof Lifting.Machine machine) || !machine.assembled()) {
                return;
            }
            Lifting lifting = machine.lifting();
            if (act == LEAVE) {
                if (lifting.steeredBy(player.getUUID())) {
                    lifting.leave();
                }
                return;
            }
            if (!lifting.take(player.getUUID())) {
                player.displayClientMessage(Component.translatable("rail.combinedassault.crane.taken"), true);
                return;
            }
            if (act == MODE) {
                lifting.mode(Lifting.Mode.values()[(lifting.mode().ordinal() + 1) % Lifting.Mode.values().length]);
            }
            lifting.steer(bridge, trolley, hoist);
            CraneHook.Refusal refusal = act == GRAB ? lifting.grab(level, machine.lift()) : CraneHook.Refusal.NONE;
            if (refusal != CraneHook.Refusal.NONE) {
                player.displayClientMessage(Component.translatable("rail.combinedassault.crane." + refusal.name().toLowerCase(Locale.ROOT)), true);
            }
        });
    }
}

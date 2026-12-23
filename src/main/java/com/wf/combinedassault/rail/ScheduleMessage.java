package com.wf.combinedassault.rail;

import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.rail.car.RailCar;
import com.wf.combinedassault.rail.client.ScheduleScreen;
import com.wf.combinedassault.rail.train.Dispatcher;
import com.wf.combinedassault.rail.train.Schedule;
import io.netty.buffer.ByteBufInputStream;
import io.netty.buffer.ByteBufOutputStream;
import io.netty.handler.codec.DecoderException;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.io.IOException;
import java.util.List;

/** To the client: opens the schedule of a locomotive. Back: sets it. {@code state} -1: none. */
public record ScheduleMessage(int car, Schedule schedule, int next, int state) implements CustomPacketPayload {

    public static final Type<ScheduleMessage> TYPE = new Type<>(CombinedAssault.modLocation("rail_schedule"));
    public static final StreamCodec<RegistryFriendlyByteBuf, ScheduleMessage> STREAM_CODEC = StreamCodec.of((buf, m) -> {
        buf.writeVarInt(m.car).writeVarInt(m.next).writeByte(m.state);
        try {
            m.schedule.write(new ByteBufOutputStream(buf));
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }, buf -> {
        int car = buf.readVarInt();
        int next = buf.readVarInt();
        int state = buf.readByte();
        try {
            return new ScheduleMessage(car, Schedule.read(new ByteBufInputStream(buf)), next, state);
        } catch (IOException | IllegalArgumentException e) {
            throw new DecoderException(e);
        }
    });

    private static final double REACH = 10;

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    /** Main thread. */
    public static void open(RailLevel rail, ServerPlayer player, RailCar car) {
        Dispatcher dispatcher = rail.dispatcher();
        Schedule schedule = dispatcher.schedule(car.getUUID());
        Dispatcher.State state = dispatcher.state(car.getUUID());
        PacketDistributor.sendToPlayer(player, new ScheduleMessage(car.getId(), schedule == null ? new Schedule(List.of()) : schedule,
                schedule == null ? 0 : dispatcher.next(car.getUUID()), state == null ? -1 : state.ordinal()));
    }

    static void show(ScheduleMessage message, IPayloadContext context) {
        ScheduleScreen.open(message);
    }

    static void set(ScheduleMessage message, IPayloadContext context) {
        if (context.player().level() instanceof ServerLevel level && level.getEntity(message.car) instanceof RailCar car
                && car.isLocomotive() && car.getBoundingBox().distanceToSqr(context.player().getEyePosition()) < REACH * REACH) {
            RailTraffic.of(level).ask(rail -> rail.dispatcher().schedule(car.getUUID(), message.schedule));
        }
    }
}

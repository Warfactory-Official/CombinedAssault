package com.wf.combinedassault.vehicle.control;

import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;

/** Who drives a vehicle, and on the server the inputs they have sent that have not yet taken effect. */
public final class OperatorChannel {

    /** Past this the oldest input is dropped; the client reconciles. */
    private static final int QUEUE = 8;

    private final AbstractVehicle vehicle;
    @Nullable
    private LivingEntity operator;
    private int operatorId = -1;
    private final ArrayDeque<ControlUnit> queued = new ArrayDeque<>();

    public OperatorChannel(AbstractVehicle vehicle) {
        this.vehicle = vehicle;
    }

    @Nullable
    public LivingEntity get() {
        if (operator == null && operatorId != -1) {
            if (vehicle.level().getEntity(operatorId) instanceof LivingEntity living) {
                operator = living;
            }
        }
        return operator;
    }

    public void set(@Nullable LivingEntity operator) {
        if (operator != this.operator) {
            queued.clear();
            vehicle.controlUnit.seq = -1;
        }
        this.operator = operator;
        this.operatorId = operator == null ? -1 : operator.getId();
    }

    /** Client: the id the server synced, resolved on first use. */
    public void setId(int operatorId) {
        this.operatorId = operatorId;
    }

    /** Server: input from {@code sender}; ignored unless they drive this vehicle from aboard, or it is not finite. */
    public void receive(Player sender, ControlUnit input) {
        if (sender != operator || !vehicle.aboard(sender) || !input.sanitize()) {
            return;
        }
        if (queued.size() >= QUEUE) {
            queued.poll();
        }
        queued.add(input);
    }

    // TODO: a server hitch leaves up to QUEUE inputs waiting for good (one in, one out per tick): that much input delay.
    /** Server: inputs received, not yet in effect = ticks the operator's prediction leads by, on top of the RTT. */
    public int queued() {
        return queued.size();
    }

    /** Server tick start: next queued input into {@code live}; false => none arrived, last held, ack unchanged. */
    public boolean consume(ControlUnit live) {
        ControlUnit input = queued.poll();
        if (input == null) {
            return false;
        }
        live.copyFrom(input);
        return true;
    }
}

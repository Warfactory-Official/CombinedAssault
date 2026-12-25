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
    /** Waiting before the first takes effect: client tick phase alone starves nothing. */
    private static final int LEAD = 2;

    private final AbstractVehicle vehicle;
    @Nullable
    private LivingEntity operator;
    private int operatorId = -1;
    private final ArrayDeque<ControlUnit> queued = new ArrayDeque<>();
    /** Ticks in a row stepped on the held input under the missing one's seq. */
    private int assumed;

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
            assumed = 0;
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
        queue(vehicle.controlUnit, input);
    }

    /** Late and assumed right => its step is done: queueing it repeats the step, the client jumps ahead by it. */
    void queue(ControlUnit live, ControlUnit input) {
        if (input.seq <= live.seq && queued.isEmpty() && input.sameSwitches(live)) {
            return;
        }
        if (queued.size() >= QUEUE) {
            queued.poll();
        }
        queued.add(input);
    }

    // TODO: late inputs assumed wrong (keys changed in a client hitch) wait for good (one in, one out per tick): that much input delay.
    /** Server: inputs received, not yet in effect = ticks the operator's prediction leads by, on top of the RTT. */
    public int queued() {
        return queued.size();
    }

    /** Server tick start: next queued input into {@code live}; false => none arrived, last held, nothing to ack. */
    public boolean consume(ControlUnit live) {
        if (live.seq < 0 && queued.size() < LEAD) {
            return false;
        }
        ControlUnit input = queued.poll();
        if (input == null) {
            // Bounded: a client that lost the ticks for good never sends them.
            if (assumed < QUEUE) {
                assumed++;
                live.seq++;
            }
            return false;
        }
        assumed = 0;
        live.copyFrom(input);
        return true;
    }
}

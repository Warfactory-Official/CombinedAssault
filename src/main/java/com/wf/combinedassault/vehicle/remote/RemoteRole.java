package com.wf.combinedassault.vehicle.remote;

import com.wf.wflib.core.api.Turn;
import com.wf.wflib.drone.api.ControllableDrone;
import com.wf.wflib.recon.api.ContactClass;
import com.wf.wflib.recon.api.Telemetry;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

/**
 * How a vehicle is operated. Defaults are the manned vehicle; {@link #MANNED} is that, shared.
 * A remote role is built once per vehicle from its def and lives as long as the entity.
 */
public interface RemoteRole {

    RemoteRole MANNED = new RemoteRole() {
    };

    /** Driven from a parked body, never boarded. */
    default boolean operated() {
        return false;
    }

    /** Takes a PDA link; {@link #operated} may still be false. */
    default boolean linkable() {
        return operated();
    }

    @Nullable
    default ControllableDrone drone() {
        return null;
    }

    /** Server, every tick before the physics step. */
    default void tick() {
    }

    /** Vehicle went over an edge of the ground. */
    default void crossed(Turn turn) {
    }

    /** Operator out of reach: inputs are dropped. */
    default boolean linkLost() {
        return false;
    }

    /** Server: electronics dead, engine cannot run. */
    default boolean stunned() {
        return false;
    }

    @Nullable
    default Telemetry telemetry() {
        return null;
    }

    /** Team, else the operator's faction. */
    @Nullable
    default UUID side() {
        return null;
    }

    /** Air defence may engage unmanned bodies. */
    default boolean engageable() {
        return false;
    }

    default ContactClass interceptClass() {
        return ContactClass.VEHICLE;
    }

    /** SUCCESS or PASS: what a hand does to an operated vehicle. */
    default InteractionResult interact(Player player, InteractionHand hand) {
        return InteractionResult.PASS;
    }

    /** Server: a rider took a seat. */
    default void entered(LivingEntity rider) {
    }

    /** Server. */
    default void added() {
    }

    /** Server. */
    default void removed() {
    }

    /** Null => nothing to persist. */
    @Nullable
    default CompoundTag save() {
        return null;
    }

    default void load(CompoundTag tag) {
    }
}

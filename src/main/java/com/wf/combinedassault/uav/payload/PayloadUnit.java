package com.wf.combinedassault.uav.payload;

import com.google.gson.JsonObject;
import com.mojang.blaze3d.vertex.PoseStack;
import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.pack.sync.SyncDataSerializers;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.combinedassault.vehicle.part.PartUnit;
import com.wf.combinedassault.vehicle.part.SwitchableUnit;
import com.wf.combinedassault.vehicle.part.VoicePart;
import com.wf.wflib.core.api.Turn;
import com.wf.wflib.drone.api.StrappedExplosive;
import com.wf.wflib.radio.api.RadioVoice;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import com.wf.wflib.platform.ids.Ids;
import com.wf.wflib.platform.nbt.Nbt;

/**
 * Mount (this unit) + payload (the load), matching the host's missile rack so a new ordnance kind is a
 * new {@link Payload}, not a new drone. Declares no structure bone, like the host's plain seats: no
 * collision cubes, cannot be shot off independently.
 *
 * <p>Extends {@link SwitchableUnit}: arm/safe really is a switch, so it syncs on the stock vehicle-action
 * packet for free. Firing is destructive and gets its own checked message instead.
 */
public class PayloadUnit extends SwitchableUnit<PayloadUnitData> implements VoicePart {

    private static final String TAG_PAYLOAD_TYPE = "PayloadType";
    private static final String TAG_PAYLOAD = "Payload";
    private static final String TAG_ARMED_TICKS = "ArmedTicks";
    /** Slots mirrored to clients (probe rows, rack drawing); larger payloads are refused at equip. */
    public static final int SYNCED_SLOTS = 4;
    private static final double RACK_SPACING = 0.12;
    private static final float ITEM_SCALE = 0.35f;

    @Nullable
    private Payload payload;
    private int armedTicks;
    /** Client mirror of the payload type id ("" none), strapped items, capacity and fuze ticks. */
    private String syncedType = "";
    private final ItemStack[] syncedSlots = new ItemStack[SYNCED_SLOTS];
    private int syncedCapacity;
    private int syncedArmingTicks;

    /** What was just hit; threaded through here, not {@link Payload#trigger}'s signature, so others skip it. */
    @Nullable
    private Entity struckTarget;

    /** True mid-detonation: without this, the operator's forced eject looks identical to stepping off voluntarily. */
    private boolean detonating;

    /** Last tick's position + distance moved, for the swept impact test. */
    @Nullable
    private Vec3 lastPos;
    private double lastSpeed;

    public PayloadUnit(int index, AbstractVehicle vehicle, PayloadUnitData data) {
        super(index, vehicle, data);
        this.payload = data.createPayload();
        // Fuze countdown synced for ARMING-vs-ARMED HUD state; only bit SwitchableUnit doesn't already carry.
        this.getSyncData().define(SyncDataSerializers.INT, this::setArmedTicks, this::getArmedTicks, 0);
        Arrays.fill(this.syncedSlots, ItemStack.EMPTY);
        this.getSyncData().define(SyncDataSerializers.STRING, id -> this.syncedType = id,
                () -> this.payload == null ? "" : this.payload.type().id().toString(), "");
        for (int i = 0; i < SYNCED_SLOTS; i++) {
            int slot = i;
            this.getSyncData().define(SyncDataSerializers.ROUND, stack -> this.syncedSlots[slot] = stack, () -> {
                List<ItemStack> contents = this.payload == null ? List.of() : this.payload.contents();
                return slot < contents.size() ? contents.get(slot) : ItemStack.EMPTY;
            }, ItemStack.EMPTY);
        }
        this.getSyncData().define(SyncDataSerializers.INT, n -> this.syncedCapacity = n,
                () -> this.payload == null ? 0 : this.payload.capacity(), 0);
        this.getSyncData().define(SyncDataSerializers.INT, n -> this.syncedArmingTicks = n,
                () -> this.payload == null ? 0 : this.payload.armingTicks(), 0);
    }

    /** Payload type on either side; null = none. */
    @Nullable
    public PayloadType payloadType() {
        if (vehicle.level().isClientSide()) {
            return syncedType.isEmpty() ? null : PayloadTypes.get(Ids.tryParse(syncedType));
        }
        return payload == null ? null : payload.type();
    }

    /** Strapped items on either side. */
    public List<ItemStack> contents() {
        if (!vehicle.level().isClientSide()) {
            return payload == null ? List.of() : payload.contents();
        }
        List<ItemStack> out = new ArrayList<>(SYNCED_SLOTS);
        for (ItemStack stack : syncedSlots) {
            if (!stack.isEmpty()) {
                out.add(stack);
            }
        }
        return out;
    }

    /**
     * Server: swap in a fresh, empty payload of {@code type} (null = none).
     *
     * @return what was strapped before, for refund
     */
    public List<ItemStack> equip(@Nullable PayloadType type, JsonObject config) {
        List<ItemStack> refund = payload == null ? List.of() : payload.unload();
        this.payload = type == null ? null : type.fromJson().create(type, config);
        if (payload != null && payload.capacity() > SYNCED_SLOTS) {
            throw new IllegalArgumentException(type.id() + ": " + payload.capacity() + " slots > " + SYNCED_SLOTS);
        }
        this.armedTicks = 0;
        if (payload != null) {
            payload.setArmed(isOn());
        }
        return refund;
    }

    /** Strapped loudspeaker. */
    @Override
    @Nullable
    public RadioVoice voice() {
        return payloadType() == PayloadTypes.SPEAKER && isLoaded() ? RadioVoice.SPEAKER : null;
    }

    /** The first hardpoint on a vehicle, or null if it carries nothing. */
    @Nullable
    public static PayloadUnit on(@Nullable AbstractVehicle vehicle) {
        if (vehicle == null) {
            return null;
        }
        List<PartUnit<?>> parts = vehicle.getPartUnits();
        for (int i = 0; i < parts.size(); i++) {
            if (parts.get(i) instanceof PayloadUnit hardpoint) {
                return hardpoint;
            }
        }
        return null;
    }

    /** Server only; clients read the synced accessors. */
    @Nullable
    public Payload getPayload() {
        return payload;
    }

    public boolean isArmed() {
        return payloadType() != null && isOn();
    }

    /** Strapped count, either side. */
    public int remaining() {
        if (!vehicle.level().isClientSide()) {
            return payload == null ? 0 : payload.remaining();
        }
        int n = 0;
        while (n < SYNCED_SLOTS && !syncedSlots[n].isEmpty()) {
            n++;
        }
        return n;
    }

    /** First strapped item, client; EMPTY when none. */
    public ItemStack firstSynced() {
        return syncedSlots[0];
    }

    /** Slots, either side. */
    public int capacity() {
        return vehicle.level().isClientSide() ? syncedCapacity : payload == null ? 0 : payload.capacity();
    }

    /** Flipping resets the fuze delay; toggling can't be used to skip the wait. */
    @Override
    public void setOn(boolean on) {
        if (isOn() != on) {
            this.armedTicks = 0;
        }
        super.setOn(on);
        if (payload != null) {
            payload.setArmed(on);
        }
    }

    @Override
    public float mass() {
        return payload == null ? 0 : payload.mass();
    }

    /** Armed + past fuze delay; until then it's a brick, so arming at the operator's own feet is survivable. */
    public boolean isLive() {
        return isArmed() && isLoaded() && armedTicks >= armingTicks();
    }

    /** True if anything is strapped on, either side. */
    public boolean isLoaded() {
        return vehicle.level().isClientSide() ? !syncedSlots[0].isEmpty() : payload != null && payload.remaining() > 0;
    }

    /** Ticks still to run before {@link #isLive()}. */
    public int armingRemaining() {
        return Math.max(0, armingTicks() - armedTicks);
    }

    public int getArmedTicks() {
        return armedTicks;
    }

    private void setArmedTicks(int armedTicks) {
        this.armedTicks = armedTicks;
    }

    /** Fuze ticks configured on the payload, or zero when the hardpoint is empty; either side. */
    public int armingTicks() {
        return vehicle.level().isClientSide() ? syncedArmingTicks : payload == null ? 0 : payload.armingTicks();
    }

    /**
     * Fuze, impact test and cook-off, all here: no session/link manager/world scan needed, since part
     * units already tick and an empty hardpoint costs one null check. An armed drone behaves the same
     * flown, hovering unpiloted, or falling with the operator already gone.
     */
    @Override
    public void tick() {
        super.tick();
        if (isArmed() && armedTicks < armingTicks()) {
            armedTicks++;
        }
        if (vehicle.level().isClientSide() || payload == null) {
            return;
        }
        Vec3 now = vehicle.position();
        Vec3 previous = lastPos;
        double travelled = previous == null ? 0 : now.distanceTo(previous);

        if (isLive()) {
            // Live charge + destroyed drone => fire before the wreck settles; otherwise a free kill.
            if (vehicle.isDestroyed()) {
                fire(PayloadTrigger.DRONE_DESTROYED, operator(), 0);
            } else if (previous != null) {
                PayloadImpact.Contact contact = PayloadImpact.detect(vehicle, previous, lastSpeed);
                if (contact != null) {
                    setStruckTarget(contact.entity());
                    if (!fire(PayloadTrigger.IMPACT, operator(), contact.closingSpeed())) {
                        setStruckTarget(null);
                    }
                }
            }
        }
        this.lastSpeed = travelled;
        this.lastPos = now;
    }

    /** Whoever is flying, for damage attribution. Null for a drone nobody is aboard. */
    @Nullable
    private LivingEntity operator() {
        return vehicle.operatorChannel.get();
    }

    /** Where the payload sits; also where its effect lands. */
    public Vec3 payloadPosition() {
        return worldPosition(data.getAttachOffset());
    }

    public void setStruckTarget(@Nullable Entity struckTarget) {
        this.struckTarget = struckTarget;
    }

    @Nullable
    public Entity takeStruckTarget() {
        Entity target = struckTarget;
        this.struckTarget = null;
        return target;
    }

    /**
     * Gates on armed + {@link Payload#accepts}, then if {@link Payload#consumesDrone} clears the
     * operator and removes the drone before the effect exists. Host ejects a damaged remote pilot
     * instantly, so firing with them still aboard would dismount them into their own blast.
     *
     * @return true if the payload acted
     */
    public boolean fire(PayloadTrigger trigger, @Nullable LivingEntity operator, double closingSpeed) {
        return fire(trigger, operator, closingSpeed, null);
    }

    /**
     * @param where effect location, or null for the hardpoint's current position. Matters when trigger and
     *              fire land a tick apart: a drone falls far in a tick, and the wreck's position isn't
     *              where the shooter was standing.
     */
    public boolean fire(PayloadTrigger trigger, @Nullable LivingEntity operator, double closingSpeed, @Nullable Vec3 where) {
        if (payload == null || vehicle.level().isClientSide()) {
            return false;
        }
        if (!isLive() || !payload.accepts(trigger, closingSpeed)) {
            return false;
        }
        Vec3 at = where != null ? where : payloadPosition();
        if (payload.consumesDrone(trigger)) {
            this.detonating = true;
            for (Entity rider : List.copyOf(vehicle.getPassengers())) {
                rider.stopRiding();
            }
            vehicle.discard();
        }
        PayloadResult result = payload.trigger(this, trigger, at, operator);
        if (result == PayloadResult.NOTHING) {
            this.detonating = false;
            return false;
        }
        this.struckTarget = null;
        this.detonating = false;
        return true;
    }

    @Override
    public CompoundTag serializeNBT(HolderLookup.Provider provider) {
        CompoundTag tag = super.serializeNBT(provider);
        if (payload != null) {
            tag.putString(TAG_PAYLOAD_TYPE, payload.type().id().toString());
            CompoundTag payloadTag = new CompoundTag();
            payload.save(payloadTag, provider);
            tag.put(TAG_PAYLOAD, payloadTag);
            tag.putInt(TAG_ARMED_TICKS, armedTicks);
        }
        return tag;
    }

    @Override
    public void deserializeNBT(HolderLookup.Provider provider, CompoundTag nbt) {
        super.deserializeNBT(provider, nbt);
        if (!Nbt.contains(nbt, TAG_PAYLOAD_TYPE)) {
            // Empty hardpoint saved as empty; don't re-arm from JSON on load.
            this.payload = null;
            this.armedTicks = 0;
            return;
        }
        PayloadType type = PayloadTypes.get(Ids.tryParse(Nbt.getString(nbt, TAG_PAYLOAD_TYPE)));
        if (type == null) {
            this.payload = null;
            this.armedTicks = 0;
            return;
        }
        Payload restored = type.empty().create(type);
        restored.load(Nbt.getCompound(nbt, TAG_PAYLOAD), provider);
        this.payload = restored;
        this.armedTicks = Nbt.getInt(nbt, TAG_ARMED_TICKS);
        // Switch is authority on armed state; payload's own flag follows, or HUD reads safe while fuze still counts.
        this.payload.setArmed(isOn());
    }

    /**
     * Strapped items under the airframe at {@code attach_offset}: one centred, a rack in a 2-wide grid. Strappable
     * cartridges true size along the hull axis (wflib ammo NONE context); others item-sized.
     */
    @Override
    @OnlyIn(Dist.CLIENT)
    public void render(PoseStack poseStack, MultiBufferSource
            bufferSource, int packedLight, float partialTick) {
        Vec3 at = data.getAttachOffset();
        int n = remaining();
        for (int i = 0; i < n; i++) {
            ItemStack item = syncedSlots[i];
            double dx = n == 1 ? 0 : (i % 2 - 0.5) * RACK_SPACING;
            double dz = n == 1 ? 0 : (i / 2 - 0.5) * RACK_SPACING;
            boolean cartridge = item.is(StrappedExplosive.TAG);
            poseStack.pushPose();
            poseStack.translate(at.x + dx, at.y, at.z + dz);
            if (!cartridge) {
                poseStack.scale(ITEM_SCALE, ITEM_SCALE, ITEM_SCALE);
            }
            Minecraft.getInstance().getItemRenderer().renderStatic(item, cartridge
                            ? ItemDisplayContext.NONE
                            : ItemDisplayContext.FIXED, packedLight,
                    OverlayTexture.NO_OVERLAY, poseStack, bufferSource,
                    vehicle.level(), 0);
            poseStack.popPose();
        }
    }

    /** Registered type id for the part-unit registry. */
    public static ResourceLocation typeId() {
        return CombinedAssault.modLocation("payload");
    }

    @Override
    public void crossed(Turn turn) {
        if (lastPos != null) {
            lastPos = turn.point(lastPos);
        }
    }
}

package com.wf.combinedassault.tow;

import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.combinedassault.vehicle.part.PartUnit;
import com.wf.combinedassault.weapon.part.MissileHolderUnit;
import com.wf.wflib.missile.api.MissileItem;
import com.wf.wflib.missile.api.MissileModels;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiPredicate;

/** One missile under a crane's pads, between level racks and the floor. {@code pads}: middle of the pads, world. */
public final class MissileSling {

    /** Pads to a missile's skin. */
    public static final double DROP = 0.35;
    /** Of a hanging missile's middle to a place: across, over. */
    private static final double REACH = 1, OVER = 0.6;
    /** Over the floor when let go. */
    private static final double FLOOR = 0.6;
    private static final double SEARCH = 32, TOUCH = 0.03, HALF_WIDTH = 0.3;
    /** Most a rack may tilt, sine. */
    private static final float LEVEL = 0.35F;
    private static final Map<ResourceLocation, Double> DEPTHS = new ConcurrentHashMap<>();

    /** Slot of a rack, or an item on the floor. */
    private record Place(@Nullable MissileHolderUnit rack, int slot, @Nullable ItemEntity lying, Vec3 middle) {
    }

    private ItemStack round = ItemStack.EMPTY;
    private boolean turned;

    public boolean loaded() {
        return !round.isEmpty();
    }

    public ItemStack round() {
        return round;
    }

    /** Nose against the {@code way} it was picked with. */
    public boolean turned() {
        return turned;
    }

    /** kg. */
    public double mass() {
        return round.getItem() instanceof MissileItem missile ? missile.preset().massKg() : 0;
    }

    /** Middle line to skin. */
    public static double depth(ItemStack round) {
        return DEPTHS.computeIfAbsent(((MissileItem) round.getItem()).modelId(), id -> MissileModels.underside(id, 0, HALF_WIDTH));
    }

    /** The same, {@code along} from its middle towards the nose. */
    public static double depth(ItemStack round, double along) {
        return MissileModels.underside(((MissileItem) round.getItem()).modelId(), along, HALF_WIDTH);
    }

    /** Pads to the middle of {@code round} hanging on them. */
    public static double below(ItemStack round) {
        return DROP + depth(round);
    }

    /** {@code way}: along the pads. */
    public boolean pick(ServerLevel level, Vec3 pads, Vec3 way) {
        Place place = missile(level, pads);
        if (loaded() || place == null) {
            return false;
        }
        if (place.rack != null) {
            turned = new Vec3(place.rack.station(place.slot).forward()).dot(way) < 0;
            round = place.rack.take(place.slot);
        } else {
            turned = false;
            ItemStack left = place.lying.getItem().copy();
            round = left.split(1);
            place.lying.setItem(left);
        }
        return true;
    }

    /** Into the nearest slot that takes it, else on the floor; false: neither in reach. */
    public boolean set(ServerLevel level, Vec3 pads) {
        Place slot = slot(level, pads);
        if (slot != null) {
            slot.rack.load(slot.slot, round);
            round = ItemStack.EMPTY;
            return true;
        }
        if (overFloor(level, pads) > FLOOR) {
            return false;
        }
        drop(level, pads);
        return true;
    }

    /** Where it hangs, as an item that does not expire. */
    public void drop(Level level, Vec3 pads) {
        if (!loaded()) {
            return;
        }
        ItemEntity item = new ItemEntity(level, pads.x, pads.y - DROP - 2 * depth(round), pads.z, round, 0, 0, 0);
        item.setUnlimitedLifetime();
        level.addFreshEntity(item);
        round = ItemStack.EMPTY;
    }

    /** Pads on a missile, or the one on them down in a slot or on the floor. */
    public boolean stands(ServerLevel level, Vec3 pads) {
        if (!loaded()) {
            Place place = missile(level, pads);
            return place != null && pads.y - below(stack(place)) <= place.middle.y + TOUCH;
        }
        Place slot = slot(level, pads);
        return slot != null && pads.y - below(round) <= slot.middle.y + TOUCH || overFloor(level, pads) <= TOUCH;
    }

    private double overFloor(Level level, Vec3 pads) {
        Vec3 middle = pads.subtract(0, below(round), 0);
        HitResult floor = level.clip(new ClipContext(middle, middle.subtract(0, 4, 0), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty()));
        return floor.getType() == HitResult.Type.MISS ? Double.POSITIVE_INFINITY : middle.y - depth(round) - floor.getLocation().y;
    }

    private static ItemStack stack(Place place) {
        return place.rack != null ? place.rack.round(place.slot) : place.lying.getItem();
    }

    @Nullable
    private static Place missile(ServerLevel level, Vec3 pads) {
        Place best = rack(level, pads, null, (rack, slot) -> rack.loaded(slot) && rack.round(slot).getItem() instanceof MissileItem);
        for (ItemEntity item : level.getEntitiesOfClass(ItemEntity.class, AABB.ofSize(pads, 6, 6, 6), item -> item.isAlive() && item.getItem().getItem() instanceof MissileItem)) {
            best = nearer(best, new Place(null, 0, item, item.position().add(0, depth(item.getItem()), 0)), pads, null);
        }
        return best;
    }

    @Nullable
    private Place slot(ServerLevel level, Vec3 pads) {
        return rack(level, pads, round, (rack, slot) -> rack.canLoad(slot, round));
    }

    @Nullable
    private static Place rack(ServerLevel level, Vec3 pads, @Nullable ItemStack hanging, BiPredicate<MissileHolderUnit, Integer> wanted) {
        Place best = null;
        for (AbstractVehicle vehicle : level.getEntitiesOfClass(AbstractVehicle.class, AABB.ofSize(pads, SEARCH, SEARCH, SEARCH), v -> !v.isRemoved())) {
            for (PartUnit<?> part : vehicle.getPartUnits()) {
                if (!(part instanceof MissileHolderUnit rack) || part.isDetached()) {
                    continue;
                }
                for (int slot = 0; slot < rack.getCapacity(); slot++) {
                    if (level(rack, slot) && wanted.test(rack, slot)) {
                        best = nearer(best, new Place(rack, slot, null, rack.station(slot).origin()), pads, hanging);
                    }
                }
            }
        }
        return best;
    }

    /** A slot a crane reaches from above. */
    public static boolean level(MissileHolderUnit rack, int slot) {
        MissileHolderUnit.StationPose pose = rack.takesPods() ? null : rack.station(slot);
        return pose != null && Math.abs(pose.forward().y) < LEVEL;
    }

    @Nullable
    private static Place nearer(@Nullable Place old, Place now, Vec3 pads, @Nullable ItemStack hanging) {
        Vec3 off = now.middle.subtract(pads);
        double over = -off.y - below(hanging == null ? stack(now) : hanging);
        if (off.horizontalDistance() > REACH || Math.abs(over) > OVER) {
            return old;
        }
        return old == null || off.horizontalDistance() < old.middle.subtract(pads).horizontalDistance() ? now : old;
    }

    public CompoundTag save(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        if (loaded()) {
            tag.put("round", round.save(registries));
            tag.putBoolean("turned", turned);
        }
        return tag;
    }

    public void load(CompoundTag tag, HolderLookup.Provider registries) {
        round = ItemStack.parseOptional(registries, tag.getCompound("round"));
        turned = tag.getBoolean("turned");
    }
}

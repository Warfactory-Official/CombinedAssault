package com.wf.combinedassault.ballistics.component;

import com.wf.combinedassault.ballistics.hit.HitModel;
import com.wf.combinedassault.ballistics.hit.VehicleHits;
import com.wf.combinedassault.dynamics.part.TrackUnit;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.combinedassault.vehicle.entity.NoneVehicle;
import com.wf.combinedassault.vehicle.entity.TrackedVehicle;
import com.wf.combinedassault.vehicle.entity.WheeledVehicle;
import com.wf.combinedassault.vehicle.part.PartUnit;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import com.wf.wflib.platform.nbt.Nbt;

/**
 * Health pools of systems that are not parts, declared via {@link HitModel.Node#systemId()} or defaulted when
 * a vehicle lacks a kind it needs. Defaults have no geometry: {@code DamageSystem} routes to them by hit height
 * and side. Server authoritative; client reads {@link #toSync()} via entity data.
 */
public final class HullComponents {

    public static final HullComponents NONE = new HullComponents(List.of(), List.of(), List.of(), new float[0],
            new boolean[0]);

    private static final String HEALTH_KEY = "HullComponents";
    public static final float DEFAULT_HEALTH_SHARE = 0.3f;

    private final List<String> ids;
    private final List<ComponentKind> kinds;
    /** Pool's unit within its kind; "" = kind-wide. */
    private final List<String> units;
    private final float[] maxHealth;
    private final float[] health;
    private final boolean[] implicit;
    private boolean dirty;
    /** A strike ({@link #hurt}), not hull overflow, reached the ammunition and left it BROKEN. */
    private boolean ammoStruck;
    /** Pool behind a ship's skin the latest strike took health from, -1 = none. */
    private int holed = -1;
    private static final Set<ComponentKind> BEHIND_SKIN = EnumSet.of(ComponentKind.COMPARTMENT, ComponentKind.ENGINE,
            ComponentKind.FUEL, ComponentKind.BALLAST);
    private static final String BREACHES_KEY = "HullBreaches";
    private static final int BREACHES_PER_POOL = 2;
    /** Blocks: a strike this near an open hole only widens it. */
    private static final float BREACH_SPACING = 3;
    private final List<HullBreach> breaches = new ArrayList<>();

    private HullComponents(List<String> ids, List<ComponentKind> kinds, List<String> units, float[] maxHealth,
                           boolean[] implicit) {
        this.ids = ids;
        this.kinds = kinds;
        this.units = units;
        this.maxHealth = maxHealth;
        this.health = maxHealth.clone();
        this.implicit = implicit;
    }

    /** Node with no mesh/disc (failed load, or none declared) counts as absent, not a system. */
    public static HullComponents of(AbstractVehicle vehicle) {
        List<String> ids = new ArrayList<>();
        List<ComponentKind> kinds = new ArrayList<>();
        List<String> units = new ArrayList<>();
        List<Float> pools = new ArrayList<>();
        float vehicleHealth = vehicle.getMaxHealth();

        VehicleHits hits = vehicle.hits();
        if (hits != null) {
            for (HitModel.Node node : hits.model().nodes()) {
                boolean hittable = node.mesh().mesh() != null || node.mesh().disc() != null;
                if (hittable && node.kind() != null && node.kind().isSystem()
                        && (node.part() == null || node.mesh().module())) {
                    float health = node.mesh().health() > 0 ? node.mesh().health()
                            : Math.max(1, vehicleHealth * DEFAULT_HEALTH_SHARE);
                    pool(node.systemId(), node.kind(), node.unit(), health, ids, kinds, units, pools);
                }
            }
        }
        int declared = ids.size();
        if (!(vehicle instanceof NoneVehicle) && !declares(vehicle, kinds, ComponentKind.ENGINE)) {
            implied("engine", ComponentKind.ENGINE, vehicleHealth, ids, kinds, units, pools);
        }
        if ((vehicle instanceof TrackedVehicle || vehicle.getPartUnits().stream().anyMatch(p -> p instanceof TrackUnit))
                && !declares(vehicle, kinds, ComponentKind.TRACK)) {
            implied("left track", ComponentKind.TRACK, vehicleHealth, ids, kinds, units, pools);
            implied("right track", ComponentKind.TRACK, vehicleHealth, ids, kinds, units, pools);
        }
        if (vehicle instanceof WheeledVehicle && !declares(vehicle, kinds, ComponentKind.WHEEL)) {
            implied("wheels", ComponentKind.WHEEL, vehicleHealth, ids, kinds, units, pools);
        }
        if (ids.isEmpty()) {
            return NONE;
        }
        float[] maxHealth = new float[pools.size()];
        boolean[] implicit = new boolean[pools.size()];
        for (int i = 0; i < maxHealth.length; i++) {
            maxHealth[i] = pools.get(i);
            implicit[i] = i >= declared;
        }
        return new HullComponents(List.copyOf(ids), List.copyOf(kinds), List.copyOf(units), maxHealth, implicit);
    }

    private static boolean declares(AbstractVehicle vehicle, List<ComponentKind> kinds, ComponentKind kind) {
        if (kinds.contains(kind)) {
            return true;
        }
        for (PartUnit<?> part : vehicle.getPartUnits()) {
            if (part.getMaxHealth() > 0 && ComponentDamage.kind(part) == kind) { // = VehicleSystems.cells
                return true;
            }
        }
        return false;
    }

    private static void implied(String id, ComponentKind kind, float vehicleHealth,
                                List<String> ids, List<ComponentKind> kinds, List<String> units, List<Float> pools) {
        ids.add(id);
        kinds.add(kind);
        units.add("");
        pools.add(Math.max(1, vehicleHealth * DEFAULT_HEALTH_SHARE));
    }

    private static void pool(String id, ComponentKind kind, String unit, float health,
                             List<String> ids, List<ComponentKind> kinds, List<String> units, List<Float> pools) {
        int at = ids.indexOf(id);
        if (at >= 0) {
            // Larger pool wins, no sum: an engine split into block + radiator is not twice as tough.
            pools.set(at, Math.max(pools.get(at), health));
            return;
        }
        ids.add(id);
        kinds.add(kind);
        units.add(unit);
        pools.add(health);
    }

    public boolean isEmpty() {
        return ids.isEmpty();
    }

    public int size() {
        return ids.size();
    }

    public String id(int index) {
        return ids.get(index);
    }

    public ComponentKind kind(int index) {
        return kinds.get(index);
    }

    public String unit(int index) {
        return units.get(index);
    }

    public boolean isImplicit(int index) {
        return implicit[index];
    }

    public float health(int index) {
        return health[index];
    }

    public float maxHealth(int index) {
        return maxHealth[index];
    }

    public void setHealth(int index, float value) {
        float clamped = Mth.clamp(value, 0, maxHealth[index]);
        if (clamped != health[index]) {
            health[index] = clamped;
            dirty = true;
            if (clamped == maxHealth[index]) {
                breaches.removeIf(b -> b.pool.equals(ids.get(index)));
            }
        }
    }

    public int indexOf(String id) {
        return ids.indexOf(id);
    }

    public ComponentState state(int index) {
        float max = maxHealth[index];
        return max <= 0 ? ComponentState.PRISTINE
                : ComponentState.of(Mth.clamp(health[index] / max, 0, 1));
    }

    /** Interpolated inside its band; BROKEN = 0. */
    public float effectiveness(int index) {
        float max = maxHealth[index];
        if (max <= 0) {
            return 1;
        }
        float ratio = Mth.clamp(health[index] / max, 0, 1);
        ComponentState state = ComponentState.of(ratio);
        if (state == ComponentState.BROKEN) {
            return 0;
        }
        ComponentState above = switch (state) {
            case DAMAGED -> ComponentState.WORN;
            default -> ComponentState.PRISTINE;
        };
        float span = above.minRatio - state.minRatio;
        float within = span <= 0 ? 1 : (ratio - state.minRatio) / span;
        return Mth.lerp(Mth.clamp(within, 0, 1), state.effectiveness, above.effectiveness);
    }

    /** False when this vehicle has no such system. */
    public boolean hurt(String id, float amount) {
        int at = indexOf(id);
        if (at < 0 || amount <= 0) {
            return false;
        }
        if (BEHIND_SKIN.contains(kinds.get(at)) && kinds.contains(ComponentKind.COMPARTMENT)) {
            holed = at;
        }
        setHealth(at, health[at] - amount);
        ammoStruck |= kinds.get(at) == ComponentKind.AMMO && state(at) == ComponentState.BROKEN;
        return true;
    }

    /** Fire reached the shells: the next damage taken sets them off. */
    public void cookOff() {
        ammoStruck = true;
    }

    /** Clears it. */
    public boolean takeAmmoStruck() {
        boolean struck = ammoStruck;
        ammoStruck = false;
        return struck;
    }

    /** Clears it. */
    int takeHoled() {
        int at = holed;
        holed = -1;
        return at;
    }

    void breach(HullBreach hole) {
        int own = 0;
        for (HullBreach b : breaches) {
            if (b.point.distanceSquared(hole.point) < BREACH_SPACING * BREACH_SPACING) {
                return;
            }
            own += b.pool.equals(hole.pool) ? 1 : 0;
        }
        if (own < BREACHES_PER_POOL) {
            breaches.add(hole);
            dirty = true;
        }
    }

    public List<HullBreach> breaches() {
        return breaches;
    }

    /** Health share lost by the breach's pool. */
    public float lost(HullBreach hole) {
        int at = indexOf(hole.pool);
        return at < 0 ? 0 : 1 - health[at] / maxHealth[at];
    }

    private void saveBreaches(CompoundTag tag) {
        if (!breaches.isEmpty()) {
            ListTag list = new ListTag();
            breaches.forEach(b -> list.add(b.save()));
            tag.put(BREACHES_KEY, list);
        }
    }

    /** Known holes keep their instance. */
    private void loadBreaches(CompoundTag tag) {
        List<HullBreach> known = List.copyOf(breaches);
        breaches.clear();
        if (tag.get(BREACHES_KEY) instanceof ListTag list) {
            for (Tag entry : list) {
                HullBreach read = HullBreach.load((CompoundTag) entry);
                breaches.add(known.stream().filter(read::same).findFirst().orElse(read));
            }
        }
    }

    /** Changed since the last {@link #toSync()}. */
    public boolean dirty() {
        return dirty;
    }

    /** Every pool by id; the client's copy is rebuilt from this. */
    public CompoundTag toSync() {
        dirty = false;
        CompoundTag tag = new CompoundTag();
        for (int i = 0; i < health.length; i++) {
            tag.putFloat(ids.get(i), health[i]);
        }
        saveBreaches(tag);
        return tag;
    }

    public void fromSync(CompoundTag tag) {
        for (int i = 0; i < health.length; i++) {
            if (Nbt.contains(tag, ids.get(i))) {
                health[i] = Mth.clamp(Nbt.getFloat(tag, ids.get(i)), 0, maxHealth[i]);
            }
        }
        loadBreaches(tag);
    }

    /** Damaged pools only. */
    public void save(CompoundTag compound) {
        if (isEmpty()) {
            return;
        }
        CompoundTag stored = new CompoundTag();
        for (int i = 0; i < health.length; i++) {
            if (health[i] < maxHealth[i]) {
                stored.putFloat(ids.get(i), health[i]);
            }
        }
        saveBreaches(stored);
        if (!stored.isEmpty()) {
            compound.put(HEALTH_KEY, stored);
        }
    }

    /** This class's part of a vehicle save; null => none stored. */
    @Nullable
    public static CompoundTag stored(CompoundTag compound) {
        if (!Nbt.contains(compound, HEALTH_KEY)) {
            return null;
        }
        CompoundTag own = new CompoundTag();
        own.put(HEALTH_KEY, Nbt.getCompound(compound, HEALTH_KEY).copy());
        return own;
    }

    /** A saved id this vehicle no longer has is dropped; one it lacks stays full. */
    public void load(@Nullable CompoundTag compound) {
        if (compound == null || !Nbt.contains(compound, HEALTH_KEY)) {
            return;
        }
        CompoundTag stored = Nbt.getCompound(compound, HEALTH_KEY);
        for (int i = 0; i < health.length; i++) {
            health[i] = Nbt.contains(stored, ids.get(i))
                    ? Mth.clamp(Nbt.getFloat(stored, ids.get(i)), 0, maxHealth[i])
                    : maxHealth[i];
        }
        loadBreaches(stored);
        dirty = true;
    }

}

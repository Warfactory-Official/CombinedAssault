package com.wf.combinedassault.firecontrol;

import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.aircraft.FixedWingVehicle;
import com.wf.combinedassault.aircraft.RotaryWingVehicle;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.wflib.core.api.OrderedRegistry;
import com.wf.wflib.missile.api.InterceptTarget;
import com.wf.wflib.missile.api.InterceptTargets;
import com.wf.wflib.recon.api.ContactClass;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.AbstractGolem;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.WaterAnimal;
import net.minecraft.world.entity.ambient.AmbientCreature;
import net.minecraft.world.entity.boss.EnderDragonPart;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.npc.Npc;
import net.minecraft.world.entity.player.Player;

import java.util.Collection;
import java.util.function.Predicate;

/** What a {@link FireControl} may be set to engage; each a target-wheel wedge. Disjoint: an autonomous
 * UAV is never also aerial or ground. Universal refusals live in FireControl. */
public final class TargetClasses {

    public record TargetClass(ResourceLocation id, Predicate<Entity> test) {
    }

    /** Registration order = wedge order. */
    public static final OrderedRegistry<TargetClass> CLASSES = OrderedRegistry.create("combinedassault:fire_control_class");

    public static final ResourceLocation HOSTILE = CombinedAssault.modLocation("hostile");
    public static final ResourceLocation PASSIVE = CombinedAssault.modLocation("passive");
    public static final ResourceLocation PLAYERS = CombinedAssault.modLocation("players");
    public static final ResourceLocation AERIAL = CombinedAssault.modLocation("aerial");
    public static final ResourceLocation GROUND = CombinedAssault.modLocation("ground");
    public static final ResourceLocation AUTONOMOUS = CombinedAssault.modLocation("autonomous");
    public static final ResourceLocation MISSILES = CombinedAssault.modLocation("missiles");

    private TargetClasses() {
    }

    public static void register(ResourceLocation id, int order, Predicate<Entity> test) {
        CLASSES.register(id, order, new TargetClass(id, test));
    }

    /** DRONE class, engageable or not: still autonomous, so never aerial or ground. */
    private static boolean drone(Entity e) {
        InterceptTarget t = InterceptTargets.of(e);
        return t != null && t.interceptClass() == ContactClass.DRONE;
    }

    static {
        // dragon parts yes, the dragon body no (not hittable)
        register(HOSTILE, 0, e -> e instanceof Enemy || e instanceof EnderDragonPart);
        register(PASSIVE, 10, e -> e instanceof Animal || e instanceof AmbientCreature || e instanceof WaterAnimal
                || e instanceof Npc || e instanceof AbstractGolem);
        register(PLAYERS, 20, e -> e instanceof Player);
        register(AERIAL, 30, e -> e instanceof AbstractVehicle v && !drone(e)
                && (v instanceof FixedWingVehicle || v instanceof RotaryWingVehicle));
        register(GROUND, 40, e -> e instanceof AbstractVehicle v && !drone(e)
                && !(v instanceof FixedWingVehicle || v instanceof RotaryWingVehicle));
        register(AUTONOMOUS, 50, e -> {
            InterceptTarget t = InterceptTargets.of(e);
            return t != null && t.interceptEngageable() && t.interceptClass() == ContactClass.DRONE;
        });
        register(MISSILES, 60, e -> {
            InterceptTarget t = InterceptTargets.of(e);
            return t != null && t.interceptEngageable() && t.interceptClass() == ContactClass.MISSILE;
        });
    }

    /** Registered classes among {@code ids}, registry order. */
    public static TargetClass[] resolve(Collection<ResourceLocation> ids) {
        return CLASSES.values().stream().filter(c -> ids.contains(c.id)).toArray(TargetClass[]::new);
    }
}

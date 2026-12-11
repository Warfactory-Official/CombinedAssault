package com.wf.combinedassault.firecontrol;

import com.wf.combinedassault.CombinedAssault;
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

/** What a {@link FireControl} may be set to engage; each a probe toggle. Universal refusals live in FireControl. */
public final class TargetClasses {

    public record TargetClass(ResourceLocation id, Predicate<Entity> test) {
    }

    /** Registration order = probe row order. */
    public static final OrderedRegistry<TargetClass> CLASSES = OrderedRegistry.create("combinedassault:fire_control_class");

    public static final ResourceLocation PLAYERS = CombinedAssault.modLocation("players");
    public static final ResourceLocation PASSIVE = CombinedAssault.modLocation("passive");
    public static final ResourceLocation HOSTILE = CombinedAssault.modLocation("hostile");
    public static final ResourceLocation AIR = CombinedAssault.modLocation("air");
    public static final ResourceLocation VEHICLES = CombinedAssault.modLocation("vehicles");

    private TargetClasses() {
    }

    public static void register(ResourceLocation id, int order, Predicate<Entity> test) {
        CLASSES.register(id, order, new TargetClass(id, test));
    }

    static {
        register(PLAYERS, 0, e -> e instanceof Player);
        register(PASSIVE, 10, e -> e instanceof Animal || e instanceof AmbientCreature || e instanceof WaterAnimal
                || e instanceof Npc || e instanceof AbstractGolem);
        // dragon parts yes, the dragon body no (not hittable)
        register(HOSTILE, 20, e -> e instanceof Enemy || e instanceof EnderDragonPart);
        register(AIR, 30, e -> {
            InterceptTarget t = InterceptTargets.of(e);
            return t != null && t.interceptEngageable()
                    && (t.interceptClass() == ContactClass.MISSILE || t.interceptClass() == ContactClass.DRONE);
        });
        register(VEHICLES, 40, e -> e instanceof AbstractVehicle);
    }

    /** Registered classes among {@code ids}, registry order. */
    public static TargetClass[] resolve(Collection<ResourceLocation> ids) {
        return CLASSES.values().stream().filter(c -> ids.contains(c.id)).toArray(TargetClass[]::new);
    }
}

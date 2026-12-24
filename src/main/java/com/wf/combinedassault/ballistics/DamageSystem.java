package com.wf.combinedassault.ballistics;

import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.ballistics.addon.AddonStrike;
import com.wf.combinedassault.ballistics.addon.AddonStrikes;
import com.wf.combinedassault.ballistics.addon.IntegralEra;
import com.wf.combinedassault.ballistics.component.ComponentKind;
import com.wf.combinedassault.ballistics.component.HullBreach;
import com.wf.combinedassault.ballistics.component.HullComponents;
import com.wf.combinedassault.ballistics.component.VehicleSystems;
import com.wf.combinedassault.ballistics.event.HitVehicleEvent;
import com.wf.combinedassault.ballistics.hit.HitModel;
import com.wf.combinedassault.ballistics.hit.SurfaceMaterial;
import com.wf.combinedassault.ballistics.hit.VehicleHits;
import com.wf.combinedassault.ballistics.message.HitDetail;
import com.wf.combinedassault.ballistics.message.ServerHitEffect;
import com.wf.combinedassault.ballistics.spall.Spall;
import com.wf.combinedassault.dynamics.PhysicsHelper;
import com.wf.combinedassault.dynamics.structure.VehicleCubeOBB;
import com.wf.combinedassault.vehicle.VehicleDamageTypes;
import com.wf.combinedassault.vehicle.audio.HitSounds;
import com.wf.combinedassault.vehicle.audio.VehicleSounds;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.combinedassault.vehicle.part.PartUnit;
import com.wf.combinedassault.vehicle.util.VectorUtil;
import com.wf.wflib.armor.api.hull.HullOutcome;
import com.wf.wflib.armor.api.hull.HullResult;
import com.wf.wflib.armor.api.hull.HullWear;
import com.wf.wflib.armor.api.hull.WalkResult;
import com.wf.wflib.audio.api.AudioCategory;
import com.wf.wflib.audio.api.SoundSpec;
import com.wf.wflib.damage.api.StrikeContext;
import com.wf.wflib.damage.api.WFDamageTypes;
import com.wf.wflib.geom.api.OBB;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.scores.Team;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;

public class DamageSystem {

    public static void hurt(DamageSource damageSource, float amount, AbstractVehicle vehicle) {
        Entity driver = vehicle.getDriver();
        if (driver != null) {
            Team driverTeam = driver.getTeam();
            if (driverTeam != null) {
                Entity attacker = damageSource.getEntity();
                if (attacker != null && attacker != driver) {
                    Team attackerTeam = attacker.getTeam();
                    if (attackerTeam != null) {
                        if (!driverTeam.isAllowFriendlyFire() && driverTeam.equals(attackerTeam)) {
                            return;
                        }
                    }
                }
            }
        }
        boolean explosion = damageSource.getMsgId().equals("combinedassault.explosion");
        VehicleBlastResolver.Damage blast = explosion ? VehicleBlastResolver.pending(vehicle) : null;
        if (blast != null) {
            hurtBlast(vehicle, damageSource, blast);
            return;
        }
        double scale = 1;
        PartUnit<?> hitPartUnit = null;
        Vec3 hitPos = null;
        float caliber = 5.8f;
        AddonStrike.Lead lead = null;
        StrikeContext round = StrikeContext.of(damageSource);
        if (round != null) {
            Vec3 position = round.position();
            // Through ERA/slat: where the round met the hull, and what was left of it.
            AddonStrike.Result strike = AddonStrikes.get(round.key());
            Vec3 closestHitPos;
            if (strike != null) {
                closestHitPos = strike.hull();
                lead = strike.lead();
                amount *= strike.damageScale();
            } else {
                closestHitPos = VectorUtil.closestHullHit(vehicle, position, position.add(round.velocity()));
            }
            if (closestHitPos != null) {
                hitPos = closestHitPos;
                hitPartUnit = VectorUtil.hitPartUnit(vehicle, position, closestHitPos.add(closestHitPos.subtract(position).normalize().scale(0.1)), false);
            }
            caliber = round.threat().caliberMm();
        }
        boolean laser = damageSource.is(WFDamageTypes.LASER);
        if (damageSource.is(VehicleDamageTypes.VEHICLE_COLLISION) && damageSource.getDirectEntity() == vehicle
                || damageSource.is(VehicleDamageTypes.THERMITE)) {
            hitPos = damageSource.getSourcePosition();
        } else if (laser && damageSource.getSourcePosition() != null) {
            hitPos = VehicleBlast.nearestHullPoint(vehicle, damageSource.getSourcePosition());
        }
        if (explosion) {
            // Explosion sourcePos = where blast met hull, not the exploding entity; fallback = entity position.
            Vec3 sourcePos = damageSource.getSourcePosition();
            if (sourcePos != null) {
                hitPos = sourcePos;
            } else if (damageSource.getDirectEntity() != null) {
                hitPos = damageSource.getDirectEntity().position();
            }
        }
        struck(vehicle, hitPos, damageSource);
        if (amount < 0.1) {
            amount = 0;
        }
        // Shaped charge / EFP round: the warhead's jet resolves the armour from the detonation point; the hit itself is contact only.
        boolean jetOwned = round != null && round.threat().kind().ownsJet() && round.threat().penetrationMm() <= 0;
        if (jetOwned) {
            AddonStrikes.contact(vehicle, amount);
            amount = 0;
        }
        float incoming = amount;
        // Thermite / laser burn through: no threshold, no armour answer; hull + struck system take it whole.
        // Laser armour + mass already priced by wflib LaserDamage.
        boolean thermal = damageSource.is(VehicleDamageTypes.THERMITE) || laser;
        // null: no armour model answer (no armour, no penetration round, not a shot) => stock threshold/core-line path below.
        HullResult ballistic = Ballistics.resolve(vehicle, damageSource, amount, hitPos, lead);
        if (ballistic != null && hitPos != null) {
            IntegralEra.commit(vehicle, ballistic.walk(), hitPos);
        }
        if (ballistic == null && hitPartUnit != null && hitPartUnit.isDefensive() && !hitPartUnit.isDetached()) {
            float partUnitDamage = amount;
            if (partUnitDamage < 0.1) {
                partUnitDamage = 0;
            } else if (amount < hitPartUnit.getDefenseStats().damageThreshold) {
                partUnitDamage = 0.1f;
            }
            hitPartUnit.hurt(damageSource, partUnitDamage);
            amount = partUnitDamage * hitPartUnit.getDefenseStats().damageTransferCoefficient;
        }
        if (ballistic != null) {
            if (hitPartUnit != null && !hitPartUnit.isDetached() && ballistic.partDamage() > 0) {
                hitPartUnit.hurt(damageSource, ballistic.partDamage());
            }
            amount = ballistic.hullDamage();
        } else if (amount < vehicle.defenseStats.damageThreshold && !thermal && !jetOwned
                && !(explosion && vehicle.armorProfile != null && vehicle.armorProfile.hullDefined())) {
            amount = 0.1f;
        } else {
            if (hitPos == null) {
                scale = 0.2;
            } else if (!explosion && round != null) {
                Vec3 hitVec = round.velocity();
                OBB obb = vehicle.getMainCubeOBB().obb();
                Vec3 corePos = vehicle.relativeRotPos(new Vec3(obb.center()), false);
                Vec3 diff = corePos.subtract(hitPos);
                Vec3 cross = diff.cross(hitVec);
                double distanceToCore = cross.length() / hitVec.length();
                double distanceMax = obb.extents().get(obb.extents().maxComponent()) * 2;
                scale = (distanceMax - distanceToCore) / distanceMax;
            }
        }
        if (round != null && hitPos != null) {
            hitEffect(vehicle, round, hitPos, ballistic);
        }
        if (hitPos != null) {
            HullWear.Kind kind = round != null ? HullWear.Kind.KINETIC
                    : explosion ? HullWear.Kind.BLAST
                    : thermal ? HullWear.Kind.THERMAL
                    : damageSource.is(VehicleDamageTypes.VEHICLE_COLLISION) ? HullWear.Kind.COLLISION
                    : HullWear.Kind.OTHER;
            if (ballistic != null && !ballistic.walk().glassHits().isEmpty()) {
                chipGlass(vehicle, ballistic.walk(), incoming);
            } else {
                wearArmor(vehicle, hitPos, ballistic == null ? null : ballistic.faceNormal().toVector3f(),
                        ballistic == null ? incoming : incoming * wearShare(ballistic), kind);
            }
        }
        // Core-line falloff applies to hull only; struck system takes the hit whole.
        float systemAmount = amount;
        boolean fragments = ballistic != null && round != null && hitPos != null
                && Spall.onPenetration(vehicle, round, ballistic, incoming, systemAmount);
        if (fragments) {
            systemAmount *= Spall.DIRECT_SHARE;
        }
        amount *= (float) scale;
        if (ballistic != null) {
            amount *= ballistic.hullShare();
        }
        if (hitPos != null) {
            MutableComponent message;
            float damageScale = amount / vehicle.getMaxHealth();
            if (damageScale >= 0.5) {
                unvoicedHit(vehicle, round, hitPos, VehicleSounds.HIT_BIG);
                message = Component.translatable("message.vehicle.damage_system.critical");
            } else if (damageScale >= 0.25) {
                unvoicedHit(vehicle, round, hitPos, VehicleSounds.HIT_MED);
                message = Component.translatable("message.vehicle.damage_system.hurt");
            } else if (damageScale > 0 || ballistic != null) {
                // Zero-damage bounce still reported, not dropped.
                unvoicedHit(vehicle, round, hitPos, VehicleSounds.HIT_SMALL);
                message = Component.translatable("message.vehicle.damage_system.hit");
            } else {
                return;
            }
            if (ballistic != null) {
                // Overrides hit-size message: plate outcome is what matters for a bounce.
                message = Component.translatable(HitOutcomes.translationKey(ballistic.outcome()));
            }
            if (round != null && round.shooter() != null) {
                HitVehicleEvent hitVehicleEvent = new HitVehicleEvent(round.shooter().getUUID(),
                        vehicle.getId(),
                        hitPos,
                        round.velocity(),
                        caliber,
                        amount,
                        message,
                        ballistic == null ? null : HitDetail.of(ballistic, amount, fragments));
                NeoForge.EVENT_BUS.post(hitVehicleEvent);
            } else if (damageSource.getDirectEntity() instanceof AbstractVehicle && damageSource.getDirectEntity() != vehicle
                    && damageSource.getEntity() instanceof ServerPlayer serverPlayer) {
                Vec3 direction = vehicle.getBoundingBox().getCenter().subtract(hitPos).normalize();
                if (explosion) {
                    message = message.append(" ").append(Component.translatable("message.vehicle.damage_system.explosion").withStyle(ChatFormatting.YELLOW));
                }
                HitVehicleEvent hitVehicleEvent = new HitVehicleEvent(serverPlayer.getUUID(),
                        vehicle.getId(),
                        hitPos,
                        direction,
                        caliber,
                        amount,
                        message);
                NeoForge.EVENT_BUS.post(hitVehicleEvent);
            }
        } else {
            vehicle.playSound(vehicle.getHurtSound(damageSource), 2, 1);
        }
        // Hull-geometry systems (track/engine deck/fuel cell) add a failure mode; do not reduce hull damage.
        hurtHullSystem(vehicle, hitPos, damageSource, systemAmount, ballistic);
        HullBreach.strike(vehicle, hitPos, ballistic != null ? ballistic.normal() : round != null ? round.velocity().reverse() : null);
        CombinedAssault.LOGGER.debug("{} damaged by {} with amount: {}", vehicle, damageSource, amount);
        float hull = vehicle.getHealth() - amount;
        vehicle.setHealth(Math.max(0, hull));
        if (hull < 0 && !vehicle.isDestroyed()) {
            VehicleSystems.overflow(vehicle, -hull);
        }
    }

    /** A round is voiced by its strike ({@link #hitEffect}). */
    private static void unvoicedHit(AbstractVehicle vehicle, @Nullable StrikeContext round, Vec3 at, SoundSpec sound) {
        if (round == null) {
            VehicleSounds.at(vehicle, at, sound, AudioCategory.WEAPONS);
        }
    }

    private static void struck(AbstractVehicle vehicle, @Nullable Vec3 at, DamageSource source) {
        Vec3 from = at != null ? at : source.getSourcePosition();
        if (from != null) {
            vehicle.struckAt(from);
        }
    }

    /**
     * Resolved blast ({@link VehicleBlastResolver}): hull + part damage as priced per ray, internal systems already
     * hurt by the resolver. Unarmoured hulls keep the legacy threshold.
     */
    private static void hurtBlast(AbstractVehicle vehicle, DamageSource damageSource, VehicleBlastResolver.Damage blast) {
        struck(vehicle, blast.at, damageSource);
        HullBreach.strike(vehicle, blast.at, blast.normal == null ? null : new Vec3(blast.normal));
        float amount = blast.hull;
        if (amount < 0.1) {
            amount = 0;
        } else if (!blast.armoured && amount < vehicle.defenseStats.damageThreshold) {
            amount = 0.1f;
        }
        for (var part : blast.parts.entrySet()) {
            if (!part.getKey().isDetached() && part.getValue() > 0) {
                part.getKey().hurt(damageSource, part.getValue());
            }
        }
        if (blast.at != null && blast.incoming > 0) {
            wearArmor(vehicle, blast.at, blast.normal, blast.incoming, HullWear.Kind.BLAST);
        }
        if (blast.at != null) {
            float damageScale = amount / vehicle.getMaxHealth();
            if (damageScale >= 0.5) {
                VehicleSounds.at(vehicle, blast.at, VehicleSounds.HIT_BIG, AudioCategory.WEAPONS);
            } else if (damageScale >= 0.25) {
                VehicleSounds.at(vehicle, blast.at, VehicleSounds.HIT_MED, AudioCategory.WEAPONS);
            } else if (damageScale > 0) {
                VehicleSounds.at(vehicle, blast.at, VehicleSounds.HIT_SMALL, AudioCategory.WEAPONS);
            }
        }
        float hull = vehicle.getHealth() - amount;
        vehicle.setHealth(Math.max(0, hull));
        if (hull < 0 && !vehicle.isDestroyed()) {
            VehicleSystems.overflow(vehicle, -hull);
        }
    }

    /** Chips every brittle plate the shot line met; the hull region under the entry is not worn. */
    private static void chipGlass(AbstractVehicle vehicle, WalkResult walk, float damage) {
        for (WalkResult.GlassHit hit : walk.glassHits()) {
            vehicle.plateWear().hit(hit.plate(), hit.node(), hit.rest(), damage, hit.nominal());
        }
    }

    /** {@code min(1, pen / effective)^2}: crater grows faster than depth. 5.56 vs 80 mm ~25000 rounds to the floor, was ~100. */
    static float wearShare(HullResult r) {
        float k = Math.min(1.0f, r.ratio());
        return k * k;
    }

    /** Wears the armour region at {@code at}; no profile / unarmoured face => nothing. */
    public static void wearArmor(AbstractVehicle vehicle, Vec3 at, @Nullable Vector3f normal, float damage,
                                 HullWear.Kind kind) {
        if (vehicle.armorProfile == null || !vehicle.armorProfile.hullDefined()) {
            return;
        }
        int region = HullWear.region(vehicle.mainBox(), at, normal);
        if (region >= 0) {
            vehicle.hullWear().apply(region, damage, kind,
                    vehicle.armorProfile.nominal(HullWear.face(region).profile));
        }
    }

    /** Surface effects of a round strike: struck face's normal + material from the hit mesh (else away from the shot). */
    private static void hitEffect(AbstractVehicle vehicle, StrikeContext round, Vec3 hitPos,
                                  @Nullable HullResult ballistic) {
        Vec3 direction = round.velocity().lengthSqr() < 1.0e-8 ? new Vec3(0, -1, 0) : round.velocity().normalize();
        VehicleHits.Hit surface = vehicle.hits() == null ? null
                : vehicle.hits().surface(hitPos.subtract(direction.scale(0.5)), hitPos.add(direction.scale(0.1)));
        Vec3 normal = ballistic != null ? ballistic.normal()
                : surface != null ? new Vec3(surface.normal()) : direction.reverse();
        Vec3 point = surface != null ? surface.point() : hitPos;
        HullOutcome outcome = ballistic == null ? null : ballistic.outcome();
        SurfaceMaterial material = surface != null ? surface.material() : SurfaceMaterial.STEEL;
        VehicleSounds.at(vehicle, point, HitSounds.strike(material, round.threat().kind(), round.threat().caliberMm(),
                outcome), AudioCategory.WEAPONS);
        PacketDistributor.sendToPlayersTrackingEntity(vehicle, new ServerHitEffect(vehicle.getId(),
                point, direction, normal, outcome, material,
                round.threat().kind(), round.threat().caliberMm(),
                ballistic == null ? 0 : ballistic.nominalThickness()));
    }

    /**
     * Piece found by the armour model's own trace (shot's line); blast (no line) traces hit->core instead. Resolved
     * shot ({@code ballistic}): {@link #hurtResolved}.
     */
    private static void hurtHullSystem(AbstractVehicle vehicle, @Nullable Vec3 hitPos,
                                       DamageSource damageSource, float amount, @Nullable HullResult ballistic) {
        HullComponents systems = vehicle.hullComponents();
        if (systems.isEmpty() || hitPos == null || amount <= 0) {
            return;
        }
        Vec3 from;
        Vec3 to;
        StrikeContext round = StrikeContext.of(damageSource);
        if (ballistic != null && round != null && round.velocity().lengthSqr() > 1.0e-6) {
            hurtResolved(vehicle, systems, round.position(), round.velocity().normalize(), ballistic, hitPos, amount);
            return;
        }
        if (round != null && round.velocity().lengthSqr() > 1.0e-6) {
            Vec3 direction = round.velocity().normalize();
            from = hitPos.subtract(direction.scale(0.1));
            to = hitPos.add(direction.scale(0.1));
        } else if (vehicle.getMainCubeOBB() != null) {
            Vec3 core = new Vec3(vehicle.getMainCubeOBB().obb().centerX(),
                    vehicle.getMainCubeOBB().obb().centerY(),
                    vehicle.getMainCubeOBB().obb().centerZ());
            if (core.distanceToSqr(hitPos) < 1.0e-6) {
                return;
            }
            from = hitPos;
            to = core;
        } else {
            return;
        }
        VehicleHits hits = vehicle.hits();
        if (hits != null) {
            hurtHitSystem(vehicle, hits, systems, hitPos, from, to, amount);
            return;
        }
        hurtImplicit(vehicle, systems, hitPos, amount, true);
    }

    private static final ThreadLocal<List<VehicleHits.Hit>> MODULES = ThreadLocal.withInitial(ArrayList::new);

    /**
     * Resolved shot: the struck drawn node's own system (track, wheel, rotor, barrel) takes the hull damage; only
     * {@link HullResult#through} reaches modules, in line order: each takes {@code amount x budget left / interiorPen}
     * and spends its {@code rha}; the round ends where the budget does. No module reached => implicit pools: running
     * gear always, engine only when through.
     */
    static void hurtResolved(AbstractVehicle vehicle, HullComponents systems, Vec3 start, Vec3 dir,
                             HullResult ballistic, Vec3 hitPos, float amount) {
        Vec3 from = hitPos.subtract(dir.scale(0.1));
        VehicleHits hits = vehicle.hits();
        boolean through = ballistic.through();
        if (hits == null) {
            hurtImplicit(vehicle, systems, hitPos, amount, through);
            return;
        }
        if (through && hurtModules(vehicle, hits, systems, start, ballistic, from, dir, amount)) {
            return;
        }
        VehicleHits.Hit surface = hits.surface(from, hitPos.add(dir.scale(0.1)));
        if (surface != null) {
            HitModel.Node node = hits.model().nodes().get(surface.node());
            if (node.part() != null) {
                return;
            }
            if (node.kind() != null && systems.hurt(node.systemId(), amount)) {
                return;
            }
        }
        hurtImplicit(vehicle, systems, hitPos, amount, through);
    }

    private static boolean hurtModules(AbstractVehicle vehicle, VehicleHits hits, HullComponents systems,
                                       Vec3 start, HullResult ballistic, Vec3 from, Vec3 dir, float amount) {
        List<VehicleHits.Hit> found = MODULES.get();
        found.clear();
        hits.modules(from, from.add(dir.scale(Math.max(1.0, vehicle.getStructureLength()))), found);
        WalkResult walk = ballistic.walk();
        float interior = ballistic.interiorPen();
        float spent = 0;
        boolean reached = false;
        for (VehicleHits.Hit module : found) {
            float left = walk.residualAt((float) start.distanceTo(module.point()), ballistic.penetration()) - spent;
            if (left <= 0) {
                break;
            }
            HitModel.Node node = hits.model().nodes().get(module.node());
            reached |= systems.hurt(node.systemId(), amount * Math.min(1.0f, left / interior));
            spent += hits.moduleRha(module.node());
        }
        found.clear();
        return reached;
    }

    /**
     * Hit geometry: the first {@code hit_*} module along the shot's onward line (a blast: toward the core); else the
     * struck surface node's own system (rotor, track...); else the implicit pools. Part-owned surface = the part's.
     */
    private static void hurtHitSystem(AbstractVehicle vehicle, VehicleHits hits, HullComponents systems, Vec3 hitPos,
                                      Vec3 from, Vec3 to, float amount) {
        if (to.distanceToSqr(from) < 1.0e-12) {
            return;
        }
        Vec3 onward = to.subtract(from).normalize();
        Vec3 beyond = from.add(onward.scale(Math.max(to.distanceTo(from), vehicle.getStructureLength())));
        VehicleHits.Hit module = hits.module(from, beyond);
        if (module != null && systems.hurt(hits.model().nodes().get(module.node()).systemId(), amount)) {
            return;
        }
        VehicleHits.Hit surface = hits.surface(from, to);
        if (surface != null) {
            HitModel.Node node = hits.model().nodes().get(surface.node());
            if (node.part() != null) {
                return;
            }
            if (node.kind() != null && systems.hurt(node.systemId(), amount)) {
                return;
            }
        }
        hurtImplicit(vehicle, systems, hitPos, amount, true);
    }

    /** Low third of the main box = running gear on this side, and rest of the hull = {@link #ENGINE_SHARE} to the engine. */
    private static final double RUNNING_GEAR_BAND = 1.0 / 3.0;
    private static final float ENGINE_SHARE = 0.25f;

    /**
     * Default pools (no geometry, {@link HullComponents#isImplicit}): routed by where on the main box the hit is.
     *
     * @param internal the shot got behind the armour: the engine pool is reachable
     */
    private static void hurtImplicit(AbstractVehicle vehicle, HullComponents systems, Vec3 hitPos, float amount,
                                     boolean internal) {
        if (vehicle.getMainCubeOBB() == null) {
            return;
        }
        OBB main = vehicle.getMainCubeOBB().obb();
        Vector3f[] axes = main.getAxes();
        // Double until projected: world coords lose the offset in float far out.
        double rx = hitPos.x - main.centerX();
        double ry = hitPos.y - main.centerY();
        double rz = hitPos.z - main.centerZ();
        double localX = rx * axes[0].x + ry * axes[0].y + rz * axes[0].z;
        double localY = rx * axes[1].x + ry * axes[1].y + rz * axes[1].z;
        boolean low = localY < -main.extents().y + 2 * main.extents().y * RUNNING_GEAR_BAND;
        for (int i = 0; i < systems.size(); i++) {
            if (!systems.isImplicit(i)) {
                continue;
            }
            ComponentKind kind = systems.kind(i);
            if (kind == ComponentKind.ENGINE && !low && internal) {
                systems.setHealth(i, systems.health(i) - amount * ENGINE_SHARE);
            } else if (low && kind == ComponentKind.WHEEL) {
                systems.setHealth(i, systems.health(i) - amount);
            } else if (low && kind == ComponentKind.TRACK) {
                // +X = port = left
                VehicleSystems.Side side = localX >= 0 ? VehicleSystems.Side.LEFT : VehicleSystems.Side.RIGHT;
                if (systems.id(i).startsWith(side == VehicleSystems.Side.LEFT ? "left" : "right")) {
                    systems.setHealth(i, systems.health(i) - amount);
                }
            }
        }
    }

    /** m/s vertical at touchdown: below = unhurt; at lethal, 2x max health (hull + overflow onto every system). */
    private static final double LANDING_SAFE = 9, LANDING_LETHAL = 25;

    /**
     * Ground vehicle touching down from a fall; sprung hulls land on suspension, which never reports a contact impact.
     * @param fall blocks/tick downward on the last airborne tick
     */
    public static void landingHurt(AbstractVehicle vehicle, double fall) {
        double speed = fall * PhysicsHelper.TICKS_PER_SECOND;
        if (speed <= LANDING_SAFE) {
            return;
        }
        double excess = (speed - LANDING_SAFE) / (LANDING_LETHAL - LANDING_SAFE);
        VehicleCubeOBB main = vehicle.getMainCubeOBB();
        Vec3 at = main == null ? vehicle.position()
                : main.obb().centerVec().subtract(0, main.obb().extents().y, 0);
        vehicle.hurt(VehicleDamageTypes.Sources.vehicleCollision(vehicle.level().registryAccess(), vehicle, vehicle.getDriver(), at),
                (float) (excess * excess * 2 * vehicle.getMaxHealth()));
    }

    /** @param at world contact centroid: full hull damage + the struck system, not the positionless 0.2 */
    public static void impactHurt(double velocityDiff, Vec3 at, AbstractVehicle vehicle) {
        velocityDiff *= 20;
        float damage = (float) (0.5 * (vehicle.physicsEngine.mass / PhysicsHelper.KILOGRAMS_PER_TONNE) * velocityDiff * velocityDiff * vehicle.defenseStats.impactMultiplier);
        vehicle.hurt(VehicleDamageTypes.Sources.vehicleCollision(vehicle.level().registryAccess(), vehicle, vehicle.getDriver(), at), damage);
    }

}

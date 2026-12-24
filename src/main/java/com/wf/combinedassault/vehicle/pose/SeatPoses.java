package com.wf.combinedassault.vehicle.pose;

import com.wf.ahf.geometry.Obb;
import com.wf.ahf.hook.AhfHooks;
import com.wf.ahf.pose.PoseLibrary;
import com.wf.ahf.rig.HumanoidRig;
import com.wf.ahf.stance.AhfStances;
import com.wf.ahf.stance.Stance;
import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.vehicle.ThirdPersonRules;
import com.wf.combinedassault.vehicle.crew.CrewRole;
import com.wf.combinedassault.vehicle.crew.CrewRules;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3d;
import org.joml.Vector3d;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.*;

/**
 * Rider pose = AHF {@link PoseLibrary} set per seat ({@code ride_lower} + {@code hold_upper}): server rig and AHF
 * {@code RenderPose} play the same clips. Part {@code pose}, else driver seat => {@code drive} ({@code pilot} on
 * aircraft), other => {@code sit}. {@link Tilt}: vehicle pitch / roll on the rig, as the rider render.
 */
public final class SeatPoses {

    /** Head turn of a seated rider, deg. */
    private static final float NECK = 75;
    private static final Map<String, ResourceLocation> SETS = new LinkedHashMap<>();

    static {
        for (String name : new String[]{"sit", "drive", "pilot", "stand", "kneel", "recline", "prone"}) {
            SETS.put(name, CombinedAssault.modLocation("seat_" + name));
        }
    }

    public static Collection<ResourceLocation> setIds() {
        return Collections.unmodifiableCollection(SETS.values());
    }

    public static ResourceLocation set(String name) {
        return SETS.get(name);
    }

    public static boolean hasSet(String name) {
        return SETS.containsKey(name);
    }

    public static Set<String> setNames() {
        return Collections.unmodifiableSet(SETS.keySet());
    }

    private SeatPoses() {
    }

    /** Mod construction, both sides. */
    public static void register() {
        SETS.values().forEach(SeatPoses::load);
        // TODO: AhfHooks pose sets are first-non-null => a gun set registered earlier (MineAssault) wins over the
        //  seat set when the rider holds a gun; no priority in AHF.
        AhfHooks.addPoseSet(SeatPoses::of);
        AhfStances.register(new Tilt());
    }

    private static void load(ResourceLocation id) {
        String path = "/assets/" + id.getNamespace() + "/animations/" + id.getPath() + ".glb";
        try (InputStream in = SeatPoses.class.getResourceAsStream(path)) {
            if (in == null) {
                throw new IllegalStateException("missing " + path);
            }
            PoseLibrary.register(id, in);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Nullable
    public static ResourceLocation of(LivingEntity entity) {
        if (!(entity instanceof Player) || !(entity.getVehicle() instanceof AbstractVehicle vehicle)
                || vehicle.getDetachedBodyAnchor(entity) != null) {
            return null;
        }
        for (AbstractVehicle.Seat seat : vehicle.seats) {
            if (seat.passengerId == entity.getId()) {
                return SETS.get(name(vehicle, seat));
            }
        }
        return null;
    }

    private static String name(AbstractVehicle vehicle, AbstractVehicle.Seat seat) {
        String declared = seat.partUnit.getData().getPose();
        if (declared != null) {
            return declared;
        }
        if (!CrewRules.roles(seat).contains(CrewRole.DRIVER)) {
            return "sit";
        }
        return ThirdPersonRules.classOf(vehicle).equals("aircraft") ? "pilot" : "drive";
    }

    /** Drawn head yaw off the body for a view {@code yaw} off it, -180..180; eases to the front toward 180: no flick there. */
    public static float neck(float yaw) {
        return Math.copySign(Math.min(Math.min(Math.abs(yaw), NECK), (180 - Math.abs(yaw)) * 2), yaw);
    }

    /** Rig frame: x right, y up, z front, origin = feet, yaw = {@code yBodyRot} (AHF {@code HitboxApi}). */
    static final class Tilt implements Stance {

        @Override
        public String id() {
            return CombinedAssault.MOD_ID + ":vehicle_tilt";
        }

        @Override
        public boolean upright() {
            return true;
        }

        @Override
        public boolean appliesTo(LivingEntity entity) {
            return entity.getRootVehicle() != entity && entity.getRootVehicle() instanceof AbstractVehicle vehicle
                    && vehicle.getDetachedBodyAnchor(entity) == null;
        }

        @Override
        public void apply(LivingEntity entity, HumanoidRig.LocalRig rig) {
            AbstractVehicle vehicle = (AbstractVehicle) entity.getRootVehicle();
            if (vehicle.getXRot() == 0 && vehicle.getZRot() == 0) {
                return;
            }
            double yaw = Math.toRadians(vehicle.getYRot());
            // LivingEntityRendererMixin: Ry(-yaw) Rx(pitch) Rz(roll) Ry(yaw) ahead of the vanilla body yaw.
            Matrix3d tilt = new Matrix3d().rotationY(-yaw).rotateX(Math.toRadians(vehicle.getXRot()))
                    .rotateZ(Math.toRadians(vehicle.getZRot())).rotateY(yaw);
            Matrix3d toWorld = new Matrix3d().rotationY(Math.toRadians(-entity.yBodyRot)).scale(-1, 1, 1);
            Matrix3d local = new Matrix3d(toWorld).invert().mul(tilt).mul(toWorld);
            for (HumanoidRig.LocalRig.Slot slot : HumanoidRig.LocalRig.SLOTS) {
                Obb o = slot.get(rig);
                slot.set(rig, new Obb(turn(local, o.center()), turn(local, o.axisX()), turn(local, o.axisY()),
                        turn(local, o.axisZ()), o.half(), o.limb()));
            }
        }

        private static Vec3 turn(Matrix3d m, Vec3 v) {
            Vector3d out = m.transform(new Vector3d(v.x, v.y, v.z));
            return new Vec3(out.x, out.y, out.z);
        }
    }
}

package com.wf.combinedassault.pack;

import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.pack.serialize.GsonUtil;
import com.wf.combinedassault.pack.weapon.VehicleWeaponType;
import com.wf.combinedassault.weapon.*;
import com.wf.combinedassault.weapon.data.*;
import net.minecraft.resources.ResourceLocation;

import java.util.List;

public class VehicleWeaponTypes {

    public static final ResourceLocation CANNON = CombinedAssault.modLocation("cannon");
    public static final ResourceLocation ROCKET = CombinedAssault.modLocation("rocket");
    public static final ResourceLocation GRENADE = CombinedAssault.modLocation("grenade");
    public static final ResourceLocation AERIAL_BOMB = CombinedAssault.modLocation("aerial_bomb");
    public static final ResourceLocation DECOY_FLARE = CombinedAssault.modLocation("decoy_flare");

    public static void registerTypes() {
        register(
                "missile", json -> GsonUtil.GSON.fromJson(json, VehicleMissileWeaponData.class), VehicleMissile::new
        );

        register(
                "laser", json -> GsonUtil.GSON.fromJson(json, VehicleLaserWeaponData.class),
                VehicleLaser::new
        );

        register(
                "tool", json -> GsonUtil.GSON.fromJson(json, VehicleToolWeaponData.class), VehicleTool::new
        );

        register(
                "jammer", json -> GsonUtil.GSON.fromJson(json, VehicleJammerWeaponData.class), VehicleJammer::new
        );

        register(
                "spray_pod", json -> GsonUtil.GSON.fromJson(json, VehicleSprayPodWeaponData.class), VehicleSprayPod::new
        );

        register(
                "spray_jet", json -> GsonUtil.GSON.fromJson(json, VehicleSprayPodWeaponData.class), VehicleSprayJet::new
        );

        for (ResourceLocation type : List.of(CANNON, ROCKET, GRENADE, AERIAL_BOMB, DECOY_FLARE)) {
            VehicleWeaponTypes.<VehicleLoadedWeapon, BaseVehicleWeaponData>register(
                    type.getPath(), json -> GsonUtil.GSON.fromJson(json, BaseVehicleWeaponData.class),
                    (vehicle, unit, index, data, serializeId) ->
                            new VehicleLoadedWeapon(type, vehicle, unit, index, data, serializeId)
            );
        }
    }

    private static <T extends AbstractVehicleWeapon<D>, D extends BaseVehicleWeaponData> void register(
            String name,
            VehicleWeaponType.DataSerializer<D> dataSerializer,
            VehicleWeaponType.WeaponUnitFactory<T, D> factory
    ) {
        VehicleWeaponType<T, D> type = VehicleWeaponType.Builder.<T, D>of(CombinedAssault.modLocation(name))
                .setDataSerializer(dataSerializer)
                .setFactory(factory)
                .build();
        PackTypes.VEHICLE_WEAPONS.register(type.id(), type);
    }

}

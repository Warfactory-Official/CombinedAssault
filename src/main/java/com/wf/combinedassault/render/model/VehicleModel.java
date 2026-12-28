package com.wf.combinedassault.render.model;

import net.minecraft.resources.ResourceLocation;
import org.joml.Vector3f;

/** A display's glTF, shared by every vehicle wearing it; per-vehicle pose lives in {@link VehicleModelInstance}. */
public interface VehicleModel {

    ResourceLocation modelPath();

    /** Bone name -> index of every {@link com.maydaymemory.mae.basic.Pose} applied to an instance. */
    BoneIndexProvider boneIndexProvider();

    /** Width, height and length of a carried round in the bone's frame. Zero if unavailable. */
    default Vector3f storeSize(int bone) {
        return new Vector3f();
    }

    /** Fresh instance in the bind pose; one per vehicle. */
    VehicleModelInstance createInstance();
}

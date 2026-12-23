package com.wf.combinedassault.walker;

import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.wflib.physics.api.DeckFrame;
import com.wf.wflib.physics.api.DeckSnapshot;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3d;

/** Any vehicle's solid pieces, not only carrier decks. */
record HullFooting(AbstractVehicle hull) implements Footing {
    @Override
    public int id() {
        return hull.getId();
    }

    @Override
    public Vec3 world(Vec3 local) {
        DeckSnapshot deck = hull.deckSnapshot();
        return vec(DeckFrame.toWorld(deck.rotation(), deck.pivotX(), deck.pivotY(), deck.pivotZ(), local.x, local.y, local.z, new Vector3d()));
    }

    @Override
    public Vec3 local(Vec3 world) {
        DeckSnapshot deck = hull.deckSnapshot();
        return vec(DeckFrame.toLocal(deck.inverse(), deck.pivotX(), deck.pivotY(), deck.pivotZ(), world.x, world.y, world.z, new Vector3d()));
    }

    @Override
    public boolean present() {
        return !hull.isRemoved();
    }

    @Override
    public Footing frozen() {
        DeckSnapshot deck = hull.deckSnapshot();
        return new Frozen(id(), new Quaternionf(deck.rotation()), new Vec3(deck.pivotX(), deck.pivotY(), deck.pivotZ()));
    }

    private static Vec3 vec(Vector3d v) {
        return new Vec3(v.x, v.y, v.z);
    }

    private record Frozen(int id, Quaternionf rotation, Vec3 pivot) implements Footing {
        @Override
        public Vec3 world(Vec3 local) {
            return vec(DeckFrame.toWorld(rotation, pivot.x, pivot.y, pivot.z, local.x, local.y, local.z, new Vector3d()));
        }

        @Override
        public Vec3 local(Vec3 world) {
            return vec(DeckFrame.toLocal(new Quaternionf(rotation).conjugate(), pivot.x, pivot.y, pivot.z, world.x, world.y, world.z, new Vector3d()));
        }
    }
}

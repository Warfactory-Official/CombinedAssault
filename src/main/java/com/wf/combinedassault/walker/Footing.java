package com.wf.combinedassault.walker;

import net.minecraft.world.phys.Vec3;

/** What a foot stands on. Steps are planned in its frame: a planted foot rides along with no resync. */
interface Footing {
    Footing GROUND = new Footing() {
        @Override
        public int id() {
            return -1;
        }

        @Override
        public Vec3 world(Vec3 local) {
            return local;
        }

        @Override
        public Vec3 local(Vec3 world) {
            return world;
        }
    };

    /** Entity id; -1 the ground. */
    int id();

    Vec3 world(Vec3 local);

    Vec3 local(Vec3 world);

    default boolean present() {
        return true;
    }

    /** As it lies now. */
    default Footing frozen() {
        return this;
    }
}

package com.wf.combinedassault.render.gem.ship;

import com.wf.combinedassault.render.gem.ship.ShipPlan.Dock;
import net.minecraft.util.Mth;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/** Floating dock and its gantry cranes, to a ship's measure: boxes, one texture tile a block. */
@OnlyIn(Dist.CLIENT)
final class DockMesh {

    /** Skins. */
    static final int HULL = 0;
    static final int CRANE = 1;

    private static final int PLAIN = 0xFFFFFFFF;
    private static final int TIMBER = 0xFFA07C54;
    private static final int HATCH = 0xFF505050;
    private static final int DARK = 0xFF707070;
    private static final int YELLOW = 0xFFE8B43C;
    /** Slots a crane: legs and bridge, trolley, cable, hook. */
    private static final int PARTS = 4;

    private final ShipPlan plan;
    private final float girder;
    private final float runner;

    DockMesh(ShipPlan plan) {
        this.plan = plan;
        girder = Math.clamp((plan.hi.z - plan.lo.z) / 320, 0.14f, 0.8f);
        runner = plan.dock.bridge() + 3 * girder;
    }

    SlotMesh bake() {
        Dock d = plan.dock;
        SlotMesh out = new SlotMesh(1 + PARTS * plan.cranes);
        float length = plan.hi.z - plan.lo.z, thick = Math.clamp(length / 60, 0.35f, 3), outer = d.inner() + d.wall();
        box(out, 0, HULL, PLAIN, -outer, d.deck() - thick, d.from(), outer, d.deck(), d.to());
        int ribs = Math.max(4, Math.round((d.to() - d.from()) / Math.clamp(length / 20, 2, 8)));
        float proud = thick * 0.2f, half = thick * 0.18f;
        for (int side = -1; side <= 1; side += 2) {
            box(out, 0, HULL, PLAIN, side * d.inner(), d.deck(), d.from(), side * outer, d.top(), d.to());
            for (int k = 0; k <= ribs; k++) {
                float z = Mth.lerp((float) k / ribs, d.from() + half, d.to() - half);
                box(out, 0, HULL, DARK, side * outer, d.deck() - thick, z - half, side * (outer + proud), d.top(), z + half);
                box(out, 0, HULL, DARK, side * d.inner(), d.deck(), z - half, side * (d.inner() - proud), d.top(), z + half);
            }
            float rail = side * legs();
            box(out, 0, HULL, DARK, rail - girder * 0.6f, d.top(), d.from(), rail + girder * 0.6f, d.top() + girder * 0.3f, d.to());
            for (int c = 0; c < plan.cranes; c++) {
                float z = Mth.lerp((c + 0.5f) / plan.cranes, plan.lo.z, plan.hi.z), x = side * (d.inner() + d.wall() * 0.42f);
                box(out, 0, HULL, HATCH, x - d.wall() * 0.28f, d.top(), z - d.wall() * 0.5f, x + d.wall() * 0.28f, d.top() + 0.04f, z + d.wall() * 0.5f);
            }
        }
        float foot = Math.clamp(length / 90, 0.2f, 1.6f) * 0.5f;
        for (ShipPlan.Block block : plan.blocks) {
            if (block.top() > d.deck() + 0.05f) {
                box(out, 0, HULL, TIMBER, block.x() - foot, d.deck(), block.z() - foot * 1.4f, block.x() + foot, block.top(), block.z() + foot * 1.4f);
            }
        }
        for (int c = 0; c < plan.cranes; c++) {
            crane(out, 1 + c * PARTS);
        }
        return out.bake();
    }

    private float legs() {
        return plan.dock.inner() + plan.dock.wall() * 0.85f;
    }

    private void crane(SlotMesh out, int slot) {
        Dock d = plan.dock;
        float g = girder, x = legs(), low = d.top() + g * 0.3f;
        for (int end = -1; end <= 1; end += 2) {
            float z = end * 2 * g;
            box(out, slot, CRANE, YELLOW, -x - g, d.bridge(), z - g * 0.6f, x + g, runner, z + g * 0.6f);
            for (int side = -1; side <= 1; side += 2) {
                box(out, slot, CRANE, YELLOW, side * x - g * 0.6f, low + g, z - g * 0.6f, side * x + g * 0.6f, d.bridge(), z + g * 0.6f);
            }
        }
        for (int side = -1; side <= 1; side += 2) {
            box(out, slot, CRANE, DARK, side * x - g * 0.8f, low, -3 * g, side * x + g * 0.8f, low + g, 3 * g);
            box(out, slot, CRANE, YELLOW, side * x - g * 0.5f, d.bridge() - 2 * g, -2 * g, side * x + g * 0.5f, d.bridge() - g, 2 * g);
        }
        box(out, slot + 1, CRANE, DARK, -2 * g, runner, -2.8f * g, 2 * g, runner + 1.4f * g, 2.8f * g);
        float rope = Math.max(0.025f, g * 0.14f);
        box(out, slot + 2, CRANE, HATCH, -rope, 0, -rope, rope, 1, rope);
        box(out, slot + 3, CRANE, DARK, -g, 0, -g, g, g * 0.8f, g);
    }

    boolean place(int slot, ShipMotion motion, float progress, Matrix4f out) {
        if (slot == 0) {
            out.identity();
            return true;
        }
        Vector3f hook = motion.hook((slot - 1) / PARTS, progress, new Vector3f());
        float top = hook.y + girder * 0.8f;
        switch ((slot - 1) % PARTS) {
            case 0 -> out.translation(0, 0, hook.z);
            case 1 -> out.translation(hook.x, 0, hook.z);
            case 2 -> out.translation(hook.x, top, hook.z).scale(1, Math.max(0.01f, runner - top), 1);
            default -> out.translation(hook);
        }
        return true;
    }

    private static void box(SlotMesh out, int slot, int skin, int color, float ax, float ay, float az, float bx, float by, float bz) {
        float[] lo = {Math.min(ax, bx), Math.min(ay, by), Math.min(az, bz)}, hi = {Math.max(ax, bx), Math.max(ay, by), Math.max(az, bz)};
        float[] v = new float[4 * ShipPlan.STRIDE];
        for (int axis = 0; axis < 3; axis++) {
            int across = axis == 0 ? 2 : 0, up = axis == 1 ? 2 : 1;
            for (int end = -1; end <= 1; end += 2) {
                for (int k = 0; k < 4; k++) {
                    int at = k * ShipPlan.STRIDE;
                    v[at + axis] = end > 0 ? hi[axis] : lo[axis];
                    v[at + across] = k == 1 || k == 2 ? hi[across] : lo[across];
                    v[at + up] = k > 1 ? hi[up] : lo[up];
                    for (int n = 0; n < 3; n++) {
                        v[at + 3 + n] = n == axis ? end : 0;
                    }
                    v[at + 6] = v[at + across] - lo[across];
                    v[at + 7] = hi[up] - v[at + up];
                }
                // across x up points along +z for axis 2, along -x and -y for the others.
                boolean front = end > 0 == (axis == 2);
                int s = ShipPlan.STRIDE;
                out.triangle(slot, skin, v, 0, front ? s : 2 * s, front ? 2 * s : s, color, false);
                out.triangle(slot, skin, v, 0, front ? 2 * s : 3 * s, front ? 3 * s : 2 * s, color, false);
            }
        }
    }
}

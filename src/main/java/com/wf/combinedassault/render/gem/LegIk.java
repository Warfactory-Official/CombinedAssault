package com.wf.combinedassault.render.gem;

import com.wf.combinedassault.dynamics.part.JointedLeg;
import com.wf.combinedassault.dynamics.part.TwoBone;
import com.wf.gemrender.gltf.NodeTable;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** {@link TwoBone} on the drawn node tree. */
final class LegIk {
    private final JointedLeg leg;
    private final NodeTable table;
    private final int upper, lower, foot;
    private final Matrix4f footParent = new Matrix4f();
    private final Quaternionf upperParent = new Quaternionf(), footParentRotation = new Quaternionf();
    private final Quaternionf restFoot = new Quaternionf();
    private final TwoBone bones;
    private Quaternionf sole = new Quaternionf();

    private final Vector3f ankle = new Vector3f();
    private final Quaternionf local = new Quaternionf();

    static LegIk bind(NodeTable table, JointedLeg leg) {
        return new LegIk(table, leg);
    }

    private LegIk(NodeTable table, JointedLeg leg) {
        this.leg = leg;
        this.table = table;
        upper = slot(leg.upperNode());
        lower = slot(leg.lowerNode());
        foot = slot(leg.footNode());
        float[] rest = table.newScratch();
        table.resetToRest(rest);
        Matrix4f world = world(rest, upper);
        Vector3f hip = world.getTranslation(new Vector3f());
        Quaternionf restUpper = world.getNormalizedRotation(new Quaternionf());
        world(rest, table.parentSlots()[upper]).getNormalizedRotation(upperParent);
        world = world(rest, lower);
        Vector3f restKnee = world.getTranslation(new Vector3f());
        Quaternionf restLower = world.getNormalizedRotation(new Quaternionf());
        world = world(rest, foot);
        Vector3f restAnkle = world.getTranslation(new Vector3f());
        world.getNormalizedRotation(restFoot);
        footParent.set(world(rest, table.parentSlots()[foot]));
        footParent.getNormalizedRotation(footParentRotation);
        bones = new TwoBone(leg.footNode(), hip, restUpper, restKnee, restLower, restAnkle);
    }

    private int slot(String name) {
        int slot = table.slotOfName(name);
        if (slot < 0) {
            throw new IllegalStateException("leg node " + name + " is not in the model");
        }
        return slot;
    }

    private Matrix4f world(float[] state, int slot) {
        Matrix4f out = new Matrix4f(), local = new Matrix4f();
        for (int at = slot; at >= 0; at = table.parentSlots()[at]) {
            table.localTransform(state, at, local);
            local.mul(out, out);
        }
        return out;
    }

    boolean sole(float partialTick) {
        Quaternionf now = leg.soleRotation(partialTick);
        boolean moved = !now.equals(sole);
        sole = now;
        return moved;
    }

    void apply(float[] state) {
        int at = foot * NodeTable.TRS_STRIDE + NodeTable.TRANSLATION;
        footParent.transformPosition(ankle.set(state[at], state[at + 1], state[at + 2]));
        bones.solve(ankle);
        table.setRotation(state, upper, upperParent.conjugate(local).mul(bones.upper));
        table.setRotation(state, lower, bones.upper.conjugate(new Quaternionf()).mul(bones.lower));

        footParentRotation.conjugate(local).mul(sole).mul(restFoot);
        table.setRotation(state, foot, local);
        footParent.invertAffine(new Matrix4f()).transformPosition(ankle.set(bones.ankle));
        table.setTranslation(state, foot, ankle.x, ankle.y, ankle.z);
    }
}

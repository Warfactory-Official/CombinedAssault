package com.wf.combinedassault.render.gem;

import com.wf.combinedassault.dynamics.part.JointedLeg;
import com.wf.combinedassault.dynamics.part.LegBones;
import com.wf.gemrender.gltf.NodeTable;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** {@link LegBones} on the drawn node tree. */
final class LegIk {
    private final JointedLeg leg;
    private final NodeTable table;
    private final int[] bone;
    private final int foot;
    private final Matrix4f footParent = new Matrix4f();
    private final Quaternionf upperParent = new Quaternionf(), footParentRotation = new Quaternionf();
    private final Quaternionf restFoot = new Quaternionf();
    private final LegBones bones;
    private Quaternionf sole = new Quaternionf();

    private final Vector3f ankle = new Vector3f(), up = new Vector3f();
    private final Quaternionf local = new Quaternionf();

    static LegIk bind(NodeTable table, JointedLeg leg) {
        return new LegIk(table, leg);
    }

    private LegIk(NodeTable table, JointedLeg leg) {
        this.leg = leg;
        this.table = table;
        bone = leg.boneNodes().stream().mapToInt(this::slot).toArray();
        foot = slot(leg.footNode());
        float[] rest = table.newScratch();
        table.resetToRest(rest);
        Vector3f[] joints = new Vector3f[bone.length + 1];
        Quaternionf[] rotations = new Quaternionf[bone.length];
        for (int i = 0; i < bone.length; i++) {
            Matrix4f at = world(rest, bone[i]);
            joints[i] = at.getTranslation(new Vector3f());
            rotations[i] = at.getNormalizedRotation(new Quaternionf());
        }
        world(rest, table.parentSlots()[bone[0]]).getNormalizedRotation(upperParent);
        Matrix4f world = world(rest, foot);
        joints[bone.length] = world.getTranslation(new Vector3f());
        world.getNormalizedRotation(restFoot);
        footParent.set(world(rest, table.parentSlots()[foot]));
        footParent.getNormalizedRotation(footParentRotation);
        bones = LegBones.of(leg.footNode(), joints, rotations);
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
        bones.solve(ankle, sole.transform(up.set(0, 1, 0)));
        table.setRotation(state, bone[0], upperParent.conjugate(local).mul(bones.rotation[0]));
        for (int i = 1; i < bone.length; i++) {
            table.setRotation(state, bone[i], bones.rotation[i - 1].conjugate(local).mul(bones.rotation[i]));
        }

        footParentRotation.conjugate(local).mul(sole).mul(restFoot);
        table.setRotation(state, foot, local);
        footParent.invertAffine(new Matrix4f()).transformPosition(ankle.set(bones.ankle()));
        table.setTranslation(state, foot, ankle.x, ankle.y, ankle.z);
    }
}

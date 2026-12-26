package com.wf.combinedassault.crane.client;

import com.wf.combinedassault.crane.BoomCrane;
import com.wf.combinedassault.crane.BoomCraneData;
import com.wf.combinedassault.crane.BoomGeometry;
import com.wf.combinedassault.tow.TowLinks;
import com.wf.combinedassault.tow.client.TowCable;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.gemrender.gltf.NodeTable;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Drawn pose of what no part turns: sections, ropes, hook, rams, drum. After the part frames. */
public final class BoomCranePose {

    private static final Vector3f DOWN = new Vector3f(0, -1, 0), AHEAD = new Vector3f(0, 0, 1);

    private BoomCranePose() {
    }

    public static void apply(NodeTable table, float[] state, AbstractVehicle vehicle, float partialTick) {
        BoomCrane crane = vehicle.crane();
        BoomCraneData data = crane.data();
        BoomGeometry at = crane.geometry();
        BoomCrane.Pose p = crane.pose(partialTick);
        if (data.telescope != null) {
            float each = (float) (p.extension() / data.telescope.nodes.size());
            for (String tube : data.telescope.nodes) {
                int slot = table.slotOfName(tube);
                table.setTranslation(state, slot, table.restTranslation(slot, 0), table.restTranslation(slot, 1), table.restTranslation(slot, 2) + each);
            }
        }
        for (BoomCraneData.Run run : data.runs) {
            aim(table, state, at, p, run.node, run.to, 1);
            BoomCrane.Pose rest = new BoomCrane.Pose(0, 0, 0, 0);
            table.setScale(state, table.slotOfName(run.node), 1, 1,
                    at.at(run.to, p).distance(at.at(run.node, p)) / at.at(run.to, rest).distance(at.at(run.node, rest)));
        }
        for (BoomCraneData.Ram ram : data.rams) {
            aim(table, state, at, p, ram.barrel, ram.rod, 1);
            aim(table, state, at, p, ram.rod, ram.barrel, -1);
        }
        if (data.winch.drum != null) {
            int slot = table.slotOfName(data.winch.drum);
            Quaternionf turned = new Quaternionf();
            table.restRotation(slot, turned);
            table.setRotation(state, slot, turned.rotateX((float) ((p.rope() + p.extension()) / data.winch.radius)));
        }
        Vec3 hook = hook(vehicle, partialTick);
        if (hook != null) {
            Vector3f tip = at.at(data.hook.tip, p);
            Vector3f to = local(vehicle, hook, partialTick);
            Matrix4f in = at.frame(data.hook.block, p).invert();
            Vector3f line = in.transformDirection(to.sub(tip, new Vector3f()));
            Quaternionf hang = new Quaternionf().rotationTo(DOWN, line.normalize(new Vector3f()));
            int ropes = table.slotOfName(data.hook.ropes), block = table.slotOfName(data.hook.block);
            table.setRotation(state, ropes, hang);
            table.setScale(state, ropes, 1, line.length() / data.winch.rope[0], 1);
            table.setRotation(state, block, hang);
            in.transformPosition(to);
            table.setTranslation(state, block, to.x, to.y, to.z);
        }
    }

    private static void aim(NodeTable table, float[] state, BoomGeometry at, BoomCrane.Pose p, String node, String to, int way) {
        Vector3f line = at.at(to, p).sub(at.at(node, p));
        at.frame(node, p).invert().transformDirection(line).normalize().mul(way);
        table.setRotation(state, table.slotOfName(node), new Quaternionf().rotationTo(AHEAD, line));
    }

    /** World -> vehicle frame. */
    private static Vector3f local(AbstractVehicle vehicle, Vec3 at, float partialTick) {
        Vector3f v = at.subtract(vehicle.getPosition(partialTick)).subtract(vehicle.centerOffset).toVector3f();
        return vehicle.rotYXZ(partialTick).conjugate().transform(v).add(vehicle.centerOffset.toVector3f());
    }

    /** The hook block, world; null: in its travel position. */
    @Nullable
    public static Vec3 hook(AbstractVehicle vehicle, float partialTick) {
        BoomCrane crane = vehicle.crane();
        if (crane.stowed()) {
            return null;
        }
        AbstractVehicle load = crane.load();
        if (load == null) {
            return crane.hookAt(partialTick);
        }
        BoomCrane.Pose p = crane.pose(partialTick);
        Vec3 tip = TowCable.point(vehicle, new Vec3(crane.geometry().at(crane.data().hook.tip, p)), partialTick);
        Vec3 line = TowCable.point(load, TowLinks.slingOffset(load), partialTick).subtract(tip);
        double far = line.length();
        return far > p.rope() + crane.data().hook.sling - 0.1 ? tip.add(line.scale(p.rope() / far))
                : tip.subtract(0, Math.min(p.rope(), -line.y), 0);
    }
}

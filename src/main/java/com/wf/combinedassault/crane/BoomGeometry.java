package com.wf.combinedassault.crane;

import com.wf.combinedassault.ballistics.hit.ClipRig;
import com.wf.combinedassault.ballistics.hit.HitMesh;
import com.wf.combinedassault.ballistics.hit.HitModel;
import com.wf.combinedassault.dynamics.part.PartClipTracks;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Crane nodes in the vehicle's frame, unfolded, for any slew, boom angle and extension. */
public final class BoomGeometry {

    private enum Drive { NONE, SLEW, LUFF, TUBE }

    private record Link(Matrix4f local, Drive drive) {
    }

    private final BoomCraneData data;
    private final Vector3f slewAt;
    /** Root to node. */
    private final Map<String, Link[]> chains = new HashMap<>();

    public BoomGeometry(BoomCraneData data, AbstractVehicle vehicle) {
        this.data = data;
        HitModel model = vehicle.hits().model();
        Matrix4f[] world = unfolded(model, vehicle.clipTracks());
        slewAt = world[index(model, data.slew.part)].getTranslation(new Vector3f());
        add(model, world, data.luff.part);
        add(model, world, data.hook.tip);
        add(model, world, data.hook.block);
        data.runs.forEach(run -> {
            add(model, world, run.node);
            add(model, world, run.to);
        });
        data.rams.forEach(ram -> {
            add(model, world, ram.barrel);
            add(model, world, ram.rod);
        });
    }

    private Matrix4f[] unfolded(HitModel model, @Nullable PartClipTracks tracks) {
        Matrix4f[] world = new Matrix4f[model.nodes().size()];
        for (int i = 0; i < world.length; i++) {
            HitMesh.Node node = model.nodes().get(i).mesh();
            world[i] = new Matrix4f().translationRotate(node.origin(), node.rotation());
        }
        if (data.unfold != null) {
            ClipRig rig = tracks.rig();
            float[] times = new float[rig.clips().size()];
            Arrays.fill(times, Float.NaN);
            for (int c = 0; c < times.length; c++) {
                if (rig.clips().get(c).name().equals(data.unfold)) {
                    times[c] = rig.clips().get(c).duration();
                }
            }
            rig.pose(times, world, new boolean[world.length]);
        }
        return world;
    }

    private static int index(HitModel model, String node) {
        int i = model.indexOf(node);
        if (i < 0) {
            throw new IllegalArgumentException(model.mesh().source() + ": no crane node " + node);
        }
        return i;
    }

    private void add(HitModel model, Matrix4f[] world, String node) {
        List<Link> chain = new ArrayList<>();
        for (int i = index(model, node); i >= 0; i = model.nodes().get(i).mesh().parent()) {
            HitMesh.Node mesh = model.nodes().get(i).mesh();
            Drive drive = mesh.name().equals(data.slew.part) ? Drive.SLEW : mesh.name().equals(data.luff.part) ? Drive.LUFF
                    : data.telescope != null && data.telescope.nodes.contains(mesh.name()) ? Drive.TUBE : Drive.NONE;
            Matrix4f local = mesh.parent() < 0 ? new Matrix4f(world[i]) : new Matrix4f(world[mesh.parent()]).invert().mul(world[i]);
            chain.addFirst(new Link(local, drive));
        }
        chains.put(node, chain.toArray(Link[]::new));
    }

    /** Frame {@code node}'s own translation and rotation are given in. */
    public Matrix4f frame(String node, BoomCrane.Pose p) {
        return walk(node, p, 1);
    }

    public Vector3f at(String node, BoomCrane.Pose p) {
        return walk(node, p, 0).getTranslation(new Vector3f());
    }

    private Matrix4f walk(String node, BoomCrane.Pose p, int less) {
        Link[] chain = chains.get(node);
        Matrix4f m = new Matrix4f();
        for (int i = 0; i < chain.length - less; i++) {
            Link link = chain[i];
            if (link.drive == Drive.TUBE) {
                m.translate(0, 0, (float) (p.extension() / data.telescope.nodes.size()));
            }
            m.mul(link.local);
            if (link.drive == Drive.SLEW) {
                m.rotateY(-p.slew() * Mth.DEG_TO_RAD);
            } else if (link.drive == Drive.LUFF) {
                m.rotateX(-p.luff() * Mth.DEG_TO_RAD);
            }
        }
        return m;
    }

    /** Horizontal, from the slew axis. */
    public double reach(Vector3f point) {
        return Math.hypot(point.x - slewAt.x, point.z - slewAt.z);
    }
}

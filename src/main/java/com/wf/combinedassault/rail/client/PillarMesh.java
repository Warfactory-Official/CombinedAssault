package com.wf.combinedassault.rail.client;

import com.wf.combinedassault.rail.client.TrackMesh.Frame;
import com.wf.combinedassault.rail.geom.TrackPath;
import com.wf.combinedassault.rail.geom.TrackSample;
import com.wf.combinedassault.rail.map.Mark;
import com.wf.combinedassault.rail.plan.Pillars;
import com.wf.gemrender.direct.StaticMesh;
import net.minecraft.core.BlockPos;

/** A monorail's pillar and the arm its girder hangs from. */
final class PillarMesh {

    /** Of the arm above the running surface. */
    private static final float LOW = 2.1F, HIGH = 3.2F;
    private static final float WIDE = 0.48F;
    private static final int CONCRETE = 0xFFC8C8C4;

    private PillarMesh() {
    }

    static TrackMesh bake(TrackPath path, Mark pillar) {
        TrackSample s = new TrackSample();
        path.sample(pillar.at(), s);
        BlockPos top = BlockPos.of(pillar.post());
        float aside = (float) Pillars.aside(s, top);
        float ground = (float) (top.getY() + 1 - pillar.limit() - s.y);
        s.grade = 0;
        Frame f = new Frame(s, s);
        int way = aside > 0 ? 1 : -1;
        float out = Math.abs(aside);
        StaticMesh.Builder mesh = StaticMesh.builder("girder_pillar");
        mesh.section("concrete", StaticMesh.Alpha.OPAQUE, false);
        // Into the ground: it may fall away beside the pillar's block.
        BufferMesh.box(mesh, CONCRETE, f, -1.1F, 1.1F, aside - 1.1F, aside + 1.1F, ground - 1, ground + 0.4F);
        mesh.section("steel", StaticMesh.Alpha.OPAQUE, false);
        BufferMesh.box(mesh, GirderMesh.RIB, f, -0.7F, 0.7F, aside - 0.7F, aside + 0.7F, ground + 0.4F, ground + 0.52F);
        BufferMesh.box(mesh, GirderMesh.STEEL, f, -WIDE, WIDE, aside - WIDE, aside + WIDE, ground + 0.52F, HIGH + 0.15F);
        for (int k = 0; k < 4; k++) {
            float low = ground + 0.8F + k * 0.35F;
            BufferMesh.box(mesh, k % 2 == 0 ? GirderMesh.YELLOW : GirderMesh.DARK, f, -WIDE - 0.02F, WIDE + 0.02F,
                    aside - WIDE - 0.02F, aside + WIDE + 0.02F, low, low + 0.35F);
        }
        across(mesh, GirderMesh.STEEL, f, way, 0.42F, -1.25F, out - WIDE, LOW, HIGH);
        across(mesh, GirderMesh.RIB, f, way, 0.5F, -1.3F, out - WIDE, HIGH, HIGH + 0.08F);
        for (float at : new float[] {-0.8F, 0.8F}) {
            across(mesh, GirderMesh.DARK, f, way, 0.45F, at - 0.16F, at + 0.16F, 1.86F, LOW);
        }
        // Under the arm into the pillar.
        BufferMesh.wedge(mesh, GirderMesh.RIB, f, 0.12F, way * (out - WIDE), way * (out - WIDE - 1), LOW, LOW - 1.3F);
        return new TrackMesh(mesh.build(), s);
    }

    /** {@code from}, {@code to}: toward the pillar. */
    private static void across(StaticMesh.Builder mesh, int argb, Frame f, int way, float half, float from, float to, float low, float high) {
        BufferMesh.box(mesh, argb, f, -half, half, Math.min(way * from, way * to), Math.max(way * from, way * to), low, high);
    }
}

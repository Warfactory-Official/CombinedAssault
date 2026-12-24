package com.wf.combinedassault.render.gem.shard;

import com.wf.gemrender.direct.DirectPass;
import com.wf.gemrender.direct.DirectRenderer;
import com.wf.gemrender.direct.DirectStaging;
import com.wf.gemrender.direct.DrawLook;
import com.wf.gemrender.direct.TextureSlots;
import com.wf.gemrender.texture.Paint;
import com.wf.gemrender.texture.VariantUv;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.joml.Matrix4f;

/**
 * Draws a {@link ShardCut}: palette {@code k} of a group = placement(shard) x lead(shard), rest palette = identity, so
 * paint stays pinned as on the whole model. Render thread.
 */
@OnlyIn(Dist.CLIENT)
public final class ShardCloud {

    /** Writes shard {@code shard}'s placement (its posed centre at the origin) into {@code out}. */
    @FunctionalInterface
    public interface Placement {
        void place(int shard, Matrix4f out);
    }

    private final ShardCut cut;
    private final Matrix4f[][] palettes;
    private final Matrix4f[][] rests;

    public ShardCloud(ShardCut cut) {
        this.cut = cut;
        palettes = cut.groups.stream().map(g -> g.model().newPalette()).toArray(Matrix4f[][]::new);
        rests = cut.groups.stream().map(g -> g.model().newPalette()).toArray(Matrix4f[][]::new);
    }

    /** False => GPU meshes requested, ask again; drawn before that, they upload in one frame. */
    public static boolean ready(ShardCut cut) {
        boolean ready = true;
        for (ShardCut.Group group : cut.groups) {
            ready &= DirectStaging.ready(group.model());
        }
        return ready;
    }

    /** Frees the GPU meshes. The cloud draws nothing after. */
    public void release() {
        release(cut);
    }

    public static void release(ShardCut cut) {
        cut.groups.forEach(group -> DirectRenderer.release(group.model()));
        cut.groups.clear();
    }

    public void draw(Placement placement, Matrix4f pose, int light, VariantUv variant, Paint paint) {
        for (int g = 0; g < cut.groups.size(); g++) {
            ShardCut.Group group = cut.groups.get(g);
            Matrix4f[] palette = palettes[g];
            for (int slot = 0; slot < group.count(); slot++) {
                placement.place(group.first() + slot, palette[slot].identity());
                palette[slot].mul(cut.lead[group.first() + slot]);
            }
            DirectRenderer.submitPalette(group.model(), palette, null, pose, light, OverlayTexture.NO_OVERLAY,
                    0xFFFFFFFF, DirectPass.LEVEL, variant, TextureSlots.NONE, DrawLook.BODY, paint,
                    cut.paintReference, rests[g]);
        }
    }
}

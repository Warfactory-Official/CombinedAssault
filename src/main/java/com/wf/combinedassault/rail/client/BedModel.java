package com.wf.combinedassault.rail.client;

import com.wf.combinedassault.rail.RailContent;
import com.wf.combinedassault.rail.TrackBlock;
import com.wf.combinedassault.rail.geom.TrackPath;
import com.wf.combinedassault.rail.geom.TrackSample;
import com.wf.combinedassault.rail.map.BedShape;
import com.wf.combinedassault.rail.map.RailMap;
import com.wf.combinedassault.rail.map.TrackKind;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.BlockModelShaper;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.model.BakedModelWrapper;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.client.model.data.ModelProperty;
import net.neoforged.neoforge.client.model.pipeline.QuadBakingVertexConsumer;

import java.util.ArrayList;
import java.util.List;

/** Bed blocks cut along the track and sloped with it. */
public final class BedModel extends BakedModelWrapper<BakedModel> {

    private static final ModelProperty<List<BedShape.Piece>> PIECES = new ModelProperty<>();
    private static volatile BedShape shape = new BedShape();

    private BedModel(BakedModel whole) {
        super(whole);
    }

    public static void wrap(ModelEvent.ModifyBakingResult event) {
        for (BlockState state : RailContent.TRACK.get().getStateDefinition().getPossibleStates()) {
            event.getModels().computeIfPresent(BlockModelShaper.stateToModelLocation(state), (id, model) -> new BedModel(model));
        }
    }

    static void laid(TrackPath path) {
        shape.add(path);
        redraw(path);
    }

    static void reload(RailMap map) {
        BedShape all = new BedShape();
        for (int id = 0; id < map.net().edgeLimit(); id++) {
            if (map.net().isLive(id) && map.kind(id) == TrackKind.RAILS) {
                all.add(map.path(id));
            }
        }
        shape = all;
    }

    static void redraw(TrackPath path) {
        Minecraft minecraft = Minecraft.getInstance();
        double range = (minecraft.options.getEffectiveRenderDistance() + 1) * 16;
        TrackSample s = new TrackSample();
        int n = (int) Math.ceil(path.length() / 8);
        for (int i = 0; i <= n; i++) {
            path.sample(path.length() * i / n, s);
            if (minecraft.gameRenderer.getMainCamera().getPosition().distanceToSqr(s.x, s.y, s.z) < range * range) {
                BlockPos at = BlockPos.containing(s.x, s.y, s.z);
                for (SectionPos section : SectionPos.betweenClosedStream(SectionPos.blockToSectionCoord(at.getX() - 6), SectionPos.blockToSectionCoord(at.getY() - 1),
                        SectionPos.blockToSectionCoord(at.getZ() - 6), SectionPos.blockToSectionCoord(at.getX() + 6),
                        SectionPos.blockToSectionCoord(at.getY() + 1), SectionPos.blockToSectionCoord(at.getZ() + 6)).toList()) {
                    minecraft.levelRenderer.setSectionDirty(section.x(), section.y(), section.z());
                }
            }
        }
    }

    @Override
    public ModelData getModelData(BlockAndTintGetter level, BlockPos pos, BlockState state, ModelData data) {
        List<BedShape.Piece> pieces = shape.at(pos.getX(), pos.getY(), pos.getZ());
        if (pieces.isEmpty() || pieces.size() == 1 && level(pieces.getFirst(), state.getValue(TrackBlock.LAYERS) / 8.0)) {
            return data;
        }
        return data.derive().with(PIECES, pieces).build();
    }

    private static boolean level(BedShape.Piece piece, double height) {
        for (double y : piece.y()) {
            if (Math.abs(y - height) > 1e-3) {
                return false;
            }
        }
        return piece.whole();
    }

    @Override
    public List<BakedQuad> getQuads(BlockState state, Direction side, RandomSource random, ModelData data, RenderType layer) {
        List<BedShape.Piece> pieces = data.get(PIECES);
        if (pieces == null) {
            return super.getQuads(state, side, random, data, layer);
        }
        List<BakedQuad> out = new ArrayList<>();
        if (side != null) {
            return out;
        }
        TextureAtlasSprite sprite = getParticleIcon(data);
        for (BedShape.Piece p : pieces) {
            int n = p.x().length;
            for (int i = 1; i < n - 1; i += 2) {
                QuadBakingVertexConsumer quad = quad(sprite, Direction.UP);
                for (int k : new int[] {0, i, i + 1, Math.min(i + 2, n - 1)}) {
                    vertex(quad, sprite, p.x()[k], p.y()[k], p.z()[k], p.x()[k], p.z()[k], Direction.UP);
                }
                out.add(quad.bakeQuad());
            }
            for (int i = 0; i < n; i++) {
                int j = (i + 1) % n;
                double dx = p.x()[j] - p.x()[i];
                double dz = p.z()[j] - p.z()[i];
                if (dx * dx + dz * dz < 1e-8) {
                    continue;
                }
                Direction facing = Direction.getNearest(-dz, 0, dx);
                boolean alongX = facing.getAxis() == Direction.Axis.Z;
                QuadBakingVertexConsumer quad = quad(sprite, facing);
                for (int k = 0; k < 4; k++) {
                    int c = k < 2 ? i : j;
                    double y = k == 0 || k == 3 ? p.y()[c] : 0;
                    vertex(quad, sprite, p.x()[c], y, p.z()[c], alongX ? p.x()[c] : p.z()[c], 1 - y, facing);
                }
                out.add(quad.bakeQuad());
            }
        }
        return out;
    }

    private static QuadBakingVertexConsumer quad(TextureAtlasSprite sprite, Direction facing) {
        QuadBakingVertexConsumer quad = new QuadBakingVertexConsumer();
        quad.setSprite(sprite);
        quad.setDirection(facing);
        quad.setShade(true);
        quad.setHasAmbientOcclusion(true);
        return quad;
    }

    private static void vertex(QuadBakingVertexConsumer quad, TextureAtlasSprite sprite, double x, double y, double z, double u, double v, Direction facing) {
        quad.addVertex((float) x, (float) y, (float) z).setColor(-1)
                .setUv(sprite.getU((float) Math.clamp(u, 0, 1)), sprite.getV((float) Math.clamp(v, 0, 1))).setUv2(0, 0)
                .setNormal(facing.getStepX(), facing.getStepY(), facing.getStepZ());
    }
}

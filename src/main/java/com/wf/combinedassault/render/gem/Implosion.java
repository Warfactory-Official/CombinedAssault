package com.wf.combinedassault.render.gem;

import com.wf.combinedassault.render.fx.ImplosionFx;
import com.wf.combinedassault.render.gem.shard.ShardCloud;
import com.wf.combinedassault.render.gem.shard.ShardCut;
import com.wf.gemrender.texture.Paint;
import com.wf.gemrender.texture.VariantUv;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.Random;

/**
 * One submarine crushed by the sea, client side. Every plate goes to its place under one crumpling map of the hull, by
 * that map's local stretch, so neighbours stay joined; the collapse runs from one point to both ends. The wreck then
 * sinks to the seabed.
 */
@OnlyIn(Dist.CLIENT)
final class Implosion implements VehicleShards.Wreck {

    private static final int LIFE = 1200;
    private static final int SHRINK = 40;
    /** Ticks one frame of the hull takes to fold, and the collapse to reach the far end. */
    private static final float FOLD = 4, SPREAD = 5;
    /** Height left amidships and at the ends, length left, width gained amidships. */
    private static final float FLAT = 0.2f, FLAT_END = 0.5f, SHORT = 0.66f, WIDE = 0.35f;
    /** Over the half beam: fold depth, fold length, lift of the ends. PINCH: width lost in a fold. */
    private static final float BUCKLE = 0.42f, FOLD_LENGTH = 2.3f, BEND = 0.45f;
    private static final float PINCH = 0.22f;
    /** Blocks: several plates long. */
    private static final float FOLD_MIN = 6;
    /** Over the half length: a corner at the first fold tears the plates across it. */
    private static final float ROUND = 0.12f;
    /** Plate misfit, rad. */
    private static final float RAGGED = 0.05f;
    /** Blocks/tick, and rad/tick while sinking. */
    private static final float SINK = 0.16f, SINK_GAIN = 0.004f, LIST = 0.004f;
    private static final int TRAIL = 240;

    private final ClientLevel level;
    private final ShardCut cut;
    private final ShardCloud cloud;
    private final VariantUv variant;
    private final Paint paint;
    private final Vec3 anchor;
    private final Vector3f pivot;
    private final Quaternionf rotation, rotationO;
    private final Vector3f list;
    private final Matrix4f[] whole, crushed;
    /** Tick each plate starts to fold, its change per block of model z, and the way the plate goes. */
    private final float[] start, lag;
    private final Vector3f[] way;
    private final Vector3f centre = new Vector3f(), half = new Vector3f();
    private final float phase, skew;

    private int age;
    private float y, yO, fall;
    private boolean landed;
    private AABB bounds;
    private int light;

    /** @param pivot model-space point {@code rotation} turns about */
    Implosion(ClientLevel level, ShardCut cut, VariantUv variant, Paint paint, Vec3 anchor, Vector3f pivot,
              Quaternionf rotation, long seed) {
        this.level = level;
        this.cut = cut;
        this.cloud = new ShardCloud(cut);
        this.variant = variant;
        this.paint = paint;
        this.anchor = anchor;
        this.pivot = pivot;
        this.rotation = rotation;
        this.rotationO = new Quaternionf(rotation);
        Random random = new Random(seed);
        phase = random.nextFloat();
        skew = 0.3f + 0.4f * random.nextFloat();
        list = new Vector3f(random.nextFloat() - 0.5f, 0, random.nextFloat() - 0.5f).mul(2 * LIST);

        Vector3f low = new Vector3f(Float.MAX_VALUE), high = new Vector3f(-Float.MAX_VALUE);
        for (ShardCut.Shard shard : cut.shards) {
            low.min(shard.centre());
            high.max(shard.centre());
        }
        low.add(high, centre).mul(0.5f);
        // Skin's middle: masts and sail stretch the box upwards.
        float area = 0, moment = 0;
        for (ShardCut.Shard shard : cut.shards) {
            area += shard.area();
            moment += shard.area() * shard.centre().y;
        }
        centre.y = moment / area;
        high.sub(low, half).mul(0.5f).max(new Vector3f(0.5f));
        float first = (random.nextFloat() - 0.5f) * 0.8f;
        int n = cut.shards.length;
        whole = new Matrix4f[n];
        crushed = new Matrix4f[n];
        start = new float[n];
        lag = new float[n];
        way = new Vector3f[n];
        float spread = SPREAD / (1 + Math.abs(first));
        Vector3f dx = new Vector3f(), dy = new Vector3f(), dz = new Vector3f(), to = new Vector3f();
        for (int i = 0; i < n; i++) {
            Vector3f from = cut.shards[i].centre();
            whole[i] = new Matrix4f().translation(from);
            crumple(from, to);
            float reach = Math.clamp(cut.shards[i].extent() * 0.5f, 0.1f, half.x * 0.4f);
            slope(from, reach, 0, 0, dx);
            slope(from, 0, reach, 0, dy);
            slope(from, 0, 0, reach, dz);
            crushed[i] = new Matrix4f(dx.x, dx.y, dx.z, 0, dy.x, dy.y, dy.z, 0, dz.x, dz.y, dz.z, 0, to.x, to.y, to.z, 1)
                    .rotateXYZ(ragged(random), ragged(random), ragged(random));
            float off = (from.z - centre.z) / half.z - first;
            float round = (float) Math.hypot(off, ROUND);
            start[i] = (round - ROUND) * spread;
            lag[i] = off / round * spread / half.z;
            way[i] = new Vector3f(to).sub(from);
        }
        ImplosionFx.collapse(level, at(centre), axis(), half.z, half.x);
    }

    private static float ragged(Random random) {
        return (random.nextFloat() * 2 - 1) * RAGGED;
    }

    /** Chord over a plate's own size: its edges meet the neighbours'. */
    private void slope(Vector3f from, float x, float y, float z, Vector3f out) {
        crumple(new Vector3f(from).add(x, y, z), out).sub(crumple(new Vector3f(from).sub(x, y, z), new Vector3f()))
                .div(2 * (x + y + z));
    }

    /** Model space -> model space. */
    private Vector3f crumple(Vector3f from, Vector3f out) {
        from.sub(centre, out);
        float across = out.x / half.x, along = out.z / half.z, mid = Math.max(0, 1 - along * along);
        float fold = out.z / Math.max(half.x * FOLD_LENGTH, FOLD_MIN) + phase;
        float wave = wave(fold + skew * across), buckle = wave * 0.8f + wave(fold * 1.6f - across * 0.4f) * 0.2f;
        out.y = out.y * Mth.lerp(mid, FLAT_END, FLAT) + half.x * (buckle * BUCKLE * (0.35f + 0.65f * mid) + BEND * along * along);
        out.x = out.x * (1 + WIDE * mid - PINCH * wave) + half.x * 0.2f * wave(fold * 0.6f + 0.25f);
        out.z *= SHORT;
        return out.add(centre);
    }

    /** Period 1. */
    private static float wave(float x) {
        return Mth.sin(x * Mth.TWO_PI);
    }

    private Vec3 at(Vector3f model) {
        Vector3f out = rotation.transform(new Vector3f(model).sub(pivot)).add(pivot);
        return anchor.add(out.x, out.y + y, out.z);
    }

    private Vec3 axis() {
        return new Vec3(rotation.transform(new Vector3f(0, 0, 1)));
    }

    @Override
    public ClientLevel level() {
        return level;
    }

    @Override
    public boolean tick() {
        age++;
        yO = y;
        rotationO.set(rotation);
        if (age == Math.round(SPREAD * 0.5f + FOLD)) {
            ImplosionFx.burst(level, at(centre), axis(), half.z * SHORT, half.x);
        }
        if (!landed && age > SPREAD + FOLD) {
            fall = Math.min(SINK, fall + SINK_GAIN);
            landed = grounded(fall);
            if (!landed) {
                y -= fall;
                rotation.premul(new Quaternionf().rotationXYZ(list.x, list.y, list.z)).normalize();
            }
        }
        if (age < TRAIL) {
            ImplosionFx.leak(level, at(centre), axis(), half.z * SHORT, half.x, 1 - (float) age / TRAIL);
        }
        float reach = half.length() * 1.5f;
        Vec3 now = at(centre);
        bounds = new AABB(now, now).inflate(reach);
        light = LevelRenderer.getLightColor(level, BlockPos.containing(now));
        return age < LIFE;
    }

    /** Bottom of the wreck amidships or at an end inside a block, {@code further} blocks down; unloaded => stays. */
    private boolean grounded(float further) {
        for (int end = -1; end <= 1; end++) {
            Vector3f under = new Vector3f(centre.x, centre.y - half.x * (end == 0 ? FLAT + BUCKLE : FLAT_END - BEND * 0.8f),
                    centre.z + end * half.z * SHORT * 0.9f);
            BlockPos at = BlockPos.containing(at(under).add(0, -further, 0));
            if (!level.isLoaded(at) || !level.getBlockState(at).getCollisionShape(level, at).isEmpty()) {
                return true;
            }
        }
        return false;
    }

    @Override
    public AABB bounds() {
        return bounds;
    }

    @Override
    public void draw(Vec3 camera, float t) {
        float now = age - 1 + t, scale = Math.min(1, (LIFE - now) / SHRINK);
        Matrix4f pose = new Matrix4f().translation((float) (anchor.x - camera.x), (float) (anchor.y - camera.y) + Mth.lerp(t, yO, y),
                        (float) (anchor.z - camera.z))
                .translate(pivot).rotate(rotationO.slerp(rotation, t, new Quaternionf())).translate(-pivot.x, -pivot.y, -pivot.z);
        cloud.draw((i, out) -> {
            float done = Mth.clamp((now - start[i]) / FOLD, 0, 1);
            whole[i].lerp(crushed[i], done * done * (3 - 2 * done), out);
            // Neighbours along the hull are ahead or behind: stretched to stay joined.
            float shear = -6 * done * (1 - done) / FOLD * lag[i];
            out.m20(out.m20() + way[i].x * shear).m21(out.m21() + way[i].y * shear).m22(out.m22() + way[i].z * shear);
            if (scale < 1) {
                out.scale(scale);
            }
        }, pose, light, variant, paint);
    }

    @Override
    public void release() {
        cloud.release();
    }
}

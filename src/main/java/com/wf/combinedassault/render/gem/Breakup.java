package com.wf.combinedassault.render.gem;

import com.wf.combinedassault.render.gem.shard.ShardBody;
import com.wf.combinedassault.render.gem.shard.ShardCloud;
import com.wf.combinedassault.render.gem.shard.ShardContacts;
import com.wf.combinedassault.render.gem.shard.ShardCut;
import com.wf.gemrender.texture.Paint;
import com.wf.gemrender.texture.VariantUv;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;

/**
 * One airframe coming apart, client side. Sections fly on as rigid bodies, each hanging on its parent until it breaks
 * off; plates ride their section until the air strips them or the section hits the ground. Drag separates the two:
 * plates fall behind, sections carry on. Coordinates relative to {@code anchor}, blocks and ticks.
 */
@OnlyIn(Dist.CLIENT)
final class Breakup implements VehicleShards.Wreck {

    private static final int LIFE = 1200;
    private static final int SHRINK = 40;
    private static final float GRAVITY = 0.05f;
    private static final float SECTION_DRAG = 0.994f;
    private static final float PLATE_DRAG = 0.955f;
    /** Lift left while nothing has broken off. */
    private static final float WHOLE_GRAVITY = 0.5f;
    /** Slower than this over ground (blocks/tick): the airframe bursts where it stands. */
    private static final float STANDING = 0.35f;
    private static final float BURST_SPEED = 0.35f;
    private static final int FIRST_BREAK = 18;
    private static final int BREAK_SPREAD = 38;
    /** The struck section goes this soon. */
    private static final int TEAR = 3;
    /** Ticks a fresh break keeps dropping plates, and the odds of one per tick and side. */
    private static final int RAGGED = 18;
    private static final float RAGGED_SHED = 0.25f;
    /** Plates stripped per tick, share of those attached per block/tick of airspeed. */
    private static final float PEEL = 0.0009f;
    private static final float PEEL_AIRSPEED = 3;
    /** Odds of a plate with all its neighbours going, against one beside a hole. */
    private static final float PEEL_FRESH = 0.012f;
    private static final float HOLE = 1.7f;
    private static final float SEAM_SHED = 0.12f;
    /** Odds of a section other than the struck one breaking off in the air, or where the airframe stands. */
    private static final float WEAK = 0.4f;
    /** Hard landing, at 0 and per block/tick: odds of each section coming off, share of plates knocked out around the contact. */
    private static final float BURST_PART = 0.15f, BURST_PART_SPEED = 0.15f;
    private static final float BURST_SHED = 0.03f, BURST_SHED_SPEED = 0.05f;
    /** Share of all plates blown out around the hit. */
    private static final float STANDING_SHED = 0.1f;
    /** Motion a hard landing leaves in the crushed piece. */
    private static final float CRUSH = 0.6f;
    private static final float SUBSTEP = 0.6f;
    /** Tumble of a torn section, rad/tick at {@link #TUMBLE_SIZE} blocks extent; smaller pieces faster. */
    private static final float TUMBLE = 0.13f;
    private static final float TUMBLE_SIZE = 4;
    private static final float TUMBLE_MAX = 0.36f;
    /** rad/tick^2 per block of arm and block/tick of airspeed: one-sided lift after a loss. */
    private static final float ROLL_OFF = 0.0008f;
    /** Ticks since the last contact before the air turns a piece again. */
    private static final int ALOFT = 3;
    /** Asleep after this many ticks slower than STILL (blocks/tick, rad/tick), or this many of contact. */
    private static final int REST = 12, SETTLE = 400;
    private static final float STILL = 0.02f, STILL_SPIN = 0.006f;
    /** Ticks between looks at the ground under a resting piece, and how far under it that is. */
    private static final int RECHECK = 10;
    private static final float UNDER = 0.15f;
    /** Attached plates cut off from the main body in groups smaller than this drop. */
    private static final int CLUMP = 8;
    private static final int LOOSE_EVERY = 4;
    /** A piece keeping less than this share of the edge it was joined along lets go, at these odds per look. */
    private static final float HOLD = 0.3f;
    /** Neighbours that let go themselves still count this much, else one loss unzips the skin; below BARE nothing helps. */
    private static final float LET_GO_COUNTS = 0.6f, BARE = 0.12f;
    private static final float LET_GO = 0.6f;
    /** Landed section: plates on a torn edge with more air than this under them come down. */
    private static final float STACK = 1.6f;
    private static final int CRUMBLE_EVERY = 6;
    private static final float CRUMBLE = 0.03f;
    /** Ticks of ground contact during which a body sheds; after it only plates below {@link #BARE}. */
    private static final int CRUMBLE_FOR = 24;
    private static final int BURN = 700;
    private static final int PLATE_SMOKE = 24;

    private static final byte ATTACHED = 0, FREE = 1, RESTING = 2;

    private final ClientLevel level;
    private final Vec3 anchor;
    private final ShardCut cut;
    private final ShardCloud cloud;
    private final VariantUv variant;
    private final Paint paint;
    private final Random random;
    private int age;

    private final int sections;
    private final Vector3f[] sp, so, sv, sw;
    /** Lost lift arms, section frame. */
    private final Vector3f[] lost;
    private final Quaternionf[] sr, srO;
    private final boolean[] broken, asleep, burst;
    private final int[] breakAt, brokenAt, contact, touched, still, wound;
    /** Per root; null = plates or parts changed. */
    private final ShardBody[] body;
    private final ShardContacts contacts = new ShardContacts();
    private final int[] root;
    private final Matrix4f[] frame;

    private final byte[] state;
    private final boolean[] exposed, letGo;
    private final int[] freed;
    private final Vector3f[] p, o, v, w;
    private final Quaternionf[] r, rO;

    /** Scratch: flood fill of {@link #loose}; contact points of {@link #feet}. */
    private final int[] clump, queue;
    private final Vector3f[] foot;

    private AABB bounds;
    private int light;

    private final Vector3f a = new Vector3f(), b = new Vector3f();
    private final Quaternionf q = new Quaternionf();
    private final BlockPos.MutableBlockPos cell = new BlockPos.MutableBlockPos();

    /** @param pivot model-space point {@code rotation} turns about */
    Breakup(ClientLevel level, ShardCut cut, VariantUv variant, Paint paint, Vec3 anchor, Vector3f pivot,
            Quaternionf rotation, Vec3 velocity, Vector3f omega, long seed) {
        this.level = level;
        this.anchor = anchor;
        this.cut = cut;
        this.cloud = new ShardCloud(cut);
        this.variant = variant;
        this.paint = paint;
        this.random = new Random(seed);

        sections = cut.sections.length;
        sp = vectors(sections);
        so = vectors(sections);
        sv = vectors(sections);
        sw = vectors(sections);
        lost = vectors(sections);
        sr = quaternions(sections);
        srO = quaternions(sections);
        broken = new boolean[sections];
        asleep = new boolean[sections];
        burst = new boolean[sections];
        breakAt = new int[sections];
        brokenAt = new int[sections];
        contact = new int[sections];
        touched = new int[sections];
        still = new int[sections];
        body = new ShardBody[sections];
        Arrays.fill(touched, -ALOFT);
        wound = new int[sections];
        root = new int[sections];
        frame = new Matrix4f[sections];
        Arrays.setAll(frame, i -> new Matrix4f());
        Arrays.fill(wound, -1);
        Arrays.fill(brokenAt, -RAGGED);

        int n = cut.shards.length;
        state = new byte[n];
        exposed = new boolean[n];
        letGo = new boolean[n];
        freed = new int[n];
        clump = new int[n];
        queue = new int[n];
        foot = vectors(Math.max(n, Arrays.stream(cut.sections).mapToInt(k -> k.hull().length).sum()));
        p = new Vector3f[n];
        o = new Vector3f[n];
        v = new Vector3f[n];
        w = new Vector3f[n];
        r = new Quaternionf[n];
        rO = new Quaternionf[n];

        int c = ShardCut.CENTRE;
        broken[c] = true;
        sr[c].set(rotation);
        srO[c].set(rotation);
        rotation.transform(sp[c].set(cut.sections[c].centre()).sub(pivot)).add(pivot);
        so[c].set(sp[c]);
        sw[c].set(omega);
        omega.cross(a.set(sp[c]).sub(pivot), sv[c]).add((float) velocity.x, (float) velocity.y, (float) velocity.z);

        boolean standing = velocity.length() < STANDING && solidBelow(sp[c], 4);
        for (int s = 1; s < sections; s++) {
            breakAt[s] = random.nextFloat() >= WEAK ? Integer.MAX_VALUE
                    : standing ? TEAR + random.nextInt(4) : FIRST_BREAK + random.nextInt(BREAK_SPREAD);
        }
        if (cut.torn > 0) {
            breakAt[cut.torn] = TEAR + random.nextInt(3);
        }
        roots();
        float size = cut.sections[c].extent();
        ShredFx.burst(level, at(sp[c]), standing ? size : size * 0.5f);
        int middle = cut.struck >= 0 ? cut.struck : pick(random.nextInt(sections), false);
        if (standing) {
            Arrays.fill(burst, true);
            if (middle >= 0) {
                Vector3f from = carried(cut.shards[middle].section(), cut.shards[middle].centre(), new Vector3f());
                for (int i : around(c, from, STANDING_SHED)) {
                    shed(i);
                    a.set(p[i]).sub(from);
                    if (a.lengthSquared() > 1e-4f) {
                        v[i].fma(0.12f + random.nextFloat() * 0.33f, a.normalize());
                    }
                    v[i].y += 0.1f + random.nextFloat() * 0.25f;
                }
            }
        }
        hole(middle);
    }

    private static Vector3f[] vectors(int n) {
        Vector3f[] out = new Vector3f[n];
        Arrays.setAll(out, i -> new Vector3f());
        return out;
    }

    private static Quaternionf[] quaternions(int n) {
        Quaternionf[] out = new Quaternionf[n];
        Arrays.setAll(out, i -> new Quaternionf());
        return out;
    }

    private Vec3 at(Vector3f local) {
        return anchor.add(local.x, local.y, local.z);
    }

    private Vector3f jitter(float size, Vector3f out) {
        return out.set(random.nextFloat() - 0.5f, random.nextFloat() - 0.5f, random.nextFloat() - 0.5f).mul(2 * size);
    }

    private void roots() {
        for (int s = 0; s < sections; s++) {
            int at = s;
            while (!broken[at]) {
                at = cut.sections[at].parent();
            }
            root[s] = at;
        }
    }

    /** Model-space point carried by section {@code s}, now. */
    private Vector3f carried(int s, Vector3f model, Vector3f out) {
        int k = root[s];
        return sr[k].transform(out.set(model).sub(cut.sections[k].centre())).add(sp[k]);
    }

    /** Random shard of section {@code s}, by preference on a seam; -1 when it has none. */
    private int pick(int s, boolean seam) {
        int[] own = cut.sections[s].shards();
        int found = -1;
        for (int tries = 0; tries < 24 && own.length > 0; tries++) {
            int i = own[random.nextInt(own.length)];
            if (!cut.shards[i].core() && (!seam || cut.shards[i].seam())) {
                return i;
            }
            found = i;
        }
        return found;
    }

    /** Skin blown in around shard {@code middle}; the hole burns. */
    private void hole(int middle) {
        if (middle < 0) {
            return;
        }
        wound[cut.shards[middle].section()] = middle;
        for (int i = 0; i < state.length; i++) {
            ShardCut.Shard shard = cut.shards[i];
            if (state[i] == ATTACHED && !shard.core()
                    && shard.centre().distance(cut.shards[middle].centre()) < HOLE && random.nextFloat() < 0.75f) {
                shed(i);
            }
        }
    }

    /** The {@code share} of body {@code s}'s attached plates nearest {@code from}, ragged at the rim. */
    private List<Integer> around(int s, Vector3f from, float share) {
        List<Integer> own = new ArrayList<>();
        float[] far = new float[state.length];
        for (int i = 0; i < state.length; i++) {
            int k = cut.shards[i].section();
            if (state[i] == ATTACHED && root[k] == s) {
                own.add(i);
                far[i] = carried(k, cut.shards[i].centre(), b).distance(from) * (0.8f + random.nextFloat() * 0.4f);
            }
        }
        own.sort((i, j) -> Float.compare(far[i], far[j]));
        return own.subList(0, Math.round(own.size() * share));
    }

    /** Plate {@code i} leaves its section with that section's motion at its place, lifting off along its normal. */
    private void shed(int i) {
        ShardCut.Shard shard = cut.shards[i];
        int k = root[shard.section()];
        p[i] = carried(shard.section(), shard.centre(), new Vector3f());
        o[i] = new Vector3f(p[i]);
        r[i] = new Quaternionf(sr[k]);
        rO[i] = new Quaternionf(r[i]);
        v[i] = sw[k].cross(a.set(p[i]).sub(sp[k]), new Vector3f()).add(sv[k]);
        sr[k].transform(a.set(shard.normal()));
        v[i].fma(0.03f + random.nextFloat() * 0.12f, a).add(jitter(0.04f, a));
        w[i] = jitter(1, new Vector3f()).normalize().mul(0.12f + random.nextFloat() * 0.45f).add(sw[k]);
        state[i] = FREE;
        freed[i] = age;
        body[k] = null;
        for (int other : shard.near()) {
            exposed[other] = true;
        }
    }

    private void part(int s) {
        int k = root[s];
        carried(s, cut.sections[s].centre(), sp[s]);
        so[s].set(sp[s]);
        sr[s].set(sr[k]);
        srO[s].set(sr[k]);
        a.set(sp[s]).sub(sp[k]);
        sw[k].cross(a, sv[s]).add(sv[k]);
        if (a.lengthSquared() > 1e-4f) {
            sv[s].fma(0.05f + random.nextFloat() * 0.06f, a.normalize());
        }
        sr[k].transformInverse(a.set(sp[s]).sub(sp[k]));
        lost[k].add(a.x, 0, a.z);
        lost[s].sub(a.x, 0, a.z);
        sw[s].set(sw[k]).mul(0.7f).add(tumble(s, 1));
        if (aloft(k)) {
            sw[k].add(tumble(k, 0.4f));
        }
        broken[s] = true;
        body[k] = null;
        brokenAt[s] = age;
        roots();
        b.zero();
        int torn = 0;
        for (int i = 0; i < state.length; i++) {
            if (state[i] == ATTACHED && cut.shards[i].seam() && !cut.shards[i].core()
                    && (cut.shards[i].section() == s || touches(i, s)) && random.nextFloat() < SEAM_SHED) {
                shed(i);
                b.add(p[i]);
                torn++;
            }
        }
        if (wound[s] < 0) {
            wound[s] = pick(s, true);
        }
        if (wound[k] < 0) {
            wound[k] = pick(k, true);
        }
        if (torn > 0) {
            ShredFx.snap(level, at(b.div(torn)), cut.sections[s].extent());
        }
    }

    /** Random tumble, mostly across the flight path: end over end rather than a drill. */
    private Vector3f tumble(int s, float share) {
        jitter(1, b);
        if (sv[s].lengthSquared() > 1e-3f) {
            b.fma(-0.7f * b.dot(sv[s]) / sv[s].lengthSquared(), sv[s]);
        }
        return b.normalize().mul(share * TUMBLE * (0.6f + random.nextFloat() * 0.8f) * quick(s));
    }

    private float quick(int s) {
        return (float) Math.sqrt(TUMBLE_SIZE / Math.max(1, cut.sections[s].extent()));
    }

    private boolean touches(int i, int section) {
        for (int other : cut.shards[i].near()) {
            if (cut.shards[other].section() == section) {
                return true;
            }
        }
        return false;
    }

    /** @return false once it is over */
    @Override
    public boolean tick() {
        if (++age > LIFE) {
            return false;
        }
        boolean whole = true;
        for (int s = 1; s < sections; s++) {
            if (!broken[s] && age >= breakAt[s]) {
                part(s);
            }
            whole &= !broken[s];
        }
        for (int s = 0; s < sections; s++) {
            if (broken[s]) {
                so[s].set(sp[s]);
                srO[s].set(sr[s]);
                if (asleep[s] && (age + s) % RECHECK == 0 && !supported(s)) {
                    asleep[s] = false;
                    contact[s] = 1;
                    still[s] = 0;
                }
                if (!asleep[s]) {
                    fly(s, whole);
                }
            }
        }
        peel();
        if (age % LOOSE_EVERY == 0) {
            loose();
        }
        crumble();
        for (int i = 0; i < state.length; i++) {
            if (state[i] == FREE) {
                flutter(i);
            } else if (state[i] == RESTING) {
                o[i].set(p[i]);
                rO[i].set(r[i]);
                if ((age + i) % RECHECK == 0 && !grounded(b.set(p[i].x, p[i].y - drop(cut.shards[i]), p[i].z))) {
                    state[i] = FREE;
                }
            }
        }
        smoke();
        measure();
        return true;
    }

    private void fly(int s, boolean whole) {
        sv[s].y -= GRAVITY * (whole ? WHOLE_GRAVITY : 1);
        sv[s].mul(SECTION_DRAG);
        float speed = sv[s].length();
        if (aloft(s)) {
            // Lift is missing at `lost`, still there opposite.
            sr[s].transform(a.set(lost[s].z, 0, -lost[s].x)).mul(ROLL_OFF * Math.min(speed, 2));
            sw[s].mul(0.985f).add(a).add(jitter(0.004f * Math.min(speed, 2), a));
        }
        float most = TUMBLE_MAX * Math.min(1.2f, quick(s));
        if (sw[s].length() > most) {
            sw[s].normalize(most);
        }
        int steps = Math.max(1, Mth.ceil((speed + sw[s].length() * cut.sections[s].extent()) / SUBSTEP));
        boolean hit = false;
        for (int k = 0; k < steps; k++) {
            body(s).move(sp[s], sr[s], sv[s], sw[s], 1f / steps);
            int feet = feet(s);
            if (feet == 0) {
                asleep[s] = true;
                return;
            }
            if (contacts.find(foot, feet, sp[s], sv[s], sw[s], this::top) > 0) {
                hit = true;
                if (!burst[s] && sv[s].length() > BURST_SPEED) {
                    burst(s, contacts.where);
                }
                contacts.solve(body(s), sp[s], sr[s], sv[s], sw[s], 1f / steps);
            }
        }
        if (hit) {
            touched[s] = age;
            contact[s]++;
        }
        still[s] = hit && sv[s].length() < STILL && sw[s].length() < STILL_SPIN ? still[s] + 1 : 0;
        asleep[s] = still[s] > REST || contact[s] > SETTLE;
    }

    private boolean aloft(int s) {
        return age - touched[s] >= ALOFT;
    }

    private ShardBody body(int s) {
        if (body[s] == null) {
            Vector3f[] points = new Vector3f[state.length];
            float[] masses = new float[state.length], radii = new float[state.length];
            int count = 0;
            for (int i = 0; i < state.length; i++) {
                ShardCut.Shard shard = cut.shards[i];
                if (state[i] == ATTACHED && root[shard.section()] == s) {
                    points[count] = shard.centre();
                    masses[count] = shard.area();
                    radii[count++] = shard.extent() * 0.5f;
                }
            }
            body[s] = new ShardBody(cut.sections[s].centre(), points, masses, radii, count);
        }
        return body[s];
    }

    private void burst(int s, Vector3f where) {
        Vector3f in = new Vector3f(sv[s]);
        float speed = Math.min(in.length(), 2);
        ShredFx.impact(level, at(where), cut.sections[s].extent());
        List<Integer> carriedBy = new ArrayList<>();
        for (int k = 0; k < sections; k++) {
            if (root[k] == s) {
                carriedBy.add(k);
            }
        }
        for (int i : around(s, where, BURST_SHED + BURST_SHED_SPEED * speed)) {
            shed(i);
            scatter(v[i], p[i], where, in, speed);
        }
        for (int k : carriedBy) {
            if (k != s && random.nextFloat() < BURST_PART + BURST_PART_SPEED * speed) {
                part(k);
                scatter(sv[k], sp[k], where, in, speed);
            }
            burst[k] = true;
        }
        for (int k : carriedBy) {
            if (wound[k] < 0 && broken[k]) {
                wound[k] = pick(k, false);
            }
        }
        sv[s].mul(CRUSH, 1, CRUSH);
        sw[s].mul(CRUSH);
    }

    private void scatter(Vector3f velocity, Vector3f from, Vector3f where, Vector3f in, float speed) {
        float keep = 0.15f + random.nextFloat() * 0.6f;
        a.set(from).sub(where);
        a.y = 0;
        if (a.lengthSquared() > 1e-4f) {
            a.normalize().mul(speed * (0.05f + random.nextFloat() * 0.25f));
        }
        velocity.set(in.x * keep + a.x, speed * (0.08f + random.nextFloat() * 0.4f), in.z * keep + a.z);
    }

    private void peel() {
        for (int s = 0; s < sections; s++) {
            if (age - brokenAt[s] < RAGGED) {
                for (int side : new int[]{s, cut.sections[s].parent()}) {
                    int i = pick(side, false);
                    for (int tries = 0; tries < 12 && i >= 0 && !(state[i] == ATTACHED && exposed[i]); tries++) {
                        i = pick(side, false);
                    }
                    if (i >= 0 && state[i] == ATTACHED && exposed[i] && random.nextFloat() < RAGGED_SHED) {
                        shed(i);
                    }
                }
            }
        }
        float expected = 0;
        for (int s = 0; s < sections; s++) {
            if (!asleep[root[s]] && contact[root[s]] == 0) {
                expected += cut.sections[s].shards().length * PEEL * Math.min(sv[root[s]].length(), PEEL_AIRSPEED);
            }
        }
        int count = (int) (expected + random.nextFloat());
        for (int k = 0; k < count; k++) {
            for (int tries = 0; tries < 10; tries++) {
                int i = random.nextInt(state.length);
                int s = root[cut.shards[i].section()];
                if (state[i] == ATTACHED && !cut.shards[i].core() && contact[s] == 0
                        && (exposed[i] || random.nextFloat() < PEEL_FRESH)) {
                    shed(i);
                    break;
                }
            }
        }
    }

    private void flutter(int i) {
        o[i].set(p[i]);
        rO[i].set(r[i]);
        Vector3f vel = v[i];
        vel.y -= GRAVITY * 0.8f;
        vel.mul(PLATE_DRAG);
        ShardCut.Shard shard = cut.shards[i];
        float drop = drop(shard);
        b.set(p[i].x + vel.x, p[i].y - drop, p[i].z);
        if (top(b) > b.y + 0.05f) {
            vel.x *= -0.2f;
        }
        b.set(p[i].x + vel.x, p[i].y - drop, p[i].z + vel.z);
        if (top(b) > b.y + 0.05f) {
            vel.z *= -0.2f;
        }
        p[i].add(vel);
        b.set(p[i].x, p[i].y - drop, p[i].z);
        float top = top(b);
        if (top <= b.y) {
            spin(r[i], w[i]);
            return;
        }
        if (vel.y > 0) {
            vel.y = 0;
            p[i].y = o[i].y;
            return;
        }
        p[i].y = Math.min(top + drop, p[i].y + 1);
        vel.y *= -0.22f;
        vel.x *= 0.6f;
        vel.z *= 0.6f;
        w[i].mul(0.5f);
        boolean still = vel.length() < 0.05f;
        r[i].transform(a.set(shard.normal()));
        q.rotationTo(a.x, a.y, a.z, 0, a.y < 0 ? -1 : 1, 0);
        if (!still) {
            new Quaternionf().slerp(q, 0.45f, q);
        }
        r[i].premul(q).normalize();
        if (still) {
            state[i] = RESTING;
        }
    }

    private static void spin(Quaternionf rotation, Vector3f omega) {
        float angle = omega.length();
        if (angle > 1e-5f) {
            rotation.premul(new Quaternionf().rotationAxis(angle, omega.x / angle, omega.y / angle, omega.z / angle))
                    .normalize();
        }
    }

    /** Surface (relative y) over a point inside a block's collision shape, up to two blocks; -inf in the open. */
    private float top(Vector3f local) {
        double y = anchor.y + local.y;
        cell.set(Mth.floor(anchor.x + local.x), Mth.floor(y), Mth.floor(anchor.z + local.z));
        float top = Float.NEGATIVE_INFINITY;
        if (!level.isLoaded(cell)) {
            return top;
        }
        for (int k = 0; k < 3; k++) {
            BlockState block = level.getBlockState(cell);
            VoxelShape shape = block.isAir() ? null : block.getCollisionShape(level, cell);
            if (shape == null || shape.isEmpty()) {
                break;
            }
            double surface = cell.getY() + shape.max(net.minecraft.core.Direction.Axis.Y);
            if (k == 0 && surface <= y) {
                break;
            }
            top = (float) (surface - anchor.y);
            cell.move(0, 1, 0);
        }
        return top;
    }

    private static float drop(ShardCut.Shard shard) {
        return shard.thick();
    }

    /** Unloaded => yes: nothing to fall onto. */
    private boolean grounded(Vector3f local) {
        local.y -= UNDER;
        return top(local) > local.y || !level.isLoaded(cell);
    }

    private boolean supported(int s) {
        int feet = feet(s);
        for (int f = 0; f < feet; f++) {
            if (grounded(foot[f])) {
                return true;
            }
        }
        return feet == 0;
    }

    /** Contact points of root {@code s} into {@link #foot}: its outline until it lands, then the plates it still has. */
    private int feet(int s) {
        int count = 0;
        for (int k = 0; k < sections; k++) {
            if (root[k] != s) {
                continue;
            }
            if (contact[s] == 0) {
                for (Vector3f point : cut.sections[k].hull()) {
                    carried(k, point, foot[count++]);
                }
                continue;
            }
            for (int i : cut.sections[k].shards()) {
                if (state[i] == ATTACHED) {
                    ShardCut.Shard shard = cut.shards[i];
                    float up = sr[s].transform(a.set(shard.normal())).y;
                    carried(k, shard.centre(), foot[count++]).y -= drop(shard)
                            + shard.extent() * 0.7f * (float) Math.sqrt(Math.max(0, 1 - up * up));
                }
            }
        }
        return count;
    }

    /** Plates no longer joined to the largest piece of their body, and small parts with no plate left beside them. */
    private void loose() {
        Arrays.fill(clump, -1);
        int[] main = new int[sections], mainSize = new int[sections];
        List<int[]> clumps = new ArrayList<>();
        for (int i = 0; i < state.length; i++) {
            if (state[i] != ATTACHED || cut.shards[i].core() || clump[i] >= 0) {
                continue;
            }
            int id = clumps.size(), body = root[cut.shards[i].section()], head = 0, tail = 0;
            boolean torn = false;
            clump[i] = id;
            queue[tail++] = i;
            while (head < tail) {
                int at = queue[head++];
                torn |= exposed[at];
                int[] near = cut.shards[at].near();
                for (int n = 0; n < near.length; n++) {
                    int other = near[n];
                    if (cut.shards[at].grip()[n] > 0 && clump[other] < 0 && state[other] == ATTACHED && root[cut.shards[other].section()] == body) {
                        clump[other] = id;
                        queue[tail++] = other;
                    }
                }
            }
            clumps.add(new int[]{tail, torn ? 1 : 0});
            if (tail > mainSize[body]) {
                mainSize[body] = tail;
                main[body] = id;
            }
        }
        for (int i = 0; i < state.length; i++) {
            if (state[i] != ATTACHED) {
                continue;
            }
            ShardCut.Shard shard = cut.shards[i];
            int body = root[shard.section()];
            if (shard.core()) {
                boolean held = shard.near().length == 0;
                for (int other : shard.near()) {
                    held |= state[other] == ATTACHED && root[cut.shards[other].section()] == body;
                }
                if (!held || dangles(i, body)) {
                    shed(i);
                }
            } else {
                int[] own = clumps.get(clump[i]);
                if (clump[i] != main[body] && own[1] == 1 && own[0] < CLUMP || dangles(i, body)) {
                    shed(i);
                }
            }
        }
    }

    private boolean dangles(int i, int body) {
        ShardCut.Shard shard = cut.shards[i];
        if (random.nextFloat() >= LET_GO) {
            return false;
        }
        float held = 0, gone = 0;
        for (int n = 0; n < shard.near().length; n++) {
            int other = shard.near()[n];
            if (state[other] == ATTACHED && root[cut.shards[other].section()] == body) {
                held += shard.grip()[n];
            } else if (letGo[other]) {
                gone += shard.grip()[n];
            }
        }
        letGo[i] = held < BARE * shard.held() || contact[body] <= CRUMBLE_FOR
                && held + LET_GO_COUNTS * gone < HOLD * shard.held();
        return letGo[i];
    }

    private void crumble() {
        for (int i = age % CRUMBLE_EVERY; i < state.length; i += CRUMBLE_EVERY) {
            ShardCut.Shard shard = cut.shards[i];
            int ground = contact[root[shard.section()]];
            if (state[i] == ATTACHED && exposed[i] && ground > 0 && ground <= CRUMBLE_FOR && random.nextFloat() < CRUMBLE) {
                carried(shard.section(), shard.centre(), b).y -= shard.extent() + STACK;
                if (top(b) <= b.y && level.isLoaded(cell)) {
                    shed(i);
                }
            }
        }
    }

    private boolean solidBelow(Vector3f from, int blocks) {
        for (int k = 0; k <= blocks; k++) {
            if (top(b.set(from.x, from.y - k, from.z)) > Float.NEGATIVE_INFINITY) {
                return true;
            }
        }
        return false;
    }

    private void smoke() {
        for (int s = 0; s < sections; s++) {
            if (wound[s] < 0) {
                continue;
            }
            int k = root[s];
            Vector3f model = cut.shards[wound[s]].centre();
            Vector3f now = carried(s, model, new Vector3f());
            if (contact[k] > 0 && state[wound[s]] != ATTACHED) {
                now.set(p[wound[s]]);
            }
            if (asleep[k]) {
                if (age < BURN) {
                    ShredFx.smoulder(level, at(now), age);
                }
                continue;
            }
            Vector3f before = srO[k].transform(new Vector3f(model).sub(cut.sections[k].centre())).add(so[k]);
            ShredFx.trail(level, at(before), at(now), sv[k]);
        }
        for (int i = 0; i < state.length; i += 7) {
            if (state[i] == FREE && age - freed[i] < PLATE_SMOKE) {
                ShredFx.fragmentTrail(level, at(p[i]));
            }
        }
    }

    private void measure() {
        double x0 = Double.MAX_VALUE, y0 = Double.MAX_VALUE, z0 = Double.MAX_VALUE;
        double x1 = -Double.MAX_VALUE, y1 = -Double.MAX_VALUE, z1 = -Double.MAX_VALUE;
        for (int k = 0; k < sections + state.length; k++) {
            Vector3f at = k < sections ? broken[k] ? sp[k] : null : p[k - sections];
            if (at == null) {
                continue;
            }
            float e = k < sections ? cut.sections[ShardCut.CENTRE].extent() + cut.sections[k].extent() * 2 : 1.5f;
            x0 = Math.min(x0, at.x - e);
            y0 = Math.min(y0, at.y - e);
            z0 = Math.min(z0, at.z - e);
            x1 = Math.max(x1, at.x + e);
            y1 = Math.max(y1, at.y + e);
            z1 = Math.max(z1, at.z + e);
        }
        bounds = new AABB(x0, y0, z0, x1, y1, z1).move(anchor);
        light = light(level, at(sp[ShardCut.CENTRE]));
    }

    static int light(ClientLevel level, Vec3 at) {
        int lit = LevelRenderer.getLightColor(level, BlockPos.containing(at.add(0, 1.5, 0)));
        // Packed light: block level << 4 | sky level << 20.
        return (int) ((lit >> 4 & 15) / 1.5f) << 4 | (int) ((lit >> 20 & 15) / 1.5f) << 20;
    }

    @Override
    public ClientLevel level() {
        return level;
    }

    @Override
    public AABB bounds() {
        return bounds;
    }

    @Override
    public void draw(Vec3 camera, float t) {
        for (int s = 0; s < sections; s++) {
            if (broken[s]) {
                Vector3f c = cut.sections[s].centre();
                frame[s].translation(Mth.lerp(t, so[s].x, sp[s].x), Mth.lerp(t, so[s].y, sp[s].y),
                                Mth.lerp(t, so[s].z, sp[s].z))
                        .rotate(srO[s].slerp(sr[s], t, q)).translate(-c.x, -c.y, -c.z);
            }
        }
        float scale = Math.min(1, (LIFE - age + 1 - t) / SHRINK);
        cloud.draw((i, out) -> {
            if (state[i] == ATTACHED) {
                out.set(frame[root[cut.shards[i].section()]]).translate(cut.shards[i].centre());
            } else {
                out.translation(Mth.lerp(t, o[i].x, p[i].x), Mth.lerp(t, o[i].y, p[i].y), Mth.lerp(t, o[i].z, p[i].z))
                        .rotate(rO[i].slerp(r[i], t, q));
            }
            if (scale < 1) {
                out.scale(scale);
            }
        }, new Matrix4f().translation((float) (anchor.x - camera.x), (float) (anchor.y - camera.y),
                (float) (anchor.z - camera.z)), light, variant, paint);
    }

    @Override
    public void release() {
        cloud.release();
    }
}

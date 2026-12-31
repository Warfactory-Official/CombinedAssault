package com.wf.combinedassault.render.gem.ship;

import com.wf.combinedassault.render.gem.ship.ShipPlan.Dock;
import com.wf.combinedassault.render.gem.ship.ShipPlan.Kind;
import com.wf.combinedassault.render.gem.ship.ShipPlan.Piece;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.Comparator;
import java.util.List;
import java.util.stream.IntStream;

/** Where everything of a {@link ShipPlan} is at a progress 0..1. Ship axes; {@link #raise} is added by the caller. */
public final class ShipMotion {

    public enum Work {
        MOVE, WELD, SPRAY
    }

    private static final int SWEEPS = 5;
    /** Ticks: an arm's way to its first weld, from one weld to the next, of these welding; a sweep of paint. */
    private static final float COMING = 40, SPOT = 60, WELDED = 42, SWEEP = 100;

    private final ShipPlan plan;
    private final Dock dock;
    private final float afloat;
    /** Arms are this much larger than their model. */
    public final float armScale;
    private final float armReach;
    /** Per crane, in order. */
    private final List<List<Piece>> lifts;

    /**
     * @param waterline of the ship, over its origin
     * @param reach     of an arm on the dock's wall at {@link #armScale} 1, blocks
     */
    public ShipMotion(ShipPlan plan, float waterline, float reach) {
        this.plan = plan;
        dock = plan.dock;
        afloat = waterline;
        armScale = Math.clamp(dock.inner() * 0.18f, 1, 4.5f);
        armReach = reach * armScale;
        lifts = IntStream.range(0, plan.cranes).mapToObj(c -> plan.pieces.stream().filter(p -> p.crane == c && p.kind != Kind.FITTING)
                .sorted(Comparator.comparingDouble(p -> p.start)).toList()).toList();
    }

    /** Each has an arm on either wall. */
    public int cranes() {
        return plan.cranes;
    }

    public static float ease(float t) {
        t = Math.clamp(t, 0, 1);
        return t * t * (3 - 2 * t);
    }

    /** Dock and ship over their place afloat: up out of the sea first, down to the ship's waterline last. */
    public float raise(float progress) {
        float up = afloat + 0.5f - dock.deck();
        if (progress < plan.risen) {
            return up - depth() * (1 - ease(progress / (plan.risen * 0.7f)));
        }
        return up * (1 - ease((progress - ShipPlan.PAINTED) / (1 - ShipPlan.PAINTED)));
    }

    /** Corners of all it ever takes up, {@code raise} included. */
    public Vector3f[] extent() {
        float wide = dock.inner() + dock.wall() + 1, up = raise(plan.risen);
        return new Vector3f[]{new Vector3f(-wide, dock.deck() - depth(), dock.from()), new Vector3f(wide, dock.bridge() + up + 6, dock.to())};
    }

    /** The dock's way from working height to out of sight. */
    public float depth() {
        return dock.bridge() - dock.deck() + 6;
    }

    public boolean place(int piece, float progress, Matrix4f out) {
        return place(plan.pieces.get(piece), progress, out);
    }

    /** False = nothing of it to be seen. */
    public boolean place(Piece piece, float progress, Matrix4f out) {
        if (progress <= piece.start || progress >= piece.gone) {
            return false;
        }
        if (progress >= piece.placed) {
            out.identity();
            return true;
        }
        float t = (progress - piece.start) / (piece.placed - piece.start);
        if (piece.kind == Kind.FITTING) {
            out.translation(0, piece.root, 0).scale(1, Math.max(ease(t), 1e-3f), 1).translate(0, -piece.root, 0);
            return true;
        }
        t *= plan.lowered;
        if (t <= plan.fetch) {
            return false;
        }
        Vector3f at = load(piece, t, new Vector3f());
        Vector3f size = new Vector3f(piece.hi).sub(piece.lo);
        float fits = Math.min(1, Math.min(dock.wall() * 0.8f / Math.max(size.x, 0.01f), (dock.top() - dock.deck()) * 0.9f / Math.max(size.y, 0.01f)));
        float grown = Mth.lerp(ease((t - plan.fetch) / (plan.raised - plan.fetch) * 1.4f - 0.4f), fits, 1);
        out.translation(at).scale(grown).translate(-piece.grip.x, -piece.grip.y, -piece.grip.z);
        return true;
    }

    private Vector3f store(Piece piece, Vector3f out) {
        return out.set(piece.side * (dock.inner() + dock.wall() * 0.5f), dock.top(), station(piece.crane));
    }

    /** Middle of a crane's stretch. */
    public float station(int crane) {
        return Mth.lerp((crane + 0.5f) / plan.cranes, plan.lo.z, plan.hi.z);
    }

    private float height(Piece piece) {
        return piece.grip.y + piece.over;
    }

    /** Lifting point of a part {@code t} into its lift. */
    private Vector3f load(Piece piece, float t, Vector3f out) {
        store(piece, out);
        float up = ease((t - plan.fetch) / (plan.raised - plan.fetch));
        float across = (t - plan.raised) / (plan.across - plan.raised);
        float down = ease((t - plan.across) / (plan.lowered - plan.across));
        out.z = Mth.lerp(ease(across / 0.45f), out.z, piece.grip.z);
        out.x = Mth.lerp(ease((across - 0.45f) / 0.55f), out.x, piece.grip.x);
        out.y = Mth.lerp(down, Mth.lerp(up, out.y, height(piece)), piece.grip.y);
        return out;
    }

    private Vector3f parked(int crane, Vector3f out) {
        int aft = plan.cranes / 2, slots = (plan.cranes + 1) / 2;
        float slot = dock.park() / slots;
        return out.set(0, dock.bridge() - 1, crane < aft ? dock.from() + (crane + 0.5f) * slot : dock.to() - (plan.cranes - crane - 0.5f) * slot);
    }

    private @Nullable Piece lift(int crane, float progress) {
        Piece last = null;
        for (Piece piece : lifts.get(crane)) {
            if (piece.start > progress) {
                break;
            }
            last = piece;
        }
        return last;
    }

    /** Underside of a crane's hook. */
    public Vector3f hook(int crane, float progress, Vector3f out) {
        Piece piece = lift(crane, progress);
        Vector3f parked = parked(crane, new Vector3f());
        if (piece == null) {
            Piece first = lifts.get(crane).isEmpty() ? null : lifts.get(crane).getFirst();
            if (first == null) {
                return out.set(parked);
            }
            float s = ease((progress / Math.max(first.start, plan.risen) - 0.6f) / 0.4f);
            return out.set(parked).lerp(new Vector3f(0, dock.bridge() - 1, station(crane)), s);
        }
        float t = (progress - piece.start) / (piece.end - piece.start);
        if (t < plan.fetch) {
            List<Piece> all = lifts.get(crane);
            int k = all.indexOf(piece);
            Vector3f from = k == 0 ? new Vector3f(0, dock.bridge() - 1, station(crane)) : left(all.get(k - 1), new Vector3f());
            Vector3f to = store(piece, new Vector3f());
            float along = ease(t / plan.fetch);
            out.set(from).lerp(to, along);
            out.y = Mth.lerp(ease((t / plan.fetch - 0.3f) / 0.7f), Math.max(from.y, Math.min(dock.bridge(), dock.top() + 1)), to.y);
            return out;
        }
        load(piece, t, out);
        if (t > plan.freed) {
            out.lerp(left(piece, new Vector3f()), ease((t - plan.freed) / (1 - plan.freed)));
        }
        if (progress > ShipPlan.BUILT) {
            out.set(left(piece, new Vector3f())).lerp(parked, ease((progress - ShipPlan.BUILT) / 0.07f));
        }
        return out;
    }

    private Vector3f left(Piece piece, Vector3f out) {
        return out.set(piece.grip.x, Math.min(dock.bridge(), Math.max(height(piece), piece.grip.y + 1)), piece.grip.z);
    }

    /** Foot of an arm on the wall for a tool at {@code z}. */
    public Vector3f shoulder(int side, float z, Vector3f out) {
        return out.set(side * (dock.inner() + dock.wall() * 0.12f), dock.top(), z);
    }

    private Vector3f rest(int crane, int side, Vector3f at) {
        return shoulder(side, station(crane), at).add(-side * armReach * 0.25f, armReach * 0.45f, 0);
    }

    /** Tool of the arm of a crane's stretch on {@code side}. */
    public Work arm(int crane, int side, float progress, Vector3f at, Vector3f normal) {
        Vector3f rest = rest(crane, side, new Vector3f());
        at.set(rest);
        normal.set(0, 1, 0);
        if (progress >= ShipPlan.BUILT) {
            float s = (progress - ShipPlan.BUILT) / (ShipPlan.PAINTED - ShipPlan.BUILT);
            Vector3f gun = new Vector3f();
            spray(crane, side, Math.clamp((s - 0.06f) / 0.88f, 0, 1), gun);
            float on = ease(s / 0.06f) * (1 - ease((s - 0.94f) / 0.06f));
            at.lerp(gun, on);
            normal.lerp(new Vector3f(side, 0.1f, 0), on).normalize();
            return on < 1 ? Work.MOVE : Work.SPRAY;
        }
        List<Piece> own = lifts.get(crane);
        int now = own.size() - 1;
        while (now >= 0 && own.get(now).placed > progress) {
            now--;
        }
        if (now < 0) {
            return Work.MOVE;
        }
        // Goes on welding while the crane fetches the next part.
        Piece piece = own.get(now);
        float until = Math.min(piece.placed + (piece.end - piece.start) * 0.9f, now + 1 < own.size() ? own.get(now + 1).placed : ShipPlan.BUILT);
        float t = (progress - piece.placed) / (until - piece.placed);
        List<Vector3f> seam = piece.seam.stream().filter(p -> side * p.x > 0 && within(side, p))
                .sorted(Comparator.comparingDouble(p -> p.z)).toList();
        if (seam.isEmpty() || t >= 1) {
            return Work.MOVE;
        }
        float length = (until - piece.placed) * plan.ticks, come = Math.min(0.2f, COMING / length);
        int spots = Math.max(seam.size(), Math.round(length * (1 - 2 * come) / SPOT));
        float along = Math.clamp((t - come) / (1 - 2 * come), 0, 1) * (spots - 1);
        int k = Math.min((int) along, spots - 1);
        Vector3f tool = new Vector3f(spot(seam, k)).lerp(spot(seam, Math.min(k + 1, spots - 1)), ease(((along - k) * SPOT - WELDED) / (SPOT - WELDED)));
        float on = ease(t / come) * (1 - ease((t - 1 + come) / come));
        at.lerp(tool, on);
        normal.lerp(new Vector3f(side, 0.35f, 0), on).normalize();
        return on < 1 || (along - k) * SPOT > WELDED ? Work.MOVE : Work.WELD;
    }

    /** There and back. */
    private static Vector3f spot(List<Vector3f> seam, int k) {
        int n = seam.size(), at = n == 1 ? 0 : k % (2 * n - 2);
        return seam.get(at < n ? at : 2 * n - 2 - at);
    }

    private boolean within(int side, Vector3f p) {
        return shoulder(side, p.z, new Vector3f()).distance(p) < armReach * 0.92f;
    }

    /** z of the paint's edge: every stretch from its forward end aft. */
    private float edge(int crane, float s) {
        return Mth.lerp((crane + 1 - s) / plan.cranes, plan.lo.z, plan.hi.z);
    }

    private void spray(int crane, int side, float s, Vector3f out) {
        float z = edge(crane, s), length = plan.hi.z - plan.lo.z;
        float half = plan.breadth[Math.clamp((int) ((z - plan.lo.z) / length * plan.breadth.length), 0, plan.breadth.length - 1)];
        float reach = Math.min(dock.top() + armReach * 0.7f, plan.hi.y), low = plan.lo.y + 0.1f * (reach - plan.lo.y);
        out.set(side * (half + 0.08f * armReach), Mth.lerp(0.5f + 0.5f * (float) Math.sin(s * Math.max(SWEEPS, Math.round((ShipPlan.PAINTED - ShipPlan.BUILT) * plan.ticks / SWEEP)) * Mth.TWO_PI), low, reach), z);
        Vector3f shoulder = shoulder(side, z, new Vector3f());
        float over = out.distance(shoulder) - armReach * 0.92f;
        if (over > 0) {
            out.lerp(shoulder, over / out.distance(shoulder));
        }
    }

    /** Paint has reached {@code z}. */
    public boolean painted(float z, float progress) {
        float s = Math.clamp(((progress - ShipPlan.BUILT) / (ShipPlan.PAINTED - ShipPlan.BUILT) - 0.06f) / 0.88f, 0, 1);
        float share = Math.clamp((z - plan.lo.z) / (plan.hi.z - plan.lo.z), 0, 0.99999f) * plan.cranes;
        return s >= 1 || 1 - share % 1 < s;
    }

    /** Where parts are being welded on now. */
    public void welds(float progress, List<Vector3f> out) {
        out.clear();
        for (List<Piece> own : lifts) {
            for (Piece piece : own) {
                float t = (progress - piece.start) / (piece.end - piece.start);
                if (t > plan.lowered && t < 1.6f) {
                    out.addAll(piece.seam);
                }
            }
        }
    }
}

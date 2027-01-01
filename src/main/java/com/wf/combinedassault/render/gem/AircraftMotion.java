package com.wf.combinedassault.render.gem;

import com.wf.combinedassault.render.gem.AircraftAssembly.Arm;
import com.wf.combinedassault.render.gem.AircraftAssembly.Bridge;
import com.wf.combinedassault.render.gem.AircraftAssembly.Shop;
import com.wf.combinedassault.render.gem.AircraftPlan.Part;
import com.wf.combinedassault.render.gem.VehicleAssembly.Work;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.Comparator;
import java.util.List;
import java.util.Objects;

/** Where every part and tool of an {@link AircraftPlan} is at a given progress, 0..1. Vehicle axes. */
final class AircraftMotion {

    /** Tool of an arm; {@code rise} as {@link AircraftPlan#rise}. */
    private record Tool(Vector3f at, Vector3f normal, float rise, Work work) {

        Tool moved(float z) {
            return new Tool(new Vector3f(at).add(0, 0, z), normal, rise, work);
        }

        Tool to(Tool next, float s, Work work) {
            return new Tool(new Vector3f(at).lerp(next.at, s), new Vector3f(normal).lerp(next.normal, s).normalize(),
                    Mth.lerp(s, rise, next.rise), work);
        }
    }

    /** An arm without a part of its own: out of the way, then at the hoist's. */
    private static final float ASIDE = 0.36f, HELPING = 0.74f;
    /** Most of a round, ticks where there is time enough: tool to the cart, part to its place, arm aside, hoist up and home. */
    private static final float FETCH = 0.22f, CARRY = 0.44f, FREE = 0.28f;
    private static final int FETCHING = 50, CARRYING = 90, STEPPING = 40, FREEING = 100, APPROACHING = 60, SWEEP = 90;
    /** Earlier parts spare arms turn to, seam points of each. */
    private static final int LATEST = 5, POINTS = 4;
    private static final float FITTING = 0.1f;
    /** Shares of the paint stage: guns to their start, end of spraying. */
    private static final float APPROACH = 0.1f, SPRAYED = 0.93f, FLOWN_APPROACH = 0.2f, FLOWN_SPRAYED = 0.9f;
    /** Aircraft covered by one crosswise stroke, blocks. */
    private static final float STROKE = 1.6f;
    private static final float GUN_GAP = 0.45f;
    private static final float RISE = 1.8f;
    /** Wrist of an idle arm below its shoulder. */
    private static final float LOWERED = 2.6f;
    private static final int HOIST = 2;
    /** Work whose normal points up more than this is reached from above. */
    private static final float ABOVE = 0.7f;
    /** {@link Shop#flown}: hoisted loads lie this far outside of the small ones. */
    private static final float BESIDE = 1;
    private static final float RAISED = 4;
    /** Blocks a tick along a seam; share of the welding time to get there. */
    private static final float SEAM = 0.12f, FLOWN_AT_SEAM = 0.45f;

    final AircraftPlan plan;
    private final Shop shop;
    /** Shares of a round: tool to the cart, part to its place; the rest = weld. */
    private final float fetch, placed;
    private final float approach, sprayed, aside, helping, freed;
    private final float roundTicks, paintTicks;
    /** Round, bridge, lane: left arm, right arm, hoist. */
    private final Part[][][] crew;
    /** Round, bridge, side: what an arm without a part of its own joins; null = nothing in reach. */
    private final Extra[][][] extra;

    private record Extra(Tool tool, List<Vector3f> seam, Work join) {
    }

    AircraftMotion(AircraftPlan plan) {
        this.plan = plan;
        shop = plan.shop;
        roundTicks = AircraftPlan.PAINT * plan.ticks / plan.rounds();
        paintTicks = (1 - AircraftPlan.PAINT) * plan.ticks;
        fetch = shop.flown() ? 0.4f : Math.min(FETCH, FETCHING / roundTicks);
        placed = shop.flown() ? 0.82f : fetch + Math.min(CARRY, CARRYING / roundTicks);
        aside = shop.flown() ? Math.max(ASIDE, fetch) : fetch + Math.min(ASIDE - FETCH, STEPPING / roundTicks);
        helping = shop.flown() ? HELPING : placed + Math.min(HELPING - FETCH - CARRY, STEPPING / roundTicks);
        freed = 1 - Math.min(FREE, FREEING / roundTicks);
        approach = shop.flown() ? FLOWN_APPROACH : Math.min(APPROACH, APPROACHING / paintTicks);
        sprayed = shop.flown() ? FLOWN_SPRAYED : 1 - Math.min(1 - SPRAYED, APPROACHING / paintTicks);
        crew = new Part[plan.rounds()][shop.bridges()][3];
        for (Part part : plan.parts) {
            crew[part.round - 1][part.bridge][part.hoisted ? HOIST : part.side] = part;
        }
        extra = new Extra[plan.rounds()][shop.bridges()][2];
        for (int round = 0; round < extra.length && !shop.flown(); round++) {
            for (int bridge = 0; bridge < shop.bridges(); bridge++) {
                for (int side = 0; side < 2; side++) {
                    if (crew[round][bridge][side] == null) {
                        extra[round][bridge][side] = extra(round, bridge, side);
                    }
                }
            }
        }
    }

    static float ease(float t) {
        t = Math.clamp(t, 0, 1);
        return t * t * (3 - 2 * t);
    }

    // Parts

    /** False = not there yet. */
    boolean place(Part part, float progress, Matrix4f out) {
        float t = (progress - plan.start(part)) / (plan.end(part) - plan.start(part));
        if (t <= fetch) {
            return false;
        }
        out.identity();
        if (t < placed) {
            float c = (t - fetch) / (placed - fetch);
            Vector3f at = carried(part, c);
            out.translation(at).rotateY(turn(part, c)).scale(ease(c / 0.14f)).translate(-part.grip.x, -part.grip.y, -part.grip.z);
        }
        return true;
    }

    /** Size of a {@link AircraftPlan#loose} plate. */
    float fitted(Part part, float progress) {
        float t = (progress - plan.start(part)) / (plan.end(part) - plan.start(part));
        return ease((t - placed) / FITTING);
    }

    private static float turn(Part part, float c) {
        return part.skin && part.normal.y < 0.7f ? (1 - ease(c)) * (part.side == 0 ? 0.6f : -0.6f) : 0;
    }

    /** Grip on its way. */
    private Vector3f carried(Part part, float c) {
        float cart = cart(plan.stations.get(part.round - 1)[part.bridge]);
        if (part.hoisted && shop.flown()) {
            float under = part.grip.y - part.lo.y, across = ease((c - 0.15f) / 0.79f), over = Math.max(plan.hi.y + under + 0.3f, part.grip.y);
            Vector3f from = new Vector3f(shop.hi().x + BESIDE + part.grip.x - part.lo.x, under, cart);
            return new Vector3f(Mth.lerp(across, from.x, part.grip.x), Mth.lerp(ease((c - 0.6f) / 0.4f), Mth.lerp(ease(c / 0.52f), from.y, over), part.grip.y),
                    Mth.lerp(across, from.z, part.grip.z));
        }
        if (part.hoisted) {
            Vector3f from = new Vector3f(shop.hi().x - 1.5f, shop.hi().y - shop.hook(), cart);
            return new Vector3f(Mth.lerp(ease(c / 0.6f), from.x, part.grip.x), Mth.lerp(ease((c - 0.5f) / 0.5f), Math.max(from.y, part.grip.y), part.grip.y),
                    Mth.lerp(ease(c / 0.6f), from.z, part.grip.z));
        }
        float side = part.side == 0 ? 1 : -1, e = ease(c), way = 1 - e;
        Vector3f from = new Vector3f(side * shop.rail(part.side), shop.lo().y, cart);
        Vector3f lift = new Vector3f(from).lerp(part.grip, 0.25f).add(0, 1.6f, 0), off = new Vector3f(part.grip).fma(1.5f, part.normal);
        if (shop.flown() && part.normal.y > ABOVE) {
            // Round the wing tip, not through it.
            lift.set(from.x, off.y + 2, from.z);
        }
        return from.mul(way * way * way).fma(3 * e * way * way, lift).fma(3 * e * e * way, off).fma(e * e * e, part.grip);
    }

    // Machinery

    private float cart(float z) {
        return shop.cart(z);
    }

    private float stand(int round, int bridge) {
        return round < 0 ? plan.home[bridge] : plan.stations.get(round)[bridge];
    }

    /** Hanging beside the rail, turned to the middle of the hall. */
    private static Tool rest(Shop shop, int side, float z) {
        float s = side == 0 ? 1 : -1, middle = (shop.lo().z + shop.hi().z) / 2;
        return new Tool(new Vector3f(s * (shop.rail(side) - 1.7f), shop.hi().y - shop.hang() - LOWERED - shop.tool(),
                z - 2.2f * (z - middle) / (shop.hi().z - middle)), new Vector3f(0, 1, 0), LOWERED, Work.MOVE);
    }

    private Tool rest(int side, float z) {
        return rest(shop, side, z);
    }

    /** Machinery with nothing to build. */
    static Bridge[] idle(Shop shop) {
        Bridge[] out = new Bridge[shop.bridges()];
        for (int b = 0; b < out.length; b++) {
            float z = Mth.lerp((b + 0.5f) / out.length, shop.lo().z, shop.hi().z);
            Arm[] arms = new Arm[2];
            for (int side = 0; side < 2; side++) {
                Tool rest = rest(shop, side, z);
                arms[side] = new Arm(AircraftPlan.shoulder(shop, side, rest.at, rest.normal, rest.rise, z), rest.at, rest.normal, Work.MOVE);
            }
            out[b] = new Bridge(z, shop.cart(z), arms, new Vector3f((shop.lo().x + shop.hi().x) / 2, shop.hi().y - shop.hook(), z), false);
        }
        return out;
    }

    Bridge bridge(int bridge, float progress) {
        if (progress >= AircraftPlan.PAINT) {
            return paint(bridge, (progress - AircraftPlan.PAINT) / (1 - AircraftPlan.PAINT));
        }
        float at = Math.max(0, progress) / AircraftPlan.PAINT * plan.rounds();
        int round = Math.min((int) at, plan.rounds() - 1);
        float t = at - round;
        float z = Mth.lerp(ease(t / fetch), stand(round - 1, bridge), stand(round, bridge));
        return new Bridge(z, Mth.lerp(ease(t / fetch), cart(stand(round - 1, bridge)), cart(stand(round, bridge))),
                new Arm[]{arm(0, z, tool(round, bridge, 0, t)), arm(1, z, tool(round, bridge, 1, t))}, hook(round, bridge, t),
                crew[round][bridge][HOIST] != null && t >= fetch && t < placed);
    }

    private Arm arm(int side, float z, Tool tool) {
        Vector3f shoulder = plan.shoulder(side, tool.at, tool.normal, tool.rise, z), wrist = new Vector3f(tool.at).fma(shop.tool(), tool.normal);
        float far = wrist.distance(shoulder);
        if (far > shop.reach()) {
            tool.at.fma(1 - shop.reach() / far, shoulder.sub(wrist, new Vector3f()));
        }
        return new Arm(shoulder, tool.at, tool.normal, tool.work);
    }

    /** As the round before left it. */
    private Tool before(int round, int bridge, int side) {
        return round == 0 ? rest(side, plan.home[bridge]) : tool(round - 1, bridge, side, 1);
    }

    private Tool tool(int round, int bridge, int side, float t) {
        Part own = crew[round][bridge][side];
        float z = stand(round, bridge);
        if (own == null) {
            Tool rest = rest(side, z);
            Extra more = extra[round][bridge][side];
            Tool help = more == null ? null : more.tool;
            if (help == null || t < aside) {
                if (t >= aside) {
                    return rest;
                }
                float left = stand(round - 1, bridge), gone = Mth.lerp(ease(t / fetch), left, z);
                Tool from = before(round, bridge, side);
                return from.moved(gone - left).to(rest.moved(gone - z), ease(t / aside), Work.MOVE);
            }
            if (t < helping) {
                return rest.to(help, ease((t - aside) / (helping - aside)), Work.MOVE);
            }
            return stitch(more.seam, help.at, (t - helping) * roundTicks, (1 - helping) * roundTicks, help.normal, help.rise, more.join);
        }
        float rise = AircraftPlan.rise(own);
        if (t < placed) {
            float c = Math.max(0, (t - fetch) / (placed - fetch));
            Tool there = new Tool(carried(own, c), new Vector3f(own.normal).rotateY(turn(own, c)), rise, Work.CARRY);
            if (t >= fetch) {
                return there;
            }
            Tool from = before(round, bridge, side), way = from.to(there, ease(t / fetch), Work.MOVE);
            if (shop.flown() && from.normal.y > ABOVE) {
                way.at.x = Mth.lerp(ease(t / fetch / 0.7f), from.at.x, there.at.x);
                way.at.y = Mth.lerp(ease((t / fetch - 0.3f) / 0.7f), from.at.y, there.at.y);
            }
            return way;
        }
        if (shop.flown()) {
            float weld = (t - placed) / (1 - placed), reach = ease(weld / FLOWN_AT_SEAM);
            Vector3f at = along(own, Math.max(0, weld - FLOWN_AT_SEAM) * (1 - placed) * roundTicks * SEAM);
            return new Tool(new Vector3f(own.grip).lerp(at, reach), new Vector3f(own.normal), rise, reach < 1 ? Work.MOVE : Work.WELD);
        }
        return stitch(own.seam, own.grip, (t - placed) * roundTicks, (1 - placed) * roundTicks, own.normal, rise, own.stage.join());
    }

    private static Tool stitch(List<Vector3f> seam, Vector3f from, float t, float all, Vector3f normal, float rise, Work join) {
        Vector3f at = new Vector3f();
        Work work = VehicleAssembly.stitch(seam, from, t, all, at, normal, join);
        return new Tool(at, new Vector3f(normal), rise, work);
    }

    /** {@code way} blocks along the seam from its point nearest to the grip; stays at the end. */
    private static Vector3f along(Part part, float way) {
        int k = 0;
        for (int i = 1; i < part.seam.size(); i++) {
            if (part.seam.get(i).distanceSquared(part.grip) < part.seam.get(k).distanceSquared(part.grip)) {
                k = i;
            }
        }
        int step = k > part.seam.size() / 2 ? -1 : 1;
        for (; k + step >= 0 && k + step < part.seam.size(); k += step) {
            float hop = part.seam.get(k).distance(part.seam.get(k + step));
            if (way < hop) {
                return new Vector3f(part.seam.get(k)).lerp(part.seam.get(k + step), way / hop);
            }
            way -= hop;
        }
        return new Vector3f(part.seam.get(k));
    }

    /** This round's hoisted part, else one of the {@link #LATEST} in reach. */
    private @Nullable Extra extra(int round, int bridge, int side) {
        Part load = crew[round][bridge][HOIST];
        float z = stand(round, bridge);
        Extra own = load == null ? null : help(load, side, z, 1);
        if (own != null) {
            return own;
        }
        List<Extra> there = plan.parts.stream().filter(p -> p.round <= round).sorted(Comparator.comparingInt(p -> -p.round))
                .map(p -> help(p, side, z, POINTS)).filter(Objects::nonNull).limit(LATEST).toList();
        return there.isEmpty() ? null : there.get(round % there.size());
    }

    /** Points of a part's seam the arm gets at; null = none. */
    private @Nullable Extra help(Part part, int side, float z, int most) {
        Vector3f normal = new Vector3f(side == 0 ? 1 : -1, 0.6f, 0).normalize();
        List<Vector3f> seam = part.seam.stream().filter(p -> p.x * normal.x > -0.3f && plan.shoulder(side, p, normal, RISE, z)
                        .distance(new Vector3f(p).fma(shop.tool(), normal)) < shop.reach() - 0.05f)
                .sorted(Comparator.comparingDouble(p -> -p.x * normal.x)).limit(most).sorted(Comparator.comparingDouble(p -> p.z)).toList();
        return seam.isEmpty() ? null : new Extra(new Tool(new Vector3f(seam.getFirst()), normal, RISE, Work.WELD), seam, part.stage.join());
    }

    private Vector3f idle(float z) {
        return new Vector3f((shop.lo().x + shop.hi().x) / 2, shop.hi().y - shop.hook(), z);
    }

    /** A lifter goes from one load to the next, without the way over the middle; {@code RAISED} clear of what it set down. */
    private Vector3f flownHook(int round, int bridge, float t) {
        Part load = crew[round][bridge][HOIST];
        if (t >= fetch && load != null) {
            float c = (t - fetch) / (placed - fetch);
            return c < 1 ? carried(load, c) : new Vector3f(load.grip).add(0, RAISED * ease((t - placed) / (1 - placed)), 0);
        }
        Vector3f idle = idle(stand(round, bridge));
        if (t >= fetch) {
            return idle;
        }
        Vector3f from = round == 0 ? idle(plan.home[bridge]) : flownHook(round - 1, bridge, 1), to = load == null ? idle : carried(load, 0);
        float s = t / fetch, across = ease(s / 0.85f);
        return new Vector3f(Mth.lerp(across, from.x, to.x), Mth.lerp(to.y < from.y ? ease((s - 0.25f) / 0.75f) : ease(s / 0.75f), from.y, to.y), Mth.lerp(across, from.z, to.z));
    }

    private Vector3f hook(int round, int bridge, float t) {
        if (shop.flown()) {
            return flownHook(round, bridge, t);
        }
        Part load = crew[round][bridge][HOIST];
        float z = Mth.lerp(ease(t / fetch), stand(round - 1, bridge), stand(round, bridge));
        Vector3f idle = idle(z);
        if (load == null) {
            return idle;
        }
        if (t < fetch) {
            Vector3f from = carried(load, 0);
            return new Vector3f(Mth.lerp(ease(t / fetch), idle.x, from.x), idle.y, Mth.lerp(ease(t / fetch), z, from.z));
        }
        if (t < placed) {
            return carried(load, (t - fetch) / (placed - fetch));
        }
        float up = ease((t - freed) / (1 - freed) / 0.5f), home = ease(((t - freed) / (1 - freed) - 0.36f) / 0.64f);
        return new Vector3f(Mth.lerp(home, load.grip.x, idle.x), Mth.lerp(up, load.grip.y, Math.max(idle.y, load.grip.y * (1 - home) + idle.y * home)),
                Mth.lerp(home, load.grip.z, z));
    }

    // Paint

    private float swept(float t) {
        return Math.clamp((t - approach) / (sprayed - approach), 0, 1);
    }

    /** Spray guns have passed {@code z}: every bridge does its own stretch, front to back. */
    boolean painted(float z, float progress) {
        float s = swept((progress - AircraftPlan.PAINT) / (1 - AircraftPlan.PAINT));
        float along = Math.clamp((plan.hi.z - z) / (plan.hi.z - plan.lo.z), 0, 0.9999f) * shop.bridges();
        return s >= 1 || along % 1 < s;
    }

    private Bridge paint(int bridge, float t) {
        float stretch = (plan.hi.z - plan.lo.z) / shop.bridges(), front = plan.lo.z + stretch * (bridge + 1), s = swept(t);
        float gun = front - s * stretch, z = Math.clamp(gun, shop.lo().z, shop.hi().z);
        int round = plan.rounds() - 1;
        float into = ease(t / approach), out = ease((t - sprayed) / (1 - sprayed));
        Arm[] arms = new Arm[2];
        float at = Mth.lerp(into, stand(round, bridge), z);
        for (int side = 0; side < 2; side++) {
            float strokes = shop.flown() ? stretch / (2 * STROKE) : Math.max(stretch / STROKE, (sprayed - approach) * paintTicks / SWEEP);
            float wave = 0.5f - 0.5f * (float) Math.cos(s * strokes * Mth.PI);
            Tool spray = new Tool(plan.over(side, gun, wave).add(0, GUN_GAP, 0), new Vector3f(0, 1, 0), RISE, Work.SPRAY);
            Tool tool = into < 1 ? tool(round, bridge, side, 1).to(spray, into, Work.MOVE)
                    : out > 0 ? spray.to(rest(side, z), out, Work.MOVE) : spray;
            arms[side] = arm(side, at, tool);
        }
        return new Bridge(at, cart(at), arms, shop.flown() ? flownHook(round, bridge, 1).lerp(idle(at), into) : idle(at), false);
    }

    /** Jacks: 1 = under the hull, 0 = gone. */
    float propped(float progress) {
        float round = AircraftPlan.PAINT / plan.rounds();
        return ease(progress / round / fetch) * (1 - ease((progress - plan.standing * round) / round));
    }
}

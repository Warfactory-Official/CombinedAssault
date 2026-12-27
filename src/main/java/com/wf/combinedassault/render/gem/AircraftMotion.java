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

    /** Shares of a round: tool to the cart, part to its place; the rest = weld. */
    private static final float FETCH = 0.22f, PLACED = 0.66f;
    /** Share of the welding time the tool takes from the grip to the seam. */
    private static final float AT_SEAM = 0.3f;
    /** An arm without a part of its own: out of the way, then at the hoist's. */
    private static final float ASIDE = 0.36f, HELPING = 0.74f;
    private static final float FITTING = 0.1f;
    /** Shares of the paint stage: guns to their start, end of spraying. */
    private static final float APPROACH = 0.1f, SPRAYED = 0.93f;
    /** Aircraft covered by one crosswise stroke, blocks. */
    private static final float STROKE = 1.6f;
    private static final float GUN_GAP = 0.45f;
    private static final float RISE = 1.8f;
    /** Wrist of an idle arm below its shoulder. */
    private static final float LOWERED = 2.6f;
    private static final int HOIST = 2;

    final AircraftPlan plan;
    private final Shop shop;
    /** Round, bridge, lane: left arm, right arm, hoist. */
    private final Part[][][] crew;

    AircraftMotion(AircraftPlan plan) {
        this.plan = plan;
        shop = plan.shop;
        crew = new Part[plan.rounds()][shop.bridges()][3];
        for (Part part : plan.parts) {
            crew[part.round - 1][part.bridge][part.hoisted ? HOIST : part.side] = part;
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
        if (t <= FETCH) {
            return false;
        }
        out.identity();
        if (t < PLACED) {
            float c = (t - FETCH) / (PLACED - FETCH);
            Vector3f at = carried(part, c);
            out.translation(at).rotateY(turn(part, c)).scale(ease(c / 0.14f)).translate(-part.grip.x, -part.grip.y, -part.grip.z);
        }
        return true;
    }

    /** Size of a {@link AircraftPlan#loose} plate. */
    float fitted(Part part, float progress) {
        float t = (progress - plan.start(part)) / (plan.end(part) - plan.start(part));
        return ease((t - PLACED) / FITTING);
    }

    private static float turn(Part part, float c) {
        return part.skin && part.normal.y < 0.7f ? (1 - ease(c)) * (part.side == 0 ? 0.6f : -0.6f) : 0;
    }

    /** Grip on its way. */
    private Vector3f carried(Part part, float c) {
        float cart = cart(plan.stations.get(part.round - 1)[part.bridge]);
        if (part.hoisted) {
            Vector3f from = new Vector3f(shop.hi().x - 1.5f, shop.hi().y - shop.hook(), cart);
            return new Vector3f(Mth.lerp(ease(c / 0.6f), from.x, part.grip.x), Mth.lerp(ease((c - 0.5f) / 0.5f), Math.max(from.y, part.grip.y), part.grip.y),
                    Mth.lerp(ease(c / 0.6f), from.z, part.grip.z));
        }
        float side = part.side == 0 ? 1 : -1, e = ease(c), way = 1 - e;
        Vector3f from = new Vector3f(side * shop.rail(part.side), shop.lo().y, cart);
        Vector3f lift = new Vector3f(from).lerp(part.grip, 0.25f).add(0, 1.6f, 0), off = new Vector3f(part.grip).fma(1.5f, part.normal);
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
            out[b] = new Bridge(z, shop.cart(z), arms, new Vector3f((shop.lo().x + shop.hi().x) / 2, shop.hi().y - shop.hook(), z));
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
        float z = Mth.lerp(ease(t / FETCH), stand(round - 1, bridge), stand(round, bridge));
        return new Bridge(z, Mth.lerp(ease(t / FETCH), cart(stand(round - 1, bridge)), cart(stand(round, bridge))),
                new Arm[]{arm(0, z, tool(round, bridge, 0, t)), arm(1, z, tool(round, bridge, 1, t))}, hook(round, bridge, t));
    }

    private Arm arm(int side, float z, Tool tool) {
        return new Arm(plan.shoulder(side, tool.at, tool.normal, tool.rise, z), tool.at, tool.normal, tool.work);
    }

    /** As the round before left it. */
    private Tool before(int round, int bridge, int side) {
        return round == 0 ? rest(side, plan.home[bridge]) : tool(round - 1, bridge, side, 1);
    }

    private Tool tool(int round, int bridge, int side, float t) {
        Part own = crew[round][bridge][side], load = crew[round][bridge][HOIST];
        float z = stand(round, bridge);
        if (own == null) {
            Tool rest = rest(side, z);
            Tool help = load == null ? null : help(load, side, z);
            if (help == null || t < ASIDE) {
                if (t >= ASIDE) {
                    return rest;
                }
                float left = stand(round - 1, bridge), gone = Mth.lerp(ease(t / FETCH), left, z);
                Tool from = before(round, bridge, side);
                return from.moved(gone - left).to(rest.moved(gone - z), ease(t / ASIDE), Work.MOVE);
            }
            float weld = (t - HELPING) / (1 - HELPING);
            Tool there = rest.to(help, ease((t - ASIDE) / (HELPING - ASIDE)), weld < 0 ? Work.MOVE : Work.WELD);
            there.at.z += 0.15f * ease(weld * 4) * (float) Math.sin(weld * 9);
            return there;
        }
        float rise = AircraftPlan.rise(own);
        if (t < PLACED) {
            float c = Math.max(0, (t - FETCH) / (PLACED - FETCH));
            Tool there = new Tool(carried(own, c), new Vector3f(own.normal).rotateY(turn(own, c)), rise, Work.CARRY);
            return t < FETCH ? before(round, bridge, side).to(there, ease(t / FETCH), Work.MOVE) : there;
        }
        float weld = (t - PLACED) / (1 - PLACED), reach = ease(weld / AT_SEAM);
        int last = own.seam.size() - 1;
        float along = Math.clamp((weld - AT_SEAM) / (1 - AT_SEAM), 0, 1) * last;
        int k = Math.min((int) along, last);
        Vector3f at = new Vector3f(own.seam.get(k)).lerp(own.seam.get(Math.min(k + 1, last)), ease((along - k) * 1.2f));
        return new Tool(new Vector3f(own.grip).lerp(at, reach), new Vector3f(own.normal), rise, reach < 1 ? Work.MOVE : Work.WELD);
    }

    /** Point of a hoisted part's seam the arm gets at; null = none. */
    private @Nullable Tool help(Part load, int side, float z) {
        Vector3f normal = new Vector3f(side == 0 ? 1 : -1, 0.6f, 0).normalize();
        Vector3f at = load.seam.stream().filter(p -> p.x * normal.x > -0.3f && plan.shoulder(side, p, normal, RISE, z)
                        .distance(new Vector3f(p).fma(shop.tool(), normal)) < shop.reach())
                .max(Comparator.comparingDouble(p -> p.x * normal.x)).orElse(null);
        return at == null ? null : new Tool(new Vector3f(at), normal, RISE, Work.WELD);
    }

    private Vector3f idle(float z) {
        return new Vector3f((shop.lo().x + shop.hi().x) / 2, shop.hi().y - shop.hook(), z);
    }

    private Vector3f hook(int round, int bridge, float t) {
        Part load = crew[round][bridge][HOIST];
        float z = Mth.lerp(ease(t / FETCH), stand(round - 1, bridge), stand(round, bridge));
        Vector3f idle = idle(z);
        if (load == null) {
            return idle;
        }
        if (t < FETCH) {
            Vector3f from = carried(load, 0);
            return new Vector3f(Mth.lerp(ease(t / FETCH), idle.x, from.x), idle.y, Mth.lerp(ease(t / FETCH), z, from.z));
        }
        if (t < PLACED) {
            return carried(load, (t - FETCH) / (PLACED - FETCH));
        }
        float up = ease((t - 0.72f) / 0.14f), home = ease((t - 0.82f) / 0.18f);
        return new Vector3f(Mth.lerp(home, load.grip.x, idle.x), Mth.lerp(up, load.grip.y, Math.max(idle.y, load.grip.y * (1 - home) + idle.y * home)),
                Mth.lerp(home, load.grip.z, z));
    }

    // Paint

    private static float swept(float t) {
        return Math.clamp((t - APPROACH) / (SPRAYED - APPROACH), 0, 1);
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
        float into = ease(t / APPROACH), out = ease((t - SPRAYED) / (1 - SPRAYED));
        Arm[] arms = new Arm[2];
        float at = Mth.lerp(into, stand(round, bridge), z);
        for (int side = 0; side < 2; side++) {
            float wave = 0.5f - 0.5f * (float) Math.cos(s * stretch / STROKE * Mth.PI);
            Tool spray = new Tool(plan.over(side, gun, wave).add(0, GUN_GAP, 0), new Vector3f(0, 1, 0), RISE, Work.SPRAY);
            Tool tool = into < 1 ? tool(round, bridge, side, 1).to(spray, into, Work.MOVE)
                    : out > 0 ? spray.to(rest(side, z), out, Work.MOVE) : spray;
            arms[side] = arm(side, at, tool);
        }
        return new Bridge(at, cart(at), arms, idle(at));
    }

    /** Jacks: 1 = under the hull, 0 = gone. */
    float propped(float progress) {
        float round = AircraftPlan.PAINT / plan.rounds();
        return ease(progress / round / FETCH) * (1 - ease((progress - plan.standing * round) / round));
    }
}

package com.wf.combinedassault.walker.client;

import com.wf.combinedassault.dynamics.part.SuspensionUnit;
import com.wf.combinedassault.hud.HudSubjects;
import com.wf.combinedassault.walker.LegUnit;
import com.wf.combinedassault.walker.WalkerVehicle;
import com.wf.combinedassault.weapon.part.WeaponUnit;
import com.wf.gemrender.ui.Canvas;
import com.wf.wflib.ui.api.*;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import java.util.List;

/** Walker crew displays. */
public final class WalkerWidgets {
    private static final int FG = 0xFF52F06A;
    private static final int DIM = 0xFF1F7A30;
    private static final int GRID = 0xFF0E3315;
    private static final int HULL = 0xFF0A2410;
    private static final int BASE = 0x5046C8FF;
    private static final int CYAN = 0xFF46C8FF;
    private static final int AMBER = 0xFFFFB02E;
    private static final int RED = 0xFFFF4A3A;
    /** Blocks shown past the outermost foot at rest. */
    private static final double MARGIN = 2.2;
    /** Hip over the foot's rest: share of its distance ahead of the centre. */
    private static final float HIP = 0.7f;

    private WalkerWidgets() {
    }

    /** Heading-up plan: feet over the passing ground, the area they hold up, the point the weight falls on, the gun line. */
    public record Stance(float w, float h) implements WidgetDef {
        @Override
        public Widget create(Binder binder) {
            SubjectRef<WalkerVehicle> walkerRef = binder.subject(HudSubjects.WALKER);
            SubjectRef<WeaponUnit> stationRef = binder.subject(HudSubjects.STATION);
            return new Widget() {
                private float[] held = new float[0];

                @Override
                public void measure(UiEval ev) {
                    width = w;
                    height = h;
                }

                @Override
                public void draw(UiEval ev, float x, float y, float bw, float bh) {
                    WalkerVehicle walker = walkerRef.get(ev);
                    if (walker == null) {
                        return;
                    }
                    List<SuspensionUnit<?>> legs = walker.getSuspensionUnits();
                    if (held.length < legs.size() * 2) {
                        held = new float[legs.size() * 2];
                    }
                    double wide = 0, longest = 0;
                    for (int i = 0; i < legs.size(); i++) {
                        wide = Math.max(wide, Math.abs(legs.get(i).getPivotOffset().x));
                        longest = Math.max(longest, Math.abs(legs.get(i).getPivotOffset().z));
                    }
                    float pt = ev.partialTick;
                    float cx = x + w / 2, cy = y + h / 2;
                    float span = (float) (Math.max(wide, longest) + MARGIN), s = Math.min(w, h) / 2 / span;
                    Canvas c = ev.canvas;
                    c.pushClip(x, y, x + w, y + h);
                    grid(c, walker, pt, cx, cy, s, Math.max(w, h) / s);

                    float side = (float) wide * 0.62f * s, nose = (float) Math.max(longest * 0.95, 0.9) * s, cut = side * 0.45f;
                    c.quad(cx - side + cut, cy - nose, cx + side - cut, cy - nose, cx + side, cy - nose + cut, cx - side, cy - nose + cut, HULL);
                    c.fill(cx - side, cy - nose + cut, cx + side, cy + nose, HULL);
                    c.line(cx - side + cut, cy - nose, cx + side - cut, cy - nose, 0.6f, DIM);
                    c.line(cx + side - cut, cy - nose, cx + side, cy - nose + cut, 0.6f, DIM);
                    c.line(cx - side + cut, cy - nose, cx - side, cy - nose + cut, 0.6f, DIM);
                    c.line(cx - side, cy - nose + cut, cx - side, cy + nose, 0.6f, DIM);
                    c.line(cx + side, cy - nose + cut, cx + side, cy + nose, 0.6f, DIM);
                    c.line(cx - side, cy + nose, cx + side, cy + nose, 0.6f, DIM);

                    int down = 0;
                    for (int i = 0; i < legs.size(); i++) {
                        LegUnit leg = (LegUnit) legs.get(i);
                        if (leg.planted()) {
                            Vec3 at = leg.getPivotOffset().add(leg.getVisualOffset(pt));
                            down = around(down, cx - (float) at.x * s, cy - (float) at.z * s, cx, cy);
                        }
                    }
                    if (down > 2) {
                        c.fan(held, down, BASE);
                    }
                    if (down > 1) {
                        c.polyline(held, down, 0.6f, down > 2, CYAN);
                    }
                    for (int i = 0; i < legs.size(); i++) {
                        leg(c, (LegUnit) legs.get(i), pt, cx, cy, s);
                    }
                    gun(c, stationRef.get(ev), cx, cy, span * s);
                    weight(c, walker, pt, cx, cy, s);
                    c.popClip();
                }

                /** Convex already: feet sit round the centre, sorted by bearing. */
                private int around(int n, float px, float py, float cx, float cy) {
                    double bearing = Math.atan2(py - cy, px - cx);
                    int at = n;
                    while (at > 0 && Math.atan2(held[at * 2 - 1] - cy, held[at * 2 - 2] - cx) > bearing) {
                        held[at * 2] = held[at * 2 - 2];
                        held[at * 2 + 1] = held[at * 2 - 1];
                        at--;
                    }
                    held[at * 2] = px;
                    held[at * 2 + 1] = py;
                    return n + 1;
                }
            };
        }

        private static void grid(Canvas c, WalkerVehicle walker, float pt, float cx, float cy, float s, float reach) {
            double yaw = Math.toRadians(walker.getViewYRot(pt));
            float sin = (float) Math.sin(yaw), cos = (float) Math.cos(yaw);
            Vec3 at = walker.getPosition(pt);
            int n = (int) Math.ceil(reach);
            for (int k = -n; k <= n; k++) {
                float dx = (float) (Math.floor(at.x) + k - at.x), dz = (float) (Math.floor(at.z) + k - at.z);
                // World x = const, then z = const, as (port, ahead).
                line(c, cx, cy, s, dx * cos - reach * sin, -dx * sin - reach * cos, dx * cos + reach * sin, -dx * sin + reach * cos);
                line(c, cx, cy, s, dz * sin - reach * cos, dz * cos + reach * sin, dz * sin + reach * cos, dz * cos - reach * sin);
            }
        }

        private static void line(Canvas c, float cx, float cy, float s, float p0, float a0, float p1, float a1) {
            c.line(cx - p0 * s, cy - a0 * s, cx - p1 * s, cy - a1 * s, 0.4f, GRID);
        }

        private static void leg(Canvas c, LegUnit leg, float pt, float cx, float cy, float s) {
            Vec3 rest = leg.getPivotOffset();
            float hx = cx - (float) rest.x * s, hy = cy - (float) rest.z * HIP * s;
            if (leg.isDestroyed() || leg.isDetached()) {
                c.line(hx - 3, hy - 3, hx + 3, hy + 3, 1, RED);
                c.line(hx - 3, hy + 3, hx + 3, hy - 3, 1, RED);
                return;
            }
            Vec3 sole = rest.add(leg.getVisualOffset(pt));
            float fx = cx - (float) sole.x * s, fy = cy - (float) sole.z * s;
            float health = leg.getHealth() / leg.getMaxHealth();
            int argb = health > 0.66f ? FG : health > 0.33f ? AMBER : RED;
            c.line(hx, hy, fx, fy, 1.4f, argb);
            c.disc(hx, hy, 1.8f, argb);
            if (leg.planted()) {
                c.fill(fx - 2.6f, fy - 3.6f, fx + 2.6f, fy + 3.6f, argb);
            } else {
                c.fill(fx - 2.6f, fy - 3.6f, fx + 2.6f, fy + 3.6f, 0xFF000000);
                c.frame(fx - 2.6f, fy - 3.6f, fx + 2.6f, fy + 3.6f, 0.7f, argb);
            }
        }

        private static void gun(Canvas c, WeaponUnit station, float cx, float cy, float reach) {
            if (station == null) {
                return;
            }
            double yaw = Math.toRadians(station.getYRot());
            float sin = (float) Math.sin(yaw), cos = (float) Math.cos(yaw);
            c.ring(cx, cy, 5, 0.7f, FG);
            c.line(cx + sin * 5, cy - cos * 5, cx + sin * 14, cy - cos * 14, 1.6f, FG);
            c.dashed(cx + sin * 14, cy - cos * 14, cx + sin * reach, cy - cos * reach, 0.5f, 2, 2, DIM);
        }

        private static void weight(Canvas c, WalkerVehicle walker, float pt, float cx, float cy, float s) {
            Vector3f fall = walker.rotYXZ(pt).conjugate().transform(new Vector3f(0, -1, 0));
            double high = walker.centerOffset.y + walker.stance(pt);
            float px = cx - (float) (walker.centerOffset.x + fall.x * high) * s, py = cy - (float) (walker.centerOffset.z + fall.z * high) * s;
            double off = walker.offBalance();
            int argb = off > 0.6 ? RED : off > 0.06 ? AMBER : 0xFFFFFFFF;
            c.ring(px, py, 3, 0.8f, argb);
            c.line(px - 5, py, px + 5, py, 0.6f, argb);
            c.line(px, py - 5, px, py + 5, 0.6f, argb);
        }
    }
}

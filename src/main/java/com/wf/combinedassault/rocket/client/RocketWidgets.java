package com.wf.combinedassault.rocket.client;

import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.hud.HudSubjects;
import com.wf.combinedassault.rocket.RocketVehicle;
import com.wf.combinedassault.rocket.flight.Guide;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.gemrender.ui.Canvas;
import com.wf.gemrender.ui.TextBuffer;
import com.wf.wflib.ui.api.Binder;
import com.wf.wflib.ui.api.SubjectRef;
import com.wf.wflib.ui.api.UiEval;
import com.wf.wflib.ui.api.Widget;
import com.wf.wflib.ui.api.WidgetDef;
import com.wf.wflib.ui.api.json.UiWidgetTypes;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.util.Mth;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.Arrays;
import java.util.List;

/** Crew displays; layout widgets {@code rocket_ascent}, {@code rocket_stack}, {@code rocket_periscope}. */
public final class RocketWidgets {

    private static final int GLASS_TOP = 0xFF0A2226, GLASS_BOTTOM = 0xFF03090C;
    private static final int LINE = 0xFF5FE8D6, DIM = 0xFF2B7F7C, FAINT = 0xFF123A3D;
    private static final int WHITE = 0xFFEAFFFB, AMBER = 0xFFFFB63C, RED = 0xFFFF5A48, GREEN = 0xFF7DF59C;
    private static final float HEADER = 13;
    /** Press that lights the upper stage. */
    private static final int UPPER = 3;
    private static final String TEXT = "ui.combinedassault.rocket.";

    private RocketWidgets() {
    }

    public static void register() {
        UiWidgetTypes.register(CombinedAssault.modLocation("rocket_ascent"), p -> def(Ascent::new));
        UiWidgetTypes.register(CombinedAssault.modLocation("rocket_stack"), p -> def(Stack::new));
        UiWidgetTypes.register(CombinedAssault.modLocation("rocket_periscope"), p -> def(Periscope::new));
    }

    private interface Maker {
        Widget make(SubjectRef<AbstractVehicle> rocket);
    }

    private static WidgetDef def(Maker maker) {
        return (Binder binder) -> maker.make(binder.subject(HudSubjects.VEHICLE));
    }

    private abstract static class Display extends Widget {
        final TextBuffer text = new TextBuffer(24);
        private final SubjectRef<AbstractVehicle> ref;
        private final float w, h;

        Display(SubjectRef<AbstractVehicle> ref, float w, float h) {
            this.ref = ref;
            this.w = w;
            this.h = h;
        }

        @Override
        public void measure(UiEval ev) {
            width = w;
            height = h;
        }

        @Override
        public void draw(UiEval ev, float x, float y, float bw, float bh) {
            Canvas c = ev.canvas;
            c.gradient(x, y, x + w, y + h, GLASS_TOP, GLASS_BOTTOM);
            if (!(ref.get(ev) instanceof RocketVehicle ship)) {
                return;
            }
            RocketVehicle rocket = ship.root();
            c.pushClip(x, y, x + w, y + h);
            c.push().translate(x, y);
            show(c, rocket, ev.partialTick);
            c.pop();
            c.popClip();
        }

        abstract void show(Canvas c, RocketVehicle rocket, float partialTick);

        void header(Canvas c, RocketVehicle rocket, String key) {
            c.fill(0, 0, w, HEADER, FAINT);
            c.fill(0, HEADER, w, HEADER + 0.8F, LINE);
            left(c, I18n.get(TEXT + key), 4, 3, 0.9F, LINE);
            text.clear().append("T+").appendClock(seconds(rocket), false);
            right(c, text, w - 4, 3, 0.9F, WHITE);
        }

        static void left(Canvas c, CharSequence s, float x, float y, float scale, int argb) {
            c.push().translate(x, y).scale(scale);
            c.text(s, 0, 0, argb, false);
            c.pop();
        }

        static void right(Canvas c, CharSequence s, float x, float y, float scale, int argb) {
            c.push().translate(x, y).scale(scale);
            c.textRight(s, 0, 0, argb, false);
            c.pop();
        }

        static void centre(Canvas c, CharSequence s, float x, float y, float scale, int argb) {
            c.push().translate(x, y).scale(scale);
            c.textCentred(s, 0, 0, argb, false);
            c.pop();
        }
    }

    private static double seconds(RocketVehicle rocket) {
        return rocket.launched() == 0 ? 0 : (rocket.level().getGameTime() - rocket.launched()) / 20.0;
    }

    private static double climb(RocketVehicle rocket) {
        return rocket.climb();
    }

    private static double flat(RocketVehicle rocket) {
        return rocket.flat();
    }

    private static double aim(RocketVehicle rocket) {
        return Guide.tilt(rocket.height(), climb(rocket), rocket.presses() >= UPPER);
    }

    private static int fade(int argb, double alpha) {
        return (int) (Mth.clamp(alpha, 0, 1) * 255) << 24 | argb & 0xFFFFFF;
    }

    private static int mix(int from, int to, float share) {
        return 0xFF000000 | Mth.lerpInt(share, from >> 16 & 255, to >> 16 & 255) << 16
                | Mth.lerpInt(share, from >> 8 & 255, to >> 8 & 255) << 8 | Mth.lerpInt(share, from & 255, to & 255);
    }

    private static double pulse() {
        return 0.5 + 0.5 * Math.sin(System.nanoTime() / 1.6e8);
    }

    /** Flown path over the planned one, figures beside it. */
    private static final class Ascent extends Display {
        private static final float X0 = 20, Y0 = 20, X1 = 96, Y1 = 110;
        private static final double TOP = 36_000, WIDE = 20_000, ORBIT = 31_600;
        /** Downrange, height: a launch flown along {@link Guide}, m. */
        private static final float[] PLAN = {0, 0, 60, 1500, 550, 4000, 1650, 7000, 2700, 11_200, 3780, 15_450, 5290, 18_290,
                7140, 21_400, 8940, 24_290, 11_720, 28_010, 14_400, 30_600, 16_200, 31_500, 20_000, 31_700};

        private final float[] plan = new float[PLAN.length];
        private final float[] trail = new float[512];
        private int points;
        private long launch, sampled;
        private double downrange;

        Ascent(SubjectRef<AbstractVehicle> ref) {
            super(ref, 150, 120);
            for (int i = 0; i < PLAN.length; i += 2) {
                plan[i] = px(PLAN[i]);
                plan[i + 1] = py(PLAN[i + 1]);
            }
        }

        private static float px(double downrange) {
            return X0 + (float) (downrange / WIDE) * (X1 - X0);
        }

        private static float py(double height) {
            return Y1 - (float) (height / TOP) * (Y1 - Y0);
        }

        private void sample(RocketVehicle rocket) {
            if (points == 0 || rocket.launched() != launch || rocket.launched() == 0) {
                launch = rocket.launched();
                downrange = 0;
                points = 0;
                sampled = rocket.level().getGameTime();
            }
            long now = rocket.level().getGameTime();
            if (now - sampled < 20 && points > 0 || points * 2 >= trail.length) {
                return;
            }
            downrange += rocket.flat() * (now - sampled) / 20;
            sampled = now;
            trail[points * 2] = px(downrange);
            trail[points * 2 + 1] = py(rocket.height());
            points++;
        }

        @Override
        void show(Canvas c, RocketVehicle rocket, float partialTick) {
            header(c, rocket, "ascent");
            sample(rocket);
            for (int km = 0; km <= 30; km += 10) {
                float y = py(km * 1000);
                c.line(X0, y, X1, y, 0.5F, FAINT);
                right(c, text.clear().append(km), X0 - 3, y - 3, 0.75F, DIM);
            }
            for (int km = 0; km <= 20; km += 5) {
                c.line(px(km * 1000), Y0, px(km * 1000), Y1, 0.5F, FAINT);
            }
            float orbit = py(ORBIT);
            c.gradient(X0, orbit - 7, X1, orbit, 0x00FFB63C, 0x30FFB63C);
            c.dashed(X0, orbit, X1, orbit, 0.8F, 3, 2, AMBER);
            left(c, I18n.get(TEXT + "orbit"), X0 + 3, orbit - 8, 0.8F, AMBER);
            c.polyline(plan, plan.length / 2, 0.8F, false, DIM);
            if (points > 1) {
                c.polyline(trail, points, 3.4F, false, 0x385FE8D6);
                c.polyline(trail, points, 1.3F, false, LINE);
            }
            c.line(X0, Y1, X1, Y1, 0.9F, DIM);
            c.line(X0, Y0, X0, Y1, 0.9F, DIM);
            float x = Mth.clamp(px(downrange), X0, X1);
            float y = Mth.clamp(py(rocket.height()), Y0, Y1);
            c.ring(x, y, 4 + (float) pulse() * 3, 0.8F, fade(LINE, 0.8 - 0.6 * pulse()));
            c.push().translate(x, y).rotate((float) Math.toRadians(rocket.tilt()));
            c.triangle(0, -5, -2.4F, 3, 2.4F, 3, WHITE);
            c.pop();

            double climb = climb(rocket);
            double flat = flat(rocket);
            figure(c, 18, "speed", Math.round(Math.hypot(climb, flat)), 0, "m/s");
            figure(c, 39, "climb", Math.round(climb), 0, "m/s");
            figure(c, 60, "height", rocket.height() / 1000, 1, "km");

            // Nose against the guide: quarter circle, up to level.
            float cx = 112, cy = 112, r = 24;
            c.arc(cx, cy, r, 0.9F, -Mth.HALF_PI, Mth.HALF_PI, DIM);
            for (int d = 0; d <= 90; d += 15) {
                float s = Mth.sin(d * Mth.DEG_TO_RAD), k = Mth.cos(d * Mth.DEG_TO_RAD);
                c.line(cx + s * r, cy - k * r, cx + s * (r - 3), cy - k * (r - 3), 0.6F, DIM);
            }
            double aim = aim(rocket);
            double tilt = rocket.tilt();
            int held = Math.abs(aim - tilt) < 3 ? GREEN : WHITE;
            hand(c, cx, cy, r + 3, aim, 2.2F, AMBER);
            hand(c, cx, cy, r - 2, tilt, 1.4F, held);
            c.disc(cx, cy, 1.8F, held);
            right(c, text.clear().append(Math.round(tilt)).append('°'), 147, 84, 0.75F, held);
        }

        private static void hand(Canvas c, float cx, float cy, float r, double degrees, float width, int argb) {
            double a = Math.toRadians(Mth.clamp(degrees, -10, 100));
            c.line(cx, cy, cx + (float) Math.sin(a) * r, cy - (float) Math.cos(a) * r, width, argb);
        }

        private void figure(Canvas c, float y, String key, double value, int decimals, String unit) {
            left(c, I18n.get(TEXT + key), 101, y, 0.8F, LINE);
            right(c, unit, 147, y, 0.8F, DIM);
            right(c, text.clear().append(value, decimals), 147, y + 8, 1.2F, WHITE);
        }
    }

    /** The rocket as it stands now, tanks filled to their level, and the presses to come. */
    private static final class Stack extends Display {
        private static final String[] STEPS = {"ignition", "boosters", "core", "shroud", "release"};
        private static final float MID = 36, FOOT = 104, TALL = 84;
        /** Drawn wider than scale: 46 m x 2.7 m reads as a line. */
        private static final float STOUT = 1.9F;

        private float shownScale;
        private final Quaternionf turned = new Quaternionf();
        private final Vector3f at = new Vector3f();

        Stack(SubjectRef<AbstractVehicle> ref) {
            super(ref, 150, 120);
        }

        @Override
        void show(Canvas c, RocketVehicle rocket, float partialTick) {
            header(c, rocket, "stages");
            List<RocketVehicle> all = rocket.stages();
            rocket.rotYXZ().conjugate(turned);
            float high = 1;
            for (RocketVehicle part : all) {
                high = Math.max(high, place(rocket, part).y + part.length());
            }
            float want = Math.min(TALL / high, 5);
            shownScale = shownScale == 0 ? want : shownScale + (want - shownScale) * 0.12F;
            c.fill(4, 17, 68, 116, 0x28000000);
            c.frame(4, 17, 68, 116, 0.6F, FAINT);
            boolean covered = all.stream().anyMatch(part -> !part.crewed() && part.separates() == 4);
            for (int pass = 0; pass < 2; pass++) {
                for (RocketVehicle part : all) {
                    Vector3f foot = place(rocket, part);
                    boolean side = Math.hypot(foot.x, foot.z) > 1;
                    // Front booster last, over the core.
                    boolean front = side && Math.abs(foot.x + foot.z) < 1;
                    if (front == (pass == 1) && !(covered && part.crewed())) {
                        part(c, part, MID + (foot.x + foot.z) * Mth.SQRT_OF_TWO / 2 * shownScale * STOUT, FOOT - foot.y * shownScale, side);
                    }
                }
            }
            steps(c, rocket);
            left(c, I18n.get(TEXT + "fuel"), 75, 86.5F, 0.8F, LINE);
            gauge(c, 75, 94, 71, rocket.tank(), rocket.tank() < 0.15F ? RED : rocket.tank() < 0.3F ? AMBER : LINE);
            left(c, I18n.get(TEXT + "throttle"), 75, 100.5F, 0.8F, LINE);
            gauge(c, 75, 108, 71, rocket.throttleSet(), GREEN);
        }

        private Vector3f place(RocketVehicle rocket, RocketVehicle part) {
            return at.set((float) (part.getX() - rocket.getX()), (float) (part.getY() - rocket.getY()), (float) (part.getZ() - rocket.getZ()))
                    .rotate(turned);
        }

        private void part(Canvas c, RocketVehicle part, float x, float foot, boolean side) {
            float w = part.radius() * shownScale * STOUT, h = part.length() * shownScale;
            float top = foot - h;
            float neck = side ? w * 0.25F : w;
            float shoulder = foot;
            if (!part.hasTank()) {
                shoulder = part.crewed() ? foot - h * 0.55F : foot - h * 0.62F;
                neck = w * 0.35F;
            } else if (side) {
                shoulder = foot - h * 0.3F;
            } else {
                shoulder = top;
            }
            int shell = mix(0x0C2A2D, 0x1B5558, 0.5F);
            c.fill(x - w, shoulder, x + w, foot, shell);
            c.quad(x - neck, top, x + neck, top, x + w, shoulder, x - w, shoulder, shell);
            if (part.hasTank()) {
                float fuel = part.fuelShare();
                int level = fuel < 0.1F ? RED : fuel < 0.25F ? AMBER : LINE;
                float y = foot - h * fuel;
                float mouth = y < shoulder ? Mth.lerp((shoulder - y) / Math.max(shoulder - top, 0.01F), w, neck) : w;
                float low = Math.max(y, shoulder);
                c.fill(x - w, low, x + w, foot, fade(level, 0.55));
                if (y < shoulder) {
                    c.quad(x - mouth, y, x + mouth, y, x + w, shoulder, x - w, shoulder, fade(level, 0.55));
                }
                c.line(x - mouth, y, x + mouth, y, 0.9F, level);
            }
            int edge = part.burn() > 0 ? WHITE : LINE;
            c.line(x - w, foot, x + w, foot, 0.7F, edge);
            c.line(x - w, foot, x - w, shoulder, 0.7F, edge);
            c.line(x + w, foot, x + w, shoulder, 0.7F, edge);
            c.line(x - w, shoulder, x - neck, top, 0.7F, edge);
            c.line(x + w, shoulder, x + neck, top, 0.7F, edge);
            c.line(x - neck, top, x + neck, top, 0.7F, edge);
            if (part.burn() > 0) {
                float long_ = (5 + 4 * (float) Math.abs(Math.sin(System.nanoTime() / 4.3e7 + x))) * part.burn();
                c.triangle(x - w * 0.8F, foot + 1, x + w * 0.8F, foot + 1, x, foot + 1 + long_, 0xC0FF8A2A);
                c.triangle(x - w * 0.4F, foot + 1, x + w * 0.4F, foot + 1, x, foot + 1 + long_ * 0.55F, 0xFFFFF2C0);
            }
        }

        private void steps(Canvas c, RocketVehicle rocket) {
            int done = rocket.presses();
            float x = 79;
            for (int i = 0; i < STEPS.length; i++) {
                float y = 23 + i * 13;
                if (i + 1 < STEPS.length) {
                    c.line(x, y + 3, x, y + 10, 0.9F, i + 1 < done ? GREEN : FAINT);
                }
                if (i < done) {
                    c.disc(x, y, 3, GREEN);
                    c.line(x - 1.4F, y, x - 0.3F, y + 1.2F, 0.8F, GLASS_BOTTOM);
                    c.line(x - 0.3F, y + 1.2F, x + 1.6F, y - 1.3F, 0.8F, GLASS_BOTTOM);
                } else {
                    c.ring(x, y, 2.6F, 0.9F, i == done ? AMBER : DIM);
                    if (i == done) {
                        c.disc(x, y, 1.3F, fade(AMBER, 0.3 + 0.7 * pulse()));
                    }
                }
                left(c, I18n.get(TEXT + "step." + STEPS[i]), x + 7, y - 3, 0.85F, i < done ? DIM : i == done ? AMBER : WHITE);
            }
        }

        private static void gauge(Canvas c, float x, float y, float w, float share, int argb) {
            int cells = 18;
            float cell = w / cells;
            for (int i = 0; i < cells; i++) {
                c.fill(x + i * cell, y, x + (i + 1) * cell - 0.9F, y + 5, i < Math.round(share * cells) ? argb : FAINT);
            }
        }
    }

    /** Along the nose: sky going black, the ground's edge rising as the rocket lies over, guide and path marks. */
    private static final class Periscope extends Display {
        private static final float SIZE = 120, C = SIZE / 2, R = 57;
        private static final float PER_DEGREE = R / 42;
        private static final int STARS = 60;

        private final float[] starX = new float[STARS], starY = new float[STARS];

        Periscope(SubjectRef<AbstractVehicle> ref) {
            super(ref, SIZE, SIZE);
            java.util.Random random = new java.util.Random(1957);
            for (int i = 0; i < STARS; i++) {
                starX[i] = random.nextFloat() * SIZE;
                starY[i] = random.nextFloat() * SIZE * 2;
            }
        }

        @Override
        void show(Canvas c, RocketVehicle rocket, float partialTick) {
            float high = (float) Mth.clamp(rocket.height() / 30_000, 0, 1);
            float dark = (float) (1 - Mth.clamp(rocket.surroundings().air(rocket.position()), 0, 1));
            double tilt = rocket.tilt();
            double nose = 90 - tilt;
            float horizon = C + (float) (nose + 6 * high) * PER_DEGREE;
            c.gradient(0, 0, SIZE, SIZE, mix(0x5B94D8, 0x000006, dark), mix(0xA9CDF2, 0x061A3C, dark));
            for (int i = 0; i < STARS; i++) {
                float y = (float) Mth.positiveModulo(starY[i] + nose * PER_DEGREE, SIZE * 2);
                if (y < Math.min(SIZE, horizon)) {
                    c.disc(starX[i], y, i % 5 == 0 ? 0.9F : 0.5F, fade(0xFFFFFFFF, (dark - 0.45) * 2));
                }
            }
            float globe = Mth.lerp(dark, 1400, 230);
            for (int i = 6; i > 0; i--) {
                c.disc(C, horizon + globe, globe + i * 1.6F, fade(0xFF7EC8FF, 0.10));
            }
            c.disc(C, horizon + globe, globe, mix(0x4F7F48, 0x1F5C86, dark));
            c.ring(C, horizon + globe, globe, 1, 0xFFC8ECFF);

            for (int d = -90; d <= 90; d += 10) {
                float y = C + (float) (nose - d) * PER_DEGREE;
                if (Math.abs(y - C) > R - 8) {
                    continue;
                }
                float half = d == 0 ? 26 : d % 30 == 0 ? 15 : 8;
                c.line(C - half, y, C - 5, y, 0.7F, 0xC0EAFFFB);
                c.line(C + 5, y, C + half, y, 0.7F, 0xC0EAFFFB);
                if (d % 30 == 0) {
                    left(c, text.clear().append(90 - d), C + half + 2, y - 3, 0.75F, WHITE);
                }
            }
            double off = aim(rocket) - tilt;
            float guide = C + (float) Mth.clamp(off * PER_DEGREE, -R + 14, R - 14);
            int held = Math.abs(off) < 3 ? GREEN : AMBER;
            for (int s = -1; s <= 1; s += 2) {
                c.line(C + s * 30, guide, C + s * 20, guide, 1.6F, held);
                c.line(C + s * 20, guide, C + s * 20, guide + 4, 1.6F, held);
            }
            double climb = climb(rocket), flat = flat(rocket);
            if (Math.hypot(climb, flat) > 5) {
                float y = C - (float) (Math.toDegrees(Math.atan2(climb, flat)) - nose) * PER_DEGREE;
                if (Math.abs(y - C) < R - 6) {
                    c.ring(C, y, 3, 0.9F, LINE);
                    c.line(C - 8, y, C - 3, y, 0.9F, LINE);
                    c.line(C + 3, y, C + 8, y, 0.9F, LINE);
                    c.line(C, y - 3, C, y - 6, 0.9F, LINE);
                }
            }
            c.line(C - 4, C, C + 4, C, 0.9F, WHITE);
            c.line(C, C - 4, C, C + 4, 0.9F, WHITE);

            // Round eyepiece: covers the square's corners.
            c.ring(C, C, R + 20, 40, 0xFF05090A);
            c.ring(C, C, R, 1.2F, DIM);
            for (int d = 0; d < 360; d += 10) {
                float s = Mth.sin(d * Mth.DEG_TO_RAD), k = Mth.cos(d * Mth.DEG_TO_RAD);
                float in = d % 30 == 0 ? R - 5 : R - 2.5F;
                c.line(C + s * R, C - k * R, C + s * in, C - k * in, 0.7F, LINE);
            }
            centre(c, text.clear().append(Math.round(tilt)).append('°'), C, SIZE - 20, 1, held);
        }
    }
}

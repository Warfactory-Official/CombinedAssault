package com.wf.combinedassault.vehicle.audio;

import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.ballistics.hit.SurfaceMaterial;
import com.wf.wflib.armor.api.hull.HullOutcome;
import com.wf.wflib.audio.api.Blasts;
import com.wf.wflib.audio.api.SoundSpec;
import com.wf.wflib.damage.api.ThreatKind;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/** A round's strike by surface x kind x caliber x outcome; a vehicle's own detonation by cause. */
public final class HitSounds {
    /** Autocannon below, tank gun from here, mm. */
    static final float SHELL_MM = 60;

    private static final SoundSpec TYRE = hit("tyre", 0.7f, 64);
    private static final SoundSpec GLASS = hit("glass", 0.7f, 64);
    private static final SoundSpec CANVAS = hit("canvas", 0.5f, 48);
    private static final Voices BULLET = new Voices(hit("bullet.ricochet", 0.7f, 96), hit("bullet.stop", 0.7f, 96),
            hit("bullet.pen", 0.7f, 96), hit("bullet.pen", 0.7f, 96));
    private static final Voices AUTO = new Voices(hit("auto.ricochet", 1, 160), hit("auto.stop", 1, 160),
            hit("auto.pen", 1, 160), hit("auto.pen", 1, 160));
    private static final Voices SHELL = new Voices(hit("shell.ricochet", 1, 300), hit("shell.stop", 1, 300),
            hit("shell.pen", 1, 300), hit("shell.overmatch", 1, 300));
    private static final Voices HEAT = new Voices(hit("heat.stop", 1, 240), hit("heat.stop", 1, 240),
            hit("heat.pen", 1, 240), hit("heat.pen", 1, 240));

    private record Voices(SoundSpec ricochet, SoundSpec stop, SoundSpec pen, SoundSpec overmatch) {
        SoundSpec of(@Nullable HullOutcome outcome) {
            return switch (outcome) {
                case RICOCHET -> ricochet;
                case PENETRATION -> pen;
                case OVERMATCH -> overmatch;
                case ABSORBED, PARTIAL -> stop;
                case null -> stop;
            };
        }
    }

    private HitSounds() {
    }

    public static SoundSpec strike(SurfaceMaterial surface, ThreatKind kind, float caliberMm, @Nullable HullOutcome outcome) {
        if (caliberMm < SHELL_MM) {
            switch (surface) {
                case RUBBER -> {
                    return TYRE;
                }
                case GLASS -> {
                    return GLASS;
                }
                case SOFT -> {
                    return CANVAS;
                }
                default -> {
                }
            }
        }
        Voices voices = kind.isShapedCharge() ? HEAT
                : kind == ThreatKind.SMALL_ARMS ? BULLET
                : caliberMm < SHELL_MM ? AUTO : SHELL;
        return voices.of(outcome);
    }

    /** Reactive armour brick. */
    public static List<SoundSpec> era() {
        return List.of(hit("era", 1, 200), Blasts.thump(0.5f, 1, 100), Blasts.smallTail(0.35f, 200));
    }

    /** A wreck going up; {@code range}: near layer reach. */
    public static List<SoundSpec> detonation(boolean ammunition, float range) {
        List<SoundSpec> layers = new ArrayList<>(Blasts.large(range));
        layers.set(0, spec(ammunition ? "blast.ammunition" : "blast.fuel", 1, range));
        return layers;
    }

    private static SoundSpec hit(String name, float volume, float range) {
        return spec("hit." + name, volume, range);
    }

    private static SoundSpec spec(String event, float volume, float range) {
        return new SoundSpec(CombinedAssault.modLocation(event), volume, 0.95f, 0.1f, range, 0);
    }
}

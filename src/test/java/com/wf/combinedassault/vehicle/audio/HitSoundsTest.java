package com.wf.combinedassault.vehicle.audio;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.wf.combinedassault.ballistics.hit.SurfaceMaterial;
import com.wf.wflib.armor.api.hull.HullOutcome;
import com.wf.wflib.audio.api.SoundSpec;
import com.wf.wflib.damage.api.ThreatKind;
import org.junit.jupiter.api.Test;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

class HitSoundsTest {
    private static final String ASSETS = "/assets/combinedassault/";

    @Test
    void everyStrikeHasItsRecordings() throws Exception {
        List<SoundSpec> all = new ArrayList<>(List.of(HitSounds.era().getFirst(),
                HitSounds.detonation(true, 150).getFirst(), HitSounds.detonation(false, 150).getFirst()));
        for (SurfaceMaterial surface : SurfaceMaterial.values()) {
            for (ThreatKind kind : ThreatKind.values()) {
                for (float caliber : new float[]{7.62f, 30, 120}) {
                    all.add(HitSounds.strike(surface, kind, caliber, null));
                    for (HullOutcome outcome : HullOutcome.values()) {
                        all.add(HitSounds.strike(surface, kind, caliber, outcome));
                    }
                }
            }
        }
        JsonObject events;
        try (var in = new InputStreamReader(getClass().getResourceAsStream(ASSETS + "sounds.json"), StandardCharsets.UTF_8)) {
            events = JsonParser.parseReader(in).getAsJsonObject();
        }
        for (SoundSpec spec : all) {
            JsonObject event = events.getAsJsonObject(spec.event().getPath());
            assertNotNull(event, spec.event().toString());
            for (JsonElement sound : event.getAsJsonArray("sounds")) {
                String path = ASSETS + "sounds/" + sound.getAsString().split(":")[1] + ".ogg";
                assertNotNull(getClass().getResource(path), path);
            }
        }
    }

    @Test
    void outcomeAndSurfacePickTheVoice() {
        assertEquals("hit.shell.overmatch", strike(SurfaceMaterial.STEEL, ThreatKind.KINETIC, 120, HullOutcome.OVERMATCH));
        assertEquals("hit.auto.ricochet", strike(SurfaceMaterial.STEEL, ThreatKind.KINETIC, 30, HullOutcome.RICOCHET));
        assertEquals("hit.bullet.stop", strike(SurfaceMaterial.STEEL, ThreatKind.SMALL_ARMS, 7.62f, null));
        assertEquals("hit.tyre", strike(SurfaceMaterial.RUBBER, ThreatKind.SMALL_ARMS, 7.62f, null));
        assertEquals("hit.heat.pen", strike(SurfaceMaterial.RUBBER, ThreatKind.HEAT, 84, HullOutcome.PENETRATION));
    }

    private static String strike(SurfaceMaterial surface, ThreatKind kind, float caliber, HullOutcome outcome) {
        return HitSounds.strike(surface, kind, caliber, outcome).event().getPath();
    }
}

package com.wf.combinedassault.weapon.ordnance;

import com.google.gson.JsonParser;
import com.wf.wflib.ammo.api.AmmoVariant;
import com.wf.wflib.ammo.api.Calibre;
import com.wf.wflib.ammo.api.Casing;
import com.wf.wflib.damage.api.Core;
import com.wf.wflib.damage.api.Penetrator;
import com.wf.wflib.platform.ids.Ids;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CartridgeDefsTest {
    private static final String ROUND = "\"calibre\":\"x:gun\",\"name\":\"AP\",\"speed\":900,\"projectileMassKg\":10,"
            + "\"damagePerKJ\":0.3";

    private static AmmoVariant round(String more) {
        return CartridgeDefs.round(Ids.of("x", "gun/ap"), JsonParser.parseString("{" + ROUND + more + "}").getAsJsonObject());
    }

    private static String error(String more) {
        return assertThrows(IllegalArgumentException.class, () -> round(more)).getMessage();
    }

    @Test
    void aRoundKeepsItsNumbersAndPenetratorClass() {
        AmmoVariant v = round(",\"armorPenMm\":235,\"penetrator\":\"apds\",\"tip\":\"#1a1a1a\"");
        assertEquals(900f, v.speed());
        assertEquals(235f, v.armorPenMm());
        assertEquals(Penetrator.APDS.penExponent, v.penExponent());
        assertEquals(Core.TUNGSTEN, v.core());
        assertEquals(0x1a1a1a, v.tip());
        assertEquals(AmmoVariant.NONE, v.tracer());
    }

    @Test
    void mistakesNameTheKey() {
        assertTrue(error(",\"armourPenMm\":235").contains("armourPenMm"));
        assertTrue(error(",\"penetrator\":\"dart\"").contains("apfsds"));
        assertTrue(error(",\"tip\":\"black\"").contains("tip"));
        assertTrue(error(",\"pellets\":1.5").contains("pellets"));
        assertTrue(error(",\"explosive\":{\"warhead\":\"wflib:standard\",\"size\":2,\"mm\":1}").contains("mm"));
    }

    @Test
    void aCalibreDefaultsToAStraightBrassCase() {
        Calibre c = CartridgeDefs.calibre(Ids.of("x", "gun"), JsonParser.parseString("{\"name\":\"Gun\",\"kind\":\"tank\","
                + "\"bulletMm\":100,\"caseLengthMm\":600,\"caseMm\":120,\"overallMm\":900,\"projectileLengthMm\":380}")
                .getAsJsonObject());
        assertEquals(120f, c.neckMm());
        assertEquals(Casing.CANNON, c.casing());
        assertEquals("x:cartridge_gun", c.itemId().toString());
    }
}

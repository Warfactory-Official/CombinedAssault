package com.wf.combinedassault.screen;

import com.google.gson.JsonParser;
import com.wf.wflib.pda.client.theme.PdaThemeJson;
import com.wf.wflib.ui.api.theme.PdaTheme;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** The bundled wf2 theme supplies every Ore key ({@link Ore#apply} throws on a missing one). */
class OreThemeTest {
    @Test
    void bundledWf2SuppliesEveryOreKey() throws IOException {
        PdaTheme wf2 = bundledWf2();
        Ore.apply(wf2);
        assertEquals(0xFFE0E0E0, Ore.INK);
        assertEquals(0xFFA4281D, Ore.GOLD);
        assertEquals(0xFFA4281D, Ore.Tone.RED.base);
        assertEquals(0xFF3F6B3A, Ore.Tone.GREEN.base);
        assertEquals(0xFF4A2220, Ore.TILE_ON);
    }

    private static PdaTheme bundledWf2() throws IOException {
        try (InputStream in = OreThemeTest.class.getClassLoader()
                .getResourceAsStream("assets/wflib/pda_themes/wf2.json")) {
            if (in == null) {
                throw new IOException("wf2.json not on the test classpath");
            }
            return PdaThemeJson.parse("wf2", JsonParser.parseReader(
                    new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject()).theme();
        }
    }
}

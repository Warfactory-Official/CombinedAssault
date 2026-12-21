package com.wf.combinedassault.screen;

import com.wf.combinedassault.CombinedAssault;
import com.wf.wflib.ui.api.UiLayout;
import com.wf.wflib.ui.api.WidgetDef;
import com.wf.wflib.ui.api.widget.Place;
import com.wf.wflib.ui.api.widget.Point;
import com.wf.wflib.ui.api.widget.Transform;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.wf.wflib.pda.api.client.PdaThemeState;
import com.wf.wflib.ui.api.theme.PdaTheme;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceLocation;

/**
 * Ore look (ApricityUI Ore theme + CA overrides) for CA screens on wfUI. Layout unit = CSS px at 1080 window height,
 * GUI scale ignored (Apricity browser viewport parity). {@link #W} / {@link #H} = screen in units.
 */
public final class Ore {
    public static final float REFERENCE = 1080;
    public static final String W = "(ui.width * 1080 / ui.height)";
    public static final String H = "1080";

    public static final ResourceLocation DISPLAY_FONT = CombinedAssault.modLocation("ore_display");
    public static final Style DISPLAY = Style.EMPTY.withFont(DISPLAY_FONT);
    public static final Style BOLD = Style.EMPTY.withBold(true);

    public static int INK;
    public static int INK_MUTED;
    public static int WHITE;
    public static int BLUE;
    public static int EDGE;
    public static int EDGE_LIGHT;
    public static int EDGE_DARK;
    public static int GOLD;
    public static int ERROR;
    public static int PLACEHOLDER;
    public static int FIELD_SELECT;
    public static int SURFACE;
    public static int SURFACE_DEEP;
    public static int FIELD_SHADOW;
    public static int ROW;
    public static int ROW_HOVER;
    public static int ROW_HOVER_EDGE;
    public static int ROW_ACTIVE;
    public static int LIST_ITEM;
    public static int LIST_ITEM_HOVER;
    public static int NAV;
    public static int NAV_SHADOW;
    public static int NAV_EDGE;
    public static int INSET;
    public static int TRACK;
    public static int AXIS;
    public static int VIEWPORT;
    public static int VIEWPORT_EDGE;
    public static int VIEWPORT_HI;
    public static int VIEWPORT_LO;
    public static int SHADE;
    public static int PRESS_HI;
    public static int PRESS_LO;
    public static int TEXT_SHADOW;
    public static int OFF_EDGE;
    public static int OFF_FILL;
    public static int OFF_SHADOW;
    public static int OFF_HI;
    public static int OFF_INK;
    public static int CHECK_DOWN;
    public static int CHECK_HOVER;
    public static int CHECK_OFF;
    public static int HIGHLIGHT;
    public static int HIGHLIGHT_SOFT;
    public static int METER_TRACK;
    public static int METER_TOP;
    public static int SLOT_FACE;
    public static int SLOT_DARK;
    public static int SLOT_LIGHT;
    public static int BACKDROP;
    public static int TILE_BACK;
    public static int TILE_HOVER;
    public static int TILE_ON;
    public static int TILE_EDGE;
    public static int TILE_EDGE_HOVER;
    public static int TILE_SHADE;
    public static int TILE_SHADE_ON;
    public static int TILE_LIGHT;
    public static int TILE_LIGHT_ON;
    public static int SCROLL_THUMB;

    /** Button fills: base, hover, bottom shadow, highlight. */
    public enum Tone {
        GREEN, PURPLE, RED;

        public int base;
        public int hover;
        public int shadow;
        public int hi;
    }

    private static PdaTheme applied;

    /** Theme colours into the fields. Keys missing from the theme => fail. */
    public static void apply(PdaTheme t) {
        JsonObject o = t.ore();
        INK = t.text();
        INK_MUTED = t.dim();
        EDGE = t.edge();
        EDGE_LIGHT = t.hi();
        EDGE_DARK = t.bar();
        GOLD = t.accent();
        ERROR = t.alert();
        PLACEHOLDER = t.dim();
        FIELD_SELECT = t.select();
        SURFACE = t.panel();
        SURFACE_DEEP = t.back();
        FIELD_SHADOW = t.field();
        ROW = t.bar();
        ROW_HOVER = t.hover();
        ROW_HOVER_EDGE = t.hi();
        ROW_ACTIVE = t.select();
        LIST_ITEM = t.panel();
        LIST_ITEM_HOVER = t.hover();
        WHITE = color(o, "white");
        BLUE = color(o, "blue");
        NAV = color(o, "nav");
        NAV_SHADOW = color(o, "navShadow");
        NAV_EDGE = color(o, "navEdge");
        INSET = color(o, "inset");
        TRACK = color(o, "track");
        AXIS = color(o, "axis");
        VIEWPORT = color(o, "viewport");
        VIEWPORT_EDGE = color(o, "viewportEdge");
        VIEWPORT_HI = color(o, "viewportHi");
        VIEWPORT_LO = color(o, "viewportLo");
        SHADE = color(o, "shade");
        PRESS_HI = color(o, "pressHi");
        PRESS_LO = color(o, "pressLo");
        TEXT_SHADOW = color(o, "textShadow");
        OFF_EDGE = color(o, "offEdge");
        OFF_FILL = color(o, "offFill");
        OFF_SHADOW = color(o, "offShadow");
        OFF_HI = color(o, "offHi");
        OFF_INK = color(o, "offInk");
        CHECK_DOWN = color(o, "checkDown");
        CHECK_HOVER = color(o, "checkHover");
        CHECK_OFF = color(o, "checkOff");
        HIGHLIGHT = color(o, "highlight");
        HIGHLIGHT_SOFT = color(o, "highlightSoft");
        METER_TRACK = color(o, "meterTrack");
        METER_TOP = color(o, "meterTop");
        SLOT_FACE = color(o, "slotFace");
        SLOT_DARK = color(o, "slotDark");
        SLOT_LIGHT = color(o, "slotLight");
        BACKDROP = color(o, "backdrop");
        TILE_BACK = color(o, "tileBack");
        TILE_HOVER = color(o, "tileHover");
        TILE_ON = color(o, "tileOn");
        TILE_EDGE = color(o, "tileEdge");
        TILE_EDGE_HOVER = color(o, "tileEdgeHover");
        TILE_SHADE = color(o, "tileShade");
        TILE_SHADE_ON = color(o, "tileShadeOn");
        TILE_LIGHT = color(o, "tileLight");
        TILE_LIGHT_ON = color(o, "tileLightOn");
        SCROLL_THUMB = color(o, "scrollThumb");
        JsonObject tones = object(o, "tones");
        tone(Tone.GREEN, object(tones, "green"));
        tone(Tone.PURPLE, object(tones, "purple"));
        tone(Tone.RED, object(tones, "red"));
    }

    /** Re-applies when the player's PDA theme object changed; call at the start of each frame. */
    public static void sync() {
        PdaTheme now = PdaThemeState.theme();
        if (now != applied) {
            apply(now);
            applied = now;
        }
    }

    private static void tone(Tone tone, JsonObject o) {
        tone.base = color(o, "base");
        tone.hover = color(o, "hover");
        tone.shadow = color(o, "shadow");
        tone.hi = color(o, "hi");
    }

    private static JsonObject object(JsonObject o, String key) {
        JsonElement e = o.get(key);
        if (e == null || !e.isJsonObject()) {
            throw new IllegalStateException("ore theme object missing: " + key);
        }
        return e.getAsJsonObject();
    }

    /** {@code #RRGGBB} (opaque) or {@code #AARRGGBB}. */
    private static int color(JsonObject o, String key) {
        JsonElement e = o.get(key);
        if (e == null || !e.isJsonPrimitive()) {
            throw new IllegalStateException("ore theme colour missing: " + key);
        }
        String hex = e.getAsString();
        if (hex.length() != 7 && hex.length() != 9 || hex.charAt(0) != '#') {
            throw new IllegalStateException("ore theme colour " + key + " not #RRGGBB/#AARRGGBB: " + hex);
        }
        long v = Long.parseLong(hex.substring(1), 16);
        return (int) (hex.length() == 7 ? 0xFF000000L | v : v);
    }

    /** Value of the innermost repeat item ({@code null} outside a repeat). */
    @FunctionalInterface
    public interface Str {
        String get(Object item);
    }

    @FunctionalInterface
    public interface Flag {
        boolean get(Object item);
    }

    @FunctionalInterface
    public interface Num {
        float get(Object item);
    }

    private Ore() {
    }

    /** Translation of {@code key}, re-resolved on language change only. */
    public static Str tr(String key) {
        return new Str() {
            private String language;
            private String text;

            @Override
            public String get(Object item) {
                String now = Minecraft.getInstance().getLanguageManager().getSelected();
                if (!now.equals(language)) {
                    language = now;
                    text = Component.translatable(key).getString();
                }
                return text;
            }
        };
    }

    /** Full-screen layout in Ore units. */
    public static UiLayout layout(String name, WidgetDef root) {
        return new UiLayout(CombinedAssault.modLocation("screen/" + name),
                new Transform("0", "0", "0", "ui.height / " + REFERENCE, Point.TOP_LEFT, root)).absolute();
    }

    /** Muted 12 px note centred at the top of a body {@code w} wide (CSS {@code .empty-state}). */
    public static WidgetDef note(String key, String w) {
        return new Place("(" + w + ") / 2", "9", Point.TOP, Label.plain(tr(key), INK_MUTED, 12));
    }

    public static String f(float v) {
        return Float.toString(v);
    }

    /** Share of {@code total} units: {@code pct(W, 0.25f)}. */
    public static String pct(String total, float share) {
        return "(" + total + " * " + share + ")";
    }
}

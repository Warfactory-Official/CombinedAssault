package com.wf.combinedassault.props.flag.client;

import com.wf.combinedassault.props.flag.FlagChoice;
import com.wf.combinedassault.props.flag.FlagImage;
import com.wf.combinedassault.props.flag.FlagItem;
import com.wf.combinedassault.props.flag.FlagSize;
import com.wf.combinedassault.props.flag.message.ServerFlagPicker;
import com.wf.combinedassault.screen.*;
import com.wf.gemrender.ui.Canvas;
import com.wf.wflib.ui.api.*;
import com.wf.wflib.ui.api.input.Interactive;
import com.wf.wflib.ui.api.input.TextBox;
import com.wf.wflib.ui.api.input.UiInput;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import org.jetbrains.annotations.Nullable;

import java.text.Collator;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

import static com.wf.wflib.ui.api.Ui.*;

/** Picture and size for the held flag item; the own faction's flag comes first. */
public final class FlagScreen extends OreScreen {
    private static final float CARD = 900;
    private static final float HEIGHT = 700;
    private static final float LIST = 540;
    private static final float PAD = 16;

    private static FlagScreen current;
    private static final Subject<FlagScreen> SCREEN = Subject.register("ca_flag", FlagScreen.class, () -> current);
    private static final TextBox SEARCH = TextBox.text(48);
    private static UiLayout layout;

    static {
        Signals.bool(SCREEN, "none", s -> s.visible.isEmpty());
        SEARCH.onChange(text -> {
            if (current != null) {
                current.filter(text);
            }
        });
    }

    private final InteractionHand hand;
    private final List<Entry> all = new ArrayList<>();
    private final List<Entry> visible = new ArrayList<>();
    private Entry selected;
    private FlagSize size;

    FlagScreen(InteractionHand hand, @Nullable ServerFlagPicker.Own own, @Nullable FlagChoice held) {
        super(build(), Component.translatable("screen.flag.title"));
        this.hand = hand;
        size = held == null ? FlagSize.MEDIUM : held.size();
        if (own != null) {
            String key = own.flag().isEmpty() ? "screen.flag.no_flag" : "screen.flag.faction";
            all.add(new Entry(new FlagImage.Faction(own.id()), own.flag(), Component.translatable(key, own.name()).getString(), ""));
        }
        FlagImages.all().keySet().stream()
                .map(id -> new Entry(new FlagImage.Resource(id), "", FlagItem.name(new FlagImage.Resource(id)).getString(),
                        id + " " + id.getPath().replace('_', ' ')))
                .sorted(Comparator.comparing((Entry e) -> e.search.contains("/")).thenComparing(e -> e.name, Collator.getInstance()))
                .forEach(all::add);
        FlagImage fallback = own != null && !own.flag().isEmpty() ? new FlagImage.Faction(own.id()) : new FlagImage.Resource(FlagItem.WHITE);
        selected = all.stream().filter(e -> held != null && e.image.equals(held.image())).findFirst()
                .or(() -> all.stream().filter(e -> e.image.equals(fallback)).findFirst())
                .orElse(null);
        current = this;
        SEARCH.set("");
        filter("");
    }

    @Override
    protected void init() {
        current = this;
        super.init();
    }

    @Override
    public void removed() {
        super.removed();
        if (current == this) {
            current = null;
        }
    }

    private void filter(String text) {
        String query = text.strip().toLowerCase(Locale.ROOT);
        visible.clear();
        for (Entry entry : all) {
            if (entry.search.contains(query)) {
                visible.add(entry);
            }
        }
    }

    private void confirm() {
        FlagChoice choice = new FlagChoice(selected.image, size);
        onClose();
        FlagHand.confirm(hand, choice);
    }

    private static UiLayout build() {
        Ore.sync();
        if (layout != null) {
            return layout;
        }
        String x = "((" + Ore.W + " - " + CARD + ") / 2)";
        String y = "((" + Ore.H + " - " + HEIGHT + ") / 2)";
        String listW = Panel.bodyW(Float.toString(LIST), PAD);
        String sideW = Float.toString(CARD - LIST - 7);
        String side = Panel.bodyW(sideW, PAD);
        String bodyH = Panel.bodyH(Float.toString(HEIGHT), PAD);
        String button = "((" + side + " - 12) / 3)";
        layout = Ore.layout("flag", stack(
                new Navbar(Ore.tr("screen.flag.title"), 22, i -> current.onClose()),
                at(x, y, new Panel(Float.toString(LIST), Float.toString(HEIGHT), Ore.Tone.GREEN.base,
                        Ore.tr("screen.flag.pictures"), null, PAD, stack(
                        new Field(SEARCH, Component.translatable("screen.flag.search").getString(), listW, 42, 12, Ore.WHITE),
                        at("0", "48", new Grid(listW, bodyH + " - 48")),
                        when("ca_flag.none", at("0", "48", Ore.note("screen.flag.none", listW)))))),
                at("(" + x + " + " + (LIST + 7) + ")", y, new Panel(sideW, Float.toString(HEIGHT), Ore.Tone.PURPLE.base,
                        Ore.tr("screen.flag.preview"), null, PAD, stack(
                        new Preview(side, "240"),
                        at("0", "254", Label.display(i -> current.selected == null ? "" : current.selected.name, Ore.WHITE, 18)
                                .clipped(side)),
                        at("0", "300", size(FlagSize.SMALL, button)),
                        at("(" + button + " + 6)", "300", size(FlagSize.MEDIUM, button)),
                        at("(" + button + " * 2 + 12)", "300", size(FlagSize.LARGE, button)),
                        at("0", "(" + bodyH + " - 56)", new OreButton(i -> current.confirm(), i -> current.selected != null,
                                Ore.Tone.GREEN, Ore.tr("screen.flag.use"), side, 56, 18)))))));
        return layout;
    }

    private static WidgetDef size(FlagSize size, String w) {
        return new Pick(i -> current.size = size, i -> current.size == size, w, "44", Pick.Look.entry(), 12, 13,
                Label.plain(Ore.tr("flag_size.combinedassault." + size.getSerializedName()), Ore.WHITE, 15));
    }

    /** Whole picture, centred. */
    private static void picture(Canvas c, Entry entry, float x, float y, float w, float h) {
        float aspect = FlagImages.aspect(entry.image, entry.factionFlag);
        float width = Math.min(w, h * aspect);
        float height = width / aspect;
        float left = x + (w - width) / 2;
        float top = y + (h - height) / 2;
        c.sprite(FlagImages.texture(entry.image, entry.factionFlag), left, top, left + width, top + height, 0xFFFFFFFF);
    }

    private record Preview(String w, String h) implements WidgetDef {
        @Override
        public Widget create(Binder binder) {
            NumProp pw = binder.num(w);
            NumProp ph = binder.num(h);
            return new Widget() {
                @Override
                public void measure(UiEval ev) {
                    width = pw.getFloat(ev);
                    height = ph.getFloat(ev);
                }

                @Override
                public void draw(UiEval ev, float x, float y, float bw, float bh) {
                    ev.canvas.fill(x, y, x + width, y + height, Ore.BACKDROP);
                    ev.canvas.frame(x, y, x + width, y + height, 2, Ore.EDGE);
                    if (current.selected != null) {
                        picture(ev.canvas, current.selected, x + 14, y + 14, width - 28, height - 28);
                    }
                }
            };
        }
    }

    /** 4 columns of 3:2 tiles, wheel-scrolled. */
    private record Grid(String w, String h) implements WidgetDef {
        private static final int COLUMNS = 4;
        private static final float GAP = 6;

        @Override
        public Widget create(Binder binder) {
            return new Node(binder.num(w), binder.num(h));
        }

        private static final class Node extends Widget implements Interactive {
            private final NumProp pw;
            private final NumProp ph;
            private float scroll;
            private float content;

            Node(NumProp pw, NumProp ph) {
                this.pw = pw;
                this.ph = ph;
            }

            @Override
            public void measure(UiEval ev) {
                width = Math.max(0, pw.getFloat(ev));
                height = Math.max(0, ph.getFloat(ev));
            }

            @Override
            public void draw(UiEval ev, float x, float y, float bw, float bh) {
                Canvas c = ev.canvas;
                List<Entry> list = current.visible;
                float tileW = (width - 22 - GAP * (COLUMNS - 1)) / COLUMNS;
                float tileH = tileW * 2 / 3;
                int rows = (list.size() + COLUMNS - 1) / COLUMNS;
                content = rows * (tileH + GAP) - GAP + 12;
                scroll = Math.max(0, Math.min(scroll, content - height));
                c.fill(x, y, x + width, y + height, Ore.BACKDROP);
                c.frame(x, y, x + width, y + height, 2, Ore.EDGE);
                UiInput input = ev.input;
                if (input != null) {
                    input.hit(x, y, x + width, y + height, this, null);
                    input.pushClip(x + 2, y + 2, x + width - 2, y + height - 2);
                }
                c.pushClip(x + 2, y + 2, x + width - 2, y + height - 2);
                Pick.Look look = Pick.Look.tile();
                for (int i = 0; i < list.size(); i++) {
                    float tx = x + 8 + (i % COLUMNS) * (tileW + GAP);
                    float ty = y + 6 + (i / COLUMNS) * (tileH + GAP) - scroll;
                    if (ty + tileH < y || ty > y + height) {
                        continue;
                    }
                    Entry entry = list.get(i);
                    boolean hover = false;
                    if (input != null) {
                        input.hit(tx, ty, tx + tileW, ty + tileH, entry, entry);
                        hover = input.hovered(entry, entry);
                    }
                    boolean on = entry == current.selected;
                    c.fill(tx, ty, tx + tileW, ty + tileH, on ? look.on() : hover ? look.hover() : look.back());
                    picture(c, entry, tx + 7, ty + 7, tileW - 14, tileH - 14);
                    c.frame(tx, ty, tx + tileW, ty + tileH, on ? 3 : 2,
                            on ? look.edgeOn() : hover ? look.edgeHover() : look.edgeBack());
                }
                if (content > height) {
                    float thumb = Math.max(24, height * height / content);
                    float at = y + (height - thumb) * scroll / (content - height);
                    c.fill(x + width - 6, at, x + width - 2, at + thumb, Ore.SCROLL_THUMB);
                }
                c.popClip();
                if (input != null) {
                    input.popClip();
                }
            }

            @Override
            public boolean feedback() {
                return false;
            }

            @Override
            public boolean wheel(Object item, float amount) {
                float before = scroll;
                scroll = Math.max(0, Math.min(scroll - amount * 40, content - height));
                return scroll != before;
            }
        }
    }

    /** Hit owner per tile. */
    private static final class Entry implements Interactive {
        final FlagImage image;
        final String factionFlag;
        final String name;
        final String search;

        Entry(FlagImage image, String factionFlag, String name, String id) {
            this.image = image;
            this.factionFlag = factionFlag;
            this.name = name;
            this.search = (name + " " + id).toLowerCase(Locale.ROOT);
        }

        @Override
        public void release(Object item, float x, float y, boolean inside) {
            if (inside && current != null) {
                current.selected = this;
                click();
            }
        }
    }
}

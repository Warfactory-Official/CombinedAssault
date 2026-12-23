package com.wf.combinedassault.rail.client;

import com.wf.combinedassault.rail.BuildMessage;
import com.wf.combinedassault.rail.TrackBuilder;
import com.wf.combinedassault.screen.Label;
import com.wf.combinedassault.screen.Navbar;
import com.wf.combinedassault.screen.Ore;
import com.wf.combinedassault.screen.OreButton;
import com.wf.combinedassault.screen.OreScreen;
import com.wf.combinedassault.screen.Panel;
import com.wf.wflib.ui.api.Signals;
import com.wf.wflib.ui.api.Subject;
import com.wf.wflib.ui.api.UiLayout;
import com.wf.wflib.ui.api.WidgetDef;
import com.wf.wflib.ui.api.widget.ListView;
import com.wf.wflib.ui.api.widget.Rect;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

import static com.wf.wflib.ui.api.Ui.at;
import static com.wf.wflib.ui.api.Ui.stack;
import static com.wf.wflib.ui.api.Ui.when;

/** The routes the player may build, for one drill. */
public class BuildScreen extends OreScreen {

    private static BuildScreen current;
    private static final Subject<BuildScreen> SCREEN = Subject.register("ca_track_build", BuildScreen.class, () -> current);
    private static final Subject<BuildMessage.Entry> ROUTE = Subject.register("ca_track_build_route", BuildMessage.Entry.class);
    private static UiLayout layout;

    static {
        Signals.items(SCREEN, "routes", s -> s.message.routes(), ROUTE);
        Signals.bool(SCREEN, "none", s -> s.message.routes().isEmpty());
    }

    private final BuildMessage message;
    private final String state;

    private BuildScreen(BuildMessage message) {
        super(build(), Component.translatable("screen.track_build.title"));
        this.message = message;
        state = Component.translatable("screen.track_build.state." + (message.state() < 0 ? "none"
                : TrackBuilder.State.values()[message.state()].name().toLowerCase(Locale.ROOT))).getString();
        current = this;
    }

    public static void open(BuildMessage message) {
        Minecraft.getInstance().setScreen(new BuildScreen(message));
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

    private void set(UUID route) {
        PacketDistributor.sendToServer(new BuildMessage.Set(message.car(), Optional.ofNullable(route)));
        onClose();
    }

    private boolean building(Object route) {
        return message.building().filter(((BuildMessage.Entry) route).id()::equals).isPresent();
    }

    private static UiLayout build() {
        Ore.sync();
        if (layout != null) {
            return layout;
        }
        String w = "(" + Ore.W + " - 14)";
        String h = "1005";
        float pad = 16;
        String listW = Panel.bodyW(w, pad);
        String rowW = listW + " - 6";
        String bodyH = Panel.bodyH(h, pad);
        WidgetDef row = stack(
                new Rect(rowW, "56", "#CC3B3C3E", 0, 0),
                at("14", "19", Label.plain(i -> ((BuildMessage.Entry) i).name(), Ore.WHITE, 18).clipped(rowW + " - 420")),
                at(rowW + " - 380", "19", Label.plain(i -> ((BuildMessage.Entry) i).length() + " m", Ore.INK_MUTED, 18)),
                at(rowW + " - 220", "9", new OreButton(i -> current.set(((BuildMessage.Entry) i).id()), i -> !current.building(i), Ore.Tone.GREEN,
                        Ore.tr("screen.track_build.build"), "210", 38, 13)));
        layout = Ore.layout("track_build", stack(
                new Navbar(Ore.tr("screen.track_build.title"), 22, i -> current.onClose()),
                at("7", "68", new Panel(w, h, Ore.GOLD, Ore.tr("screen.track_build.routes"), null, pad, stack(
                        Label.plain(i -> current.state, Ore.WHITE, 17),
                        at("0", "30", new ListView("ca_track_build.routes", 60, 0, rowW, bodyH + " - 84", "#FF8A8C90", row)),
                        when("ca_track_build.none", at("0", "30", Ore.note("screen.track_build.none", listW))),
                        at("0", bodyH + " - 42", new OreButton(i -> current.set(null), i -> current.message.building().isPresent(), Ore.Tone.RED,
                                Ore.tr("screen.track_build.stop"), "260", 42, 15)))))));
        return layout;
    }
}

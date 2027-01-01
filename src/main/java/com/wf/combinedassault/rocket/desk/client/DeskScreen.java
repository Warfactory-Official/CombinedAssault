package com.wf.combinedassault.rocket.desk.client;

import com.wf.combinedassault.rocket.desk.DeskMessage;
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

import java.util.List;

import static com.wf.wflib.ui.api.Ui.at;
import static com.wf.wflib.ui.api.Ui.stack;
import static com.wf.wflib.ui.api.Ui.when;

/** A desk's rockets. */
public class DeskScreen extends OreScreen {

    private record Row(int entity, String text, boolean taken) {
    }

    private static DeskScreen current;
    private static final Subject<DeskScreen> SCREEN = Subject.register("ca_rocket_desk", DeskScreen.class, () -> current);
    private static final Subject<Row> ROW = Subject.register("ca_rocket_desk_row", Row.class);
    private static UiLayout layout;

    static {
        Signals.items(SCREEN, "rockets", s -> s.rows, ROW);
        Signals.bool(SCREEN, "none", s -> s.rows.isEmpty());
    }

    private final DeskMessage message;
    private final List<Row> rows;
    private final String report;

    private DeskScreen(DeskMessage message) {
        super(build(), Component.translatable("screen.rocket_desk.title"));
        this.message = message;
        rows = message.rockets().stream().map(entry -> new Row(entry.entity(), Component.translatable(
                "screen.rocket_desk.row", entry.name(), entry.distance(), Component.translatable(
                        entry.taken() ? "screen.rocket_desk.taken"
                                : entry.presses() == 0 ? "screen.rocket_desk.pad" : "screen.rocket_desk.flying")).getString(),
                entry.taken())).toList();
        report = message.report().getString();
        current = this;
    }

    public static void open(DeskMessage message) {
        Minecraft.getInstance().setScreen(new DeskScreen(message));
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

    private void take(int entity) {
        PacketDistributor.sendToServer(new DeskMessage.Connect(message.desk(), entity));
        onClose();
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
                at("14", "19", Label.plain(i -> ((Row) i).text(), Ore.WHITE, 18).clipped(rowW + " - 260")),
                at(rowW + " - 220", "9", new OreButton(i -> current.take(((Row) i).entity()), i -> !((Row) i).taken(),
                        Ore.Tone.GREEN, Ore.tr("screen.rocket_desk.take"), "210", 38, 13)));
        layout = Ore.layout("rocket_desk", stack(
                new Navbar(Ore.tr("screen.rocket_desk.title"), 22, i -> current.onClose()),
                at("7", "68", new Panel(w, h, Ore.GOLD, Ore.tr("screen.rocket_desk.rockets"), null, pad, stack(
                        Label.plain(i -> current.report, Ore.WHITE, 17),
                        at("0", "30", new ListView("ca_rocket_desk.rockets", 60, 0, rowW, bodyH + " - 36", "#FF8A8C90", row)),
                        when("ca_rocket_desk.none", at("0", "30", Ore.note("screen.rocket_desk.none", listW))))))));
        return layout;
    }
}

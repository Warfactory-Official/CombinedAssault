package com.wf.combinedassault.rail.client;

import com.wf.combinedassault.rail.ScheduleMessage;
import com.wf.combinedassault.rail.map.Mark;
import com.wf.combinedassault.rail.map.RailMap;
import com.wf.combinedassault.rail.train.Dispatcher;
import com.wf.combinedassault.rail.train.Schedule;
import com.wf.combinedassault.rail.train.Schedule.Stop;
import com.wf.combinedassault.rail.train.Schedule.Until;
import com.wf.combinedassault.screen.Label;
import com.wf.combinedassault.screen.Navbar;
import com.wf.combinedassault.screen.Ore;
import com.wf.combinedassault.screen.OreButton;
import com.wf.combinedassault.screen.OreScreen;
import com.wf.combinedassault.screen.Panel;
import com.wf.combinedassault.screen.Pick;
import com.wf.wflib.ui.api.Signals;
import com.wf.wflib.ui.api.Subject;
import com.wf.wflib.ui.api.UiLayout;
import com.wf.wflib.ui.api.WidgetDef;
import com.wf.wflib.ui.api.widget.ListView;
import com.wf.wflib.ui.api.widget.Rect;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import static com.wf.combinedassault.screen.Ore.pct;
import static com.wf.wflib.ui.api.Ui.at;
import static com.wf.wflib.ui.api.Ui.stack;
import static com.wf.wflib.ui.api.Ui.when;

/** Left: every stop of the railway, click to add. Right: the schedule. */
public class ScheduleScreen extends OreScreen {

    private static ScheduleScreen current;
    private static final Subject<ScheduleScreen> SCREEN = Subject.register("ca_schedule", ScheduleScreen.class, () -> current);
    private static final Subject<Known> KNOWN = Subject.register("ca_schedule_known", Known.class);
    private static final Subject<Row> ROW = Subject.register("ca_schedule_row", Row.class);
    private static final int STEP = 5;
    private static UiLayout layout;

    static {
        Signals.items(SCREEN, "known", s -> s.known, KNOWN);
        Signals.items(SCREEN, "rows", s -> s.rows, ROW);
        Signals.bool(SCREEN, "nowhere", s -> s.known.isEmpty());
        Signals.bool(SCREEN, "unset", s -> s.rows.isEmpty());
    }

    private record Known(String name) {
    }

    private static final class Row {
        final String name;
        Until until = Until.TIME;
        int seconds = 10;
        String condition;
        String time;

        Row(String name) {
            this.name = name;
            label();
        }

        Row(Stop stop) {
            this(stop.name());
            until = stop.until();
            seconds = stop.ticks() / 20;
            label();
        }

        boolean timed() {
            return until == Until.TIME || until == Until.IDLE;
        }

        void next() {
            until = Until.values()[(until.ordinal() + 1) % Until.values().length];
            label();
        }

        void more(int seconds) {
            this.seconds = Mth.clamp(this.seconds + seconds * (Screen.hasShiftDown() ? 12 : 1), 0, Schedule.LONGEST_WAIT / 20);
            label();
        }

        void label() {
            condition = Component.translatable("screen.train_schedule.until." + until.name().toLowerCase(Locale.ROOT)).getString();
            time = timed() ? seconds < 60 ? seconds + " s" : seconds / 60 + ":" + String.format(Locale.ROOT, "%02d", seconds % 60) : "";
        }
    }

    private final int car;
    private final String state;
    private final List<Known> known;
    private final List<Row> rows = new ArrayList<>();

    private ScheduleScreen(ScheduleMessage message) {
        super(build(), Component.translatable("screen.train_schedule.title"));
        car = message.car();
        state = Component.translatable("screen.train_schedule.state." + (message.state() < 0 ? "none"
                : Dispatcher.State.values()[message.state()].name().toLowerCase(Locale.ROOT))).getString();
        message.schedule().stops().forEach(stop -> rows.add(new Row(stop)));
        RailMap map = ClientRails.map();
        known = map == null ? List.of() : map.marks().stream().filter(m -> m.kind() == Mark.Kind.STOP).map(Mark::name)
                .distinct().sorted(String.CASE_INSENSITIVE_ORDER).map(Known::new).toList();
        current = this;
    }

    public static void open(ScheduleMessage message) {
        Minecraft.getInstance().setScreen(new ScheduleScreen(message));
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

    private void add(Known stop) {
        if (rows.size() < Schedule.MOST_STOPS) {
            click();
            rows.add(new Row(stop.name));
        }
    }

    private void up(Row row) {
        int i = rows.indexOf(row);
        rows.remove(i);
        rows.add(i - 1, row);
    }

    private void save() {
        PacketDistributor.sendToServer(new ScheduleMessage(car,
                new Schedule(rows.stream().map(r -> new Stop(r.name, r.until, r.seconds * 20)).toList()), 0, 0));
        onClose();
    }

    private static UiLayout build() {
        Ore.sync();
        if (layout != null) {
            return layout;
        }
        String ws = "(" + Ore.W + " - 14)";
        String h = "1005";
        float pad = 16;
        String leftW = pct(ws, 0.3f);
        String rightW = "(" + ws + " - " + leftW + " - 7)";
        String knownW = Panel.bodyW(leftW, pad);
        String rowsW = Panel.bodyW(rightW, pad);
        String rowW = rowsW + " - 6";
        String bodyH = Panel.bodyH(h, pad);
        String listH = bodyH + " - 84";

        WidgetDef stop = new Pick(i -> current.add((Known) i), i -> false, knownW + " - 6", "44", Pick.Look.item(), 12, 13,
                Label.plain(i -> ((Known) i).name, Ore.WHITE, 18).clipped(knownW + " - 30"));
        WidgetDef row = stack(
                new Rect(rowW, "56", "#CC3B3C3E", 0, 0),
                at("14", "19", Label.plain(i -> current.rows.indexOf(i) + 1 + ".", Ore.INK_MUTED, 18)),
                at("52", "19", Label.plain(i -> ((Row) i).name, Ore.WHITE, 18).clipped(rowW + " - 620")),
                at(rowW + " - 550", "9", new OreButton(i -> ((Row) i).next(), i -> true, Ore.Tone.PURPLE, i -> ((Row) i).condition, "210", 38, 13)),
                at(rowW + " - 330", "9", new OreButton(i -> ((Row) i).more(-STEP), i -> ((Row) i).timed(), Ore.Tone.GREEN, Label.of("-"), "38", 38, 14)),
                at(rowW + " - 282", "19", Label.plain(i -> ((Row) i).time, Ore.WHITE, 18)),
                at(rowW + " - 210", "9", new OreButton(i -> ((Row) i).more(STEP), i -> ((Row) i).timed(), Ore.Tone.GREEN, Label.of("+"), "38", 38, 14)),
                at(rowW + " - 156", "9", new OreButton(i -> current.up((Row) i), i -> current.rows.indexOf(i) > 0, Ore.Tone.GREEN,
                        Ore.tr("screen.train_schedule.up"), "90", 38, 13)),
                at(rowW + " - 54", "9", new OreButton(i -> current.rows.remove(i), i -> true, Ore.Tone.RED, Label.of("X"), "44", 38, 13)));

        layout = Ore.layout("train_schedule", stack(
                new Navbar(Ore.tr("screen.train_schedule.title"), 22, i -> current.onClose()),
                at("7", "68", new Panel(leftW, h, Ore.GOLD, Ore.tr("screen.train_schedule.known"), null, pad, stack(
                        new ListView("ca_schedule.known", 46, 0, knownW + " - 6", bodyH, "#FF8A8C90", stop),
                        when("ca_schedule.nowhere", Ore.note("screen.train_schedule.nowhere", knownW))))),
                at("(14 + " + leftW + ")", "68", new Panel(rightW, h, Ore.Tone.GREEN.base, Ore.tr("screen.train_schedule.stops"), null, pad, stack(
                        Label.plain(i -> current.state, Ore.GOLD, 17),
                        at("0", "30", new ListView("ca_schedule.rows", 60, 0, rowW, listH, "#FF8A8C90", row)),
                        when("ca_schedule.unset", at("0", "30", Ore.note("screen.train_schedule.unset", rowsW))),
                        at("0", bodyH + " - 42", new OreButton(i -> current.save(), i -> true, Ore.Tone.GREEN, Ore.tr("button.done"), "260", 42, 15)))))));
        return layout;
    }
}

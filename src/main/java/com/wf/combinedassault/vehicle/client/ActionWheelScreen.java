package com.wf.combinedassault.vehicle.client;

import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.vehicle.wheel.ActionWheel;
import com.wf.wflib.probe.api.ProbeActions;
import com.wf.wflib.ui.api.RadialScreen;
import com.wf.wflib.ui.api.Signals;
import com.wf.wflib.ui.api.Subject;
import com.wf.wflib.ui.api.UiContext;
import com.wf.wflib.ui.api.UiLayouts;
import com.wf.wflib.ui.api.WidgetDef;
import com.wf.wflib.ui.api.input.RadialPick;
import com.wf.wflib.ui.api.widget.Align;
import com.wf.wflib.ui.api.widget.Item;
import com.wf.wflib.ui.api.widget.Point;
import com.wf.wflib.ui.api.widget.Radial;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

import java.util.List;

import static com.wf.wflib.ui.api.Ui.*;

/** Click picks, Esc / centre click cancels; the pick is requested as the probe row would, server validates. */
public final class ActionWheelScreen {

    private static final ResourceLocation LAYOUT = CombinedAssault.modLocation("action_wheel");
    private static final String INK = "#FFF2F2EA";
    private static final String DIM = "#FFC8C8C0";
    private static final String ALERT = "#FFE06050";
    private static final RadialPick PICK = new RadialPick();

    private record Menu(List<ActionWheel.Slot> entries) {

        /** Slot under the pointer, written by the Radial's last draw; null = none. */
        ActionWheel.Slot hovered() {
            int i = PICK.hovered;
            return i < 0 || i >= entries.size() ? null : entries.get(i);
        }
    }

    private static final Subject<ActionWheel.Slot> ENTRY = Subject.register("action_entry", ActionWheel.Slot.class);
    private static final Subject<Menu> MENU = Subject.register("action_menu", Menu.class);

    private ActionWheelScreen() {
    }

    /** Client setup: layout registry freezes afterwards. */
    public static void register() {
        Signals.items(MENU, "entries", Menu::entries, ENTRY);
        Signals.text(MENU, "cap_name", 64, m -> m.hovered() == null ? "" : m.hovered().label().getString());
        Signals.text(MENU, "cap_detail", 64, m -> m.hovered() == null ? "" : m.hovered().detail().getString());
        Signals.text(MENU, "cap_reason", 64, m -> m.hovered() == null || m.hovered().refusal() == null ? ""
                : m.hovered().refusal().getString());
        Signals.bool(MENU, "hovering", m -> m.hovered() != null);
        WidgetDef cell = new Item(e -> ((ActionWheel.Slot) e).icon(), 30, false);
        WidgetDef idle = text("{tr:gui.combinedassault.wheel.idle}", DIM, true, "1");
        WidgetDef ring = new Radial("action_menu.entries", 42, 95, 2F, 5.5F, "#98101410", "#E04A5448", PICK, cell, null, idle);
        WidgetDef caption = column(2, Align.CENTER,
                text("{action_menu.cap_name}", INK, true, "1.1"),
                text("{action_menu.cap_detail}", DIM, true, "0.9"),
                text("{action_menu.cap_reason}", ALERT, true, "0.9"));
        UiLayouts.register(layout(LAYOUT, stack(
                place("ui.width / 2", "ui.height / 2", Point.CENTER, ring),
                place("ui.width / 2", "ui.height / 2 + 110", Point.TOP, caption))));
    }

    public static void open(int targetId, Component title, List<ActionWheel.Slot> slots) {
        Menu menu = new Menu(slots);
        UiContext ctx = s -> s == MENU ? menu : null;
        RadialScreen.open(UiLayouts.get(LAYOUT), ctx, title, PICK, null, i -> {
            ActionWheel.Slot slot = slots.get(i);
            if (slot.refusal() == null) {
                ProbeActions.request(targetId, slot.action(), slot.arg());
            }
        });
    }
}

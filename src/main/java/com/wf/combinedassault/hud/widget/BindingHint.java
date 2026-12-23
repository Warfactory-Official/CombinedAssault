package com.wf.combinedassault.hud.widget;

import com.wf.wflib.ui.api.*;
import com.wf.wflib.ui.api.widget.Align;
import com.wf.wflib.ui.api.widget.HudText;
import com.wf.wflib.ui.api.widget.Icon;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Key hint for an action with a wheel gesture ({@code modifier} + wheel) and direct keys. Every cap reads its
 * live mapping; an unbound mapping draws nothing.
 */
public record BindingHint(String condition, @Nullable ResourceLocation icon, String label, String modifier, List<String> keys) implements WidgetDef {

    @Override
    public Widget create(Binder binder) {
        List<WidgetDef> caps = new ArrayList<>();
        caps.add(new Bound(modifier, Ui.row(1.5F, Align.CENTER, Ui.keyCap("{key:" + modifier + "}"), plus(),
                Ui.keyCap("{tr:hud.combinedassault.hint.wheel}"))));
        for (String key : keys) {
            caps.add(new Bound(key, Ui.keyCap("{key:" + key + "}")));
        }
        WidgetDef name = new HudText(label, "#FFD8D8D4", true, "0.85");
        List<WidgetDef> parts = new ArrayList<>(List.of(Ui.row(3, Align.CENTER, caps.toArray(WidgetDef[]::new))));
        if (icon != null) {
            parts.add(new Icon(icon, 10, 10, "#FFF4F4F2", true));
        }
        parts.add(name);
        return binder.child(Ui.when("ui.key_hints && (" + condition + ")",
                Ui.row(3, Align.CENTER, parts.toArray(WidgetDef[]::new))));
    }

    private static WidgetDef plus() {
        return new HudText("+", "#FFD8D8D4", true, "0.85");
    }

    /** Zero size while the named key mapping is unbound. */
    private record Bound(String mapping, WidgetDef child) implements WidgetDef {
        @Override
        public Widget create(Binder binder) {
            KeyMapping key = find(mapping);
            Widget inner = binder.child(child);
            return new Widget() {
                private boolean shown;

                @Override
                public void measure(UiEval ev) {
                    shown = !key.isUnbound();
                    if (shown) {
                        inner.measure(ev);
                    }
                    width = shown ? inner.width() : 0;
                    height = shown ? inner.height() : 0;
                }

                @Override
                public void draw(UiEval ev, float x, float y, float w, float h) {
                    if (shown) {
                        inner.draw(ev, x, y, w, h);
                    }
                }
            };
        }

        private static KeyMapping find(String name) {
            for (KeyMapping key : Minecraft.getInstance().options.keyMappings) {
                if (key.getName().equals(name)) {
                    return key;
                }
            }
            throw new IllegalArgumentException("unknown key mapping `" + name + "`");
        }
    }
}

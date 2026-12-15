package com.wf.combinedassault.cargo.client;

import com.wf.combinedassault.cargo.VehicleTransferMenu;
import com.wf.gemrender.ui.SharpTextScreen;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Inventory;
import org.jetbrains.annotations.NotNull;

import static com.wf.combinedassault.cargo.VehicleTransferMenu.BAR;
import static com.wf.combinedassault.cargo.VehicleTransferMenu.BAR_GAP;
import static com.wf.combinedassault.cargo.VehicleTransferMenu.COLUMNS;
import static com.wf.combinedassault.cargo.VehicleTransferMenu.LABEL;
import static com.wf.combinedassault.cargo.VehicleTransferMenu.PAD;
import static com.wf.combinedassault.cargo.VehicleTransferMenu.SLOT;
import static com.wf.combinedassault.cargo.VehicleTransferMenu.TITLE;

/** Two flat hold panels, each scrolling alone; style as {@link VehicleStorageScreen}. */
public class VehicleTransferScreen extends AbstractContainerScreen<VehicleTransferMenu> implements SharpTextScreen {

    private int draggingBar = -1;

    public VehicleTransferScreen(VehicleTransferMenu menu, Inventory playerInventory, Component title) {
        super(menu, playerInventory, title);
    }

    @Override
    protected void init() {
        this.imageWidth = menu.width();
        this.imageHeight = menu.height();
        this.titleLabelX = PAD;
        this.titleLabelY = (TITLE - font.lineHeight) / 2 + 1;
        super.init();
    }

    @Override
    protected void renderBg(@NotNull GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
        int left = leftPos;
        int top = topPos;
        graphics.fill(left, top, left + imageWidth, top + imageHeight, VehicleStorageScreen.SURFACE);
        graphics.fill(left, top, left + imageWidth, top + TITLE, VehicleStorageScreen.HEADER);
        outline(graphics, left, top, imageWidth, imageHeight);
        for (int side = 0; side < 2; side++) {
            graphics.fill(left, top + menu.top(side) - LABEL, left + imageWidth, top + menu.top(side),
                    VehicleStorageScreen.FOOTER);
            int first = menu.scrollRow(side) * COLUMNS;
            for (int row = 0; row < menu.windowRows(side); row++) {
                for (int column = 0; column < COLUMNS; column++) {
                    well(graphics, left + PAD + column * SLOT, top + menu.top(side) + row * SLOT,
                            first + row * COLUMNS + column < menu.size(side));
                }
            }
            scrollbar(graphics, side, mouseX, mouseY);
        }
    }

    private void well(GuiGraphics graphics, int x, int y, boolean real) {
        if (!real) {
            graphics.fill(x + 1, y + 1, x + SLOT - 1, y + SLOT - 1, VehicleStorageScreen.BLANK);
            return;
        }
        graphics.fill(x, y, x + SLOT, y + SLOT, VehicleStorageScreen.WELL_EDGE);
        graphics.fill(x + 1, y + 1, x + SLOT - 1, y + SLOT - 1, VehicleStorageScreen.WELL);
    }

    private void outline(GuiGraphics graphics, int x, int y, int width, int height) {
        graphics.fill(x, y, x + width, y + 1, VehicleStorageScreen.OUTLINE);
        graphics.fill(x, y + height - 1, x + width, y + height, VehicleStorageScreen.OUTLINE);
        graphics.fill(x, y, x + 1, y + height, VehicleStorageScreen.OUTLINE);
        graphics.fill(x + width - 1, y, x + width, y + height, VehicleStorageScreen.OUTLINE);
    }

    private int barLeft() {
        return PAD + COLUMNS * SLOT + BAR_GAP;
    }

    private int track(int side) {
        return menu.windowRows(side) * SLOT;
    }

    private int knob(int side) {
        int track = track(side);
        return Mth.clamp(track * menu.windowRows(side) / Math.max(1, menu.rows(side)), VehicleStorageScreen.MIN_KNOB, track);
    }

    private void scrollbar(GuiGraphics graphics, int side, int mouseX, int mouseY) {
        if (menu.maxScroll(side) == 0) {
            return;
        }
        int x = leftPos + barLeft();
        int y = topPos + menu.top(side);
        graphics.fill(x, y, x + BAR, y + track(side), VehicleStorageScreen.WELL);
        int knob = knob(side);
        int offset = Math.round((float) (track(side) - knob) * menu.scrollRow(side) / menu.maxScroll(side));
        boolean lit = draggingBar == side || onBar(side, mouseX, mouseY);
        graphics.fill(x, y + offset, x + BAR, y + offset + knob,
                lit ? VehicleStorageScreen.TEXT : VehicleStorageScreen.LIGHT);
    }

    @Override
    protected void renderLabels(@NotNull GuiGraphics graphics, int mouseX, int mouseY) {
        graphics.drawString(font, title, titleLabelX, titleLabelY, VehicleStorageScreen.TEXT, false);
        for (int side = 0; side < 2; side++) {
            graphics.drawString(font, clip(menu.name(side), imageWidth - 2 * PAD), PAD,
                    menu.top(side) - LABEL + (LABEL - font.lineHeight) / 2 + 1, VehicleStorageScreen.TEXT, false);
        }
    }

    private Component clip(Component text, int room) {
        if (font.width(text) <= room) {
            return text;
        }
        String tail = "...";
        return Component.literal(font.plainSubstrByWidth(text.getString(), Math.max(0, room - font.width(tail))) + tail);
    }

    /** Panel whose band (label + window) holds the point, else -1. */
    private int sideAt(double mouseX, double mouseY) {
        double x = mouseX - leftPos;
        double y = mouseY - topPos;
        for (int side = 0; side < 2; side++) {
            if (x >= 0 && x < imageWidth && y >= menu.top(side) - LABEL && y < menu.top(side) + track(side)) {
                return side;
            }
        }
        return -1;
    }

    private boolean onBar(int side, double mouseX, double mouseY) {
        double x = mouseX - leftPos;
        double y = mouseY - topPos;
        return menu.maxScroll(side) > 0 && x >= barLeft() && x < barLeft() + BAR
                && y >= menu.top(side) && y < menu.top(side) + track(side);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        int side = sideAt(mouseX, mouseY);
        if (side >= 0 && menu.maxScroll(side) > 0 && scrollY != 0) {
            int step = hasShiftDown() ? menu.windowRows(side) : 1;
            menu.scrollTo(side, menu.scrollRow(side) - (int) Math.signum(scrollY) * step);
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0) {
            for (int side = 0; side < 2; side++) {
                if (onBar(side, mouseX, mouseY)) {
                    draggingBar = side;
                    dragTo(side, mouseY);
                    return true;
                }
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (draggingBar >= 0) {
            dragTo(draggingBar, mouseY);
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (draggingBar >= 0) {
            draggingBar = -1;
            return true;
        }
        return super.mouseReleased(mouseX, mouseY, button);
    }

    private void dragTo(int side, double mouseY) {
        int knob = knob(side);
        int travel = track(side) - knob;
        double along = mouseY - topPos - menu.top(side) - knob / 2.0;
        menu.scrollTo(side, travel <= 0 ? 0 : Math.round((float) (along / travel * menu.maxScroll(side))));
    }
}

package org.crafterscr.craftersnpc.client.gui;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntConsumer;

/**
 * Base de las pantallas de configuración: panel centrado que se adapta a la
 * ventana, zonas con clic, pie con Guardar y Cancelar, y aviso de cambios.
 */
abstract class PanelScreen extends Screen {
    /** Zona donde se puede hacer clic sin ser un widget. */
    protected record Zone(int x, int y, int width, int height, Runnable onClick) {
        boolean contains(double mouseX, double mouseY) {
            return mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + height;
        }
    }

    protected final List<Zone> zones = new ArrayList<>();
    protected int left;
    protected int top;
    protected int panelWidth;
    protected int panelHeight;
    protected int contentX;
    protected int contentY;
    protected int contentWidth;
    protected int contentHeight;
    private boolean confirmDiscard;

    protected PanelScreen(Component title) {
        super(title);
    }

    protected abstract void build();

    protected abstract void renderContent(GuiGraphics graphics, int mouseX, int mouseY);

    protected abstract boolean hasChanges();

    protected abstract void save();

    /** Ayuda del pie cuando no hay nada que avisar. */
    protected String footerHint() {
        return "";
    }

    protected void buildFooter(int y) {
        addRenderableWidget(new FlatButton(left + panelWidth - 168, y, 78, 17, "Guardar", true, button -> save()));
        addRenderableWidget(new FlatButton(left + panelWidth - 86, y, 78, 17, "Cancelar", false, button -> onClose()));
    }

    @Override
    protected void init() {
        panelWidth = Math.min(430, width - 12);
        panelHeight = Math.min(250, height - 12);
        left = (width - panelWidth) / 2;
        top = (height - panelHeight) / 2;
        contentX = left + 8;
        contentY = top + 24;
        contentWidth = panelWidth - 16;
        contentHeight = panelHeight - 24 - 28;
        rebuild();
    }

    protected final void rebuild() {
        clearWidgets();
        setFocused(null);
        build();
        buildFooter(top + panelHeight - 23);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderBackground(graphics, mouseX, mouseY, partialTick);
        zones.clear();
        NpcUiTheme.panel(graphics, left, top, panelWidth, panelHeight);
        graphics.drawString(font, font.plainSubstrByWidth(title.getString(), panelWidth - 106), left + 8, top + 9, NpcUiTheme.TEXT, false);
        renderContent(graphics, mouseX, mouseY);
        renderFooterText(graphics);
        NpcUiTheme.widgets(graphics, renderables, mouseX, mouseY, partialTick);
        renderOverlay(graphics, mouseX, mouseY);
    }

    /** Lo que va por encima de todo, como la información de un ítem. */
    protected void renderOverlay(GuiGraphics graphics, int mouseX, int mouseY) {
    }

    private void renderFooterText(GuiGraphics graphics) {
        boolean warning = confirmDiscard || hasChanges();
        String text = confirmDiscard ? "Pulsa Cancelar otra vez para descartar." : warning ? "Cambios sin guardar" : footerHint();
        List<FormattedCharSequence> lines = font.split(Component.literal(text), panelWidth - 184);
        int y = top + panelHeight - (lines.size() > 1 ? 23 : 18);
        for (FormattedCharSequence line : lines.subList(0, Math.min(2, lines.size()))) {
            graphics.drawString(font, line, left + 8, y, warning ? NpcUiTheme.WARNING : NpcUiTheme.MUTED, false);
            y += 9;
        }
    }

    /** Casilla que solo acepta números. Vacía o en 0 conserva el último valor válido. */
    protected EditBox numberBox(int x, int y, int boxWidth, int value, int max, String name, IntConsumer onChange) {
        EditBox box = new EditBox(font, x, y, boxWidth, 16, Component.literal(name));
        box.setMaxLength(Integer.toString(max).length());
        box.setFilter(text -> text.chars().allMatch(letter -> letter >= '0' && letter <= '9'));
        box.setValue(Integer.toString(value));
        box.setResponder(text -> {
            if (!text.isEmpty()) {
                onChange.accept(Integer.parseInt(text));
            }
        });
        return addRenderableWidget(box);
    }

    protected String shorten(String text, int maxWidth) {
        return font.width(text) <= maxWidth ? text : font.plainSubstrByWidth(text, maxWidth - font.width("...")) + "...";
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        /* Cancelar necesita saber si ya se había avisado, así que se olvida después del clic y no antes. */
        boolean asked = confirmDiscard;
        for (Zone zone : List.copyOf(zones)) {
            if (zone.contains(mouseX, mouseY)) {
                confirmDiscard = false;
                NpcGiftEditorScreen.playClick();
                zone.onClick().run();
                return true;
            }
        }
        boolean handled = super.mouseClicked(mouseX, mouseY, button);
        if (asked) {
            confirmDiscard = false;
        }
        /* Al reconstruir durante un clic, el botón pulsado ya no existe y no debe quedar enfocado. */
        if (getFocused() != null && !children().contains(getFocused())) {
            setFocused(null);
        }
        return handled;
    }

    /** Con cambios pendientes pide confirmar, para no perderlos por pulsar Esc. */
    @Override
    public void onClose() {
        if (hasChanges() && !confirmDiscard) {
            confirmDiscard = true;
            return;
        }
        super.onClose();
    }

    /** Cierra sin preguntar, después de guardar. */
    protected final void closeNow() {
        super.onClose();
    }
}

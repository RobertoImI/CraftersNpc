package org.crafterscr.craftersnpc.client.gui;

import org.crafterscr.craftersnpc.client.MobPortraits;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/** Lista con icono y buscador para elegir una cosa: un NPC, un mob, un lugar... */
class SearchListScreen extends PanelScreen {
    private static final int ROW = 20;

    /**
     * @param detail texto pequeño de ayuda, o vacío
     * @param mob id del mob que se dibuja en lugar del icono, o vacío
     */
    record Entry(ItemStack icon, String label, String detail, boolean current, Runnable onPick, String mob) {
        Entry(ItemStack icon, String label, String detail, boolean current, Runnable onPick) {
            this(icon, label, detail, current, onPick, "");
        }

        /** Título que separa grupos; no se puede elegir. */
        static Entry heading(String label) {
            return new Entry(ItemStack.EMPTY, label, "", false, null);
        }

        private boolean matches(String needle) {
            return onPick == null ? needle.isEmpty() : ItemEntryView.normalize(label + " " + detail).contains(needle);
        }
    }

    private final Screen parent;
    private final List<Entry> entries;
    private final String emptyText;
    private final List<Entry> extras = new ArrayList<>();
    private String query = "";
    private int scroll;

    SearchListScreen(Screen parent, String title, String emptyText, List<Entry> entries) {
        super(Component.literal(title));
        this.parent = parent;
        this.emptyText = emptyText;
        this.entries = entries;
    }

    /** Botón del pie, por ejemplo para crear algo nuevo. Hace su propio cambio de pantalla. */
    SearchListScreen withButton(String label, Runnable onClick) {
        extras.add(new Entry(ItemStack.EMPTY, label, "", false, onClick));
        return this;
    }

    @Override
    protected void build() {
        EditBox search = new EditBox(font, contentX, contentY - 2, contentWidth, 16, Component.literal("Buscar"));
        search.setHint(Component.literal("Buscar..."));
        search.setValue(query);
        search.setResponder(value -> {
            query = value;
            scroll = 0;
        });
        addRenderableWidget(search);
        setInitialFocus(search);
    }

    @Override
    protected void buildFooter(int y) {
        addRenderableWidget(new FlatButton(left + panelWidth - 86, y, 78, 17, "Volver", false, button -> onClose()));
        int x = left + 8;
        for (Entry extra : extras) {
            int buttonWidth = font.width(extra.label()) + 12;
            addRenderableWidget(new FlatButton(x, y, buttonWidth, 17, extra.label(), true, button -> extra.onPick().run()));
            x += buttonWidth + 4;
        }
    }

    @Override
    protected void renderContent(GuiGraphics graphics, int mouseX, int mouseY) {
        String needle = ItemEntryView.normalize(query.strip());
        List<Entry> visible = entries.stream().filter(entry -> entry.matches(needle)).toList();
        int listY = contentY + 18;
        int rows = Math.max(1, (contentHeight - 18) / ROW);
        scroll = Math.max(0, Math.min(Math.max(0, visible.size() - rows), scroll));
        graphics.fill(contentX, listY, contentX + contentWidth, listY + rows * ROW, NpcUiTheme.PANEL_INNER);
        if (visible.isEmpty()) {
            NpcUiTheme.label(graphics, font, shorten(entries.isEmpty() ? emptyText : "No hay resultados.", contentWidth - 12), contentX + 6, listY + 6);
        }
        for (int index = scroll; index < Math.min(visible.size(), scroll + rows); index++) {
            renderEntry(graphics, visible.get(index), listY + (index - scroll) * ROW, mouseX, mouseY);
        }
        if (visible.size() > rows) {
            int trackHeight = rows * ROW;
            int thumb = Math.max(8, trackHeight * rows / visible.size());
            int thumbY = listY + (trackHeight - thumb) * scroll / (visible.size() - rows);
            graphics.fill(contentX + contentWidth - 3, thumbY, contentX + contentWidth, thumbY + thumb, NpcUiTheme.ACCENT);
        }
    }

    private void renderEntry(GuiGraphics graphics, Entry entry, int y, int mouseX, int mouseY) {
        if (entry.onPick() == null) {
            graphics.drawString(font, entry.label(), contentX + 5, y + 8, NpcUiTheme.ACCENT, false);
            graphics.fill(contentX + 10 + font.width(entry.label()), y + 12, contentX + contentWidth - 8, y + 13, 0xFF3A4456);
            return;
        }
        Zone zone = new Zone(contentX, y, contentWidth - 4, ROW, () -> {
            entry.onPick().run();
            onClose();
        });
        zones.add(zone);
        if (entry.current() || zone.contains(mouseX, mouseY)) {
            graphics.fill(contentX, y, contentX + contentWidth - 4, y + ROW, entry.current() ? 0xFF2F5F5A : 0xFF3A4456);
        }
        if (!MobPortraits.draw(graphics, entry.mob(), contentX + 3, y + 2)) {
            graphics.renderItem(entry.icon(), contentX + 3, y + 2);
        }
        int textX = contentX + 24;
        int available = contentWidth - 34;
        String label = shorten(entry.label(), available);
        graphics.drawString(font, label, textX, y + 6, NpcUiTheme.TEXT, false);
        int detailSpace = available - font.width(label) - 10;
        if (!entry.detail().isEmpty() && detailSpace > 30) {
            String detail = shorten(entry.detail(), detailSpace);
            NpcUiTheme.label(graphics, font, detail, textX + available - font.width(detail), y + 6);
        }
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double deltaX, double deltaY) {
        scroll -= (int) Math.signum(deltaY);
        return true;
    }

    @Override
    protected boolean hasChanges() {
        return false;
    }

    @Override
    protected void save() {
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void onClose() {
        Minecraft.getInstance().setScreen(parent);
    }
}

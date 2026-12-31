package org.crafterscr.craftersnpc.client.gui;

import org.crafterscr.craftersnpc.network.MissionEditPayload;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;

/** Todas las misiones del mundo, para crearlas, abrirlas, copiarlas o borrarlas. */
public class MissionListScreen extends PanelScreen {
    private static final int ROW = 24;
    private static final int GOOD = 0xFF7BD88F;

    private record Row(int id, String name, ItemStack icon, String giver, boolean enabled, String problem) {
    }

    private final List<Row> missions = new ArrayList<>();
    private final MissionLibrary library;
    private String query = "";
    private int scroll;
    private int confirmDelete;

    public MissionListScreen(CompoundTag data) {
        super(Component.literal("Misiones"));
        library = new MissionLibrary(data);
        for (Tag value : data.getList("Missions", Tag.TAG_COMPOUND)) {
            CompoundTag tag = (CompoundTag) value;
            missions.add(new Row(tag.getInt("Id"), tag.getString("Name"), ItemStack.parseOptional(Minecraft.getInstance().level.registryAccess(), tag.getCompound("Icon")),
                    tag.getString("Giver"), tag.getBoolean("Enabled"), tag.getString("Problem")));
        }
    }

    private static void send(int action, int id) {
        PacketDistributor.sendToServer(new MissionEditPayload(action, id));
    }

    @Override
    protected void build() {
        addRenderableWidget(new FlatButton(left + panelWidth - 90, top + 5, 82, 15, "Lugares", false,
                button -> Minecraft.getInstance().setScreen(new MissionPlacesScreen(this, library, false, null))));
        EditBox search = new EditBox(font, contentX, contentY - 1, contentWidth, 16, Component.literal("Buscar"));
        search.setHint(Component.literal("Buscar misión o NPC..."));
        search.setValue(query);
        search.setResponder(value -> {
            query = value;
            scroll = 0;
        });
        addRenderableWidget(search);
    }

    @Override
    protected void buildFooter(int y) {
        addRenderableWidget(new FlatButton(left + 8, y, 100, 17, "+ Nueva misión", true, button -> send(MissionEditPayload.NEW_MISSION, 0)));
        addRenderableWidget(new FlatButton(left + panelWidth - 86, y, 78, 17, "Cerrar", false, button -> onClose()));
    }

    @Override
    protected void renderContent(GuiGraphics graphics, int mouseX, int mouseY) {
        String needle = ItemEntryView.normalize(query.strip());
        List<Row> visible = missions.stream().filter(row -> ItemEntryView.normalize(row.name() + " " + row.giver()).contains(needle)).toList();
        int listY = contentY + 19;
        int rows = Math.max(1, (contentHeight - 19) / ROW);
        scroll = Math.max(0, Math.min(Math.max(0, visible.size() - rows), scroll));
        graphics.fill(contentX, listY, contentX + contentWidth, listY + rows * ROW, NpcUiTheme.PANEL_INNER);
        if (visible.isEmpty()) {
            NpcUiTheme.label(graphics, font, shorten(missions.isEmpty() ? "Aún no hay misiones. Pulsa + Nueva misión para empezar." : "No hay resultados.", contentWidth - 12), contentX + 6, listY + 8);
        }
        for (int index = scroll; index < Math.min(visible.size(), scroll + rows); index++) {
            renderRow(graphics, visible.get(index), listY + (index - scroll) * ROW, mouseX, mouseY);
        }
    }

    private void renderRow(GuiGraphics graphics, Row row, int y, int mouseX, int mouseY) {
        boolean confirming = confirmDelete == row.id();
        int right = contentX + contentWidth - 4;
        right = rowButton(graphics, confirming ? "¿Borrar?" : "Borrar", right, y, mouseX, mouseY, confirming ? NpcUiTheme.DISLIKED : NpcUiTheme.MUTED, () -> {
            if (confirming) {
                send(MissionEditPayload.DELETE_MISSION, row.id());
            } else {
                confirmDelete = row.id();
            }
        });
        right = rowButton(graphics, "Copiar", right - 3, y, mouseX, mouseY, NpcUiTheme.MUTED, () -> send(MissionEditPayload.COPY_MISSION, row.id()));

        Zone open = new Zone(contentX, y, right - contentX - 3, ROW, () -> send(MissionEditPayload.OPEN_MISSION, row.id()));
        zones.add(open);
        if (open.contains(mouseX, mouseY)) {
            graphics.fill(contentX, y, right - 3, y + ROW, 0xFF3A4456);
        }
        graphics.renderItem(row.icon(), contentX + 4, y + 4);
        int textX = contentX + 25;
        int available = right - 6 - textX;
        graphics.drawString(font, shorten(row.name().isBlank() ? "(sin nombre)" : row.name(), available), textX, y + 3, NpcUiTheme.TEXT, false);
        String status = !row.problem().isEmpty() ? row.problem() : (row.enabled() ? "Activa" : "Apagada") + ", la da " + row.giver();
        int color = !row.problem().isEmpty() ? NpcUiTheme.WARNING : row.enabled() ? GOOD : NpcUiTheme.MUTED;
        graphics.drawString(font, shorten(status, available), textX, y + 13, color, false);
    }

    /** Devuelve dónde empieza el botón, para colocar el siguiente a su izquierda. */
    private int rowButton(GuiGraphics graphics, String label, int right, int y, int mouseX, int mouseY, int color, Runnable onClick) {
        int buttonWidth = font.width(label) + 8;
        Zone zone = new Zone(right - buttonWidth, y + 4, buttonWidth, 16, onClick);
        zones.add(zone);
        graphics.fill(zone.x(), zone.y(), right, zone.y() + 16, zone.contains(mouseX, mouseY) ? NpcUiTheme.ACCENT : NpcUiTheme.BORDER);
        graphics.fill(zone.x() + 1, zone.y() + 1, right - 1, zone.y() + 15, 0xFF2B3240);
        graphics.drawString(font, label, zone.x() + 4, zone.y() + 4, color, false);
        return zone.x();
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        int before = confirmDelete;
        boolean handled = super.mouseClicked(mouseX, mouseY, button);
        /* Cualquier otro clic cancela la confirmación de borrar. */
        if (confirmDelete == before) {
            confirmDelete = 0;
        }
        return handled;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double deltaX, double deltaY) {
        scroll -= (int) Math.signum(deltaY);
        return true;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    protected boolean hasChanges() {
        return false;
    }

    @Override
    protected void save() {
    }
}

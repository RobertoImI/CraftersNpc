package org.crafterscr.craftersnpc.client.gui;

import org.crafterscr.craftersnpc.mission.MissionPlace;
import org.crafterscr.craftersnpc.network.MissionEditPayload;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntConsumer;

/** Lugares de las misiones: nombre, centro y radio. Se puede ver el borde en el mundo antes de guardar. */
class MissionPlacesScreen extends PanelScreen {
    private static final int LIST_ROW = 16;
    private static final int LABEL_WIDTH = 42;
    private static final int[] QUICK_RADIUS = {5, 10, 30, 50, 100};

    private final Screen parent;
    private final MissionLibrary library;
    /** Recibe el lugar elegido al guardar, o null si solo se editan. */
    private final IntConsumer onPick;
    private final List<MissionPlace> places;
    private int selected;
    private int scroll;
    private boolean previewing;

    MissionPlacesScreen(Screen parent, MissionLibrary library, boolean createHere, IntConsumer onPick) {
        super(Component.literal("Lugares de misiones"));
        this.parent = parent;
        this.library = library;
        this.onPick = onPick;
        this.places = new ArrayList<>(library.places());
        if (createHere) {
            places.add(MissionLibrary.placeHere(""));
            selected = places.size() - 1;
        }
    }

    private int listWidth() {
        return contentWidth < 320 ? 92 : 122;
    }

    private int editorX() {
        return contentX + listWidth() + 8;
    }

    private int controlsX() {
        return editorX() + LABEL_WIDTH;
    }

    private int controlsWidth() {
        return contentX + contentWidth - controlsX();
    }

    private MissionPlace place() {
        return selected < places.size() ? places.get(selected) : null;
    }

    private void change(MissionPlace place) {
        places.set(selected, place);
    }

    // ---- Construcción ----

    @Override
    protected void build() {
        if (previewing) {
            return;
        }
        addRenderableWidget(new FlatButton(contentX, contentY + contentHeight - 15, listWidth(), 15, "+ Lugar aquí", false, button -> {
            places.add(MissionLibrary.placeHere(""));
            selected = places.size() - 1;
            scroll = places.size();
            rebuild();
        }));
        MissionPlace place = place();
        if (place == null) {
            return;
        }

        EditBox name = new EditBox(font, controlsX(), contentY, controlsWidth(), 16, Component.literal("Nombre"));
        name.setMaxLength(MissionPlace.MAX_NAME_LENGTH);
        name.setHint(Component.literal("Ej. La torre antigua"));
        name.setValue(place.name());
        name.setResponder(value -> change(place().withName(value)));
        addRenderableWidget(name);

        FlatButton move = new FlatButton(controlsX(), contentY + 35, Math.min(110, controlsWidth()), 16, "Usar mi posición", false, button -> {
            change(MissionLibrary.moveHere(place()));
            rebuild();
        });
        move.setTooltip(tooltip("Pone el centro donde estás parado ahora."));
        addRenderableWidget(move);

        numberBox(controlsX(), contentY + 60, 36, place.radius(), MissionPlace.MAX_RADIUS, "Radio en bloques", value -> change(place().withRadius(value)));
        int x = controlsX();
        for (int radius : QUICK_RADIUS) {
            int buttonWidth = font.width(Integer.toString(radius)) + 10;
            addRenderableWidget(new FlatButton(x, contentY + 79, buttonWidth, 14, Integer.toString(radius), place.radius() == radius, button -> {
                change(place().withRadius(radius));
                rebuild();
            }));
            x += buttonWidth + 2;
        }

        FlatButton height = new FlatButton(controlsX(), contentY + 99, Math.min(110, controlsWidth()), 16, place.anyHeight() ? "Cualquier altura" : "Dentro del radio", place.anyHeight(), button -> {
            change(place().withAnyHeight(!place().anyHeight()));
            rebuild();
        });
        height.setTooltip(tooltip(place.anyHeight() ? "Cuenta aunque esté volando muy alto o en una cueva debajo."
                : "También cuenta la altura: sirve para una casa, un piso o una cueva."));
        addRenderableWidget(height);

        FlatButton border = new FlatButton(controlsX(), contentY + 120, Math.min(110, controlsWidth()), 16, "Ver borde", false, button -> preview());
        border.setTooltip(tooltip("Muestra en el mundo hasta dónde llega el radio."));
        addRenderableWidget(border);

        addRenderableWidget(new FlatButton(contentX + contentWidth - 74, contentY + contentHeight - 15, 74, 15, "Quitar lugar", false, button -> {
            places.remove(selected);
            selected = Math.max(0, selected - 1);
            rebuild();
        }));
    }

    @Override
    protected void buildFooter(int y) {
        if (!previewing) {
            super.buildFooter(y);
        }
    }

    private static Tooltip tooltip(String text) {
        return Tooltip.create(Component.literal(text));
    }

    /** Esconde el panel para que se vea el mundo; las partículas las manda el servidor. */
    private void preview() {
        PacketDistributor.sendToServer(new MissionEditPayload(MissionEditPayload.SHOW_BORDER, 0, place().save()));
        previewing = true;
        rebuild();
    }

    private void endPreview() {
        previewing = false;
        rebuild();
    }

    // ---- Dibujo ----

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        if (!previewing) {
            super.render(graphics, mouseX, mouseY, partialTick);
            return;
        }
        String text = "Arrastra para mirar alrededor. Esc para volver.";
        int textWidth = font.width(text);
        graphics.fill((width - textWidth) / 2 - 6, 8, (width + textWidth) / 2 + 6, 26, NpcUiTheme.PANEL);
        graphics.drawString(font, text, (width - textWidth) / 2, 13, NpcUiTheme.TEXT, false);
    }

    @Override
    protected void renderContent(GuiGraphics graphics, int mouseX, int mouseY) {
        renderList(graphics, mouseX, mouseY);
        MissionPlace place = place();
        if (place == null) {
            int y = contentY + 4;
            for (String line : NpcUiTheme.wrap(font, "Párate donde quieras y pulsa + Lugar aquí.", contentX + contentWidth - editorX())) {
                NpcUiTheme.label(graphics, font, line, editorX(), y);
                y += 10;
            }
            return;
        }
        NpcUiTheme.label(graphics, font, "Nombre", editorX(), contentY + 4);
        NpcUiTheme.label(graphics, font, "Centro", editorX(), contentY + 22);
        graphics.drawString(font, shorten("X " + place.x() + "  Y " + place.y() + "  Z " + place.z(), controlsWidth()), controlsX(), contentY + 22, NpcUiTheme.TEXT, false);
        NpcUiTheme.label(graphics, font, "Radio", editorX(), contentY + 64);
        NpcUiTheme.label(graphics, font, shorten("bloques alrededor", controlsWidth() - 41), controlsX() + 41, contentY + 64);
        NpcUiTheme.label(graphics, font, "Altura", editorX(), contentY + 103);
    }

    private void renderList(GuiGraphics graphics, int mouseX, int mouseY) {
        int rows = Math.max(1, (contentHeight - 18) / LIST_ROW);
        scroll = Math.max(0, Math.min(Math.max(0, places.size() - rows), scroll));
        graphics.fill(contentX, contentY, contentX + listWidth(), contentY + contentHeight - 17, NpcUiTheme.PANEL_INNER);
        for (int index = scroll; index < Math.min(places.size(), scroll + rows); index++) {
            int target = index;
            int y = contentY + (index - scroll) * LIST_ROW;
            Zone zone = new Zone(contentX, y, listWidth(), LIST_ROW, () -> {
                selected = target;
                rebuild();
            });
            zones.add(zone);
            boolean active = index == selected;
            if (active || zone.contains(mouseX, mouseY)) {
                graphics.fill(contentX, y, contentX + listWidth(), y + LIST_ROW, active ? 0xFF2F5F5A : 0xFF3A4456);
            }
            String name = places.get(index).name();
            graphics.drawString(font, shorten(name.isBlank() ? "(sin nombre)" : name, listWidth() - 8), contentX + 4, y + 4,
                    name.isBlank() ? NpcUiTheme.WARNING : active ? NpcUiTheme.TEXT : NpcUiTheme.MUTED, false);
        }
    }

    @Override
    protected String footerHint() {
        return "Cuenta al entrar en el radio.";
    }

    // ---- Interacción ----

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        return previewing || super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (previewing && Minecraft.getInstance().player != null) {
            Minecraft.getInstance().player.turn(-dragX * 2.0D, -dragY * 2.0D);
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double deltaX, double deltaY) {
        scroll -= (int) Math.signum(deltaY);
        return true;
    }

    /** Las partículas del borde necesitan que el mundo siga corriendo. */
    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    protected boolean hasChanges() {
        return !places.equals(library.places());
    }

    @Override
    protected void save() {
        for (int index = 0; index < places.size(); index++) {
            if (places.get(index).name().isBlank()) {
                places.set(index, places.get(index).withName("Lugar " + (index + 1)));
            }
        }
        for (MissionPlace place : places) {
            if (!library.places().contains(place)) {
                PacketDistributor.sendToServer(new MissionEditPayload(MissionEditPayload.SAVE_PLACE, place.id(), place.save()));
            }
        }
        for (MissionPlace old : library.places()) {
            if (places.stream().noneMatch(place -> place.id() == old.id())) {
                PacketDistributor.sendToServer(new MissionEditPayload(MissionEditPayload.DELETE_PLACE, old.id()));
            }
        }
        library.replacePlaces(places);
        if (onPick != null && place() != null) {
            onPick.accept(place().id());
        }
        Minecraft.getInstance().setScreen(parent);
        if (parent instanceof MissionListScreen) {
            /* Crear o borrar un lugar puede completar o dejar incompleta alguna misión de la lista. */
            PacketDistributor.sendToServer(new MissionEditPayload(MissionEditPayload.OPEN_LIST, 0));
        }
    }

    @Override
    public void onClose() {
        if (previewing) {
            endPreview();
            return;
        }
        super.onClose();
        if (Minecraft.getInstance().screen == null) {
            Minecraft.getInstance().setScreen(parent);
        }
    }
}

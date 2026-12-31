package org.crafterscr.craftersnpc.client.gui;

import org.crafterscr.craftersnpc.client.MissionClient;
import org.crafterscr.craftersnpc.mission.MissionCard;
import org.crafterscr.craftersnpc.mission.PlayerMissions;
import org.crafterscr.craftersnpc.network.MissionActionPayload;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Diario del jugador: misiones en curso y terminadas, con su avance y recompensas. */
public class MissionJournalScreen extends PanelScreen {
    private static final int LIST_ROW = 20;
    private static final int TABS_HEIGHT = 20;

    private List<MissionCard> active = List.of();
    private List<MissionCard> completed = List.of();
    private final Set<Integer> pinned = new HashSet<>();
    private int limit;
    private boolean showCompleted;
    private int selectedId;
    private int scroll;
    private boolean confirmAbandon;
    private MissionCardView view;

    public MissionJournalScreen(CompoundTag data) {
        super(Component.literal("Diario de misiones"));
        read(data);
    }

    private void read(CompoundTag data) {
        active = cards(data, "Active");
        completed = cards(data, "Completed");
        limit = data.getInt("Limit");
        pinned.clear();
        for (Tag value : data.getList("Active", Tag.TAG_COMPOUND)) {
            if (((CompoundTag) value).getBoolean("Pinned")) {
                pinned.add(((CompoundTag) value).getInt("Id"));
            }
        }
    }

    /** Datos nuevos del servidor, por ejemplo tras abandonar una. */
    public void update(CompoundTag data) {
        read(data);
        rebuild();
    }

    private static List<MissionCard> cards(CompoundTag data, String key) {
        List<MissionCard> cards = new ArrayList<>();
        for (Tag value : data.getList(key, Tag.TAG_COMPOUND)) {
            cards.add(MissionCard.load((CompoundTag) value, Minecraft.getInstance().level.registryAccess()));
        }
        return cards;
    }

    private List<MissionCard> visible() {
        return showCompleted ? completed : active;
    }

    private MissionCard selected() {
        List<MissionCard> cards = visible();
        return cards.stream().filter(card -> card.missionId() == selectedId).findFirst().orElse(cards.isEmpty() ? null : cards.get(0));
    }

    private int listWidth() {
        return contentWidth < 320 ? 100 : 130;
    }

    private int detailX() {
        return contentX + listWidth() + 8;
    }

    private int detailWidth() {
        return contentX + contentWidth - detailX();
    }

    // ---- Construcción ----

    @Override
    protected void build() {
        String activeLabel = "En curso " + active.size() + (limit > 0 ? "/" + limit : "");
        int activeWidth = font.width(activeLabel) + 14;
        addRenderableWidget(new FlatButton(contentX, contentY - 3, activeWidth, 16, activeLabel, !showCompleted, button -> switchTab(false)));
        String completedLabel = "Terminadas " + completed.size();
        addRenderableWidget(new FlatButton(contentX + activeWidth + 3, contentY - 3, font.width(completedLabel) + 14, 16, completedLabel, showCompleted, button -> switchTab(true)));

        FlatButton move = new FlatButton(left + panelWidth - 104, top + 5, 96, 15, "Mover en pantalla", false,
                button -> Minecraft.getInstance().setScreen(new MissionHudScreen()));
        move.setTooltip(Tooltip.create(Component.literal("Elige dónde se ven las misiones fijadas, su tamaño, o escóndelas.")));
        addRenderableWidget(move);

        MissionCard card = selected();
        view = card == null ? null : new MissionCardView(card, font, detailWidth(), false);
    }

    @Override
    protected void buildFooter(int y) {
        MissionCard card = selected();
        if (!showCompleted && card != null) {
            buildPinButton(card, y);
            addRenderableWidget(new FlatButton(left + panelWidth - 168, y, 78, 17, confirmAbandon ? "¿Seguro? Sí" : "Abandonar", confirmAbandon, button -> {
                if (confirmAbandon) {
                    PacketDistributor.sendToServer(new MissionActionPayload(MissionActionPayload.ABANDON, card.missionId()));
                }
                confirmAbandon = !confirmAbandon;
                rebuild();
            }));
        }
        addRenderableWidget(new FlatButton(left + panelWidth - 86, y, 78, 17, "Cerrar", false, button -> onClose()));
    }

    private void buildPinButton(MissionCard card, int y) {
        boolean isPinned = pinned.contains(card.missionId());
        boolean full = !isPinned && pinned.size() >= PlayerMissions.MAX_PINNED;
        FlatButton pin = new FlatButton(left + 8, y, 100, 17, isPinned ? "Quitar de pantalla" : "Fijar en pantalla", isPinned, button -> PacketDistributor.sendToServer(
                new MissionActionPayload(isPinned ? MissionActionPayload.UNPIN : MissionActionPayload.PIN, card.missionId())));
        pin.active = !full;
        pin.setTooltip(Tooltip.create(Component.literal(full ? "Ya tienes " + PlayerMissions.MAX_PINNED + " fijadas. Quita una primero."
                : isPinned ? "Deja de verse mientras juegas. Sigue en tu diario." : "Verás su progreso mientras juegas.")));
        addRenderableWidget(pin);
    }

    private void switchTab(boolean toCompleted) {
        showCompleted = toCompleted;
        confirmAbandon = false;
        scroll = 0;
        rebuild();
    }

    // ---- Dibujo ----

    @Override
    protected void renderContent(GuiGraphics graphics, int mouseX, int mouseY) {
        renderList(graphics, mouseX, mouseY);
        MissionCard card = selected();
        if (card == null || view == null) {
            String text = showCompleted ? "Aún no has terminado ninguna misión." : "No tienes misiones. Habla con la gente: quizá alguien necesite ayuda.";
            int y = contentY + TABS_HEIGHT + 4;
            for (String line : NpcUiTheme.wrap(font, text, detailWidth())) {
                NpcUiTheme.label(graphics, font, line, detailX(), y);
                y += 10;
            }
            return;
        }
        renderCard(graphics, card, mouseX, mouseY);
    }

    private void renderList(GuiGraphics graphics, int mouseX, int mouseY) {
        List<MissionCard> cards = visible();
        MissionCard current = selected();
        int listY = contentY + TABS_HEIGHT;
        int listHeight = contentHeight - TABS_HEIGHT;
        int rows = Math.max(1, listHeight / LIST_ROW);
        scroll = Math.max(0, Math.min(Math.max(0, cards.size() - rows), scroll));
        graphics.fill(contentX, listY, contentX + listWidth(), listY + listHeight, NpcUiTheme.PANEL_INNER);
        for (int index = scroll; index < Math.min(cards.size(), scroll + rows); index++) {
            MissionCard card = cards.get(index);
            int y = listY + (index - scroll) * LIST_ROW;
            Zone zone = new Zone(contentX, y, listWidth(), LIST_ROW, () -> {
                selectedId = card.missionId();
                confirmAbandon = false;
                rebuild();
            });
            zones.add(zone);
            boolean chosen = card == current;
            if (chosen || zone.contains(mouseX, mouseY)) {
                graphics.fill(contentX, y, contentX + listWidth(), y + LIST_ROW, chosen ? 0xFF2F5F5A : 0xFF3A4456);
            }
            graphics.renderItem(card.icon(), contentX + 2, y + 2);
            int color = card.state() == MissionCard.State.READY ? MissionCardView.GOLD : chosen ? NpcUiTheme.TEXT : NpcUiTheme.MUTED;
            boolean marked = !showCompleted && pinned.contains(card.missionId());
            graphics.drawString(font, shorten(card.name(), listWidth() - (marked ? 31 : 25)), contentX + 21, y + 6, color, false);
            if (marked) {
                graphics.fill(contentX + listWidth() - 3, y + 3, contentX + listWidth() - 1, y + LIST_ROW - 3, MissionCardView.GOLD);
            }
        }
    }

    private void renderCard(GuiGraphics graphics, MissionCard card, int mouseX, int mouseY) {
        int x = detailX();
        int bottom = contentY + contentHeight;
        int y = contentY + TABS_HEIGHT;
        for (String line : NpcUiTheme.wrap(font, card.name(), detailWidth(), 2)) {
            graphics.drawString(font, line, x, y, MissionCardView.GOLD, false);
            y += 10;
        }
        String step = card.state() == MissionCard.State.ACTIVE && card.stepCount() > 1 ? "  |  Paso " + card.step() + " de " + card.stepCount() : "";
        NpcUiTheme.label(graphics, font, shorten(card.giverName() + step, detailWidth()), x, y);
        y += 14;

        int fixed = (card.state() == MissionCard.State.ACTIVE ? view.goalsHeight() + 6 : card.state() == MissionCard.State.READY ? 26 : 0) + view.rulesHeight() + view.rewardsHeight();
        int lines = Math.max(1, (bottom - y - fixed - 6) / 10);
        for (String line : NpcUiTheme.wrap(font, card.text(), detailWidth(), lines)) {
            graphics.drawString(font, line, x, y, NpcUiTheme.TEXT, false);
            y += 10;
        }
        y += 6;
        if (card.state() == MissionCard.State.ACTIVE) {
            view.renderGoals(graphics, x, y, mouseX, mouseY);
        } else if (card.state() == MissionCard.State.READY) {
            for (String line : NpcUiTheme.wrap(font, "Habla con " + card.closerName() + " para recibir tu recompensa.", detailWidth(), 2)) {
                graphics.drawString(font, line, x, y, 0xFF7BD88F, false);
                y += 10;
            }
        }
        view.renderRules(graphics, x, bottom - view.rewardsHeight() - view.rulesHeight());
        view.renderRewards(graphics, x, bottom - 18, mouseX, mouseY);
    }

    @Override
    protected void renderOverlay(GuiGraphics graphics, int mouseX, int mouseY) {
        if (view != null && !view.hovered().isEmpty()) {
            graphics.renderTooltip(font, view.hovered(), mouseX, mouseY);
        }
    }

    // ---- Interacción ----

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double deltaX, double deltaY) {
        scroll -= (int) Math.signum(deltaY);
        return true;
    }

    /** La misma tecla que lo abre también lo cierra. */
    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (MissionClient.isJournalKey(keyCode, scanCode)) {
            onClose();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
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

package org.crafterscr.craftersnpc.client.gui;

import org.crafterscr.craftersnpc.client.CnpcRenderer;
import org.crafterscr.craftersnpc.entity.CnpcEntity;
import org.crafterscr.craftersnpc.friendship.FriendshipLevel;
import org.crafterscr.craftersnpc.mission.MissionCard;
import org.crafterscr.craftersnpc.network.ChooseConversationOptionPayload;
import org.crafterscr.craftersnpc.network.OpenConversationPayload;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

import java.util.List;

/** Ventana de conversación del jugador, en la parte baja para seguir viendo al NPC. */
public class ConversationScreen extends Screen {
    private static final int LINE = 10;
    private static final int CHOICE = 17;
    private static final int PORTRAIT = 62;
    private static final int LETTERS_PER_TICK = 3;

    private OpenConversationPayload view;
    private List<String> lines = List.of();
    private int visibleLines;
    private int textScroll;
    private int shownLetters;
    private int totalLetters;
    private boolean waiting;
    /** Misión de la que se habla, o null. */
    private MissionCard card;
    private MissionCardView cardView;

    private int left;
    private int top;
    private int panelWidth;
    private int panelHeight;
    private int textX;
    private int textWidth;
    private int choicesY;

    public ConversationScreen(OpenConversationPayload view) {
        super(Component.literal(view.npcName()));
        this.view = view;
    }

    public boolean isWith(int entityId) {
        return view.entityId() == entityId;
    }

    /** Pasa a otro punto de la misma conversación. */
    public void show(OpenConversationPayload next) {
        view = next;
        waiting = false;
        shownLetters = 0;
        textScroll = 0;
        layout();
    }

    @Override
    protected void init() {
        layout();
    }

    private void layout() {
        panelWidth = Math.min(400, width - 12);
        left = (width - panelWidth) / 2;
        boolean portrait = panelWidth >= 330 && npc() != null;
        textX = left + 10 + (portrait ? PORTRAIT + 8 : 0);
        textWidth = left + panelWidth - 10 - textX;

        /* Se divide en líneas antes de escribir letra a letra, para que las palabras no salten de línea a medias. */
        lines = NpcUiTheme.wrap(font, view.text(), textWidth);
        totalLetters = lines.stream().mapToInt(String::length).sum();
        int choices = Math.max(1, view.choices().size());
        card = view.mission().isEmpty() ? null : MissionCard.load(view.mission(), Minecraft.getInstance().level.registryAccess());
        cardView = card == null ? null : new MissionCardView(card, font, textWidth - 12, true);
        int fixedHeight = 24 + 6 + cardHeight() + choices * CHOICE + 7;
        visibleLines = Math.max(1, Math.min(lines.size(), (height - 12 - fixedHeight) / LINE));
        int wanted = fixedHeight + visibleLines * LINE;
        panelHeight = portrait ? Math.max(wanted, 24 + PORTRAIT + 9) : wanted;
        top = height - 6 - panelHeight;
        choicesY = top + panelHeight - 7 - choices * CHOICE;
    }

    /** En curso solo se ven los objetivos; al ofrecerla, recogerla o terminarla también el premio. */
    private boolean showsRewards() {
        return card.hasRewards() && card.state() != MissionCard.State.ACTIVE;
    }

    private int cardHeight() {
        return card == null ? 0 : 20 + cardView.goalsHeight() + cardView.rulesHeight() + (showsRewards() ? cardView.rewardsHeight() + 2 : 0);
    }

    private CnpcEntity npc() {
        Minecraft minecraft = Minecraft.getInstance();
        return minecraft.level != null && minecraft.level.getEntity(view.entityId()) instanceof CnpcEntity npc ? npc : null;
    }

    @Override
    public void tick() {
        shownLetters = Math.min(totalLetters, shownLetters + LETTERS_PER_TICK);
    }

    // ---- Dibujo ----

    /** Sin fondo oscuro ni borroso: el jugador sigue viendo al NPC. */
    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        NpcUiTheme.panel(graphics, left, top, panelWidth, panelHeight);
        renderPortrait(graphics, mouseX, mouseY);
        renderHeader(graphics);
        renderText(graphics);
        renderMission(graphics, mouseX, mouseY);

        if (view.choices().isEmpty()) {
            renderChoice(graphics, 0, "Cerrar", true, false, mouseX, mouseY);
        }
        for (int index = 0; index < view.choices().size(); index++) {
            OpenConversationPayload.Choice choice = view.choices().get(index);
            renderChoice(graphics, index, (index + 1) + ". " + choice.text(), choice.unlocked(), choice.mission(), mouseX, mouseY);
        }
        if (cardView != null && !cardView.hovered().isEmpty()) {
            graphics.renderTooltip(font, cardView.hovered(), mouseX, mouseY);
        }
    }

    private void renderPortrait(GuiGraphics graphics, int mouseX, int mouseY) {
        CnpcEntity npc = npc();
        if (npc == null || textX == left + 10) {
            return;
        }
        int x = left + 10;
        int y = top + 9;
        graphics.fill(x, y, x + PORTRAIT, y + PORTRAIT + 14, NpcUiTheme.BORDER);
        graphics.fill(x + 1, y + 1, x + PORTRAIT - 1, y + PORTRAIT + 13, NpcUiTheme.SLOT);
        float lookX = (float) Math.atan((x + PORTRAIT / 2.0F - mouseX) / 80.0F);
        float lookY = (float) Math.atan((y + 25.0F - mouseY) / 80.0F);
        CnpcRenderer.drawPortrait(() -> InventoryScreen.renderEntityInInventoryFollowsAngle(graphics,
                x + 1, y + 1, x + PORTRAIT - 1, y + PORTRAIT + 13, 52, 0.54F, lookX, lookY, npc));
    }

    private void renderHeader(GuiGraphics graphics) {
        String friendship = "";
        int color = NpcUiTheme.MUTED;
        if (view.friendshipLevel() >= 0) {
            FriendshipLevel level = FriendshipLevel.byNumber(view.friendshipLevel());
            friendship = "\u2764 " + level.displayName() + (view.nextThreshold() > 0 ? " " + view.friendshipPoints() + "/" + view.nextThreshold() : "");
            color = level.color();
        }
        int friendshipWidth = font.width(friendship);
        graphics.drawString(font, friendship, textX + textWidth - friendshipWidth, top + 9, color, false);
        graphics.drawString(font, font.plainSubstrByWidth(view.npcName(), textWidth - friendshipWidth - 8), textX, top + 9, NpcUiTheme.ACCENT, false);
        graphics.fill(textX, top + 19, textX + textWidth, top + 20, NpcUiTheme.BORDER);
    }

    private void renderText(GuiGraphics graphics) {
        int remaining = shownLetters;
        for (int index = 0; index < lines.size(); index++) {
            String line = lines.get(index);
            int row = index - textScroll;
            if (row >= 0 && row < visibleLines && remaining > 0) {
                graphics.drawString(font, line.substring(0, Math.min(line.length(), remaining)), textX, top + 24 + row * LINE, NpcUiTheme.TEXT, false);
            }
            remaining -= line.length();
        }
    }

    private void renderMission(GuiGraphics graphics, int mouseX, int mouseY) {
        if (card == null) {
            return;
        }
        int y = choicesY - cardHeight() - 3;
        graphics.fill(textX, y, textX + textWidth, y + cardHeight() - 2, NpcUiTheme.PANEL_INNER);
        graphics.fill(textX, y, textX + 2, y + cardHeight() - 2, MissionCardView.GOLD);
        graphics.drawString(font, font.plainSubstrByWidth(card.name(), textWidth - 12), textX + 7, y + 4, MissionCardView.GOLD, false);
        cardView.renderGoals(graphics, textX + 7, y + 16, mouseX, mouseY);
        cardView.renderRules(graphics, textX + 7, y + 16 + cardView.goalsHeight());
        if (showsRewards()) {
            cardView.renderRewards(graphics, textX + 7, y + 16 + cardView.goalsHeight() + cardView.rulesHeight(), mouseX, mouseY);
        }
    }

    private void renderChoice(GuiGraphics graphics, int index, String text, boolean unlocked, boolean mission, int mouseX, int mouseY) {
        int y = choicesY + index * CHOICE;
        boolean hovered = unlocked && !waiting && choiceAt(mouseX, mouseY) == index;
        graphics.fill(textX, y, textX + textWidth, y + CHOICE - 2, hovered ? 0xFF2F5F5A : NpcUiTheme.PANEL_INNER);
        graphics.fill(textX, y, textX + 2, y + CHOICE - 2, !unlocked ? NpcUiTheme.BORDER : mission ? MissionCardView.GOLD : NpcUiTheme.ACCENT);
        String label = font.width(text) <= textWidth - 12 ? text : font.plainSubstrByWidth(text, textWidth - 18) + "...";
        graphics.drawString(font, label, textX + 7, y + 4, !unlocked ? 0xFF7E8796 : mission ? MissionCardView.GOLD : NpcUiTheme.TEXT, false);
    }

    // ---- Interacción ----

    private int choiceAt(double mouseX, double mouseY) {
        if (mouseX < textX || mouseX >= textX + textWidth || mouseY < choicesY) {
            return -1;
        }
        int index = (int) (mouseY - choicesY) / CHOICE;
        return index < Math.max(1, view.choices().size()) ? index : -1;
    }

    private void choose(int index) {
        if (waiting) {
            return;
        }
        if (view.choices().isEmpty()) {
            onClose();
        } else if (index < view.choices().size() && view.choices().get(index).unlocked()) {
            waiting = true;
            NpcGiftEditorScreen.playClick();
            PacketDistributor.sendToServer(new ChooseConversationOptionPayload(view.entityId(), view.nodeId(), index));
        }
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        int index = choiceAt(mouseX, mouseY);
        if (index >= 0) {
            choose(index);
        } else {
            shownLetters = totalLetters;
        }
        return true;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double deltaX, double deltaY) {
        textScroll = Math.max(0, Math.min(lines.size() - visibleLines, textScroll - (int) Math.signum(deltaY)));
        return true;
    }

    /** Teclas de número para responder, Espacio para mostrar todo el texto. */
    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        int number = keyCode - GLFW.GLFW_KEY_1;
        if (number >= 0 && number < view.choices().size()) {
            choose(number);
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_SPACE) {
            shownLetters = totalLetters;
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    /** En un jugador el mundo debe seguir corriendo, porque el servidor responde las decisiones. */
    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void onClose() {
        PacketDistributor.sendToServer(new ChooseConversationOptionPayload(view.entityId(), view.nodeId(), ChooseConversationOptionPayload.LEAVE));
        super.onClose();
    }
}

package org.crafterscr.craftersnpc.client.gui;

import org.crafterscr.craftersnpc.client.MissionGoals;
import org.crafterscr.craftersnpc.client.MissionTimeText;
import org.crafterscr.craftersnpc.mission.Mission;
import org.crafterscr.craftersnpc.mission.MissionCard;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/** Dibuja los objetivos y recompensas de una misión, en la conversación y en el diario. */
final class MissionCardView {
    static final int GOLD = 0xFFFFD166;
    private static final int LINE = 10;
    private static final int GOAL_HEIGHT = 22;
    /** Con muchos objetivos cada uno ocupa una sola línea, para que quepan en la conversación. */
    private static final int COMPACT_GOAL_HEIGHT = 19;
    private static final int COMPACT_FROM = 3;
    /** Desde esta cantidad se reparten en dos columnas. */
    private static final int COLUMNS_FROM = 5;
    private static final int COLUMN_GAP = 8;
    private static final int ICON_COLUMN = 24;
    private static final int REWARDS_HEIGHT = 20;
    private static final int DONE = 0xFF7BD88F;
    private static final int RULES_HEIGHT = 13;
    private static final int URGENT = 0xFFFF6B6B;

    /** @param detail aclaración debajo del nombre, o vacío */
    private record GoalLines(MissionCard.Goal goal, List<String> title, String detail, String counter, int height) {
    }

    private final MissionCard card;
    private final Font font;
    private final int width;
    private final int goalWidth;
    private final int columns;
    private final List<GoalLines> goals = new ArrayList<>();
    private ItemStack hovered = ItemStack.EMPTY;

    /** @param talking si se muestra en una conversación */
    MissionCardView(MissionCard card, Font font, int width, boolean talking) {
        this.card = card;
        this.font = font;
        this.width = width;
        this.columns = card.goals().size() >= COLUMNS_FROM ? 2 : 1;
        this.goalWidth = (width - (columns - 1) * COLUMN_GAP) / columns;
        boolean compact = card.goals().size() >= COMPACT_FROM;
        for (MissionCard.Goal goal : card.goals()) {
            String counter = MissionGoals.counter(goal);
            int textWidth = goalWidth - ICON_COLUMN - font.width(counter) - 6;
            List<String> title = NpcUiTheme.wrap(font, MissionGoals.title(goal), textWidth, compact ? 1 : 2);
            String detail = compact ? "" : MissionGoals.detail(card, goal, talking);
            int lines = title.size() + (detail.isEmpty() ? 0 : 1);
            goals.add(new GoalLines(goal, title, detail, counter, Math.max(compact ? COMPACT_GOAL_HEIGHT : GOAL_HEIGHT, lines * LINE + 2)));
        }
    }

    ItemStack hovered() {
        return hovered;
    }

    int goalsHeight() {
        if (columns == 1) {
            return goals.stream().mapToInt(GoalLines::height).sum();
        }
        return (goals.size() + columns - 1) / columns * COMPACT_GOAL_HEIGHT;
    }

    /** Tiempo, muerte o espera para repetirla. 0 si la misión no tiene reglas que contar. */
    int rulesHeight() {
        return MissionTimeText.summary(card).isEmpty() ? 0 : RULES_HEIGHT;
    }

    void renderRules(GuiGraphics graphics, int x, int y) {
        String text = MissionTimeText.summary(card);
        if (!text.isEmpty()) {
            int color = MissionTimeText.isUrgent(card) ? URGENT : card.state() == MissionCard.State.COMPLETED ? NpcUiTheme.MUTED : NpcUiTheme.WARNING;
            graphics.drawString(font, font.plainSubstrByWidth(text, width), x, y + 2, color, false);
        }
    }

    int rewardsHeight() {
        return card.hasRewards() ? REWARDS_HEIGHT : 0;
    }

    /** Cada objetivo con el dibujo de lo que hay que conseguir. Se llama antes que renderRewards. */
    void renderGoals(GuiGraphics graphics, int startX, int startY, int mouseX, int mouseY) {
        hovered = ItemStack.EMPTY;
        int y = startY;
        for (int index = 0; index < goals.size(); index++) {
            GoalLines goal = goals.get(index);
            int x = startX + index % columns * (goalWidth + COLUMN_GAP);
            boolean finished = goal.goal().isDone() || goal.goal().isCollected();
            ItemStack icon = MissionGoals.icon(goal.goal().objective());
            NpcUiTheme.slot(graphics, x, y, finished ? DONE : NpcUiTheme.BORDER);
            boolean mob = MissionGoals.drawMob(graphics, goal.goal().objective(), x + 1, y + 1);
            if (!mob) {
                graphics.renderItem(icon, x + 1, y + 1);
            }
            if (!mob && mouseX >= x && mouseX < x + 18 && mouseY >= y && mouseY < y + 18) {
                hovered = icon;
            }

            int textHeight = (goal.title().size() + (goal.detail().isEmpty() ? 0 : 1)) * LINE - 2;
            int textY = y + Math.max(0, (18 - textHeight) / 2);
            graphics.drawString(font, goal.counter(), x + goalWidth - font.width(goal.counter()), textY, finished ? DONE : GOLD, false);
            for (String line : goal.title()) {
                graphics.drawString(font, line, x + ICON_COLUMN, textY, goal.goal().isDone() ? NpcUiTheme.MUTED : NpcUiTheme.TEXT, false);
                textY += LINE;
            }
            if (!goal.detail().isEmpty()) {
                graphics.drawString(font, font.plainSubstrByWidth(goal.detail(), goalWidth - ICON_COLUMN), x + ICON_COLUMN, textY, finished ? DONE : NpcUiTheme.MUTED, false);
            }
            if (index % columns == columns - 1) {
                y += goal.height();
            }
        }
    }

    void renderRewards(GuiGraphics graphics, int startX, int y, int mouseX, int mouseY) {
        if (!card.hasRewards()) {
            return;
        }
        String label = card.state() == MissionCard.State.COMPLETED ? "Recibiste:" : "Recompensa:";
        NpcUiTheme.label(graphics, font, label, startX, y + 5);
        int x = startX + font.width(label) + 5;
        for (Mission.Reward reward : card.rewards()) {
            NpcUiTheme.slot(graphics, x, y, NpcUiTheme.BORDER);
            graphics.renderItem(reward.item(), x + 1, y + 1);
            if (reward.amount() > 1) {
                graphics.renderItemDecorations(font, reward.item(), x + 1, y + 1, Integer.toString(reward.amount()));
            }
            if (mouseX >= x && mouseX < x + 18 && mouseY >= y && mouseY < y + 18) {
                hovered = reward.item();
            }
            x += 20;
        }
        x += 2;
        if (card.experience() > 0) {
            String text = "+" + card.experience() + " exp";
            graphics.drawString(font, text, x, y + 5, DONE, false);
            x += font.width(text) + 6;
        }
        if (card.friendship() > 0) {
            graphics.drawString(font, "\u2764 +" + card.friendship(), x, y + 5, NpcUiTheme.LOVED, false);
        }
    }
}

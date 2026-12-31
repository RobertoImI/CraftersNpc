package org.crafterscr.craftersnpc.client.gui;

import org.crafterscr.craftersnpc.mission.Mission;
import org.crafterscr.craftersnpc.mission.MissionCard;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.toasts.Toast;
import net.minecraft.client.gui.components.toasts.ToastComponent;

/** Aviso de misión completada con lo que se recibió, cuando la recompensa llega sin volver con el NPC. */
public final class MissionToast implements Toast {
    private static final long DISPLAY_MILLIS = 6000L;
    private static final int WIDTH = 180;
    private static final int TEXT_X = 30;
    private static final int GREEN = 0xFF7BD88F;

    private final MissionCard card;

    public MissionToast(MissionCard card) {
        this.card = card;
    }

    @Override
    public int width() {
        return WIDTH;
    }

    @Override
    public int height() {
        return card.hasRewards() ? 48 : 30;
    }

    @Override
    public Visibility render(GuiGraphics graphics, ToastComponent toasts, long visibleMillis) {
        draw(graphics, toasts.getMinecraft().font);
        return visibleMillis >= DISPLAY_MILLIS * toasts.getNotificationDisplayTimeMultiplier() ? Visibility.HIDE : Visibility.SHOW;
    }

    void draw(GuiGraphics graphics, Font font) {
        NpcUiTheme.panel(graphics, 0, 0, width(), height());
        graphics.renderItem(card.icon(), 8, 7);
        graphics.drawString(font, "¡Misión completada!", TEXT_X, 6, MissionCardView.GOLD, false);
        graphics.drawString(font, font.plainSubstrByWidth(card.name(), WIDTH - TEXT_X - 6), TEXT_X, 17, NpcUiTheme.TEXT, false);
        int x = 8;
        for (Mission.Reward reward : card.rewards()) {
            graphics.renderItem(reward.item(), x, 28);
            if (reward.amount() > 1) {
                graphics.renderItemDecorations(font, reward.item(), x, 28, NpcUiTheme.compact(reward.amount()));
            }
            x += 18;
        }
        if (card.experience() > 0) {
            String text = "+" + card.experience() + " exp";
            graphics.drawString(font, text, x + 2, 33, GREEN, false);
            x += font.width(text) + 6;
        }
        if (card.friendship() > 0 && x + 2 + font.width("\u2764 +" + card.friendship()) <= WIDTH - 4) {
            graphics.drawString(font, "\u2764 +" + card.friendship(), x + 2, 33, NpcUiTheme.LOVED, false);
        }
    }
}

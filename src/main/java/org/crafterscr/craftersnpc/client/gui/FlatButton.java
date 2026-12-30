package org.crafterscr.craftersnpc.client.gui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

/** Botón plano con los colores de NpcUiTheme. Seleccionado se usa para pestañas y filtros. */
class FlatButton extends Button {
    private final boolean selected;

    FlatButton(int x, int y, int width, int height, String label, boolean selected, OnPress onPress) {
        super(x, y, width, height, Component.literal(label), onPress, DEFAULT_NARRATION);
        this.selected = selected;
    }

    @Override
    protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        boolean highlighted = active && isHoveredOrFocused();
        int border = (selected && active) || highlighted ? NpcUiTheme.ACCENT : NpcUiTheme.BORDER;
        int background = selected && active ? 0xFF2F5F5A : highlighted ? 0xFF3A4456 : 0xFF2B3240;
        graphics.fill(getX(), getY(), getX() + width, getY() + height, border);
        graphics.fill(getX() + 1, getY() + 1, getX() + width - 1, getY() + height - 1, background);

        Font font = Minecraft.getInstance().font;
        String label = font.plainSubstrByWidth(getMessage().getString(), width - 2);
        int color = active ? NpcUiTheme.TEXT : 0xFF8A94A3;
        graphics.drawString(font, label, getX() + (width - font.width(label)) / 2, getY() + (height - 8) / 2, color, false);
    }
}

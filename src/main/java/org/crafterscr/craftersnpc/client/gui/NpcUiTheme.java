package org.crafterscr.craftersnpc.client.gui;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

final class NpcUiTheme {
    static final int PANEL = 0xE61A1E28;
    static final int PANEL_INNER = 0xCC252B38;
    static final int BORDER = 0xFF56647A;
    static final int ACCENT = 0xFF62C7B8;
    static final int TEXT = 0xFFF2F4F8;
    static final int MUTED = 0xFFB8C0CC;

    static final int LOVED = 0xFFFF7FA5;
    static final int LIKED = 0xFF7BD88F;
    static final int DISLIKED = 0xFFE07A5F;
    static final int SLOT = 0xFF12151C;
    static final int WARNING = 0xFFFFC857;

    private NpcUiTheme() { }

    /** Divide un texto en líneas; las palabras más anchas que la línea se parten. */
    static List<String> wrap(Font font, String text, int maxWidth) {
        List<String> result = new ArrayList<>();
        for (String paragraph : text.split("\n", -1)) {
            String line = "";
            for (String word : paragraph.split(" ")) {
                String joined = line.isEmpty() ? word : line + " " + word;
                if (font.width(joined) <= maxWidth) {
                    line = joined;
                    continue;
                }
                if (!line.isEmpty()) {
                    result.add(line);
                }
                while (font.width(word) > maxWidth) {
                    String part = font.plainSubstrByWidth(word, maxWidth);
                    result.add(part);
                    word = word.substring(part.length());
                }
                line = word;
            }
            result.add(line);
        }
        return result;
    }

    /** Como wrap, pero con un máximo de líneas; si no cabe, la última termina en puntos. */
    static List<String> wrap(Font font, String text, int maxWidth, int maxLines) {
        List<String> lines = wrap(font, text, maxWidth);
        if (lines.size() <= maxLines) {
            return lines;
        }
        List<String> result = new ArrayList<>(lines.subList(0, maxLines));
        result.set(maxLines - 1, font.plainSubstrByWidth(lines.get(maxLines - 1), maxWidth - font.width("...")) + "...");
        return result;
    }

    /** Etiqueta de color alineada a la derecha. Devuelve el ancho que ocupa. */
    static int badge(GuiGraphics graphics, Font font, String text, int right, int y, int color) {
        int badgeWidth = badgeWidth(font, text);
        graphics.fill(right - badgeWidth, y, right, y + 11, color);
        graphics.drawString(font, text, right - badgeWidth + 3, y + 2, TEXT, false);
        return badgeWidth;
    }

    static int badgeWidth(Font font, String text) {
        return font.width(text) + 5;
    }

    /** Ítem dibujado a otro tamaño; 1 = 16 píxeles. */
    static void scaledItem(GuiGraphics graphics, ItemStack stack, int x, int y, float scale) {
        graphics.pose().pushPose();
        graphics.pose().translate(x, y, 0.0F);
        graphics.pose().scale(scale, scale, 1.0F);
        graphics.renderItem(stack, 0, 0);
        graphics.pose().popPose();
    }

    /** Cantidad corta para que quepa sobre un ítem: 1500 se ve como 1k. */
    static String compact(int amount) {
        return amount >= 1000 ? amount / 1000 + "k" : Integer.toString(amount);
    }

    /** Casilla de 18x18 para un ítem. */
    static void slot(GuiGraphics graphics, int x, int y, int borderColor) {
        graphics.fill(x, y, x + 18, y + 18, borderColor);
        graphics.fill(x + 1, y + 1, x + 17, y + 17, SLOT);
    }

    static void panel(GuiGraphics graphics, int x, int y, int width, int height) {
        graphics.fill(x, y, x + width, y + height, PANEL);
        graphics.fill(x, y, x + width, y + 2, ACCENT);
        graphics.fill(x, y + height - 1, x + width, y + height, BORDER);
        graphics.fill(x, y, x + 1, y + height, BORDER);
        graphics.fill(x + width - 1, y, x + width, y + height, BORDER);
    }

    static void section(GuiGraphics graphics, int x, int y, int width, int height) {
        graphics.fill(x, y, x + width, y + height, PANEL_INNER);
        graphics.fill(x, y, x + 2, y + height, ACCENT);
    }

    static void title(GuiGraphics graphics, Font font, Component title, int centerX, int y) {
        graphics.drawCenteredString(font, title, centerX, y, TEXT);
    }

    static void label(GuiGraphics graphics, Font font, String text, int x, int y) {
        graphics.drawString(font, text, x, y, MUTED, false);
    }

    static void widgets(GuiGraphics graphics, Iterable<Renderable> widgets, int mouseX, int mouseY, float partialTick) {
        for (Renderable widget : widgets) {
            widget.render(graphics, mouseX, mouseY, partialTick);
        }
    }
}

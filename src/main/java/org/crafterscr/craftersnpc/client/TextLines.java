package org.crafterscr.craftersnpc.client;

import net.minecraft.client.gui.Font;

import java.util.ArrayList;
import java.util.List;

/** Divide textos en líneas. */
public final class TextLines {
    private TextLines() {
    }

    /** Las palabras más anchas que la línea se parten. */
    public static List<String> wrap(Font font, String text, int maxWidth) {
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
}

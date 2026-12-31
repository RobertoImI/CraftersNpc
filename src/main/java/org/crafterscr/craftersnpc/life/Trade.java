package org.crafterscr.craftersnpc.life;

import java.text.Normalizer;
import java.util.Locale;

/** Oficios con frases propias. El oficio es texto libre, así que se reconoce por cómo empieza alguna de sus palabras. */
enum Trade {
    PESCADOR("pesc", "marin"), PANADERO("panad", "paste", "reposter"), HERRERO("herrer", "forj", "armer"), GRANJERO("granj", "agricul", "campes", "ganad", "jardin"),
    GUARDIA("guardi", "sold", "caballer", "vigil", "centin"), MINERO("miner"), VENDEDOR("vend", "comerc", "tender", "mercad"), COCINERO("cocin", "chef"),
    CARPINTERO("carpint", "len", "constru", "albanil"), MAESTRO("maestr", "profes", "bibliot", "escrib", "escrit"), CURANDERO("curand", "medic", "doctor", "sanad", "enferm", "boticar"),
    TABERNERO("tabern", "posad", "cantin");

    private final String[] starts;

    Trade(String... starts) {
        this.starts = starts;
    }

    /** Grupo de frases de ese oficio, o vacío si no se reconoce. */
    static String phrasesFor(String job) {
        String plain = Normalizer.normalize(job, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT);
        for (String word : plain.split("[^a-z]+")) {
            for (Trade trade : values()) {
                for (String start : trade.starts) {
                    if (word.startsWith(start)) {
                        return "oficio." + trade.name().toLowerCase(Locale.ROOT);
                    }
                }
            }
        }
        return "";
    }
}

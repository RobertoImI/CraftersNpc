package org.crafterscr.craftersnpc.life;

import java.util.List;

/**
 * Una frase y las que le responden bien. Así una pregunta recibe una respuesta que tiene que ver, y esa
 * respuesta puede tener a su vez las suyas.
 *
 * @param replies respuestas posibles, o vacío si vale cualquiera de su intención
 */
record Phrase(String text, Tone tone, List<Phrase> replies) {
    enum Tone {
        NEUTRAL(""), GOOD("bien"), HOSTILE("mal"), SAD("triste"), JOKE("broma");

        private final String id;

        Tone(String id) {
            this.id = id;
        }

        static Tone byId(String id) {
            for (Tone tone : values()) {
                if (tone.id.equals(id)) {
                    return tone;
                }
            }
            return NEUTRAL;
        }
    }

    static Phrase of(String text) {
        return new Phrase(text, Tone.NEUTRAL, List.of());
    }

    int count() {
        return 1 + replies.stream().mapToInt(Phrase::count).sum();
    }
}

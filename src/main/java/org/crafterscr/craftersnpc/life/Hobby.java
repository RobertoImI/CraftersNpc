package org.crafterscr.craftersnpc.life;

import java.util.Locale;

/** Gustos. Dos NPCs que comparten uno se llevan mejor y tienen de qué hablar. */
public enum Hobby {
    COMIDA("Comida", "comer bien"), MUSICA("Música", "la música"), PESCA("Pesca", "pescar"), JARDIN("Jardín", "cuidar plantas"),
    ANIMALES("Animales", "cuidar animales"), AVENTURAS("Aventuras", "explorar"), LIBROS("Libros", "leer"), CONSTRUIR("Construir", "construir"),
    NEGOCIOS("Negocios", "hacer negocios"), HISTORIAS("Historias", "oír historias");

    private final String displayName;
    private final String activity;

    Hobby(String displayName, String activity) {
        this.activity = activity;
        this.displayName = displayName;
    }

    public String displayName() {
        return displayName;
    }

    /** Cómo se dice en una frase: "me encanta ...". */
    String activity() {
        return activity;
    }

    /** Grupo de frases sobre este gusto. */
    String phrases() {
        return "gusto." + name().toLowerCase(Locale.ROOT);
    }
}

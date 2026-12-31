package org.crafterscr.craftersnpc.life;

import java.text.Normalizer;
import java.util.EnumSet;
import java.util.Locale;
import java.util.Set;

/** De qué trata una frase, según sus palabras. Sirve para que un tema lleve a otro parecido. */
enum Concept {
    FISH("peces", "pez", "peces", "pesc*", "pesq*", "salmon*", "cana", "carnada"),
    FOOD("comida", "pan", "sopa*", "comer", "comida", "comi", "hambre", "galleta*", "pastel*", "papa", "papas", "estofado*", "cocin*", "receta*", "cena", "miel", "zanahoria*", "melon"),
    RAIN("lluvia", "lluvia", "llover", "goteras", "mojad*", "empapa*", "trueno*", "rayo", "rayos", "tormenta*"),
    SLEEP("dormir", "dorm*", "durm*", "cama", "almohada", "sone", "madrug*", "despert*", "phantoms"),
    MONSTER("monstruos", "zombi*", "creeper*", "esqueleto*", "enderm*", "bruja*", "monstruo*", "criaturas", "piglins"),
    ANIMAL("animales", "gallina*", "gato*", "oveja*", "perro*", "caballo*", "vaca*", "zorro*", "conejo*", "cerdo*", "loro*", "rana*", "tortuga*", "terneros", "abejas", "animales", "ajolote*"),
    CAVE("cuevas", "cueva*", "mina", "minar", "murcielago*", "veta"),
    BOOK("libros", "libro*", "leer", "leyendo", "lei", "biblioteca"),
    BUILD("construir", "techo*", "ventana*", "puente*", "torre*", "construir", "madera", "piedra"),
    PLANT("plantas", "flor", "flores", "planta*", "girasol*", "rosas", "huerto*", "cultivo*", "calabaza*", "trigo", "semillas", "arbol*"),
    MONEY("negocios", "esmeralda*", "precio*", "vend*", "caro", "carisimo", "compra*", "trato", "regate*", "moneda*", "pagar"),
    MUSIC("música", "cancion*", "musica*", "cant*", "disco", "flauta", "tambor", "bailan", "bailar"),
    JOURNEY("viajes", "mapa*", "oceano", "montana*", "explorar", "viajar", "selva", "nether"),
    CLOTHES("ropa", "bota", "botas", "zapatos", "sombrero*", "ropa", "guantes", "abrigo");

    private final String noun;
    private final String[] words;

    Concept(String noun, String... words) {
        this.noun = noun;
        this.words = words;
    }

    /** Cómo se dice después de "hablando de...". */
    String noun() {
        return noun;
    }

    static Set<Concept> of(String text) {
        Set<Concept> found = EnumSet.noneOf(Concept.class);
        String plain = Normalizer.normalize(text, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT);
        for (String word : plain.split("[^a-z]+")) {
            for (Concept concept : values()) {
                for (String own : concept.words) {
                    if (own.endsWith("*") ? word.startsWith(own.substring(0, own.length() - 1)) : word.equals(own)) {
                        found.add(concept);
                    }
                }
            }
        }
        return found;
    }
}

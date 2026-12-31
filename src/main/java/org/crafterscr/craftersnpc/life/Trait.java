package org.crafterscr.craftersnpc.life;

/** Rasgos de carácter. Cambian qué prefiere decir un NPC, cómo reacciona y con quién se lleva bien. */
public enum Trait {
    CHEERFUL("Alegre", "Sonríe por todo y se ríe con las bromas"),
    GRUMPY("Gruñón", "Se queja y no aguanta bromas"),
    SHY("Tímido", "Habla poco y le cuesta presentarse"),
    GOSSIP("Chismoso", "Habla de los demás y riega las noticias"),
    JOKER("Bromista", "Hace chistes y molesta a sus amigos"),
    KIND("Amable", "Consuela, halaga y perdona"),
    BOASTFUL("Presumido", "Le gusta hablar de lo bien que lo hace"),
    HARDWORKING("Trabajador", "Habla mucho de su oficio");

    private final String displayName;
    private final String help;

    Trait(String displayName, String help) {
        this.displayName = displayName;
        this.help = help;
    }

    public String displayName() {
        return displayName;
    }

    public String help() {
        return help;
    }

    /** Cuánto congenian dos caracteres, de -2 a 2. Es igual en los dos sentidos. */
    static int affinity(Trait one, Trait other) {
        if (one == other) {
            return one == GRUMPY || one == BOASTFUL ? -1 : 1;
        }
        return oneWay(one, other) + oneWay(other, one);
    }

    private static int oneWay(Trait one, Trait other) {
        return switch (one) {
            case GRUMPY -> other == JOKER || other == BOASTFUL ? -2 : other == CHEERFUL ? -1 : other == HARDWORKING ? 1 : 0;
            case KIND -> other == SHY || other == GRUMPY || other == CHEERFUL ? 1 : 0;
            case JOKER -> other == CHEERFUL ? 2 : 0;
            case BOASTFUL -> other == HARDWORKING ? -1 : 0;
            case GOSSIP -> other == SHY ? -1 : 0;
            default -> 0;
        };
    }
}

package org.crafterscr.craftersnpc.friendship;

/** Niveles de amistad entre un jugador y un NPC, de menor a mayor. */
public enum FriendshipLevel {
    STRANGER("Desconocido", 0xFFB8C0CC),
    ACQUAINTANCE("Conocido", 0xFF7FC8F8),
    FRIEND("Amigo", 0xFF7BD88F),
    BEST_FRIEND("Mejor amigo", 0xFFFF7FA5);

    /** Niveles que se alcanzan con puntos; Desconocido es el punto de partida. */
    public static final int REACHABLE = 3;

    private final String displayName;
    private final int color;

    FriendshipLevel(String displayName, int color) {
        this.displayName = displayName;
        this.color = color;
    }

    public String displayName() {
        return displayName;
    }

    public int color() {
        return color;
    }

    public static FriendshipLevel byNumber(int number) {
        return values()[Math.max(0, Math.min(REACHABLE, number))];
    }
}

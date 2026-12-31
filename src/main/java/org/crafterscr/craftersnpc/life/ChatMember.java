package org.crafterscr.craftersnpc.life;

import java.util.UUID;

/**
 * Un NPC dentro de una charla, sin depender de la entidad.
 *
 * @param plan lo siguiente de su rutina ("comer algo"), o vacío
 * @param hurried si va de camino a otra cosa: solo saluda y sigue
 * @param free si está en su tiempo libre y puede irse a pasear
 * @param recent lo último que dijo, para no repetirse
 */
record ChatMember(UUID id, String name, NpcLife life, String plan, boolean hurried, boolean free, RecentPhrases recent) {
    boolean has(Trait trait) {
        return life.traits().contains(trait);
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof ChatMember member && member.id.equals(id);
    }

    @Override
    public int hashCode() {
        return id.hashCode();
    }
}

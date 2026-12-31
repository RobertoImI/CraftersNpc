package org.crafterscr.craftersnpc.life;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

/** Lo que una charla necesita saber del mundo. */
interface ChatWorld {
    enum Sky {
        CLEAR("contar.despejado"), NIGHT("contar.noche"), RAIN("contar.lluvia"), STORM("contar.tormenta"), SNOW("contar.nieve"), HOT("contar.calor");

        private final String phrases;

        Sky(String phrases) {
            this.phrases = phrases;
        }

        String phrases() {
            return phrases;
        }
    }

    /** Alguien de quien se puede hablar. */
    record Acquaintance(UUID id, String name) {
    }

    /** Algo que se comenta de otros dos. @param love si es de amor; si no, de una pelea */
    record Rumor(Acquaintance person, Acquaintance other, boolean love) {
    }

    Relation relation(UUID one, UUID other);

    /** Con quién es pareja, o null. */
    UUID partnerOf(UUID npc);

    /** Quién le gusta o con quién es pareja, o null. */
    Acquaintance loveOf(UUID npc);

    /** Lo que sabe de dos conocidos que no están en la charla, o null. */
    Rumor rumorFor(UUID speaker, Collection<UUID> except);

    Sky sky();

    /** Hora del día en minutos desde la medianoche. */
    int minute();

    long day();

    /** NPCs que este ya conoce, sin contar a los que están en la charla. */
    List<Acquaintance> acquaintances(UUID npc, Collection<UUID> except);

    /** Una noticia que sabe quien habla y no quien escucha, o null. */
    LifeNews newsFor(UUID speaker, UUID listener);
}

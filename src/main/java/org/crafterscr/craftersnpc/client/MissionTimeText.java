package org.crafterscr.craftersnpc.client;

import org.crafterscr.craftersnpc.mission.MissionCard;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Textos de las reglas de una misión: reloj, espera y qué pasa al morir. */
public final class MissionTimeText {
    /** Desde aquí el reloj se ve en rojo. */
    private static final int URGENT_SECONDS = 60;

    private MissionTimeText() {
    }

    public static boolean isUrgent(MissionCard card) {
        return card.isTimed() && card.timing().remainingSeconds() <= URGENT_SECONDS;
    }

    /** Reloj: "4:32", o "1:04:32" si pasa de una hora. */
    public static String clock(int seconds) {
        return seconds >= 3600 ? String.format(Locale.ROOT, "%d:%02d:%02d", seconds / 3600, seconds / 60 % 60, seconds % 60)
                : String.format(Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60);
    }

    /** Espera larga: "2 d 3 h", "5 h 10 min" o "8 min". */
    public static String duration(long seconds) {
        long minutes = Math.max(1L, (seconds + 59L) / 60L);
        if (minutes >= 1440L) {
            return minutes / 1440L + " d" + (minutes / 60L % 24L > 0L ? " " + minutes / 60L % 24L + " h" : "");
        }
        return minutes >= 60L ? minutes / 60L + " h" + (minutes % 60L > 0L ? " " + minutes % 60L + " min" : "") : minutes + " min";
    }

    /** Lo que el jugador debe saber, en una línea, o vacío. */
    public static String summary(MissionCard card) {
        List<String> parts = new ArrayList<>();
        MissionCard.Timing timing = card.timing();
        if (card.state() == MissionCard.State.OFFERED && timing.limitMinutes() > 0) {
            parts.add("Tienes " + duration(timing.limitMinutes() * 60L));
        } else if (card.isTimed()) {
            parts.add("Quedan " + clock(timing.remainingSeconds()));
        }
        if (timing.failOnDeath() && (card.state() == MissionCard.State.OFFERED || card.state() == MissionCard.State.ACTIVE)) {
            parts.add("fallas si mueres");
        }
        if (card.state() == MissionCard.State.COMPLETED && timing.waitSeconds() >= 0L) {
            parts.add(timing.waitSeconds() == 0L ? "Ya la puedes repetir" : "Podrás repetirla en " + duration(timing.waitSeconds()));
        }
        String text = String.join(", ", parts);
        return text.isEmpty() ? "" : text.substring(0, 1).toUpperCase(Locale.ROOT) + text.substring(1);
    }
}

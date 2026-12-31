package org.crafterscr.craftersnpc.mission;

import org.crafterscr.craftersnpc.friendship.FriendshipLevel;

import net.minecraft.nbt.CompoundTag;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;
import java.util.Locale;

/** Reglas opcionales de una misión. Sin tocar nada se hace una sola vez, sin requisitos ni tiempo. */
public final class MissionRules {
    public static final int MAX_WAIT = 9999;
    public static final int MAX_MINUTES = 1440;
    /** La misión no vuelve a ofrecerse nunca. */
    public static final long NEVER = Long.MAX_VALUE;

    public enum Repeat {
        ONCE("Una sola vez", "No se vuelve a ofrecer al terminarla."),
        DAILY("Cada día", "Vuelve a medianoche, hora del servidor."),
        WEEKLY("Cada semana", "Vuelve el lunes a medianoche, hora del servidor."),
        INTERVAL("Cada cierto tiempo", "Tiempo real desde que la termina.");

        private final String displayName;
        private final String help;

        Repeat(String displayName, String help) {
            this.displayName = displayName;
            this.help = help;
        }

        public String displayName() {
            return displayName;
        }

        public String help() {
            return help;
        }
    }

    public enum WaitUnit {
        MINUTES("minutos", 60_000L), HOURS("horas", 3_600_000L), DAYS("días", 86_400_000L);

        private final String displayName;
        private final long millis;

        WaitUnit(String displayName, long millis) {
            this.displayName = displayName;
            this.millis = millis;
        }

        public String displayName() {
            return displayName;
        }
    }

    private Repeat repeat = Repeat.ONCE;
    private int wait = 24;
    private WaitUnit waitUnit = WaitUnit.HOURS;
    private int requiredMission;
    private int requiredLevel;
    private int timeLimit;
    private boolean failOnDeath;

    public Repeat repeat() {
        return repeat;
    }

    public void setRepeat(Repeat repeat) {
        this.repeat = repeat;
    }

    public int waitAmount() {
        return wait;
    }

    public void setWaitAmount(int amount) {
        wait = Math.max(1, Math.min(MAX_WAIT, amount));
    }

    public WaitUnit waitUnit() {
        return waitUnit;
    }

    public void setWaitUnit(WaitUnit unit) {
        waitUnit = unit;
    }

    /** Misión que hay que haber terminado antes, o 0. */
    public int requiredMission() {
        return requiredMission;
    }

    public void setRequiredMission(int missionId) {
        requiredMission = Math.max(0, missionId);
    }

    /** Amistad mínima con quien la da. */
    public FriendshipLevel requiredLevel() {
        return FriendshipLevel.byNumber(requiredLevel);
    }

    public void setRequiredLevel(FriendshipLevel level) {
        requiredLevel = level.ordinal();
    }

    /** Minutos para completarla, o 0 si no hay límite. */
    public int timeLimit() {
        return timeLimit;
    }

    public void setTimeLimit(int minutes) {
        timeLimit = Math.max(0, Math.min(MAX_MINUTES, minutes));
    }

    public boolean failsOnDeath() {
        return failOnDeath;
    }

    public void setFailOnDeath(boolean failOnDeath) {
        this.failOnDeath = failOnDeath;
    }

    /**
     * Cuándo se puede volver a hacer.
     *
     * @param completedAt momento en que se terminó, en milisegundos reales
     * @param zone hora del servidor
     */
    public long availableAt(long completedAt, ZoneId zone) {
        LocalDate day = Instant.ofEpochMilli(completedAt).atZone(zone).toLocalDate();
        return switch (repeat) {
            case ONCE -> NEVER;
            case DAILY -> day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli();
            case WEEKLY -> day.with(TemporalAdjusters.next(DayOfWeek.MONDAY)).atStartOfDay(zone).toInstant().toEpochMilli();
            case INTERVAL -> completedAt + wait * waitUnit.millis;
        };
    }

    CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putString("Repeat", repeat.name());
        tag.putInt("Wait", wait);
        tag.putString("WaitUnit", waitUnit.name());
        tag.putInt("RequiredMission", requiredMission);
        tag.putInt("RequiredLevel", requiredLevel);
        tag.putInt("TimeLimit", timeLimit);
        tag.putBoolean("FailOnDeath", failOnDeath);
        return tag;
    }

    /** Las misiones guardadas antes de existir las reglas quedan como estaban: una sola vez. */
    static MissionRules load(CompoundTag tag) {
        MissionRules rules = new MissionRules();
        if (!tag.contains("Repeat")) {
            return rules;
        }
        rules.repeat = byName(Repeat.values(), tag.getString("Repeat"), Repeat.ONCE);
        rules.setWaitAmount(tag.getInt("Wait"));
        rules.waitUnit = byName(WaitUnit.values(), tag.getString("WaitUnit"), WaitUnit.HOURS);
        rules.setRequiredMission(tag.getInt("RequiredMission"));
        rules.requiredLevel = FriendshipLevel.byNumber(tag.getInt("RequiredLevel")).ordinal();
        rules.setTimeLimit(tag.getInt("TimeLimit"));
        rules.failOnDeath = tag.getBoolean("FailOnDeath");
        return rules;
    }

    private static <T extends Enum<T>> T byName(T[] values, String name, T fallback) {
        for (T value : values) {
            if (value.name().equals(name.toUpperCase(Locale.ROOT))) {
                return value;
            }
        }
        return fallback;
    }
}

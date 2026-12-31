package org.crafterscr.craftersnpc.life;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/** El día de un NPC: a qué hora, dónde y qué hace. Cada momento dura hasta que empieza el siguiente. */
public final class Routine {
    public static final int MAX_MOMENTS = 16;
    public static final int DAY_MINUTES = 24 * 60;
    public static final int STEP_MINUTES = 30;

    public enum Kind {
        WORK("Trabajar", "Se mueve por el lugar y usa lo que lleva en la mano", "trabajar un rato"),
        STAY("Quedarse", "Se queda tranquilo en el lugar", "hacer unas cosas"),
        EAT("Comer", "Come lo que le pongas en la mano", "comer algo"),
        STROLL("Pasear", "Camina por el lugar y mira alrededor", "dar un paseo"),
        FREE("Tiempo libre", "Decide solo: pasea o busca a alguien para conversar", "descansar un poco"),
        SLEEP("Dormir", "Se acuesta si hay una cama libre en el lugar", "acostarme"),
        ROUTE("Seguir una ruta", "Usa una ruta ya grabada", "hacer mi recorrido");

        private final String displayName;
        private final String help;
        private final String plan;

        Kind(String displayName, String help, String plan) {
            this.displayName = displayName;
            this.help = help;
            this.plan = plan;
        }

        public String displayName() {
            return displayName;
        }

        public String help() {
            return help;
        }

        /** Cómo lo dice en una charla: "Luego voy a ...". */
        String plan() {
            return plan;
        }

        public boolean usesPlace() {
            return this != ROUTE;
        }

        /** Sin lugar, pasea por donde esté. */
        public boolean needsPlace() {
            return usesPlace() && this != FREE;
        }

        public boolean usesItem() {
            return this == WORK || this == STAY || this == EAT;
        }

        public boolean usesEmote() {
            return this == WORK || this == STAY || this == EAT || this == SLEEP;
        }

        private static Kind byName(String name) {
            for (Kind kind : values()) {
                if (kind.name().equals(name)) {
                    return kind;
                }
            }
            return STAY;
        }
    }

    /**
     * @param minute hora de inicio, en minutos desde la medianoche
     * @param placeId lugar guardado, o 0
     * @param routeId ruta grabada, solo si la actividad es seguir una ruta
     * @param item id del objeto que lleva en la mano, o vacío
     * @param emote animación del addon, o vacío
     */
    public record Moment(int minute, Kind kind, int placeId, String routeId, String item, String emote) {
        public Moment {
            minute = Math.floorMod(minute, DAY_MINUTES);
        }

        public Moment withMinute(int value) {
            return new Moment(value, kind, placeId, routeId, item, emote);
        }

        /** Quita lo que la nueva actividad no usa. */
        public Moment withKind(Kind value) {
            return new Moment(minute, value, value.usesPlace() ? placeId : 0, value == Kind.ROUTE ? routeId : "", value.usesItem() ? item : "", value.usesEmote() ? emote : "");
        }

        public Moment withPlace(int value) {
            return new Moment(minute, kind, value, routeId, item, emote);
        }

        public Moment withRoute(String value) {
            return new Moment(minute, kind, placeId, value, item, emote);
        }

        public Moment withItem(String value) {
            return new Moment(minute, kind, placeId, routeId, value, emote);
        }

        public Moment withEmote(String value) {
            return new Moment(minute, kind, placeId, routeId, item, value);
        }

        /** Lo que falta por elegir, o vacío. */
        public String problem() {
            if (kind.needsPlace() && placeId == 0) {
                return "elige el lugar";
            }
            return kind == Kind.ROUTE && routeId.isBlank() ? "elige la ruta" : "";
        }

        private CompoundTag save() {
            CompoundTag tag = new CompoundTag();
            tag.putInt("Minute", minute);
            tag.putString("Kind", kind.name());
            tag.putInt("Place", placeId);
            tag.putString("Route", routeId);
            tag.putString("Item", item);
            tag.putString("Emote", emote);
            return tag;
        }

        private static Moment load(CompoundTag tag) {
            return new Moment(tag.getInt("Minute"), Kind.byName(tag.getString("Kind")), tag.getInt("Place"),
                    limit(tag.getString("Route")).toLowerCase(Locale.ROOT), limit(tag.getString("Item")), limit(tag.getString("Emote")));
        }

        private static String limit(String text) {
            return text.length() > 256 ? text.substring(0, 256) : text;
        }
    }

    private boolean enabled;
    private final List<Moment> moments = new ArrayList<>();

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public boolean isEmpty() {
        return moments.isEmpty();
    }

    /** En orden de hora. */
    public List<Moment> moments() {
        return List.copyOf(moments);
    }

    /** Devuelve false si ya no caben o si ya hay uno a esa hora. */
    public boolean add(Moment moment) {
        if (moments.size() >= MAX_MOMENTS || moments.stream().anyMatch(other -> other.minute() == moment.minute())) {
            return false;
        }
        moments.add(moment);
        moments.sort(Comparator.comparingInt(Moment::minute));
        return true;
    }

    public void remove(Moment moment) {
        moments.remove(moment);
    }

    /** Cambia uno por otro. Devuelve false, sin cambiar nada, si la nueva hora ya está ocupada. */
    public boolean replace(Moment old, Moment changed) {
        moments.remove(old);
        if (add(changed)) {
            return true;
        }
        add(old);
        return false;
    }

    /** Lo que toca a esa hora, o null si no hay nada. Antes del primer momento sigue el último del día anterior. */
    public Moment at(int minute) {
        Moment current = null;
        for (Moment moment : moments) {
            if (moment.minute() <= minute) {
                current = moment;
            }
        }
        return current == null && !moments.isEmpty() ? moments.get(moments.size() - 1) : current;
    }

    /** Lo que sigue después, o null si solo hay uno. */
    public Moment after(Moment moment) {
        int index = moments.indexOf(moment);
        return moments.size() < 2 || index < 0 ? null : moments.get((index + 1) % moments.size());
    }

    /** Minutos que dura, hasta el siguiente. */
    public int duration(Moment moment) {
        Moment next = after(moment);
        return next == null ? DAY_MINUTES : Math.floorMod(next.minute() - moment.minute(), DAY_MINUTES);
    }

    /** Primer problema por resolver, o vacío. */
    public String problem() {
        for (Moment moment : moments) {
            if (!moment.problem().isEmpty()) {
                return clock(moment.minute()) + ": " + moment.problem() + ".";
            }
        }
        return "";
    }

    /** Hora del reloj: en Minecraft el tick 0 son las 6 de la mañana. */
    public static int minuteOf(long dayTime) {
        return (int) Math.floorMod(Math.floorMod(dayTime, 24000L) * DAY_MINUTES / 24000L + 6 * 60, (long) DAY_MINUTES);
    }

    /** "8:30 am". */
    public static String clock(int minute) {
        int hour = minute / 60;
        int shown = hour % 12 == 0 ? 12 : hour % 12;
        return shown + ":" + String.format(Locale.ROOT, "%02d", minute % 60) + (hour < 12 ? " am" : " pm");
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putBoolean("Enabled", enabled);
        ListTag list = new ListTag();
        moments.forEach(moment -> list.add(moment.save()));
        tag.put("Moments", list);
        return tag;
    }

    public static Routine load(CompoundTag tag) {
        Routine routine = new Routine();
        routine.enabled = tag.getBoolean("Enabled");
        for (Tag value : tag.getList("Moments", Tag.TAG_COMPOUND)) {
            routine.add(Moment.load((CompoundTag) value));
        }
        return routine;
    }
}

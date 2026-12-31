package org.crafterscr.craftersnpc.mission;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.IntPredicate;

/** Misiones de un jugador: las que tiene en curso, con su avance, y las que ya terminó. */
public final class PlayerMissions {
    /** Misiones que caben fijadas en la pantalla sin estorbar. */
    public static final int MAX_PINNED = 3;

    /** Avance de una misión, guardado por id de objetivo para que sobreviva a los cambios del editor. */
    public static final class Progress {
        private final int missionId;
        private final Map<Integer, Integer> counts = new HashMap<>();
        private final Set<Integer> packagesGiven = new HashSet<>();
        /** Lo que llevaba encima la última vez, para avisar solo cuando cambia. No se guarda. */
        private final Map<Integer, Integer> lastCarried = new HashMap<>();

        /** Ticks jugados desde que la aceptó; no corre si se desconecta. */
        private int elapsedTicks;

        private Progress(int missionId) {
            this.missionId = missionId;
        }

        public int missionId() {
            return missionId;
        }

        public int count(MissionObjective objective) {
            return Math.min(objective.required(), counts.getOrDefault(objective.id(), 0));
        }

        public boolean isDone(MissionObjective objective) {
            return count(objective) >= objective.required();
        }

        void addTime(int ticks) {
            elapsedTicks += ticks;
        }

        /** Segundos que faltan, sin bajar de 0. Solo tiene sentido si la misión tiene tiempo límite. */
        int remainingSeconds(MissionRules rules) {
            return Math.max(0, (rules.timeLimit() * 60 * 20 - elapsedTicks + 19) / 20);
        }

        void add(MissionObjective objective, int amount) {
            counts.put(objective.id(), Math.min(objective.required(), count(objective) + amount));
        }

        /** Recuerda cuánto lleva ahora y devuelve cuánto llevaba antes, o -1 si es la primera vez. */
        int updateCarried(MissionObjective objective, int carried) {
            Integer previous = lastCarried.put(objective.id(), carried);
            return previous == null ? -1 : previous;
        }

        /** Devuelve true solo la primera vez. */
        boolean markPackageGiven(MissionObjective objective) {
            return packagesGiven.add(objective.id());
        }

        boolean wasPackageGiven(MissionObjective objective) {
            return packagesGiven.contains(objective.id());
        }

        /** Índice del primer paso sin terminar. Igual al total de pasos si ya hizo todo. */
        public int currentStep(Mission mission) {
            List<List<MissionObjective>> steps = mission.steps();
            for (int index = 0; index < steps.size(); index++) {
                if (!steps.get(index).stream().allMatch(this::isDone)) {
                    return index;
                }
            }
            return steps.size();
        }

        /** Objetivos del paso actual. Vacío si ya hizo todo. */
        public List<MissionObjective> currentObjectives(Mission mission) {
            List<List<MissionObjective>> steps = mission.steps();
            int step = currentStep(mission);
            return step < steps.size() ? steps.get(step) : List.of();
        }
    }

    private final Map<Integer, Progress> active = new LinkedHashMap<>();
    private final Map<Integer, Integer> completed = new LinkedHashMap<>();
    /** Momento real en que terminó cada una por última vez. */
    private final Map<Integer, Long> completedAt = new HashMap<>();
    private final Set<Integer> pinned = new LinkedHashSet<>();
    /** Amistad ganada lejos de quien dio la misión, por id de misión. Se suma al volver a hablarle. */
    private final Map<Integer, Integer> pendingFriendship = new LinkedHashMap<>();

    public Collection<Progress> active() {
        return active.values();
    }

    public Progress progress(int missionId) {
        return active.get(missionId);
    }

    public boolean isActive(int missionId) {
        return active.containsKey(missionId);
    }

    public boolean isCompleted(int missionId) {
        return completed.containsKey(missionId);
    }

    /** 0 si se terminó antes de que se guardara la fecha. */
    public long completedAt(int missionId) {
        return completedAt.getOrDefault(missionId, 0L);
    }

    public Set<Integer> completed() {
        return completed.keySet();
    }

    /** Las que se ven en la pantalla, en el orden en que se fijaron. */
    public Set<Integer> pinned() {
        return pinned;
    }

    /** Devuelve false si ya hay demasiadas fijadas. */
    boolean pin(int missionId) {
        if (!active.containsKey(missionId) || pinned.size() >= MAX_PINNED && !pinned.contains(missionId)) {
            return false;
        }
        pinned.add(missionId);
        return true;
    }

    void unpin(int missionId) {
        pinned.remove(missionId);
    }

    /** Quita las que ya no existen, para que no ocupen sitio. */
    void removeMissing(IntPredicate exists) {
        active.keySet().removeIf(id -> !exists.test(id));
        pinned.retainAll(active.keySet());
    }

    /** Al empezarla se fija sola si hay espacio. */
    Progress start(int missionId) {
        Progress progress = new Progress(missionId);
        active.put(missionId, progress);
        pin(missionId);
        return progress;
    }

    Map<Integer, Integer> pendingFriendship() {
        return pendingFriendship;
    }

    void abandon(int missionId) {
        unpin(missionId);
        active.remove(missionId);
    }

    void complete(int missionId, long now) {
        unpin(missionId);
        active.remove(missionId);
        completed.merge(missionId, 1, Integer::sum);
        completedAt.put(missionId, now);
    }

    /** Olvida una misión, para poder hacerla otra vez. */
    boolean reset(int missionId) {
        unpin(missionId);
        completedAt.remove(missionId);
        boolean wasActive = active.remove(missionId) != null;
        return completed.remove(missionId) != null || wasActive;
    }

    boolean isEmpty() {
        return active.isEmpty() && completed.isEmpty() && pendingFriendship.isEmpty();
    }

    CompoundTag save() {
        ListTag activeTag = new ListTag();
        for (Progress progress : active.values()) {
            CompoundTag tag = new CompoundTag();
            tag.putInt("Mission", progress.missionId);
            ListTag counts = new ListTag();
            progress.counts.forEach((objective, count) -> counts.add(pair(objective, count)));
            tag.put("Counts", counts);
            ListTag packages = new ListTag();
            progress.packagesGiven.forEach(objective -> packages.add(pair(objective, 1)));
            tag.put("Packages", packages);
            tag.putInt("Elapsed", progress.elapsedTicks);
            activeTag.add(tag);
        }
        ListTag completedTag = new ListTag();
        completed.forEach((mission, times) -> {
            CompoundTag entry = pair(mission, times);
            entry.putLong("At", completedAt(mission));
            completedTag.add(entry);
        });
        CompoundTag tag = new CompoundTag();
        tag.put("Active", activeTag);
        tag.put("Completed", completedTag);
        ListTag pinnedTag = new ListTag();
        pinned.forEach(mission -> pinnedTag.add(pair(mission, 1)));
        tag.put("Pinned", pinnedTag);
        ListTag friendshipTag = new ListTag();
        pendingFriendship.forEach((mission, points) -> friendshipTag.add(pair(mission, points)));
        tag.put("PendingFriendship", friendshipTag);
        return tag;
    }

    static PlayerMissions load(CompoundTag tag) {
        PlayerMissions missions = new PlayerMissions();
        for (Tag value : tag.getList("Active", Tag.TAG_COMPOUND)) {
            CompoundTag progressTag = (CompoundTag) value;
            Progress progress = missions.start(progressTag.getInt("Mission"));
            progress.elapsedTicks = progressTag.getInt("Elapsed");
            for (Tag count : progressTag.getList("Counts", Tag.TAG_COMPOUND)) {
                progress.counts.put(((CompoundTag) count).getInt("Id"), ((CompoundTag) count).getInt("Value"));
            }
            for (Tag given : progressTag.getList("Packages", Tag.TAG_COMPOUND)) {
                progress.packagesGiven.add(((CompoundTag) given).getInt("Id"));
            }
        }
        /* Los mundos guardados antes de poder fijarlas conservan las primeras que fijó start. */
        if (tag.contains("Pinned")) {
            missions.pinned.clear();
            for (Tag value : tag.getList("Pinned", Tag.TAG_COMPOUND)) {
                missions.pin(((CompoundTag) value).getInt("Id"));
            }
        }
        for (Tag value : tag.getList("Completed", Tag.TAG_COMPOUND)) {
            missions.completed.put(((CompoundTag) value).getInt("Id"), ((CompoundTag) value).getInt("Value"));
            missions.completedAt.put(((CompoundTag) value).getInt("Id"), ((CompoundTag) value).getLong("At"));
        }
        for (Tag value : tag.getList("PendingFriendship", Tag.TAG_COMPOUND)) {
            missions.pendingFriendship.put(((CompoundTag) value).getInt("Id"), ((CompoundTag) value).getInt("Value"));
        }
        return missions;
    }

    private static CompoundTag pair(int id, int value) {
        CompoundTag tag = new CompoundTag();
        tag.putInt("Id", id);
        tag.putInt("Value", value);
        return tag;
    }
}

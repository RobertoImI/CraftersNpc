package org.crafterscr.craftersnpc.mission;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/** Misiones y lugares del mundo. No pertenecen a ningún NPC, así no se pierden si se borra uno. */
public final class MissionStorage extends SavedData {
    public static final int MAX_MISSIONS = 500;
    public static final int MAX_PLACES = 500;
    private static final String DATA_NAME = "craftersnpc_missions";

    private final Map<Integer, Mission> missions = new LinkedHashMap<>();
    private final Map<Integer, MissionPlace> places = new LinkedHashMap<>();
    /** Dónde se vio por última vez a cada NPC de una misión, para indicar la distancia aunque esté lejos. */
    private final Map<String, MissionPlace> lastSeen = new HashMap<>();
    /** Los números no se reutilizan: el progreso de los jugadores apunta a ellos. */
    private int nextId = 1;

    public static MissionStorage get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(MissionStorage::new, MissionStorage::load), DATA_NAME);
    }

    public Collection<Mission> missions() {
        return missions.values();
    }

    /** Devuelve null si no existe. */
    public Mission mission(int id) {
        return missions.get(id);
    }

    /** Guarda una misión. Con id 0 crea una nueva. Devuelve false si no se puede. */
    public boolean putMission(Mission mission) {
        if (mission.id() == 0) {
            if (missions.size() >= MAX_MISSIONS) {
                return false;
            }
            mission.setId(nextId++);
        } else if (!missions.containsKey(mission.id())) {
            return false;
        }
        missions.put(mission.id(), mission);
        setDirty();
        return true;
    }

    public boolean removeMission(int id) {
        setDirty();
        return missions.remove(id) != null;
    }

    public Collection<MissionPlace> places() {
        return places.values();
    }

    /** Devuelve null si no existe. */
    public MissionPlace place(int id) {
        return places.get(id);
    }

    public String placeName(int id) {
        MissionPlace place = places.get(id);
        return place == null ? "" : place.name();
    }

    public boolean putPlace(MissionPlace place) {
        if (place.id() <= 0 || !places.containsKey(place.id()) && places.size() >= MAX_PLACES) {
            return false;
        }
        places.put(place.id(), place);
        setDirty();
        return true;
    }

    public void removePlace(int id) {
        places.remove(id);
        setDirty();
    }

    void rememberNpc(String npcId, String dimension, int x, int y, int z) {
        MissionPlace spot = new MissionPlace(0, "", dimension, x, y, z, 1, false);
        if (!spot.equals(lastSeen.put(npcId.toLowerCase(Locale.ROOT), spot))) {
            setDirty();
        }
    }

    /** Devuelve null si nunca se vio. */
    MissionPlace lastSeen(String npcId) {
        return lastSeen.get(npcId.toLowerCase(Locale.ROOT));
    }

    /** Un NPC cambió de ID: las misiones lo siguen. */
    public void renameNpc(String previousId, String newId) {
        for (Mission mission : missions.values()) {
            if (mission.renameNpc(previousId, newId)) {
                setDirty();
            }
        }
    }

    public static MissionStorage load(CompoundTag tag, HolderLookup.Provider registries) {
        MissionStorage storage = new MissionStorage();
        storage.nextId = Math.max(1, tag.getInt("NextId"));
        for (Tag value : tag.getList("Missions", Tag.TAG_COMPOUND)) {
            Mission mission = Mission.load((CompoundTag) value, registries);
            storage.missions.put(mission.id(), mission);
            storage.nextId = Math.max(storage.nextId, mission.id() + 1);
        }
        for (Tag value : tag.getList("Places", Tag.TAG_COMPOUND)) {
            MissionPlace place = MissionPlace.load((CompoundTag) value);
            storage.places.put(place.id(), place);
        }
        CompoundTag seen = tag.getCompound("LastSeen");
        for (String npcId : seen.getAllKeys()) {
            storage.lastSeen.put(npcId, MissionPlace.load(seen.getCompound(npcId)));
        }
        return storage;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        tag.putInt("NextId", nextId);
        ListTag missionsTag = new ListTag();
        missions.values().forEach(mission -> missionsTag.add(mission.save(registries)));
        tag.put("Missions", missionsTag);
        ListTag placesTag = new ListTag();
        places.values().forEach(place -> placesTag.add(place.save()));
        tag.put("Places", placesTag);
        CompoundTag seen = new CompoundTag();
        lastSeen.forEach((npcId, place) -> seen.put(npcId, place.save()));
        tag.put("LastSeen", seen);
        return tag;
    }
}

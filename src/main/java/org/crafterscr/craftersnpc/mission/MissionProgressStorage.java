package org.crafterscr.craftersnpc.mission;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Progreso de misiones de todos los jugadores. Se guarda con el mundo, aunque mueran o se desconecten. */
public final class MissionProgressStorage extends SavedData {
    private static final String DATA_NAME = "craftersnpc_mission_progress";
    private static final PlayerMissions NONE = new PlayerMissions();

    private final Map<UUID, PlayerMissions> players = new HashMap<>();

    public static MissionProgressStorage get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(MissionProgressStorage::new, MissionProgressStorage::load), DATA_NAME);
    }

    /** Solo para leer. */
    public PlayerMissions of(UUID player) {
        return players.getOrDefault(player, NONE);
    }

    /** Para cambiar algo: marca los datos para guardarse. */
    PlayerMissions edit(UUID player) {
        setDirty();
        return players.computeIfAbsent(player, ignored -> new PlayerMissions());
    }

    public static MissionProgressStorage load(CompoundTag tag, HolderLookup.Provider registries) {
        MissionProgressStorage storage = new MissionProgressStorage();
        for (Tag value : tag.getList("Players", Tag.TAG_COMPOUND)) {
            CompoundTag playerTag = (CompoundTag) value;
            if (playerTag.hasUUID("Player")) {
                storage.players.put(playerTag.getUUID("Player"), PlayerMissions.load(playerTag));
            }
        }
        return storage;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        players.forEach((uuid, missions) -> {
            if (!missions.isEmpty()) {
                CompoundTag playerTag = missions.save();
                playerTag.putUUID("Player", uuid);
                list.add(playerTag);
            }
        });
        tag.put("Players", list);
        return tag;
    }
}

package org.crafterscr.craftersnpc.entity;

import org.crafterscr.craftersnpc.CraftersNpc;
import org.crafterscr.craftersnpc.life.LifeStorage;
import org.crafterscr.craftersnpc.mission.MissionStorage;
import org.crafterscr.craftersnpc.storage.NpcIdStorage;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

public final class NpcRegistry {
    private static final Map<String, UUID> NPC_BY_ID = new HashMap<>();
    private static final Map<UUID, String> ID_BY_NPC = new HashMap<>();

    private NpcRegistry() {
    }

    public static void track(CnpcEntity npc) {
        if (npc.getNpcId().isBlank()) {
            return;
        }
        UUID uuid = npc.getUUID();
        String normalizedId = normalize(npc.getNpcId());

        String previousId = ID_BY_NPC.put(uuid, normalizedId);
        if (previousId != null && !previousId.equals(normalizedId)) {
            NPC_BY_ID.remove(previousId, uuid);
        }

        UUID previousUuid = NPC_BY_ID.put(normalizedId, uuid);
        if (previousUuid != null && !previousUuid.equals(uuid)) {
            ID_BY_NPC.remove(previousUuid, normalizedId);
        }

        claimPersistentId(npc, normalizedId);
    }

    public static void updateNpcId(CnpcEntity npc, String previousNpcId, String newNpcId) {
        UUID uuid = npc.getUUID();

        if (previousNpcId != null && !previousNpcId.isBlank()) {
            String normalizedPrevious = normalize(previousNpcId);
            NPC_BY_ID.remove(normalizedPrevious, uuid);
            ID_BY_NPC.remove(uuid, normalizedPrevious);
        }

        if (newNpcId != null && !newNpcId.isBlank()) {
            String normalizedNew = normalize(newNpcId);
            ID_BY_NPC.put(uuid, normalizedNew);
            UUID previousUuid = NPC_BY_ID.put(normalizedNew, uuid);
            if (previousUuid != null && !previousUuid.equals(uuid)) {
                ID_BY_NPC.remove(previousUuid, normalizedNew);
            }
        }

        /*
         * El índice persistente solo cambia para NPCs que ya están en el mundo.
         * Durante la carga o creación lo registra track(), así una entidad que
         * nunca llega a añadirse no deja su ID reservado.
         */
        if (npc.isAddedToLevel() && !normalize(previousNpcId).equals(normalize(newNpcId))) {
            releasePersistentId(npc, previousNpcId);
            if (newNpcId != null && !newNpcId.isBlank()) {
                claimPersistentId(npc, newNpcId);
                if (previousNpcId != null && !previousNpcId.isBlank() && npc.level() instanceof ServerLevel serverLevel) {
                    MissionStorage.get(serverLevel.getServer()).renameNpc(previousNpcId, newNpcId);
                }
            }
        }
    }

    /** Libera el ID cuando el NPC se elimina de verdad, no cuando se descarga su chunk. */
    public static void releaseOnDestroy(CnpcEntity npc) {
        releasePersistentId(npc, npc.getNpcId());
        if (npc.level() instanceof ServerLevel serverLevel) {
            LifeStorage.get(serverLevel.getServer()).forget(npc.getUUID());
        }
    }

    /**
     * Indica si otro NPC usa el ID, aunque esté en un chunk descargado.
     *
     * @param self NPC que se ignora en la comprobación, o null
     */
    public static boolean isIdTaken(MinecraftServer server, String npcId, UUID self) {
        Optional<CnpcEntity> loaded = findById(server, npcId);
        if (loaded.isPresent() && !loaded.get().getUUID().equals(self)) {
            return true;
        }
        UUID owner = NpcIdStorage.get(server).ownerOf(npcId);
        return owner != null && !owner.equals(self);
    }

    private static void claimPersistentId(CnpcEntity npc, String npcId) {
        if (npc.level() instanceof ServerLevel serverLevel
                && !NpcIdStorage.get(serverLevel.getServer()).claim(npcId, npc.getUUID())) {
            CraftersNpc.LOGGER.warn("El ID de NPC '{}' está repetido: también lo usa la entidad {} en {}. Cambia uno de los dos con /cnpc edit.",
                    npcId, npc.getUUID(), npc.blockPosition());
        }
    }

    private static void releasePersistentId(CnpcEntity npc, String npcId) {
        if (npcId != null && !npcId.isBlank() && npc.level() instanceof ServerLevel serverLevel) {
            NpcIdStorage.get(serverLevel.getServer()).release(npcId, npc.getUUID());
        }
    }

    public static void untrack(CnpcEntity npc) {
        UUID uuid = npc.getUUID();
        String npcId = ID_BY_NPC.remove(uuid);
        if (npcId != null) {
            NPC_BY_ID.remove(npcId, uuid);
        }
    }

    public static Optional<CnpcEntity> findById(MinecraftServer server, String npcId) {
        if (npcId == null || npcId.isBlank()) {
            return Optional.empty();
        }

        String normalizedId = normalize(npcId);
        UUID uuid = NPC_BY_ID.get(normalizedId);
        if (uuid == null) {
            return Optional.empty();
        }

        Entity entity = resolveEntity(server, uuid);
        if (entity instanceof CnpcEntity npc) {
            return Optional.of(npc);
        }

        NPC_BY_ID.remove(normalizedId, uuid);
        ID_BY_NPC.remove(uuid, normalizedId);
        return Optional.empty();
    }

    /** Busca un NPC cargado por su ID de entidad en cualquier dimensión, para las pantallas de edición. */
    public static Optional<CnpcEntity> findByEntityId(MinecraftServer server, int entityId) {
        for (ServerLevel serverLevel : server.getAllLevels()) {
            if (serverLevel.getEntity(entityId) instanceof CnpcEntity npc) {
                return Optional.of(npc);
            }
        }
        return Optional.empty();
    }

    public static List<String> listNpcIds(MinecraftServer server) {
        List<String> ids = new ArrayList<>(NPC_BY_ID.size());
        for (Map.Entry<String, UUID> entry : NPC_BY_ID.entrySet()) {
            Entity entity = resolveEntity(server, entry.getValue());
            if (entity instanceof CnpcEntity) {
                ids.add(entry.getKey());
            }
        }
        ids.sort(String::compareTo);
        return ids;
    }

    /** Los NPCs que están cargados ahora, en cualquier dimensión. */
    public static List<CnpcEntity> loaded(MinecraftServer server) {
        List<CnpcEntity> loaded = new ArrayList<>(ID_BY_NPC.size());
        for (UUID uuid : ID_BY_NPC.keySet()) {
            if (resolveEntity(server, uuid) instanceof CnpcEntity npc) {
                loaded.add(npc);
            }
        }
        return loaded;
    }

    private static Entity resolveEntity(MinecraftServer server, UUID uuid) {
        for (ServerLevel serverLevel : server.getAllLevels()) {
            Entity entity = serverLevel.getEntity(uuid);
            if (entity != null) {
                return entity;
            }
        }
        return null;
    }

    private static String normalize(String npcId) {
        return npcId == null ? "" : npcId.toLowerCase(Locale.ROOT);
    }
}

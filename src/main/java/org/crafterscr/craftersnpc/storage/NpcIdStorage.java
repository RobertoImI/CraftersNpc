package org.crafterscr.craftersnpc.storage;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Índice persistente de IDs de NPC en uso.
 *
 * <p>NpcRegistry solo conoce los NPCs cargados. Este índice recuerda también
 * los que están en chunks descargados, para no permitir IDs repetidos.</p>
 */
public class NpcIdStorage extends SavedData {
    private static final String DATA_NAME = "craftersnpc_npc_ids";
    private final Map<String, UUID> owners = new HashMap<>();

    public static NpcIdStorage get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(NpcIdStorage::new, NpcIdStorage::load), DATA_NAME);
    }

    /** Reserva el ID. Devuelve false, sin cambiar nada, si ya pertenece a otro NPC. */
    public boolean claim(String npcId, UUID npcUuid) {
        String key = normalize(npcId);
        UUID owner = owners.get(key);
        if (owner == null) {
            owners.put(key, npcUuid);
            setDirty();
            return true;
        }
        return owner.equals(npcUuid);
    }

    /** Libera el ID solo si pertenece a ese NPC. */
    public void release(String npcId, UUID npcUuid) {
        if (owners.remove(normalize(npcId), npcUuid)) {
            setDirty();
        }
    }

    /** Libera el ID sin importar su dueño. */
    public boolean forceRelease(String npcId) {
        if (owners.remove(normalize(npcId)) == null) {
            return false;
        }
        setDirty();
        return true;
    }

    public UUID ownerOf(String npcId) {
        return owners.get(normalize(npcId));
    }

    public List<String> ids() {
        return owners.keySet().stream().sorted().toList();
    }

    public int size() {
        return owners.size();
    }

    public static NpcIdStorage load(CompoundTag tag, HolderLookup.Provider registries) {
        NpcIdStorage storage = new NpcIdStorage();
        CompoundTag ids = tag.getCompound("Ids");
        for (String key : ids.getAllKeys()) {
            if (ids.hasUUID(key)) {
                storage.owners.put(normalize(key), ids.getUUID(key));
            }
        }
        return storage;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        CompoundTag ids = new CompoundTag();
        owners.forEach(ids::putUUID);
        tag.put("Ids", ids);
        return tag;
    }

    private static String normalize(String npcId) {
        return npcId == null ? "" : npcId.toLowerCase(Locale.ROOT);
    }
}

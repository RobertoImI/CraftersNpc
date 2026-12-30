package org.crafterscr.craftersnpc.entity.ai;

import org.crafterscr.craftersnpc.entity.CnpcEntity;
import org.crafterscr.craftersnpc.entity.NpcPlayerMemory;

import com.google.gson.JsonObject;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;

import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

public class NpcSocialController {
    /** Memoria de jugadores dentro del NBT del NPC. Las copias de un NPC no la heredan. */
    public static final String MEMORIES_TAG = "PlayerMemories";

    private final CnpcEntity npc;
    private final Map<UUID, NpcPlayerMemory> playerMemories = new HashMap<>();

    public NpcSocialController(CnpcEntity npc) {
        this.npc = npc;
    }

    public NpcPlayerMemory getOrCreatePlayerMemory(ServerPlayer player) {
        UUID playerUuid = player.getUUID();
        return playerMemories.computeIfAbsent(
                playerUuid,
                uuid -> new NpcPlayerMemory(uuid, player.getGameProfile().getName(), npc.level().getGameTime())
        );
    }

    public Optional<NpcPlayerMemory> findPlayerMemory(UUID playerUuid) {
        return Optional.ofNullable(playerMemories.get(playerUuid));
    }

    /** Busca por nombre, útil para jugadores desconectados. */
    public Optional<NpcPlayerMemory> findPlayerMemory(String playerName) {
        return playerMemories.values().stream()
                .filter(memory -> memory.lastKnownName().equalsIgnoreCase(playerName))
                .max(Comparator.comparingLong(NpcPlayerMemory::lastInteractionGameTime));
    }

    /** Todas las memorias, de mayor a menor amistad. */
    public List<NpcPlayerMemory> memories() {
        return playerMemories.values().stream()
                .sorted(Comparator.comparingInt(NpcPlayerMemory::friendshipPoints).reversed())
                .toList();
    }

    public void forget(UUID playerUuid) {
        playerMemories.remove(playerUuid);
    }

    public ListTag save() {
        ListTag list = new ListTag();
        for (NpcPlayerMemory memory : playerMemories.values()) {
            list.add(memory.save());
        }
        return list;
    }

    public void load(ListTag list) {
        playerMemories.clear();
        for (Tag value : list) {
            NpcPlayerMemory.load((CompoundTag) value).ifPresent(memory -> playerMemories.put(memory.playerUuid(), memory));
        }
    }

    public JsonObject presetConfig() {
        JsonObject config = new JsonObject();
        config.addProperty("exportsPlayerMemories", false);
        return config;
    }
}

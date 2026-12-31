package org.crafterscr.craftersnpc.mission;

import org.crafterscr.craftersnpc.CraftersNpc;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.chunk.LevelChunk;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.util.INBTSerializable;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Bloques de un chunk que puso un jugador, para que una misión de romper no se cumpla poniendo y
 * quitando el mismo. Solo se apuntan los que pide alguna misión, y se guardan con el chunk.
 */
public final class PlacedBlocks implements INBTSerializable<CompoundTag> {
    private static final DeferredRegister<AttachmentType<?>> TYPES = DeferredRegister.create(NeoForgeRegistries.Keys.ATTACHMENT_TYPES, CraftersNpc.MODID);
    private static final DeferredHolder<AttachmentType<?>, AttachmentType<PlacedBlocks>> TYPE = TYPES.register("placed_blocks",
            () -> AttachmentType.serializable(() -> new PlacedBlocks()).build());

    /** Por bloque: si en ese sitio ahora hay otra cosa, como un árbol donde hubo un brote, ya no cuenta. */
    private final Map<String, Set<Long>> positions = new HashMap<>();

    private PlacedBlocks() {
    }

    public static void register(IEventBus modEventBus) {
        TYPES.register(modEventBus);
    }

    static void add(ServerLevel level, BlockPos pos, Block block) {
        LevelChunk chunk = level.getChunkAt(pos);
        chunk.getData(TYPE).positions.computeIfAbsent(key(block), ignored -> new HashSet<>()).add(pos.asLong());
        chunk.setUnsaved(true);
    }

    /** Lo olvida y devuelve si lo había puesto un jugador. */
    static boolean remove(ServerLevel level, BlockPos pos, Block block) {
        LevelChunk chunk = level.getChunkAt(pos);
        if (!chunk.hasData(TYPE)) {
            return false;
        }
        Map<String, Set<Long>> placed = chunk.getData(TYPE).positions;
        Set<Long> sameBlock = placed.get(key(block));
        if (sameBlock == null || !sameBlock.remove(pos.asLong())) {
            return false;
        }
        if (sameBlock.isEmpty()) {
            placed.remove(key(block));
        }
        if (placed.isEmpty()) {
            chunk.removeData(TYPE);
        }
        chunk.setUnsaved(true);
        return true;
    }

    private static String key(Block block) {
        return BuiltInRegistries.BLOCK.getKey(block).toString();
    }

    @Override
    public CompoundTag serializeNBT(HolderLookup.Provider provider) {
        CompoundTag tag = new CompoundTag();
        positions.forEach((block, places) -> tag.putLongArray(block, places.stream().mapToLong(Long::longValue).toArray()));
        return tag;
    }

    @Override
    public void deserializeNBT(HolderLookup.Provider provider, CompoundTag tag) {
        positions.clear();
        for (String block : tag.getAllKeys()) {
            Set<Long> places = new HashSet<>();
            for (long place : tag.getLongArray(block)) {
                places.add(place);
            }
            positions.put(block, places);
        }
    }
}

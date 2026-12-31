package org.crafterscr.craftersnpc.life;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Vida del pueblo: cómo se lleva cada pareja de NPCs, qué noticias corren y dónde quedó cada uno. Usa el UUID, así cambiar el ID de un NPC no borra nada. */
public final class LifeStorage extends SavedData {
    private static final String DATA_NAME = "craftersnpc_life";
    private static final int MAX_NEWS = 60;
    /** Días que una noticia sigue siendo noticia. */
    private static final int NEWS_DAYS = 7;

    /** Dos NPCs, sin importar el orden. */
    private record Pair(UUID one, UUID other) {
        private static Pair of(UUID one, UUID other) {
            return one.compareTo(other) <= 0 ? new Pair(one, other) : new Pair(other, one);
        }

        private boolean has(UUID npc) {
            return one.equals(npc) || other.equals(npc);
        }

        private UUID partner(UUID npc) {
            return one.equals(npc) ? other : one;
        }
    }

    /** Última posición conocida de un NPC con rutina, para poder traerlo si su zona no está cargada. */
    record Resident(String name, String dimension, BlockPos pos, Routine routine) {
    }

    private final Map<Pair, Relation> relations = new HashMap<>();
    private final Map<UUID, Resident> residents = new HashMap<>();
    private final Map<UUID, String> names = new HashMap<>();
    private final Set<UUID> romantic = new HashSet<>();
    private final List<LifeNews> news = new ArrayList<>();

    public static LifeStorage get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(LifeStorage::new, LifeStorage::load), DATA_NAME);
    }

    // ---- Relaciones ----

    /** Para cambiarla: se marca para guardar. */
    Relation edit(UUID one, UUID other) {
        setDirty();
        return relations.computeIfAbsent(Pair.of(one, other), ignored -> new Relation());
    }

    /** Solo para leer; puede ser una relación vacía que no se guarda. */
    Relation relation(UUID one, UUID other) {
        Relation relation = relations.get(Pair.of(one, other));
        return relation == null ? new Relation() : relation;
    }

    /** NPCs que este ya conoce. */
    List<UUID> known(UUID npc) {
        List<UUID> result = new ArrayList<>();
        relations.forEach((pair, relation) -> {
            if (relation.hasMet() && pair.has(npc)) {
                result.add(pair.partner(npc));
            }
        });
        return result;
    }

    /** Quién le gusta o con quién es pareja, o null. Si hay varios, gana su pareja. */
    UUID loveOf(UUID npc, boolean onlyCouple) {
        UUID love = null;
        for (Map.Entry<Pair, Relation> entry : relations.entrySet()) {
            if (entry.getKey().has(npc)) {
                Relation.Level level = entry.getValue().level();
                if (level == Relation.Level.COUPLE) {
                    return entry.getKey().partner(npc);
                }
                love = level == Relation.Level.IN_LOVE && !onlyCouple ? entry.getKey().partner(npc) : love;
            }
        }
        return love;
    }

    /** Parejas de NPCs, entre los que se indican, que se gustan o que se llevan mal. */
    List<UUID[]> gossipAmong(List<UUID> npcs) {
        List<UUID[]> result = new ArrayList<>();
        relations.forEach((pair, relation) -> {
            if ((relation.level().isLove() || relation.level().isBad()) && npcs.contains(pair.one()) && npcs.contains(pair.other())) {
                result.add(new UUID[]{pair.one(), pair.other()});
            }
        });
        return result;
    }

    /** Adulto con el romance activado. */
    boolean canRomance(UUID npc) {
        return romantic.contains(npc);
    }

    /** Al apagarlo, deja de gustarle a los demás y ya no tiene pareja. */
    void setRomance(UUID npc, boolean enabled) {
        if (enabled ? romantic.add(npc) : romantic.remove(npc)) {
            setDirty();
        }
        if (!enabled) {
            relations.forEach((pair, relation) -> {
                if (pair.has(npc) && relation.clearLove()) {
                    setDirty();
                }
            });
        }
    }

    String nameOf(UUID npc) {
        return names.getOrDefault(npc, "");
    }

    // ---- Residentes ----

    void remember(UUID npc, String name, String dimension, BlockPos pos, Routine routine) {
        if (!name.equals(names.put(npc, name))) {
            setDirty();
        }
        if (!routine.isEnabled()) {
            if (residents.remove(npc) != null) {
                setDirty();
            }
            return;
        }
        Resident previous = residents.put(npc, new Resident(name, dimension, pos, routine));
        if (previous == null || !previous.dimension().equals(dimension) || !previous.pos().equals(pos)) {
            setDirty();
        }
    }

    Map<UUID, Resident> residents() {
        return residents;
    }

    /** El NPC se eliminó del mundo. */
    public void forget(UUID npc) {
        relations.keySet().removeIf(pair -> pair.has(npc));
        residents.remove(npc);
        names.remove(npc);
        romantic.remove(npc);
        news.removeIf(item -> item.helped().equals(npc));
        news.forEach(item -> item.forget(npc));
        setDirty();
    }

    // ---- Noticias ----

    void addNews(LifeNews item) {
        news.removeIf(old -> old.day() < item.day() - NEWS_DAYS || old.player().equals(item.player()) && old.helped().equals(item.helped()));
        if (news.size() >= MAX_NEWS) {
            news.remove(0);
        }
        news.add(item);
        setDirty();
    }

    Collection<LifeNews> news(long today) {
        return news.stream().filter(item -> item.day() >= today - NEWS_DAYS).toList();
    }

    // ---- Guardado ----

    public static LifeStorage load(CompoundTag tag, HolderLookup.Provider registries) {
        LifeStorage storage = new LifeStorage();
        for (Tag value : tag.getList("Relations", Tag.TAG_COMPOUND)) {
            CompoundTag relation = (CompoundTag) value;
            if (relation.hasUUID("One") && relation.hasUUID("Other")) {
                storage.relations.put(Pair.of(relation.getUUID("One"), relation.getUUID("Other")), Relation.load(relation));
            }
        }
        for (Tag value : tag.getList("Names", Tag.TAG_COMPOUND)) {
            CompoundTag name = (CompoundTag) value;
            storage.names.put(name.getUUID("Id"), name.getString("Name"));
            if (name.getBoolean("Romance")) {
                storage.romantic.add(name.getUUID("Id"));
            }
        }
        for (Tag value : tag.getList("Residents", Tag.TAG_COMPOUND)) {
            CompoundTag resident = (CompoundTag) value;
            storage.residents.put(resident.getUUID("Id"), new Resident(resident.getString("Name"), resident.getString("Dimension"),
                    new BlockPos(resident.getInt("X"), resident.getInt("Y"), resident.getInt("Z")), Routine.load(resident.getCompound("Routine"))));
        }
        for (Tag value : tag.getList("News", Tag.TAG_COMPOUND)) {
            storage.news.add(LifeNews.load((CompoundTag) value));
        }
        return storage;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag relationsTag = new ListTag();
        relations.forEach((pair, relation) -> {
            CompoundTag relationTag = relation.save();
            relationTag.putUUID("One", pair.one());
            relationTag.putUUID("Other", pair.other());
            relationsTag.add(relationTag);
        });
        tag.put("Relations", relationsTag);
        ListTag namesTag = new ListTag();
        names.forEach((npc, name) -> {
            CompoundTag nameTag = new CompoundTag();
            nameTag.putUUID("Id", npc);
            nameTag.putString("Name", name);
            nameTag.putBoolean("Romance", romantic.contains(npc));
            namesTag.add(nameTag);
        });
        tag.put("Names", namesTag);
        ListTag residentsTag = new ListTag();
        residents.forEach((npc, resident) -> {
            CompoundTag residentTag = new CompoundTag();
            residentTag.putUUID("Id", npc);
            residentTag.putString("Name", resident.name());
            residentTag.putString("Dimension", resident.dimension());
            residentTag.putInt("X", resident.pos().getX());
            residentTag.putInt("Y", resident.pos().getY());
            residentTag.putInt("Z", resident.pos().getZ());
            residentTag.put("Routine", resident.routine().save());
            residentsTag.add(residentTag);
        });
        tag.put("Residents", residentsTag);
        ListTag newsTag = new ListTag();
        news.forEach(item -> newsTag.add(item.save()));
        tag.put("News", newsTag);
        return tag;
    }
}

package org.crafterscr.craftersnpc.life;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/** Algo que hizo un jugador y que los NPCs se van contando: ayudó a alguien con una misión. */
public final class LifeNews {
    private final UUID player;
    private final String playerName;
    private final UUID helped;
    private final String helpedName;
    private final long day;
    private final Set<UUID> knownBy = new HashSet<>();
    /** Quiénes ya se lo comentaron al propio jugador. */
    private final Set<UUID> mentionedBy = new HashSet<>();

    LifeNews(UUID player, String playerName, UUID helped, String helpedName, long day) {
        this.player = player;
        this.playerName = playerName;
        this.helped = helped;
        this.helpedName = helpedName;
        this.day = day;
        knownBy.add(helped);
        /* A quien ayudó ya se lo agradeció al terminar la misión. */
        mentionedBy.add(helped);
    }

    public UUID player() {
        return player;
    }

    public String playerName() {
        return playerName;
    }

    public UUID helped() {
        return helped;
    }

    public String helpedName() {
        return helpedName;
    }

    long day() {
        return day;
    }

    boolean isKnownBy(UUID npc) {
        return knownBy.contains(npc);
    }

    void tell(UUID npc) {
        knownBy.add(npc);
    }

    boolean canMention(UUID npc) {
        return knownBy.contains(npc) && !mentionedBy.contains(npc);
    }

    void mention(UUID npc) {
        mentionedBy.add(npc);
    }

    void forget(UUID npc) {
        knownBy.remove(npc);
        mentionedBy.remove(npc);
    }

    CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putUUID("Player", player);
        tag.putString("PlayerName", playerName);
        tag.putUUID("Helped", helped);
        tag.putString("HelpedName", helpedName);
        tag.putLong("Day", day);
        tag.put("KnownBy", ids(knownBy));
        tag.put("MentionedBy", ids(mentionedBy));
        return tag;
    }

    static LifeNews load(CompoundTag tag) {
        LifeNews news = new LifeNews(tag.getUUID("Player"), tag.getString("PlayerName"), tag.getUUID("Helped"), tag.getString("HelpedName"), tag.getLong("Day"));
        read(tag.getList("KnownBy", Tag.TAG_COMPOUND), news.knownBy);
        read(tag.getList("MentionedBy", Tag.TAG_COMPOUND), news.mentionedBy);
        return news;
    }

    private static ListTag ids(Set<UUID> ids) {
        ListTag list = new ListTag();
        for (UUID id : ids) {
            CompoundTag tag = new CompoundTag();
            tag.putUUID("Id", id);
            list.add(tag);
        }
        return list;
    }

    private static void read(ListTag list, Set<UUID> ids) {
        for (Tag value : list) {
            ids.add(((CompoundTag) value).getUUID("Id"));
        }
    }
}

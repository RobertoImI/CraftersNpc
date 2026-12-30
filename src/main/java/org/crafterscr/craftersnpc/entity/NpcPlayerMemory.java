package org.crafterscr.craftersnpc.entity;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;

import java.util.Optional;
import java.util.UUID;

/** Lo que un NPC recuerda de un jugador. Se guarda junto con el NPC. */
public class NpcPlayerMemory {
    private static final long NEVER = -1L;
    private static final long HIT_COOLDOWN_TICKS = 10L;

    private final UUID playerUuid;
    private final long firstSeenGameTime;
    private String lastKnownName;
    private long lastInteractionGameTime;
    private int interactionCount;

    private int friendshipPoints;
    private int claimedLevels;
    private int giftCount;
    private long lastGiftDay = NEVER;
    private int giftsThatDay;
    private String lastGiftItem = "";
    private int sameGiftStreak;
    private long lastTalkDay = NEVER;
    private int hitCount;
    /** No se guarda: solo evita contar dos veces el mismo golpe. */
    private long lastHitGameTime = Long.MIN_VALUE;

    public NpcPlayerMemory(UUID playerUuid, String lastKnownName, long firstSeenGameTime) {
        this.playerUuid = playerUuid;
        this.lastKnownName = lastKnownName == null ? "" : lastKnownName;
        this.firstSeenGameTime = firstSeenGameTime;
        this.lastInteractionGameTime = firstSeenGameTime;
    }

    public UUID playerUuid() {
        return playerUuid;
    }

    public String lastKnownName() {
        return lastKnownName;
    }

    public long firstSeenGameTime() {
        return firstSeenGameTime;
    }

    public long lastInteractionGameTime() {
        return lastInteractionGameTime;
    }

    public int interactionCount() {
        return interactionCount;
    }

    public void recordInteraction(String playerName, long gameTime) {
        lastKnownName = playerName == null ? "" : playerName;
        lastInteractionGameTime = gameTime;
        interactionCount++;
    }

    public int friendshipPoints() {
        return friendshipPoints;
    }

    public void setFriendshipPoints(int points, int max) {
        friendshipPoints = Math.max(0, Math.min(max, points));
    }

    /** Suma o resta puntos y devuelve el cambio real tras aplicar los límites. */
    public int changeFriendship(int delta, int max) {
        int before = friendshipPoints;
        /* Si el máximo se redujo después, no se quitan puntos por sorpresa al sumar. */
        setFriendshipPoints(before + delta, Math.max(max, delta >= 0 ? before : 0));
        return friendshipPoints - before;
    }

    public int giftCount() {
        return giftCount;
    }

    public int giftsOn(long day) {
        return lastGiftDay == day ? giftsThatDay : 0;
    }

    /** Veces seguidas que ya regaló este mismo ítem. */
    public int timesRepeated(String itemId) {
        return lastGiftItem.equals(itemId) ? sameGiftStreak : 0;
    }

    public void recordGift(long day, String itemId) {
        giftsThatDay = giftsOn(day) + 1;
        lastGiftDay = day;
        sameGiftStreak = timesRepeated(itemId) + 1;
        lastGiftItem = itemId;
        giftCount++;
    }

    public boolean talkedOn(long day) {
        return lastTalkDay == day;
    }

    public void recordTalk(long day) {
        lastTalkDay = day;
    }

    public int hitCount() {
        return hitCount;
    }

    /** Devuelve false si el golpe llega demasiado pronto y no debe contar. */
    public boolean registerHit(long gameTime) {
        if (lastHitGameTime != Long.MIN_VALUE && gameTime - lastHitGameTime < HIT_COOLDOWN_TICKS) {
            return false;
        }
        lastHitGameTime = gameTime;
        hitCount++;
        return true;
    }

    public boolean hasClaimed(int level) {
        return (claimedLevels & (1 << level)) != 0;
    }

    public void markClaimed(int level) {
        claimedLevels |= 1 << level;
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putUUID("PlayerUuid", playerUuid);
        tag.putString("LastKnownName", lastKnownName);
        tag.putLong("FirstSeenGameTime", firstSeenGameTime);
        tag.putLong("LastInteractionGameTime", lastInteractionGameTime);
        tag.putInt("InteractionCount", interactionCount);
        tag.putInt("Friendship", friendshipPoints);
        tag.putInt("ClaimedLevels", claimedLevels);
        tag.putInt("GiftCount", giftCount);
        tag.putLong("LastGiftDay", lastGiftDay);
        tag.putInt("GiftsThatDay", giftsThatDay);
        tag.putString("LastGiftItem", lastGiftItem);
        tag.putInt("SameGiftStreak", sameGiftStreak);
        tag.putLong("LastTalkDay", lastTalkDay);
        tag.putInt("HitCount", hitCount);
        return tag;
    }

    public static Optional<NpcPlayerMemory> load(CompoundTag tag) {
        if (!tag.hasUUID("PlayerUuid")) {
            return Optional.empty();
        }
        NpcPlayerMemory memory = new NpcPlayerMemory(tag.getUUID("PlayerUuid"), tag.getString("LastKnownName"), tag.getLong("FirstSeenGameTime"));
        memory.lastInteractionGameTime = tag.getLong("LastInteractionGameTime");
        memory.interactionCount = Math.max(0, tag.getInt("InteractionCount"));
        memory.friendshipPoints = Math.max(0, tag.getInt("Friendship"));
        memory.claimedLevels = tag.getInt("ClaimedLevels");
        memory.giftCount = Math.max(0, tag.getInt("GiftCount"));
        memory.lastGiftDay = tag.contains("LastGiftDay", Tag.TAG_LONG) ? tag.getLong("LastGiftDay") : NEVER;
        memory.giftsThatDay = Math.max(0, tag.getInt("GiftsThatDay"));
        memory.lastGiftItem = tag.getString("LastGiftItem");
        memory.sameGiftStreak = Math.max(0, tag.getInt("SameGiftStreak"));
        memory.lastTalkDay = tag.contains("LastTalkDay", Tag.TAG_LONG) ? tag.getLong("LastTalkDay") : NEVER;
        memory.hitCount = Math.max(0, tag.getInt("HitCount"));
        return Optional.of(memory);
    }
}

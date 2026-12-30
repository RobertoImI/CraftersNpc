package org.crafterscr.craftersnpc.gift;

import org.crafterscr.craftersnpc.friendship.FriendshipLevel;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/** Configuración de amistad y regalos de un NPC. Lo que recuerda de cada jugador está en NpcPlayerMemory. */
public class NpcGiftData {
    public static final int MAX_TASTES = 256;
    public static final int MAX_REWARDS = 64;
    public static final int MAX_POINTS = 100;
    public static final int MAX_THRESHOLD = 10_000;
    private static final int[] DEFAULT_THRESHOLDS = {50, 120, 250};

    public enum Reaction {
        LOVED("Le encanta", NpcGiftMessages.LOVED, 10),
        LIKED("Le gusta", NpcGiftMessages.LIKED, 5),
        NEUTRAL("Neutral", NpcGiftMessages.NEUTRAL, 1),
        DISLIKED("No le gusta", NpcGiftMessages.DISLIKED, -5);

        private final String displayName;
        private final String messageType;
        private final int defaultPoints;

        Reaction(String displayName, String messageType, int defaultPoints) {
            this.displayName = displayName;
            this.messageType = messageType;
            this.defaultPoints = defaultPoints;
        }

        public String displayName() {
            return displayName;
        }

        public String messageType() {
            return messageType;
        }
    }

    private boolean enabled;
    /** Cada gusto es un ID de ítem ("minecraft:apple") o un grupo ("#minecraft:flowers"). NEUTRAL no tiene lista. */
    private final Map<Reaction, Set<String>> tastes = new EnumMap<>(Reaction.class);
    private final Map<Reaction, Integer> points = new EnumMap<>(Reaction.class);
    private final List<NpcGiftReward> rewardPool = new ArrayList<>();
    private final NpcGiftReward[] levelRewards = new NpcGiftReward[FriendshipLevel.REACHABLE];
    private final int[] thresholds = DEFAULT_THRESHOLDS.clone();
    private double rewardChance = 5.0D;
    private int giftsPerDay = 1;
    private int talkPoints = 1;
    private int hitPenalty = 10;
    private boolean consumesGift = true;
    private NpcGiftMessages messages = new NpcGiftMessages();

    public NpcGiftData() {
        for (Reaction reaction : Reaction.values()) {
            points.put(reaction, reaction.defaultPoints);
            if (reaction != Reaction.NEUTRAL) {
                tastes.put(reaction, new LinkedHashSet<>());
            }
        }
    }

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public NpcGiftMessages messages() {
        return messages;
    }

    // ---- Gustos ----

    public List<String> tastes(Reaction reaction) {
        return List.copyOf(tastes.getOrDefault(reaction, Set.of()));
    }

    /** Añade un ítem o grupo. Un mismo gusto solo puede estar en una categoría. */
    public boolean addTaste(Reaction reaction, String entry) {
        Set<String> target = tastes.get(reaction);
        if (target == null || !isWellFormedTaste(entry) || (!target.contains(entry) && target.size() >= MAX_TASTES)) {
            return false;
        }
        tastes.forEach((other, entries) -> {
            if (other != reaction) {
                entries.remove(entry);
            }
        });
        return target.add(entry);
    }

    public boolean removeTaste(Reaction reaction, String entry) {
        Set<String> target = tastes.get(reaction);
        return target != null && target.remove(entry);
    }

    /** Un ítem concreto tiene prioridad sobre un grupo que lo contenga. */
    public Reaction reactionTo(ItemStack stack) {
        String itemId = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
        for (Map.Entry<Reaction, Set<String>> entry : tastes.entrySet()) {
            if (entry.getValue().contains(itemId)) {
                return entry.getKey();
            }
        }
        for (Map.Entry<Reaction, Set<String>> entry : tastes.entrySet()) {
            for (String taste : entry.getValue()) {
                if (isGroup(taste) && isInGroup(stack, taste)) {
                    return entry.getKey();
                }
            }
        }
        return Reaction.NEUTRAL;
    }

    public static boolean isGroup(String taste) {
        return taste.startsWith("#");
    }

    private static boolean isInGroup(ItemStack stack, String taste) {
        ResourceLocation id = ResourceLocation.tryParse(taste.substring(1));
        return id != null && stack.is(TagKey.create(Registries.ITEM, id));
    }

    private static boolean isWellFormedTaste(String taste) {
        return taste != null && ResourceLocation.tryParse(isGroup(taste) ? taste.substring(1) : taste) != null;
    }

    // ---- Puntos ----

    public int points(Reaction reaction) {
        return points.get(reaction);
    }

    public void setPoints(Reaction reaction, int value) {
        points.put(reaction, clamp(value, -MAX_POINTS, MAX_POINTS));
    }

    public int talkPoints() {
        return talkPoints;
    }

    public void setTalkPoints(int value) {
        talkPoints = clamp(value, 0, MAX_POINTS);
    }

    /** Puntos que se pierden al golpear al NPC, en positivo. */
    public int hitPenalty() {
        return hitPenalty;
    }

    public void setHitPenalty(int value) {
        hitPenalty = clamp(value, 0, MAX_POINTS);
    }

    /** Regalos que acepta de cada jugador por día de Minecraft; 0 = sin límite. */
    public int giftsPerDay() {
        return giftsPerDay;
    }

    public void setGiftsPerDay(int value) {
        giftsPerDay = clamp(value, 0, 64);
    }

    public boolean consumesGift() {
        return consumesGift;
    }

    public void setConsumesGift(boolean value) {
        consumesGift = value;
    }

    // ---- Niveles ----

    /** Puntos necesarios para el nivel 1, 2 o 3. */
    public int threshold(int level) {
        return thresholds[level - 1];
    }

    /** Cambia el requisito de un nivel sin dejar que se cruce con el anterior o el siguiente. */
    public void setThreshold(int level, int value) {
        int min = level == 1 ? 1 : thresholds[level - 2] + 1;
        int max = level == FriendshipLevel.REACHABLE ? MAX_THRESHOLD : thresholds[level] - 1;
        thresholds[level - 1] = clamp(value, min, max);
    }

    public int maxPoints() {
        return thresholds[thresholds.length - 1];
    }

    public FriendshipLevel levelFor(int friendshipPoints) {
        int level = 0;
        while (level < thresholds.length && friendshipPoints >= thresholds[level]) {
            level++;
        }
        return FriendshipLevel.byNumber(level);
    }

    public Optional<NpcGiftReward> levelReward(int level) {
        return Optional.ofNullable(levelRewards[level - 1]);
    }

    /** Premio único al alcanzar un nivel; null lo quita. */
    public void setLevelReward(int level, NpcGiftReward reward) {
        levelRewards[level - 1] = reward;
    }

    // ---- Premio sorpresa ----

    public List<NpcGiftReward> rewardPool() {
        return rewardPool;
    }

    public boolean removeReward(String item) {
        return rewardPool.removeIf(reward -> reward.item().equals(item));
    }

    public int totalRewardWeight() {
        return rewardPool.stream().mapToInt(NpcGiftReward::weight).sum();
    }

    public double rewardChance() {
        return rewardChance;
    }

    public void setRewardChance(double value) {
        rewardChance = Double.isFinite(value) ? Math.max(0.0D, Math.min(100.0D, value)) : 0.0D;
    }

    // ---- Guardado ----

    /** Quita ítems que no existen y recorta listas. Se usa con datos que llegan del cliente. */
    public NpcGiftData sanitize() {
        tastes.values().forEach(entries -> entries.removeIf(taste -> !isGroup(taste) && !itemExists(taste)));
        rewardPool.removeIf(reward -> !itemExists(reward.item()));
        for (int index = 0; index < levelRewards.length; index++) {
            if (levelRewards[index] != null && !itemExists(levelRewards[index].item())) {
                levelRewards[index] = null;
            }
        }
        return this;
    }

    public static boolean itemExists(String item) {
        ResourceLocation id = ResourceLocation.tryParse(item);
        return id != null && BuiltInRegistries.ITEM.containsKey(id);
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putBoolean("Enabled", enabled);
        putStrings(tag, "FavoriteItems", tastes.get(Reaction.LOVED));
        putStrings(tag, "LikedItems", tastes.get(Reaction.LIKED));
        putStrings(tag, "DislikedItems", tastes.get(Reaction.DISLIKED));
        CompoundTag pointsTag = new CompoundTag();
        points.forEach((reaction, value) -> pointsTag.putInt(reaction.name(), value));
        tag.put("Points", pointsTag);
        tag.putInt("TalkPoints", talkPoints);
        tag.putInt("HitPenalty", hitPenalty);
        tag.putInt("GiftsPerDay", giftsPerDay);
        tag.putBoolean("ConsumesGift", consumesGift);
        tag.putDouble("RewardChance", rewardChance);
        tag.put("Messages", messages.save());

        ListTag rewards = new ListTag();
        for (NpcGiftReward reward : rewardPool) {
            rewards.add(reward.save());
        }
        tag.put("RewardPool", rewards);

        ListTag levels = new ListTag();
        for (int level = 1; level <= FriendshipLevel.REACHABLE; level++) {
            CompoundTag levelTag = new CompoundTag();
            levelTag.putInt("Threshold", threshold(level));
            levelReward(level).ifPresent(reward -> levelTag.put("Reward", reward.save()));
            levels.add(levelTag);
        }
        tag.put("Levels", levels);
        return tag;
    }

    public static NpcGiftData load(CompoundTag tag) {
        NpcGiftData data = new NpcGiftData();
        data.enabled = tag.getBoolean("Enabled");
        /* De menor a mayor prioridad: si datos antiguos repiten un ítem, queda en la mejor categoría. */
        data.readTastes(tag, "DislikedItems", Reaction.DISLIKED);
        data.readTastes(tag, "LikedItems", Reaction.LIKED);
        data.readTastes(tag, "FavoriteItems", Reaction.LOVED);

        CompoundTag pointsTag = tag.getCompound("Points");
        for (Reaction reaction : Reaction.values()) {
            if (pointsTag.contains(reaction.name(), Tag.TAG_INT)) {
                data.setPoints(reaction, pointsTag.getInt(reaction.name()));
            }
        }
        if (tag.contains("TalkPoints")) data.setTalkPoints(tag.getInt("TalkPoints"));
        if (tag.contains("HitPenalty")) data.setHitPenalty(tag.getInt("HitPenalty"));
        if (tag.contains("GiftsPerDay")) data.setGiftsPerDay(tag.getInt("GiftsPerDay"));
        if (tag.contains("RewardChance")) data.setRewardChance(tag.getDouble("RewardChance"));
        if (tag.contains("ConsumesGift")) {
            data.consumesGift = tag.getBoolean("ConsumesGift");
        } else if (tag.contains("ConsumeLiked") && tag.contains("ConsumeFavorite")) {
            data.consumesGift = tag.getBoolean("ConsumeLiked") || tag.getBoolean("ConsumeFavorite");
        }
        if (tag.contains("Messages", Tag.TAG_COMPOUND)) {
            data.messages = NpcGiftMessages.load(tag.getCompound("Messages"));
        }
        for (Tag value : tag.getList("RewardPool", Tag.TAG_COMPOUND)) {
            if (data.rewardPool.size() < MAX_REWARDS) {
                data.rewardPool.add(NpcGiftReward.load((CompoundTag) value));
            }
        }
        data.readLevels(tag.getList("Levels", Tag.TAG_COMPOUND));
        return data;
    }

    private void readLevels(ListTag levels) {
        int previous = 0;
        for (int level = 1; level <= FriendshipLevel.REACHABLE; level++) {
            int threshold = DEFAULT_THRESHOLDS[level - 1];
            if (level <= levels.size()) {
                CompoundTag levelTag = levels.getCompound(level - 1);
                threshold = levelTag.getInt("Threshold");
                if (levelTag.contains("Reward", Tag.TAG_COMPOUND)) {
                    levelRewards[level - 1] = NpcGiftReward.load(levelTag.getCompound("Reward"));
                }
            }
            /* Siempre crecientes, dejando espacio para los niveles que faltan. */
            thresholds[level - 1] = clamp(threshold, previous + 1, MAX_THRESHOLD - (FriendshipLevel.REACHABLE - level));
            previous = thresholds[level - 1];
        }
    }

    private void readTastes(CompoundTag tag, String name, Reaction reaction) {
        for (Tag value : tag.getList(name, Tag.TAG_STRING)) {
            addTaste(reaction, value.getAsString());
        }
    }

    private static void putStrings(CompoundTag tag, String name, Set<String> values) {
        ListTag list = new ListTag();
        for (String value : values) {
            list.add(StringTag.valueOf(value));
        }
        tag.put(name, list);
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }
}

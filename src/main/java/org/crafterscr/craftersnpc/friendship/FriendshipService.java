package org.crafterscr.craftersnpc.friendship;

import org.crafterscr.craftersnpc.dialogue.DialogueService;
import org.crafterscr.craftersnpc.entity.CnpcEntity;
import org.crafterscr.craftersnpc.entity.NpcPlayerMemory;
import org.crafterscr.craftersnpc.gift.NpcGiftData;
import org.crafterscr.craftersnpc.gift.NpcGiftMessages;
import org.crafterscr.craftersnpc.gift.NpcGiftReward;
import org.crafterscr.craftersnpc.mission.MissionService;

import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.phys.Vec3;

import java.util.Optional;

/** Reglas de amistad: regalos, conversación diaria, golpes y premios. Todo se decide en el servidor. */
public final class FriendshipService {
    private static final long DAY_TICKS = 24000L;

    private FriendshipService() {
    }

    /**
     * Día actual para los límites diarios. Si el ciclo de día está detenido
     * usa el tiempo de juego, porque la hora del mundo nunca avanzaría.
     */
    public static long currentDay(ServerLevel level) {
        long time = level.getGameRules().getBoolean(GameRules.RULE_DAYLIGHT) ? level.getDayTime() : level.getGameTime();
        return Math.floorDiv(time, DAY_TICKS);
    }

    public static FriendshipLevel levelOf(CnpcEntity npc, ServerPlayer player) {
        return npc.social().findPlayerMemory(player.getUUID())
                .map(memory -> npc.getGiftData().levelFor(memory.friendshipPoints()))
                .orElse(FriendshipLevel.STRANGER);
    }

    public static InteractionResult giveGift(CnpcEntity npc, ServerPlayer player, ItemStack stack) {
        NpcGiftData data = npc.getGiftData();
        if (!data.isEnabled() || stack.isEmpty()) {
            return InteractionResult.PASS;
        }

        NpcPlayerMemory memory = npc.social().getOrCreatePlayerMemory(player);
        long day = currentDay(player.serverLevel());
        if (data.giftsPerDay() > 0 && memory.giftsOn(day) >= data.giftsPerDay()) {
            DialogueService.say(npc, player, data.messages().random(NpcGiftMessages.DAILY_LIMIT, npc.getRandom()));
            showStatus(npc, player, memory, 0);
            return InteractionResult.CONSUME;
        }

        String itemId = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
        NpcGiftData.Reaction reaction = data.reactionTo(stack);
        int points = pointsFor(data, reaction, memory.timesRepeated(itemId));
        FriendshipLevel before = data.levelFor(memory.friendshipPoints());

        memory.recordGift(day, itemId);
        memory.recordInteraction(player.getGameProfile().getName(), npc.level().getGameTime());
        int change = memory.changeFriendship(points, data.maxPoints());
        if (data.consumesGift() && !player.getAbilities().instabuild) {
            stack.shrink(1);
        }

        String text = data.messages().random(reaction.messageType(), npc.getRandom());
        boolean levelUp = data.levelFor(memory.friendshipPoints()).ordinal() > before.ordinal();
        boolean surprise = giveSurprise(npc, player, data, reaction);
        if (levelUp) {
            text += " " + data.messages().random(NpcGiftMessages.LEVEL_UP, npc.getRandom());
        } else if (surprise) {
            text += " " + data.messages().random(NpcGiftMessages.REWARD, npc.getRandom());
        }

        DialogueService.say(npc, player, text);
        giveLevelRewards(npc, player, data, memory);
        playReaction(npc, reaction);
        if (levelUp) {
            playLevelUp(npc);
        }
        showStatus(npc, player, memory, change);
        return InteractionResult.CONSUME;
    }

    /** Se llama cuando el NPC ya empezó a hablar con el jugador. */
    public static void onTalk(CnpcEntity npc, ServerPlayer player) {
        NpcGiftData data = npc.getGiftData();
        if (!data.isEnabled()) {
            return;
        }
        NpcPlayerMemory memory = npc.social().getOrCreatePlayerMemory(player);
        boolean firstTime = memory.interactionCount() == 0;
        memory.recordInteraction(player.getGameProfile().getName(), npc.level().getGameTime());

        long day = currentDay(player.serverLevel());
        int change = 0;
        if (!memory.talkedOn(day)) {
            memory.recordTalk(day);
            FriendshipLevel before = data.levelFor(memory.friendshipPoints());
            change = memory.changeFriendship(data.talkPoints(), data.maxPoints());
            if (data.levelFor(memory.friendshipPoints()).ordinal() > before.ordinal()) {
                playLevelUp(npc);
            }
        }
        giveLevelRewards(npc, player, data, memory);

        if (firstTime) {
            player.displayClientMessage(Component.literal("Agáchate y haz clic derecho con un objeto para regalárselo."), true);
        } else if (change != 0) {
            showStatus(npc, player, memory, change);
        }
        MissionService.givePendingFriendship(npc, player);
    }

    public static void onHit(CnpcEntity npc, ServerPlayer player) {
        NpcGiftData data = npc.getGiftData();
        if (!data.isEnabled() || data.hitPenalty() <= 0) {
            return;
        }
        NpcPlayerMemory memory = npc.social().getOrCreatePlayerMemory(player);
        if (!memory.registerHit(npc.level().getGameTime())) {
            return;
        }
        int change = memory.changeFriendship(-data.hitPenalty(), data.maxPoints());
        if (change != 0) {
            showStatus(npc, player, memory, change);
        }
    }

    /** Puntos por otro motivo, como terminar una misión. No hace nada si el NPC no usa amistad. */
    public static void addPoints(CnpcEntity npc, ServerPlayer player, int points) {
        NpcGiftData data = npc.getGiftData();
        if (!data.isEnabled() || points <= 0) {
            return;
        }
        NpcPlayerMemory memory = npc.social().getOrCreatePlayerMemory(player);
        FriendshipLevel before = data.levelFor(memory.friendshipPoints());
        int change = memory.changeFriendship(points, data.maxPoints());
        giveLevelRewards(npc, player, data, memory);
        if (data.levelFor(memory.friendshipPoints()).ordinal() > before.ordinal()) {
            playLevelUp(npc);
        }
        showStatus(npc, player, memory, change);
    }

    /** Repetir el mismo regalo vale la mitad cada vez, con un mínimo de 1 punto. */
    static int pointsFor(NpcGiftData data, NpcGiftData.Reaction reaction, int timesRepeated) {
        int points = data.points(reaction);
        return points <= 0 ? points : Math.max(1, points >> Math.min(timesRepeated, 16));
    }

    private static void giveLevelRewards(CnpcEntity npc, ServerPlayer player, NpcGiftData data, NpcPlayerMemory memory) {
        int reached = data.levelFor(memory.friendshipPoints()).ordinal();
        for (int level = 1; level <= reached; level++) {
            Optional<NpcGiftReward> reward = data.levelReward(level);
            /* Sin premio configurado no se marca, así se puede añadir uno más adelante. */
            if (reward.isPresent() && !memory.hasClaimed(level) && drop(npc, player, reward.get().item(), reward.get().min())) {
                memory.markClaimed(level);
            }
        }
    }

    private static boolean giveSurprise(CnpcEntity npc, ServerPlayer player, NpcGiftData data, NpcGiftData.Reaction reaction) {
        boolean liked = reaction == NpcGiftData.Reaction.LOVED || reaction == NpcGiftData.Reaction.LIKED;
        if (!liked || data.rewardPool().isEmpty() || npc.getRandom().nextDouble() * 100.0D >= data.rewardChance()) {
            return false;
        }
        int roll = npc.getRandom().nextInt(data.totalRewardWeight());
        for (NpcGiftReward reward : data.rewardPool()) {
            roll -= reward.weight();
            if (roll < 0) {
                int count = reward.min() + npc.getRandom().nextInt(reward.max() - reward.min() + 1);
                return drop(npc, player, reward.item(), count);
            }
        }
        return false;
    }

    /** Suelta los objetos entre el NPC y el jugador, divididos en montones válidos. */
    private static boolean drop(CnpcEntity npc, ServerPlayer player, String itemId, int count) {
        ResourceLocation id = ResourceLocation.tryParse(itemId);
        if (id == null || !BuiltInRegistries.ITEM.containsKey(id) || !(npc.level() instanceof ServerLevel level)) {
            return false;
        }
        Item item = BuiltInRegistries.ITEM.get(id);
        Vec3 toPlayer = player.position().subtract(npc.position());
        Vec3 direction = new Vec3(toPlayer.x, 0.0D, toPlayer.z);
        direction = direction.lengthSqr() < 0.01D ? new Vec3(0.0D, 0.0D, 1.0D) : direction.normalize();
        Vec3 origin = npc.position().add(direction.scale(0.75D)).add(0.0D, 0.8D, 0.0D);

        int remaining = count;
        while (remaining > 0) {
            ItemStack stack = new ItemStack(item);
            int amount = Math.min(remaining, Math.max(1, stack.getMaxStackSize()));
            stack.setCount(amount);
            remaining -= amount;
            ItemEntity entity = new ItemEntity(level, origin.x, origin.y, origin.z, stack);
            entity.setDeltaMovement(direction.scale(0.08D).add(0.0D, 0.18D, 0.0D));
            entity.setDefaultPickUpDelay();
            level.addFreshEntity(entity);
        }
        sound(npc, SoundEvents.ITEM_PICKUP, 0.8F, 1.0F);
        return true;
    }

    private static void playReaction(CnpcEntity npc, NpcGiftData.Reaction reaction) {
        switch (reaction) {
            case LOVED -> {
                particles(npc, ParticleTypes.HEART, 6);
                sound(npc, SoundEvents.VILLAGER_YES, 1.0F, 1.2F);
            }
            case LIKED -> {
                particles(npc, ParticleTypes.HAPPY_VILLAGER, 8);
                sound(npc, SoundEvents.EXPERIENCE_ORB_PICKUP, 0.6F, 1.1F);
            }
            case DISLIKED -> {
                particles(npc, ParticleTypes.ANGRY_VILLAGER, 4);
                sound(npc, SoundEvents.VILLAGER_NO, 1.0F, 1.0F);
            }
            case NEUTRAL -> {
            }
        }
    }

    private static void playLevelUp(CnpcEntity npc) {
        particles(npc, ParticleTypes.HEART, 12);
        sound(npc, SoundEvents.PLAYER_LEVELUP, 0.7F, 1.2F);
    }

    private static void particles(CnpcEntity npc, ParticleOptions type, int count) {
        if (npc.level() instanceof ServerLevel level) {
            level.sendParticles(type, npc.getX(), npc.getY() + 1.7D, npc.getZ(), count, 0.4D, 0.4D, 0.4D, 0.02D);
        }
    }

    private static void sound(CnpcEntity npc, SoundEvent sound, float volume, float pitch) {
        npc.level().playSound(null, npc.blockPosition(), sound, SoundSource.NEUTRAL, volume, pitch);
    }

    /** Muestra sobre la barra rápida el cambio y el progreso con ese NPC. */
    private static void showStatus(CnpcEntity npc, ServerPlayer player, NpcPlayerMemory memory, int change) {
        player.displayClientMessage(Component.literal(statusText(npc.getName().getString(), npc.getGiftData(), memory.friendshipPoints(), change)), true);
    }

    public static String statusText(String npcName, NpcGiftData data, int points, int change) {
        FriendshipLevel level = data.levelFor(points);
        String progress = level == FriendshipLevel.BEST_FRIEND
                ? points + " puntos"
                : points + "/" + data.threshold(level.ordinal() + 1);
        String delta = change == 0 ? "" : " " + (change > 0 ? "+" : "") + change;
        return "\u2764 " + npcName + delta + " | " + level.displayName() + " (" + progress + ")";
    }
}

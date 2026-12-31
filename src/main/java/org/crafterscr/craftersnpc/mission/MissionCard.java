package org.crafterscr.craftersnpc.mission;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/**
 * Lo que ve un jugador de una misión: solo el paso actual, para no revelar lo que viene.
 *
 * @param closerName NPC que entrega la recompensa
 */
public record MissionCard(int missionId, String name, ItemStack icon, State state, String text, String giverName, String closerName,
                          int step, int stepCount, List<Goal> goals, List<Mission.Reward> rewards, int experience, int friendship, Timing timing) {
    public enum State {
        /** El NPC la ofrece. */
        OFFERED,
        ACTIVE,
        /** Falta recoger la recompensa. */
        READY,
        COMPLETED
    }

    /**
     * @param limitMinutes tiempo límite, o 0
     * @param remainingSeconds lo que queda; solo cuenta mientras está en curso
     * @param failOnDeath si se falla al morir
     * @param waitSeconds cuánto falta para repetirla: 0 si ya se puede y -1 si no se repite
     */
    public record Timing(int limitMinutes, int remainingSeconds, boolean failOnDeath, long waitSeconds) {
    }

    /** Si el reloj está corriendo: se detiene cuando solo falta cobrar. */
    public boolean isTimed() {
        return state == State.ACTIVE && timing.limitMinutes() > 0;
    }

    /**
     * @param count avance que ve el jugador; al entregar incluye lo que ya lleva encima
     * @param isDone si ya se cumplió de verdad
     */
    public record Goal(MissionObjective objective, int count, String placeName, boolean isDone) {
        /** Ya reunió todo lo que le piden, pero falta dárselo al NPC. */
        public boolean isCollected() {
            return !isDone && objective.type() == MissionObjective.Type.DELIVER && count >= objective.required();
        }
    }

    /** Si ya reunió todo lo que pide el NPC de esta entrega, y no solo este objeto. */
    public boolean isDeliveryReady(Goal goal) {
        return goals.stream().filter(other -> sameDelivery(goal, other)).allMatch(other -> other.isDone() || other.isCollected());
    }

    public static boolean sameDelivery(Goal goal, Goal other) {
        return goal.objective().type() == MissionObjective.Type.DELIVER && other.objective().type() == MissionObjective.Type.DELIVER
                && goal.objective().npcId().equalsIgnoreCase(other.objective().npcId());
    }

    public boolean hasRewards() {
        return !rewards.isEmpty() || experience > 0 || friendship > 0;
    }

    public CompoundTag save(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        tag.putInt("Id", missionId);
        tag.putString("Name", name);
        tag.put("Icon", icon.save(registries));
        tag.putInt("State", state.ordinal());
        tag.putString("Text", text);
        tag.putString("Giver", giverName);
        tag.putString("Closer", closerName);
        tag.putInt("Step", step);
        tag.putInt("StepCount", stepCount);
        ListTag goalsTag = new ListTag();
        for (Goal goal : goals) {
            CompoundTag goalTag = goal.objective().save(registries);
            goalTag.putInt("Count", goal.count());
            goalTag.putString("PlaceName", goal.placeName());
            goalTag.putBoolean("Done", goal.isDone());
            goalsTag.add(goalTag);
        }
        tag.put("Goals", goalsTag);
        tag.put("Rewards", Mission.saveRewards(rewards, registries));
        tag.putInt("Experience", experience);
        tag.putInt("Friendship", friendship);
        tag.putInt("LimitMinutes", timing.limitMinutes());
        tag.putInt("Remaining", timing.remainingSeconds());
        tag.putBoolean("FailOnDeath", timing.failOnDeath());
        tag.putLong("Wait", timing.waitSeconds());
        return tag;
    }

    public static MissionCard load(CompoundTag tag, HolderLookup.Provider registries) {
        List<Goal> goals = new ArrayList<>();
        for (Tag value : tag.getList("Goals", Tag.TAG_COMPOUND)) {
            CompoundTag goalTag = (CompoundTag) value;
            goals.add(new Goal(MissionObjective.load(goalTag, registries), goalTag.getInt("Count"), goalTag.getString("PlaceName"),
                    goalTag.getBoolean("Done")));
        }
        State state = State.values()[Math.max(0, Math.min(State.values().length - 1, tag.getInt("State")))];
        return new MissionCard(tag.getInt("Id"), tag.getString("Name"), ItemStack.parseOptional(registries, tag.getCompound("Icon")), state,
                tag.getString("Text"), tag.getString("Giver"), tag.getString("Closer"), tag.getInt("Step"), tag.getInt("StepCount"),
                goals, Mission.loadRewards(tag, registries), tag.getInt("Experience"), tag.getInt("Friendship"),
                new Timing(tag.getInt("LimitMinutes"), tag.getInt("Remaining"), tag.getBoolean("FailOnDeath"), tag.getLong("Wait")));
    }
}

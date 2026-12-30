package org.crafterscr.craftersnpc.gift;

import net.minecraft.nbt.CompoundTag;

public record NpcGiftReward(String item, int min, int max, int weight) {
    public static final int MAX_COUNT = 999;
    public static final int MAX_WEIGHT = 1000;

    public NpcGiftReward {
        min = Math.max(1, Math.min(MAX_COUNT, min));
        max = Math.max(min, Math.min(MAX_COUNT, max));
        weight = Math.max(1, Math.min(MAX_WEIGHT, weight));
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putString("Item", item);
        tag.putInt("Min", min);
        tag.putInt("Max", max);
        tag.putInt("Weight", weight);
        return tag;
    }

    public static NpcGiftReward load(CompoundTag tag) {
        return new NpcGiftReward(tag.getString("Item"), tag.getInt("Min"), tag.getInt("Max"), tag.getInt("Weight"));
    }
}

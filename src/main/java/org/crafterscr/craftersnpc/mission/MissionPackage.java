package org.crafterscr.craftersnpc.mission;

import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;

import java.util.List;

/** El objeto que un NPC le da al jugador para llevárselo a otro. Lleva una marca para no confundirlo con uno normal. */
final class MissionPackage {
    private static final String TAG = "CraftersNpcMission";

    private MissionPackage() {
    }

    static void give(ServerPlayer player, Mission mission, MissionObjective objective) {
        ItemStack stack = objective.item().icon().copyWithCount(1);
        if (stack.isEmpty()) {
            return;
        }
        CompoundTag mark = new CompoundTag();
        mark.putInt("Mission", mission.id());
        mark.putInt("Objective", objective.id());
        CompoundTag data = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        data.put(TAG, mark);
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(data));
        if (!objective.packageName().isBlank()) {
            stack.set(DataComponents.CUSTOM_NAME, Component.literal(objective.packageName()));
        }
        player.getInventory().placeItemBackInInventory(stack);
    }

    static boolean has(ServerPlayer player, int missionId, int objectiveId) {
        return find(player, missionId, objectiveId) >= 0;
    }

    /** Quita el paquete. Devuelve false si el jugador no lo lleva encima. */
    static boolean take(ServerPlayer player, int missionId, int objectiveId) {
        int slot = find(player, missionId, objectiveId);
        if (slot < 0) {
            return false;
        }
        player.getInventory().setItem(slot, ItemStack.EMPTY);
        return true;
    }

    /** Quita todos los paquetes de una misión, al terminarla o abandonarla. */
    static void clear(ServerPlayer player, Mission mission) {
        for (MissionObjective objective : List.copyOf(mission.objectives())) {
            while (take(player, mission.id(), objective.id())) {
                /* take ya hizo el trabajo; puede haber más de uno si pidió otro. */
            }
        }
    }

    private static int find(ServerPlayer player, int missionId, int objectiveId) {
        for (int slot = 0; slot < player.getInventory().getContainerSize(); slot++) {
            ItemStack stack = player.getInventory().getItem(slot);
            CompoundTag mark = stack.isEmpty() ? new CompoundTag()
                    : stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag().getCompound(TAG);
            if (mark.getInt("Mission") == missionId && mark.getInt("Objective") == objectiveId) {
                return slot;
            }
        }
        return -1;
    }
}

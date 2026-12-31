package org.crafterscr.craftersnpc.client;

import org.crafterscr.craftersnpc.mission.MissionCard;
import org.crafterscr.craftersnpc.mission.MissionObjective;
import org.crafterscr.craftersnpc.mission.MissionText;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.SpawnEggItem;

/** Dibujo y textos cortos de un objetivo, para que se vean igual en la conversación, el diario y la pantalla. */
public final class MissionGoals {
    private MissionGoals() {
    }

    /** Lo que hay que conseguir o hacer, en dibujo. */
    public static ItemStack icon(MissionObjective objective) {
        return switch (objective.type()) {
            case DELIVER, CARRY -> objective.item().icon();
            case TALK -> new ItemStack(Items.PLAYER_HEAD);
            case GO -> new ItemStack(Items.COMPASS);
            case KILL -> mobIcon(objective.mob());
        };
    }

    /** Huevo del mob si tiene; si no, una espada. */
    private static ItemStack mobIcon(String mob) {
        ResourceLocation id = ResourceLocation.tryParse(mob);
        SpawnEggItem egg = mob.isEmpty() || id == null || !BuiltInRegistries.ENTITY_TYPE.containsKey(id) ? null
                : SpawnEggItem.byId(BuiltInRegistries.ENTITY_TYPE.get(id));
        return new ItemStack(egg == null ? Items.IRON_SWORD : egg);
    }

    public static String title(MissionCard.Goal goal) {
        MissionObjective objective = goal.objective();
        return switch (objective.type()) {
            case DELIVER -> objective.item().displayName().getString();
            case CARRY -> objective.packageName().isBlank() ? objective.item().displayName().getString() : objective.packageName();
            case TALK -> "Habla con " + objective.npcName();
            case GO -> "Ve a " + goal.placeName();
            case KILL -> "Mata: " + MissionText.mobName(objective.mob()).getString();
        };
    }

    /**
     * Aclaración en una segunda línea, o vacío.
     *
     * @param talking si se muestra mientras habla con un NPC, y no hace falta decirle que regrese
     */
    public static String detail(MissionCard card, MissionCard.Goal goal, boolean talking) {
        MissionObjective objective = goal.objective();
        if (goal.isDone()) {
            return "Hecho";
        }
        return switch (objective.type()) {
            case DELIVER -> !goal.isCollected() ? "Consíguelo para " + objective.npcName()
                    : talking || !card.isDeliveryReady(goal) ? "¡Ya lo tienes!" : "¡Ya tienes todo! Regresa con " + objective.npcName();
            case CARRY -> "Llévaselo a " + objective.npcName();
            case KILL -> goal.placeName().isBlank() ? "" : "En " + goal.placeName();
            case TALK, GO -> "";
        };
    }

    public static String counter(MissionCard.Goal goal) {
        int required = goal.objective().required();
        return required > 1 ? goal.count() + "/" + required : "";
    }
}

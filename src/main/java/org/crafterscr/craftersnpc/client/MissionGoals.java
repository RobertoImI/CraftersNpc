package org.crafterscr.craftersnpc.client;

import org.crafterscr.craftersnpc.mission.MissionCard;
import org.crafterscr.craftersnpc.mission.MissionObjective;
import org.crafterscr.craftersnpc.mission.MissionText;

import net.minecraft.client.gui.GuiGraphics;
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
            default -> objective.type().usesMob() ? mobIcon(objective)
                    : objective.item().isEmpty() ? icon(objective.type()) : objective.item().icon();
        };
    }

    /** Dibuja el mob del objetivo. Devuelve false si no lleva uno, y hay que usar icon. */
    public static boolean drawMob(GuiGraphics graphics, MissionObjective objective, int x, int y) {
        return objective.type().usesMob() && MobPortraits.draw(graphics, objective.mob(), x, y);
    }

    /** Dibujo que representa cada tipo de objetivo. */
    public static ItemStack icon(MissionObjective.Type type) {
        return new ItemStack(switch (type) {
            case TALK -> Items.OAK_SIGN;
            case DELIVER -> Items.CHEST;
            case CARRY -> Items.PAPER;
            case GO -> Items.COMPASS;
            case KILL -> Items.IRON_SWORD;
            case BREAK -> Items.IRON_PICKAXE;
            case PLACE -> Items.BRICKS;
            case CRAFT -> Items.CRAFTING_TABLE;
            case SMELT -> Items.FURNACE;
            case FISH -> Items.FISHING_ROD;
            case TAME -> Items.BONE;
            case BREED -> Items.WHEAT;
            case SHEAR -> Items.SHEARS;
            case CONSUME -> Items.BREAD;
            case USE -> Items.LEVER;
        });
    }

    /** Solo se ve si el mob no se puede dibujar: su huevo o, si no tiene, el dibujo del tipo de objetivo. */
    private static ItemStack mobIcon(MissionObjective objective) {
        ResourceLocation id = ResourceLocation.tryParse(objective.mob());
        SpawnEggItem egg = objective.mob().isEmpty() || id == null || !BuiltInRegistries.ENTITY_TYPE.containsKey(id) ? null
                : SpawnEggItem.byId(BuiltInRegistries.ENTITY_TYPE.get(id));
        return egg == null ? icon(objective.type()) : new ItemStack(egg);
    }

    public static String title(MissionCard.Goal goal) {
        MissionObjective objective = goal.objective();
        return switch (objective.type()) {
            case DELIVER -> objective.item().displayName().getString();
            case CARRY -> objective.packageName().isBlank() ? objective.item().displayName().getString() : objective.packageName();
            case TALK -> "Habla con " + objective.npcName();
            case GO -> "Ve a " + goal.placeName();
            default -> MissionText.action(objective).getString();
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
            case TALK, GO -> "";
            default -> goal.placeName().isBlank() ? "" : "En " + goal.placeName();
        };
    }

    public static String counter(MissionCard.Goal goal) {
        int required = goal.objective().required();
        return required > 1 ? goal.count() + "/" + required : "";
    }
}

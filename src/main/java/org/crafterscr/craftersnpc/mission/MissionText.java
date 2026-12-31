package org.crafterscr.craftersnpc.mission;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;

/** Textos de los objetivos. Usa los nombres del juego, así cada jugador los lee en su idioma. */
public final class MissionText {
    private MissionText() {
    }

    /** @param placeName nombre del lugar del objetivo, o vacío */
    public static Component describe(MissionObjective objective, String placeName) {
        String npc = objective.npcName().isBlank() ? "..." : objective.npcName();
        return switch (objective.type()) {
            case TALK -> Component.literal("Habla con " + npc);
            case DELIVER -> Component.literal("Lleva a " + npc + ": ").append(objective.item().displayName());
            case CARRY -> packageName(objective).append(" para " + npc);
            case GO -> Component.literal("Ve a " + (placeName.isBlank() ? "..." : placeName));
            default -> action(objective).append(objective.placeId() == 0 ? "" : " (en " + placeName + ")");
        };
    }

    /** Lo que hay que hacer, sin decir dónde: "Rompe: Mena de diamante". */
    public static MutableComponent action(MissionObjective objective) {
        String verb = objective.isHarvest() ? "Cosecha" : objective.type().verb();
        return Component.literal(verb + ": ").append(target(objective));
    }

    /** El mob, objeto o bloque del objetivo. */
    public static Component target(MissionObjective objective) {
        if (objective.type().usesMob()) {
            return objective.mob().isEmpty() && objective.type() != MissionObjective.Type.KILL ? Component.literal("cualquier animal") : mobName(objective.mob());
        }
        return objective.item().isEmpty() ? Component.literal(objective.type().allowsAnyItem() ? "cualquier cosa" : "...") : objective.item().displayName();
    }

    static MutableComponent packageName(MissionObjective objective) {
        return objective.packageName().isBlank() ? Component.empty().append(objective.item().displayName()) : Component.literal(objective.packageName());
    }

    public static Component mobName(String mob) {
        if (mob.isEmpty()) {
            return Component.literal("cualquier monstruo");
        }
        ResourceLocation id = ResourceLocation.tryParse(mob);
        if (id == null || !BuiltInRegistries.ENTITY_TYPE.containsKey(id)) {
            return Component.literal("mob no disponible");
        }
        EntityType<?> type = BuiltInRegistries.ENTITY_TYPE.get(id);
        return type.getDescription();
    }
}

package org.crafterscr.craftersnpc.client.gui;

import org.crafterscr.craftersnpc.client.MobPortraits;
import org.crafterscr.craftersnpc.mission.MissionObjective;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.horse.AbstractHorse;
import net.neoforged.neoforge.common.IShearable;

import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

/** Qué mobs se pueden domar, criar o esquilar, también los de otros mods, para no ofrecer objetivos imposibles. */
final class AnimalUses {
    /** Parecen animales domables o de cría, pero en Minecraft no se pueden domar así. */
    private static final Set<EntityType<?>> NOT_TAMABLE = Set.of(EntityType.CAMEL, EntityType.SKELETON_HORSE, EntityType.ZOMBIE_HORSE);
    /** No tienen crías, o ponen huevos y el juego no avisa de quién los crió. */
    private static final Set<EntityType<?>> NOT_BREEDABLE = Set.of(EntityType.TURTLE, EntityType.FROG, EntityType.SNIFFER, EntityType.MULE,
            EntityType.PARROT, EntityType.POLAR_BEAR, EntityType.SKELETON_HORSE, EntityType.ZOMBIE_HORSE);

    private static final Map<EntityType<?>, Set<MissionObjective.Type>> USES = new HashMap<>();

    private AnimalUses() {
    }

    static boolean allows(MissionObjective.Type goal, EntityType<?> type) {
        return goal == MissionObjective.Type.KILL || USES.computeIfAbsent(type, AnimalUses::find).contains(goal);
    }

    /** El tipo no dice qué clase de animal es, así que se mira en uno de muestra. */
    private static Set<MissionObjective.Type> find(EntityType<?> type) {
        Set<MissionObjective.Type> uses = EnumSet.noneOf(MissionObjective.Type.class);
        Entity sample = MobPortraits.sample(type);
        if (sample == null) {
            /* Si un mod no deja crear uno se ofrece igual, y decide quien edita la misión. */
            return EnumSet.of(MissionObjective.Type.TAME, MissionObjective.Type.BREED, MissionObjective.Type.SHEAR);
        }
        if ((sample instanceof TamableAnimal || sample instanceof AbstractHorse) && !NOT_TAMABLE.contains(type)) {
            uses.add(MissionObjective.Type.TAME);
        }
        if (sample instanceof Animal && !NOT_BREEDABLE.contains(type)) {
            uses.add(MissionObjective.Type.BREED);
        }
        if (sample instanceof IShearable) {
            uses.add(MissionObjective.Type.SHEAR);
        }
        return uses;
    }
}

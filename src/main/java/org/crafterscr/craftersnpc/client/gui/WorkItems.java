package org.crafterscr.craftersnpc.client.gui;

import org.crafterscr.craftersnpc.mission.MissionObjective;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.AbstractCookingRecipe;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FenceBlock;
import net.minecraft.world.level.block.RedStoneOreBlock;
import net.minecraft.world.level.block.StairBlock;

import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

/** Qué se puede elegir en cada tipo de objetivo: solo lo que el jugador podría hacer de verdad, también de otros mods. */
final class WorkItems {
    private static final Map<Class<?>, Boolean> REACTS = new HashMap<>();

    private WorkItems() {
    }

    /** @param fishing ids de lo que sale pescando, que solo conoce el servidor */
    static Predicate<ItemStack> possible(MissionObjective.Type type, Set<String> fishing) {
        return switch (type) {
            case BREAK, PLACE -> stack -> type.accepts(stack) && !isUnbreakable(stack);
            case USE -> stack -> stack.getItem() instanceof BlockItem item && reactsToClick(item.getBlock());
            case CRAFT -> recipeResults(recipe -> recipe instanceof CraftingRecipe);
            case SMELT -> recipeResults(recipe -> recipe instanceof AbstractCookingRecipe && recipe.getType() != RecipeType.CAMPFIRE_COOKING);
            case FISH -> stack -> fishing.contains(BuiltInRegistries.ITEM.getKey(stack.getItem()).toString());
            default -> type::accepts;
        };
    }

    static String title(MissionObjective.Type type) {
        return switch (type) {
            case BREAK -> "¿Qué hay que romper o cosechar?";
            case PLACE -> "¿Qué hay que colocar?";
            case CRAFT -> "¿Qué hay que fabricar?";
            case SMELT -> "¿Qué hay que sacar del horno?";
            case FISH -> "¿Qué hay que pescar?";
            case CONSUME -> "¿Qué hay que comer o beber?";
            case USE -> "¿Con qué bloque hay que interactuar?";
            default -> type.displayName();
        };
    }

    private static boolean isUnbreakable(ItemStack stack) {
        return stack.getItem() instanceof BlockItem item && item.getBlock().defaultDestroyTime() < 0.0F;
    }

    private static Predicate<ItemStack> recipeResults(Predicate<Recipe<?>> wanted) {
        ClientLevel level = Minecraft.getInstance().level;
        Set<Item> results = new HashSet<>();
        for (RecipeHolder<?> holder : level.getRecipeManager().getRecipes()) {
            if (wanted.test(holder.value())) {
                try {
                    results.add(holder.value().getResultItem(level.registryAccess()).getItem());
                } catch (RuntimeException exception) {
                    /* Una receta de otro mod que no sabe decir su resultado: se omite solo esa. */
                }
            }
        }
        return stack -> results.contains(stack.getItem());
    }

    /** Si hace algo al darle clic derecho, como un cofre, una puerta o una campana. */
    private static boolean reactsToClick(Block block) {
        /* Responden al clic solo para atar un animal o brillar, o no se abren a mano. */
        if (block instanceof FenceBlock || block instanceof RedStoneOreBlock || block instanceof StairBlock || block == Blocks.IRON_DOOR || block == Blocks.IRON_TRAPDOOR) {
            return false;
        }
        return REACTS.computeIfAbsent(block.getClass(), WorkItems::definesClick);
    }

    /** El juego no lo dice, pero todo bloque que reacciona escribe su propia versión de uno de estos dos métodos. */
    private static boolean definesClick(Class<?> blockClass) {
        try {
            for (Class<?> current = blockClass; current != null && current != Block.class; current = current.getSuperclass()) {
                for (Method method : current.getDeclaredMethods()) {
                    if (method.getName().equals("useWithoutItem") || method.getName().equals("useItemOn")) {
                        return true;
                    }
                }
            }
            return false;
        } catch (LinkageError error) {
            /* Bloque de un mod que menciona otro que no está instalado: se ofrece por si acaso. */
            return true;
        }
    }
}

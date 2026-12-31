package org.crafterscr.craftersnpc.client.gui;

import org.crafterscr.craftersnpc.client.MissionGoals;
import org.crafterscr.craftersnpc.conversation.NpcConversation;
import org.crafterscr.craftersnpc.conversation.NpcConversation.MissionCondition;
import org.crafterscr.craftersnpc.entity.ModEntities;
import org.crafterscr.craftersnpc.mission.MissionObjective;
import org.crafterscr.craftersnpc.mission.MissionPlace;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.DefaultAttributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.SpawnEggItem;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.IntConsumer;

/** Listas para elegir NPC, mob, lugar o tipo de objetivo en el editor de misiones. */
final class MissionChoices {
    private MissionChoices() {
    }

    private static void open(Screen screen) {
        Minecraft.getInstance().setScreen(screen);
    }

    static void pickType(Screen parent, MissionObjective.Type current, Consumer<MissionObjective.Type> onPick) {
        List<SearchListScreen.Entry> entries = new ArrayList<>();
        MissionObjective.Group group = null;
        for (MissionObjective.Type type : MissionObjective.Type.values()) {
            if (type.group() != group) {
                group = type.group();
                entries.add(SearchListScreen.Entry.heading(group.displayName()));
            }
            String detail = switch (type) {
                case TALK -> "Conversar con un NPC";
                case DELIVER -> "Conseguir objetos y dárselos a un NPC";
                case CARRY -> "La misión da algo para llevárselo a otro NPC";
                case GO -> "Llegar a un sitio, con el radio que elijas";
                case KILL -> "De Minecraft o de cualquier mod";
                case BREAK -> "Minar, talar o cosechar";
                case PLACE -> "Construir o plantar";
                case CRAFT -> "En la mesa o en el inventario";
                case SMELT -> "Horno, ahumador o alto horno";
                case FISH -> "Un pez concreto o lo que salga";
                case TAME -> "Lobos, gatos, caballos...";
                case BREED -> "Darles de comer para que tengan crías";
                case SHEAR -> "Ovejas y demás, con tijeras";
                case CONSUME -> "Comida, bebida o una poción";
                case USE -> "Abrir un cofre, tocar una campana...";
            };
            entries.add(new SearchListScreen.Entry(MissionGoals.icon(type), type.displayName(), detail, type == current, () -> onPick.accept(type)));
        }
        open(new SearchListScreen(parent, "¿Qué hay que hacer?", "", entries));
    }

    /** Lo que conviene saber al configurar cada tipo, o vacío. */
    static String help(MissionObjective.Type type) {
        return switch (type) {
            case BREAK -> "No cuentan los bloques que puso un jugador. Los cultivos cuentan si ya maduraron.";
            case PLACE -> "Si el jugador quita uno de los que puso, se le resta. Elige semillas para pedir que plante.";
            case CRAFT -> "Cuenta cada objeto que sale: un tronco da 4 tablas.";
            case SMELT -> "Cuenta cuando el jugador lo saca del horno.";
            case FISH -> "Solo salen cosas que se pueden pescar. Sin elegir nada, vale cualquiera.";
            case CONSUME -> "Sin elegir nada, vale cualquier comida o bebida.";
            case SHEAR -> "Cuenta cada animal, no la lana que suelta.";
            case BREED -> "Cuenta cada cría.";
            case USE -> "Dar clic derecho a ese bloque: abrir un cofre, jalar una palanca, tocar una campana... Cuenta cada clic.";
            default -> "";
        };
    }

    static void pickNpc(Screen parent, MissionLibrary library, String title, String currentId, Consumer<MissionLibrary.Npc> onPick) {
        List<SearchListScreen.Entry> entries = library.npcs().stream()
                .sorted(Comparator.comparing((MissionLibrary.Npc npc) -> !npc.loaded()).thenComparing(MissionLibrary.Npc::name))
                .map(npc -> new SearchListScreen.Entry(new ItemStack(Items.PLAYER_HEAD), npc.name(),
                        npc.loaded() ? "ID: " + npc.id() : "ID: " + npc.id() + " (lejos)", npc.id().equalsIgnoreCase(currentId), () -> onPick.accept(npc)))
                .toList();
        open(new SearchListScreen(parent, title, "No hay NPCs en este mundo. Crea uno primero.", entries));
    }

    /** Todos los seres vivos registrados, así también aparecen los de otros mods. */
    static void pickMob(Screen parent, MissionObjective.Type goal, String current, Consumer<String> onPick) {
        List<SearchListScreen.Entry> entries = new ArrayList<>();
        for (EntityType<?> type : BuiltInRegistries.ENTITY_TYPE) {
            if (type == EntityType.PLAYER || type == EntityType.ARMOR_STAND || type == ModEntities.CNPC.get() || !DefaultAttributes.hasSupplier(type) || !AnimalUses.allows(goal, type)) {
                continue;
            }
            String id = BuiltInRegistries.ENTITY_TYPE.getKey(type).toString();
            SpawnEggItem egg = SpawnEggItem.byId(type);
            entries.add(new SearchListScreen.Entry(egg == null ? ItemStack.EMPTY : new ItemStack(egg), type.getDescription().getString(), id,
                    id.equals(current), () -> onPick.accept(id), id));
        }
        entries.sort(Comparator.comparing(entry -> ItemEntryView.normalize(entry.label())));
        boolean kill = goal == MissionObjective.Type.KILL;
        entries.add(0, new SearchListScreen.Entry(MissionGoals.icon(goal), kill ? "Cualquier monstruo" : "Cualquier animal",
                kill ? "zombis, esqueletos y demás" : "", current.isEmpty(), () -> onPick.accept("")));
        open(new SearchListScreen(parent, kill ? "¿Qué mob hay que matar?" : "¿Qué animal?", "", entries));
    }

    /** @param anywhere texto para "ningún lugar", o vacío si es obligatorio elegir uno */
    static void pickPlace(Screen parent, MissionLibrary library, int currentId, String anywhere, IntConsumer onPick) {
        List<SearchListScreen.Entry> entries = new ArrayList<>();
        if (!anywhere.isEmpty()) {
            entries.add(new SearchListScreen.Entry(new ItemStack(Items.MAP), anywhere, "", currentId == 0, () -> onPick.accept(0)));
        }
        for (MissionPlace place : library.places()) {
            entries.add(new SearchListScreen.Entry(new ItemStack(Items.COMPASS), place.name(), MissionLibrary.describe(place), place.id() == currentId, () -> onPick.accept(place.id())));
        }
        open(new SearchListScreen(parent, "¿Qué lugar?", "Aún no hay lugares. Párate donde quieras y crea uno.", entries)
                .withButton("+ Crear aquí", () -> open(new MissionPlacesScreen(parent, library, true, onPick)))
                .withButton("Editar lugares", () -> open(new MissionPlacesScreen(parent, library, false, null))));
    }

    /** @param editedId misión que se está editando, que no puede ir después de sí misma */
    static void pickPrevious(Screen parent, MissionLibrary library, int editedId, int currentId, IntConsumer onPick) {
        List<SearchListScreen.Entry> entries = new ArrayList<>();
        entries.add(new SearchListScreen.Entry(new ItemStack(Items.LIME_DYE), "Ninguna", "Se ofrece desde el principio", currentId == 0, () -> onPick.accept(0)));
        for (MissionLibrary.NamedMission mission : library.missions()) {
            if (mission.id() != editedId) {
                entries.add(new SearchListScreen.Entry(new ItemStack(Items.WRITABLE_BOOK), mission.name(), "", mission.id() == currentId, () -> onPick.accept(mission.id())));
            }
        }
        open(new SearchListScreen(parent, "¿Qué misión va antes?", "", entries));
    }

    /** Elige cuándo aparece una respuesta de conversación, según el avance de una misión. */
    static void pickCondition(Screen parent, ListTag missions, NpcConversation.Option option) {
        List<SearchListScreen.Entry> entries = new ArrayList<>();
        entries.add(new SearchListScreen.Entry(new ItemStack(Items.LIME_DYE), "Siempre", "No depende de ninguna misión",
                option.missionCondition() == MissionCondition.NONE, () -> option.setMissionCondition(0, MissionCondition.NONE)));
        for (Tag value : missions) {
            CompoundTag tag = (CompoundTag) value;
            int id = tag.getInt("Id");
            for (MissionCondition condition : MissionCondition.values()) {
                if (condition != MissionCondition.NONE) {
                    entries.add(new SearchListScreen.Entry(new ItemStack(Items.WRITABLE_BOOK), tag.getString("Name"), condition.displayName(),
                            option.missionId() == id && option.missionCondition() == condition, () -> option.setMissionCondition(id, condition)));
                }
            }
        }
        open(new SearchListScreen(parent, "¿Cuándo aparece esta respuesta?", "", entries));
    }
}

package org.crafterscr.craftersnpc.mission;

import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.UseAnim;
import net.neoforged.neoforge.common.Tags;

import java.util.Locale;

/** Una cosa que hay que hacer en una misión. El id no cambia aunque se reordene, para no perder el progreso. */
public final class MissionObjective {
    public static final int MAX_AMOUNT = 9999;
    public static final int MAX_PLAYER_TEXT = 50;
    public static final int MAX_NPC_TEXT = 400;
    public static final int MAX_PACKAGE_NAME = 40;

    /** Para ordenar la lista del editor. */
    public enum Group {
        NPCS("Con NPCs"), WORLD("Lugares y mobs"), WORK("Trabajo"), ANIMALS("Animales"), ACTIONS("Acciones");

        private final String displayName;

        Group(String displayName) {
            this.displayName = displayName;
        }

        public String displayName() {
            return displayName;
        }
    }

    public enum Type {
        TALK(Group.NPCS, "Hablar con", ""), DELIVER(Group.NPCS, "Entregar", ""), CARRY(Group.NPCS, "Llevar paquete", ""),
        GO(Group.WORLD, "Ir a un lugar", ""), KILL(Group.WORLD, "Matar mobs", "Mata"),
        BREAK(Group.WORK, "Romper bloques", "Rompe"), PLACE(Group.WORK, "Colocar bloques", "Coloca"), CRAFT(Group.WORK, "Fabricar", "Fabrica"),
        SMELT(Group.WORK, "Cocinar en horno", "Cocina"), FISH(Group.WORK, "Pescar", "Pesca"),
        TAME(Group.ANIMALS, "Domar", "Doma"), BREED(Group.ANIMALS, "Criar", "Cría"), SHEAR(Group.ANIMALS, "Esquilar", "Esquila"),
        CONSUME(Group.ACTIONS, "Comer o beber", "Come o bebe"), USE(Group.ACTIONS, "Interactuar", "Interactúa con");

        private final Group group;
        private final String displayName;
        private final String verb;

        Type(Group group, String displayName, String verb) {
            this.group = group;
            this.displayName = displayName;
            this.verb = verb;
        }

        public Group group() {
            return group;
        }

        /** Con lo que empieza su texto para el jugador: "Mata", "Rompe"... Vacío si no lleva. */
        String verb() {
            return verb;
        }

        public String displayName() {
            return displayName;
        }

        /** Se cumple hablando con un NPC. */
        public boolean usesNpc() {
            return group == Group.NPCS;
        }

        public boolean usesAmount() {
            return this != TALK && this != CARRY && this != GO;
        }

        public boolean usesMob() {
            return this == KILL || group == Group.ANIMALS;
        }

        /** Se hace con un objeto o bloque, sin tener que entregarlo. */
        public boolean usesWorkItem() {
            return group == Group.WORK || group == Group.ACTIONS;
        }

        /** Puede dejarse sin elegir el objeto: vale cualquiera. */
        public boolean allowsAnyItem() {
            return this == FISH || this == CONSUME;
        }

        /** Se puede pedir que ocurra en un lugar concreto. */
        public boolean allowsPlace() {
            return this != GO && !usesNpc();
        }

        /** Distingue, por ejemplo, una poción de otra. De un bloque solo importa cuál es. */
        private boolean usesDetails() {
            return this == CRAFT || this == FISH || this == CONSUME;
        }

        /** Si tiene sentido pedir este objeto. */
        public boolean accepts(ItemStack stack) {
            return switch (this) {
                case BREAK -> stack.getItem() instanceof BlockItem || isCrop(stack);
                case PLACE, USE -> stack.getItem() instanceof BlockItem;
                case CONSUME -> stack.getUseAnimation() == UseAnim.EAT || stack.getUseAnimation() == UseAnim.DRINK;
                default -> true;
            };
        }

        private static boolean isCrop(ItemStack stack) {
            return stack.is(Tags.Items.CROPS);
        }

        private static Type byName(String name) {
            for (Type type : values()) {
                if (type.name().equals(name.toUpperCase(Locale.ROOT))) {
                    return type;
                }
            }
            return TALK;
        }
    }

    private final int id;
    private Type type;
    private boolean together;
    private String npcId = "";
    private String npcName = "";
    private MissionItem item = MissionItem.NONE;
    private int amount = 1;
    private String packageName = "";
    private String mob = "";
    private int placeId;
    private String playerText = "";
    private String npcText = "";

    MissionObjective(int id, Type type) {
        this.id = id;
        this.type = type;
    }

    public int id() {
        return id;
    }

    public Type type() {
        return type;
    }

    /** Quita lo que ya estaba elegido si no sirve para el nuevo tipo. */
    public void setType(Type type) {
        if (type == this.type) {
            return;
        }
        this.type = type;
        if (type.usesMob()) {
            mob = "";
        }
        if (type.usesWorkItem()) {
            setItem(item.isAnyOf(type::accepts) ? item : MissionItem.NONE);
        }
    }

    /** Se hace al mismo tiempo que el anterior, en cualquier orden. */
    public boolean isTogether() {
        return together;
    }

    public void setTogether(boolean together) {
        this.together = together;
    }

    public String npcId() {
        return npcId;
    }

    public String npcName() {
        return npcName.isBlank() ? npcId : npcName;
    }

    public void setNpc(String id, String name) {
        npcId = id;
        npcName = name;
    }

    /** Lo que hay que entregar, romper, fabricar... o el objeto que hace de paquete. */
    public MissionItem item() {
        return item;
    }

    public void setItem(MissionItem item) {
        this.item = type.usesWorkItem() && !type.usesDetails() ? item.withoutDetails() : item;
    }

    public int amount() {
        return amount;
    }

    public void setAmount(int amount) {
        this.amount = Math.max(1, Math.min(MAX_AMOUNT, amount));
    }

    public String packageName() {
        return packageName;
    }

    public void setPackageName(String packageName) {
        this.packageName = Mission.limit(packageName, MAX_PACKAGE_NAME);
    }

    /** Mob que hay que matar, domar... ("minecraft:zombie"). Vacío = cualquier monstruo o animal. */
    public String mob() {
        return mob;
    }

    public void setMob(String mob) {
        this.mob = mob;
    }

    /** Lugar al que ir, o donde hay que hacerlo. 0 = ninguno. */
    public int placeId() {
        return placeId;
    }

    public void setPlaceId(int placeId) {
        this.placeId = placeId;
    }

    /** Respuesta que elige el jugador. Vacío = una automática. */
    public String playerText() {
        return playerText;
    }

    public void setPlayerText(String text) {
        playerText = Mission.limit(text, MAX_PLAYER_TEXT);
    }

    /** Lo que contesta el NPC al cumplirlo. Vacío = una automática. */
    public String npcText() {
        return npcText;
    }

    public void setNpcText(String text) {
        npcText = Mission.limit(text, MAX_NPC_TEXT);
    }

    public int required() {
        return type.usesAmount() ? amount : 1;
    }

    /** Lo que falta por configurar, o vacío. Los NPCs y lugares los comprueba el servidor. */
    public String problem() {
        if (type.usesNpc() && npcId.isBlank()) {
            return "elige con qué NPC";
        }
        if ((type == Type.DELIVER || type == Type.CARRY) && item.icon().isEmpty()) {
            return item.isEmpty() ? "elige el objeto" : "el objeto ya no existe";
        }
        if (type == Type.GO && placeId == 0) {
            return "elige el lugar";
        }
        if (type.usesWorkItem()) {
            return itemProblem();
        }
        return type.usesMob() && !mobExists() ? "ese mob ya no existe" : "";
    }

    private String itemProblem() {
        if (item.isEmpty()) {
            return type.allowsAnyItem() ? "" : type == Type.CRAFT || type == Type.SMELT ? "elige el objeto" : "elige el bloque";
        }
        if (item.icon().isEmpty()) {
            return "el objeto ya no existe";
        }
        return item.isAnyOf(type::accepts) ? "" : type == Type.CONSUME ? "eso no se come ni se bebe" : "eso no es un bloque";
    }

    /** Un cultivo que se cosecha, como el trigo, y no un bloque cualquiera. */
    boolean isHarvest() {
        return type == Type.BREAK && Type.isCrop(item.icon());
    }

    private boolean mobExists() {
        ResourceLocation mobId = ResourceLocation.tryParse(mob);
        return mob.isEmpty() || mobId != null && BuiltInRegistries.ENTITY_TYPE.containsKey(mobId);
    }

    CompoundTag save(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        tag.putInt("Id", id);
        tag.putString("Type", type.name());
        tag.putBoolean("Together", together);
        tag.putString("Npc", npcId);
        tag.putString("NpcName", npcName);
        tag.put("Item", item.save(registries));
        tag.putInt("Amount", amount);
        tag.putString("PackageName", packageName);
        tag.putString("Mob", mob);
        tag.putInt("Place", placeId);
        tag.putString("PlayerText", playerText);
        tag.putString("NpcText", npcText);
        return tag;
    }

    static MissionObjective load(CompoundTag tag, HolderLookup.Provider registries) {
        MissionObjective objective = new MissionObjective(tag.getInt("Id"), Type.byName(tag.getString("Type")));
        objective.together = tag.getBoolean("Together");
        objective.npcId = Mission.limit(tag.getString("Npc"), 64);
        objective.npcName = Mission.limit(tag.getString("NpcName"), 64);
        objective.item = MissionItem.load(tag.getCompound("Item"), registries);
        objective.setAmount(tag.getInt("Amount"));
        objective.setPackageName(tag.getString("PackageName"));
        objective.mob = tag.getString("Mob");
        objective.placeId = tag.getInt("Place");
        objective.setPlayerText(tag.getString("PlayerText"));
        objective.setNpcText(tag.getString("NpcText"));
        return objective;
    }
}

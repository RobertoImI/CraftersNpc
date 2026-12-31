package org.crafterscr.craftersnpc.mission;

import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;

import java.util.Locale;

/** Una cosa que hay que hacer en una misión. El id no cambia aunque se reordene, para no perder el progreso. */
public final class MissionObjective {
    public static final int MAX_AMOUNT = 9999;
    public static final int MAX_PLAYER_TEXT = 50;
    public static final int MAX_NPC_TEXT = 400;
    public static final int MAX_PACKAGE_NAME = 40;

    public enum Type {
        TALK("Hablar con"), DELIVER("Entregar"), CARRY("Llevar paquete"), GO("Ir a un lugar"), KILL("Matar mobs");

        private final String displayName;

        Type(String displayName) {
            this.displayName = displayName;
        }

        public String displayName() {
            return displayName;
        }

        /** Se cumple hablando con un NPC. */
        public boolean usesNpc() {
            return this == TALK || this == DELIVER || this == CARRY;
        }

        public boolean usesAmount() {
            return this == DELIVER || this == KILL;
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

    public void setType(Type type) {
        this.type = type;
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

    /** Lo que hay que entregar, o el objeto que hace de paquete. */
    public MissionItem item() {
        return item;
    }

    public void setItem(MissionItem item) {
        this.item = item;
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

    /** Mob que hay que matar ("minecraft:zombie"). Vacío = cualquier monstruo. */
    public String mob() {
        return mob;
    }

    public void setMob(String mob) {
        this.mob = mob;
    }

    /** Lugar al que ir, o donde deben morir los mobs. 0 = ninguno. */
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
        return type == Type.KILL && !mobExists() ? "ese mob ya no existe" : "";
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

package org.crafterscr.craftersnpc.mission;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/** Una misión: quién la da, sus objetivos en orden, lo que dicen los NPCs y los premios. */
public final class Mission {
    public static final int MAX_NAME_LENGTH = 40;
    public static final int MAX_TEXT_LENGTH = 400;
    public static final int MAX_OBJECTIVES = 20;
    /** Objetivos a la vez: son los que caben en la ventana de conversación. */
    public static final int MAX_TOGETHER = 8;
    public static final int MAX_REWARDS = 6;
    public static final int MAX_REWARD_AMOUNT = 999;
    public static final int MAX_EXPERIENCE = 100_000;
    public static final int MAX_FRIENDSHIP = 1000;

    /** Textos de quien da la misión. Si uno está vacío se usa el automático. */
    public enum Text {
        OFFER("Al ofrecerla", "Tengo un encargo para ti, @player. ¿Me ayudas?"),
        ACCEPT("Si la acepta", "¡Gracias, @player! Cuento contigo."),
        REMINDER("Si vuelve sin terminar", "¿Cómo vas con lo que te pedí?"),
        FINISH("Al terminarla", "¡Excelente trabajo, @player! Esto es para ti.");

        private final String displayName;
        private final String automatic;

        Text(String displayName, String automatic) {
            this.displayName = displayName;
            this.automatic = automatic;
        }

        public String displayName() {
            return displayName;
        }

        public String automatic() {
            return automatic;
        }
    }

    public static final class Reward {
        private ItemStack item;
        private int amount;

        public Reward(ItemStack item, int amount) {
            this.item = item.copyWithCount(1);
            setAmount(amount);
        }

        public ItemStack item() {
            return item;
        }

        public void setItem(ItemStack item) {
            this.item = item.copyWithCount(1);
        }

        public int amount() {
            return amount;
        }

        public void setAmount(int amount) {
            this.amount = Math.max(1, Math.min(MAX_REWARD_AMOUNT, amount));
        }
    }

    private int id;
    private String name = "";
    private ItemStack icon = ItemStack.EMPTY;
    private boolean enabled;
    private String giverId = "";
    private String giverName = "";
    private String description = "";
    private final Map<Text, String> texts = new EnumMap<>(Text.class);
    private final List<MissionObjective> objectives = new ArrayList<>();
    private final List<Reward> rewards = new ArrayList<>();
    private int experience;
    private int friendship;
    private boolean instantReward;
    private MissionRules rules = new MissionRules();

    public Mission(int id, String name) {
        this.id = id;
        setName(name);
    }

    public int id() {
        return id;
    }

    void setId(int id) {
        this.id = id;
    }

    public String name() {
        return name;
    }

    public void setName(String name) {
        this.name = limit(name, MAX_NAME_LENGTH);
    }

    public ItemStack icon() {
        return icon.isEmpty() ? new ItemStack(Items.WRITABLE_BOOK) : icon;
    }

    public void setIcon(ItemStack icon) {
        this.icon = icon.copyWithCount(1);
    }

    /** Apagada no se ofrece, pero quien ya la tiene puede terminarla. */
    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public String giverId() {
        return giverId;
    }

    public String giverName() {
        return giverName.isBlank() ? giverId : giverName;
    }

    public void setGiver(String id, String name) {
        giverId = id;
        giverName = name;
    }

    /** Resumen para el diario. Vacío = se usa lo que dijo el NPC al ofrecerla. */
    public String description() {
        return description;
    }

    public void setDescription(String description) {
        this.description = limit(description, MAX_TEXT_LENGTH);
    }

    public String journalText() {
        return description.isBlank() ? textOrAutomatic(Text.OFFER) : description;
    }

    public String text(Text type) {
        return texts.getOrDefault(type, "");
    }

    public String textOrAutomatic(Text type) {
        String text = text(type);
        return text.isBlank() ? type.automatic() : text;
    }

    public void setText(Text type, String text) {
        texts.put(type, limit(text, MAX_TEXT_LENGTH));
    }

    public List<MissionObjective> objectives() {
        return objectives;
    }

    public MissionObjective findObjective(int objectiveId) {
        return objectives.stream().filter(objective -> objective.id() == objectiveId).findFirst().orElse(null);
    }

    /** Devuelve null si ya se llegó al máximo. */
    public MissionObjective addObjective(MissionObjective.Type type) {
        if (objectives.size() >= MAX_OBJECTIVES) {
            return null;
        }
        int next = objectives.stream().mapToInt(MissionObjective::id).max().orElse(0) + 1;
        MissionObjective objective = new MissionObjective(next, type);
        objectives.add(objective);
        return objective;
    }

    /** Objetivos agrupados en pasos: los de un mismo paso se hacen en cualquier orden. */
    public List<List<MissionObjective>> steps() {
        List<List<MissionObjective>> steps = new ArrayList<>();
        for (MissionObjective objective : objectives) {
            boolean joins = objective.isTogether() && !steps.isEmpty() && steps.get(steps.size() - 1).size() < MAX_TOGETHER;
            if (!joins) {
                steps.add(new ArrayList<>());
            }
            steps.get(steps.size() - 1).add(objective);
        }
        return steps;
    }

    /** Todo lo que se le entrega a la vez al mismo NPC en ese paso, contando el propio objetivo. */
    public List<MissionObjective> deliveryGroup(MissionObjective objective) {
        for (List<MissionObjective> step : steps()) {
            if (step.contains(objective)) {
                return step.stream().filter(other -> other.type() == MissionObjective.Type.DELIVER && other.npcId().equalsIgnoreCase(objective.npcId())).toList();
            }
        }
        return List.of();
    }

    /** Pide otro objeto en la misma entrega. Devuelve null si ya no cabe. */
    public MissionObjective addToDelivery(MissionObjective objective) {
        List<MissionObjective> step = steps().stream().filter(candidate -> candidate.contains(objective)).findFirst().orElse(List.of());
        MissionObjective added = step.size() >= MAX_TOGETHER ? null : addObjective(MissionObjective.Type.DELIVER);
        if (added != null) {
            added.setNpc(objective.npcId(), objective.npcName());
            added.setTogether(true);
            objectives.remove(added);
            objectives.add(objectives.indexOf(objective) + 1, added);
        }
        return added;
    }

    /** NPC que entrega la recompensa: el del último paso o, si ese paso no tiene NPC, quien dio la misión. */
    public String closerId() {
        MissionObjective closer = closer();
        return closer == null ? giverId : closer.npcId();
    }

    public String closerName() {
        MissionObjective closer = closer();
        return closer == null ? giverName() : closer.npcName();
    }

    /** Si lo último que hay que hacer es ver a un NPC: la recompensa la da él en ese momento. */
    public boolean endsWithNpc() {
        return closer() != null;
    }

    /** Lo que eligió el editor. Solo se aplica si no termina con un NPC. */
    public boolean isInstantReward() {
        return instantReward;
    }

    public void setInstantReward(boolean instantReward) {
        this.instantReward = instantReward;
    }

    /** La recompensa se recibe al cumplir lo último, sin volver con nadie. */
    public boolean paysInstantly() {
        return instantReward && !endsWithNpc() && !objectives.isEmpty();
    }

    private MissionObjective closer() {
        List<List<MissionObjective>> steps = steps();
        MissionObjective closer = null;
        if (!steps.isEmpty()) {
            for (MissionObjective objective : steps.get(steps.size() - 1)) {
                closer = objective.type().usesNpc() ? objective : closer;
            }
        }
        return closer;
    }

    public List<Reward> rewards() {
        return rewards;
    }

    public MissionRules rules() {
        return rules;
    }

    public int experience() {
        return experience;
    }

    public void setExperience(int experience) {
        this.experience = clamp(experience, MAX_EXPERIENCE);
    }

    public int friendship() {
        return friendship;
    }

    public void setFriendship(int friendship) {
        this.friendship = clamp(friendship, MAX_FRIENDSHIP);
    }

    /** Lo primero que falta para poder ofrecerla, o vacío si está completa. */
    public String problem() {
        if (name.isBlank()) {
            return "Falta el nombre.";
        }
        if (giverId.isBlank()) {
            return "Falta elegir quién la da.";
        }
        if (objectives.isEmpty()) {
            return "Añade al menos un objetivo.";
        }
        for (int index = 0; index < objectives.size(); index++) {
            String problem = objectives.get(index).problem();
            if (!problem.isEmpty()) {
                return "Objetivo " + (index + 1) + ": " + problem + ".";
            }
        }
        return "";
    }

    /** Actualiza las referencias a un NPC que cambió de ID. Devuelve true si había alguna. */
    boolean renameNpc(String previousId, String newId) {
        boolean changed = false;
        if (giverId.equalsIgnoreCase(previousId)) {
            giverId = newId;
            changed = true;
        }
        for (MissionObjective objective : objectives) {
            if (objective.npcId().equalsIgnoreCase(previousId)) {
                objective.setNpc(newId, objective.npcName());
                changed = true;
            }
        }
        return changed;
    }

    public CompoundTag save(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        tag.putInt("Id", id);
        tag.putString("Name", name);
        if (!icon.isEmpty()) {
            tag.put("Icon", icon.save(registries));
        }
        tag.putBoolean("Enabled", enabled);
        tag.putString("Giver", giverId);
        tag.putString("GiverName", giverName);
        tag.putString("Description", description);
        CompoundTag textsTag = new CompoundTag();
        texts.forEach((type, text) -> {
            if (!text.isEmpty()) {
                textsTag.putString(type.name(), text);
            }
        });
        tag.put("Texts", textsTag);
        ListTag objectivesTag = new ListTag();
        objectives.forEach(objective -> objectivesTag.add(objective.save(registries)));
        tag.put("Objectives", objectivesTag);
        tag.put("Rewards", saveRewards(rewards, registries));
        tag.putInt("Experience", experience);
        tag.putInt("Friendship", friendship);
        tag.putBoolean("InstantReward", instantReward);
        tag.put("Rules", rules.save());
        return tag;
    }

    public static Mission load(CompoundTag tag, HolderLookup.Provider registries) {
        Mission mission = new Mission(tag.getInt("Id"), tag.getString("Name"));
        mission.icon = ItemStack.parseOptional(registries, tag.getCompound("Icon"));
        mission.enabled = tag.getBoolean("Enabled");
        mission.giverId = limit(tag.getString("Giver"), 64);
        mission.giverName = limit(tag.getString("GiverName"), 64);
        mission.setDescription(tag.getString("Description"));
        CompoundTag textsTag = tag.getCompound("Texts");
        for (Text type : Text.values()) {
            mission.setText(type, textsTag.getString(type.name()));
        }
        for (Tag value : tag.getList("Objectives", Tag.TAG_COMPOUND)) {
            MissionObjective objective = MissionObjective.load((CompoundTag) value, registries);
            if (mission.objectives.size() < MAX_OBJECTIVES && objective.id() > 0 && mission.findObjective(objective.id()) == null) {
                mission.objectives.add(objective);
            }
        }
        mission.rewards.addAll(loadRewards(tag, registries));
        mission.setExperience(tag.getInt("Experience"));
        mission.setFriendship(tag.getInt("Friendship"));
        mission.instantReward = tag.getBoolean("InstantReward");
        mission.rules = MissionRules.load(tag.getCompound("Rules"));
        return mission;
    }

    static ListTag saveRewards(List<Reward> rewards, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        for (Reward reward : rewards) {
            CompoundTag tag = new CompoundTag();
            tag.put("Item", reward.item().save(registries));
            tag.putInt("Amount", reward.amount());
            list.add(tag);
        }
        return list;
    }

    /** Los premios de un mod que ya no está se omiten. */
    static List<Reward> loadRewards(CompoundTag tag, HolderLookup.Provider registries) {
        List<Reward> rewards = new ArrayList<>();
        for (Tag value : tag.getList("Rewards", Tag.TAG_COMPOUND)) {
            CompoundTag rewardTag = (CompoundTag) value;
            ItemStack item = ItemStack.parseOptional(registries, rewardTag.getCompound("Item"));
            if (!item.isEmpty() && rewards.size() < MAX_REWARDS) {
                rewards.add(new Reward(item, rewardTag.getInt("Amount")));
            }
        }
        return rewards;
    }

    static String limit(String text, int maxLength) {
        String value = text == null ? "" : text;
        return value.length() > maxLength ? value.substring(0, maxLength) : value;
    }

    private static int clamp(int value, int max) {
        return Math.max(0, Math.min(max, value));
    }
}

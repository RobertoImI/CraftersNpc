package org.crafterscr.craftersnpc.conversation;

import org.crafterscr.craftersnpc.friendship.FriendshipLevel;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Conversación con decisiones de un NPC: una lista de diálogos, cada uno con
 * sus respuestas. El primero de la lista es donde empieza.
 */
public class NpcConversation {
    public static final int MAX_NODES = 64;
    public static final int MAX_OPTIONS = 5;
    public static final int MAX_TEXT_LENGTH = 400;
    public static final int MAX_OPTION_LENGTH = 50;

    /** Lo que ocurre al elegir una respuesta. */
    public enum Action {
        END, GO_TO, SHOP;

        private static Action byName(String name) {
            for (Action action : values()) {
                if (action.name().equals(name.toUpperCase(Locale.ROOT))) {
                    return action;
                }
            }
            return END;
        }
    }

    /** Cuándo aparece una respuesta que depende de una misión. */
    public enum MissionCondition {
        NONE("Siempre"), ACTIVE("Solo si está en curso"), COMPLETED("Solo si ya la terminó"), NOT_COMPLETED("Solo si no la ha terminado");

        private final String displayName;

        MissionCondition(String displayName) {
            this.displayName = displayName;
        }

        public String displayName() {
            return displayName;
        }
    }

    /** Lo que dice el NPC y las respuestas posibles. El id no cambia aunque se reordene la lista. */
    public static final class Node {
        private final int id;
        private final List<Option> options = new ArrayList<>();
        private String text;

        private Node(int id, String text) {
            this.id = id;
            setText(text);
        }

        public int id() {
            return id;
        }

        public String text() {
            return text;
        }

        public void setText(String text) {
            this.text = limit(text, MAX_TEXT_LENGTH);
        }

        public List<Option> options() {
            return options;
        }

        public Option addOption(String optionText) {
            Option option = new Option(optionText);
            options.add(option);
            return option;
        }
    }

    public static final class Option {
        private String text;
        private Action action = Action.END;
        private int target;
        private int minLevel;
        private int missionId;
        private MissionCondition missionCondition = MissionCondition.NONE;

        private Option(String text) {
            setText(text);
        }

        public String text() {
            return text;
        }

        public void setText(String text) {
            this.text = limit(text, MAX_OPTION_LENGTH);
        }

        public Action action() {
            return action;
        }

        public int target() {
            return target;
        }

        public void endConversation() {
            action = Action.END;
            target = 0;
        }

        public void goTo(Node node) {
            action = Action.GO_TO;
            target = node.id();
        }

        public void openShop() {
            action = Action.SHOP;
            target = 0;
        }

        /** Nivel de amistad necesario para elegirla. */
        public FriendshipLevel minLevel() {
            return FriendshipLevel.byNumber(minLevel);
        }

        public void setMinLevel(int level) {
            minLevel = FriendshipLevel.byNumber(level).ordinal();
        }

        /** Misión de la que depende, o 0. */
        public int missionId() {
            return missionId;
        }

        public MissionCondition missionCondition() {
            return missionCondition;
        }

        public void setMissionCondition(int mission, MissionCondition condition) {
            boolean valid = mission > 0 && condition != MissionCondition.NONE;
            missionId = valid ? mission : 0;
            missionCondition = valid ? condition : MissionCondition.NONE;
        }
    }

    private final List<Node> nodes = new ArrayList<>();
    private boolean enabled;

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    /** Si es false, el NPC usa sus frases normales sobre la cabeza. */
    public boolean isUsable() {
        return enabled && !nodes.isEmpty();
    }

    public List<Node> nodes() {
        return nodes;
    }

    public Node start() {
        return nodes.get(0);
    }

    /** Devuelve null si ese diálogo ya no existe. */
    public Node find(int id) {
        for (Node node : nodes) {
            if (node.id() == id) {
                return node;
            }
        }
        return null;
    }

    /** Devuelve null si ya se llegó al máximo. */
    public Node addNode(String text) {
        if (nodes.size() >= MAX_NODES) {
            return null;
        }
        int id = nodes.stream().mapToInt(Node::id).max().orElse(0) + 1;
        Node node = new Node(id, text);
        nodes.add(node);
        return node;
    }

    /** Quita un diálogo; las respuestas que llevaban a él pasan a terminar la conversación. */
    public void removeNode(Node node) {
        nodes.remove(node);
        closeBrokenTargets();
    }

    /** Diálogos a los que se puede llegar desde el inicio. */
    public Set<Integer> reachableIds() {
        Set<Integer> reached = new HashSet<>();
        List<Node> pending = new ArrayList<>();
        if (!nodes.isEmpty()) {
            pending.add(start());
        }
        while (!pending.isEmpty()) {
            Node node = pending.remove(pending.size() - 1);
            if (node == null || !reached.add(node.id())) {
                continue;
            }
            for (Option option : node.options()) {
                if (option.action() == Action.GO_TO) {
                    pending.add(find(option.target()));
                }
            }
        }
        return reached;
    }

    /** Ejemplo con el que empieza el editor cuando el NPC no tiene conversación. */
    public static NpcConversation example() {
        NpcConversation conversation = new NpcConversation();
        Node start = conversation.addNode("¡Hola, @player! ¿En qué te puedo ayudar?");
        Node about = conversation.addNode("Vivo aquí desde hace muchos años. Me gusta charlar con quien pasa. ¿Algo más?");
        start.addOption("Cuéntame de ti.").goTo(about);
        start.addOption("Nada, ¡adiós!");
        about.addOption("Quiero preguntarte otra cosa.").goTo(start);
        about.addOption("Gracias, nos vemos.");
        return conversation;
    }

    /** Quita respuestas vacías. Se usa con lo que llega del editor. */
    public NpcConversation sanitize() {
        nodes.forEach(node -> node.options().removeIf(option -> option.text().isBlank()));
        return this;
    }

    private void closeBrokenTargets() {
        for (Node node : nodes) {
            for (Option option : node.options()) {
                if (option.action() == Action.GO_TO && find(option.target()) == null) {
                    option.endConversation();
                }
            }
        }
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putBoolean("Enabled", enabled);
        ListTag nodesTag = new ListTag();
        for (Node node : nodes) {
            CompoundTag nodeTag = new CompoundTag();
            nodeTag.putInt("Id", node.id());
            nodeTag.putString("Text", node.text());
            ListTag optionsTag = new ListTag();
            for (Option option : node.options()) {
                CompoundTag optionTag = new CompoundTag();
                optionTag.putString("Text", option.text());
                optionTag.putString("Action", option.action().name());
                optionTag.putInt("Target", option.target());
                optionTag.putInt("MinLevel", option.minLevel().ordinal());
                if (option.missionId() != 0) {
                    optionTag.putInt("Mission", option.missionId());
                    optionTag.putInt("MissionCondition", option.missionCondition().ordinal());
                }
                optionsTag.add(optionTag);
            }
            nodeTag.put("Options", optionsTag);
            nodesTag.add(nodeTag);
        }
        tag.put("Nodes", nodesTag);
        return tag;
    }

    public static NpcConversation load(CompoundTag tag) {
        NpcConversation conversation = new NpcConversation();
        conversation.enabled = tag.getBoolean("Enabled");
        for (Tag nodeValue : tag.getList("Nodes", Tag.TAG_COMPOUND)) {
            CompoundTag nodeTag = (CompoundTag) nodeValue;
            int id = nodeTag.getInt("Id");
            if (conversation.nodes.size() >= MAX_NODES || id <= 0 || conversation.find(id) != null) {
                continue;
            }
            Node node = new Node(id, nodeTag.getString("Text"));
            for (Tag optionValue : nodeTag.getList("Options", Tag.TAG_COMPOUND)) {
                if (node.options().size() >= MAX_OPTIONS) {
                    break;
                }
                CompoundTag optionTag = (CompoundTag) optionValue;
                Option option = node.addOption(optionTag.getString("Text"));
                option.action = Action.byName(optionTag.getString("Action"));
                option.target = optionTag.getInt("Target");
                option.setMinLevel(optionTag.getInt("MinLevel"));
                int condition = Math.max(0, Math.min(MissionCondition.values().length - 1, optionTag.getInt("MissionCondition")));
                option.setMissionCondition(optionTag.getInt("Mission"), MissionCondition.values()[condition]);
            }
            conversation.nodes.add(node);
        }
        conversation.closeBrokenTargets();
        return conversation;
    }

    private static String limit(String text, int maxLength) {
        String value = text == null ? "" : text;
        return value.length() > maxLength ? value.substring(0, maxLength) : value;
    }
}

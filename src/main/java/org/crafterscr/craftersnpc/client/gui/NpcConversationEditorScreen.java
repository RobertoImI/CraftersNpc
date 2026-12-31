package org.crafterscr.craftersnpc.client.gui;

import org.crafterscr.craftersnpc.conversation.NpcConversation;
import org.crafterscr.craftersnpc.conversation.NpcConversation.Node;
import org.crafterscr.craftersnpc.conversation.NpcConversation.Option;
import org.crafterscr.craftersnpc.friendship.FriendshipLevel;
import org.crafterscr.craftersnpc.network.OpenNpcConversationEditorPayload;
import org.crafterscr.craftersnpc.network.SaveNpcConversationPayload;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.MultiLineEditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.List;
import java.util.Set;

/**
 * Editor de conversaciones: a la izquierda la lista de diálogos, a la derecha
 * lo que dice el NPC y las respuestas del jugador.
 */
public class NpcConversationEditorScreen extends PanelScreen {
    private static final int LIST_ROW = 14;
    private static final int OPTION_ROW = 19;
    private static final int TEXT_HEIGHT = 42;

    private final int entityId;
    private final String npcName;
    private final NpcConversation conversation;
    private final CompoundTag savedState;
    /** Id y nombre de las misiones del mundo. */
    private final ListTag missions;
    private Node selected;
    private int listScroll;

    public NpcConversationEditorScreen(OpenNpcConversationEditorPayload payload) {
        super(Component.literal("Conversación con " + payload.npcName()));
        this.entityId = payload.entityId();
        this.npcName = payload.npcName();
        this.missions = payload.data().getList("Missions", Tag.TAG_COMPOUND);
        NpcConversation loaded = NpcConversation.load(payload.data());
        this.conversation = loaded.nodes().isEmpty() ? NpcConversation.example() : loaded;
        this.savedState = conversation.save();
        this.selected = conversation.start();
    }

    private int listWidth() {
        return contentWidth < 320 ? 84 : 104;
    }

    private int editorX() {
        return contentX + listWidth() + 6;
    }

    private int editorWidth() {
        return contentX + contentWidth - editorX();
    }

    private int optionY(int index) {
        return contentY + 70 + index * OPTION_ROW;
    }

    private int visibleNodes() {
        return Math.max(1, (contentHeight - 18) / LIST_ROW);
    }

    static String nodeLabel(NpcConversation conversation, Node node) {
        String text = node.text().strip().replace('\n', ' ');
        return (conversation.nodes().indexOf(node) + 1) + ". " + (text.isEmpty() ? "(vacío)" : text);
    }

    // ---- Construcción ----

    @Override
    protected void build() {
        addRenderableWidget(new FlatButton(left + panelWidth - 90, top + 5, 82, 15, conversation.isEnabled() ? "Activado" : "Desactivado", conversation.isEnabled(), button -> {
            conversation.setEnabled(!conversation.isEnabled());
            rebuild();
        }));

        FlatButton add = new FlatButton(contentX, contentY + contentHeight - 15, listWidth(), 15, "+ Diálogo", false, button -> addNode());
        add.active = conversation.nodes().size() < NpcConversation.MAX_NODES;
        addRenderableWidget(add);

        buildText();
        for (int index = 0; index < selected.options().size(); index++) {
            buildOption(selected.options().get(index), optionY(index));
        }
        if (selected.options().size() < NpcConversation.MAX_OPTIONS) {
            addRenderableWidget(new FlatButton(editorX(), optionY(selected.options().size()), Math.min(130, editorWidth()), 15, "+ Añadir respuesta", false, button -> {
                selected.addOption("");
                rebuild();
            }));
        }
    }

    private void buildText() {
        Node node = selected;
        if (node != conversation.start()) {
            addRenderableWidget(new FlatButton(contentX + contentWidth - 46, contentY - 1, 46, 12, "Borrar", false, button -> {
                conversation.removeNode(node);
                selected = conversation.start();
                rebuild();
            }));
        }
        MultiLineEditBox box = new MultiLineEditBox(font, editorX(), contentY + 13, editorWidth(), TEXT_HEIGHT,
                Component.literal("Escribe lo que dice..."), Component.literal("Texto del NPC"));
        box.setCharacterLimit(NpcConversation.MAX_TEXT_LENGTH);
        box.setValue(node.text());
        box.setValueListener(node::setText);
        addRenderableWidget(box);
    }

    private void buildOption(Option option, int y) {
        boolean wide = editorWidth() > 250;
        int removeWidth = 13;
        int levelWidth = wide ? 52 : 42;
        int targetWidth = wide ? 74 : 58;
        int conditionWidth = 13;
        int textWidth = editorWidth() - removeWidth - conditionWidth - levelWidth - targetWidth - 8;
        int x = editorX();

        EditBox text = new EditBox(font, x, y, textWidth, 16, Component.literal("Respuesta"));
        text.setMaxLength(NpcConversation.MAX_OPTION_LENGTH);
        text.setHint(Component.literal("Respuesta..."));
        text.setValue(option.text());
        text.setResponder(option::setText);
        addRenderableWidget(text);
        x += textWidth + 2;

        FlatButton target = new FlatButton(x, y, targetWidth, 16, targetLabel(option, targetWidth - 6), false, button -> openTargetPicker(option));
        target.setTooltip(Tooltip.create(Component.literal(targetTooltip(option))));
        addRenderableWidget(target);
        x += targetWidth + 2;

        FriendshipLevel level = option.minLevel();
        FlatButton friendship = new FlatButton(x, y, levelWidth, 16, level == FriendshipLevel.STRANGER ? "Todos" : level.displayName(), level != FriendshipLevel.STRANGER, button -> {
            option.setMinLevel((option.minLevel().ordinal() + 1) % FriendshipLevel.values().length);
            rebuild();
        });
        friendship.setTooltip(Tooltip.create(Component.literal(level == FriendshipLevel.STRANGER
                ? "La puede elegir cualquiera. Clic para pedir amistad."
                : "Solo desde " + level.displayName() + ". Requiere tener activada la amistad de este NPC.")));
        addRenderableWidget(friendship);
        x += levelWidth + 2;

        FlatButton condition = new FlatButton(x, y, conditionWidth, 16, "!", option.missionId() != 0, button -> MissionChoices.pickCondition(this, missions, option));
        condition.setTooltip(Tooltip.create(Component.literal(option.missionId() == 0 ? "Aparece siempre. Clic para que dependa de una misión."
                : option.missionCondition().displayName() + ": " + missionName(option.missionId()))));
        addRenderableWidget(condition);
        x += conditionWidth + 2;

        addRenderableWidget(new FlatButton(x, y, removeWidth, 16, "x", false, button -> {
            selected.options().remove(option);
            rebuild();
        }));
    }

    private String targetLabel(Option option, int maxWidth) {
        if (option.action() == NpcConversation.Action.SHOP) {
            return "Tienda";
        }
        Node node = option.action() == NpcConversation.Action.GO_TO ? conversation.find(option.target()) : null;
        return node == null ? "Terminar" : shorten("> " + nodeLabel(conversation, node), maxWidth);
    }

    private String targetTooltip(Option option) {
        if (option.action() == NpcConversation.Action.SHOP) {
            return "Abre la tienda de este NPC. Clic para cambiar.";
        }
        Node node = option.action() == NpcConversation.Action.GO_TO ? conversation.find(option.target()) : null;
        return node == null ? "Termina la conversación. Clic para cambiar." : "Lleva a: " + nodeLabel(conversation, node);
    }

    private String missionName(int id) {
        for (Tag value : missions) {
            if (((CompoundTag) value).getInt("Id") == id) {
                return ((CompoundTag) value).getString("Name");
            }
        }
        return "misión borrada";
    }

    private void addNode() {
        Node node = conversation.addNode("");
        if (node != null) {
            selected = node;
            listScroll = conversation.nodes().size();
            rebuild();
        }
    }

    private void openTargetPicker(Option option) {
        Minecraft.getInstance().setScreen(new ConversationTargetScreen(this, conversation, option));
    }

    // ---- Dibujo ----

    @Override
    protected void renderContent(GuiGraphics graphics, int mouseX, int mouseY) {
        renderList(graphics, mouseX, mouseY);
        String speaker = selected == conversation.start() ? npcName + " empieza diciendo:" : npcName + " dice:";
        NpcUiTheme.label(graphics, font, shorten(speaker, editorWidth() - 50), editorX(), contentY + 2);
        NpcUiTheme.label(graphics, font, shorten(editorWidth() > 250 ? "Respuestas del jugador y a dónde llevan:" : "Respuestas:", editorWidth() - 50), editorX(), contentY + 59);
        if (selected.options().isEmpty()) {
            NpcUiTheme.label(graphics, font, shorten("Sin respuestas, solo podrá cerrar.", editorWidth()), editorX(), optionY(1));
        }
    }

    private void renderList(GuiGraphics graphics, int mouseX, int mouseY) {
        List<Node> nodes = conversation.nodes();
        Set<Integer> reachable = conversation.reachableIds();
        int rows = visibleNodes();
        listScroll = Math.max(0, Math.min(Math.max(0, nodes.size() - rows), listScroll));
        graphics.fill(contentX, contentY, contentX + listWidth(), contentY + contentHeight - 17, NpcUiTheme.PANEL_INNER);

        for (int index = listScroll; index < Math.min(nodes.size(), listScroll + rows); index++) {
            Node node = nodes.get(index);
            int y = contentY + (index - listScroll) * LIST_ROW;
            Zone zone = new Zone(contentX, y, listWidth(), LIST_ROW, () -> {
                selected = node;
                rebuild();
            });
            zones.add(zone);
            boolean active = node == selected;
            if (active || zone.contains(mouseX, mouseY)) {
                graphics.fill(contentX, y, contentX + listWidth(), y + LIST_ROW, active ? 0xFF2F5F5A : 0xFF3A4456);
            }
            boolean unreachable = !reachable.contains(node.id());
            int color = unreachable ? NpcUiTheme.WARNING : active ? NpcUiTheme.TEXT : NpcUiTheme.MUTED;
            graphics.drawString(font, shorten(nodeLabel(conversation, node), listWidth() - 8), contentX + 4, y + 3, color, false);
        }
    }

    @Override
    protected String footerHint() {
        if (!conversation.isEnabled()) {
            return "Desactivado: usa sus frases sobre la cabeza.";
        }
        boolean allReachable = conversation.reachableIds().size() == conversation.nodes().size();
        return allReachable ? "@player es el nombre del jugador." : "En amarillo: ninguna respuesta lleva ahí.";
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double deltaX, double deltaY) {
        if (mouseX < editorX()) {
            listScroll -= (int) Math.signum(deltaY);
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, deltaX, deltaY);
    }

    @Override
    protected boolean hasChanges() {
        return !conversation.save().equals(savedState);
    }

    @Override
    protected void save() {
        PacketDistributor.sendToServer(new SaveNpcConversationPayload(entityId, conversation.save()));
        closeNow();
    }
}

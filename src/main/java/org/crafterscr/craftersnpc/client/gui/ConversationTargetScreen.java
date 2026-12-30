package org.crafterscr.craftersnpc.client.gui;

import org.crafterscr.craftersnpc.conversation.NpcConversation;
import org.crafterscr.craftersnpc.conversation.NpcConversation.Node;
import org.crafterscr.craftersnpc.conversation.NpcConversation.Option;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

/** Elige qué ocurre al pulsar una respuesta. */
class ConversationTargetScreen extends PanelScreen {
    private static final int ROW = 17;

    private record Choice(String label, int color, boolean current, Runnable apply) {
    }

    private final Screen parent;
    private final List<Choice> choices = new ArrayList<>();
    private int scroll;

    ConversationTargetScreen(Screen parent, NpcConversation conversation, Option option) {
        super(Component.literal("¿Qué pasa al elegir esta respuesta?"));
        this.parent = parent;
        boolean ends = option.action() == NpcConversation.Action.END;
        choices.add(new Choice("Terminar la conversación", NpcUiTheme.DISLIKED, ends, option::endConversation));
        choices.add(new Choice("Abrir la tienda", NpcUiTheme.WARNING, option.action() == NpcConversation.Action.SHOP, option::openShop));
        if (conversation.nodes().size() < NpcConversation.MAX_NODES) {
            choices.add(new Choice("+ Llevar a un diálogo nuevo", NpcUiTheme.ACCENT, false, () -> option.goTo(conversation.addNode(""))));
        }
        for (Node node : conversation.nodes()) {
            boolean current = option.action() == NpcConversation.Action.GO_TO && option.target() == node.id();
            choices.add(new Choice("Ir a " + NpcConversationEditorScreen.nodeLabel(conversation, node), NpcUiTheme.TEXT, current, () -> option.goTo(node)));
        }
    }

    @Override
    protected void build() {
    }

    @Override
    protected void buildFooter(int y) {
        addRenderableWidget(new FlatButton(left + panelWidth - 86, y, 78, 17, "Volver", false, button -> onClose()));
    }

    @Override
    protected void renderContent(GuiGraphics graphics, int mouseX, int mouseY) {
        int rows = Math.max(1, contentHeight / ROW);
        scroll = Math.max(0, Math.min(Math.max(0, choices.size() - rows), scroll));
        graphics.fill(contentX, contentY, contentX + contentWidth, contentY + rows * ROW, NpcUiTheme.PANEL_INNER);
        for (int index = scroll; index < Math.min(choices.size(), scroll + rows); index++) {
            Choice choice = choices.get(index);
            int y = contentY + (index - scroll) * ROW;
            Zone zone = new Zone(contentX, y, contentWidth, ROW, () -> {
                choice.apply().run();
                onClose();
            });
            zones.add(zone);
            if (choice.current() || zone.contains(mouseX, mouseY)) {
                graphics.fill(contentX, y, contentX + contentWidth, y + ROW, choice.current() ? 0xFF2F5F5A : 0xFF3A4456);
            }
            graphics.drawString(font, shorten(choice.label(), contentWidth - 12), contentX + 6, y + 5, choice.color(), false);
        }
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double deltaX, double deltaY) {
        scroll -= (int) Math.signum(deltaY);
        return true;
    }

    @Override
    protected String footerHint() {
        return "El actual está resaltado.";
    }

    @Override
    protected boolean hasChanges() {
        return false;
    }

    @Override
    protected void save() {
    }

    @Override
    public void onClose() {
        Minecraft.getInstance().setScreen(parent);
    }
}

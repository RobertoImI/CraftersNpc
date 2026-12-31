package org.crafterscr.craftersnpc.client.gui;

import org.crafterscr.craftersnpc.client.MissionGoals;
import org.crafterscr.craftersnpc.friendship.FriendshipLevel;
import org.crafterscr.craftersnpc.mission.Mission;
import org.crafterscr.craftersnpc.mission.MissionItem;
import org.crafterscr.craftersnpc.mission.MissionObjective;
import org.crafterscr.craftersnpc.mission.MissionObjective.Type;
import org.crafterscr.craftersnpc.mission.MissionRules;
import org.crafterscr.craftersnpc.mission.MissionText;
import org.crafterscr.craftersnpc.network.MissionEditPayload;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.MultiLineEditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.Collections;
import java.util.List;
import java.util.function.Consumer;

/** Editor de una misión, en cinco pestañas. Cada objetivo solo muestra las opciones que usa. */
public class MissionEditorScreen extends PanelScreen {
    private static final int LIST_ROW = 18;
    private static final int LABEL_WIDTH = 50;
    private static final int RULES_LABEL_WIDTH = 66;
    private static final int RULES_ROW = 22;

    private enum Tab {
        GENERAL("General"), OBJECTIVES("Objetivos"), TEXTS("Textos"), REWARDS("Recompensa"), RULES("Reglas");

        private final String label;

        Tab(String label) {
            this.label = label;
        }
    }

    private final Mission mission;
    private final MissionLibrary library;
    private final CompoundTag savedState;
    private Tab tab = Tab.GENERAL;
    private MissionObjective selected;
    private Mission.Text selectedText = Mission.Text.OFFER;
    private int scroll;
    private ItemStack hovered = ItemStack.EMPTY;

    public MissionEditorScreen(CompoundTag data) {
        super(Component.literal(data.getCompound("Mission").getInt("Id") == 0 ? "Nueva misión" : "Editar misión"));
        mission = Mission.load(data.getCompound("Mission"), registries());
        library = new MissionLibrary(data);
        savedState = mission.save(registries());
        selected = mission.objectives().isEmpty() ? null : mission.objectives().get(0);
    }

    private static HolderLookup.Provider registries() {
        return Minecraft.getInstance().level.registryAccess();
    }

    private static void open(Screen screen) {
        Minecraft.getInstance().setScreen(screen);
    }

    private static Tooltip tooltip(String text) {
        return Tooltip.create(Component.literal(text));
    }

    /** Inicio del contenido, debajo de las pestañas. */
    private int bodyY() {
        return contentY + 18;
    }

    private int bodyBottom() {
        return contentY + contentHeight;
    }

    private int right() {
        return contentX + contentWidth;
    }

    private int listWidth() {
        return contentWidth < 320 ? 96 : 134;
    }

    private int editorX() {
        return tab == Tab.OBJECTIVES || tab == Tab.TEXTS ? contentX + listWidth() + 6 : contentX;
    }

    private int controlsX() {
        return editorX() + LABEL_WIDTH;
    }

    // ---- Construcción ----

    @Override
    protected void build() {
        FlatButton toggle = new FlatButton(left + panelWidth - 90, top + 5, 82, 15, mission.isEnabled() ? "Activada" : "Apagada", mission.isEnabled(), button -> {
            mission.setEnabled(!mission.isEnabled());
            rebuild();
        });
        toggle.setTooltip(tooltip("Apagada no se ofrece a nadie nuevo. Quien ya la tiene puede terminarla."));
        addRenderableWidget(toggle);

        /* En ventanas pequeñas las pestañas se estrechan para que quepan todas. */
        int labels = 0;
        for (Tab option : Tab.values()) {
            labels += font.width(option.label) + 3;
        }
        int padding = Math.max(4, Math.min(14, (contentWidth - labels) / Tab.values().length));
        int x = contentX;
        for (Tab option : Tab.values()) {
            int buttonWidth = font.width(option.label) + padding;
            addRenderableWidget(new FlatButton(x, contentY - 3, buttonWidth, 16, option.label, option == tab, button -> {
                tab = option;
                scroll = 0;
                rebuild();
            }));
            x += buttonWidth + 3;
        }
        switch (tab) {
            case GENERAL -> buildGeneral();
            case OBJECTIVES -> buildObjectives();
            case TEXTS -> buildTexts();
            case REWARDS -> buildRewards();
            case RULES -> buildRules();
        }
    }

    private EditBox textBox(int x, int y, int boxWidth, String value, int maxLength, String hint, Consumer<String> onChange) {
        EditBox box = new EditBox(font, x, y, boxWidth, 16, Component.literal(hint));
        box.setMaxLength(maxLength);
        box.setHint(Component.literal(hint));
        box.setValue(value);
        box.setResponder(onChange);
        return addRenderableWidget(box);
    }

    private void longTextBox(int x, int y, int boxWidth, int boxHeight, String value, int maxLength, String hint, Consumer<String> onChange) {
        MultiLineEditBox box = new MultiLineEditBox(font, x, y, boxWidth, boxHeight, Component.literal(hint), Component.literal(hint));
        box.setCharacterLimit(maxLength);
        box.setValue(value);
        box.setValueListener(onChange);
        addRenderableWidget(box);
    }

    /** Botón que muestra lo elegido y abre su lista. En amarillo si falta. */
    private void choiceButton(int y, int buttonWidth, String value, String missing, Runnable onClick) {
        addRenderableWidget(new FlatButton(controlsX(), y, buttonWidth, 16, shorten(value.isBlank() ? missing : value, buttonWidth - 8), !value.isBlank(), button -> onClick.run()));
    }

    private void buildGeneral() {
        int y = bodyY();
        textBox(controlsX() + 22, y + 1, right() - controlsX() - 22, mission.name(), Mission.MAX_NAME_LENGTH, "Ej. La carta secreta", mission::setName)
                .setTooltip(tooltip("El título que ve el jugador, en amarillo, en la conversación, el diario y la pantalla."));
        choiceButton(y + 24, Math.min(170, right() - controlsX()), mission.giverName(), "Elegir NPC...", () ->
                MissionChoices.pickNpc(this, library, "¿Quién da la misión?", mission.giverId(), npc -> mission.setGiver(npc.id(), npc.name())));
        int textY = y + 58;
        longTextBox(contentX, textY, contentWidth, Math.max(30, Math.min(60, bodyBottom() - textY - 14)), mission.description(), Mission.MAX_TEXT_LENGTH,
                "Opcional. Vacío: se usa lo que dice el NPC al ofrecerla.", mission::setDescription);
    }

    private void buildObjectives() {
        FlatButton add = new FlatButton(contentX, bodyBottom() - 15, listWidth(), 15, "+ Objetivo", false, button -> MissionChoices.pickType(this, null, type -> {
            MissionObjective objective = mission.addObjective(type);
            if (objective != null) {
                selected = objective;
                scroll = mission.objectives().size();
                if (type.usesNpc()) {
                    objective.setNpc("", "");
                }
            }
        }));
        add.active = mission.objectives().size() < Mission.MAX_OBJECTIVES;
        addRenderableWidget(add);
        if (selected == null) {
            return;
        }
        MissionObjective objective = selected;
        int index = mission.objectives().indexOf(objective);
        int y = bodyY();
        int actionsX = right() - 43;
        addRenderableWidget(new FlatButton(controlsX(), y, Math.min(96, actionsX - controlsX() - 3), 16, objective.type().displayName(), true,
                button -> MissionChoices.pickType(this, objective.type(), objective::setType)));
        moveButton(actionsX, y, "\u2191", index, index - 1, "Subir");
        moveButton(actionsX + 15, y, "\u2193", index, index + 1, "Bajar");
        FlatButton remove = new FlatButton(actionsX + 30, y, 13, 16, "x", false, button -> {
            mission.objectives().remove(objective);
            selected = mission.objectives().isEmpty() ? null : mission.objectives().get(Math.max(0, index - 1));
            rebuild();
        });
        remove.setTooltip(tooltip("Quitar este objetivo."));
        addRenderableWidget(remove);

        y += 20;
        int choiceWidth = right() - controlsX();
        if (objective.type().usesNpc()) {
            choiceButton(y, choiceWidth, objective.npcName(), "Elegir NPC...", () ->
                    MissionChoices.pickNpc(this, library, "¿Con qué NPC?", objective.npcId(), npc -> {
                        /* Lo que se pide en la misma entrega sigue junto. */
                        List<MissionObjective> group = mission.deliveryGroup(objective);
                        group.forEach(other -> other.setNpc(npc.id(), npc.name()));
                        objective.setNpc(npc.id(), npc.name());
                    }));
            y += 19;
        }
        switch (objective.type()) {
            case DELIVER -> {
                numberBox(controlsX() + 21, y + 1, 32, objective.amount(), MissionObjective.MAX_AMOUNT, "Cantidad", objective::setAmount);
                FlatButton another = new FlatButton(controlsX(), y + 20, choiceWidth, 15, "+ Pedir otro objeto", false, button -> open(ItemPickerScreen.missionItem(this, "¿Qué más hay que entregar?", true, item -> {
                    MissionObjective added = mission.addToDelivery(objective);
                    if (added != null) {
                        added.setItem(item);
                        selected = added;
                    }
                })));
                another.active = mission.objectives().size() < Mission.MAX_OBJECTIVES && stepSize(objective) < Mission.MAX_TOGETHER;
                another.setTooltip(tooltip("Se entrega todo junto, cuando el jugador lo tenga completo."));
                addRenderableWidget(another);
                y += 38;
            }
            case CARRY -> {
                textBox(controlsX() + 21, y + 1, choiceWidth - 21, objective.packageName(), MissionObjective.MAX_PACKAGE_NAME, "Nombre, ej. Carta", objective::setPackageName);
                y += 21;
            }
            case GO -> {
                choiceButton(y, choiceWidth, library.placeName(objective.placeId()), "Elegir lugar...", () ->
                        MissionChoices.pickPlace(this, library, objective.placeId(), "", objective::setPlaceId));
                y += 19;
            }
            case KILL, TAME, BREED, SHEAR -> {
                choiceButton(y, choiceWidth, MissionText.target(objective).getString(), "", () -> MissionChoices.pickMob(this, objective.type(), objective.mob(), objective::setMob));
                numberBox(controlsX(), y + 19, 32, objective.amount(), MissionObjective.MAX_AMOUNT, "Cantidad", objective::setAmount);
                wherePicker(objective, y + 38, choiceWidth);
                y += 57;
            }
            case TALK -> {
            }
            default -> {
                numberBox(controlsX() + 21, y + 1, 32, objective.amount(), MissionObjective.MAX_AMOUNT, "Cantidad", objective::setAmount);
                if (objective.type().allowsAnyItem() && !objective.item().isEmpty()) {
                    FlatButton any = new FlatButton(right() - 13, y + 1, 13, 16, "x", false, button -> {
                        objective.setItem(MissionItem.NONE);
                        rebuild();
                    });
                    any.setTooltip(tooltip("Que valga cualquier cosa."));
                    addRenderableWidget(any);
                }
                wherePicker(objective, y + 22, choiceWidth);
                y += 41;
            }
        }
        if (objective.type().usesNpc() && !isExtraItem(objective)) {
            textBox(controlsX(), y, choiceWidth, objective.playerText(), MissionObjective.MAX_PLAYER_TEXT, "Automático", objective::setPlayerText);
            int replyY = y + 19;
            int whenHeight = index > 0 ? 18 : 0;
            int replyHeight = Math.max(24, Math.min(46, bodyBottom() - whenHeight - replyY - 13));
            longTextBox(controlsX(), replyY, choiceWidth, replyHeight, objective.npcText(), MissionObjective.MAX_NPC_TEXT,
                    isLastStep(objective) ? "Vacío: se usa el texto Al terminarla" : "Automático", objective::setNpcText);
        }
        if (index > 0) {
            FlatButton when = new FlatButton(controlsX(), bodyBottom() - 15, choiceWidth, 15, objective.isTogether() ? "A la vez que el anterior" : "Después del anterior", objective.isTogether(), button -> {
                objective.setTogether(!objective.isTogether());
                rebuild();
            });
            when.setTooltip(tooltip("A la vez: el jugador puede hacer los dos en cualquier orden."));
            addRenderableWidget(when);
        }
    }

    private void wherePicker(MissionObjective objective, int y, int buttonWidth) {
        choiceButton(y, buttonWidth, objective.placeId() == 0 ? "En cualquier parte" : library.placeName(objective.placeId()), "Elegir lugar...", () ->
                MissionChoices.pickPlace(this, library, objective.placeId(), "En cualquier parte", objective::setPlaceId));
    }

    private int stepSize(MissionObjective objective) {
        return mission.steps().stream().filter(step -> step.contains(objective)).mapToInt(List::size).findFirst().orElse(0);
    }

    private boolean isLastStep(MissionObjective objective) {
        List<List<MissionObjective>> steps = mission.steps();
        return !steps.isEmpty() && steps.get(steps.size() - 1).contains(objective);
    }

    /** Otro objeto de una entrega que ya empezó antes: los textos se escriben una sola vez, en el primero. */
    private boolean isExtraItem(MissionObjective objective) {
        List<MissionObjective> group = objective.type() == Type.DELIVER ? mission.deliveryGroup(objective) : List.of();
        return !group.isEmpty() && group.get(0) != objective;
    }

    private void moveButton(int x, int y, String label, int from, int to, String help) {
        FlatButton button = new FlatButton(x, y, 13, 16, label, false, pressed -> {
            Collections.swap(mission.objectives(), from, to);
            rebuild();
        });
        button.active = to >= 0 && to < mission.objectives().size();
        button.setTooltip(tooltip(help));
        addRenderableWidget(button);
    }

    private void buildTexts() {
        Mission.Text type = selectedText;
        int boxY = bodyY() + 13;
        longTextBox(editorX(), boxY, right() - editorX(), Math.min(80, bodyBottom() - boxY - 40), mission.text(type), Mission.MAX_TEXT_LENGTH, "Automático", text -> mission.setText(type, text));
    }

    private void buildRewards() {
        List<Mission.Reward> rewards = mission.rewards();
        for (int index = 0; index < rewards.size(); index++) {
            Mission.Reward reward = rewards.get(index);
            int x = rewardX(index);
            int y = rewardY(index);
            numberBox(x + 21, y + 1, 26, reward.amount(), Mission.MAX_REWARD_AMOUNT, "Cantidad", reward::setAmount);
            addRenderableWidget(new FlatButton(x + 50, y + 1, 13, 16, "x", false, button -> {
                rewards.remove(reward);
                rebuild();
            }));
        }
        int y = bodyY() + 60;
        numberBox(contentX + 66, y, 44, mission.experience(), Mission.MAX_EXPERIENCE, "Experiencia", mission::setExperience);
        numberBox(contentX + 66, y + 20, 44, mission.friendship(), Mission.MAX_FRIENDSHIP, "Amistad", mission::setFriendship);
        if (!mission.endsWithNpc()) {
            cycleButton(contentX + 66, y + 42, Math.min(170, contentWidth - 66), shorten(mission.isInstantReward() ? "Al instante" : "Al volver con " + giverOr("el NPC"), Math.min(162, contentWidth - 74)),
                    mission.isInstantReward(), () -> mission.setInstantReward(!mission.isInstantReward()), "Al instante: la recibe al cumplir el último objetivo, sin tener que volver.");
        }
    }

    private String giverOr(String missing) {
        return mission.giverName().isBlank() ? missing : mission.giverName();
    }

    private int rulesX() {
        return contentX + RULES_LABEL_WIDTH;
    }

    private int rulesY(int row) {
        /* La primera fila lleva debajo su explicación. */
        return bodyY() + row * RULES_ROW + (row > 0 ? 10 : 0);
    }

    private void buildRules() {
        MissionRules rules = mission.rules();
        int x = rulesX();
        cycleButton(x, rulesY(0), 112, rules.repeat().displayName(), rules.repeat() != MissionRules.Repeat.ONCE,
                () -> rules.setRepeat(next(MissionRules.Repeat.values(), rules.repeat())), "Cuántas veces puede hacerla el mismo jugador.");
        if (rules.repeat() == MissionRules.Repeat.INTERVAL) {
            numberBox(x + 116, rulesY(0), 32, rules.waitAmount(), MissionRules.MAX_WAIT, "Espera", rules::setWaitAmount);
            cycleButton(x + 151, rulesY(0), 52, rules.waitUnit().displayName(), false,
                    () -> rules.setWaitUnit(next(MissionRules.WaitUnit.values(), rules.waitUnit())), "Cambia entre minutos, horas y días.");
        }

        int previous = rules.requiredMission();
        String previousName = previous == 0 ? "Ninguna" : library.missionName(previous);
        int previousWidth = Math.min(200, right() - x);
        FlatButton after = new FlatButton(x, rulesY(1), previousWidth, 16, shorten(previousName.isEmpty() ? "Misión borrada" : previousName, previousWidth - 8), previous != 0,
                button -> MissionChoices.pickPrevious(this, library, mission.id(), previous, rules::setRequiredMission));
        after.setTooltip(tooltip("Se ofrece solo a quien ya terminó esa misión. Así se hacen las cadenas."));
        addRenderableWidget(after);

        FriendshipLevel level = rules.requiredLevel();
        cycleButton(x, rulesY(2), 90, level == FriendshipLevel.STRANGER ? "Cualquiera" : level.displayName(), level != FriendshipLevel.STRANGER,
                () -> rules.setRequiredLevel(next(FriendshipLevel.values(), level)), "Amistad mínima con quien la da. Si ese NPC no usa amistad, no se pide.");

        numberBox(x, rulesY(3), 36, rules.timeLimit(), MissionRules.MAX_MINUTES, "Minutos", rules::setTimeLimit);

        cycleButton(x, rulesY(4), 110, rules.failsOnDeath() ? "Falla la misión" : "No pasa nada", rules.failsOnDeath(),
                () -> rules.setFailOnDeath(!rules.failsOnDeath()), "Si falla, puede volver a pedirla enseguida.");
    }

    private void cycleButton(int x, int y, int buttonWidth, String label, boolean highlighted, Runnable onClick, String help) {
        FlatButton button = new FlatButton(x, y, buttonWidth, 16, label, highlighted, pressed -> {
            onClick.run();
            rebuild();
        });
        button.setTooltip(tooltip(help));
        addRenderableWidget(button);
    }

    private static <T extends Enum<T>> T next(T[] values, T current) {
        return values[(current.ordinal() + 1) % values.length];
    }

    private int rewardX(int index) {
        return contentX + index % 4 * 72;
    }

    private int rewardY(int index) {
        return bodyY() + 13 + index / 4 * 22;
    }

    // ---- Dibujo ----

    @Override
    protected void renderContent(GuiGraphics graphics, int mouseX, int mouseY) {
        hovered = ItemStack.EMPTY;
        switch (tab) {
            case GENERAL -> renderGeneral(graphics, mouseX, mouseY);
            case OBJECTIVES -> renderObjectives(graphics, mouseX, mouseY);
            case TEXTS -> renderTexts(graphics, mouseX, mouseY);
            case REWARDS -> renderRewards(graphics, mouseX, mouseY);
            case RULES -> renderRules(graphics);
        }
    }

    private void renderGeneral(GuiGraphics graphics, int mouseX, int mouseY) {
        int y = bodyY();
        NpcUiTheme.label(graphics, font, "Nombre", contentX, y + 5);
        itemSlot(graphics, controlsX(), y, mission.icon(), false, mouseX, mouseY, () -> open(ItemPickerScreen.stack(this, "Icono de la misión", mission::setIcon)));
        NpcUiTheme.label(graphics, font, "La da", contentX, y + 28);
        NpcUiTheme.label(graphics, font, shorten("Resumen para el diario del jugador", contentWidth), contentX, y + 47);
    }

    private void renderObjectives(GuiGraphics graphics, int mouseX, int mouseY) {
        renderObjectiveList(graphics, mouseX, mouseY);
        int x = editorX();
        if (selected == null) {
            int y = bodyY() + 4;
            for (String line : NpcUiTheme.wrap(font, "Pulsa + Objetivo para decir qué hay que hacer. Se cumplen en orden, de arriba a abajo.", right() - x)) {
                NpcUiTheme.label(graphics, font, line, x, y);
                y += 10;
            }
            return;
        }
        MissionObjective objective = selected;
        int y = bodyY();
        NpcUiTheme.label(graphics, font, "Objetivo", x, y + 4);
        y += 20;
        if (objective.type().usesNpc()) {
            NpcUiTheme.label(graphics, font, objective.type() == Type.TALK ? "Con" : "A quién", x, y + 4);
            y += 19;
        }
        switch (objective.type()) {
            case DELIVER -> {
                NpcUiTheme.label(graphics, font, "Pide", x, y + 5);
                pickableItem(graphics, objective, y, mouseX, mouseY, "¿Qué hay que entregar?");
                int nameX = controlsX() + 57;
                graphics.drawString(font, shorten(objective.item().isEmpty() ? "Elige el objeto" : objective.item().displayName().getString(), right() - nameX), nameX, y + 5,
                        objective.item().isEmpty() ? NpcUiTheme.WARNING : NpcUiTheme.TEXT, false);
                y += 38;
            }
            case CARRY -> {
                NpcUiTheme.label(graphics, font, "Paquete", x, y + 5);
                pickableItem(graphics, objective, y, mouseX, mouseY, "¿Qué objeto hace de paquete?");
                y += 21;
            }
            case GO -> NpcUiTheme.label(graphics, font, "Lugar", x, y + 4);
            case KILL, TAME, BREED, SHEAR -> {
                NpcUiTheme.label(graphics, font, objective.type() == Type.KILL ? "Mob" : "Animal", x, y + 4);
                NpcUiTheme.label(graphics, font, "Cuántos", x, y + 23);
                NpcUiTheme.label(graphics, font, "Dónde", x, y + 42);
                renderHelp(graphics, objective, y + 61);
            }
            case TALK -> {
            }
            default -> {
                NpcUiTheme.label(graphics, font, objective.type() == Type.BREAK || objective.type() == Type.PLACE || objective.type() == Type.USE ? "Bloque" : "Qué", x, y + 5);
                boolean optional = objective.type().allowsAnyItem();
                itemSlot(graphics, controlsX(), y, objective.item().icon(), !optional && objective.item().icon().isEmpty(), mouseX, mouseY, () ->
                        open(ItemPickerScreen.missionItem(this, WorkItems.title(objective.type()), WorkItems.possible(objective.type(), library.fishing()),
                                objective.type() == Type.CONSUME ? null : objective.type()::accepts, objective::setItem)));
                int nameX = controlsX() + 57;
                boolean missing = objective.item().isEmpty() && !optional;
                graphics.drawString(font, shorten(missing ? "Elige qué" : MissionText.target(objective).getString(), right() - nameX - (optional ? 16 : 0)), nameX, y + 5,
                        missing ? NpcUiTheme.WARNING : NpcUiTheme.TEXT, false);
                NpcUiTheme.label(graphics, font, "Dónde", x, y + 26);
                renderHelp(graphics, objective, y + 45);
            }
        }
        if (isExtraItem(objective)) {
            int noteY = y + 4;
            for (String line : NpcUiTheme.wrap(font, "Se entrega junto con lo anterior. Los textos se escriben en el primer objeto.", right() - x, 3)) {
                NpcUiTheme.label(graphics, font, line, x, noteY);
                noteY += 10;
            }
        } else if (objective.type().usesNpc()) {
            NpcUiTheme.label(graphics, font, "Jugador", x, y + 4);
            NpcUiTheme.label(graphics, font, objective.type() == Type.TALK ? "NPC" : "Al darlo", x, y + 23);
            NpcUiTheme.label(graphics, font, "contesta", x, y + 33);
        }
        if (mission.objectives().indexOf(objective) > 0) {
            NpcUiTheme.label(graphics, font, "Cuándo", x, bodyBottom() - 11);
        }
    }

    private void renderHelp(GuiGraphics graphics, MissionObjective objective, int startY) {
        int y = startY;
        for (String line : NpcUiTheme.wrap(font, MissionChoices.help(objective.type()), right() - editorX(), 4)) {
            NpcUiTheme.label(graphics, font, line, editorX(), y);
            y += 10;
        }
    }

    private void pickableItem(GuiGraphics graphics, MissionObjective objective, int y, int mouseX, int mouseY, String title) {
        itemSlot(graphics, controlsX(), y, objective.item().icon(), objective.item().icon().isEmpty(), mouseX, mouseY, () ->
                open(ItemPickerScreen.missionItem(this, title, objective.type() == Type.DELIVER, objective::setItem)));
    }

    private void renderObjectiveList(GuiGraphics graphics, int mouseX, int mouseY) {
        List<MissionObjective> objectives = mission.objectives();
        int rows = Math.max(1, (bodyBottom() - 17 - bodyY()) / LIST_ROW);
        scroll = Math.max(0, Math.min(Math.max(0, objectives.size() - rows), scroll));
        graphics.fill(contentX, bodyY(), contentX + listWidth(), bodyBottom() - 17, NpcUiTheme.PANEL_INNER);
        List<List<MissionObjective>> steps = mission.steps();
        for (int index = scroll; index < Math.min(objectives.size(), scroll + rows); index++) {
            MissionObjective objective = objectives.get(index);
            int y = bodyY() + (index - scroll) * LIST_ROW;
            Zone zone = new Zone(contentX, y, listWidth(), LIST_ROW, () -> {
                selected = objective;
                rebuild();
            });
            zones.add(zone);
            boolean active = objective == selected;
            if (active || zone.contains(mouseX, mouseY)) {
                graphics.fill(contentX, y, contentX + listWidth(), y + LIST_ROW, active ? 0xFF2F5F5A : 0xFF3A4456);
            }
            int step = 0;
            while (!steps.get(step).contains(objective)) {
                step++;
            }
            boolean first = steps.get(step).get(0) == objective;
            graphics.drawString(font, first ? (step + 1) + "" : "+", contentX + 4, y + 5, first ? NpcUiTheme.ACCENT : NpcUiTheme.MUTED, false);
            boolean delivers = objective.type() == Type.DELIVER && !objective.item().icon().isEmpty();
            boolean showsItem = delivers || objective.type().usesWorkItem() && !objective.item().icon().isEmpty();
            if (!MissionGoals.drawMob(graphics, objective, contentX + 14, y + 1)) {
                graphics.renderItem(showsItem ? objective.item().icon() : MissionGoals.icon(objective.type()), contentX + 14, y + 1);
            }
            String text = delivers ? objective.amount() + " " + objective.item().displayName().getString()
                    : MissionText.describe(objective, library.placeName(objective.placeId())).getString();
            int color = hasProblem(objective) ? NpcUiTheme.WARNING : active ? NpcUiTheme.TEXT : NpcUiTheme.MUTED;
            graphics.drawString(font, shorten(text, listWidth() - 36), contentX + 33, y + 5, color, false);
        }
    }

    private boolean hasProblem(MissionObjective objective) {
        return !objective.problem().isEmpty() || objective.type() == Type.GO && library.placeName(objective.placeId()).isEmpty();
    }

    private void renderTexts(GuiGraphics graphics, int mouseX, int mouseY) {
        graphics.fill(contentX, bodyY(), contentX + listWidth(), bodyBottom(), NpcUiTheme.PANEL_INNER);
        int y = bodyY();
        for (Mission.Text type : Mission.Text.values()) {
            Zone zone = new Zone(contentX, y, listWidth(), LIST_ROW, () -> {
                selectedText = type;
                rebuild();
            });
            zones.add(zone);
            boolean active = type == selectedText;
            if (active || zone.contains(mouseX, mouseY)) {
                graphics.fill(contentX, y, contentX + listWidth(), y + LIST_ROW, active ? 0xFF2F5F5A : 0xFF3A4456);
            }
            graphics.drawString(font, shorten(type.displayName(), listWidth() - 8), contentX + 4, y + 5, active ? NpcUiTheme.TEXT : NpcUiTheme.MUTED, false);
            y += LIST_ROW;
        }
        String speaker = selectedText == Mission.Text.FINISH ? mission.closerName() : mission.giverName();
        NpcUiTheme.label(graphics, font, shorten((speaker.isBlank() ? "El NPC" : speaker) + (selectedText == Mission.Text.FINISH && mission.paysInstantly() ? " dice en el chat:" : " dice:"), right() - editorX()), editorX(), bodyY() + 2);
        if (mission.text(selectedText).isBlank()) {
            int lineY = bodyBottom() - 20;
            for (String line : NpcUiTheme.wrap(font, "Vacío dirá: " + selectedText.automatic(), right() - editorX(), 2)) {
                NpcUiTheme.label(graphics, font, line, editorX(), lineY);
                lineY += 10;
            }
        }
    }

    private void renderRewards(GuiGraphics graphics, int mouseX, int mouseY) {
        List<Mission.Reward> rewards = mission.rewards();
        NpcUiTheme.label(graphics, font, "Objetos que recibe", contentX, bodyY() + 2);
        for (int index = 0; index < rewards.size(); index++) {
            Mission.Reward reward = rewards.get(index);
            itemSlot(graphics, rewardX(index), rewardY(index), reward.item(), false, mouseX, mouseY, () -> open(ItemPickerScreen.stack(this, "¿Qué recompensa?", reward::setItem)));
        }
        if (rewards.size() < Mission.MAX_REWARDS) {
            int x = rewardX(rewards.size());
            int y = rewardY(rewards.size());
            NpcUiTheme.slot(graphics, x, y, NpcUiTheme.BORDER);
            graphics.drawString(font, "+", x + 6, y + 5, NpcUiTheme.ACCENT, false);
            zones.add(new Zone(x, y, 18, 18, () -> open(ItemPickerScreen.stack(this, "¿Qué recompensa?", item -> rewards.add(new Mission.Reward(item, 1))))));
        }
        int y = bodyY() + 60;
        NpcUiTheme.label(graphics, font, "Experiencia", contentX, y + 4);
        NpcUiTheme.label(graphics, font, "Amistad", contentX, y + 24);
        NpcUiTheme.label(graphics, font, shorten("puntos con quien la entrega", contentWidth - 114), contentX + 114, y + 24);
        if (!mission.endsWithNpc()) {
            NpcUiTheme.label(graphics, font, "La recibe", contentX, y + 46);
            String help = mission.isInstantReward() ? "Al cumplir el último objetivo, esté donde esté. " + giverOr("El NPC") + " se despide por el chat."
                    : "Tiene que volver a hablar con " + giverOr("quien la da") + " para recibirla.";
            int helpY = y + 64;
            for (String line : NpcUiTheme.wrap(font, help, contentWidth, 2)) {
                NpcUiTheme.label(graphics, font, line, contentX, helpY);
                helpY += 10;
            }
            return;
        }
        String closer = mission.closerName();
        String text = closer.isBlank() ? "La entrega el NPC del último objetivo, o quien da la misión." : "La recompensa la entrega " + closer + ".";
        int lineY = y + 46;
        for (String line : NpcUiTheme.wrap(font, text, contentWidth, 2)) {
            graphics.drawString(font, line, contentX, lineY, NpcUiTheme.TEXT, false);
            lineY += 10;
        }
    }

    private void renderRules(GuiGraphics graphics) {
        MissionRules rules = mission.rules();
        String[] labels = {"Se repite", "Después de", "Amistad", "Tiempo", "Si muere"};
        for (int row = 0; row < labels.length; row++) {
            NpcUiTheme.label(graphics, font, labels[row], contentX, rulesY(row) + 4);
        }
        NpcUiTheme.label(graphics, font, shorten(rules.repeat().help(), contentWidth), contentX, rulesY(0) + 20);
        if (rules.requiredLevel() != FriendshipLevel.STRANGER) {
            String giver = mission.giverName().isBlank() ? "quien la da" : mission.giverName();
            NpcUiTheme.label(graphics, font, shorten("o más, con " + giver, right() - rulesX() - 95), rulesX() + 95, rulesY(2) + 4);
        }
        NpcUiTheme.label(graphics, font, shorten("minutos para hacerla (0 = sin límite)", right() - rulesX() - 41), rulesX() + 41, rulesY(3) + 4);
    }

    private void itemSlot(GuiGraphics graphics, int x, int y, ItemStack stack, boolean missing, int mouseX, int mouseY, Runnable onClick) {
        Zone zone = new Zone(x, y, 18, 18, onClick);
        zones.add(zone);
        boolean over = zone.contains(mouseX, mouseY);
        NpcUiTheme.slot(graphics, x, y, over ? NpcUiTheme.ACCENT : missing ? NpcUiTheme.WARNING : NpcUiTheme.BORDER);
        if (stack.isEmpty()) {
            graphics.drawString(font, "+", x + 6, y + 5, NpcUiTheme.ACCENT, false);
            return;
        }
        graphics.renderItem(stack, x + 1, y + 1);
        if (over) {
            hovered = stack;
        }
    }

    @Override
    protected void renderOverlay(GuiGraphics graphics, int mouseX, int mouseY) {
        if (!hovered.isEmpty()) {
            graphics.renderTooltip(font, hovered, mouseX, mouseY);
        }
    }

    // ---- Interacción ----

    @Override
    protected String footerHint() {
        String problem = mission.problem();
        return !problem.isEmpty() ? problem : mission.isEnabled() ? "Lista." : "Lista, pero apagada.";
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double deltaX, double deltaY) {
        if (tab == Tab.OBJECTIVES && mouseX < editorX()) {
            scroll -= (int) Math.signum(deltaY);
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, deltaX, deltaY);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    protected boolean hasChanges() {
        return !mission.save(registries()).equals(savedState);
    }

    /** El servidor responde abriendo otra vez la lista de misiones. */
    @Override
    protected void save() {
        PacketDistributor.sendToServer(new MissionEditPayload(MissionEditPayload.SAVE_MISSION, mission.id(), mission.save(registries())));
        closeNow();
    }

    @Override
    public void onClose() {
        super.onClose();
        if (Minecraft.getInstance().screen == null) {
            PacketDistributor.sendToServer(new MissionEditPayload(MissionEditPayload.OPEN_LIST, 0));
        }
    }
}

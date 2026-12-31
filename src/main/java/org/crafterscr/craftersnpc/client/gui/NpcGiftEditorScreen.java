package org.crafterscr.craftersnpc.client.gui;

import org.crafterscr.craftersnpc.friendship.FriendshipLevel;
import org.crafterscr.craftersnpc.gift.NpcGiftData;
import org.crafterscr.craftersnpc.gift.NpcGiftData.Reaction;
import org.crafterscr.craftersnpc.gift.NpcGiftMessages;
import org.crafterscr.craftersnpc.gift.NpcGiftReward;
import org.crafterscr.craftersnpc.network.OpenNpcGiftEditorPayload;
import org.crafterscr.craftersnpc.network.SaveNpcGiftEditorPayload;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.FormattedCharSequence;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;
import java.util.function.Supplier;

/**
 * Pantalla de amistad y regalos.
 *
 * <p>Edita una copia de NpcGiftData y la envía completa al guardar, así que
 * cambiar de pestaña nunca pierde datos.</p>
 */
public class NpcGiftEditorScreen extends Screen {
    private static final int SLOT = 19;
    private static final int PHRASE_ROW = 13;

    private enum Page {
        TASTES("Gustos"), REWARDS("Premios"), PHRASES("Frases"), SETTINGS("Ajustes");

        private final String label;

        Page(String label) {
            this.label = label;
        }
    }

    /** Momentos en los que el NPC dice una frase, en el orden en que se muestran. */
    private record Moment(String type, String label, String help) {
    }

    private static final List<Moment> MOMENTS = List.of(
            new Moment(NpcGiftMessages.LOVED, "Le encanta", "Al recibir algo que le encanta"),
            new Moment(NpcGiftMessages.LIKED, "Le gusta", "Al recibir algo que le gusta"),
            new Moment(NpcGiftMessages.NEUTRAL, "Neutral", "Al recibir cualquier otra cosa"),
            new Moment(NpcGiftMessages.DISLIKED, "No le gusta", "Al recibir algo que no le gusta"),
            new Moment(NpcGiftMessages.DAILY_LIMIT, "Ya recibió hoy", "Si ya recibió su regalo del día"),
            new Moment(NpcGiftMessages.REWARD, "Da una sorpresa", "Al dar un premio sorpresa"),
            new Moment(NpcGiftMessages.LEVEL_UP, "Sube de nivel", "Al subir de nivel con un regalo"),
            new Moment(NpcGiftMessages.talkType(1), "Charla: Conocido", "Al hablar, desde Conocido"),
            new Moment(NpcGiftMessages.talkType(2), "Charla: Amigo", "Al hablar, desde Amigo"),
            new Moment(NpcGiftMessages.talkType(3), "Charla: Mejor amigo", "Al hablar, solo con mejores amigos"));

    /** Zona donde se puede hacer clic sin ser un widget, como la casilla de un ítem. */
    private record Zone(int x, int y, int width, int height, Runnable onClick, ItemEntryView entry, String hint) {
        boolean contains(double mouseX, double mouseY) {
            return mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + height;
        }
    }

    /** Valor centrado entre los botones - y +. */
    private record ValueLabel(int centerX, int y, Supplier<String> text) {
    }

    private final int entityId;
    private final NpcGiftData data;
    private final CompoundTag savedState;
    private final Map<String, ItemEntryView> views = new HashMap<>();
    private final Map<Reaction, Integer> tasteScroll = new EnumMap<>(Reaction.class);
    private final List<Zone> zones = new ArrayList<>();
    private final List<ValueLabel> values = new ArrayList<>();

    private Page page = Page.TASTES;
    private int selectedReward = -1;
    private int rewardScroll;
    private Moment moment = MOMENTS.get(0);
    private int selectedPhrase = -1;
    private int phraseScroll;
    private EditBox phraseBox;
    private String phraseDraft = "";
    private boolean confirmDiscard;

    private int left;
    private int top;
    private int panelWidth;
    private int panelHeight;
    private int contentX;
    private int contentY;
    private int contentWidth;
    private int contentHeight;

    public NpcGiftEditorScreen(OpenNpcGiftEditorPayload payload) {
        super(Component.literal("Amistad con " + payload.npcName()));
        this.entityId = payload.entityId();
        this.data = NpcGiftData.load(payload.data());
        this.savedState = data.save();
    }

    // ---- Construcción ----

    @Override
    protected void init() {
        panelWidth = Math.min(430, width - 12);
        panelHeight = Math.min(250, height - 12);
        left = (width - panelWidth) / 2;
        top = (height - panelHeight) / 2;
        contentX = left + 8;
        contentY = top + 46;
        contentWidth = panelWidth - 16;
        contentHeight = panelHeight - 46 - 28;
        rebuild();
    }

    private void rebuild() {
        clearWidgets();
        setFocused(null);
        values.clear();
        phraseBox = null;

        int toggleWidth = 82;
        addRenderableWidget(new FlatButton(left + panelWidth - 8 - toggleWidth, top + 5, toggleWidth, 15,
                data.isEnabled() ? "Activado" : "Desactivado", data.isEnabled(), button -> {
            data.setEnabled(!data.isEnabled());
            rebuild();
        }));

        int tabWidth = (contentWidth - 9) / Page.values().length;
        for (Page option : Page.values()) {
            addRenderableWidget(new FlatButton(contentX + option.ordinal() * (tabWidth + 3), top + 24, tabWidth, 17, option.label, page == option, button -> {
                commitPhrase();
                page = option;
                rebuild();
            }));
        }

        switch (page) {
            case TASTES -> buildTastes();
            case REWARDS -> buildRewards();
            case PHRASES -> buildPhrases();
            case SETTINGS -> buildSettings();
        }

        int footerY = top + panelHeight - 23;
        addRenderableWidget(new FlatButton(left + panelWidth - 168, footerY, 78, 17, "Guardar", true, button -> save()));
        addRenderableWidget(new FlatButton(left + panelWidth - 86, footerY, 78, 17, "Cancelar", false, button -> onClose()));
    }

    /** Botones - y + alrededor de un valor. Con Shift cambia de 10 en 10. Devuelve el ancho usado. */
    private int stepper(int x, int y, int valueWidth, IntSupplier getter, IntConsumer setter, Supplier<String> text) {
        addRenderableWidget(new FlatButton(x, y, 13, 14, "-", false, button -> setter.accept(getter.getAsInt() - step())));
        values.add(new ValueLabel(x + 13 + valueWidth / 2, y + 3, text));
        addRenderableWidget(new FlatButton(x + 13 + valueWidth, y, 13, 14, "+", false, button -> setter.accept(getter.getAsInt() + step())));
        return 26 + valueWidth;
    }

    private static int step() {
        return Screen.hasShiftDown() ? 10 : 1;
    }

    private void buildTastes() {
        for (Reaction reaction : List.of(Reaction.LOVED, Reaction.LIKED, Reaction.DISLIKED)) {
            addRenderableWidget(new FlatButton(contentX + contentWidth - 62, tasteRowY(reaction), 58, 13, "+ Añadir", false, button ->
                    openTastePicker(reaction)));
        }
    }

    private void openTastePicker(Reaction reaction) {
        String title = reaction.displayName() + ": elige ítems o grupos";
        Minecraft.getInstance().setScreen(ItemPickerScreen.multiple(this, title, data.tastes(reaction), chosen -> {
            for (String entry : data.tastes(reaction)) {
                if (!chosen.contains(entry)) {
                    data.removeTaste(reaction, entry);
                }
            }
            chosen.forEach(entry -> data.addTaste(reaction, entry));
        }));
    }

    private int tasteRowY(Reaction reaction) {
        int row = switch (reaction) {
            case LOVED -> 0;
            case LIKED -> 1;
            default -> 2;
        };
        return contentY + 3 + row * 40;
    }

    private void buildRewards() {
        for (int level = 1; level <= FriendshipLevel.REACHABLE; level++) {
            int current = level;
            int y = levelRowY(level);
            stepper(contentX + 78, y + 2, 34, () -> data.threshold(current), value -> data.setThreshold(current, value),
                    () -> Integer.toString(data.threshold(current)));
            if (data.levelReward(level).isPresent()) {
                stepper(contentX + 202, y + 2, 30, () -> levelCount(current), value -> setLevelCount(current, value), () -> "x" + levelCount(current));
            }
        }

        int poolY = poolY();
        int chanceWidth = 26 + 36;
        stepper(contentX + contentWidth - 4 - chanceWidth, poolY, 36, () -> (int) Math.round(data.rewardChance()), data::setRewardChance,
                () -> formatPercent(data.rewardChance()));

        if (selectedReward >= data.rewardPool().size()) {
            selectedReward = -1;
        }
        if (selectedReward >= 0) {
            int y = poolY + 39;
            int x = contentX + 18;
            x += stepper(x, y, 22, () -> reward().min(), value -> changeReward(value, Math.max(value, reward().max()), reward().weight()), () -> Integer.toString(reward().min())) + 12;
            x += stepper(x, y, 22, () -> reward().max(), value -> changeReward(Math.min(Math.max(1, value), reward().min()), value, reward().weight()), () -> Integer.toString(reward().max())) + 30;
            stepper(x, y, 22, () -> reward().weight(), value -> changeReward(reward().min(), reward().max(), value), () -> Integer.toString(reward().weight()));
            addRenderableWidget(new FlatButton(contentX + contentWidth - 44, y, 40, 14, "Quitar", false, button -> {
                data.rewardPool().remove(selectedReward);
                selectedReward = -1;
                rebuild();
            }));
        }
    }

    private int levelRowY(int level) {
        return contentY + 14 + (level - 1) * 20;
    }

    private int poolY() {
        return contentY + 79;
    }

    private int levelCount(int level) {
        return data.levelReward(level).map(NpcGiftReward::min).orElse(1);
    }

    private void setLevelCount(int level, int count) {
        data.levelReward(level).ifPresent(reward -> data.setLevelReward(level, new NpcGiftReward(reward.item(), count, 1, 1)));
    }

    private NpcGiftReward reward() {
        return data.rewardPool().get(selectedReward);
    }

    private void changeReward(int min, int max, int weight) {
        data.rewardPool().set(selectedReward, new NpcGiftReward(reward().item(), min, max, weight));
    }

    private void buildPhrases() {
        int x = phraseListX();
        int boxY = contentY + contentHeight - 35;
        int listWidth = contentX + contentWidth - x;

        phraseBox = new EditBox(font, x, boxY, listWidth, 16, Component.literal("Frase"));
        phraseBox.setMaxLength(NpcGiftMessages.MAX_PHRASE_LENGTH);
        phraseBox.setHint(Component.literal("Escribe una frase..."));
        phraseBox.setValue(phraseDraft);
        phraseBox.setResponder(value -> phraseDraft = value);
        addRenderableWidget(phraseBox);

        int buttonWidth = (listWidth - 4) / 2;
        addRenderableWidget(new FlatButton(x, boxY + 19, buttonWidth, 15, selectedPhrase >= 0 ? "Cambiar frase" : "+ Añadir frase", false, button -> {
            commitPhrase();
            rebuild();
        }));
        FlatButton remove = new FlatButton(x + buttonWidth + 4, boxY + 19, buttonWidth, 15, "Quitar frase", false, button -> {
            data.messages().remove(moment.type(), selectedPhrase + 1);
            selectPhrase(-1);
            rebuild();
        });
        remove.active = selectedPhrase >= 0;
        addRenderableWidget(remove);
    }

    private int phraseListX() {
        return contentX + 118;
    }

    private int visiblePhrases() {
        return Math.max(1, (contentHeight - 14 - 40) / PHRASE_ROW);
    }

    private void selectPhrase(int index) {
        selectedPhrase = index;
        phraseDraft = index < 0 ? "" : data.messages().get(moment.type()).get(index);
    }

    /** Aplica lo que esté escrito, para no perderlo al cambiar de frase, de pestaña o al guardar. */
    private void commitPhrase() {
        if (!phraseDraft.isBlank()) {
            if (selectedPhrase >= 0) {
                data.messages().set(moment.type(), selectedPhrase, phraseDraft);
            } else {
                data.messages().add(moment.type(), phraseDraft);
            }
        }
        selectPhrase(-1);
    }

    private void buildSettings() {
        int half = contentWidth / 2;
        int row = 0;
        for (Reaction reaction : Reaction.values()) {
            setting(contentX, half, row++, () -> data.points(reaction), value -> data.setPoints(reaction, value), () -> signed(data.points(reaction)));
        }
        int x = contentX + half;
        setting(x, half, 0, data::talkPoints, data::setTalkPoints, () -> signed(data.talkPoints()));
        setting(x, half, 1, data::hitPenalty, data::setHitPenalty, () -> signed(-data.hitPenalty()));
        setting(x, half, 2, data::giftsPerDay, data::setGiftsPerDay, () -> data.giftsPerDay() == 0 ? "Libre" : Integer.toString(data.giftsPerDay()));
        addRenderableWidget(new FlatButton(x + half - 60, settingY(3), 56, 14, data.consumesGift() ? "Sí" : "No", data.consumesGift(), button -> {
            data.setConsumesGift(!data.consumesGift());
            rebuild();
        }));
    }

    private void setting(int x, int columnWidth, int row, IntSupplier getter, IntConsumer setter, Supplier<String> text) {
        stepper(x + columnWidth - 60, settingY(row), 30, getter, setter, text);
    }

    private int settingY(int row) {
        return contentY + 16 + row * 18;
    }

    // ---- Dibujo ----

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderBackground(graphics, mouseX, mouseY, partialTick);
        zones.clear();
        NpcUiTheme.panel(graphics, left, top, panelWidth, panelHeight);
        graphics.drawString(font, font.plainSubstrByWidth(title.getString(), panelWidth - 106), left + 8, top + 9, NpcUiTheme.TEXT, false);

        switch (page) {
            case TASTES -> renderTastes(graphics);
            case REWARDS -> renderRewards(graphics);
            case PHRASES -> renderPhrases(graphics, mouseX, mouseY);
            case SETTINGS -> renderSettings(graphics);
        }

        renderStatus(graphics);
        NpcUiTheme.widgets(graphics, renderables, mouseX, mouseY, partialTick);
        for (ValueLabel value : values) {
            String text = value.text().get();
            graphics.drawString(font, text, value.centerX() - font.width(text) / 2, value.y(), NpcUiTheme.TEXT, false);
        }

        for (Zone zone : zones) {
            if (zone.entry() != null && zone.contains(mouseX, mouseY)) {
                renderEntryTooltip(graphics, font, zone.entry(), zone.hint(), mouseX, mouseY);
            }
        }
    }

    private void renderStatus(GuiGraphics graphics) {
        String text;
        int color = NpcUiTheme.MUTED;
        if (confirmDiscard) {
            text = "Pulsa Cancelar otra vez para descartar.";
            color = NpcUiTheme.WARNING;
        } else if (hasChanges()) {
            text = "Cambios sin guardar";
            color = NpcUiTheme.WARNING;
        } else {
            text = data.isEnabled() ? "" : "Actívalo para que reciba regalos.";
        }
        int maxWidth = panelWidth - 184;
        List<FormattedCharSequence> lines = font.split(Component.literal(text), maxWidth);
        int y = top + panelHeight - (lines.size() > 1 ? 23 : 18);
        for (FormattedCharSequence line : lines.subList(0, Math.min(2, lines.size()))) {
            graphics.drawString(font, line, left + 8, y, color, false);
            y += 9;
        }
    }

    private void renderTastes(GuiGraphics graphics) {
        renderTasteRow(graphics, Reaction.LOVED, NpcUiTheme.LOVED);
        renderTasteRow(graphics, Reaction.LIKED, NpcUiTheme.LIKED);
        renderTasteRow(graphics, Reaction.DISLIKED, NpcUiTheme.DISLIKED);
        String neutral = "Todo lo demás es neutral (" + signed(data.points(Reaction.NEUTRAL)) + ").";
        if (contentHeight >= 146) {
            neutral += " Los jugadores no ven esta lista: la descubren regalando.";
        }
        renderWrapped(graphics, neutral, contentX + 4, contentY + 125, contentWidth - 8, 2);
    }

    private void renderTasteRow(GuiGraphics graphics, Reaction reaction, int color) {
        int y = tasteRowY(reaction);
        List<String> entries = data.tastes(reaction);
        graphics.fill(contentX, y - 3, contentX + contentWidth, y + 35, NpcUiTheme.PANEL_INNER);
        graphics.fill(contentX, y - 3, contentX + 2, y + 35, color);
        graphics.drawString(font, reaction.displayName() + " (" + signed(data.points(reaction)) + ")", contentX + 7, y + 2, color, false);

        if (entries.isEmpty()) {
            NpcUiTheme.label(graphics, font, "Nada todavía. Pulsa + Añadir.", contentX + 7, y + 20);
            return;
        }
        int scroll = clampScroll(tasteScroll.getOrDefault(reaction, 0), entries.size());
        tasteScroll.put(reaction, scroll);
        renderSlots(graphics, entries, scroll, y + 15, (index, entry) -> data.removeTaste(reaction, entry), -1, "Clic para quitar",
                delta -> tasteScroll.merge(reaction, delta, Integer::sum));
    }

    private interface SlotAction {
        void run(int index, String entry);
    }

    /** Fila de casillas con flechas a los lados si no caben todas. */
    private void renderSlots(GuiGraphics graphics, List<String> entries, int scroll, int y, SlotAction action, int highlighted, String hint, IntConsumer onScroll) {
        int fit = slotsPerRow();
        int x = contentX + 16;
        for (int index = scroll; index < Math.min(entries.size(), scroll + fit); index++) {
            int current = index;
            String entry = entries.get(index);
            renderSlot(graphics, x, y, entry, index == highlighted, () -> action.run(current, entry), hint);
            x += SLOT;
        }
        if (scroll > 0) {
            arrow(graphics, "<", contentX + 5, y, () -> onScroll.accept(-fit));
        }
        if (scroll + fit < entries.size()) {
            arrow(graphics, ">", contentX + contentWidth - 11, y, () -> onScroll.accept(fit));
        }
    }

    private void arrow(GuiGraphics graphics, String text, int x, int y, Runnable onClick) {
        graphics.drawString(font, text, x, y + 5, NpcUiTheme.ACCENT, false);
        zones.add(new Zone(x - 4, y, 14, 18, onClick, null, null));
    }

    private void renderSlot(GuiGraphics graphics, int x, int y, String key, boolean highlighted, Runnable onClick, String hint) {
        ItemEntryView view = views.computeIfAbsent(key, ItemEntryView::of);
        NpcUiTheme.slot(graphics, x, y, highlighted ? NpcUiTheme.ACCENT : NpcUiTheme.BORDER);
        graphics.renderItem(view.icon(), x + 1, y + 1);
        if (view.isGroup()) {
            graphics.renderItemDecorations(font, view.icon(), x + 1, y + 1, "#");
        }
        zones.add(new Zone(x, y, 18, 18, onClick, view, hint));
    }

    private int slotsPerRow() {
        return (contentWidth - 32) / SLOT;
    }

    private int clampScroll(int scroll, int size) {
        return Math.max(0, Math.min(Math.max(0, size - slotsPerRow()), scroll));
    }

    private void renderRewards(GuiGraphics graphics) {
        graphics.fill(contentX, contentY, contentX + contentWidth, contentY + 74, NpcUiTheme.PANEL_INNER);
        NpcUiTheme.label(graphics, font, font.plainSubstrByWidth("Al subir de nivel (una vez por jugador)", contentWidth - 8), contentX + 4, contentY + 3);
        for (int level = 1; level <= FriendshipLevel.REACHABLE; level++) {
            int current = level;
            int y = levelRowY(level);
            FriendshipLevel friendship = FriendshipLevel.byNumber(level);
            graphics.drawString(font, friendship.displayName(), contentX + 6, y + 5, friendship.color(), false);
            NpcUiTheme.label(graphics, font, "pts", contentX + 142, y + 5);
            int slotX = contentX + 180;
            data.levelReward(level).ifPresentOrElse(
                    reward -> {
                        renderSlot(graphics, slotX, y, reward.item(), false, () -> openLevelPicker(current), "Clic para cambiar");
                        int removeX = contentX + 264;
                        graphics.drawString(font, "x", removeX, y + 5, NpcUiTheme.DISLIKED, false);
                        zones.add(new Zone(removeX - 4, y, 14, 18, () -> {
                            data.setLevelReward(current, null);
                            rebuild();
                        }, null, null));
                    },
                    () -> {
                        NpcUiTheme.slot(graphics, slotX, y, NpcUiTheme.BORDER);
                        graphics.drawString(font, "+", slotX + 6, y + 5, NpcUiTheme.ACCENT, false);
                        zones.add(new Zone(slotX, y, 18, 18, () -> openLevelPicker(current), null, null));
                        NpcUiTheme.label(graphics, font, "Sin premio", slotX + 23, y + 5);
                    });
        }

        int y = poolY();
        graphics.fill(contentX, y - 3, contentX + contentWidth, y + 56, NpcUiTheme.PANEL_INNER);
        NpcUiTheme.label(graphics, font, font.plainSubstrByWidth("Sorpresa al recibir algo que le gusta:", contentWidth - 74), contentX + 4, y + 3);

        List<String> pool = data.rewardPool().stream().map(NpcGiftReward::item).toList();
        rewardScroll = clampScroll(rewardScroll, pool.size() + 1);
        renderSlots(graphics, pool, rewardScroll, y + 17, (index, entry) -> {
            selectedReward = selectedReward == index ? -1 : index;
            rebuild();
        }, selectedReward, "Clic para ajustar", delta -> rewardScroll += delta);
        int plusIndex = pool.size() - rewardScroll;
        if (plusIndex < slotsPerRow() && pool.size() < NpcGiftData.MAX_REWARDS) {
            int plusX = contentX + 16 + plusIndex * SLOT;
            NpcUiTheme.slot(graphics, plusX, y + 17, NpcUiTheme.BORDER);
            graphics.drawString(font, "+", plusX + 6, y + 22, NpcUiTheme.ACCENT, false);
            zones.add(new Zone(plusX, y + 17, 18, 18, this::openRewardPicker, null, null));
        }

        if (selectedReward >= 0 && selectedReward < data.rewardPool().size()) {
            int labelY = y + 42;
            NpcUiTheme.label(graphics, font, "De", contentX + 4, labelY);
            NpcUiTheme.label(graphics, font, "a", contentX + 69, labelY);
            NpcUiTheme.label(graphics, font, "Peso", contentX + 128, labelY);
            long share = Math.round(100.0D * reward().weight() / data.totalRewardWeight());
            NpcUiTheme.label(graphics, font, "= " + share + "%", contentX + 208, labelY);
        } else {
            String hint = pool.isEmpty() ? "Pulsa + para añadir premios." : "Clic en un premio para ajustar su cantidad.";
            NpcUiTheme.label(graphics, font, font.plainSubstrByWidth(hint, contentWidth - 8), contentX + 4, y + 42);
        }
    }

    private void openLevelPicker(int level) {
        String title = "Premio al llegar a " + FriendshipLevel.byNumber(level).displayName();
        Minecraft.getInstance().setScreen(ItemPickerScreen.single(this, title, item ->
                data.setLevelReward(level, new NpcGiftReward(item, levelCount(level), 1, 1))));
    }

    private void openRewardPicker() {
        Minecraft.getInstance().setScreen(ItemPickerScreen.single(this, "Añadir premio sorpresa", item -> {
            data.rewardPool().add(new NpcGiftReward(item, 1, 1, 1));
            selectedReward = data.rewardPool().size() - 1;
            rewardScroll = data.rewardPool().size();
        }));
    }

    private void renderPhrases(GuiGraphics graphics, int mouseX, int mouseY) {
        int listWidth = 113;
        graphics.fill(contentX, contentY, contentX + listWidth, contentY + contentHeight, NpcUiTheme.PANEL_INNER);
        int rowHeight = Math.min(17, contentHeight / MOMENTS.size());
        for (int index = 0; index < MOMENTS.size(); index++) {
            Moment option = MOMENTS.get(index);
            int y = contentY + index * rowHeight;
            Zone zone = new Zone(contentX, y, listWidth, rowHeight, () -> {
                commitPhrase();
                moment = option;
                phraseScroll = 0;
                rebuild();
            }, null, null);
            zones.add(zone);
            boolean active = option == moment;
            if (active || zone.contains(mouseX, mouseY)) {
                graphics.fill(contentX, y, contentX + listWidth, y + rowHeight, active ? 0xFF2F5F5A : 0xFF3A4456);
            }
            int textY = y + (rowHeight - 8) / 2;
            graphics.drawString(font, option.label(), contentX + 4, textY, active ? NpcUiTheme.TEXT : NpcUiTheme.MUTED, false);
            int count = data.messages().count(option.type());
            if (count > 0) {
                String text = Integer.toString(count);
                graphics.drawString(font, text, contentX + listWidth - 3 - font.width(text), textY, NpcUiTheme.ACCENT, false);
            }
        }

        int x = phraseListX();
        int phraseWidth = contentX + contentWidth - x;
        NpcUiTheme.label(graphics, font, font.plainSubstrByWidth(moment.help(), phraseWidth), x, contentY + 2);
        int listY = contentY + 14;
        int rows = visiblePhrases();
        graphics.fill(x, listY - 1, x + phraseWidth, listY + rows * PHRASE_ROW + 1, NpcUiTheme.PANEL_INNER);

        List<String> phrases = data.messages().get(moment.type());
        if (phrases.isEmpty()) {
            String fallback = NpcGiftMessages.defaultFor(moment.type());
            String text = fallback.isEmpty()
                    ? "Sin frases: usa solo sus diálogos normales."
                    : "Sin frases propias. Dirá: \"" + fallback + "\"";
            renderWrapped(graphics, text, x + 4, listY + 3, phraseWidth - 8, 3);
            renderWrapped(graphics, "Escribe @player para usar el nombre del jugador.", x + 4, listY + 36, phraseWidth - 8, 2);
            return;
        }
        phraseScroll = Math.max(0, Math.min(Math.max(0, phrases.size() - rows), phraseScroll));
        for (int index = phraseScroll; index < Math.min(phrases.size(), phraseScroll + rows); index++) {
            int current = index;
            int y = listY + (index - phraseScroll) * PHRASE_ROW;
            if (index == selectedPhrase) {
                graphics.fill(x, y, x + phraseWidth, y + PHRASE_ROW, 0xFF2F5F5A);
            }
            graphics.drawString(font, shorten(phrases.get(index), phraseWidth - 8), x + 4, y + 3, NpcUiTheme.TEXT, false);
            zones.add(new Zone(x, y, phraseWidth, PHRASE_ROW, () -> {
                boolean same = selectedPhrase == current;
                commitPhrase();
                selectPhrase(same ? -1 : current);
                rebuild();
            }, null, null));
        }
    }

    private void renderSettings(GuiGraphics graphics) {
        int half = contentWidth / 2;
        graphics.fill(contentX, contentY, contentX + contentWidth, contentY + 90, NpcUiTheme.PANEL_INNER);
        NpcUiTheme.label(graphics, font, "Puntos por regalo", contentX + 4, contentY + 4);
        NpcUiTheme.label(graphics, font, "Trato diario", contentX + half + 6, contentY + 4);
        for (Reaction reaction : Reaction.values()) {
            settingLabel(graphics, reaction.displayName(), contentX + 6, reaction.ordinal(), half);
        }
        settingLabel(graphics, "Hablarle", contentX + half + 6, 0, half);
        settingLabel(graphics, "Golpearlo", contentX + half + 6, 1, half);
        settingLabel(graphics, "Regalos al día", contentX + half + 6, 2, half);
        settingLabel(graphics, "Se los queda", contentX + half + 6, 3, half);
        renderWrapped(graphics, "El jugador se agacha y hace clic derecho con un objeto para regalarlo. Hablarle suma una vez al día, "
                + "y repetir el mismo regalo vale la mitad cada vez. Shift + clic en - o + cambia de 10 en 10.", contentX + 4, contentY + 96, contentWidth - 8, (contentHeight - 96) / 10);
    }

    private void settingLabel(GuiGraphics graphics, String text, int x, int row, int columnWidth) {
        graphics.drawString(font, font.plainSubstrByWidth(text, columnWidth - 68), x, settingY(row) + 3, NpcUiTheme.TEXT, false);
    }

    private void renderWrapped(GuiGraphics graphics, String text, int x, int y, int maxWidth, int maxLines) {
        List<FormattedCharSequence> lines = font.split(Component.literal(text), maxWidth);
        for (int index = 0; index < Math.min(maxLines, lines.size()); index++) {
            graphics.drawString(font, lines.get(index), x, y + index * 10, NpcUiTheme.MUTED, false);
        }
    }

    static void renderEntryTooltip(GuiGraphics graphics, Font font, ItemEntryView entry, String hint, int mouseX, int mouseY) {
        List<Component> lines = new ArrayList<>();
        lines.add(Component.literal(entry.name()));
        entry.details().forEach(detail -> lines.add(Component.literal("\u00a77" + detail)));
        if (hint != null) {
            lines.add(Component.literal("\u00a7b" + hint));
        }
        graphics.renderComponentTooltip(font, lines, mouseX, mouseY);
    }

    private String shorten(String text, int maxWidth) {
        return font.width(text) <= maxWidth ? text : font.plainSubstrByWidth(text, maxWidth - font.width("...")) + "...";
    }

    private static String signed(int value) {
        return value > 0 ? "+" + value : Integer.toString(value);
    }

    private static String formatPercent(double value) {
        return value == Math.rint(value) ? (int) value + "%" : String.format(Locale.ROOT, "%.1f%%", value);
    }

    // ---- Interacción ----

    /** Al reconstruir la pantalla durante un clic, el botón pulsado ya no existe y no debe quedar enfocado. */
    private boolean clickWidgets(double mouseX, double mouseY, int button) {
        boolean handled = super.mouseClicked(mouseX, mouseY, button);
        if (getFocused() != null && !children().contains(getFocused())) {
            setFocused(null);
        }
        return handled;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        /* Cancelar necesita saber si ya se había avisado, así que se olvida después del clic y no antes. */
        boolean asked = confirmDiscard;
        for (Zone zone : List.copyOf(zones)) {
            if (zone.contains(mouseX, mouseY)) {
                confirmDiscard = false;
                playClick();
                zone.onClick().run();
                return true;
            }
        }
        boolean handled = clickWidgets(mouseX, mouseY, button);
        if (asked) {
            confirmDiscard = false;
        }
        return handled;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double deltaX, double deltaY) {
        int delta = -(int) Math.signum(deltaY);
        switch (page) {
            case TASTES -> {
                for (Reaction reaction : List.of(Reaction.LOVED, Reaction.LIKED, Reaction.DISLIKED)) {
                    if (mouseY >= tasteRowY(reaction) - 3 && mouseY < tasteRowY(reaction) + 35) {
                        tasteScroll.merge(reaction, delta, Integer::sum);
                    }
                }
            }
            case REWARDS -> rewardScroll += delta;
            case PHRASES -> phraseScroll += delta;
            case SETTINGS -> {
            }
        }
        return true;
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        boolean enter = keyCode == org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER || keyCode == org.lwjgl.glfw.GLFW.GLFW_KEY_KP_ENTER;
        if (enter && phraseBox != null && phraseBox.isFocused()) {
            commitPhrase();
            rebuild();
            setFocused(phraseBox);
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    static void playClick() {
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
    }

    private boolean hasChanges() {
        String original = selectedPhrase < 0 ? "" : data.messages().get(moment.type()).get(selectedPhrase);
        return !phraseDraft.strip().equals(original) || !data.save().equals(savedState);
    }

    private void save() {
        commitPhrase();
        PacketDistributor.sendToServer(new SaveNpcGiftEditorPayload(entityId, data.save()));
        super.onClose();
    }

    /** Con cambios pendientes pide confirmar, para no perderlos por pulsar Esc. */
    @Override
    public void onClose() {
        if (hasChanges() && !confirmDiscard) {
            confirmDiscard = true;
            return;
        }
        super.onClose();
    }
}

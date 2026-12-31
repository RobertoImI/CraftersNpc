package org.crafterscr.craftersnpc.client.gui;

import org.crafterscr.craftersnpc.mission.MissionItem;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Predicate;

/** Selector de ítems por icono, con buscador. Puede elegir uno o varios, e incluir grupos (tags). */
class ItemPickerScreen extends Screen {
    private static final int CELL = 18;

    private enum Filter {
        ALL("Todos"), INVENTORY("Mi inventario"), GROUPS("Grupos");

        private final String label;

        Filter(String label) {
            this.label = label;
        }
    }

    private final Screen parent;
    private final boolean multiple;
    private final Consumer<Set<String>> onDone;
    private final Set<String> selected;
    private final List<ItemEntryView> items = new ArrayList<>();
    private final List<ItemEntryView> inventory = new ArrayList<>();
    private final List<ItemEntryView> groups = new ArrayList<>();
    private List<ItemEntryView> visible = List.of();
    private Filter filter = Filter.ALL;
    private String query = "";
    private Consumer<ItemStack> onPickStack;
    private Consumer<MissionItem> onPickMissionItem;
    private Runnable showMore;
    private int scrollRow;
    private int left;
    private int top;
    private int panelWidth;
    private int panelHeight;
    private int gridX;
    private int gridY;
    private int columns;
    private int rows;

    /** Elige varios ítems o grupos a la vez. */
    static ItemPickerScreen multiple(Screen parent, String title, List<String> current, Consumer<Set<String>> onDone) {
        return new ItemPickerScreen(parent, title, true, current, onDone);
    }

    /** Elige un solo ítem y vuelve al instante. */
    static ItemPickerScreen single(Screen parent, String title, Consumer<String> onDone) {
        return new ItemPickerScreen(parent, title, false, List.of(), chosen -> chosen.forEach(onDone));
    }

    /** Elige un solo ítem. Desde "Mi inventario" conserva encantamientos y nombre. */
    static ItemPickerScreen stack(Screen parent, String title, Consumer<ItemStack> onPick) {
        ItemPickerScreen screen = new ItemPickerScreen(parent, title, false, List.of(), chosen -> { });
        screen.onPickStack = onPick;
        screen.loadExactInventory();
        return screen;
    }

    /** Elige lo que pide una misión: un ítem, uno exacto de "Mi inventario" o, si se permite, un grupo. */
    static ItemPickerScreen missionItem(Screen parent, String title, boolean allowGroups, Consumer<MissionItem> onPick) {
        ItemPickerScreen screen = new ItemPickerScreen(parent, title, false, List.of(), chosen -> { });
        screen.onPickMissionItem = onPick;
        screen.loadExactInventory();
        if (allowGroups) {
            screen.loadGroups();
        }
        return screen;
    }

    /**
     * Como missionItem, pero solo con lo que cumple la condición.
     *
     * @param wider condición menos exigente para el botón "Ver más", por si otro mod consigue algo de una
     *              forma que no se puede detectar; null para no mostrar el botón
     */
    static ItemPickerScreen missionItem(Screen parent, String title, Predicate<ItemStack> condition, Predicate<ItemStack> wider, Consumer<MissionItem> onPick) {
        ItemPickerScreen screen = missionItem(parent, title, true, onPick);
        screen.items.removeIf(entry -> !condition.test(entry.icon()));
        screen.inventory.removeIf(entry -> !condition.test(entry.icon()));
        screen.groups.removeIf(entry -> !MissionItem.of(entry.key()).isAllOf(condition));
        if (wider != null) {
            screen.showMore = () -> Minecraft.getInstance().setScreen(missionItem(parent, title, wider, null, onPick));
        }
        return screen;
    }

    private ItemPickerScreen(Screen parent, String title, boolean multiple, List<String> current, Consumer<Set<String>> onDone) {
        super(Component.literal(title));
        this.parent = parent;
        this.multiple = multiple;
        this.onDone = onDone;
        this.selected = new LinkedHashSet<>(current);
        loadEntries();
    }

    private void loadExactInventory() {
        inventory.clear();
        if (Minecraft.getInstance().player == null) {
            return;
        }
        List<ItemStack> stacks = Minecraft.getInstance().player.getInventory().items;
        for (int slot = 0; slot < stacks.size(); slot++) {
            ItemStack stack = stacks.get(slot);
            if (!stack.isEmpty() && inventory.stream().noneMatch(entry -> ItemStack.isSameItemSameComponents(entry.icon(), stack))) {
                inventory.add(ItemEntryView.ofStack(stack, slot));
            }
        }
    }

    private void loadEntries() {
        for (Item item : BuiltInRegistries.ITEM) {
            if (item != Items.AIR) {
                items.add(ItemEntryView.ofItem(item));
            }
        }
        if (Minecraft.getInstance().player != null) {
            Set<Item> seen = new LinkedHashSet<>();
            for (ItemStack stack : Minecraft.getInstance().player.getInventory().items) {
                if (!stack.isEmpty() && seen.add(stack.getItem())) {
                    inventory.add(ItemEntryView.ofItem(stack.getItem()));
                }
            }
        }
        if (multiple) {
            loadGroups();
        }
    }

    private void loadGroups() {
        BuiltInRegistries.ITEM.getTagNames().forEach(tag -> groups.add(ItemEntryView.ofGroup(tag)));
        groups.sort(Comparator.comparing(ItemEntryView::key));
    }

    @Override
    protected void init() {
        panelWidth = Math.min(430, width - 12);
        panelHeight = Math.min(250, height - 12);
        left = (width - panelWidth) / 2;
        top = (height - panelHeight) / 2;
        rebuild();
    }

    private void rebuild() {
        clearWidgets();
        setFocused(null);
        int x = left + 8;
        int innerWidth = panelWidth - 16;

        int filterX = x;
        for (Filter option : Filter.values()) {
            if (option == Filter.GROUPS && groups.isEmpty() && !multiple) {
                continue;
            }
            int buttonWidth = font.width(option.label) + 10;
            addRenderableWidget(new FlatButton(filterX, top + 20, buttonWidth, 16, option.label, filter == option, button -> {
                filter = option;
                scrollRow = 0;
                rebuild();
            }));
            filterX += buttonWidth + 3;
        }

        EditBox search = new EditBox(font, filterX + 3, top + 20, left + panelWidth - 8 - filterX - 3, 16, Component.literal("Buscar"));
        search.setHint(Component.literal("Buscar..."));
        search.setValue(query);
        search.setResponder(value -> {
            query = value;
            scrollRow = 0;
            refresh();
        });
        addRenderableWidget(search);
        setInitialFocus(search);

        gridX = x + 3;
        gridY = top + 43;
        columns = filter == Filter.GROUPS ? 1 : Math.max(1, (innerWidth - 12) / CELL);
        rows = Math.max(1, (panelHeight - 43 - 30) / CELL);

        int footerY = top + panelHeight - 23;
        if (multiple) {
            addRenderableWidget(new FlatButton(left + panelWidth - 168, footerY, 78, 17, "Listo", true, button -> finish()));
        }
        if (showMore != null) {
            FlatButton more = new FlatButton(left + panelWidth - 168, footerY, 78, 17, "¿Falta algo?", false, button -> showMore.run());
            more.setTooltip(Tooltip.create(Component.literal("Muestra también lo que no parece posible, por si un mod lo consigue de otra forma.")));
            addRenderableWidget(more);
        }
        addRenderableWidget(new FlatButton(left + panelWidth - 86, footerY, 78, 17, "Volver", false, button -> onClose()));
        refresh();
    }

    private void refresh() {
        List<ItemEntryView> source = switch (filter) {
            case ALL -> items;
            case INVENTORY -> inventory;
            case GROUPS -> groups;
        };
        String needle = ItemEntryView.normalize(query.strip());
        visible = needle.isEmpty() ? source : source.stream().filter(entry -> entry.searchText().contains(needle)).toList();
        scrollRow = Math.max(0, Math.min(maxScroll(), scrollRow));
    }

    private int maxScroll() {
        return Math.max(0, (visible.size() + columns - 1) / columns - rows);
    }

    private int gridWidth() {
        return filter == Filter.GROUPS ? panelWidth - 30 : columns * CELL;
    }

    private ItemEntryView entryAt(double mouseX, double mouseY) {
        if (mouseX < gridX || mouseY < gridY || mouseX >= gridX + gridWidth() || mouseY >= gridY + rows * CELL) {
            return null;
        }
        int column = filter == Filter.GROUPS ? 0 : (int) (mouseX - gridX) / CELL;
        int index = (scrollRow + (int) (mouseY - gridY) / CELL) * columns + column;
        return index < visible.size() ? visible.get(index) : null;
    }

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
        ItemEntryView entry = entryAt(mouseX, mouseY);
        if (entry == null) {
            return clickWidgets(mouseX, mouseY, button);
        }
        NpcGiftEditorScreen.playClick();
        if (onPickMissionItem != null) {
            onPickMissionItem.accept(filter == Filter.INVENTORY ? MissionItem.of(entry.icon()) : MissionItem.of(entry.key()));
            onClose();
        } else if (onPickStack != null) {
            onPickStack.accept(entry.icon().copyWithCount(1));
            onClose();
        } else if (!multiple) {
            selected.clear();
            selected.add(entry.key());
            finish();
        } else if (!selected.remove(entry.key())) {
            selected.add(entry.key());
        }
        return true;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double deltaX, double deltaY) {
        scrollRow = Math.max(0, Math.min(maxScroll(), scrollRow - (int) Math.signum(deltaY)));
        return true;
    }

    private void finish() {
        onDone.accept(selected);
        onClose();
    }

    @Override
    public void onClose() {
        Minecraft.getInstance().setScreen(parent);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderBackground(graphics, mouseX, mouseY, partialTick);
        NpcUiTheme.panel(graphics, left, top, panelWidth, panelHeight);
        graphics.drawString(font, font.plainSubstrByWidth(title.getString(), panelWidth - 16), left + 8, top + 7, NpcUiTheme.TEXT, false);
        graphics.fill(left + 8, gridY - 3, left + panelWidth - 8, gridY + rows * CELL + 3, NpcUiTheme.PANEL_INNER);

        for (int index = scrollRow * columns; index < Math.min(visible.size(), (scrollRow + rows) * columns); index++) {
            int x = gridX + (index % columns) * CELL;
            int y = gridY + (index / columns - scrollRow) * CELL;
            renderEntry(graphics, visible.get(index), x, y);
        }
        renderScrollbar(graphics);
        if (visible.isEmpty()) {
            NpcUiTheme.label(graphics, font, filter == Filter.INVENTORY && query.isBlank() ? "No llevas nada que se pueda elegir." : "No hay resultados.", gridX + 4, gridY + 5);
        }

        String hint = multiple ? selected.size() + " elegidos (clic marca)" : "Haz clic en un ítem.";
        NpcUiTheme.label(graphics, font, font.plainSubstrByWidth(hint, panelWidth - 184), left + 8, top + panelHeight - 18);
        NpcUiTheme.widgets(graphics, renderables, mouseX, mouseY, partialTick);

        ItemEntryView hovered = entryAt(mouseX, mouseY);
        if (hovered != null) {
            NpcGiftEditorScreen.renderEntryTooltip(graphics, font, hovered, null, mouseX, mouseY);
        }
    }

    private void renderEntry(GuiGraphics graphics, ItemEntryView entry, int x, int y) {
        boolean chosen = selected.contains(entry.key());
        NpcUiTheme.slot(graphics, x, y, chosen ? NpcUiTheme.ACCENT : 0xFF2B3240);
        if (chosen) {
            graphics.fill(x + 1, y + 1, x + 17, y + 17, 0xFF2F5F5A);
        }
        graphics.renderItem(entry.icon(), x + 1, y + 1);
        if (filter == Filter.GROUPS) {
            String text = entry.name().substring("Grupo ".length()) + "  " + entry.key();
            graphics.drawString(font, font.plainSubstrByWidth(text, gridWidth() - 26), x + 23, y + 5, chosen ? NpcUiTheme.TEXT : NpcUiTheme.MUTED, false);
        }
    }

    private void renderScrollbar(GuiGraphics graphics) {
        if (maxScroll() == 0) {
            return;
        }
        int trackX = left + panelWidth - 13;
        int trackHeight = rows * CELL;
        int thumbHeight = Math.max(8, trackHeight * rows / (rows + maxScroll()));
        int thumbY = gridY + (trackHeight - thumbHeight) * scrollRow / maxScroll();
        graphics.fill(trackX, gridY, trackX + 3, gridY + trackHeight, NpcUiTheme.SLOT);
        graphics.fill(trackX, thumbY, trackX + 3, thumbY + thumbHeight, NpcUiTheme.ACCENT);
    }
}

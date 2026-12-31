package org.crafterscr.craftersnpc.client.gui;

import org.crafterscr.craftersnpc.life.Hobby;
import org.crafterscr.craftersnpc.life.NpcLife;
import org.crafterscr.craftersnpc.life.Relation;
import org.crafterscr.craftersnpc.life.Routine;
import org.crafterscr.craftersnpc.life.Trait;
import org.crafterscr.craftersnpc.network.OpenNpcLifePayload;
import org.crafterscr.craftersnpc.network.SaveNpcLifePayload;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

/** Rutina, carácter y relaciones de un NPC. */
public class NpcLifeScreen extends PanelScreen {
    private static final int LIST_ROW = 18;
    private static final int LABEL_WIDTH = 56;
    private static final int BAR_HEIGHT = 12;
    private static final int CHIP_HEIGHT = 14;
    private static final int GOOD = 0xFF7BD88F;
    private static final int BAD = 0xFFFF7A7A;

    private enum Tab {
        ROUTINE("Rutina"), CHARACTER("Carácter"), RELATIONS("Relaciones");

        private final String label;

        Tab(String label) {
            this.label = label;
        }
    }

    /** @param changed si se cambió a mano y hay que guardarla */
    private record Bond(UUID id, String name, Relation.Level level, int score, boolean changed) {
    }

    private final int entityId;
    private final NpcLife life;
    private final MissionLibrary library;
    private final List<String> routes;
    private final List<String> emotes;
    private final List<Bond> bonds = new ArrayList<>();
    private final int nowMinute;
    private final CompoundTag savedState;
    private Tab tab = Tab.ROUTINE;
    private Routine.Moment selected;
    private int scroll;
    private int hobbiesLabelY;
    private int characterEnd;
    private ItemStack hovered = ItemStack.EMPTY;

    public NpcLifeScreen(OpenNpcLifePayload payload) {
        super(Component.literal("Vida de " + payload.npcName()));
        CompoundTag data = payload.data();
        entityId = payload.entityId();
        life = NpcLife.load(data.getCompound("Life"));
        library = new MissionLibrary(data);
        routes = strings(data, "Routes");
        emotes = strings(data, "Emotes");
        nowMinute = data.getInt("Minute");
        for (Tag value : data.getList("Relations", Tag.TAG_COMPOUND)) {
            CompoundTag tag = (CompoundTag) value;
            bonds.add(new Bond(tag.getUUID("Id"), tag.getString("Name"), Relation.Level.values()[tag.getInt("Level")], tag.getInt("Score"), false));
        }
        if (life.routine().isEmpty()) {
            /* Si ya tenía un horario de comandos, se propone como punto de partida. */
            Routine.load(data.getCompound("Suggested")).moments().forEach(life.routine()::add);
        }
        savedState = life.save();
        selected = life.routine().at(nowMinute);
    }

    private static List<String> strings(CompoundTag data, String key) {
        List<String> values = new ArrayList<>();
        for (Tag value : data.getList(key, Tag.TAG_STRING)) {
            values.add(value.getAsString());
        }
        return values;
    }

    private static Tooltip tooltip(String text) {
        return Tooltip.create(Component.literal(text));
    }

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
        return contentWidth < 320 ? 100 : 140;
    }

    private int listY() {
        return bodyY() + BAR_HEIGHT + 12;
    }

    private int editorX() {
        return contentX + listWidth() + 6;
    }

    private int controlsX() {
        return editorX() + LABEL_WIDTH;
    }

    // ---- Construcción ----

    @Override
    protected void build() {
        boolean routine = tab == Tab.ROUTINE;
        boolean on = routine ? life.routine().isEnabled() : life.isSocial();
        FlatButton toggle = new FlatButton(left + panelWidth - 104, top + 5, 96, 15, routine ? on ? "Rutina activa" : "Rutina apagada" : on ? "Conversa: sí" : "Conversa: no", on, button -> {
            if (routine) {
                life.routine().setEnabled(!on);
            } else {
                life.setSocial(!on);
            }
            rebuild();
        });
        toggle.setTooltip(tooltip(routine ? "Activa: sigue estas horas, y su ruta o su horario de comandos quedan en pausa."
                : "Solo conversan entre ellos los NPCs que lo tienen en sí."));
        addRenderableWidget(toggle);

        int x = contentX;
        for (Tab option : Tab.values()) {
            int buttonWidth = font.width(option.label) + 14;
            addRenderableWidget(new FlatButton(x, contentY - 3, buttonWidth, 16, option.label, option == tab, button -> {
                tab = option;
                scroll = 0;
                rebuild();
            }));
            x += buttonWidth + 3;
        }
        if (routine) {
            buildRoutine();
        } else if (tab == Tab.CHARACTER) {
            buildCharacter();
        }
    }

    private void buildRoutine() {
        FlatButton add = new FlatButton(contentX, bodyBottom() - 15, listWidth(), 15, "+ Momento", false, button -> pickKind(null, kind -> {
            Routine.Moment moment = new Routine.Moment(freeMinute(), Routine.Kind.STAY, 0, "", "", "").withKind(kind);
            if (life.routine().add(moment)) {
                selected = moment;
            }
        }));
        add.active = life.routine().moments().size() < Routine.MAX_MOMENTS;
        addRenderableWidget(add);
        Routine.Moment moment = selected;
        if (moment == null) {
            return;
        }
        int y = listY();
        int x = controlsX();
        hourButton(x, y, 15, "\u00ab", -60, "Una hora antes");
        hourButton(x + 17, y, 13, "-", -Routine.STEP_MINUTES, "Media hora antes");
        hourButton(x + 86, y, 13, "+", Routine.STEP_MINUTES, "Media hora después");
        hourButton(x + 101, y, 15, "\u00bb", 60, "Una hora después");

        int choiceWidth = right() - x;
        y += 20;
        addRenderableWidget(new FlatButton(x, y, choiceWidth - 16, 16, moment.kind().displayName(), true, button -> pickKind(moment.kind(), kind -> change(moment.withKind(kind)))));
        FlatButton remove = new FlatButton(right() - 13, y, 13, 16, "x", false, button -> {
            life.routine().remove(moment);
            selected = life.routine().at(moment.minute());
            rebuild();
        });
        remove.setTooltip(tooltip("Quitar este momento. El anterior dura hasta el siguiente."));
        addRenderableWidget(remove);

        y += 20;
        if (moment.kind() == Routine.Kind.ROUTE) {
            choice(x, y, choiceWidth, moment.routeId(), "Elegir ruta...", this::pickRoute);
        } else {
            boolean optional = !moment.kind().needsPlace();
            String place = library.placeName(moment.placeId());
            choice(x, y, choiceWidth, place.isEmpty() && optional ? "Por donde esté" : place, "Elegir lugar...", () ->
                    MissionChoices.pickPlace(this, library, moment.placeId(), optional ? "Por donde esté" : "", id -> change(moment.withPlace(id))));
        }
        y += 20;
        if (moment.kind().usesItem()) {
            if (!moment.item().isEmpty()) {
                FlatButton clear = new FlatButton(right() - 13, y + 1, 13, 16, "x", false, button -> {
                    change(moment.withItem(""));
                    rebuild();
                });
                clear.setTooltip(tooltip("Quitar el objeto. Al terminar, vuelve a tener lo de siempre."));
                addRenderableWidget(clear);
            }
            y += 21;
        }
        if (moment.kind().usesEmote() && !emotes.isEmpty()) {
            choice(x, y, choiceWidth, moment.emote().isEmpty() ? "Ninguna" : moment.emote(), "", this::pickEmote);
        }
    }

    private void hourButton(int x, int y, int buttonWidth, String label, int minutes, String text) {
        FlatButton button = new FlatButton(x, y, buttonWidth, 16, label, false, pressed -> {
            moveSelected(minutes);
            rebuild();
        });
        button.setTooltip(tooltip(text));
        addRenderableWidget(button);
    }

    /** Si la hora ya está ocupada por otro momento, salta hasta la siguiente libre. */
    private void moveSelected(int minutes) {
        int step = minutes < 0 ? -Routine.STEP_MINUTES : Routine.STEP_MINUTES;
        Routine.Moment changed = selected.withMinute(selected.minute() + minutes);
        for (int attempt = 0; attempt < Routine.DAY_MINUTES / Routine.STEP_MINUTES; attempt++) {
            if (life.routine().replace(selected, changed)) {
                selected = changed;
                return;
            }
            changed = changed.withMinute(changed.minute() + step);
        }
    }

    /** Dos horas después del elegido, o la primera hora libre. */
    private int freeMinute() {
        int minute = selected == null ? 8 * 60 : selected.minute() + 120;
        for (int attempt = 0; attempt < Routine.DAY_MINUTES / Routine.STEP_MINUTES; attempt++) {
            int candidate = Math.floorMod(minute + attempt * Routine.STEP_MINUTES, Routine.DAY_MINUTES);
            if (life.routine().moments().stream().noneMatch(moment -> moment.minute() == candidate)) {
                return candidate;
            }
        }
        return minute;
    }

    private void change(Routine.Moment changed) {
        if (life.routine().replace(selected, changed)) {
            selected = changed;
        }
    }

    private void choice(int x, int y, int buttonWidth, String value, String missing, Runnable onClick) {
        addRenderableWidget(new FlatButton(x, y, buttonWidth, 16, shorten(value.isBlank() ? missing : value, buttonWidth - 8), !value.isBlank(), button -> onClick.run()));
    }

    private void pickKind(Routine.Kind current, Consumer<Routine.Kind> onPick) {
        List<SearchListScreen.Entry> entries = new ArrayList<>();
        for (Routine.Kind kind : Routine.Kind.values()) {
            entries.add(new SearchListScreen.Entry(icon(kind), kind.displayName(), kind.help(), kind == current, () -> onPick.accept(kind)));
        }
        Minecraft.getInstance().setScreen(new SearchListScreen(this, "¿Qué hace?", "", entries));
    }

    private void pickRoute() {
        List<SearchListScreen.Entry> entries = routes.stream().map(route -> new SearchListScreen.Entry(icon(Routine.Kind.ROUTE), route, "",
                route.equals(selected.routeId()), () -> change(selected.withRoute(route)))).toList();
        Minecraft.getInstance().setScreen(new SearchListScreen(this, "¿Qué ruta?", "No hay rutas grabadas. Se crean con /cnpc route edit.", entries));
    }

    private void pickEmote() {
        List<SearchListScreen.Entry> entries = new ArrayList<>();
        entries.add(new SearchListScreen.Entry(new ItemStack(Items.LIME_DYE), "Ninguna", "Se queda de pie", selected.emote().isEmpty(), () -> change(selected.withEmote(""))));
        for (String emote : emotes) {
            entries.add(new SearchListScreen.Entry(new ItemStack(Items.ARMOR_STAND), emote, "", emote.equals(selected.emote()), () -> change(selected.withEmote(emote))));
        }
        Minecraft.getInstance().setScreen(new SearchListScreen(this, "¿Qué animación?", "", entries));
    }

    private static ItemStack icon(Routine.Kind kind) {
        return new ItemStack(switch (kind) {
            case WORK -> Items.IRON_PICKAXE;
            case STAY -> Items.OAK_SIGN;
            case EAT -> Items.BREAD;
            case STROLL -> Items.LEATHER_BOOTS;
            case FREE -> Items.CLOCK;
            case SLEEP -> Items.RED_BED;
            case ROUTE -> Items.MAP;
        });
    }

    private static int color(Routine.Kind kind) {
        return switch (kind) {
            case WORK -> 0xFFD9A441;
            case STAY -> 0xFF6F7F96;
            case EAT -> 0xFFD9744A;
            case STROLL -> 0xFF62C7B8;
            case FREE -> 0xFF7BD88F;
            case SLEEP -> 0xFF5563A8;
            case ROUTE -> 0xFFB07BC4;
        };
    }

    private void buildCharacter() {
        EditBox job = new EditBox(font, contentX + 44, bodyY(), Math.min(170, contentWidth - 44 - 82), 16, Component.literal("Oficio"));
        job.setMaxLength(NpcLife.MAX_JOB_LENGTH);
        job.setHint(Component.literal("Ej. pescador"));
        job.setValue(life.job());
        job.setResponder(life::setJob);
        addRenderableWidget(job);

        FlatButton romance = new FlatButton(right() - 78, bodyY(), 78, 16, life.canRomance() ? "Romance: sí" : "Romance: no", life.canRomance(), button -> {
            life.setRomance(!life.canRomance());
            rebuild();
        });
        romance.setTooltip(tooltip("Solo para personajes adultos. Coquetea cuando ya hay mucha amistad, y solo con quien también lo tenga en sí."));
        addRenderableWidget(romance);

        int y = bodyY() + 33;
        int x = contentX;
        for (Trait trait : Trait.values()) {
            int chip = font.width(trait.displayName()) + 10;
            if (x + chip > right()) {
                x = contentX;
                y += CHIP_HEIGHT + 2;
            }
            FlatButton button = new FlatButton(x, y, chip, CHIP_HEIGHT, trait.displayName(), life.traits().contains(trait), pressed -> {
                life.toggle(trait);
                rebuild();
            });
            button.active = life.traits().contains(trait) || life.traits().size() < NpcLife.MAX_TRAITS;
            button.setTooltip(tooltip(trait.help() + "."));
            addRenderableWidget(button);
            x += chip + 3;
        }
        y = hobbiesY(y);
        x = contentX;
        for (Hobby hobby : Hobby.values()) {
            int chip = font.width(hobby.displayName()) + 10;
            if (x + chip > right()) {
                x = contentX;
                y += CHIP_HEIGHT + 2;
            }
            FlatButton button = new FlatButton(x, y, chip, CHIP_HEIGHT, hobby.displayName(), life.hobbies().contains(hobby), pressed -> {
                life.toggle(hobby);
                rebuild();
            });
            button.active = life.hobbies().contains(hobby) || life.hobbies().size() < NpcLife.MAX_HOBBIES;
            addRenderableWidget(button);
            x += chip + 3;
        }
        characterEnd = y + CHIP_HEIGHT;
    }

    private int hobbiesY(int lastTraitRow) {
        hobbiesLabelY = lastTraitRow + CHIP_HEIGHT + 7;
        return hobbiesLabelY + 12;
    }

    // ---- Dibujo ----

    @Override
    protected void renderContent(GuiGraphics graphics, int mouseX, int mouseY) {
        hovered = ItemStack.EMPTY;
        switch (tab) {
            case ROUTINE -> renderRoutine(graphics, mouseX, mouseY);
            case CHARACTER -> renderCharacter(graphics);
            case RELATIONS -> renderRelations(graphics, mouseX, mouseY);
        }
    }

    private void renderRoutine(GuiGraphics graphics, int mouseX, int mouseY) {
        renderDay(graphics, mouseX, mouseY);
        renderMoments(graphics, mouseX, mouseY);
        int x = editorX();
        int y = listY();
        Routine.Moment moment = selected;
        if (moment == null) {
            for (String line : NpcUiTheme.wrap(font, "Pulsa + Momento para decir qué hace a cada hora. Cada uno dura hasta que empieza el siguiente.", right() - x)) {
                NpcUiTheme.label(graphics, font, line, x, y + 4);
                y += 10;
            }
            return;
        }
        NpcUiTheme.label(graphics, font, "Empieza", x, y + 4);
        String clock = Routine.clock(moment.minute());
        graphics.drawString(font, clock, controlsX() + 58 - font.width(clock) / 2, y + 4, NpcUiTheme.TEXT, false);
        y += 20;
        NpcUiTheme.label(graphics, font, "Hace", x, y + 4);
        y += 20;
        NpcUiTheme.label(graphics, font, moment.kind() == Routine.Kind.ROUTE ? "Ruta" : "Dónde", x, y + 4);
        y += 20;
        if (moment.kind().usesItem()) {
            NpcUiTheme.label(graphics, font, "En la mano", x, y + 5);
            renderHand(graphics, moment, y, mouseX, mouseY);
            y += 21;
        }
        if (moment.kind().usesEmote() && !emotes.isEmpty()) {
            NpcUiTheme.label(graphics, font, "Animación", x, y + 4);
            y += 20;
        }
        Routine.Moment next = life.routine().after(moment);
        String text = moment.kind().help() + "." + (next == null ? " Es lo único que hace en el día." : " Hasta las " + Routine.clock(next.minute()) + ".");
        for (String line : NpcUiTheme.wrap(font, text, right() - x, Math.max(1, (bodyBottom() - y - 2) / 10))) {
            NpcUiTheme.label(graphics, font, line, x, y + 3);
            y += 10;
        }
    }

    private void renderHand(GuiGraphics graphics, Routine.Moment moment, int y, int mouseX, int mouseY) {
        ItemStack stack = moment.item().isEmpty() ? ItemStack.EMPTY : ItemEntryView.of(moment.item()).icon();
        Zone zone = new Zone(controlsX(), y, 18, 18, () -> Minecraft.getInstance().setScreen(ItemPickerScreen.single(this, "¿Qué lleva en la mano?", item -> change(moment.withItem(item)))));
        zones.add(zone);
        NpcUiTheme.slot(graphics, controlsX(), y, zone.contains(mouseX, mouseY) ? NpcUiTheme.ACCENT : NpcUiTheme.BORDER);
        String name = moment.kind() == Routine.Kind.EAT ? "Pan" : "Lo de siempre";
        if (stack.isEmpty()) {
            graphics.drawString(font, "+", controlsX() + 6, y + 5, NpcUiTheme.ACCENT, false);
        } else {
            graphics.renderItem(stack, controlsX() + 1, y + 1);
            name = stack.getHoverName().getString();
            if (zone.contains(mouseX, mouseY)) {
                hovered = stack;
            }
        }
        graphics.drawString(font, shorten(name, right() - controlsX() - 38), controlsX() + 22, y + 5, stack.isEmpty() ? NpcUiTheme.MUTED : NpcUiTheme.TEXT, false);
    }

    /** El día entero de un vistazo, de medianoche a medianoche. Un clic elige ese momento. */
    private void renderDay(GuiGraphics graphics, int mouseX, int mouseY) {
        int y = bodyY();
        graphics.fill(contentX, y, right(), y + BAR_HEIGHT, NpcUiTheme.SLOT);
        for (Routine.Moment moment : life.routine().moments()) {
            int start = moment.minute();
            int end = start + life.routine().duration(moment);
            segment(graphics, moment, start, Math.min(end, Routine.DAY_MINUTES), mouseX, mouseY);
            if (end > Routine.DAY_MINUTES) {
                segment(graphics, moment, 0, end - Routine.DAY_MINUTES, mouseX, mouseY);
            }
        }
        for (int hour = 0; hour <= 24; hour += 6) {
            String label = switch (hour) {
                case 6 -> "6 am";
                case 12 -> "mediodía";
                case 18 -> "6 pm";
                default -> "12";
            };
            int x = barX(hour * 60);
            int labelX = Math.max(contentX, Math.min(right() - font.width(label), x - font.width(label) / 2));
            NpcUiTheme.label(graphics, font, label, labelX, y + BAR_HEIGHT + 2);
        }
        int now = barX(nowMinute);
        graphics.fill(now - 1, y - 2, now + 1, y + BAR_HEIGHT + 1, 0xFFFFFFFF);
    }

    private int barX(int minute) {
        return contentX + minute * contentWidth / Routine.DAY_MINUTES;
    }

    private void segment(GuiGraphics graphics, Routine.Moment moment, int from, int to, int mouseX, int mouseY) {
        int x = barX(from);
        int end = barX(to);
        int y = bodyY();
        Zone zone = new Zone(x, y, end - x, BAR_HEIGHT, () -> select(moment));
        zones.add(zone);
        boolean active = moment.equals(selected) || zone.contains(mouseX, mouseY);
        graphics.fill(x, y, end, y + BAR_HEIGHT, active ? 0xFFFFFFFF : 0xFF10141A);
        if (end - x > 2) {
            graphics.fill(x + 1, y + 1, end - 1, y + BAR_HEIGHT - 1, color(moment.kind()));
        }
    }

    private void select(Routine.Moment moment) {
        selected = moment;
        rebuild();
    }

    private void renderMoments(GuiGraphics graphics, int mouseX, int mouseY) {
        List<Routine.Moment> moments = life.routine().moments();
        int bottom = bodyBottom() - 17;
        int rows = Math.max(1, (bottom - listY()) / LIST_ROW);
        scroll = Math.max(0, Math.min(Math.max(0, moments.size() - rows), scroll));
        graphics.fill(contentX, listY(), contentX + listWidth(), bottom, NpcUiTheme.PANEL_INNER);
        for (int index = scroll; index < Math.min(moments.size(), scroll + rows); index++) {
            Routine.Moment moment = moments.get(index);
            int y = listY() + (index - scroll) * LIST_ROW;
            Zone zone = new Zone(contentX, y, listWidth(), LIST_ROW, () -> select(moment));
            zones.add(zone);
            boolean active = moment.equals(selected);
            if (active || zone.contains(mouseX, mouseY)) {
                graphics.fill(contentX, y, contentX + listWidth(), y + LIST_ROW, active ? 0xFF2F5F5A : 0xFF3A4456);
            }
            graphics.fill(contentX, y, contentX + 3, y + LIST_ROW, color(moment.kind()));
            boolean problem = !moment.problem().isEmpty() || moment.placeId() != 0 && library.placeName(moment.placeId()).isEmpty();
            graphics.drawString(font, Routine.clock(moment.minute()), contentX + 7, y + 5, active ? NpcUiTheme.TEXT : NpcUiTheme.MUTED, false);
            graphics.drawString(font, shorten(moment.kind().displayName(), listWidth() - 61), contentX + 57, y + 5,
                    problem ? NpcUiTheme.WARNING : active ? NpcUiTheme.TEXT : NpcUiTheme.MUTED, false);
        }
    }

    private void renderCharacter(GuiGraphics graphics) {
        NpcUiTheme.label(graphics, font, "Oficio", contentX, bodyY() + 4);
        NpcUiTheme.label(graphics, font, "Cómo es (hasta " + NpcLife.MAX_TRAITS + ")", contentX, bodyY() + 22);
        NpcUiTheme.label(graphics, font, "Qué le gusta (hasta " + NpcLife.MAX_HOBBIES + ")", contentX, hobbiesLabelY);
        int y = characterEnd + 6;
        for (String line : NpcUiTheme.wrap(font, "Con esto arma solo sus charlas: de qué habla, cómo reacciona y con quién se lleva bien.", contentWidth, Math.max(1, (bodyBottom() - y) / 10))) {
            if (y + 9 <= bodyBottom()) {
                NpcUiTheme.label(graphics, font, line, contentX, y);
            }
            y += 10;
        }
    }

    private void renderRelations(GuiGraphics graphics, int mouseX, int mouseY) {
        NpcUiTheme.label(graphics, font, shorten("Cambian solas al conversar. Clic para cambiar una.", contentWidth), contentX, bodyY() + 1);
        int listY = bodyY() + 13;
        int rows = Math.max(1, (bodyBottom() - listY) / LIST_ROW);
        scroll = Math.max(0, Math.min(Math.max(0, bonds.size() - rows), scroll));
        graphics.fill(contentX, listY, right(), listY + rows * LIST_ROW, NpcUiTheme.PANEL_INNER);
        if (bonds.isEmpty()) {
            NpcUiTheme.label(graphics, font, "No hay otros NPCs en este mundo.", contentX + 6, listY + 5);
        }
        for (int index = scroll; index < Math.min(bonds.size(), scroll + rows); index++) {
            Bond bond = bonds.get(index);
            int row = index;
            int y = listY + (index - scroll) * LIST_ROW;
            Zone zone = new Zone(contentX, y, contentWidth - 4, LIST_ROW, () -> pickLevel(row));
            zones.add(zone);
            if (zone.contains(mouseX, mouseY)) {
                graphics.fill(contentX, y, right() - 4, y + LIST_ROW, 0xFF3A4456);
            }
            int barWidth = Math.min(80, contentWidth / 4);
            int barX = right() - barWidth - 10;
            int middle = barX + barWidth / 2;
            int color = bond.level().isGood() ? GOOD : bond.level().isBad() ? BAD : NpcUiTheme.MUTED;
            graphics.fill(barX, y + 8, barX + barWidth, y + 10, NpcUiTheme.SLOT);
            int length = bond.score() * barWidth / 2 / Relation.MAX_SCORE;
            graphics.fill(Math.min(middle, middle + length), y + 7, Math.max(middle, middle + length), y + 11, color);
            graphics.fill(middle, y + 5, middle + 1, y + 13, NpcUiTheme.BORDER);
            String level = bond.level().displayName();
            int levelX = barX - 8 - font.width(level);
            graphics.drawString(font, level, levelX, y + 5, color, false);
            graphics.drawString(font, shorten(bond.name(), levelX - contentX - 14), contentX + 6, y + 5, NpcUiTheme.TEXT, false);
        }
        if (bonds.size() > rows) {
            int trackHeight = rows * LIST_ROW;
            int thumb = Math.max(8, trackHeight * rows / bonds.size());
            int thumbY = listY + (trackHeight - thumb) * scroll / (bonds.size() - rows);
            graphics.fill(right() - 3, thumbY, right(), thumbY + thumb, NpcUiTheme.ACCENT);
        }
    }

    private void pickLevel(int index) {
        Bond bond = bonds.get(index);
        List<SearchListScreen.Entry> entries = new ArrayList<>();
        for (Relation.Level level : Relation.Level.values()) {
            if (level.isLove() && !life.canRomance()) {
                continue;
            }
            entries.add(new SearchListScreen.Entry(new ItemStack(level.isBad() ? Items.ROTTEN_FLESH : level.isLove() ? Items.RED_TULIP : level.isGood() ? Items.POPPY : Items.PAPER), level.displayName(), "", level == bond.level(), () -> {
                Relation relation = new Relation();
                relation.set(level);
                bonds.set(index, new Bond(bond.id(), bond.name(), level, relation.score(), true));
            }));
        }
        Minecraft.getInstance().setScreen(new SearchListScreen(this, "¿Cómo se lleva con " + bond.name() + "?", "", entries));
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
        if (tab != Tab.ROUTINE) {
            return life.isSocial() ? "Conversa con otros NPCs." : "No conversa con otros NPCs.";
        }
        String problem = life.routine().problem();
        return life.routine().isEmpty() ? "Sin rutina." : !problem.isEmpty() ? problem : life.routine().isEnabled() ? "Lista." : "Lista, pero apagada.";
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double deltaX, double deltaY) {
        scroll -= (int) Math.signum(deltaY);
        return true;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    protected boolean hasChanges() {
        return bonds.stream().anyMatch(Bond::changed) || !life.save().equals(savedState);
    }

    @Override
    protected void save() {
        CompoundTag data = new CompoundTag();
        data.put("Life", life.save());
        ListTag relations = new ListTag();
        for (Bond bond : bonds) {
            if (bond.changed()) {
                CompoundTag tag = new CompoundTag();
                tag.putUUID("Id", bond.id());
                tag.putInt("Level", bond.level().ordinal());
                relations.add(tag);
            }
        }
        data.put("Relations", relations);
        PacketDistributor.sendToServer(new SaveNpcLifePayload(entityId, data));
        closeNow();
    }
}

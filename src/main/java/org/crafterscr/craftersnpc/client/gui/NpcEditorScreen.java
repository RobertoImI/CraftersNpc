package org.crafterscr.craftersnpc.client.gui;

import org.crafterscr.craftersnpc.entity.CnpcEntity;
import org.crafterscr.craftersnpc.network.SaveNpcEditorPayload;
import org.crafterscr.craftersnpc.skin.SkinUrl;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Checkbox;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class NpcEditorScreen extends Screen {
    private static final int PANEL_WIDTH = 360;
    private static final int PANEL_HEIGHT = 274;
    private final int entityId;
    private final boolean initialSlimModel;
    private final boolean initialNightMode;
    private final boolean initialDamageEnabled;
    private final List<String> skinOptions;
    private final List<String> routeOptions;
    private EditBox npcId;
    private EditBox npcName;
    private String skinId;
    private boolean useUrlSkin;
    private EditBox skinUrl;
    private EditBox speed;
    private String routeId;
    private Checkbox slimModel;
    private Checkbox nightMode;
    private CnpcEntity.Temperament temperament;
    private Button skinButton;
    private Button routeButton;

    public NpcEditorScreen(int entityId, String npcId, String npcName, String skinId, String skinUrl, boolean slimModel, double speed,
                           String temperament, String routeId, boolean nightMode, boolean damageEnabled,
                           List<String> skinIds, List<String> routeIds) {
        super(Component.literal("Editor de NPC"));
        this.entityId = entityId;
        this.initialSlimModel = slimModel;
        this.initialNightMode = nightMode;
        this.temperament = CnpcEntity.Temperament.fromId(temperament);
        this.initialDamageEnabled = damageEnabled;
        this.skinId = skinId == null || skinId.isBlank() ? "steve" : skinId;
        this.useUrlSkin = !skinUrl.isBlank();
        this.skinUrl = new EditBox(Minecraft.getInstance().font, 0, 0, 120, 20, Component.literal("URL de la skin"));
        this.skinUrl.setMaxLength(SkinUrl.MAX_LENGTH);
        this.skinUrl.setValue(skinUrl);
        this.skinUrl.setHint(Component.literal("Pega la URL aquí"));
        this.routeId = routeId == null ? "" : routeId;
        this.skinOptions = optionsWithCurrent(this.skinId, skinIds, false);
        this.routeOptions = optionsWithCurrent(this.routeId, routeIds, true);
        this.npcId = new EditBox(Minecraft.getInstance().font, 0, 0, 120, 20, Component.literal("Id"));
        this.npcId.setMaxLength(64);
        this.npcId.setValue(npcId);
        this.npcName = new EditBox(Minecraft.getInstance().font, 0, 0, 120, 20, Component.literal("Nombre"));
        this.npcName.setMaxLength(CnpcEntity.MAX_DISPLAY_NAME_LENGTH);
        this.npcName.setValue(npcName);
        this.npcName.setHint(Component.literal(CnpcEntity.DEFAULT_DISPLAY_NAME));
        this.speed = new EditBox(Minecraft.getInstance().font, 0, 0, 120, 20, Component.literal("Velocidad"));
        this.speed.setValue(String.format(Locale.ROOT, "%.2f", speed));
    }

    private static List<String> optionsWithCurrent(String current, List<String> values, boolean includeEmpty) {
        List<String> options = new ArrayList<>();
        if (includeEmpty) options.add("");
        if (current != null && !current.isBlank()) options.add(current);
        for (String value : values) if (value != null && !options.contains(value)) options.add(value);
        if (options.isEmpty()) options.add(includeEmpty ? "" : "steve");
        return options;
    }

    @Override
    protected void init() {
        int panelX = (width - PANEL_WIDTH) / 2;
        int panelY = Math.max(8, (height - PANEL_HEIGHT) / 2);
        int x = panelX + 18;
        int y = panelY + 38;
        int columnWidth = 152;
        addLabeledBox(npcName, x, y + 12, columnWidth);
        addLabeledBox(npcId, x, y + 48, columnWidth);
        /* A la izquierda, de dónde sale la skin; a la derecha, el archivo o la URL. */
        addRenderableWidget(Button.builder(Component.literal(useUrlSkin ? "URL" : "Archivo"), b -> toggleSkinSource()).bounds(x, y + 84, 46, 20).build());
        if (useUrlSkin) {
            addLabeledBox(skinUrl, x + 48, y + 84, columnWidth - 48);
        } else {
            skinButton = Button.builder(Component.literal(displayValue(skinId, "(sin skin)")), b -> cycleSkin()).bounds(x + 48, y + 84, columnWidth - 48, 20).build();
            addRenderableWidget(skinButton);
        }
        addLabeledBox(speed, x, y + 120, columnWidth);
        routeButton = Button.builder(Component.literal(displayValue(routeId, "(sin ruta)")), b -> cycleRoute()).bounds(x, y + 156, columnWidth, 20).build();
        addRenderableWidget(routeButton);
        addRenderableWidget(Button.builder(Component.literal("Rutina y carácter..."), b -> saveAndOpen("cnpc life gui ")).bounds(x, y + 177, columnWidth, 18).build());
        int rightX = x + 174;
        slimModel = Checkbox.builder(Component.literal("Modelo slim"), font).pos(rightX, y + 12).selected(this.slimModel == null ? initialSlimModel : this.slimModel.selected()).build();
        nightMode = Checkbox.builder(Component.literal("Modo nocturno"), font).pos(rightX, y + 48).selected(this.nightMode == null ? initialNightMode : this.nightMode.selected()).build();
        addRenderableWidget(slimModel);
        addRenderableWidget(nightMode);
        addRenderableWidget(Button.builder(Component.literal("Temperamento: " + temperament.id()), b -> cycleTemperament(b)).bounds(rightX, y + 84, 150, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Frases sueltas..."), b -> saveAndOpen("cnpc edit dialogue ")).bounds(rightX, y + 117, 150, 18).build());
        addRenderableWidget(Button.builder(Component.literal("Amistad y regalos..."), b -> saveAndOpen("cnpc gift gui ")).bounds(rightX, y + 157, 150, 18).build());
        addRenderableWidget(Button.builder(Component.literal("Tienda..."), b -> saveAndOpen("cnpc shop gui ")).bounds(rightX, y + 177, 150, 18).build());
        addRenderableWidget(Button.builder(Component.literal("Conversación..."), b -> saveAndOpen("cnpc conversation gui ")).bounds(rightX, y + 137, 150, 18).build());
        int footerY = panelY + PANEL_HEIGHT - 32;
        addRenderableWidget(Button.builder(Component.literal("Guardar"), b -> save()).bounds(width / 2 - 105, footerY, 100, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Cancelar"), b -> onClose()).bounds(width / 2 + 5, footerY, 100, 20).build());
    }

    private void addLabeledBox(EditBox box, int x, int y, int width) { box.setX(x); box.setY(y); box.setWidth(width); addRenderableWidget(box); }
    private String displayValue(String value, String emptyLabel) { return value == null || value.isBlank() ? emptyLabel : value; }

    /** Lo escrito en cada opción se conserva al cambiar entre archivo y URL. */
    private void toggleSkinSource() {
        useUrlSkin = !useUrlSkin;
        clearWidgets();
        init();
    }

    private void cycleSkin() {
        skinId = nextOption(skinOptions, skinId);
        skinButton.setMessage(Component.literal(displayValue(skinId, "(sin skin)")));
    }
    private void cycleRoute() { routeId = nextOption(routeOptions, routeId); routeButton.setMessage(Component.literal(displayValue(routeId, "(sin ruta)"))); }
    private String nextOption(List<String> options, String current) { return options.get((Math.max(0, options.indexOf(current)) + 1) % options.size()); }

    private void cycleTemperament(Button button) {
        CnpcEntity.Temperament[] values = CnpcEntity.Temperament.values();
        temperament = values[(temperament.ordinal() + 1) % values.length];
        button.setMessage(Component.literal("Temperamento: " + temperament.id()));
    }

    /** Guarda esta pantalla y abre otra del mismo NPC. El servidor procesa ambas cosas en orden. */
    private void saveAndOpen(String command) {
        String id = npcId.getValue().strip();
        save();
        Minecraft minecraft = Minecraft.getInstance();
        if (!id.isEmpty() && minecraft.player != null) {
            minecraft.player.connection.sendCommand(command + id);
        }
    }

    private void save() {
        double parsedSpeed;
        try { parsedSpeed = Double.parseDouble(speed.getValue()); } catch (NumberFormatException ignored) { parsedSpeed = CnpcEntity.DEFAULT_WALK_SPEED; }
        PacketDistributor.sendToServer(new SaveNpcEditorPayload(entityId, npcId.getValue(), npcName.getValue(), skinId, useUrlSkin, skinUrl.getValue(), slimModel.selected(), parsedSpeed,
                temperament.id(), routeId, nightMode.selected(), initialDamageEnabled));
        onClose();
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderBackground(graphics, mouseX, mouseY, partialTick);
        int panelX = (width - PANEL_WIDTH) / 2;
        int panelY = Math.max(8, (height - PANEL_HEIGHT) / 2);
        int x = panelX + 18;
        int y = panelY + 38;
        NpcUiTheme.panel(graphics, panelX, panelY, PANEL_WIDTH, PANEL_HEIGHT);
        NpcUiTheme.title(graphics, font, title, width / 2, panelY + 12);
        NpcUiTheme.section(graphics, x - 7, y - 7, 166, 206);
        NpcUiTheme.section(graphics, x + 167, y - 7, 168, 206);
        NpcUiTheme.label(graphics, font, "Nombre (por defecto: Humanoid)", x, y);
        NpcUiTheme.label(graphics, font, "Id del NPC", x, y + 36);
        NpcUiTheme.label(graphics, font, "Skin", x, y + 72);
        NpcUiTheme.label(graphics, font, "Velocidad", x, y + 108);
        NpcUiTheme.label(graphics, font, "Ruta asignada", x, y + 144);
        NpcUiTheme.label(graphics, font, "Guardar y abrir:", x + 174, y + 107);
        NpcUiTheme.widgets(graphics, renderables, mouseX, mouseY, partialTick);
    }
}

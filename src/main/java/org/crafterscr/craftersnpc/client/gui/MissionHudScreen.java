package org.crafterscr.craftersnpc.client.gui;

import org.crafterscr.craftersnpc.ClientConfig;
import org.crafterscr.craftersnpc.client.MissionHud;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Para arrastrar las misiones fijadas a cualquier parte de la pantalla, viendo el juego detrás. */
public class MissionHudScreen extends Screen {
    private static final double[] SCALES = {0.75D, 1.0D, 1.25D, 1.5D};
    private static final String[] SCALE_NAMES = {"Pequeño", "Normal", "Grande", "Muy grande"};

    /** Zona que ocupan ahora: x, y, ancho y alto. */
    private int[] area = {0, 0, 0, 0};
    private int controlsY;
    private boolean dragging;
    private double grabX;
    private double grabY;

    public MissionHudScreen() {
        super(Component.literal("Mover misiones"));
    }

    private static int scaleIndex() {
        for (int index = 0; index < SCALES.length; index++) {
            if (SCALES[index] >= ClientConfig.HUD_SCALE.get() - 0.01D) {
                return index;
            }
        }
        return SCALES.length - 1;
    }

    @Override
    protected void init() {
        rebuild();
    }

    private void rebuild() {
        clearWidgets();
        setFocused(null);
        int buttonWidth = 74;
        int x = (width - buttonWidth * 4 - 9) / 2;
        /* En la mitad contraria a las misiones, para que nunca tapen los botones. */
        controlsY = ClientConfig.HUD_BOTTOM.get() ? 4 : height - 42;
        int y = controlsY + 21;
        boolean visible = ClientConfig.HUD_VISIBLE.get();
        addRenderableWidget(new FlatButton(x, y, buttonWidth, 17, visible ? "Visible" : "Oculto", visible, button -> {
            ClientConfig.HUD_VISIBLE.set(!visible);
            rebuild();
        }));
        addRenderableWidget(new FlatButton(x + buttonWidth + 3, y, buttonWidth, 17, SCALE_NAMES[scaleIndex()], false, button -> {
            ClientConfig.HUD_SCALE.set(SCALES[(scaleIndex() + 1) % SCALES.length]);
            rebuild();
        }));
        addRenderableWidget(new FlatButton(x + (buttonWidth + 3) * 2, y, buttonWidth, 17, "Restablecer", false, button -> {
            ClientConfig.HUD_X.set(ClientConfig.HUD_X.getDefault());
            ClientConfig.HUD_Y.set(ClientConfig.HUD_Y.getDefault());
            ClientConfig.HUD_RIGHT.set(ClientConfig.HUD_RIGHT.getDefault());
            ClientConfig.HUD_BOTTOM.set(ClientConfig.HUD_BOTTOM.getDefault());
            ClientConfig.HUD_SCALE.set(ClientConfig.HUD_SCALE.getDefault());
            rebuild();
        }));
        addRenderableWidget(new FlatButton(x + (buttonWidth + 3) * 3, y, buttonWidth, 17, "Listo", true, button -> onClose()));
    }

    /** Sin fondo oscuro ni borroso, para colocarlo sobre el juego real. */
    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        String text = ClientConfig.HUD_VISIBLE.get() ? "Arrastra las misiones a donde quieras." : "Ocultas: no se verán mientras juegas.";
        int textWidth = font.width(text);
        graphics.fill((width - textWidth) / 2 - 6, controlsY, (width + textWidth) / 2 + 6, controlsY + 17, NpcUiTheme.PANEL);
        graphics.drawString(font, text, (width - textWidth) / 2, controlsY + 5, NpcUiTheme.TEXT, false);
        NpcUiTheme.widgets(graphics, renderables, mouseX, mouseY, partialTick);

        area = MissionHud.draw(graphics, font, width, height, true);
        int color = dragging || contains(mouseX, mouseY) ? NpcUiTheme.ACCENT : NpcUiTheme.BORDER;
        int x = area[0] - 2;
        int y = area[1] - 2;
        int right = area[0] + area[2] + 2;
        int bottom = area[1] + area[3] + 2;
        graphics.fill(x, y, right, y + 1, color);
        graphics.fill(x, bottom - 1, right, bottom, color);
        graphics.fill(x, y, x + 1, bottom, color);
        graphics.fill(right - 1, y, right, bottom, color);
    }

    private boolean contains(double mouseX, double mouseY) {
        return mouseX >= area[0] - 2 && mouseX < area[0] + area[2] + 2 && mouseY >= area[1] - 2 && mouseY < area[1] + area[3] + 2;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (super.mouseClicked(mouseX, mouseY, button)) {
            /* Al reconstruir durante un clic, el botón pulsado ya no existe y no debe quedar enfocado. */
            if (getFocused() != null && !children().contains(getFocused())) {
                setFocused(null);
            }
            return true;
        }
        if (contains(mouseX, mouseY)) {
            dragging = true;
            grabX = mouseX - area[0];
            grabY = mouseY - area[1];
            return true;
        }
        return false;
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (!dragging) {
            return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
        }
        moveTo(mouseX - grabX, mouseY - grabY);
        return true;
    }

    /** Se ancla al borde más cercano: así no se sale al crecer ni al cambiar el tamaño de la ventana. */
    private void moveTo(double newLeft, double newTop) {
        double left = Math.max(2.0D, Math.min(width - area[2] - 2.0D, newLeft));
        double top = Math.max(2.0D, Math.min(height - area[3] - 2.0D, newTop));
        boolean right = left + area[2] / 2.0D > width / 2.0D;
        boolean bottom = top + area[3] / 2.0D > height / 2.0D;
        ClientConfig.HUD_RIGHT.set(right);
        ClientConfig.HUD_BOTTOM.set(bottom);
        ClientConfig.HUD_X.set(clamp((right ? left + area[2] : left) / width));
        ClientConfig.HUD_Y.set(clamp((bottom ? top + area[3] : top) / height));
    }

    private static double clamp(double value) {
        return Math.max(0.0D, Math.min(1.0D, value));
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (dragging) {
            dragging = false;
            rebuild();
            return true;
        }
        return super.mouseReleased(mouseX, mouseY, button);
    }

    /** Se guarda al salir por cualquier vía. */
    @Override
    public void removed() {
        ClientConfig.save();
        super.removed();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}

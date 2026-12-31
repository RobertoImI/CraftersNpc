package org.crafterscr.craftersnpc.client.gui;

import org.crafterscr.craftersnpc.client.MissionClient;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.function.BooleanSupplier;

/** Botón con un libro dentro del inventario, en un hueco que Minecraft deja libre. */
public class JournalButton extends Button {
    private static final int WIDTH = 20;
    private static final int HEIGHT = 18;

    private final AbstractContainerScreen<?> screen;
    private final int offsetX;
    private final int offsetY;
    private final BooleanSupplier shown;
    private final ItemStack icon = new ItemStack(Items.WRITABLE_BOOK);

    /** Junto al libro de recetas, con su mismo tamaño. */
    public static JournalButton forSurvival(InventoryScreen screen) {
        return new JournalButton(screen, 127, 61, () -> true);
    }

    /** En creativo solo en la pestaña del inventario, a la derecha del personaje. */
    public static JournalButton forCreative(CreativeModeInventoryScreen screen) {
        return new JournalButton(screen, 150, 20, screen::isInventoryOpen);
    }

    private JournalButton(AbstractContainerScreen<?> screen, int offsetX, int offsetY, BooleanSupplier shown) {
        super(screen.getGuiLeft() + offsetX, screen.getGuiTop() + offsetY, WIDTH, HEIGHT, Component.literal("Diario de misiones"),
                button -> MissionClient.openJournal(), DEFAULT_NARRATION);
        this.screen = screen;
        this.offsetX = offsetX;
        this.offsetY = offsetY;
        this.shown = shown;
        this.visible = shown.getAsBoolean();
        setTooltip(Tooltip.create(Component.literal("Diario de misiones")));
    }

    /** El inventario se mueve al abrir el libro de recetas; el botón lo sigue. */
    public void follow() {
        visible = shown.getAsBoolean();
        setX(screen.getGuiLeft() + offsetX);
        setY(screen.getGuiTop() + offsetY);
    }

    @Override
    protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        boolean highlighted = isHoveredOrFocused();
        int x = getX();
        int y = getY();
        /* Relieve como el de los botones del inventario: borde oscuro, luz arriba y sombra abajo. */
        graphics.fill(x, y, x + WIDTH, y + HEIGHT, highlighted ? 0xFFFFFFFF : 0xFF000000);
        graphics.fill(x + 1, y + 1, x + WIDTH - 1, y + HEIGHT - 1, highlighted ? 0xFF8791C7 : 0xFFC6C6C6);
        graphics.fill(x + 1, y + 1, x + WIDTH - 1, y + 2, highlighted ? 0xFFB5BCE6 : 0xFFFFFFFF);
        graphics.fill(x + 1, y + HEIGHT - 2, x + WIDTH - 1, y + HEIGHT - 1, highlighted ? 0xFF5A639B : 0xFF7E7E7E);
        graphics.renderItem(icon, x + 2, y + 1);
    }
}

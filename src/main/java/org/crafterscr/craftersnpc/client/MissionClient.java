package org.crafterscr.craftersnpc.client;

import org.crafterscr.craftersnpc.client.gui.JournalButton;
import org.crafterscr.craftersnpc.network.MissionActionPayload;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

/** Formas de abrir el diario: una tecla y un botón en el inventario. */
public final class MissionClient {
    private static final KeyMapping JOURNAL = new KeyMapping("key.craftersnpc.journal", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_J, "key.categories.craftersnpc");

    private MissionClient() {
    }

    public static void register(IEventBus modEventBus) {
        modEventBus.addListener((RegisterKeyMappingsEvent event) -> event.register(JOURNAL));
        NeoForge.EVENT_BUS.addListener(MissionClient::onClientTick);
        NeoForge.EVENT_BUS.addListener(MissionClient::onScreenInit);
        NeoForge.EVENT_BUS.addListener(MissionClient::onScreenRender);
        NeoForge.EVENT_BUS.addListener(MissionHud::onRenderGui);
        NeoForge.EVENT_BUS.addListener(MissionHud::onLogout);
    }

    public static boolean isJournalKey(int keyCode, int scanCode) {
        return JOURNAL.matches(keyCode, scanCode);
    }

    public static void openJournal() {
        /* Cerrar bien el inventario devuelve lo que el jugador tenga agarrado con el ratón. */
        if (Minecraft.getInstance().screen instanceof AbstractContainerScreen<?>) {
            Minecraft.getInstance().player.closeContainer();
        }
        PacketDistributor.sendToServer(new MissionActionPayload(MissionActionPayload.OPEN_JOURNAL, 0));
    }

    private static void onClientTick(ClientTickEvent.Post event) {
        while (JOURNAL.consumeClick()) {
            if (Minecraft.getInstance().player != null && Minecraft.getInstance().screen == null) {
                openJournal();
            }
        }
    }

    private static void onScreenInit(ScreenEvent.Init.Post event) {
        if (event.getScreen() instanceof InventoryScreen screen) {
            event.addListener(JournalButton.forSurvival(screen));
        } else if (event.getScreen() instanceof CreativeModeInventoryScreen screen) {
            event.addListener(JournalButton.forCreative(screen));
        }
    }

    private static void onScreenRender(ScreenEvent.Render.Pre event) {
        if (event.getScreen() instanceof InventoryScreen || event.getScreen() instanceof CreativeModeInventoryScreen) {
            for (GuiEventListener child : event.getScreen().children()) {
                if (child instanceof JournalButton button) {
                    button.follow();
                }
            }
        }
    }
}

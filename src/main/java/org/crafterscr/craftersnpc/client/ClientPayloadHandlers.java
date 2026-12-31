package org.crafterscr.craftersnpc.client;

import org.crafterscr.craftersnpc.client.gui.ConversationScreen;
import org.crafterscr.craftersnpc.client.gui.MissionEditorScreen;
import org.crafterscr.craftersnpc.client.gui.MissionJournalScreen;
import org.crafterscr.craftersnpc.client.gui.MissionListScreen;
import org.crafterscr.craftersnpc.client.gui.MissionToast;
import org.crafterscr.craftersnpc.client.gui.NpcConversationEditorScreen;
import org.crafterscr.craftersnpc.client.gui.NpcDialogueEditorScreen;
import org.crafterscr.craftersnpc.client.gui.NpcEditorScreen;
import org.crafterscr.craftersnpc.client.gui.NpcGiftEditorScreen;
import org.crafterscr.craftersnpc.client.gui.NpcLifeScreen;
import org.crafterscr.craftersnpc.client.gui.NpcShopEditorScreen;
import org.crafterscr.craftersnpc.client.gui.ShopScreen;
import org.crafterscr.craftersnpc.mission.MissionCard;
import org.crafterscr.craftersnpc.network.CloseConversationPayload;
import org.crafterscr.craftersnpc.network.MissionHudPayload;
import org.crafterscr.craftersnpc.network.MissionScreenPayload;
import org.crafterscr.craftersnpc.network.OpenConversationPayload;
import org.crafterscr.craftersnpc.network.OpenNpcConversationEditorPayload;
import org.crafterscr.craftersnpc.network.OpenNpcDialogueEditorPayload;
import org.crafterscr.craftersnpc.network.OpenNpcEditorPayload;
import org.crafterscr.craftersnpc.network.OpenNpcGiftEditorPayload;
import org.crafterscr.craftersnpc.network.OpenNpcLifePayload;
import org.crafterscr.craftersnpc.network.OpenNpcShopEditorPayload;
import org.crafterscr.craftersnpc.network.OpenShopPayload;

import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.neoforged.neoforge.network.handling.IPayloadContext;

@OnlyIn(Dist.CLIENT)
public final class ClientPayloadHandlers {
    private ClientPayloadHandlers() {
    }

    public static void openNpcEditor(OpenNpcEditorPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> Minecraft.getInstance().setScreen(new NpcEditorScreen(payload.entityId(), payload.npcId(), payload.npcName(), payload.skinId(),
                payload.skinUrl(), payload.slimModel(), payload.speed(), payload.temperament(), payload.routeId(), payload.nightMode(), payload.damageEnabled(), payload.skinIds(), payload.routeIds())));
    }

    public static void openNpcDialogueEditor(OpenNpcDialogueEditorPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> Minecraft.getInstance().setScreen(new NpcDialogueEditorScreen(payload.entityId(), payload.npcId(), payload.bankId(),
                payload.entries(), payload.bankIds(), payload.bankEntries())));
    }

    public static void openNpcGiftEditor(OpenNpcGiftEditorPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> Minecraft.getInstance().setScreen(new NpcGiftEditorScreen(payload)));
    }

    public static void openNpcConversationEditor(OpenNpcConversationEditorPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> Minecraft.getInstance().setScreen(new NpcConversationEditorScreen(payload)));
    }

    public static void openConversation(OpenConversationPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (Minecraft.getInstance().screen instanceof ConversationScreen screen && screen.isWith(payload.entityId())) {
                screen.show(payload);
            } else {
                Minecraft.getInstance().setScreen(new ConversationScreen(payload));
            }
        });
    }

    public static void openNpcShopEditor(OpenNpcShopEditorPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> Minecraft.getInstance().setScreen(new NpcShopEditorScreen(payload)));
    }

    public static void openNpcLife(OpenNpcLifePayload payload, IPayloadContext context) {
        context.enqueueWork(() -> Minecraft.getInstance().setScreen(new NpcLifeScreen(payload)));
    }

    public static void openShop(OpenShopPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (Minecraft.getInstance().screen instanceof ShopScreen screen && screen.isWith(payload.entityId())) {
                screen.update(payload);
            } else {
                Minecraft.getInstance().setScreen(new ShopScreen(payload));
            }
        });
    }

    public static void updateMissionHud(MissionHudPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> MissionHud.update(payload.data()));
    }

    public static void openMissionScreen(MissionScreenPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            Minecraft minecraft = Minecraft.getInstance();
            switch (payload.screen()) {
                case MissionScreenPayload.JOURNAL -> {
                    if (minecraft.screen instanceof MissionJournalScreen screen) {
                        screen.update(payload.data());
                    } else {
                        minecraft.setScreen(new MissionJournalScreen(payload.data()));
                    }
                }
                case MissionScreenPayload.LIST -> minecraft.setScreen(new MissionListScreen(payload.data()));
                case MissionScreenPayload.EDITOR -> minecraft.setScreen(new MissionEditorScreen(payload.data()));
                case MissionScreenPayload.COMPLETED -> minecraft.getToasts().addToast(new MissionToast(MissionCard.load(payload.data(), minecraft.level.registryAccess())));
                default -> {
                }
            }
        });
    }

    public static void closeConversation(CloseConversationPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (Minecraft.getInstance().screen instanceof ConversationScreen || Minecraft.getInstance().screen instanceof ShopScreen) {
                Minecraft.getInstance().setScreen(null);
            }
        });
    }
}

package org.crafterscr.craftersnpc.network;

import org.crafterscr.craftersnpc.client.ClientPayloadHandlers;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

public final class CnpcNetwork {
    private CnpcNetwork() {
    }

    public static void register(IEventBus modEventBus) {
        modEventBus.addListener(CnpcNetwork::onRegisterPayloads);
    }

    private static void onRegisterPayloads(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar("11");
        registrar.playToServer(WandWaitAdjustPayload.TYPE, WandWaitAdjustPayload.STREAM_CODEC, WandWaitAdjustPayload::handle);
        registrar.playToServer(SaveNpcEditorPayload.TYPE, SaveNpcEditorPayload.STREAM_CODEC, SaveNpcEditorPayload::handle);
        registrar.playToServer(SaveNpcDialoguePayload.TYPE, SaveNpcDialoguePayload.STREAM_CODEC, SaveNpcDialoguePayload::handle);
        registrar.playToServer(SaveNpcGiftEditorPayload.TYPE, SaveNpcGiftEditorPayload.STREAM_CODEC, SaveNpcGiftEditorPayload::handle);
        registrar.playToServer(SaveNpcConversationPayload.TYPE, SaveNpcConversationPayload.STREAM_CODEC, SaveNpcConversationPayload::handle);
        registrar.playToServer(ChooseConversationOptionPayload.TYPE, ChooseConversationOptionPayload.STREAM_CODEC, ChooseConversationOptionPayload::handle);
        registrar.playToServer(SaveNpcShopPayload.TYPE, SaveNpcShopPayload.STREAM_CODEC, SaveNpcShopPayload::handle);
        registrar.playToServer(ShopActionPayload.TYPE, ShopActionPayload.STREAM_CODEC, ShopActionPayload::handle);
        registrar.playToServer(MissionActionPayload.TYPE, MissionActionPayload.STREAM_CODEC, MissionActionPayload::handle);
        registrar.playToServer(SaveNpcLifePayload.TYPE, SaveNpcLifePayload.STREAM_CODEC, SaveNpcLifePayload::handle);
        registrar.playToServer(MissionEditPayload.TYPE, MissionEditPayload.STREAM_CODEC, MissionEditPayload::handle);
        if (FMLEnvironment.dist == Dist.CLIENT) {
            registerClientPayloads(registrar);
        } else {
            registerServerClientboundPayloads(registrar);
        }
    }

    private static void registerClientPayloads(PayloadRegistrar registrar) {
        registrar.playToClient(OpenNpcEditorPayload.TYPE, OpenNpcEditorPayload.STREAM_CODEC, ClientPayloadHandlers::openNpcEditor);
        registrar.playToClient(OpenNpcDialogueEditorPayload.TYPE, OpenNpcDialogueEditorPayload.STREAM_CODEC, ClientPayloadHandlers::openNpcDialogueEditor);
        registrar.playToClient(OpenNpcGiftEditorPayload.TYPE, OpenNpcGiftEditorPayload.STREAM_CODEC, ClientPayloadHandlers::openNpcGiftEditor);
        registrar.playToClient(OpenNpcConversationEditorPayload.TYPE, OpenNpcConversationEditorPayload.STREAM_CODEC, ClientPayloadHandlers::openNpcConversationEditor);
        registrar.playToClient(OpenConversationPayload.TYPE, OpenConversationPayload.STREAM_CODEC, ClientPayloadHandlers::openConversation);
        registrar.playToClient(CloseConversationPayload.TYPE, CloseConversationPayload.STREAM_CODEC, ClientPayloadHandlers::closeConversation);
        registrar.playToClient(OpenNpcShopEditorPayload.TYPE, OpenNpcShopEditorPayload.STREAM_CODEC, ClientPayloadHandlers::openNpcShopEditor);
        registrar.playToClient(OpenShopPayload.TYPE, OpenShopPayload.STREAM_CODEC, ClientPayloadHandlers::openShop);
        registrar.playToClient(MissionScreenPayload.TYPE, MissionScreenPayload.STREAM_CODEC, ClientPayloadHandlers::openMissionScreen);
        registrar.playToClient(MissionHudPayload.TYPE, MissionHudPayload.STREAM_CODEC, ClientPayloadHandlers::updateMissionHud);
        registrar.playToClient(OpenNpcLifePayload.TYPE, OpenNpcLifePayload.STREAM_CODEC, ClientPayloadHandlers::openNpcLife);
    }

    private static void registerServerClientboundPayloads(PayloadRegistrar registrar) {
        registrar.playToClient(OpenNpcEditorPayload.TYPE, OpenNpcEditorPayload.STREAM_CODEC, (payload, context) -> { });
        registrar.playToClient(OpenNpcDialogueEditorPayload.TYPE, OpenNpcDialogueEditorPayload.STREAM_CODEC, (payload, context) -> { });
        registrar.playToClient(OpenNpcGiftEditorPayload.TYPE, OpenNpcGiftEditorPayload.STREAM_CODEC, (payload, context) -> { });
        registrar.playToClient(OpenNpcConversationEditorPayload.TYPE, OpenNpcConversationEditorPayload.STREAM_CODEC, (payload, context) -> { });
        registrar.playToClient(OpenConversationPayload.TYPE, OpenConversationPayload.STREAM_CODEC, (payload, context) -> { });
        registrar.playToClient(CloseConversationPayload.TYPE, CloseConversationPayload.STREAM_CODEC, (payload, context) -> { });
        registrar.playToClient(OpenNpcShopEditorPayload.TYPE, OpenNpcShopEditorPayload.STREAM_CODEC, (payload, context) -> { });
        registrar.playToClient(OpenShopPayload.TYPE, OpenShopPayload.STREAM_CODEC, (payload, context) -> { });
        registrar.playToClient(MissionScreenPayload.TYPE, MissionScreenPayload.STREAM_CODEC, (payload, context) -> { });
        registrar.playToClient(MissionHudPayload.TYPE, MissionHudPayload.STREAM_CODEC, (payload, context) -> { });
        registrar.playToClient(OpenNpcLifePayload.TYPE, OpenNpcLifePayload.STREAM_CODEC, (payload, context) -> { });
    }
}

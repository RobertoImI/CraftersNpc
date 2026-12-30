package org.crafterscr.craftersnpc.network;

import org.crafterscr.craftersnpc.CraftersNpc;
import org.crafterscr.craftersnpc.conversation.NpcConversation;
import org.crafterscr.craftersnpc.entity.CnpcEntity;
import org.crafterscr.craftersnpc.entity.NpcRegistry;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** Guarda el editor de conversaciones. NpcConversation valida y recorta todo lo que llega. */
public record SaveNpcConversationPayload(int entityId, CompoundTag data) implements CustomPacketPayload {
    public static final Type<SaveNpcConversationPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(CraftersNpc.MODID, "save_npc_conversation"));
    public static final StreamCodec<FriendlyByteBuf, SaveNpcConversationPayload> STREAM_CODEC = StreamCodec.of(
            (buf, payload) -> {
                buf.writeInt(payload.entityId());
                buf.writeNbt(payload.data());
            },
            buf -> new SaveNpcConversationPayload(buf.readInt(), OpenNpcGiftEditorPayload.readData(buf))
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(SaveNpcConversationPayload payload, IPayloadContext context) {
        if (context.player() instanceof ServerPlayer player) {
            context.enqueueWork(() -> apply(payload, player));
        }
    }

    private static void apply(SaveNpcConversationPayload payload, ServerPlayer player) {
        if (!player.hasPermissions(2)) {
            return;
        }
        CnpcEntity npc = NpcRegistry.findByEntityId(player.getServer(), payload.entityId()).orElse(null);
        if (npc == null) {
            player.sendSystemMessage(Component.literal("No se guardó: el NPC ya no está cargado."));
            return;
        }
        npc.setConversation(NpcConversation.load(payload.data()).sanitize());
        player.sendSystemMessage(Component.literal("Conversación guardada para " + npc.getNpcId()
                + (npc.getConversation().isUsable() ? "." : " (desactivada: usará sus frases normales).")));
    }
}

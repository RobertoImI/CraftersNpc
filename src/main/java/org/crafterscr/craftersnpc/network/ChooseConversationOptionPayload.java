package org.crafterscr.craftersnpc.network;

import org.crafterscr.craftersnpc.CraftersNpc;
import org.crafterscr.craftersnpc.entity.NpcRegistry;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** Respuesta elegida por el jugador, o LEAVE si cerró la ventana. No requiere ser operador. */
public record ChooseConversationOptionPayload(int entityId, int nodeId, int optionIndex) implements CustomPacketPayload {
    public static final int LEAVE = -1;
    public static final Type<ChooseConversationOptionPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(CraftersNpc.MODID, "choose_conversation_option"));
    public static final StreamCodec<FriendlyByteBuf, ChooseConversationOptionPayload> STREAM_CODEC = StreamCodec.of(
            (buf, payload) -> {
                buf.writeInt(payload.entityId());
                buf.writeInt(payload.nodeId());
                buf.writeInt(payload.optionIndex());
            },
            buf -> new ChooseConversationOptionPayload(buf.readInt(), buf.readInt(), buf.readInt())
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(ChooseConversationOptionPayload payload, IPayloadContext context) {
        if (context.player() instanceof ServerPlayer player) {
            context.enqueueWork(() -> NpcRegistry.findByEntityId(player.getServer(), payload.entityId()).ifPresentOrElse(
                    npc -> npc.conversations().choose(player, payload.nodeId(), payload.optionIndex()),
                    () -> PacketDistributor.sendToPlayer(player, new CloseConversationPayload())));
        }
    }
}

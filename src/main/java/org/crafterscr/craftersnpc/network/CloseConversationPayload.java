package org.crafterscr.craftersnpc.network;

import org.crafterscr.craftersnpc.CraftersNpc;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Cierra la ventana de conversación o de tienda del jugador. */
public record CloseConversationPayload() implements CustomPacketPayload {
    public static final Type<CloseConversationPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(CraftersNpc.MODID, "close_conversation"));
    public static final StreamCodec<FriendlyByteBuf, CloseConversationPayload> STREAM_CODEC = StreamCodec.of(
            (buf, payload) -> { },
            buf -> new CloseConversationPayload()
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

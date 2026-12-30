package org.crafterscr.craftersnpc.network;

import org.crafterscr.craftersnpc.CraftersNpc;
import org.crafterscr.craftersnpc.conversation.NpcConversation;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.List;

/**
 * Muestra un punto de la conversación al jugador.
 *
 * @param friendshipLevel nivel de amistad (0 a 3), o -1 si el NPC no usa amistad
 * @param nextThreshold puntos para el siguiente nivel, o 0 si ya es el máximo
 */
public record OpenConversationPayload(int entityId, String npcName, int nodeId, String text, List<Choice> choices,
                                      int friendshipLevel, int friendshipPoints, int nextThreshold) implements CustomPacketPayload {
    /** Espacio extra para textos que crecen al sustituir @player. */
    private static final int MAX_RESOLVED_LENGTH = 8192;

    public record Choice(String text, boolean unlocked) {
    }

    public static final Type<OpenConversationPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(CraftersNpc.MODID, "open_conversation"));
    public static final StreamCodec<FriendlyByteBuf, OpenConversationPayload> STREAM_CODEC = StreamCodec.of(
            (buf, payload) -> {
                buf.writeInt(payload.entityId());
                buf.writeUtf(payload.npcName(), 256);
                buf.writeVarInt(payload.nodeId());
                buf.writeUtf(payload.text(), MAX_RESOLVED_LENGTH);
                buf.writeVarInt(payload.choices().size());
                for (Choice choice : payload.choices()) {
                    buf.writeUtf(choice.text(), MAX_RESOLVED_LENGTH);
                    buf.writeBoolean(choice.unlocked());
                }
                buf.writeInt(payload.friendshipLevel());
                buf.writeVarInt(payload.friendshipPoints());
                buf.writeVarInt(payload.nextThreshold());
            },
            buf -> {
                int entityId = buf.readInt();
                String npcName = buf.readUtf(256);
                int nodeId = buf.readVarInt();
                String text = buf.readUtf(MAX_RESOLVED_LENGTH);
                int size = Math.min(buf.readVarInt(), NpcConversation.MAX_OPTIONS);
                List<Choice> choices = new ArrayList<>(size);
                for (int index = 0; index < size; index++) {
                    choices.add(new Choice(buf.readUtf(MAX_RESOLVED_LENGTH), buf.readBoolean()));
                }
                return new OpenConversationPayload(entityId, npcName, nodeId, text, choices, buf.readInt(), buf.readVarInt(), buf.readVarInt());
            }
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

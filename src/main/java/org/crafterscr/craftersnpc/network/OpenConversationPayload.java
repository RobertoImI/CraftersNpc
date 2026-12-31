package org.crafterscr.craftersnpc.network;

import org.crafterscr.craftersnpc.CraftersNpc;
import org.crafterscr.craftersnpc.conversation.NpcConversation;

import net.minecraft.nbt.CompoundTag;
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
 * @param mission MissionCard de la que se habla, o vacío
 */
public record OpenConversationPayload(int entityId, String npcName, int nodeId, String text, List<Choice> choices,
                                      int friendshipLevel, int friendshipPoints, int nextThreshold, CompoundTag mission) implements CustomPacketPayload {
    /** Espacio extra para textos que crecen al sustituir @player. */
    private static final int MAX_RESOLVED_LENGTH = 8192;

    /** Las respuestas configuradas más las que añaden las misiones. */
    private static final int MAX_CHOICES = NpcConversation.MAX_OPTIONS + 5;

    /** @param mission si la respuesta trata de una misión, para destacarla */
    public record Choice(String text, boolean unlocked, boolean mission) {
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
                    buf.writeBoolean(choice.mission());
                }
                buf.writeInt(payload.friendshipLevel());
                buf.writeVarInt(payload.friendshipPoints());
                buf.writeVarInt(payload.nextThreshold());
                buf.writeNbt(payload.mission());
            },
            buf -> {
                int entityId = buf.readInt();
                String npcName = buf.readUtf(256);
                int nodeId = buf.readVarInt();
                String text = buf.readUtf(MAX_RESOLVED_LENGTH);
                int size = Math.min(buf.readVarInt(), MAX_CHOICES);
                List<Choice> choices = new ArrayList<>(size);
                for (int index = 0; index < size; index++) {
                    choices.add(new Choice(buf.readUtf(MAX_RESOLVED_LENGTH), buf.readBoolean(), buf.readBoolean()));
                }
                return new OpenConversationPayload(entityId, npcName, nodeId, text, choices, buf.readInt(), buf.readVarInt(), buf.readVarInt(),
                        OpenNpcGiftEditorPayload.readData(buf));
            }
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

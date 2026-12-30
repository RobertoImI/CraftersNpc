package org.crafterscr.craftersnpc.network;

import org.crafterscr.craftersnpc.CraftersNpc;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Abre el editor de conversaciones. {@code data} es NpcConversation en NBT. */
public record OpenNpcConversationEditorPayload(int entityId, String npcName, CompoundTag data) implements CustomPacketPayload {
    public static final Type<OpenNpcConversationEditorPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(CraftersNpc.MODID, "open_npc_conversation_editor"));
    public static final StreamCodec<FriendlyByteBuf, OpenNpcConversationEditorPayload> STREAM_CODEC = StreamCodec.of(
            (buf, payload) -> {
                buf.writeInt(payload.entityId());
                buf.writeUtf(payload.npcName(), 256);
                buf.writeNbt(payload.data());
            },
            buf -> new OpenNpcConversationEditorPayload(buf.readInt(), buf.readUtf(256), OpenNpcGiftEditorPayload.readData(buf))
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

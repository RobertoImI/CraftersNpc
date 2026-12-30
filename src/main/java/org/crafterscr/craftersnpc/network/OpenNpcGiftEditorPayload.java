package org.crafterscr.craftersnpc.network;

import org.crafterscr.craftersnpc.CraftersNpc;
import org.crafterscr.craftersnpc.entity.CnpcEntity;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Abre la pantalla de amistad y regalos. {@code data} es NpcGiftData en NBT. */
public record OpenNpcGiftEditorPayload(int entityId, String npcName, CompoundTag data) implements CustomPacketPayload {
    public static final Type<OpenNpcGiftEditorPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(CraftersNpc.MODID, "open_npc_gift_editor"));
    public static final StreamCodec<FriendlyByteBuf, OpenNpcGiftEditorPayload> STREAM_CODEC = StreamCodec.of(
            (buf, payload) -> {
                buf.writeInt(payload.entityId());
                buf.writeUtf(payload.npcName(), CnpcEntity.MAX_DISPLAY_NAME_LENGTH);
                buf.writeNbt(payload.data());
            },
            buf -> new OpenNpcGiftEditorPayload(buf.readInt(), buf.readUtf(CnpcEntity.MAX_DISPLAY_NAME_LENGTH), readData(buf))
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    static CompoundTag readData(FriendlyByteBuf buf) {
        CompoundTag data = buf.readNbt();
        return data == null ? new CompoundTag() : data;
    }
}

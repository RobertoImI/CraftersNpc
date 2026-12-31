package org.crafterscr.craftersnpc.network;

import org.crafterscr.craftersnpc.CraftersNpc;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Abre la ventana de rutina, carácter y relaciones. {@code data} lo prepara LifeScreens. */
public record OpenNpcLifePayload(int entityId, String npcName, CompoundTag data) implements CustomPacketPayload {
    public static final Type<OpenNpcLifePayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(CraftersNpc.MODID, "open_npc_life"));
    public static final StreamCodec<FriendlyByteBuf, OpenNpcLifePayload> STREAM_CODEC = StreamCodec.of(
            (buf, payload) -> {
                buf.writeInt(payload.entityId());
                buf.writeUtf(payload.npcName(), 256);
                buf.writeNbt(payload.data());
            },
            buf -> new OpenNpcLifePayload(buf.readInt(), buf.readUtf(256), OpenNpcGiftEditorPayload.readData(buf))
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

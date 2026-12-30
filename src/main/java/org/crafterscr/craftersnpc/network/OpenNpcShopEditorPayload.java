package org.crafterscr.craftersnpc.network;

import org.crafterscr.craftersnpc.CraftersNpc;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Abre el editor de la tienda. {@code data} viene de NpcShop.saveForEditor. */
public record OpenNpcShopEditorPayload(int entityId, String npcName, CompoundTag data) implements CustomPacketPayload {
    public static final Type<OpenNpcShopEditorPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(CraftersNpc.MODID, "open_npc_shop_editor"));
    public static final StreamCodec<FriendlyByteBuf, OpenNpcShopEditorPayload> STREAM_CODEC = StreamCodec.of(
            (buf, payload) -> {
                buf.writeInt(payload.entityId());
                buf.writeUtf(payload.npcName(), 256);
                buf.writeNbt(payload.data());
            },
            buf -> new OpenNpcShopEditorPayload(buf.readInt(), buf.readUtf(256), OpenNpcGiftEditorPayload.readData(buf))
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

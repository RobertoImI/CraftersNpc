package org.crafterscr.craftersnpc.network;

import org.crafterscr.craftersnpc.CraftersNpc;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Abre o actualiza la tienda del jugador.
 *
 * @param canGoBack si llegó desde una conversación
 * @param message resultado de la última compra, o vacío
 * @param serverTime hora del servidor, para que la cuenta regresiva no dependa del reloj del jugador
 * @param offers lista de ShopOffer en NBT
 */
public record OpenShopPayload(int entityId, String npcName, boolean canGoBack, boolean success, String message, long serverTime, CompoundTag offers) implements CustomPacketPayload {
    public static final Type<OpenShopPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(CraftersNpc.MODID, "open_shop"));
    public static final StreamCodec<FriendlyByteBuf, OpenShopPayload> STREAM_CODEC = StreamCodec.of(
            (buf, payload) -> {
                buf.writeInt(payload.entityId());
                buf.writeUtf(payload.npcName(), 256);
                buf.writeBoolean(payload.canGoBack());
                buf.writeBoolean(payload.success());
                buf.writeUtf(payload.message(), 256);
                buf.writeLong(payload.serverTime());
                buf.writeNbt(payload.offers());
            },
            buf -> new OpenShopPayload(buf.readInt(), buf.readUtf(256), buf.readBoolean(), buf.readBoolean(), buf.readUtf(256), buf.readLong(), OpenNpcGiftEditorPayload.readData(buf))
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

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

/** Acción del jugador en la tienda. No requiere ser operador; el servidor comprueba cada compra. */
public record ShopActionPayload(int entityId, int action, int productId, int lots, int signature) implements CustomPacketPayload {
    public static final int BUY = 0;
    public static final int BACK = 1;
    public static final int LEAVE = 2;

    public static final Type<ShopActionPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(CraftersNpc.MODID, "shop_action"));
    public static final StreamCodec<FriendlyByteBuf, ShopActionPayload> STREAM_CODEC = StreamCodec.of(
            (buf, payload) -> {
                buf.writeInt(payload.entityId());
                buf.writeInt(payload.action());
                buf.writeInt(payload.productId());
                buf.writeInt(payload.lots());
                buf.writeInt(payload.signature());
            },
            buf -> new ShopActionPayload(buf.readInt(), buf.readInt(), buf.readInt(), buf.readInt(), buf.readInt())
    );

    public static ShopActionPayload simple(int entityId, int action) {
        return new ShopActionPayload(entityId, action, 0, 0, 0);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(ShopActionPayload payload, IPayloadContext context) {
        if (context.player() instanceof ServerPlayer player) {
            context.enqueueWork(() -> NpcRegistry.findByEntityId(player.getServer(), payload.entityId()).ifPresentOrElse(
                    npc -> npc.conversations().shopAction(player, payload),
                    () -> PacketDistributor.sendToPlayer(player, new CloseConversationPayload())));
        }
    }
}

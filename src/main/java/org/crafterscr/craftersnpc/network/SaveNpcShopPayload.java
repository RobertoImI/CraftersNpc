package org.crafterscr.craftersnpc.network;

import org.crafterscr.craftersnpc.CraftersNpc;
import org.crafterscr.craftersnpc.entity.CnpcEntity;
import org.crafterscr.craftersnpc.entity.NpcRegistry;
import org.crafterscr.craftersnpc.shop.NpcShop;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** Guarda el editor de la tienda sin perder las ventas ya hechas. */
public record SaveNpcShopPayload(int entityId, CompoundTag data) implements CustomPacketPayload {
    public static final Type<SaveNpcShopPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(CraftersNpc.MODID, "save_npc_shop"));
    public static final StreamCodec<FriendlyByteBuf, SaveNpcShopPayload> STREAM_CODEC = StreamCodec.of(
            (buf, payload) -> {
                buf.writeInt(payload.entityId());
                buf.writeNbt(payload.data());
            },
            buf -> new SaveNpcShopPayload(buf.readInt(), OpenNpcGiftEditorPayload.readData(buf))
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(SaveNpcShopPayload payload, IPayloadContext context) {
        if (context.player() instanceof ServerPlayer player) {
            context.enqueueWork(() -> apply(payload, player));
        }
    }

    private static void apply(SaveNpcShopPayload payload, ServerPlayer player) {
        if (!player.hasPermissions(2)) {
            return;
        }
        CnpcEntity npc = NpcRegistry.findByEntityId(player.getServer(), payload.entityId()).orElse(null);
        if (npc == null) {
            player.sendSystemMessage(Component.literal("No se guardó: el NPC ya no está cargado."));
            return;
        }
        NpcShop shop = NpcShop.loadFromEditor(payload.data(), npc.registryAccess(), System.currentTimeMillis());
        npc.setShop(shop.keepSalesFrom(npc.getShop()));
        player.sendSystemMessage(Component.literal("Tienda guardada para " + npc.getNpcId() + (shop.isOpen() ? "." : " (cerrada).")));
    }
}

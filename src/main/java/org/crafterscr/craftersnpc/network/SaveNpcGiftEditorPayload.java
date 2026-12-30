package org.crafterscr.craftersnpc.network;

import org.crafterscr.craftersnpc.CraftersNpc;
import org.crafterscr.craftersnpc.entity.CnpcEntity;
import org.crafterscr.craftersnpc.entity.NpcRegistry;
import org.crafterscr.craftersnpc.gift.NpcGiftData;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** Guarda la pantalla de amistad y regalos. NpcGiftData valida y recorta todo lo que llega. */
public record SaveNpcGiftEditorPayload(int entityId, CompoundTag data) implements CustomPacketPayload {
    public static final Type<SaveNpcGiftEditorPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(CraftersNpc.MODID, "save_npc_gift_editor"));
    public static final StreamCodec<FriendlyByteBuf, SaveNpcGiftEditorPayload> STREAM_CODEC = StreamCodec.of(
            (buf, payload) -> {
                buf.writeInt(payload.entityId());
                buf.writeNbt(payload.data());
            },
            buf -> new SaveNpcGiftEditorPayload(buf.readInt(), OpenNpcGiftEditorPayload.readData(buf))
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(SaveNpcGiftEditorPayload payload, IPayloadContext context) {
        if (context.player() instanceof ServerPlayer player) {
            context.enqueueWork(() -> apply(payload, player));
        }
    }

    private static void apply(SaveNpcGiftEditorPayload payload, ServerPlayer player) {
        if (!player.hasPermissions(2)) {
            return;
        }
        CnpcEntity npc = NpcRegistry.findByEntityId(player.getServer(), payload.entityId()).orElse(null);
        if (npc == null) {
            player.sendSystemMessage(Component.literal("No se guardó: el NPC ya no está cargado."));
            return;
        }
        npc.setGiftData(NpcGiftData.load(payload.data()).sanitize());
        npc.markGiftDataChanged();
        player.sendSystemMessage(Component.literal("Amistad y regalos guardados para " + npc.getNpcId() + "."));
    }
}

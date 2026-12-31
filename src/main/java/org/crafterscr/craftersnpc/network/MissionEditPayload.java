package org.crafterscr.craftersnpc.network;

import org.crafterscr.craftersnpc.CraftersNpc;
import org.crafterscr.craftersnpc.mission.MissionScreens;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** Acciones del editor de misiones y lugares. Solo para operadores. */
public record MissionEditPayload(int action, int id, CompoundTag data) implements CustomPacketPayload {
    public static final int OPEN_LIST = 0;
    public static final int OPEN_MISSION = 1;
    public static final int NEW_MISSION = 2;
    public static final int COPY_MISSION = 3;
    public static final int SAVE_MISSION = 4;
    public static final int DELETE_MISSION = 5;
    public static final int SAVE_PLACE = 6;
    public static final int DELETE_PLACE = 7;
    public static final int SHOW_BORDER = 8;

    public static final Type<MissionEditPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(CraftersNpc.MODID, "mission_edit"));
    public static final StreamCodec<FriendlyByteBuf, MissionEditPayload> STREAM_CODEC = StreamCodec.of(
            (buf, payload) -> {
                buf.writeVarInt(payload.action());
                buf.writeVarInt(payload.id());
                buf.writeNbt(payload.data());
            },
            buf -> new MissionEditPayload(buf.readVarInt(), buf.readVarInt(), OpenNpcGiftEditorPayload.readData(buf))
    );

    public MissionEditPayload(int action, int id) {
        this(action, id, new CompoundTag());
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(MissionEditPayload payload, IPayloadContext context) {
        if (context.player() instanceof ServerPlayer player) {
            context.enqueueWork(() -> {
                if (player.hasPermissions(2)) {
                    MissionScreens.edit(player, payload);
                }
            });
        }
    }
}

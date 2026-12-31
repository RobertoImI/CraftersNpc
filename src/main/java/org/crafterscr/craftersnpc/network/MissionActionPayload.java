package org.crafterscr.craftersnpc.network;

import org.crafterscr.craftersnpc.CraftersNpc;
import org.crafterscr.craftersnpc.mission.MissionScreens;
import org.crafterscr.craftersnpc.mission.MissionService;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** Lo que hace el jugador con su diario. No requiere ser operador y solo afecta a sus misiones. */
public record MissionActionPayload(int action, int missionId) implements CustomPacketPayload {
    public static final int OPEN_JOURNAL = 0;
    public static final int ABANDON = 1;
    public static final int PIN = 2;
    public static final int UNPIN = 3;

    public static final Type<MissionActionPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(CraftersNpc.MODID, "mission_action"));
    public static final StreamCodec<FriendlyByteBuf, MissionActionPayload> STREAM_CODEC = StreamCodec.of(
            (buf, payload) -> {
                buf.writeVarInt(payload.action());
                buf.writeVarInt(payload.missionId());
            },
            buf -> new MissionActionPayload(buf.readVarInt(), buf.readVarInt())
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(MissionActionPayload payload, IPayloadContext context) {
        if (context.player() instanceof ServerPlayer player) {
            context.enqueueWork(() -> {
                switch (payload.action()) {
                    case ABANDON -> MissionService.abandon(player, payload.missionId());
                    case PIN -> MissionService.setPinned(player, payload.missionId(), true);
                    case UNPIN -> MissionService.setPinned(player, payload.missionId(), false);
                    default -> {
                    }
                }
                MissionScreens.openJournal(player);
            });
        }
    }
}

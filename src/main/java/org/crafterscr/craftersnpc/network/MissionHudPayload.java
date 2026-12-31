package org.crafterscr.craftersnpc.network;

import org.crafterscr.craftersnpc.CraftersNpc;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Misiones fijadas del jugador. Se envía solo cuando algo cambia. {@code data} lo prepara MissionTracker. */
public record MissionHudPayload(CompoundTag data) implements CustomPacketPayload {
    public static final Type<MissionHudPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(CraftersNpc.MODID, "mission_hud"));
    public static final StreamCodec<FriendlyByteBuf, MissionHudPayload> STREAM_CODEC = StreamCodec.of(
            (buf, payload) -> buf.writeNbt(payload.data()),
            buf -> new MissionHudPayload(OpenNpcGiftEditorPayload.readData(buf))
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

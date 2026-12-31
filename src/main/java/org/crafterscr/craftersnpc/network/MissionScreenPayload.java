package org.crafterscr.craftersnpc.network;

import org.crafterscr.craftersnpc.CraftersNpc;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Abre una pantalla de misiones con los datos que prepara MissionScreens. */
public record MissionScreenPayload(int screen, CompoundTag data) implements CustomPacketPayload {
    public static final int JOURNAL = 0;
    public static final int LIST = 1;
    public static final int EDITOR = 2;
    /** No abre nada: es el aviso de una misión que se pagó al instante. */
    public static final int COMPLETED = 3;

    public static final Type<MissionScreenPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(CraftersNpc.MODID, "mission_screen"));
    public static final StreamCodec<FriendlyByteBuf, MissionScreenPayload> STREAM_CODEC = StreamCodec.of(
            (buf, payload) -> {
                buf.writeVarInt(payload.screen());
                buf.writeNbt(payload.data());
            },
            buf -> new MissionScreenPayload(buf.readVarInt(), OpenNpcGiftEditorPayload.readData(buf))
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

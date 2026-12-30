package org.crafterscr.craftersnpc.network;

import org.crafterscr.craftersnpc.CraftersNpc;
import org.crafterscr.craftersnpc.entity.CnpcEntity;
import org.crafterscr.craftersnpc.entity.NpcRegistry;
import org.crafterscr.craftersnpc.skin.SkinUrl;
import org.crafterscr.craftersnpc.route.RouteStorage;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.Locale;

public record SaveNpcEditorPayload(int entityId, String npcId, String npcName, String skinId, boolean useUrlSkin, String skinUrl, boolean slimModel, double speed,
                                   String temperament, String routeId, boolean nightMode, boolean damageEnabled) implements CustomPacketPayload {
    private static final int MAX_ID_LENGTH = 64;
    public static final Type<SaveNpcEditorPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(CraftersNpc.MODID, "save_npc_editor"));
    public static final StreamCodec<FriendlyByteBuf, SaveNpcEditorPayload> STREAM_CODEC = StreamCodec.of(
            (buf, payload) -> {
                buf.writeInt(payload.entityId());
                buf.writeUtf(payload.npcId(), MAX_ID_LENGTH);
                buf.writeUtf(payload.npcName(), CnpcEntity.MAX_DISPLAY_NAME_LENGTH);
                buf.writeUtf(payload.skinId(), MAX_ID_LENGTH);
                buf.writeBoolean(payload.useUrlSkin());
                buf.writeUtf(payload.skinUrl(), SkinUrl.MAX_LENGTH);
                buf.writeBoolean(payload.slimModel());
                buf.writeDouble(payload.speed());
                buf.writeUtf(payload.temperament(), 32);
                buf.writeUtf(payload.routeId(), MAX_ID_LENGTH);
                buf.writeBoolean(payload.nightMode());
                buf.writeBoolean(payload.damageEnabled());
            },
            buf -> new SaveNpcEditorPayload(buf.readInt(), buf.readUtf(MAX_ID_LENGTH), buf.readUtf(CnpcEntity.MAX_DISPLAY_NAME_LENGTH), buf.readUtf(MAX_ID_LENGTH), buf.readBoolean(), buf.readUtf(SkinUrl.MAX_LENGTH), buf.readBoolean(), buf.readDouble(),
                    buf.readUtf(32), buf.readUtf(MAX_ID_LENGTH), buf.readBoolean(), buf.readBoolean())
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(SaveNpcEditorPayload payload, IPayloadContext context) {
        if (!(context.player() instanceof ServerPlayer player)) {
            return;
        }
        context.enqueueWork(() -> apply(payload, player));
    }

    private static void apply(SaveNpcEditorPayload payload, ServerPlayer player) {
        if (!player.hasPermissions(2) || !(player.level() instanceof ServerLevel level)) {
            return;
        }
        Entity entity = level.getEntity(payload.entityId());
        if (!(entity instanceof CnpcEntity npc) || npc.distanceToSqr(player) > 100.0D) {
            player.sendSystemMessage(Component.literal("NPC no válido o demasiado lejos."));
            return;
        }

        /*
         * Si el ID no cambió se conserva tal cual. En uno nuevo se quita '/',
         * porque los comandos no aceptan ese carácter en un npcId.
         */
        String newNpcId = payload.npcId().strip().equalsIgnoreCase(npc.getNpcId())
                ? npc.getNpcId()
                : sanitizeId(payload.npcId()).replace("/", "");
        if (newNpcId.isBlank()) {
            player.sendSystemMessage(Component.literal("El ID del NPC no puede estar vacío."));
            return;
        }
        if (!newNpcId.equals(npc.getNpcId()) && NpcRegistry.isIdTaken(player.getServer(), newNpcId, npc.getUUID())) {
            player.sendSystemMessage(Component.literal("Ya existe un NPC con ID: " + newNpcId));
            return;
        }

        String routeId = sanitizeId(payload.routeId());
        if (!routeId.isBlank() && !RouteStorage.get(level).hasRoute(routeId)) {
            player.sendSystemMessage(Component.literal("Ruta no encontrada: " + routeId));
            return;
        }

        npc.setNpcId(newNpcId);
        npc.setNpcName(payload.npcName());
        applySkin(npc, payload, player);
        npc.setSlimModel(payload.slimModel());
        npc.setWalkSpeed(Double.isFinite(payload.speed()) ? Mth.clamp(payload.speed(), 0.05D, 1.0D) : CnpcEntity.DEFAULT_WALK_SPEED);
        npc.setTemperament(CnpcEntity.Temperament.fromId(payload.temperament()));
        applyRoute(npc, routeId);
        if (payload.nightMode() != npc.isNightModeOnly()) {
            npc.setNightModeOnly(payload.nightMode());
        }
        /*
         * damageEnabled no se aplica: la pantalla no permite editarlo y es un
         * ajuste global, así que guardar un NPC podía revertir '/cnpc npc damage'.
         */
        player.sendSystemMessage(Component.literal("NPC actualizado desde la GUI: " + npc.getNpcId()));
    }

    /** Si la URL no sirve se avisa y se conserva la skin anterior; lo demás se guarda igual. */
    private static void applySkin(CnpcEntity npc, SaveNpcEditorPayload payload, ServerPlayer player) {
        if (payload.useUrlSkin()) {
            try {
                String url = SkinUrl.validate(payload.skinUrl());
                if (!url.equals(npc.getSkinUrl())) {
                    npc.setSkinUrl(url);
                    player.sendSystemMessage(Component.literal("Skin por URL aplicada. Si no aparece, revisa que la URL abra directo una imagen PNG de 64x64."));
                }
            } catch (IllegalArgumentException exception) {
                player.sendSystemMessage(Component.literal("No se cambió la skin: " + exception.getMessage()));
            }
            return;
        }
        String skinId = sanitizeId(payload.skinId());
        String selectedSkinId = skinId.isBlank() ? "steve" : skinId;
        if (!selectedSkinId.equals(npc.getSkinId()) || !npc.getSkinUrl().isBlank()) {
            npc.setSkinId(selectedSkinId);
        }
    }

    /**
     * Guardar otros datos no debe reiniciar la ruta, y quitar la ruta manual
     * no debe apagar a un NPC que se mueve por horario.
     */
    private static void applyRoute(CnpcEntity npc, String routeId) {
        boolean shouldMove = !routeId.isBlank() || !npc.getSchedule().isEmpty();
        if (!routeId.equals(npc.getAssignedRouteId())) {
            npc.setAssignedRouteId(routeId);
            npc.setRouteEnabled(shouldMove);
        } else if (shouldMove && !npc.isRouteEnabledForPreset()) {
            npc.setRouteEnabled(true);
        }
    }

    private static String sanitizeId(String value) {
        if (value == null) {
            return "";
        }
        return value.strip().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_./-]", "");
    }
}

package org.crafterscr.craftersnpc.mission;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Une las misiones con lo que ocurre en el juego: muertes, lugares y el borde de prueba de un lugar. */
public final class MissionEvents {
    private static final int PLACE_CHECK_TICKS = 5;
    private static final int TRACKER_TICKS = 10;
    private static final int BORDER_TICKS = 10;
    private static final int BORDER_DURATION_TICKS = 20 * 15;
    private static final double BORDER_VIEW = 48.0D;

    private record Border(MissionPlace place, int untilTick) {
    }

    private static final Map<UUID, Border> BORDERS = new HashMap<>();

    private MissionEvents() {
    }

    public static void register() {
        /* Al final, para no contar una muerte que otro mod cancela, como la de un tótem. */
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, MissionEvents::onDeath);
        NeoForge.EVENT_BUS.addListener(MissionEvents::onPlayerTick);
        NeoForge.EVENT_BUS.addListener(MissionEvents::onLogout);
        MissionWork.register();
    }

    private static void onDeath(LivingDeathEvent event) {
        if (event.getEntity().level().isClientSide) {
            return;
        }
        if (event.getEntity() instanceof ServerPlayer dead) {
            MissionService.onDeath(dead);
        }
        if (event.getSource().getEntity() instanceof ServerPlayer player) {
            MissionService.onKill(player, event.getEntity());
        } else if (event.getEntity().getKillCredit() instanceof ServerPlayer player) {
            MissionService.onKill(player, event.getEntity());
        }
    }

    private static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        if (player.tickCount % PLACE_CHECK_TICKS == 0) {
            MissionService.checkPlaces(player);
            /* Se paga aquí y no en medio de una acción, cuando el juego todavía está cambiando el inventario. */
            MissionService.payFinished(player);
        }
        if (player.tickCount % TRACKER_TICKS == 0) {
            if (player.isAlive()) {
                MissionService.tickTime(player, TRACKER_TICKS);
            }
            MissionTracker.update(player);
        }
        if (!BORDERS.isEmpty() && player.tickCount % BORDER_TICKS == 0) {
            drawBorder(player);
        }
    }

    private static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        BORDERS.remove(event.getEntity().getUUID());
        MissionTracker.forget(event.getEntity().getUUID());
    }

    /** Muestra solo a este jugador, durante unos segundos, hasta dónde llega un lugar. */
    public static void showBorder(ServerPlayer player, MissionPlace place) {
        BORDERS.put(player.getUUID(), new Border(place, player.tickCount + BORDER_DURATION_TICKS));
    }

    private static void drawBorder(ServerPlayer player) {
        Border border = BORDERS.get(player.getUUID());
        if (border == null) {
            return;
        }
        MissionPlace place = border.place();
        if (player.tickCount > border.untilTick() || border.untilTick() - player.tickCount > BORDER_DURATION_TICKS
                || !place.dimension().equals(player.level().dimension().location().toString())) {
            BORDERS.remove(player.getUUID());
            return;
        }
        /* Con altura el borde se hace más pequeño al subir o bajar, igual que la zona que cuenta. */
        double height = place.anyHeight() ? 0.0D : player.getY() - place.y();
        double squared = (double) place.radius() * place.radius() - height * height;
        if (squared <= 0.0D) {
            return;
        }
        double radius = Math.sqrt(squared);
        double centerX = place.x() + 0.5D;
        double centerZ = place.z() + 0.5D;
        int points = Math.max(16, (int) (2.0D * Math.PI * radius));
        for (int index = 0; index < points; index++) {
            double angle = 2.0D * Math.PI * index / points;
            double x = centerX + Math.cos(angle) * radius;
            double z = centerZ + Math.sin(angle) * radius;
            if (Math.abs(x - player.getX()) <= BORDER_VIEW && Math.abs(z - player.getZ()) <= BORDER_VIEW) {
                player.serverLevel().sendParticles(player, ParticleTypes.HAPPY_VILLAGER, true, x, player.getY() + 0.6D, z, 1, 0.0D, 0.3D, 0.0D, 0.0D);
            }
        }
    }
}

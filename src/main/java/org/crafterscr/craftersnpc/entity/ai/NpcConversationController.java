package org.crafterscr.craftersnpc.entity.ai;

import org.crafterscr.craftersnpc.conversation.NpcConversation;
import org.crafterscr.craftersnpc.dialogue.DialogueService;
import org.crafterscr.craftersnpc.entity.CnpcEntity;
import org.crafterscr.craftersnpc.friendship.FriendshipLevel;
import org.crafterscr.craftersnpc.friendship.FriendshipService;
import org.crafterscr.craftersnpc.gift.NpcGiftData;
import org.crafterscr.craftersnpc.network.CloseConversationPayload;
import org.crafterscr.craftersnpc.network.OpenConversationPayload;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Conversaciones abiertas con un NPC. Varios jugadores pueden hablarle a la
 * vez, cada uno en su propio punto. El servidor decide siempre qué se muestra.
 */
public class NpcConversationController {
    private static final double MAX_DISTANCE_SQR = 8.0D * 8.0D;
    /** Si alguien deja la ventana abierta, el NPC no se queda detenido para siempre. */
    private static final long IDLE_LIMIT_TICKS = 20L * 60L * 3L;

    private static final class Session {
        private int nodeId;
        private long lastActionTime;
    }

    private final CnpcEntity npc;
    private final Map<UUID, Session> sessions = new LinkedHashMap<>();

    public NpcConversationController(CnpcEntity npc) {
        this.npc = npc;
    }

    public boolean start(ServerPlayer player) {
        NpcConversation conversation = npc.getConversation();
        if (!conversation.isUsable()) {
            return false;
        }
        sessions.put(player.getUUID(), new Session());
        npc.getNavigation().stop();
        FriendshipService.onTalk(npc, player);
        show(player, conversation.start());
        return true;
    }

    /** Respuesta elegida por el jugador. Un índice negativo significa que cerró la ventana. */
    public void choose(ServerPlayer player, int nodeId, int optionIndex) {
        Session session = sessions.get(player.getUUID());
        if (session == null) {
            close(player);
            return;
        }
        if (optionIndex < 0) {
            end(player.getUUID());
            return;
        }

        NpcConversation conversation = npc.getConversation();
        NpcConversation.Node node = conversation.find(session.nodeId);
        if (node == null || isTooFar(player)) {
            close(player);
            return;
        }
        boolean valid = nodeId == session.nodeId && optionIndex < node.options().size()
                && isUnlocked(player, node.options().get(optionIndex));
        if (!valid) {
            show(player, node);
            return;
        }

        NpcConversation.Option option = node.options().get(optionIndex);
        NpcConversation.Node next = option.action() == NpcConversation.Action.GO_TO ? conversation.find(option.target()) : null;
        if (next == null) {
            close(player);
        } else {
            show(player, next);
        }
    }

    /** Mantiene al NPC atento mientras alguien le habla. Devuelve true si no debe seguir su ruta. */
    public boolean tick() {
        if (sessions.isEmpty()) {
            return false;
        }

        Player lookTarget = null;
        Iterator<Map.Entry<UUID, Session>> iterator = sessions.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<UUID, Session> entry = iterator.next();
            Player player = npc.level().getPlayerByUUID(entry.getKey());
            boolean idle = npc.level().getGameTime() - entry.getValue().lastActionTime > IDLE_LIMIT_TICKS;
            if (player == null || !player.isAlive() || isTooFar(player) || idle) {
                iterator.remove();
                sendClose(player);
            } else if (lookTarget == null) {
                lookTarget = player;
            }
        }

        if (lookTarget == null) {
            npc.reengageRouteNavigation();
            return false;
        }
        npc.getNavigation().stop();
        npc.getLookControl().setLookAt(lookTarget, 30.0F, 30.0F);
        return true;
    }

    /** Cierra todas las ventanas, por ejemplo si golpean al NPC o lo eliminan. */
    public void endAll() {
        for (UUID playerUuid : List.copyOf(sessions.keySet())) {
            sessions.remove(playerUuid);
            sendClose(npc.level().getPlayerByUUID(playerUuid));
        }
    }

    private void show(ServerPlayer player, NpcConversation.Node node) {
        Session session = sessions.get(player.getUUID());
        session.nodeId = node.id();
        session.lastActionTime = npc.level().getGameTime();

        List<OpenConversationPayload.Choice> choices = node.options().stream().map(option -> {
            /* El texto de una respuesta bloqueada no se envía: así sigue siendo un secreto. */
            boolean unlocked = isUnlocked(player, option);
            String text = unlocked ? DialogueService.resolvePlaceholders(option.text(), player) : "Necesitas ser: " + option.minLevel().displayName();
            return new OpenConversationPayload.Choice(text, unlocked);
        }).toList();

        NpcGiftData friendship = npc.getGiftData();
        int points = npc.social().findPlayerMemory(player.getUUID()).map(memory -> memory.friendshipPoints()).orElse(0);
        int level = friendship.levelFor(points).ordinal();
        int nextThreshold = level < FriendshipLevel.REACHABLE ? friendship.threshold(level + 1) : 0;
        PacketDistributor.sendToPlayer(player, new OpenConversationPayload(npc.getId(), npc.getName().getString(), node.id(),
                DialogueService.resolvePlaceholders(node.text(), player), choices,
                friendship.isEnabled() ? level : -1, points, nextThreshold));
    }

    private boolean isUnlocked(ServerPlayer player, NpcConversation.Option option) {
        return FriendshipService.levelOf(npc, player).ordinal() >= option.minLevel().ordinal();
    }

    private boolean isTooFar(Player player) {
        return player.distanceToSqr(npc) > MAX_DISTANCE_SQR;
    }

    private void close(ServerPlayer player) {
        end(player.getUUID());
        sendClose(player);
    }

    private void end(UUID playerUuid) {
        if (sessions.remove(playerUuid) != null && sessions.isEmpty()) {
            npc.reengageRouteNavigation();
        }
    }

    private static void sendClose(Player player) {
        if (player instanceof ServerPlayer serverPlayer) {
            PacketDistributor.sendToPlayer(serverPlayer, new CloseConversationPayload());
        }
    }
}

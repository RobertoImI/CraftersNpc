package org.crafterscr.craftersnpc.entity.ai;

import org.crafterscr.craftersnpc.conversation.NpcConversation;
import org.crafterscr.craftersnpc.dialogue.DialogueService;
import org.crafterscr.craftersnpc.entity.CnpcEntity;
import org.crafterscr.craftersnpc.friendship.FriendshipLevel;
import org.crafterscr.craftersnpc.friendship.FriendshipService;
import org.crafterscr.craftersnpc.gift.NpcGiftData;
import org.crafterscr.craftersnpc.network.CloseConversationPayload;
import org.crafterscr.craftersnpc.network.OpenConversationPayload;
import org.crafterscr.craftersnpc.network.OpenShopPayload;
import org.crafterscr.craftersnpc.network.ShopActionPayload;
import org.crafterscr.craftersnpc.shop.ShopOffer;
import org.crafterscr.craftersnpc.shop.ShopService;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Conversaciones y tiendas abiertas con un NPC. Varios jugadores pueden hablarle a la
 * vez, cada uno en su propio punto. El servidor decide siempre qué se muestra.
 */
public class NpcConversationController {
    private static final double MAX_DISTANCE_SQR = 8.0D * 8.0D;
    /** Si alguien deja la ventana abierta, el NPC no se queda detenido para siempre. */
    private static final long IDLE_LIMIT_TICKS = 20L * 60L * 5L;
    private static final long SHOP_REFRESH_TICKS = 20L;
    private static final int NO_NODE = 0;

    private static final class Session {
        private int nodeId;
        private long lastActionTime;
        /** Productos que ve en la tienda, o null si está conversando. */
        private CompoundTag visibleOffers;
    }

    private final CnpcEntity npc;
    private final Map<UUID, Session> sessions = new LinkedHashMap<>();

    public NpcConversationController(CnpcEntity npc) {
        this.npc = npc;
    }

    /** Abre la conversación o, si el NPC no tiene, directamente su tienda. */
    public boolean start(ServerPlayer player) {
        NpcConversation conversation = npc.getConversation();
        if (!conversation.isUsable() && !npc.getShop().isOpen()) {
            return false;
        }
        sessions.put(player.getUUID(), new Session());
        npc.getNavigation().stop();
        FriendshipService.onTalk(npc, player);
        if (conversation.isUsable()) {
            show(player, conversation.start());
        } else {
            showShop(player, true, "");
        }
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
                && isAvailable(player, node.options().get(optionIndex));
        if (!valid) {
            show(player, node);
            return;
        }

        NpcConversation.Option option = node.options().get(optionIndex);
        if (option.action() == NpcConversation.Action.SHOP) {
            showShop(player, true, "");
            return;
        }
        NpcConversation.Node next = option.action() == NpcConversation.Action.GO_TO ? conversation.find(option.target()) : null;
        if (next == null) {
            close(player);
        } else {
            show(player, next);
        }
    }

    public void shopAction(ServerPlayer player, ShopActionPayload action) {
        Session session = sessions.get(player.getUUID());
        if (session == null) {
            close(player);
            return;
        }
        if (action.action() == ShopActionPayload.LEAVE) {
            end(player.getUUID());
            return;
        }
        if (session.visibleOffers == null || isTooFar(player)) {
            close(player);
            return;
        }
        if (action.action() == ShopActionPayload.BACK) {
            NpcConversation.Node node = npc.getConversation().find(session.nodeId);
            if (node == null) {
                close(player);
            } else {
                show(player, node);
            }
            return;
        }
        ShopService.Result result = ShopService.buy(npc, player, action.productId(), action.lots(), action.signature());
        showShop(player, result.success(), result.message());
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
                continue;
            }
            refreshShop((ServerPlayer) player, entry.getValue());
            if (lookTarget == null) {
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
        session.visibleOffers = null;
        session.lastActionTime = npc.level().getGameTime();

        List<OpenConversationPayload.Choice> choices = node.options().stream().map(option -> {
            /* El texto de una respuesta bloqueada no se envía: así sigue siendo un secreto. */
            if (!isUnlocked(player, option)) {
                return new OpenConversationPayload.Choice("Necesitas ser: " + option.minLevel().displayName(), false);
            }
            boolean available = isAvailable(player, option);
            String text = DialogueService.resolvePlaceholders(option.text(), player) + (available ? "" : " (cerrada)");
            return new OpenConversationPayload.Choice(text, available);
        }).toList();

        NpcGiftData friendship = npc.getGiftData();
        int points = npc.social().findPlayerMemory(player.getUUID()).map(memory -> memory.friendshipPoints()).orElse(0);
        int level = friendship.levelFor(points).ordinal();
        int nextThreshold = level < FriendshipLevel.REACHABLE ? friendship.threshold(level + 1) : 0;
        PacketDistributor.sendToPlayer(player, new OpenConversationPayload(npc.getId(), npc.getName().getString(), node.id(),
                DialogueService.resolvePlaceholders(node.text(), player), choices,
                friendship.isEnabled() ? level : -1, points, nextThreshold));
    }

    private void showShop(ServerPlayer player, boolean success, String message) {
        Session session = sessions.get(player.getUUID());
        session.lastActionTime = npc.level().getGameTime();
        session.visibleOffers = currentOffers(player);
        PacketDistributor.sendToPlayer(player, new OpenShopPayload(npc.getId(), npc.getName().getString(), session.nodeId != NO_NODE,
                success, message, System.currentTimeMillis(), session.visibleOffers));
    }

    /** Actualiza la tienda abierta si otro jugador compró, se repuso algo o terminó una oferta. */
    private void refreshShop(ServerPlayer player, Session session) {
        if (session.visibleOffers == null || npc.level().getGameTime() % SHOP_REFRESH_TICKS != 0L) {
            return;
        }
        CompoundTag offers = currentOffers(player);
        if (!offers.equals(session.visibleOffers)) {
            session.visibleOffers = offers;
            PacketDistributor.sendToPlayer(player, new OpenShopPayload(npc.getId(), npc.getName().getString(), session.nodeId != NO_NODE,
                    true, "", System.currentTimeMillis(), offers));
        }
    }

    private CompoundTag currentOffers(ServerPlayer player) {
        List<ShopOffer> offers = npc.getShop().isEnabled()
                ? npc.getShop().offers(player.getUUID(), System.currentTimeMillis(), npc.registryAccess())
                : List.of();
        return ShopOffer.saveAll(offers, npc.registryAccess());
    }

    private boolean isAvailable(ServerPlayer player, NpcConversation.Option option) {
        return isUnlocked(player, option) && (option.action() != NpcConversation.Action.SHOP || npc.getShop().isOpen());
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

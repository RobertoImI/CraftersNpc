package org.crafterscr.craftersnpc.entity.ai;

import org.crafterscr.craftersnpc.conversation.NpcConversation;
import org.crafterscr.craftersnpc.dialogue.DialogueService;
import org.crafterscr.craftersnpc.entity.CnpcEntity;
import org.crafterscr.craftersnpc.friendship.FriendshipLevel;
import org.crafterscr.craftersnpc.friendship.FriendshipService;
import org.crafterscr.craftersnpc.gift.NpcGiftData;
import org.crafterscr.craftersnpc.mission.MissionCard;
import org.crafterscr.craftersnpc.mission.MissionService;
import org.crafterscr.craftersnpc.mission.PlayerMissions;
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

import java.util.ArrayList;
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
        /** Diálogo en el que está. Negativo si es una página de misiones. */
        private int nodeId;
        private long lastActionTime;
        /** Productos que ve en la tienda, o null si está conversando. */
        private CompoundTag visibleOffers;
        /** Respuestas que ve: primero las del diálogo y luego las de misiones. */
        private List<NpcConversation.Option> options = List.of();
        private List<NpcMissionDialogue.Reply> replies = List.of();
        private OpenConversationPayload shown;
    }

    private final CnpcEntity npc;
    private final NpcMissionDialogue missions;
    private final Map<UUID, Session> sessions = new LinkedHashMap<>();
    private int lastPageId;

    public NpcConversationController(CnpcEntity npc) {
        this.npc = npc;
        this.missions = new NpcMissionDialogue(npc, this);
    }

    /** Si hablarle abre una ventana en lugar de su frase sobre la cabeza. */
    public boolean hasWindowFor(ServerPlayer player) {
        return npc.getConversation().isUsable() || npc.getShop().isOpen() || missions.hasSomethingFor(player);
    }

    /** Si algún jugador tiene abierta su ventana. */
    public boolean isBusy() {
        return !sessions.isEmpty();
    }

    /** Abre la conversación o, si el NPC no tiene, sus misiones o su tienda. */
    public boolean start(ServerPlayer player) {
        if (!hasWindowFor(player)) {
            return false;
        }
        sessions.put(player.getUUID(), new Session());
        npc.getNavigation().stop();
        FriendshipService.onTalk(npc, player);
        showStart(player);
        return true;
    }

    void showStart(ServerPlayer player) {
        if (npc.getConversation().isUsable()) {
            show(player, npc.getConversation().start());
        } else if (missions.hasSomethingFor(player)) {
            missions.showStart(player);
        } else if (npc.getShop().isOpen()) {
            showShop(player, true, "");
        } else {
            close(player);
        }
    }

    /** Vuelve al inicio, o cierra si el NPC no tiene nada más de qué hablar. */
    void showStartOrClose(ServerPlayer player) {
        if (missions.canGoBack(player)) {
            showStart(player);
        } else {
            close(player);
        }
    }

    void openShop(ServerPlayer player) {
        if (npc.getShop().isOpen()) {
            showShop(player, true, "");
        } else {
            showStart(player);
        }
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
        boolean missionPage = session.nodeId < NO_NODE;
        if (node == null && !missionPage || isTooFar(player)) {
            close(player);
            return;
        }
        int replyIndex = optionIndex - session.options.size();
        if (nodeId == session.nodeId && replyIndex >= 0 && replyIndex < session.replies.size() && session.replies.get(replyIndex).enabled()) {
            session.replies.get(replyIndex).onChoose().accept(player);
            return;
        }
        if (missionPage) {
            session.lastActionTime = npc.level().getGameTime();
            PacketDistributor.sendToPlayer(player, session.shown);
            return;
        }
        NpcConversation.Option option = optionIndex < session.options.size() ? session.options.get(optionIndex) : null;
        boolean valid = nodeId == session.nodeId && option != null && node.options().contains(option)
                && isVisible(player, option) && isAvailable(player, option);
        if (!valid) {
            show(player, node);
            return;
        }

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
            if (session.nodeId < NO_NODE) {
                showStart(player);
                return;
            }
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
        session.options = node.options().stream().filter(option -> isVisible(player, option)).toList();
        session.replies = node == npc.getConversation().start() ? missions.inlineReplies(player) : List.of();

        List<OpenConversationPayload.Choice> choices = new ArrayList<>(session.options.stream().map(option -> {
            /* El texto de una respuesta bloqueada no se envía: así sigue siendo un secreto. */
            if (!isUnlocked(player, option)) {
                return new OpenConversationPayload.Choice("Necesitas ser: " + option.minLevel().displayName(), false, false);
            }
            boolean available = isAvailable(player, option);
            String text = DialogueService.resolvePlaceholders(option.text(), player) + (available ? "" : " (cerrada)");
            return new OpenConversationPayload.Choice(text, available, false);
        }).toList());
        send(player, session, node.text(), choices, null);
    }

    /** Muestra una página de misiones, que no pertenece a la conversación configurada. */
    void showPage(ServerPlayer player, String text, List<NpcMissionDialogue.Reply> replies, MissionCard card) {
        Session session = sessions.get(player.getUUID());
        if (session == null) {
            return;
        }
        session.nodeId = --lastPageId;
        session.options = List.of();
        session.replies = replies;
        send(player, session, text, new ArrayList<>(), card);
    }

    private void send(ServerPlayer player, Session session, String text, List<OpenConversationPayload.Choice> choices, MissionCard card) {
        session.visibleOffers = null;
        session.lastActionTime = npc.level().getGameTime();
        session.replies.forEach(reply -> choices.add(new OpenConversationPayload.Choice(DialogueService.resolvePlaceholders(reply.text(), player), reply.enabled(), reply.mission())));

        NpcGiftData friendship = npc.getGiftData();
        int points = npc.social().findPlayerMemory(player.getUUID()).map(memory -> memory.friendshipPoints()).orElse(0);
        int level = friendship.levelFor(points).ordinal();
        int nextThreshold = level < FriendshipLevel.REACHABLE ? friendship.threshold(level + 1) : 0;
        session.shown = new OpenConversationPayload(npc.getId(), npc.getName().getString(), session.nodeId,
                DialogueService.resolvePlaceholders(text, player), choices,
                friendship.isEnabled() ? level : -1, points, nextThreshold,
                card == null ? new CompoundTag() : card.save(npc.registryAccess()));
        PacketDistributor.sendToPlayer(player, session.shown);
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

    /** Una respuesta que depende de una misión no aparece hasta que toca. */
    private boolean isVisible(ServerPlayer player, NpcConversation.Option option) {
        if (option.missionCondition() == NpcConversation.MissionCondition.NONE) {
            return true;
        }
        PlayerMissions progress = MissionService.missionsOf(player);
        return switch (option.missionCondition()) {
            case ACTIVE -> progress.isActive(option.missionId());
            case COMPLETED -> progress.isCompleted(option.missionId());
            default -> !progress.isCompleted(option.missionId());
        };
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

    void close(ServerPlayer player) {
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

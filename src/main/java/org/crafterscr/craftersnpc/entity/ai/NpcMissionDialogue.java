package org.crafterscr.craftersnpc.entity.ai;

import org.crafterscr.craftersnpc.entity.CnpcEntity;
import org.crafterscr.craftersnpc.mission.Mission;
import org.crafterscr.craftersnpc.mission.MissionCard;
import org.crafterscr.craftersnpc.mission.MissionObjective;
import org.crafterscr.craftersnpc.mission.MissionService;
import org.crafterscr.craftersnpc.mission.MissionStorage;
import org.crafterscr.craftersnpc.mission.PlayerMissions.Progress;

import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * Lo que un NPC dice sobre sus misiones: ofrecerlas, recordarlas, recibir encargos y
 * dar premios. Las respuestas aparecen solas, sin tener que crear una conversación.
 */
class NpcMissionDialogue {
    /** Respuestas de misión que caben junto a las de la conversación; si hay más, van en su propia lista. */
    private static final int MAX_INLINE = 2;
    private static final int LIST_PAGE = 5;

    /**
     * Respuesta que solo existe mientras se muestra.
     *
     * @param mission se destaca en la ventana porque trata de una misión
     */
    record Reply(String text, boolean enabled, boolean mission, Consumer<ServerPlayer> onChoose) {
    }

    private final CnpcEntity npc;
    private final NpcConversationController conversations;

    NpcMissionDialogue(CnpcEntity npc, NpcConversationController conversations) {
        this.npc = npc;
        this.conversations = conversations;
    }

    boolean hasSomethingFor(ServerPlayer player) {
        return !MissionService.activeWith(npc, player).isEmpty() || !MissionService.offers(npc, player).isEmpty();
    }

    /** Primero lo que se puede avanzar o cobrar, luego lo nuevo y al final los recordatorios. */
    private List<Reply> replies(ServerPlayer player) {
        List<Reply> ready = new ArrayList<>();
        List<Reply> reminders = new ArrayList<>();
        for (Mission mission : MissionService.activeWith(npc, player)) {
            boolean canAdvance = MissionService.canAdvance(npc, player, mission);
            Reply reply = new Reply("Misión: " + mission.name(), true, true,
                    chooser -> showMission(chooser, mission.id()));
            (canAdvance ? ready : reminders).add(reply);
        }
        for (Mission mission : MissionService.offers(npc, player)) {
            ready.add(new Reply("Misión: " + mission.name(), true, true, chooser -> showMission(chooser, mission.id())));
        }
        ready.addAll(reminders);
        return ready;
    }

    /** Respuestas que se añaden al inicio de la conversación normal del NPC. */
    List<Reply> inlineReplies(ServerPlayer player) {
        List<Reply> replies = replies(player);
        return replies.size() <= MAX_INLINE ? replies
                : List.of(new Reply("Hablar de misiones (" + replies.size() + ")", true, true, chooser -> showList(chooser, 0)));
    }

    /** Punto de partida si el NPC no tiene conversación. */
    void showStart(ServerPlayer player) {
        List<Reply> replies = replies(player);
        if (replies.size() == 1 && !npc.getShop().isOpen()) {
            replies.get(0).onChoose().accept(player);
        } else {
            showList(player, 0);
        }
    }

    private void showList(ServerPlayer player, int from) {
        List<Reply> all = replies(player);
        List<Reply> page = new ArrayList<>(all.subList(Math.min(from, all.size()), Math.min(from + LIST_PAGE, all.size())));
        if (from + LIST_PAGE < all.size()) {
            page.add(new Reply("Ver más", true, false, chooser -> showList(chooser, from + LIST_PAGE)));
        }
        if (!npc.getConversation().isUsable() && npc.getShop().isOpen()) {
            page.add(new Reply("Ver la tienda", true, false, conversations::openShop));
        }
        page.add(npc.getConversation().isUsable() ? leave(player) : goodbye());
        conversations.showPage(player, "Hola, @player. ¿Qué necesitas?", page, null);
    }

    private void showMission(ServerPlayer player, int missionId) {
        Mission mission = MissionStorage.get(player.getServer()).mission(missionId);
        if (mission != null && MissionService.missionsOf(player).isActive(missionId)) {
            showActive(player, mission);
        } else if (mission != null && MissionService.offers(npc, player).contains(mission)) {
            showOffer(player, mission);
        } else {
            conversations.showStart(player);
        }
    }

    private void showOffer(ServerPlayer player, Mission mission) {
        conversations.showPage(player, mission.textOrAutomatic(Mission.Text.OFFER), List.of(
                new Reply("Acepto", true, true, chooser -> accept(chooser, mission.id())),
                new Reply("Ahora no", true, false, conversations::showStartOrClose)
        ), MissionService.card(player, mission, MissionCard.State.OFFERED));
    }

    private void accept(ServerPlayer player, int missionId) {
        Mission mission = MissionStorage.get(player.getServer()).mission(missionId);
        MissionService.AcceptResult result = mission == null ? MissionService.AcceptResult.UNAVAILABLE : MissionService.accept(npc, player, mission);
        switch (result) {
            case ACCEPTED -> conversations.showPage(player, mission.textOrAutomatic(Mission.Text.ACCEPT), List.of(leave(player)),
                    MissionService.card(player, mission, MissionCard.State.ACTIVE));
            case TOO_MANY -> conversations.showPage(player, "Ya tienes demasiadas misiones en curso. Termina o abandona alguna y vuelve a verme.",
                    List.of(leave(player)), null);
            case UNAVAILABLE -> conversations.showPage(player, "Ya no necesito ayuda con eso, pero gracias.", List.of(leave(player)), null);
        }
    }

    private void showActive(ServerPlayer player, Mission mission) {
        List<Reply> replies = new ArrayList<>();
        boolean claim = MissionService.canClaim(npc, player, mission);
        if (claim) {
            replies.add(new Reply("Ya terminé", true, true, chooser -> claim(chooser, mission.id())));
        }
        boolean deliveryShown = false;
        List<MissionObjective> pending = pending(player, mission);
        for (MissionObjective objective : pending) {
            /* Una sola respuesta para todos los objetos, porque se entregan juntos. */
            boolean delivery = objective.type() == MissionObjective.Type.DELIVER;
            if (delivery && deliveryShown) {
                continue;
            }
            deliveryShown |= delivery;
            boolean possible = MissionService.canFulfil(player, mission, objective);
            replies.add(new Reply(possible ? playerText(mission, objective) : missingText(objective), possible, true,
                    chooser -> fulfil(chooser, mission.id(), objective.id())));
        }
        boolean giver = MissionService.isNpc(npc, mission.giverId());
        if (giver && !MissionService.lostPackages(player, mission).isEmpty()) {
            replies.add(new Reply("Perdí lo que me diste", true, true, chooser -> replacePackages(chooser, mission.id())));
        }
        replies.add(leave(player));

        String text = claim ? "¿Cómo te fue, @player?"
                : giver ? mission.textOrAutomatic(Mission.Text.REMINDER)
                : "¿Sí, @player? ¿Me buscabas?";
        conversations.showPage(player, text, replies, MissionService.card(player, mission, claim ? MissionCard.State.READY : MissionCard.State.ACTIVE));
    }

    private List<MissionObjective> pending(ServerPlayer player, Mission mission) {
        Progress progress = MissionService.missionsOf(player).progress(mission.id());
        return progress == null ? List.of() : MissionService.objectivesWith(npc, mission, progress);
    }

    /** Si varios objetos se entregan juntos, vale el texto que se haya escrito en cualquiera de ellos. */
    private static String written(Mission mission, MissionObjective objective, Function<MissionObjective, String> text) {
        if (objective.type() != MissionObjective.Type.DELIVER) {
            return text.apply(objective);
        }
        return mission.deliveryGroup(objective).stream().map(text).filter(value -> !value.isBlank()).findFirst().orElse("");
    }

    private static String playerText(Mission mission, MissionObjective objective) {
        String written = written(mission, objective, MissionObjective::playerText);
        if (!written.isBlank()) {
            return written;
        }
        return switch (objective.type()) {
            case DELIVER -> "Aquí tienes lo que pediste";
            case CARRY -> "Traigo algo para ti";
            default -> "Me pidieron que hablara contigo";
        };
    }

    private static String missingText(MissionObjective objective) {
        return objective.type() == MissionObjective.Type.CARRY ? "No llevas encima lo que tienes que darle" : "Aún no tienes todo lo que pide";
    }

    private void fulfil(ServerPlayer player, int missionId, int objectiveId) {
        Mission mission = MissionStorage.get(player.getServer()).mission(missionId);
        MissionObjective objective = mission == null ? null : mission.findObjective(objectiveId);
        if (objective == null || !MissionService.fulfil(npc, player, mission, objective)) {
            showMission(player, missionId);
            return;
        }
        String npcText = written(mission, objective, MissionObjective::npcText);
        if (MissionService.canClaim(npc, player, mission)) {
            finish(player, mission, npcText);
        } else {
            conversations.showPage(player, npcText.isBlank() ? "¡Muchas gracias, @player!" : npcText, List.of(leave(player)),
                    MissionService.card(player, mission, MissionCard.State.ACTIVE));
        }
    }

    private void claim(ServerPlayer player, int missionId) {
        Mission mission = MissionStorage.get(player.getServer()).mission(missionId);
        if (mission == null || !MissionService.canClaim(npc, player, mission)) {
            showMission(player, missionId);
        } else {
            finish(player, mission, "");
        }
    }

    /** Al dar la recompensa manda el texto "Al terminarla"; si no se escribió, lo que contesta el último NPC. */
    private void finish(ServerPlayer player, Mission mission, String npcText) {
        String text = mission.text(Mission.Text.FINISH).isBlank() && !npcText.isBlank() ? npcText : mission.textOrAutomatic(Mission.Text.FINISH);
        MissionService.claim(npc, player, mission);
        /* Si la siguiente parte de la historia la da este mismo NPC, se ofrece aquí mismo. */
        List<Reply> replies = new ArrayList<>();
        for (Mission next : MissionService.offers(npc, player)) {
            if (next.rules().requiredMission() == mission.id() && replies.size() < MAX_INLINE) {
                replies.add(new Reply("Misión: " + next.name(), true, true, chooser -> showMission(chooser, next.id())));
            }
        }
        replies.add(leave(player));
        conversations.showPage(player, text, replies, MissionService.card(player, mission, MissionCard.State.COMPLETED));
    }

    private void replacePackages(ServerPlayer player, int missionId) {
        Mission mission = MissionStorage.get(player.getServer()).mission(missionId);
        if (mission != null && MissionService.isNpc(npc, mission.giverId())) {
            MissionService.replacePackages(player, mission);
            conversations.showPage(player, "No pasa nada, aquí tienes otro. ¡Cuídalo bien!", List.of(leave(player)), null);
        } else {
            showMission(player, missionId);
        }
    }

    /** Si hay una conversación o un menú al que volver, y no solo esta misión. */
    boolean canGoBack(ServerPlayer player) {
        return npc.getConversation().isUsable() || npc.getShop().isOpen() || replies(player).size() > 1;
    }

    private Reply leave(ServerPlayer player) {
        return canGoBack(player) ? new Reply("Volver", true, false, conversations::showStart) : goodbye();
    }

    private Reply goodbye() {
        return new Reply("Adiós", true, false, conversations::close);
    }
}

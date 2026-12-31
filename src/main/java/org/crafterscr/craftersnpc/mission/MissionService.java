package org.crafterscr.craftersnpc.mission;

import org.crafterscr.craftersnpc.Config;
import org.crafterscr.craftersnpc.dialogue.DialogueService;
import org.crafterscr.craftersnpc.entity.CnpcEntity;
import org.crafterscr.craftersnpc.entity.NpcRegistry;
import org.crafterscr.craftersnpc.friendship.FriendshipLevel;
import org.crafterscr.craftersnpc.friendship.FriendshipService;
import org.crafterscr.craftersnpc.gift.NpcGiftData;
import org.crafterscr.craftersnpc.mission.PlayerMissions.Progress;
import org.crafterscr.craftersnpc.storage.NpcIdStorage;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.ItemStack;

import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiPredicate;

/** Reglas de las misiones. Todo se decide en el servidor y se vuelve a comprobar en cada acción. */
public final class MissionService {
    public enum AcceptResult {
        ACCEPTED, TOO_MANY, UNAVAILABLE
    }

    private MissionService() {
    }

    // ---- Consultas ----

    /** Lo que impide ofrecer una misión, contando NPCs y lugares borrados. Vacío si está lista. */
    public static String problem(MinecraftServer server, Mission mission) {
        String problem = mission.problem();
        if (!problem.isEmpty()) {
            return problem;
        }
        if (NpcIdStorage.get(server).ownerOf(mission.giverId()) == null) {
            return "Ya no existe el NPC que la da (" + mission.giverId() + ").";
        }
        MissionStorage storage = MissionStorage.get(server);
        String chain = chainProblem(storage, mission);
        if (!chain.isEmpty()) {
            return chain;
        }
        for (int index = 0; index < mission.objectives().size(); index++) {
            MissionObjective objective = mission.objectives().get(index);
            if (objective.type().usesNpc() && NpcIdStorage.get(server).ownerOf(objective.npcId()) == null) {
                return "Objetivo " + (index + 1) + ": ya no existe el NPC " + objective.npcId() + ".";
            }
            if (usesPlace(objective) && storage.place(objective.placeId()) == null) {
                return "Objetivo " + (index + 1) + ": ya no existe ese lugar.";
            }
        }
        return "";
    }

    /** Una cadena que apunta a una misión borrada, o que da la vuelta, nunca se podría empezar. */
    private static String chainProblem(MissionStorage storage, Mission mission) {
        Set<Integer> visited = new HashSet<>();
        for (Mission current = mission; current.rules().requiredMission() != 0; ) {
            if (!visited.add(current.id())) {
                return "Reglas: hay misiones que se piden una a la otra.";
            }
            Mission previous = storage.mission(current.rules().requiredMission());
            if (previous == null) {
                return current == mission ? "Reglas: ya no existe la misión que va antes." : "";
            }
            current = previous;
        }
        return "";
    }

    private static boolean usesPlace(MissionObjective objective) {
        return objective.type() == MissionObjective.Type.GO || objective.type() == MissionObjective.Type.KILL && objective.placeId() != 0;
    }

    public static PlayerMissions missionsOf(ServerPlayer player) {
        return MissionProgressStorage.get(player.getServer()).of(player.getUUID());
    }

    /** Misiones que este NPC puede ofrecerle ahora al jugador. */
    public static List<Mission> offers(CnpcEntity npc, ServerPlayer player) {
        PlayerMissions missions = missionsOf(player);
        List<Mission> offers = new ArrayList<>();
        for (Mission mission : MissionStorage.get(player.getServer()).missions()) {
            if (isNpc(npc, mission.giverId()) && canStart(npc, player, missions, mission) && problem(player.getServer(), mission).isEmpty()) {
                offers.add(mission);
            }
        }
        return offers;
    }

    /** Si las reglas permiten que el jugador la empiece ahora. No mira si está bien configurada. */
    static boolean canStart(CnpcEntity giver, ServerPlayer player, PlayerMissions missions, Mission mission) {
        MissionRules rules = mission.rules();
        return mission.isEnabled() && !missions.isActive(mission.id()) && waitSeconds(missions, mission) == 0
                && (rules.requiredMission() == 0 || missions.isCompleted(rules.requiredMission()))
                && hasLevel(giver, player, rules.requiredLevel());
    }

    /** Si el NPC no usa amistad no se exige ningún nivel, igual que en las conversaciones. */
    private static boolean hasLevel(CnpcEntity giver, ServerPlayer player, FriendshipLevel required) {
        NpcGiftData friendship = giver.getGiftData();
        if (!friendship.isEnabled() || required == FriendshipLevel.STRANGER) {
            return true;
        }
        int points = giver.social().findPlayerMemory(player.getUUID()).map(memory -> memory.friendshipPoints()).orElse(0);
        return friendship.levelFor(points).ordinal() >= required.ordinal();
    }

    /** Segundos para poder hacerla otra vez: 0 si ya se puede y -1 si no se repite. */
    private static long waitSeconds(PlayerMissions missions, Mission mission) {
        if (!missions.isCompleted(mission.id())) {
            return 0L;
        }
        long availableAt = mission.rules().availableAt(missions.completedAt(mission.id()), ZoneId.systemDefault());
        return availableAt == MissionRules.NEVER ? -1L : Math.max(0L, (availableAt - System.currentTimeMillis() + 999L) / 1000L);
    }

    /** Misiones en curso en las que este NPC tiene algo que ver ahora mismo. */
    public static List<Mission> activeWith(CnpcEntity npc, ServerPlayer player) {
        List<Mission> result = new ArrayList<>();
        for (Progress progress : missionsOf(player).active()) {
            Mission mission = MissionStorage.get(player.getServer()).mission(progress.missionId());
            if (mission != null && (isNpc(npc, mission.giverId()) || !objectivesWith(npc, mission, progress).isEmpty() || canClaim(npc, player, mission))) {
                result.add(mission);
            }
        }
        return result;
    }

    /** Objetivos del paso actual que se cumplen hablando con este NPC. */
    public static List<MissionObjective> objectivesWith(CnpcEntity npc, Mission mission, Progress progress) {
        return progress.currentObjectives(mission).stream()
                .filter(objective -> objective.type().usesNpc() && isNpc(npc, objective.npcId()) && !progress.isDone(objective))
                .toList();
    }

    public static boolean isNpc(CnpcEntity npc, String npcId) {
        return !npcId.isBlank() && npc.getNpcId().equalsIgnoreCase(npcId);
    }

    public static boolean canClaim(CnpcEntity npc, ServerPlayer player, Mission mission) {
        Progress progress = missionsOf(player).progress(mission.id());
        return progress != null && isNpc(npc, mission.closerId()) && !mission.objectives().isEmpty()
                && progress.currentStep(mission) == mission.steps().size();
    }

    /** Si al hablarle ahora puede entregarle algo, avanzar o cobrar. */
    public static boolean canAdvance(CnpcEntity npc, ServerPlayer player, Mission mission) {
        Progress progress = missionsOf(player).progress(mission.id());
        return progress != null && (canClaim(npc, player, mission)
                || objectivesWith(npc, mission, progress).stream().anyMatch(objective -> canFulfil(player, mission, objective)));
    }

    /** Si el jugador tiene encima algo para avanzar este objetivo. */
    public static boolean canFulfil(ServerPlayer player, Mission mission, MissionObjective objective) {
        return switch (objective.type()) {
            case TALK -> true;
            case DELIVER -> hasWholeDelivery(player, mission, objective);
            case CARRY -> MissionPackage.has(player, mission.id(), objective.id());
            case GO, KILL -> false;
        };
    }

    /** Paquetes del paso actual que ya se entregaron pero el jugador no lleva encima. */
    public static List<MissionObjective> lostPackages(ServerPlayer player, Mission mission) {
        Progress progress = missionsOf(player).progress(mission.id());
        if (progress == null) {
            return List.of();
        }
        return progress.currentObjectives(mission).stream()
                .filter(objective -> objective.type() == MissionObjective.Type.CARRY && !progress.isDone(objective)
                        && progress.wasPackageGiven(objective) && !MissionPackage.has(player, mission.id(), objective.id()))
                .toList();
    }

    /** Lo que falta entregarle a la vez al mismo NPC. */
    private static List<MissionObjective> pendingDelivery(Mission mission, Progress progress, MissionObjective objective) {
        return mission.deliveryGroup(objective).stream().filter(other -> !progress.isDone(other)).toList();
    }

    /** Solo se puede entregar todo junto, nunca una parte. */
    private static boolean hasWholeDelivery(ServerPlayer player, Mission mission, MissionObjective objective) {
        Progress progress = missionsOf(player).progress(mission.id());
        if (progress == null) {
            return false;
        }
        List<MissionObjective> pending = pendingDelivery(mission, progress, objective);
        Map<MissionObjective, Integer> carried = carriedFor(player, progress, pending, false);
        return !pending.isEmpty() && pending.stream().allMatch(other -> progress.count(other) + carried.get(other) >= other.required());
    }

    /**
     * Reparte lo que el jugador lleva encima entre varios objetivos, sin contar dos veces
     * el mismo objeto. Lo más concreto elige primero: un tronco de roble antes que "cualquier tronco".
     *
     * @param progress null si todavía no aceptó la misión
     * @param take si además se lo quita del inventario
     */
    private static Map<MissionObjective, Integer> carriedFor(ServerPlayer player, Progress progress, List<MissionObjective> objectives, boolean take) {
        List<ItemStack> slots = player.getInventory().items;
        int[] left = slots.stream().mapToInt(ItemStack::getCount).toArray();
        Map<MissionObjective, Integer> carried = new HashMap<>();
        List<MissionObjective> ordered = objectives.stream().sorted(Comparator.comparingInt(objective -> objective.item().breadth())).toList();
        for (MissionObjective objective : ordered) {
            int missing = objective.required() - (progress == null ? 0 : progress.count(objective));
            int found = 0;
            for (int slot = 0; slot < left.length && found < missing; slot++) {
                if (left[slot] > 0 && objective.item().matches(slots.get(slot))) {
                    int part = Math.min(left[slot], missing - found);
                    left[slot] -= part;
                    found += part;
                }
            }
            carried.put(objective, found);
        }
        if (take) {
            for (int slot = 0; slot < left.length; slot++) {
                ItemStack stack = slots.get(slot);
                if (!stack.isEmpty() && left[slot] < stack.getCount()) {
                    stack.shrink(stack.getCount() - left[slot]);
                }
            }
            player.getInventory().setChanged();
            player.inventoryMenu.broadcastChanges();
        }
        return carried;
    }

    public static MissionCard card(ServerPlayer player, Mission mission, MissionCard.State state) {
        MinecraftServer server = player.getServer();
        MissionStorage storage = MissionStorage.get(server);
        Progress progress = missionsOf(player).progress(mission.id());
        List<List<MissionObjective>> steps = mission.steps();
        int step = progress == null ? 0 : progress.currentStep(mission);
        List<MissionCard.Goal> goals = new ArrayList<>();
        if (step < steps.size() && state != MissionCard.State.COMPLETED) {
            Map<MissionObjective, Integer> counts = visibleCounts(player, progress, steps.get(step));
            for (MissionObjective objective : steps.get(step)) {
                objective.setNpc(objective.npcId(), npcName(server, objective.npcId(), objective.npcName()));
                goals.add(new MissionCard.Goal(objective, counts.get(objective), storage.placeName(objective.placeId()),
                        progress != null && progress.isDone(objective)));
            }
        }
        return new MissionCard(mission.id(), mission.name(), mission.icon(), state,
                DialogueService.resolvePlaceholders(mission.journalText(), player),
                npcName(server, mission.giverId(), mission.giverName()), npcName(server, mission.closerId(), mission.closerName()),
                Math.min(step + 1, steps.size()), steps.size(), goals, mission.rewards(), mission.experience(), mission.friendship(),
                new MissionCard.Timing(mission.rules().timeLimit(), progress == null ? 0 : progress.remainingSeconds(mission.rules()),
                        mission.rules().failsOnDeath(), waitSeconds(missionsOf(player), mission)));
    }

    /** Avance de cada objetivo; en las entregas incluye lo que lleva encima, sin pasar de lo que se pide. */
    private static Map<MissionObjective, Integer> visibleCounts(ServerPlayer player, Progress progress, List<MissionObjective> objectives) {
        List<MissionObjective> deliveries = objectives.stream().filter(objective -> objective.type() == MissionObjective.Type.DELIVER).toList();
        Map<MissionObjective, Integer> counts = carriedFor(player, progress, deliveries, false);
        for (MissionObjective objective : objectives) {
            counts.merge(objective, progress == null ? 0 : progress.count(objective), Integer::sum);
        }
        return counts;
    }

    /** Tarjeta de una misión en curso, o lista para cobrar si ya hizo todo. */
    static MissionCard activeCard(ServerPlayer player, Mission mission) {
        Progress progress = missionsOf(player).progress(mission.id());
        boolean ready = progress != null && progress.currentStep(mission) == mission.steps().size();
        return card(player, mission, ready ? MissionCard.State.READY : MissionCard.State.ACTIVE);
    }

    /** Avisa cuando el jugador consigue algo de lo que le piden, y cuando ya lo tiene todo. */
    static void checkCollected(ServerPlayer player) {
        for (Progress progress : missionsOf(player).active()) {
            Mission mission = MissionStorage.get(player.getServer()).mission(progress.missionId());
            if (mission == null) {
                continue;
            }
            List<MissionObjective> objectives = progress.currentObjectives(mission);
            Map<MissionObjective, Integer> counts = visibleCounts(player, progress, objectives);
            List<String> notified = new ArrayList<>();
            for (MissionObjective objective : objectives) {
                if (objective.type() != MissionObjective.Type.DELIVER || progress.isDone(objective)) {
                    continue;
                }
                int count = counts.get(objective);
                int before = progress.updateCarried(objective, count);
                boolean completed = count >= objective.required() && before < objective.required();
                if (completed && hasWholeDelivery(player, mission, objective)) {
                    if (notified.contains(objective.npcId())) {
                        continue;
                    }
                    notified.add(objective.npcId());
                    tell(player, Component.literal("\u2714 " + mission.name() + " > Ya tienes todo. Regresa con "
                            + npcName(player.getServer(), objective.npcId(), objective.npcName()) + "."));
                    sound(player, SoundEvents.EXPERIENCE_ORB_PICKUP, 1.0F);
                } else if (before >= 0 && count > before) {
                    showCount(player, mission, objective, count);
                }
            }
        }
    }

    /** Devuelve false si ya tiene fijadas todas las que caben. */
    public static boolean setPinned(ServerPlayer player, int missionId, boolean pinned) {
        PlayerMissions missions = edit(player);
        missions.removeMissing(id -> MissionStorage.get(player.getServer()).mission(id) != null);
        if (pinned) {
            return missions.pin(missionId);
        }
        missions.unpin(missionId);
        return true;
    }

    /** Nombre actual del NPC si está cargado; si no, el último conocido. */
    private static String npcName(MinecraftServer server, String npcId, String lastName) {
        return NpcRegistry.findById(server, npcId).map(npc -> npc.getName().getString()).orElse(lastName);
    }

    // ---- Acciones del jugador ----

    public static AcceptResult accept(CnpcEntity npc, ServerPlayer player, Mission mission) {
        if (offers(npc, player).stream().noneMatch(offer -> offer.id() == mission.id())) {
            return AcceptResult.UNAVAILABLE;
        }
        PlayerMissions missions = edit(player);
        /* Las que un administrador borró no deben ocupar sitio: el jugador ni siquiera las ve. */
        missions.removeMissing(id -> MissionStorage.get(player.getServer()).mission(id) != null);
        if (Config.exceeds(missions.active().size() + 1, Config.maxActiveMissions())) {
            return AcceptResult.TOO_MANY;
        }
        Progress progress = missions.start(mission.id());
        givePackages(player, mission, progress);
        tell(player, Component.literal("Nueva misión: " + mission.name() + ". Pulsa ").append(Component.keybind("key.craftersnpc.journal")).append(" para verla."));
        sound(player, SoundEvents.BOOK_PAGE_TURN, 1.0F);
        return AcceptResult.ACCEPTED;
    }

    /**
     * Cumple un objetivo hablando con el NPC. Las entregas se hacen completas: todo lo que
     * pide ese NPC en el paso actual, o nada.
     *
     * @return true si avanzó
     */
    public static boolean fulfil(CnpcEntity npc, ServerPlayer player, Mission mission, MissionObjective objective) {
        Progress progress = missionsOf(player).progress(mission.id());
        if (progress == null || !objectivesWith(npc, mission, progress).contains(objective) || !canFulfil(player, mission, objective)) {
            return false;
        }
        if (objective.type() == MissionObjective.Type.DELIVER) {
            List<MissionObjective> pending = pendingDelivery(mission, progress, objective);
            Map<MissionObjective, Integer> taken = carriedFor(player, progress, pending, true);
            pending.forEach(other -> advance(player, mission, progress, other, taken.get(other)));
            return true;
        }
        if (objective.type() == MissionObjective.Type.CARRY && !MissionPackage.take(player, mission.id(), objective.id())) {
            return false;
        }
        advance(player, mission, progress, objective, 1);
        return true;
    }

    public static void replacePackages(ServerPlayer player, Mission mission) {
        lostPackages(player, mission).forEach(objective -> MissionPackage.give(player, mission, objective));
    }

    /** Termina la misión y entrega la recompensa. Devuelve false si todavía no se puede. */
    public static boolean claim(CnpcEntity npc, ServerPlayer player, Mission mission) {
        if (!canClaim(npc, player, mission)) {
            return false;
        }
        /* Primero se marca como terminada: así ningún error puede dar la recompensa dos veces. */
        edit(player).complete(mission.id(), System.currentTimeMillis());
        MissionPackage.clear(player, mission);
        for (Mission.Reward reward : mission.rewards()) {
            int remaining = reward.amount();
            while (remaining > 0) {
                int part = Math.min(remaining, Math.max(1, reward.item().getMaxStackSize()));
                player.getInventory().placeItemBackInInventory(reward.item().copyWithCount(part));
                remaining -= part;
            }
        }
        if (mission.experience() > 0) {
            player.giveExperiencePoints(mission.experience());
        }
        FriendshipService.addPoints(npc, player, mission.friendship());
        tell(player, Component.literal("\u2714 Misión completada: " + mission.name()));
        sound(player, SoundEvents.PLAYER_LEVELUP, 1.1F);
        return true;
    }

    public static void abandon(ServerPlayer player, int missionId) {
        if (!missionsOf(player).isActive(missionId)) {
            return;
        }
        edit(player).abandon(missionId);
        Mission mission = MissionStorage.get(player.getServer()).mission(missionId);
        if (mission != null) {
            MissionPackage.clear(player, mission);
            tell(player, Component.literal("Abandonaste la misión: " + mission.name()));
        }
    }

    /** Hace correr el reloj de las misiones con tiempo límite. Se detiene cuando solo falta cobrar. */
    static void tickTime(ServerPlayer player, int ticks) {
        for (Progress progress : List.copyOf(missionsOf(player).active())) {
            Mission mission = MissionStorage.get(player.getServer()).mission(progress.missionId());
            if (mission == null || mission.rules().timeLimit() == 0 || isReady(mission, progress)) {
                continue;
            }
            int before = progress.remainingSeconds(mission.rules());
            progress.addTime(ticks);
            MissionProgressStorage.get(player.getServer()).setDirty();
            int now = progress.remainingSeconds(mission.rules());
            if (now == 0) {
                fail(player, mission, "se acabó el tiempo");
            } else if (before > 60 && now <= 60) {
                tell(player, Component.literal(mission.name() + " > ¡Te queda un minuto!"));
                sound(player, SoundEvents.EXPERIENCE_ORB_PICKUP, 0.6F);
            }
        }
    }

    static void onDeath(ServerPlayer player) {
        for (Progress progress : List.copyOf(missionsOf(player).active())) {
            Mission mission = MissionStorage.get(player.getServer()).mission(progress.missionId());
            if (mission != null && mission.rules().failsOnDeath() && !isReady(mission, progress)) {
                fail(player, mission, "moriste");
            }
        }
    }

    private static boolean isReady(Mission mission, Progress progress) {
        return progress.currentStep(mission) == mission.steps().size();
    }

    /** Se pierde el avance, pero se puede volver a pedir enseguida. */
    private static void fail(ServerPlayer player, Mission mission, String reason) {
        edit(player).abandon(mission.id());
        MissionPackage.clear(player, mission);
        tell(player, Component.literal("\u2716 Misión fallida: " + mission.name() + " (" + reason + "). Puedes volver a pedírsela a "
                + npcName(player.getServer(), mission.giverId(), mission.giverName()) + "."));
        sound(player, SoundEvents.BEACON_DEACTIVATE, 1.2F);
    }

    /** Olvida una misión, para poder hacerla otra vez. */
    public static boolean reset(ServerPlayer player, int missionId) {
        Mission mission = MissionStorage.get(player.getServer()).mission(missionId);
        if (mission != null) {
            MissionPackage.clear(player, mission);
        }
        return edit(player).reset(missionId);
    }

    // ---- Avance por lo que ocurre en el mundo ----

    public static void onKill(ServerPlayer player, LivingEntity victim) {
        if (victim == player || missionsOf(player).active().isEmpty()) {
            return;
        }
        String mob = BuiltInRegistries.ENTITY_TYPE.getKey(victim.getType()).toString();
        boolean monster = victim.getType().getCategory() == MobCategory.MONSTER;
        String dimension = victim.level().dimension().location().toString();
        advanceAll(player, MissionObjective.Type.KILL, (objective, place) ->
                (objective.mob().isEmpty() ? monster : objective.mob().equals(mob))
                        && (objective.placeId() == 0 || place != null && place.contains(dimension, victim.getX(), victim.getY(), victim.getZ())));
    }

    /** Comprueba si el jugador está dentro de algún lugar al que tenía que ir. */
    public static void checkPlaces(ServerPlayer player) {
        if (missionsOf(player).active().isEmpty() || !player.isAlive() || player.isSpectator()) {
            return;
        }
        String dimension = player.level().dimension().location().toString();
        advanceAll(player, MissionObjective.Type.GO, (objective, place) ->
                place != null && place.contains(dimension, player.getX(), player.getY(), player.getZ()));
    }

    private static void advanceAll(ServerPlayer player, MissionObjective.Type type, BiPredicate<MissionObjective, MissionPlace> matches) {
        MissionStorage storage = MissionStorage.get(player.getServer());
        for (Progress progress : List.copyOf(missionsOf(player).active())) {
            Mission mission = storage.mission(progress.missionId());
            if (mission == null) {
                continue;
            }
            for (MissionObjective objective : progress.currentObjectives(mission)) {
                if (objective.type() == type && !progress.isDone(objective) && matches.test(objective, storage.place(objective.placeId()))) {
                    advance(player, mission, progress, objective, 1);
                }
            }
        }
    }

    private static void advance(ServerPlayer player, Mission mission, Progress progress, MissionObjective objective, int amount) {
        int step = progress.currentStep(mission);
        progress.add(objective, amount);
        MissionProgressStorage.get(player.getServer()).setDirty();

        showCount(player, mission, objective, progress.count(objective));

        if (progress.currentStep(mission) == step) {
            return;
        }
        sound(player, SoundEvents.EXPERIENCE_ORB_PICKUP, 1.0F);
        List<MissionObjective> next = progress.currentObjectives(mission);
        if (!next.isEmpty()) {
            givePackages(player, mission, progress);
            for (MissionObjective nextObjective : next) {
                if (!progress.isDone(nextObjective)) {
                    tell(player, Component.literal(mission.name() + " > ").append(describe(player.getServer(), nextObjective)));
                }
            }
        } else if (!objective.type().usesNpc() || !objective.npcId().equalsIgnoreCase(mission.closerId())) {
            tell(player, Component.literal(mission.name() + " > Vuelve con "
                    + npcName(player.getServer(), mission.closerId(), mission.closerName()) + " por tu recompensa."));
        }
    }

    /** Aviso corto sobre la barra rápida. */
    private static void showCount(ServerPlayer player, Mission mission, MissionObjective objective, int count) {
        MutableComponent status = Component.literal(mission.name() + " | ").append(describe(player.getServer(), objective));
        if (objective.required() > 1) {
            status.append(" " + count + "/" + objective.required());
        }
        player.displayClientMessage(status, true);
    }

    private static Component describe(MinecraftServer server, MissionObjective objective) {
        return MissionText.describe(objective, MissionStorage.get(server).placeName(objective.placeId()));
    }

    private static void givePackages(ServerPlayer player, Mission mission, Progress progress) {
        for (MissionObjective objective : progress.currentObjectives(mission)) {
            if (objective.type() == MissionObjective.Type.CARRY && !progress.isDone(objective) && progress.markPackageGiven(objective)) {
                MissionPackage.give(player, mission, objective);
            }
        }
    }

    private static PlayerMissions edit(ServerPlayer player) {
        return MissionProgressStorage.get(player.getServer()).edit(player.getUUID());
    }

    private static void tell(ServerPlayer player, Component message) {
        player.sendSystemMessage(message);
    }

    private static void sound(ServerPlayer player, SoundEvent sound, float pitch) {
        player.playNotifySound(sound, SoundSource.PLAYERS, 0.6F, pitch);
    }
}

package org.crafterscr.craftersnpc.mission;

import org.crafterscr.craftersnpc.entity.CnpcEntity;
import org.crafterscr.craftersnpc.entity.NpcRegistry;
import org.crafterscr.craftersnpc.mission.PlayerMissions.Progress;
import org.crafterscr.craftersnpc.network.MissionHudPayload;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.HashMap;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

/** Mantiene al día las misiones fijadas en la pantalla de cada jugador y avisa cuando ya reunió lo que le piden. */
public final class MissionTracker {
    private static final double MARK_DISTANCE_SQR = 64.0D * 64.0D;

    /** Lo último que se envió a cada jugador, para no repetirlo. */
    private static final Map<UUID, CompoundTag> SENT = new HashMap<>();

    private MissionTracker() {
    }

    static void forget(UUID player) {
        SENT.remove(player);
    }

    static void update(ServerPlayer player) {
        PlayerMissions missions = MissionService.missionsOf(player);
        MissionStorage storage = MissionStorage.get(player.getServer());
        if (storage.missions().isEmpty() && !SENT.containsKey(player.getUUID())) {
            return;
        }
        MissionService.checkCollected(player);

        ListTag list = new ListTag();
        for (int id : missions.pinned()) {
            Mission mission = storage.mission(id);
            if (mission != null) {
                list.add(entry(player, mission, missions.progress(id)));
            }
        }
        CompoundTag data = new CompoundTag();
        data.put("Missions", list);
        data.put("Marks", marks(player, missions));
        if (!data.equals(SENT.put(player.getUUID(), data))) {
            PacketDistributor.sendToPlayer(player, new MissionHudPayload(data));
        }
    }

    /** NPCs cercanos que llevan una marca sobre la cabeza para este jugador. */
    private static ListTag marks(ServerPlayer player, PlayerMissions missions) {
        MissionStorage storage = MissionStorage.get(player.getServer());
        /* Ordenado, para que dos listas iguales no parezcan distintas y se envíen otra vez. */
        Map<Integer, Boolean> marks = new TreeMap<>();
        for (Progress progress : missions.active()) {
            Mission mission = storage.mission(progress.missionId());
            if (mission == null) {
                continue;
            }
            markIfReady(marks, player, mission, mission.closerId());
            progress.currentObjectives(mission).forEach(objective -> markIfReady(marks, player, mission, objective.npcId()));
        }
        for (Mission mission : storage.missions()) {
            if (!mission.isEnabled() || missions.isActive(mission.id()) || missions.isCompleted(mission.id())) {
                continue;
            }
            CnpcEntity giver = nearby(player, mission.giverId());
            if (giver != null && !marks.containsKey(giver.getId()) && MissionService.problem(player.getServer(), mission).isEmpty()) {
                marks.put(giver.getId(), false);
            }
        }
        ListTag list = new ListTag();
        marks.forEach((entityId, ready) -> {
            CompoundTag tag = new CompoundTag();
            tag.putInt("Id", entityId);
            tag.putBoolean("Ready", ready);
            list.add(tag);
        });
        return list;
    }

    private static void markIfReady(Map<Integer, Boolean> marks, ServerPlayer player, Mission mission, String npcId) {
        CnpcEntity npc = nearby(player, npcId);
        if (npc != null && MissionService.canAdvance(npc, player, mission)) {
            marks.put(npc.getId(), true);
        }
    }

    private static CnpcEntity nearby(ServerPlayer player, String npcId) {
        return NpcRegistry.findById(player.getServer(), npcId)
                .filter(npc -> npc.level() == player.level() && player.distanceToSqr(npc) <= MARK_DISTANCE_SQR)
                .orElse(null);
    }

    private static CompoundTag entry(ServerPlayer player, Mission mission, Progress progress) {
        MissionCard card = MissionService.activeCard(player, mission);
        CompoundTag tag = card.save(player.registryAccess());
        /* El texto largo solo hace falta en el diario. */
        tag.putString("Text", "");
        MissionStorage storage = MissionStorage.get(player.getServer());
        if (card.state() == MissionCard.State.READY) {
            putNpc(player, tag, mission.closerId());
            return tag;
        }
        for (MissionCard.Goal goal : card.goals()) {
            if (goal.isDone()) {
                continue;
            }
            MissionObjective objective = goal.objective();
            MissionPlace place = storage.place(objective.placeId());
            if (objective.type().usesNpc()) {
                /* Mientras no reúna todo lo que le piden todavía no tiene que ir a ver al NPC. */
                if (objective.type() != MissionObjective.Type.DELIVER || card.isDeliveryReady(goal)) {
                    putNpc(player, tag, objective.npcId());
                }
            } else if (place != null) {
                putTarget(tag, place.dimension(), place.x(), place.y(), place.z());
            }
            break;
        }
        return tag;
    }

    /** Usa la última posición conocida; si nunca se vio al NPC, el jugador verá el nombre pero no la distancia. */
    private static void putNpc(ServerPlayer player, CompoundTag tag, String npcId) {
        rememberNpc(player.getServer(), npcId);
        MissionStorage storage = MissionStorage.get(player.getServer());
        MissionPlace last = storage.lastSeen(npcId);
        if (last != null) {
            putTarget(tag, last.dimension(), last.x(), last.y(), last.z());
        }
    }

    /** Apunta dónde está un NPC si está cargado. */
    static void rememberNpc(MinecraftServer server, String npcId) {
        CnpcEntity npc = NpcRegistry.findById(server, npcId).orElse(null);
        if (npc != null) {
            MissionStorage.get(server).rememberNpc(npcId, npc.level().dimension().location().toString(),
                    (int) Math.floor(npc.getX()), (int) Math.floor(npc.getY()), (int) Math.floor(npc.getZ()));
        }
    }

    private static void putTarget(CompoundTag tag, String dimension, int x, int y, int z) {
        tag.putString("TargetDimension", dimension);
        tag.putInt("TargetX", x);
        tag.putInt("TargetY", y);
        tag.putInt("TargetZ", z);
    }
}

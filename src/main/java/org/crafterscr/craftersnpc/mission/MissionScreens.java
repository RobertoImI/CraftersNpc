package org.crafterscr.craftersnpc.mission;

import org.crafterscr.craftersnpc.Config;
import org.crafterscr.craftersnpc.entity.NpcRegistry;
import org.crafterscr.craftersnpc.network.MissionEditPayload;
import org.crafterscr.craftersnpc.network.MissionScreenPayload;
import org.crafterscr.craftersnpc.storage.NpcIdStorage;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;

/** Prepara los datos de las pantallas de misiones y aplica lo que pide el editor. */
public final class MissionScreens {
    private MissionScreens() {
    }

    public static void openJournal(ServerPlayer player) {
        MissionStorage storage = MissionStorage.get(player.getServer());
        PlayerMissions missions = MissionService.missionsOf(player);
        ListTag active = new ListTag();
        for (PlayerMissions.Progress progress : missions.active()) {
            Mission mission = storage.mission(progress.missionId());
            if (mission != null) {
                CompoundTag tag = MissionService.activeCard(player, mission).save(player.registryAccess());
                tag.putBoolean("Pinned", missions.pinned().contains(mission.id()));
                active.add(tag);
            }
        }
        ListTag completed = new ListTag();
        for (int id : missions.completed()) {
            Mission mission = storage.mission(id);
            if (mission != null) {
                completed.add(MissionService.card(player, mission, MissionCard.State.COMPLETED).save(player.registryAccess()));
            }
        }
        CompoundTag data = new CompoundTag();
        data.put("Active", active);
        data.put("Completed", completed);
        data.putInt("Limit", Config.maxActiveMissions());
        PacketDistributor.sendToPlayer(player, new MissionScreenPayload(MissionScreenPayload.JOURNAL, data));
    }

    public static void openList(ServerPlayer player) {
        MissionStorage storage = MissionStorage.get(player.getServer());
        CompoundTag data = library(player.getServer());
        ListTag list = new ListTag();
        for (Mission mission : storage.missions()) {
            CompoundTag tag = new CompoundTag();
            tag.putInt("Id", mission.id());
            tag.putString("Name", mission.name());
            tag.put("Icon", mission.icon().save(player.registryAccess()));
            tag.putString("Giver", mission.giverName());
            tag.putBoolean("Enabled", mission.isEnabled());
            tag.putString("Problem", MissionService.problem(player.getServer(), mission));
            list.add(tag);
        }
        data.put("Missions", list);
        PacketDistributor.sendToPlayer(player, new MissionScreenPayload(MissionScreenPayload.LIST, data));
    }

    static void showCompleted(ServerPlayer player, Mission mission) {
        CompoundTag data = MissionService.card(player, mission, MissionCard.State.COMPLETED).save(player.registryAccess());
        PacketDistributor.sendToPlayer(player, new MissionScreenPayload(MissionScreenPayload.COMPLETED, data));
    }

    private static void openEditor(ServerPlayer player, Mission mission) {
        CompoundTag data = library(player.getServer());
        data.put("Mission", mission.save(player.registryAccess()));
        ListTag fishing = new ListTag();
        FishingLoot.items(player.getServer()).forEach(item -> fishing.add(StringTag.valueOf(item)));
        data.put("Fishing", fishing);
        PacketDistributor.sendToPlayer(player, new MissionScreenPayload(MissionScreenPayload.EDITOR, data));
    }

    /** NPCs y lugares que se pueden elegir en el editor. */
    private static CompoundTag library(MinecraftServer server) {
        ListTag npcs = new ListTag();
        for (String id : NpcIdStorage.get(server).ids()) {
            CompoundTag tag = new CompoundTag();
            var npc = NpcRegistry.findById(server, id);
            tag.putString("Id", npc.map(found -> found.getNpcId()).orElse(id));
            tag.putString("Name", npc.map(found -> found.getName().getString()).orElse(id));
            tag.putBoolean("Loaded", npc.isPresent());
            npcs.add(tag);
        }
        ListTag places = new ListTag();
        MissionStorage.get(server).places().forEach(place -> places.add(place.save()));
        CompoundTag data = new CompoundTag();
        data.put("Npcs", npcs);
        data.put("Places", places);
        data.put("MissionNames", names(server));
        return data;
    }

    /** Lista de id y nombre, para que una conversación pueda depender de una misión. */
    public static ListTag names(MinecraftServer server) {
        ListTag list = new ListTag();
        for (Mission mission : MissionStorage.get(server).missions()) {
            CompoundTag tag = new CompoundTag();
            tag.putInt("Id", mission.id());
            tag.putString("Name", mission.name());
            list.add(tag);
        }
        return list;
    }

    /** El permiso de operador ya se comprobó al recibir el mensaje. */
    public static void edit(ServerPlayer player, MissionEditPayload payload) {
        MissionStorage storage = MissionStorage.get(player.getServer());
        Mission mission = storage.mission(payload.id());
        switch (payload.action()) {
            case MissionEditPayload.OPEN_LIST -> openList(player);
            case MissionEditPayload.OPEN_MISSION -> {
                if (mission == null) {
                    openList(player);
                } else {
                    openEditor(player, mission);
                }
            }
            case MissionEditPayload.NEW_MISSION -> openEditor(player, new Mission(0, ""));
            case MissionEditPayload.COPY_MISSION -> {
                if (mission != null) {
                    Mission copy = Mission.load(mission.save(player.registryAccess()), player.registryAccess());
                    copy.setId(0);
                    copy.setName("Copia de " + mission.name());
                    copy.setEnabled(false);
                    openEditor(player, copy);
                }
            }
            case MissionEditPayload.SAVE_MISSION -> saveMission(player, storage, Mission.load(payload.data(), player.registryAccess()));
            case MissionEditPayload.DELETE_MISSION -> {
                if (storage.removeMission(payload.id())) {
                    player.sendSystemMessage(Component.literal("Misión borrada: " + mission.name()));
                }
                openList(player);
            }
            case MissionEditPayload.SAVE_PLACE -> {
                if (!storage.putPlace(MissionPlace.load(payload.data()))) {
                    player.sendSystemMessage(Component.literal("No se guardó el lugar: hay demasiados."));
                }
            }
            case MissionEditPayload.DELETE_PLACE -> storage.removePlace(payload.id());
            case MissionEditPayload.SHOW_BORDER -> MissionEvents.showBorder(player, MissionPlace.load(payload.data()));
            default -> {
            }
        }
    }

    private static void saveMission(ServerPlayer player, MissionStorage storage, Mission mission) {
        if (!storage.putMission(mission)) {
            player.sendSystemMessage(Component.literal("No se guardó: la misión ya no existe o hay demasiadas."));
        } else {
            mission.objectives().forEach(objective -> MissionTracker.rememberNpc(player.getServer(), objective.npcId()));
            MissionTracker.rememberNpc(player.getServer(), mission.giverId());
            String problem = MissionService.problem(player.getServer(), mission);
            String status = !problem.isEmpty() ? " No se ofrecerá todavía. " + problem
                    : mission.isEnabled() ? " " + mission.giverName() + " ya la ofrece." : " Está apagada: actívala para que se ofrezca.";
            player.sendSystemMessage(Component.literal("Misión guardada: " + mission.name() + "." + status));
        }
        openList(player);
    }
}

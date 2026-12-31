package org.crafterscr.craftersnpc.life;

import org.crafterscr.craftersnpc.behavior.action.NpcActionRegistry;
import org.crafterscr.craftersnpc.entity.CnpcEntity;
import org.crafterscr.craftersnpc.entity.NpcScheduleEntry;
import org.crafterscr.craftersnpc.mission.MissionScreens;
import org.crafterscr.craftersnpc.network.OpenNpcLifePayload;
import org.crafterscr.craftersnpc.route.RouteStorage;
import org.crafterscr.craftersnpc.storage.NpcIdStorage;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.List;
import java.util.UUID;

/** Prepara y guarda los datos de la ventana de rutina, carácter y relaciones. */
public final class LifeScreens {
    private static final String EMOTE_PARAMETER = "emote=";

    private LifeScreens() {
    }

    public static void open(ServerPlayer player, CnpcEntity npc) {
        /* Los mismos lugares y NPCs que se eligen en las misiones. */
        CompoundTag data = MissionScreens.library(player.getServer());
        data.put("Life", npc.life().config().save());
        data.put("Suggested", fromSchedule(npc.getSchedule()).save());
        data.putInt("Minute", Routine.minuteOf(npc.level().getDayTime()));
        data.put("Relations", relations(player, npc));
        data.put("Routes", strings(RouteStorage.get(player.serverLevel()).routeIds().stream().sorted().toList()));
        data.put("Emotes", strings(NpcActionRegistry.find("emote").map(action -> action.parameterSuggestions().stream()
                .filter(text -> text.startsWith(EMOTE_PARAMETER) && !text.contains(",")).map(text -> text.substring(EMOTE_PARAMETER.length())).toList()).orElse(List.of())));
        String name = npc.getNpcName().isBlank() ? npc.getNpcId() : npc.getNpcName();
        PacketDistributor.sendToPlayer(player, new OpenNpcLifePayload(npc.getId(), name, data));
    }

    /** El horario hecho con comandos, para empezar desde ahí en lugar de hacerlo otra vez. */
    static Routine fromSchedule(List<NpcScheduleEntry> schedule) {
        Routine routine = new Routine();
        for (NpcScheduleEntry entry : schedule) {
            routine.add(new Routine.Moment(Routine.minuteOf(entry.startTime()), Routine.Kind.ROUTE, 0, entry.routeId(), "", ""));
        }
        return routine;
    }

    private static ListTag relations(ServerPlayer player, CnpcEntity npc) {
        LifeStorage storage = LifeStorage.get(player.getServer());
        NpcIdStorage ids = NpcIdStorage.get(player.getServer());
        ListTag list = new ListTag();
        for (String npcId : ids.ids()) {
            UUID other = ids.ownerOf(npcId);
            if (other == null || other.equals(npc.getUUID())) {
                continue;
            }
            Relation relation = storage.relation(npc.getUUID(), other);
            CompoundTag tag = new CompoundTag();
            tag.putUUID("Id", other);
            tag.putString("Name", storage.nameOf(other).isBlank() ? npcId : storage.nameOf(other));
            tag.putInt("Level", relation.level().ordinal());
            tag.putInt("Score", relation.score());
            list.add(tag);
        }
        return list;
    }

    private static ListTag strings(List<String> values) {
        ListTag list = new ListTag();
        values.forEach(value -> list.add(StringTag.valueOf(value)));
        return list;
    }

    /** El permiso de operador ya se comprobó al recibir el mensaje. */
    public static void save(ServerPlayer player, CnpcEntity npc, CompoundTag data) {
        NpcLife life = NpcLife.load(data.getCompound("Life"));
        npc.life().setConfig(life);
        npc.setPersistenceRequired();
        LifeStorage storage = LifeStorage.get(player.getServer());
        for (Tag value : data.getList("Relations", Tag.TAG_COMPOUND)) {
            CompoundTag tag = (CompoundTag) value;
            int level = tag.getInt("Level");
            if (tag.hasUUID("Id") && level >= 0 && level < Relation.Level.values().length && !tag.getUUID("Id").equals(npc.getUUID())) {
                Relation.Level chosen = Relation.Level.values()[level];
                if (chosen.isLove() && !(life.canRomance() && storage.canRomance(tag.getUUID("Id")))) {
                    player.sendSystemMessage(Component.literal("Para que se gusten, los dos deben tener el romance activado."));
                    continue;
                }
                storage.edit(npc.getUUID(), tag.getUUID("Id")).set(chosen);
            }
        }
        String problem = life.routine().problem();
        String routine = life.routine().isEmpty() ? "sin rutina" : !life.routine().isEnabled() ? "rutina apagada"
                : problem.isEmpty() ? "rutina activa" : "rutina activa, pero falta algo a las " + problem;
        player.sendSystemMessage(Component.literal("Guardado para " + npc.getNpcId() + ": " + routine + "; " + (life.isSocial() ? "conversa con otros NPCs." : "no conversa con otros NPCs.")));
    }
}

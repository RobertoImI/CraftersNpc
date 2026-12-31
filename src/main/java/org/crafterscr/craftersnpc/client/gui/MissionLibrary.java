package org.crafterscr.craftersnpc.client.gui;

import org.crafterscr.craftersnpc.mission.MissionPlace;

import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

/** NPCs y lugares que se pueden elegir mientras se editan misiones. */
final class MissionLibrary {
    record Npc(String id, String name, boolean loaded) {
    }

    record NamedMission(int id, String name) {
    }

    private final List<NamedMission> missions = new ArrayList<>();
    private final List<Npc> npcs = new ArrayList<>();
    private final List<MissionPlace> places = new ArrayList<>();
    private final Set<String> fishing = new HashSet<>();

    MissionLibrary(CompoundTag data) {
        for (Tag value : data.getList("Npcs", Tag.TAG_COMPOUND)) {
            CompoundTag tag = (CompoundTag) value;
            npcs.add(new Npc(tag.getString("Id"), tag.getString("Name"), tag.getBoolean("Loaded")));
        }
        for (Tag value : data.getList("MissionNames", Tag.TAG_COMPOUND)) {
            missions.add(new NamedMission(((CompoundTag) value).getInt("Id"), ((CompoundTag) value).getString("Name")));
        }
        for (Tag value : data.getList("Fishing", Tag.TAG_STRING)) {
            fishing.add(value.getAsString());
        }
        for (Tag value : data.getList("Places", Tag.TAG_COMPOUND)) {
            places.add(MissionPlace.load((CompoundTag) value));
        }
    }

    /** Ids de lo que puede salir pescando en este servidor. */
    Set<String> fishing() {
        return fishing;
    }

    List<NamedMission> missions() {
        return missions;
    }

    /** Vacío si la misión ya no existe. */
    String missionName(int id) {
        return missions.stream().filter(mission -> mission.id() == id).map(NamedMission::name).findFirst().orElse("");
    }

    List<Npc> npcs() {
        return npcs;
    }

    List<MissionPlace> places() {
        return places;
    }

    void replacePlaces(List<MissionPlace> updated) {
        List<MissionPlace> copy = List.copyOf(updated);
        places.clear();
        places.addAll(copy);
    }

    String placeName(int id) {
        return places.stream().filter(place -> place.id() == id).map(MissionPlace::name).findFirst().orElse("");
    }

    /** Lugar nuevo donde está parado el jugador. */
    static MissionPlace placeHere(String name) {
        int id = ThreadLocalRandom.current().nextInt(1, Integer.MAX_VALUE);
        return moveHere(new MissionPlace(id, name, "", 0, 0, 0, 10, false));
    }

    static MissionPlace moveHere(MissionPlace place) {
        var player = Minecraft.getInstance().player;
        var position = player.blockPosition();
        return place.at(player.level().dimension().location().toString(), position.getX(), position.getY(), position.getZ());
    }

    static String describe(MissionPlace place) {
        return place.x() + " " + place.y() + " " + place.z() + ", radio " + place.radius();
    }
}

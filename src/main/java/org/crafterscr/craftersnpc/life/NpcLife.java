package org.crafterscr.craftersnpc.life;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;

import java.util.EnumSet;
import java.util.Set;

/** Lo que se configura de la vida de un NPC: su rutina, si habla con otros y cómo es. */
public final class NpcLife {
    public static final int MAX_JOB_LENGTH = 30;
    public static final int MAX_TRAITS = 3;
    public static final int MAX_HOBBIES = 3;

    private Routine routine = new Routine();
    private boolean social;
    private boolean romance;
    private String job = "";
    private final Set<Trait> traits = EnumSet.noneOf(Trait.class);
    private final Set<Hobby> hobbies = EnumSet.noneOf(Hobby.class);

    public Routine routine() {
        return routine;
    }

    /** Solo conversan entre ellos los NPCs que lo tienen activado. */
    public boolean isSocial() {
        return social;
    }

    public void setSocial(boolean social) {
        this.social = social;
    }

    /** Es adulto y puede coquetear y tener pareja. Apagado al principio, porque un NPC puede ser un niño. */
    public boolean canRomance() {
        return romance;
    }

    public void setRomance(boolean romance) {
        this.romance = romance;
    }

    /** Oficio, o vacío. */
    public String job() {
        return job;
    }

    public void setJob(String job) {
        String value = job == null ? "" : job.strip().replaceAll("\\p{Cc}", "");
        this.job = value.length() > MAX_JOB_LENGTH ? value.substring(0, MAX_JOB_LENGTH) : value;
    }

    public Set<Trait> traits() {
        return traits;
    }

    public Set<Hobby> hobbies() {
        return hobbies;
    }

    /** Pone o quita un rasgo. No hace nada si ya tiene el máximo. */
    public void toggle(Trait trait) {
        if (!traits.remove(trait) && traits.size() < MAX_TRAITS) {
            traits.add(trait);
        }
    }

    public void toggle(Hobby hobby) {
        if (!hobbies.remove(hobby) && hobbies.size() < MAX_HOBBIES) {
            hobbies.add(hobby);
        }
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.put("Routine", routine.save());
        tag.putBoolean("Social", social);
        tag.putBoolean("Romance", romance);
        tag.putString("Job", job);
        tag.put("Traits", names(traits));
        tag.put("Hobbies", names(hobbies));
        return tag;
    }

    public static NpcLife load(CompoundTag tag) {
        NpcLife life = new NpcLife();
        life.routine = Routine.load(tag.getCompound("Routine"));
        life.social = tag.getBoolean("Social");
        life.romance = tag.getBoolean("Romance");
        life.setJob(tag.getString("Job"));
        for (Tag value : tag.getList("Traits", Tag.TAG_STRING)) {
            for (Trait trait : Trait.values()) {
                if (trait.name().equals(value.getAsString()) && life.traits.size() < MAX_TRAITS) {
                    life.traits.add(trait);
                }
            }
        }
        for (Tag value : tag.getList("Hobbies", Tag.TAG_STRING)) {
            for (Hobby hobby : Hobby.values()) {
                if (hobby.name().equals(value.getAsString()) && life.hobbies.size() < MAX_HOBBIES) {
                    life.hobbies.add(hobby);
                }
            }
        }
        return life;
    }

    private static ListTag names(Set<? extends Enum<?>> values) {
        ListTag list = new ListTag();
        values.forEach(value -> list.add(StringTag.valueOf(value.name())));
        return list;
    }
}

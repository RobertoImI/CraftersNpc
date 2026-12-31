package org.crafterscr.craftersnpc.mission;

import net.minecraft.nbt.CompoundTag;

/**
 * Lugar con nombre para las misiones. Cuenta como llegar entrar en cualquier punto de su radio.
 *
 * @param anyHeight si es true solo cuenta la distancia horizontal, desde el fondo hasta el cielo
 */
public record MissionPlace(int id, String name, String dimension, int x, int y, int z, int radius, boolean anyHeight) {
    public static final int MAX_NAME_LENGTH = 40;
    public static final int MAX_RADIUS = 2000;

    public MissionPlace {
        name = Mission.limit(name, MAX_NAME_LENGTH);
        radius = Math.max(1, Math.min(MAX_RADIUS, radius));
    }

    public boolean contains(String otherDimension, double otherX, double otherY, double otherZ) {
        if (!dimension.equals(otherDimension)) {
            return false;
        }
        double dx = otherX - (x + 0.5D);
        double dy = anyHeight ? 0.0D : otherY - y;
        double dz = otherZ - (z + 0.5D);
        return dx * dx + dy * dy + dz * dz <= (double) radius * radius;
    }

    public MissionPlace withName(String newName) {
        return new MissionPlace(id, newName, dimension, x, y, z, radius, anyHeight);
    }

    public MissionPlace withRadius(int newRadius) {
        return new MissionPlace(id, name, dimension, x, y, z, newRadius, anyHeight);
    }

    public MissionPlace withAnyHeight(boolean value) {
        return new MissionPlace(id, name, dimension, x, y, z, radius, value);
    }

    public MissionPlace at(String newDimension, int newX, int newY, int newZ) {
        return new MissionPlace(id, name, newDimension, newX, newY, newZ, radius, anyHeight);
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putInt("Id", id);
        tag.putString("Name", name);
        tag.putString("Dimension", dimension);
        tag.putInt("X", x);
        tag.putInt("Y", y);
        tag.putInt("Z", z);
        tag.putInt("Radius", radius);
        tag.putBoolean("AnyHeight", anyHeight);
        return tag;
    }

    public static MissionPlace load(CompoundTag tag) {
        return new MissionPlace(tag.getInt("Id"), tag.getString("Name"), Mission.limit(tag.getString("Dimension"), 256),
                tag.getInt("X"), tag.getInt("Y"), tag.getInt("Z"), tag.getInt("Radius"), tag.getBoolean("AnyHeight"));
    }
}

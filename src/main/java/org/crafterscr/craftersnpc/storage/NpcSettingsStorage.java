package org.crafterscr.craftersnpc.storage;

import org.crafterscr.craftersnpc.Config;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

public class NpcSettingsStorage extends SavedData {
    private static final String DATA_NAME = "craftersnpc_settings";

    private boolean npcDamageEnabled = Config.defaultDamageAllowed();

    public static NpcSettingsStorage get(ServerLevel level) {
        return level.getServer().overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(NpcSettingsStorage::new, NpcSettingsStorage::load), DATA_NAME);
    }

    public static NpcSettingsStorage load(CompoundTag tag, HolderLookup.Provider registries) {
        NpcSettingsStorage storage = new NpcSettingsStorage();
        boolean migrated = NpcDataMigrations.needsMigration(tag);
        NpcDataMigrations.migrateNpcSettingsData(tag);
        if (tag.contains("NpcDamageEnabled")) {
            storage.npcDamageEnabled = tag.getBoolean("NpcDamageEnabled");
        }
        if (migrated) {
            storage.setDirty();
        }
        return storage;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        NpcDataMigrations.writeCurrentVersion(tag);
        tag.putBoolean("NpcDamageEnabled", npcDamageEnabled);
        return tag;
    }

    public boolean isNpcDamageEnabled() {
        return npcDamageEnabled;
    }

    public void setNpcDamageEnabled(boolean npcDamageEnabled) {
        this.npcDamageEnabled = npcDamageEnabled;
        setDirty();
    }
}

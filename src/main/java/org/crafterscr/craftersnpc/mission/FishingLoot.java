package org.crafterscr.craftersnpc.mission;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.serialization.JsonOps;

import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.storage.loot.LootTable;
import net.neoforged.neoforge.common.Tags;

import java.util.HashSet;
import java.util.Set;
import java.util.TreeSet;

/**
 * Lo que puede salir pescando, según las tablas de botín del servidor. Así incluye lo que añaden otros
 * mods y los datapacks. No mira condiciones: algo que solo sale en la jungla también aparece.
 */
final class FishingLoot {
    private FishingLoot() {
    }

    static Set<String> items(MinecraftServer server) {
        Set<String> items = new TreeSet<>();
        addTag(items, Tags.Items.FOODS_RAW_FISH);
        RegistryOps<JsonElement> ops = server.registryAccess().createSerializationContext(JsonOps.INSTANCE);
        Set<ResourceLocation> visited = new HashSet<>();
        for (ResourceLocation table : server.reloadableRegistries().getKeys(Registries.LOOT_TABLE)) {
            if (table.getPath().contains("fishing")) {
                addTable(server, ops, table, visited, items);
            }
        }
        return items;
    }

    private static void addTable(MinecraftServer server, RegistryOps<JsonElement> ops, ResourceLocation id, Set<ResourceLocation> visited, Set<String> items) {
        if (id == null || !visited.add(id)) {
            return;
        }
        LootTable table = server.reloadableRegistries().getLootTable(ResourceKey.create(Registries.LOOT_TABLE, id));
        LootTable.DIRECT_CODEC.encodeStart(ops, table).resultOrPartial(error -> { }).ifPresent(json -> read(server, ops, json, visited, items));
    }

    /** Recorre la tabla buscando objetos, grupos y otras tablas. */
    private static void read(MinecraftServer server, RegistryOps<JsonElement> ops, JsonElement json, Set<ResourceLocation> visited, Set<String> items) {
        if (json.isJsonArray()) {
            json.getAsJsonArray().forEach(element -> read(server, ops, element, visited, items));
            return;
        }
        if (!json.isJsonObject()) {
            return;
        }
        JsonObject object = json.getAsJsonObject();
        switch (text(object, "type")) {
            case "minecraft:item" -> addItem(items, object);
            case "minecraft:loot_table" -> addTable(server, ops, ResourceLocation.tryParse(text(object, "value")), visited, items);
            case "minecraft:tag" -> {
                ResourceLocation tag = ResourceLocation.tryParse(text(object, "name"));
                if (tag != null) {
                    addTag(items, TagKey.create(Registries.ITEM, tag));
                }
            }
            default -> {
            }
        }
        object.entrySet().forEach(entry -> read(server, ops, entry.getValue(), visited, items));
    }

    private static void addItem(Set<String> items, JsonObject entry) {
        String item = text(entry, "name");
        if (!item.isEmpty()) {
            /* En la tabla es un libro normal que se encanta al salir, y entonces ya es otro objeto. */
            boolean enchantedBook = item.equals("minecraft:book") && entry.has("functions") && entry.get("functions").toString().contains("enchant");
            items.add(enchantedBook ? "minecraft:enchanted_book" : item);
        }
    }

    private static void addTag(Set<String> items, TagKey<Item> tag) {
        for (Holder<Item> holder : BuiltInRegistries.ITEM.getTagOrEmpty(tag)) {
            items.add(BuiltInRegistries.ITEM.getKey(holder.value()).toString());
        }
    }

    private static String text(JsonObject object, String key) {
        JsonElement value = object.get(key);
        return value != null && value.isJsonPrimitive() ? value.getAsString() : "";
    }
}

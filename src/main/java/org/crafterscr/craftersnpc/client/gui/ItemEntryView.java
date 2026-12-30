package org.crafterscr.craftersnpc.client.gui;

import org.crafterscr.craftersnpc.gift.NpcGiftData;

import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Cómo se muestra un ítem ("minecraft:apple") o un grupo ("#minecraft:flowers") en las pantallas. */
record ItemEntryView(String key, ItemStack icon, String name, List<String> details, String searchText) {
    private static final int GROUP_PREVIEW = 6;

    static ItemEntryView of(String key) {
        return NpcGiftData.isGroup(key) ? ofGroup(key) : ofItem(key);
    }

    static ItemEntryView ofItem(Item item) {
        ItemStack stack = new ItemStack(item);
        String id = BuiltInRegistries.ITEM.getKey(item).toString();
        String name = stack.getHoverName().getString();
        return new ItemEntryView(id, stack, name, List.of(id), normalize(name + " " + id));
    }

    /** Un ítem concreto del inventario, con sus encantamientos y su nombre. */
    static ItemEntryView ofStack(ItemStack stack, int slot) {
        String id = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
        String name = stack.getHoverName().getString();
        List<String> details = stack.getComponentsPatch().isEmpty() ? List.of(id) : List.of(id, "Con su nombre, encantamientos o desgaste");
        return new ItemEntryView(id + "@" + slot, stack.copyWithCount(1), name, details, normalize(name + " " + id));
    }

    static ItemEntryView ofGroup(TagKey<Item> tag) {
        List<ItemStack> members = new ArrayList<>();
        for (Holder<Item> holder : BuiltInRegistries.ITEM.getTagOrEmpty(tag)) {
            members.add(new ItemStack(holder.value()));
        }
        String key = "#" + tag.location();
        List<String> details = new ArrayList<>();
        details.add(key);
        for (ItemStack member : members.subList(0, Math.min(GROUP_PREVIEW, members.size()))) {
            details.add("- " + member.getHoverName().getString());
        }
        if (members.size() > GROUP_PREVIEW) {
            details.add("y " + (members.size() - GROUP_PREVIEW) + " más");
        }
        ItemStack icon = members.isEmpty() ? new ItemStack(Items.BARRIER) : members.get(0);
        String name = "Grupo " + tag.location().getPath() + " (" + members.size() + ")";
        return new ItemEntryView(key, icon, name, List.copyOf(details), normalize(key));
    }

    private static ItemEntryView ofItem(String key) {
        ResourceLocation id = ResourceLocation.tryParse(key);
        if (id == null || !BuiltInRegistries.ITEM.containsKey(id)) {
            return missing(key);
        }
        return ofItem(BuiltInRegistries.ITEM.get(id));
    }

    private static ItemEntryView ofGroup(String key) {
        ResourceLocation id = ResourceLocation.tryParse(key.substring(1));
        return id == null ? missing(key) : ofGroup(TagKey.create(Registries.ITEM, id));
    }

    /** Por ejemplo, un ítem de un mod que ya no está instalado. */
    private static ItemEntryView missing(String key) {
        return new ItemEntryView(key, new ItemStack(Items.BARRIER), "Ítem no disponible", List.of(key), normalize(key));
    }

    boolean isGroup() {
        return NpcGiftData.isGroup(key);
    }

    /** Minúsculas y sin tildes, para que "carbon" encuentre "Carbón". */
    static String normalize(String text) {
        return Normalizer.normalize(text, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT);
    }
}

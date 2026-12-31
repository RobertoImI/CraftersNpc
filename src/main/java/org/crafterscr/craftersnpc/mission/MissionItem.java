package org.crafterscr.craftersnpc.mission;

import org.crafterscr.craftersnpc.gift.NpcGiftData;

import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Lo que pide una misión: un ítem ("minecraft:apple"), un grupo ("#minecraft:logs")
 * o un objeto exacto con sus datos, como una poción concreta.
 *
 * @param exact objeto exacto, o vacío si basta con que coincida la clave
 */
public record MissionItem(String key, ItemStack exact) {
    public static final MissionItem NONE = new MissionItem("", ItemStack.EMPTY);

    public static MissionItem of(String key) {
        return new MissionItem(key, ItemStack.EMPTY);
    }

    /** Conserva los datos del objeto solo si tiene alguno propio. */
    public static MissionItem of(ItemStack stack) {
        String key = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
        return stack.getComponentsPatch().isEmpty() ? of(key) : new MissionItem(key, stack.copyWithCount(1));
    }

    public boolean isEmpty() {
        return key.isEmpty();
    }

    /** Cuántas cosas distintas acepta, de menos a más: un objeto exacto, un ítem o un grupo. */
    int breadth() {
        return !exact.isEmpty() ? 0 : NpcGiftData.isGroup(key) ? 2 : 1;
    }

    /** Los objetos encantados o con nombre no cuentan, para no quitarle al jugador algo especial. */
    public boolean matches(ItemStack stack) {
        if (stack.isEmpty() || isEmpty()) {
            return false;
        }
        if (!exact.isEmpty()) {
            return ItemStack.isSameItemSameComponents(stack, exact);
        }
        if (stack.isEnchanted() || stack.has(DataComponents.CUSTOM_NAME)) {
            return false;
        }
        if (!NpcGiftData.isGroup(key)) {
            return BuiltInRegistries.ITEM.getKey(stack.getItem()).toString().equals(key);
        }
        ResourceLocation id = ResourceLocation.tryParse(key.substring(1));
        return id != null && stack.is(TagKey.create(Registries.ITEM, id));
    }

    /** Objeto para dibujar. Vacío si ya no existe, por ejemplo al quitar un mod. */
    public ItemStack icon() {
        if (!exact.isEmpty()) {
            return exact;
        }
        ResourceLocation id = ResourceLocation.tryParse(NpcGiftData.isGroup(key) ? key.substring(1) : key);
        if (id == null || isEmpty()) {
            return ItemStack.EMPTY;
        }
        if (NpcGiftData.isGroup(key)) {
            for (Holder<Item> holder : BuiltInRegistries.ITEM.getTagOrEmpty(TagKey.create(Registries.ITEM, id))) {
                return new ItemStack(holder.value());
            }
            return ItemStack.EMPTY;
        }
        return BuiltInRegistries.ITEM.containsKey(id) && BuiltInRegistries.ITEM.get(id) != Items.AIR
                ? new ItemStack(BuiltInRegistries.ITEM.get(id)) : ItemStack.EMPTY;
    }

    public Component displayName() {
        ItemStack icon = icon();
        if (icon.isEmpty()) {
            return Component.literal("objeto no disponible");
        }
        return NpcGiftData.isGroup(key) ? Component.empty().append(icon.getHoverName()).append(" o similar") : icon.getHoverName();
    }

    CompoundTag save(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        tag.putString("Key", key);
        if (!exact.isEmpty()) {
            tag.put("Exact", exact.save(registries));
        }
        return tag;
    }

    static MissionItem load(CompoundTag tag, HolderLookup.Provider registries) {
        String key = tag.getString("Key");
        return key.isEmpty() ? NONE : new MissionItem(key, ItemStack.parseOptional(registries, tag.getCompound("Exact")));
    }
}

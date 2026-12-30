package org.crafterscr.craftersnpc.shop;

import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/**
 * Cálculo de una compra sobre una copia del inventario. El original solo se
 * cambia si todo cabe y todo se puede pagar. La pantalla usa el mismo cálculo
 * para saber si el botón debe estar activo.
 *
 * @param slots inventario resultante; solo es válido si el estado es OK
 */
public record ShopTransaction(Status status, List<ItemStack> slots) {
    public static final int MAX_LOTS = 999;

    public enum Status {
        OK, CANNOT_PAY, NO_SPACE
    }

    public static ShopTransaction calculate(List<ItemStack> inventory, ShopOffer offer, int lots) {
        List<ItemStack> slots = new ArrayList<>(inventory.size());
        for (ItemStack stack : inventory) {
            slots.add(stack.copy());
        }
        for (ShopOffer.Cost cost : offer.costs()) {
            if (!take(slots, cost.item(), (long) cost.amount() * lots)) {
                return new ShopTransaction(Status.CANNOT_PAY, List.of());
            }
        }
        if (!give(slots, offer.goods(), (long) offer.amount() * lots)) {
            return new ShopTransaction(Status.NO_SPACE, List.of());
        }
        return new ShopTransaction(Status.OK, slots);
    }

    /** Compras que puede hacer de una vez con lo que tiene, su espacio y las existencias. */
    public static int maxLots(List<ItemStack> inventory, ShopOffer offer) {
        int high = offer.remaining() == ShopOffer.UNLIMITED ? MAX_LOTS : Math.min(MAX_LOTS, offer.remaining());
        int low = 0;
        while (low < high) {
            int middle = (low + high + 1) / 2;
            if (calculate(inventory, offer, middle).status() == Status.OK) {
                low = middle;
            } else {
                high = middle - 1;
            }
        }
        return low;
    }

    public static int count(List<ItemStack> inventory, ItemStack item) {
        int total = 0;
        for (ItemStack stack : inventory) {
            if (matches(stack, item)) {
                total += stack.getCount();
            }
        }
        return total;
    }

    public static boolean matches(ItemStack stack, ItemStack item) {
        return !stack.isEmpty() && ItemStack.isSameItemSameComponents(stack, item);
    }

    private static boolean take(List<ItemStack> slots, ItemStack item, long amount) {
        long missing = amount;
        for (int index = 0; index < slots.size() && missing > 0; index++) {
            ItemStack stack = slots.get(index);
            if (matches(stack, item)) {
                int taken = (int) Math.min(missing, stack.getCount());
                missing -= taken;
                slots.set(index, taken == stack.getCount() ? ItemStack.EMPTY : stack.copyWithCount(stack.getCount() - taken));
            }
        }
        return missing == 0;
    }

    /** Primero completa montones existentes y luego usa casillas vacías. */
    private static boolean give(List<ItemStack> slots, ItemStack item, long amount) {
        int stackLimit = Math.max(1, item.getMaxStackSize());
        long missing = amount;
        for (int index = 0; index < slots.size() && missing > 0; index++) {
            ItemStack stack = slots.get(index);
            if (matches(stack, item) && stack.getCount() < stackLimit) {
                int added = (int) Math.min(missing, stackLimit - stack.getCount());
                missing -= added;
                slots.set(index, stack.copyWithCount(stack.getCount() + added));
            }
        }
        for (int index = 0; index < slots.size() && missing > 0; index++) {
            if (slots.get(index).isEmpty()) {
                int added = (int) Math.min(missing, stackLimit);
                missing -= added;
                slots.set(index, item.copyWithCount(added));
            }
        }
        return missing == 0;
    }
}

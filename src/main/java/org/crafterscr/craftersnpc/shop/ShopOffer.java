package org.crafterscr.craftersnpc.shop;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/**
 * Un producto tal como lo ve el jugador, con el precio ya calculado.
 *
 * @param amount cantidad que se recibe en cada compra
 * @param remaining compras que quedan, o UNLIMITED
 * @param limited si al agotarse no vuelve nunca
 * @param restockAt hora del servidor en que vuelve, en milisegundos; 0 si no está agotado o no vuelve
 * @param signature identifica producto y precio; si cambia mientras la ventana está abierta, no se cobra
 */
public record ShopOffer(int id, ItemStack goods, int amount, List<Cost> costs, int remaining, boolean limited, long restockAt, int signature) {
    public static final int UNLIMITED = -1;

    /** @param normalAmount precio sin oferta */
    public record Cost(ItemStack item, int amount, int normalAmount) {
        public boolean isReduced() {
            return amount < normalAmount;
        }

        private int percentOff() {
            return Math.round(100.0F * (normalAmount - amount) / normalAmount);
        }
    }

    static ShopOffer create(int id, ItemStack goods, int amount, List<Cost> costs, int remaining, boolean limited, long restockAt, HolderLookup.Provider registries) {
        /* Sobre el texto y no sobre CompoundTag.hashCode(), donde dos precios distintos pueden coincidir. */
        int signature = new ShopOffer(id, goods, amount, costs, 0, false, 0L, 0).save(registries).toString().hashCode();
        return new ShopOffer(id, goods, amount, costs, remaining, limited, restockAt, signature);
    }

    public boolean isSoldOut() {
        return remaining == 0;
    }

    /** Etiqueta de oferta, o vacío. Con dos ítems rebajados distinto no hay un porcentaje único. */
    public String saleLabel() {
        List<Integer> percents = costs.stream().map(Cost::percentOff).distinct().toList();
        if (costs.stream().noneMatch(Cost::isReduced)) {
            return "";
        }
        return percents.size() == 1 && percents.get(0) > 0 ? "-" + percents.get(0) + "%" : "Oferta";
    }

    private CompoundTag save(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        tag.putInt("Id", id);
        tag.put("Goods", goods.save(registries));
        tag.putInt("Amount", amount);
        tag.putInt("Remaining", remaining);
        tag.putBoolean("Limited", limited);
        tag.putLong("RestockAt", restockAt);
        tag.putInt("Signature", signature);
        ListTag list = new ListTag();
        for (Cost cost : costs) {
            CompoundTag costTag = new CompoundTag();
            costTag.put("Item", cost.item().save(registries));
            costTag.putInt("Amount", cost.amount());
            costTag.putInt("Normal", cost.normalAmount());
            list.add(costTag);
        }
        tag.put("Costs", list);
        return tag;
    }

    public static CompoundTag saveAll(List<ShopOffer> offers, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        offers.forEach(offer -> list.add(offer.save(registries)));
        CompoundTag tag = new CompoundTag();
        tag.put("Offers", list);
        return tag;
    }

    public static List<ShopOffer> loadAll(CompoundTag tag, HolderLookup.Provider registries) {
        List<ShopOffer> offers = new ArrayList<>();
        for (Tag value : tag.getList("Offers", Tag.TAG_COMPOUND)) {
            CompoundTag offerTag = (CompoundTag) value;
            List<Cost> costs = new ArrayList<>();
            for (Tag costValue : offerTag.getList("Costs", Tag.TAG_COMPOUND)) {
                CompoundTag costTag = (CompoundTag) costValue;
                costs.add(new Cost(ItemStack.parseOptional(registries, costTag.getCompound("Item")), costTag.getInt("Amount"), costTag.getInt("Normal")));
            }
            offers.add(new ShopOffer(offerTag.getInt("Id"), ItemStack.parseOptional(registries, offerTag.getCompound("Goods")),
                    offerTag.getInt("Amount"), List.copyOf(costs), offerTag.getInt("Remaining"),
                    offerTag.getBoolean("Limited"), offerTag.getLong("RestockAt"), offerTag.getInt("Signature")));
        }
        return offers;
    }
}

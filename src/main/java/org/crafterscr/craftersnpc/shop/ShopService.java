package org.crafterscr.craftersnpc.shop;

import org.crafterscr.craftersnpc.entity.CnpcEntity;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;

import java.util.List;

/** Compras. El servidor vuelve a comprobar todo, sin confiar en lo que muestra la pantalla del jugador. */
public final class ShopService {
    private ShopService() {
    }

    public record Result(boolean success, String message) {
        private static Result fail(String message) {
            return new Result(false, message);
        }
    }

    public static Result buy(CnpcEntity npc, ServerPlayer player, int productId, int lots, int signature) {
        NpcShop shop = npc.getShop();
        NpcShop.Product product = shop.find(productId);
        if (!shop.isEnabled() || product == null || !product.isForSale()) {
            return Result.fail("Ese producto ya no se vende.");
        }
        if (lots < 1 || lots > ShopTransaction.MAX_LOTS) {
            return Result.fail("Cantidad no válida.");
        }

        long now = System.currentTimeMillis();
        ShopOffer offer = shop.offer(product, player.getUUID(), now, npc.registryAccess());
        if (offer.signature() != signature) {
            return Result.fail("El precio cambió. Revísalo.");
        }
        if (offer.isSoldOut()) {
            return Result.fail("Se agotó.");
        }
        if (offer.remaining() != ShopOffer.UNLIMITED && offer.remaining() < lots) {
            return Result.fail("Solo quedan " + offer.remaining() + ".");
        }

        List<ItemStack> inventory = player.getInventory().items;
        ShopTransaction transaction = ShopTransaction.calculate(inventory, offer, lots);
        if (transaction.status() == ShopTransaction.Status.CANNOT_PAY) {
            return Result.fail("No te alcanza.");
        }
        if (transaction.status() == ShopTransaction.Status.NO_SPACE) {
            return Result.fail("No tienes espacio.");
        }

        for (int index = 0; index < inventory.size(); index++) {
            inventory.set(index, transaction.slots().get(index));
        }
        player.getInventory().setChanged();
        player.inventoryMenu.broadcastChanges();
        product.recordSale(player.getUUID(), lots, now);
        /* Aviso de compra; solo lo oye quien compra. */
        player.playNotifySound(SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.PLAYERS, 0.5F, 1.2F);
        return new Result(true, "¡Gracias por tu compra!");
    }
}

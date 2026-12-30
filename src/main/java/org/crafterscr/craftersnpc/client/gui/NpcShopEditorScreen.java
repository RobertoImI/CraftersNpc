package org.crafterscr.craftersnpc.client.gui;

import org.crafterscr.craftersnpc.network.OpenNpcShopEditorPayload;
import org.crafterscr.craftersnpc.network.SaveNpcShopPayload;
import org.crafterscr.craftersnpc.shop.NpcShop;
import org.crafterscr.craftersnpc.shop.NpcShop.Price;
import org.crafterscr.craftersnpc.shop.NpcShop.Product;
import org.crafterscr.craftersnpc.shop.NpcShop.RestockUnit;
import org.crafterscr.craftersnpc.shop.NpcShop.StockMode;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.List;
import java.util.function.Consumer;

/**
 * Editor de la tienda: lista de productos a la izquierda y el elegido a la
 * derecha, por pasos. Solo aparecen las opciones que hacen falta.
 */
public class NpcShopEditorScreen extends PanelScreen {
    private static final int LIST_ROW = 20;
    /** Columna donde empiezan los controles, después de la etiqueta. */
    private static final int LABEL_WIDTH = 46;
    private static final int GOODS_Y = 0;
    private static final int PRICE_Y = 23;
    private static final int STOCK_Y = 48;
    private static final int SHARE_Y = 67;
    private static final int RESTOCK_Y = 86;
    private static final int SALE_Y = 111;
    private static final int SALE_PRICE_Y = 130;

    private final int entityId;
    private final NpcShop shop;
    /** Hora fija para comparar cambios; las fechas se guardan relativas a ella. */
    private final long openedAt = System.currentTimeMillis();
    private final CompoundTag savedState;
    private Product selected;
    private int scroll;
    private ItemStack hovered = ItemStack.EMPTY;

    public NpcShopEditorScreen(OpenNpcShopEditorPayload payload) {
        super(Component.literal("Tienda de " + payload.npcName()));
        this.entityId = payload.entityId();
        this.shop = NpcShop.loadFromEditor(payload.data(), registries(), openedAt);
        this.savedState = shop.saveForEditor(registries(), openedAt);
        this.selected = shop.products().isEmpty() ? null : shop.products().get(0);
    }

    private static HolderLookup.Provider registries() {
        return Minecraft.getInstance().level.registryAccess();
    }

    private int listWidth() {
        return contentWidth < 320 ? 92 : 122;
    }

    private int editorX() {
        return contentX + listWidth() + 6;
    }

    private int editorWidth() {
        return contentX + contentWidth - editorX();
    }

    private int controlsX() {
        return editorX() + LABEL_WIDTH;
    }

    private int priceX(int index) {
        return controlsX() + index * 60;
    }

    private int visibleRows() {
        return Math.max(1, (contentHeight - 18) / LIST_ROW);
    }

    // ---- Construcción ----

    @Override
    protected void build() {
        FlatButton toggle = new FlatButton(left + panelWidth - 90, top + 5, 82, 15, shop.isEnabled() ? "Abierta" : "Cerrada", shop.isEnabled(), button -> {
            shop.setEnabled(!shop.isEnabled());
            rebuild();
        });
        toggle.setTooltip(tooltip("Cerrada no vende nada, pero conserva sus productos."));
        addRenderableWidget(toggle);

        FlatButton add = new FlatButton(contentX, contentY + contentHeight - 15, listWidth(), 15, "+ Producto", false, button -> pick("¿Qué va a vender?", item -> {
            Product product = shop.addProduct(item);
            if (product != null) {
                selected = product;
                scroll = shop.products().size();
            }
        }));
        add.active = shop.products().size() < NpcShop.MAX_PRODUCTS;
        addRenderableWidget(add);

        if (selected != null) {
            buildGoodsAndPrice(selected);
            buildStock(selected);
            buildSale(selected);
            addRenderableWidget(new FlatButton(contentX + contentWidth - 90, contentY + contentHeight - 15, 90, 15, "Quitar producto", false, button -> {
                shop.products().remove(selected);
                selected = shop.products().isEmpty() ? null : shop.products().get(0);
                rebuild();
            }));
        }
    }

    private void buildGoodsAndPrice(Product product) {
        numberBox(controlsX() + 20, contentY + GOODS_Y + 1, 32, product.amount(), NpcShop.MAX_AMOUNT, "Cantidad que entrega", product::setAmount);
        for (int index = 0; index < product.prices().size(); index++) {
            Price price = product.prices().get(index);
            numberBox(priceX(index) + 20, contentY + PRICE_Y + 1, 32, price.amount(), NpcShop.MAX_AMOUNT, "Precio", value -> {
                price.setAmount(value);
                if (!product.hasSale()) {
                    price.setSaleAmount(value);
                }
            });
        }
        if (product.prices().size() == NpcShop.MAX_PRICES) {
            FlatButton remove = new FlatButton(priceX(NpcShop.MAX_PRICES) - 5, contentY + PRICE_Y + 1, 13, 16, "x", false, button -> {
                product.prices().remove(NpcShop.MAX_PRICES - 1);
                rebuild();
            });
            remove.setTooltip(tooltip("Quitar el segundo ítem del precio."));
            addRenderableWidget(remove);
        }
    }

    private void buildStock(Product product) {
        int x = controlsX();
        FlatButton mode = new FlatButton(x, contentY + STOCK_Y, 72, 16, product.stockMode().displayName(), product.stockMode() != StockMode.ALWAYS, button -> {
            product.setStockMode(next(StockMode.values(), product.stockMode()));
            rebuild();
        });
        mode.setTooltip(tooltip(switch (product.stockMode()) {
            case ALWAYS -> "Nunca se acaba. Clic para cambiar.";
            case RESTOCK -> "Se agota y vuelve a llenarse después de un tiempo. Clic para cambiar.";
            case ONCE -> "Cuando se vende todo, no vuelve. Se muestra como Limitado. Clic para cambiar.";
        }));
        addRenderableWidget(mode);
        if (product.stockMode() == StockMode.ALWAYS) {
            return;
        }

        numberBox(x + 75, contentY + STOCK_Y, 32, product.stock(), NpcShop.MAX_AMOUNT, "Existencias", product::setStock);
        FlatButton share = new FlatButton(x, contentY + SHARE_Y, 72, 16, product.isPerPlayer() ? "Por jugador" : "Para todos", product.isPerPlayer(), button -> {
            product.setPerPlayer(!product.isPerPlayer());
            rebuild();
        });
        share.setTooltip(tooltip(product.isPerPlayer() ? "Cada jugador tiene sus propias existencias." : "Las existencias se comparten entre todos los jugadores."));
        addRenderableWidget(share);
        FlatButton refill = new FlatButton(x + 75, contentY + SHARE_Y, 64, 16, "Llenar ya", false, button -> product.refill());
        refill.setTooltip(tooltip("Vuelve a poner todas las existencias al guardar."));
        addRenderableWidget(refill);

        if (product.stockMode() == StockMode.RESTOCK) {
            numberBox(x + 26, contentY + RESTOCK_Y, 24, product.restockTime(), NpcShop.MAX_RESTOCK_TIME, "Tiempo de recarga", product::setRestockTime);
            FlatButton unit = new FlatButton(x + 53, contentY + RESTOCK_Y, 50, 16, product.restockUnit().displayName(), false, button -> {
                product.setRestockUnit(next(RestockUnit.values(), product.restockUnit()));
                rebuild();
            });
            unit.setTooltip(tooltip("Tiempo real desde la primera compra. El jugador ve la cuenta regresiva solo cuando se agota."));
            addRenderableWidget(unit);
        }
    }

    private void buildSale(Product product) {
        int x = controlsX();
        FlatButton toggle = new FlatButton(x, contentY + SALE_Y, 34, 16, product.hasSale() ? "Sí" : "No", product.hasSale(), button -> {
            product.setSale(!product.hasSale());
            rebuild();
        });
        toggle.active = !product.prices().isEmpty();
        addRenderableWidget(toggle);
        if (!product.hasSale()) {
            return;
        }
        numberBox(x + 66, contentY + SALE_Y, 24, product.saleHoursLeft(openedAt), NpcShop.MAX_SALE_HOURS, "Horas de oferta",
                hours -> product.setSaleHours(hours, openedAt)).setTooltip(tooltip("Horas reales que dura. 0 = hasta que la quites."));
        for (int index = 0; index < product.prices().size(); index++) {
            Price price = product.prices().get(index);
            numberBox(priceX(index) + 20, contentY + SALE_PRICE_Y, 32, price.saleAmount(), NpcShop.MAX_AMOUNT, "Precio de oferta", price::setSaleAmount);
        }
    }

    private void pick(String title, Consumer<ItemStack> onPick) {
        Minecraft.getInstance().setScreen(ItemPickerScreen.stack(this, title, onPick));
    }

    private static Tooltip tooltip(String text) {
        return Tooltip.create(Component.literal(text));
    }

    private static <T extends Enum<T>> T next(T[] values, T current) {
        return values[(current.ordinal() + 1) % values.length];
    }

    // ---- Dibujo ----

    @Override
    protected void renderContent(GuiGraphics graphics, int mouseX, int mouseY) {
        hovered = ItemStack.EMPTY;
        renderList(graphics, mouseX, mouseY);
        if (selected == null) {
            NpcUiTheme.label(graphics, font, shorten("Pulsa + Producto para empezar.", editorWidth()), editorX() + 4, contentY + 6);
            return;
        }
        renderProduct(graphics, selected, mouseX, mouseY);
    }

    private void renderList(GuiGraphics graphics, int mouseX, int mouseY) {
        List<Product> products = shop.products();
        int rows = visibleRows();
        scroll = Math.max(0, Math.min(Math.max(0, products.size() - rows), scroll));
        graphics.fill(contentX, contentY, contentX + listWidth(), contentY + contentHeight - 17, NpcUiTheme.PANEL_INNER);
        for (int index = scroll; index < Math.min(products.size(), scroll + rows); index++) {
            Product product = products.get(index);
            int y = contentY + (index - scroll) * LIST_ROW;
            Zone zone = new Zone(contentX, y, listWidth(), LIST_ROW, () -> {
                selected = product;
                rebuild();
            });
            zones.add(zone);
            boolean active = product == selected;
            if (active || zone.contains(mouseX, mouseY)) {
                graphics.fill(contentX, y, contentX + listWidth(), y + LIST_ROW, active ? 0xFF2F5F5A : 0xFF3A4456);
            }
            graphics.renderItem(product.goods(), contentX + 2, y + 2);
            if (zone.contains(mouseX, mouseY)) {
                hovered = product.goods();
            }
            int color = !product.isForSale() ? NpcUiTheme.WARNING : active ? NpcUiTheme.TEXT : NpcUiTheme.MUTED;
            graphics.drawString(font, shorten(product.goods().getHoverName().getString(), listWidth() - 25), contentX + 21, y + 6, color, false);
        }
    }

    private void renderProduct(GuiGraphics graphics, Product product, int mouseX, int mouseY) {
        int x = editorX();
        graphics.fill(x, contentY + STOCK_Y - 4, contentX + contentWidth, contentY + STOCK_Y - 3, NpcUiTheme.BORDER);
        graphics.fill(x, contentY + SALE_Y - 4, contentX + contentWidth, contentY + SALE_Y - 3, NpcUiTheme.BORDER);

        NpcUiTheme.label(graphics, font, "Vende", x, contentY + GOODS_Y + 5);
        itemSlot(graphics, controlsX(), contentY + GOODS_Y, product.goods(), mouseX, mouseY, () -> pick("¿Qué va a vender?", product::setGoods));
        int nameX = controlsX() + 57;
        graphics.drawString(font, shorten(product.goods().getHoverName().getString(), contentX + contentWidth - nameX), nameX, contentY + GOODS_Y + 5, NpcUiTheme.TEXT, false);

        NpcUiTheme.label(graphics, font, "Cuesta", x, contentY + PRICE_Y + 5);
        List<Price> prices = product.prices();
        for (int index = 0; index < prices.size(); index++) {
            Price price = prices.get(index);
            itemSlot(graphics, priceX(index), contentY + PRICE_Y, price.item(), mouseX, mouseY, () -> pick("¿Con qué se paga?", price::setItem));
        }
        if (prices.size() < NpcShop.MAX_PRICES) {
            int addX = priceX(prices.size());
            NpcUiTheme.slot(graphics, addX, contentY + PRICE_Y, NpcUiTheme.BORDER);
            graphics.drawString(font, "+", addX + 6, contentY + PRICE_Y + 5, NpcUiTheme.ACCENT, false);
            zones.add(new Zone(addX, contentY + PRICE_Y, 18, 18, () -> pick("¿Con qué se paga?", item -> product.addPrice(item, 1))));
            graphics.drawString(font, shorten(prices.isEmpty() ? "Elige con qué se paga" : "otro ítem", contentX + contentWidth - addX - 23),
                    addX + 23, contentY + PRICE_Y + 5, prices.isEmpty() ? NpcUiTheme.WARNING : 0xFF7E8796, false);
        }

        NpcUiTheme.label(graphics, font, "Stock", x, contentY + STOCK_Y + 4);
        if (product.stockMode() != StockMode.ALWAYS) {
            NpcUiTheme.label(graphics, font, shorten(remainingText(product), contentX + contentWidth - controlsX() - 111), controlsX() + 111, contentY + STOCK_Y + 4);
        }
        if (product.stockMode() == StockMode.RESTOCK) {
            NpcUiTheme.label(graphics, font, "Vuelve", x, contentY + RESTOCK_Y + 4);
            NpcUiTheme.label(graphics, font, "cada", controlsX(), contentY + RESTOCK_Y + 4);
        }

        NpcUiTheme.label(graphics, font, "Oferta", x, contentY + SALE_Y + 4);
        if (product.hasSale()) {
            NpcUiTheme.label(graphics, font, "dura", controlsX() + 40, contentY + SALE_Y + 4);
            String duration = product.saleHoursLeft(openedAt) == 0 ? "h: sin fin" : "horas";
            NpcUiTheme.label(graphics, font, shorten(duration, contentX + contentWidth - controlsX() - 94), controlsX() + 94, contentY + SALE_Y + 4);
            NpcUiTheme.label(graphics, font, "a solo", x, contentY + SALE_PRICE_Y + 4);
            for (int index = 0; index < prices.size(); index++) {
                graphics.renderItem(prices.get(index).item(), priceX(index) + 1, contentY + SALE_PRICE_Y);
            }
        }
    }

    private String remainingText(Product product) {
        return product.isPerPlayer() ? "" : "hay " + product.remaining(null, openedAt);
    }

    private void itemSlot(GuiGraphics graphics, int x, int y, ItemStack stack, int mouseX, int mouseY, Runnable onClick) {
        Zone zone = new Zone(x, y, 18, 18, onClick);
        zones.add(zone);
        boolean over = zone.contains(mouseX, mouseY);
        NpcUiTheme.slot(graphics, x, y, over ? NpcUiTheme.ACCENT : NpcUiTheme.BORDER);
        graphics.renderItem(stack, x + 1, y + 1);
        if (over) {
            hovered = stack;
        }
    }

    @Override
    protected void renderOverlay(GuiGraphics graphics, int mouseX, int mouseY) {
        if (!hovered.isEmpty()) {
            graphics.renderTooltip(font, hovered, mouseX, mouseY);
        }
    }

    @Override
    protected String footerHint() {
        if (!shop.isEnabled()) {
            return "Cerrada: los jugadores no pueden comprar.";
        }
        boolean missingPrice = shop.products().stream().anyMatch(product -> !product.isForSale());
        return missingPrice ? "En amarillo: falta el precio, no se muestra." : "Clic en un ítem para cambiarlo.";
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double deltaX, double deltaY) {
        if (mouseX < editorX()) {
            scroll -= (int) Math.signum(deltaY);
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, deltaX, deltaY);
    }

    @Override
    protected boolean hasChanges() {
        return !shop.saveForEditor(registries(), openedAt).equals(savedState);
    }

    @Override
    protected void save() {
        PacketDistributor.sendToServer(new SaveNpcShopPayload(entityId, shop.saveForEditor(registries(), openedAt)));
        closeNow();
    }
}

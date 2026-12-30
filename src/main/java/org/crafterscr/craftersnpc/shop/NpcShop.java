package org.crafterscr.craftersnpc.shop;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Tienda de un NPC: productos con precio, existencias y oferta.
 *
 * <p>Los tiempos son reales, en milisegundos, y siguen contando con el
 * servidor apagado. Los métodos reciben la hora para poder probarse.</p>
 */
public class NpcShop {
    public static final int MAX_PRODUCTS = 64;
    public static final int MAX_PRICES = 2;
    public static final int MAX_AMOUNT = 9999;
    public static final int MAX_RESTOCK_TIME = 999;
    public static final int MAX_SALE_HOURS = 999;
    private static final long HOUR_MILLIS = 3_600_000L;

    public enum StockMode {
        ALWAYS("Siempre"), RESTOCK("Se repone"), ONCE("Única vez");

        private final String displayName;

        StockMode(String displayName) {
            this.displayName = displayName;
        }

        public String displayName() {
            return displayName;
        }
    }

    public enum RestockUnit {
        MINUTES("minutos", 60_000L), HOURS("horas", HOUR_MILLIS), DAYS("días", 24L * HOUR_MILLIS);

        private final String displayName;
        private final long millis;

        RestockUnit(String displayName, long millis) {
            this.displayName = displayName;
            this.millis = millis;
        }

        public String displayName() {
            return displayName;
        }
    }

    /** Una parte del precio. Se cobra el ítem exacto: uno con encantamientos o nombre no cuenta como uno normal. */
    public static final class Price {
        private ItemStack item;
        private int amount;
        private int saleAmount;

        private Price(ItemStack item, int amount, int saleAmount) {
            this.item = item.copyWithCount(1);
            setAmount(amount);
            setSaleAmount(saleAmount);
        }

        public ItemStack item() {
            return item;
        }

        public void setItem(ItemStack item) {
            this.item = item.copyWithCount(1);
        }

        public int amount() {
            return amount;
        }

        public void setAmount(int value) {
            amount = clamp(value, 1, MAX_AMOUNT);
        }

        public int saleAmount() {
            return saleAmount;
        }

        public void setSaleAmount(int value) {
            saleAmount = clamp(value, 1, MAX_AMOUNT);
        }

        /** Una oferta nunca cobra más que el precio normal. */
        private int current(boolean onSale) {
            return onSale ? Math.min(amount, saleAmount) : amount;
        }
    }

    /** Ventas desde la última recarga. El reloj empieza con la primera. */
    private static final class Sales {
        private int count;
        private long since;
    }

    public static final class Product {
        private final int id;
        private final List<Price> prices = new ArrayList<>();
        private final Map<UUID, Sales> salesByPlayer = new HashMap<>();
        private Sales sharedSales = new Sales();
        private ItemStack goods;
        private int amount = 1;
        private StockMode stockMode = StockMode.ALWAYS;
        private int stock = 10;
        private boolean perPlayer;
        private int restockTime = 24;
        private RestockUnit restockUnit = RestockUnit.HOURS;
        private boolean sale;
        /** 0 = hasta que se quite. */
        private long saleEndsAt;
        /** Petición del editor para rellenar las existencias al guardar. */
        private boolean refillRequested;

        private Product(int id, ItemStack goods) {
            this.id = id;
            this.goods = goods.copyWithCount(1);
        }

        public int id() {
            return id;
        }

        public ItemStack goods() {
            return goods;
        }

        public void setGoods(ItemStack goods) {
            this.goods = goods.copyWithCount(1);
        }

        /** Cantidad que se recibe en cada compra. */
        public int amount() {
            return amount;
        }

        public void setAmount(int value) {
            amount = clamp(value, 1, MAX_AMOUNT);
        }

        public List<Price> prices() {
            return prices;
        }

        public void addPrice(ItemStack item, int priceAmount) {
            if (prices.size() < MAX_PRICES) {
                prices.add(new Price(item, priceAmount, priceAmount));
            }
        }

        /** Sin precio no se muestra a los jugadores, para no regalarlo por error. */
        public boolean isForSale() {
            return !goods.isEmpty() && !prices.isEmpty();
        }

        public StockMode stockMode() {
            return stockMode;
        }

        public void setStockMode(StockMode mode) {
            stockMode = mode;
        }

        /** Compras disponibles antes de agotarse. */
        public int stock() {
            return stock;
        }

        public void setStock(int value) {
            stock = clamp(value, 1, MAX_AMOUNT);
        }

        public boolean isPerPlayer() {
            return perPlayer;
        }

        public void setPerPlayer(boolean value) {
            perPlayer = value;
        }

        public int restockTime() {
            return restockTime;
        }

        public void setRestockTime(int value) {
            restockTime = clamp(value, 1, MAX_RESTOCK_TIME);
        }

        public RestockUnit restockUnit() {
            return restockUnit;
        }

        public void setRestockUnit(RestockUnit unit) {
            restockUnit = unit;
        }

        public boolean hasSale() {
            return sale;
        }

        public void setSale(boolean value) {
            sale = value;
            saleEndsAt = 0L;
            if (value) {
                for (Price price : prices) {
                    if (price.saleAmount >= price.amount) {
                        price.setSaleAmount(price.amount * 3 / 4);
                    }
                }
            }
        }

        /** Horas que le quedan a la oferta, redondeadas hacia arriba; 0 = sin fecha de fin. */
        public int saleHoursLeft(long now) {
            return saleEndsAt == 0L ? 0 : (int) Math.max(1L, Math.ceilDiv(saleEndsAt - now, HOUR_MILLIS));
        }

        public void setSaleHours(int hours, long now) {
            saleEndsAt = hours <= 0 ? 0L : now + Math.min(MAX_SALE_HOURS, hours) * HOUR_MILLIS;
        }

        public boolean isOnSale(long now) {
            return sale && (saleEndsAt == 0L || now < saleEndsAt)
                    && prices.stream().anyMatch(price -> price.saleAmount < price.amount);
        }

        /** Compras que quedan, o ShopOffer.UNLIMITED. */
        public int remaining(UUID player, long now) {
            if (stockMode == StockMode.ALWAYS) {
                return ShopOffer.UNLIMITED;
            }
            Sales sales = perPlayer ? salesByPlayer.get(player) : sharedSales;
            if (sales == null) {
                return stock;
            }
            refreshClock(sales, now);
            return Math.max(0, stock - sales.count);
        }

        /** Hora en que vuelve un producto agotado, o 0 si todavía queda o no se repone. */
        private long restockAt(UUID player, long now) {
            if (stockMode != StockMode.RESTOCK || remaining(player, now) > 0) {
                return 0L;
            }
            Sales sales = perPlayer ? salesByPlayer.get(player) : sharedSales;
            return sales.since + restockTime * restockUnit.millis;
        }

        void recordSale(UUID player, int lots, long now) {
            if (stockMode == StockMode.ALWAYS) {
                return;
            }
            Sales sales = perPlayer ? salesByPlayer.computeIfAbsent(player, key -> new Sales()) : sharedSales;
            refreshClock(sales, now);
            if (sales.count == 0) {
                sales.since = now;
            }
            sales.count += lots;
        }

        /** Al cumplirse el tiempo vuelve todo lo vendido. */
        private void refreshClock(Sales sales, long now) {
            if (stockMode != StockMode.RESTOCK || sales.count == 0) {
                return;
            }
            if (now < sales.since) {
                /* El reloj del equipo se atrasó: sin esto la espera se alargaría. */
                sales.since = now;
            } else if (now - sales.since >= restockTime * restockUnit.millis) {
                sales.count = 0;
            }
        }

        public void refill() {
            sharedSales = new Sales();
            salesByPlayer.clear();
            refillRequested = true;
        }
    }

    private final List<Product> products = new ArrayList<>();
    private boolean enabled;
    /** Nunca se reutiliza un ID, para que un producto nuevo no herede ventas de uno borrado. */
    private int nextId = 1;

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean value) {
        enabled = value;
    }

    /** Abierta y con algo que vender. */
    public boolean isOpen() {
        return enabled && products.stream().anyMatch(Product::isForSale);
    }

    public List<Product> products() {
        return products;
    }

    /** Devuelve null si ya se llegó al máximo. */
    public Product addProduct(ItemStack goods) {
        if (products.size() >= MAX_PRODUCTS) {
            return null;
        }
        Product product = new Product(nextId++, goods);
        products.add(product);
        return product;
    }

    public Product find(int id) {
        for (Product product : products) {
            if (product.id == id) {
                return product;
            }
        }
        return null;
    }

    public void refillAll() {
        products.forEach(Product::refill);
        products.forEach(product -> product.refillRequested = false);
    }

    /** Lo que ve un jugador concreto en este momento. */
    public List<ShopOffer> offers(UUID player, long now, HolderLookup.Provider registries) {
        List<ShopOffer> offers = new ArrayList<>();
        for (Product product : products) {
            if (product.isForSale()) {
                offers.add(offer(product, player, now, registries));
            }
        }
        return offers;
    }

    ShopOffer offer(Product product, UUID player, long now, HolderLookup.Provider registries) {
        boolean onSale = product.isOnSale(now);
        List<ShopOffer.Cost> costs = product.prices.stream()
                .map(price -> new ShopOffer.Cost(price.item, price.current(onSale), price.amount))
                .toList();
        return ShopOffer.create(product.id, product.goods, product.amount, costs, product.remaining(player, now),
                product.stockMode == StockMode.ONCE, product.restockAt(player, now), registries);
    }

    /** Conserva las ventas al guardar desde el editor, salvo en lo que se pidió rellenar. */
    public NpcShop keepSalesFrom(NpcShop previous) {
        for (Product product : products) {
            Product old = previous.find(product.id);
            product.sharedSales = old == null || product.refillRequested ? new Sales() : old.sharedSales;
            product.salesByPlayer.clear();
            if (old != null && !product.refillRequested) {
                product.salesByPlayer.putAll(old.salesByPlayer);
            }
            product.refillRequested = false;
        }
        nextId = Math.max(nextId, previous.nextId);
        return this;
    }

    // ---- Guardado ----

    /** Para el disco: incluye las ventas de cada jugador. */
    public CompoundTag save(HolderLookup.Provider registries) {
        return save(registries, 0L, true);
    }

    /**
     * Para enviarlo por red. Las fechas viajan relativas a {@code now}, así no
     * importa que el reloj del jugador y el del servidor no coincidan.
     */
    public CompoundTag saveForEditor(HolderLookup.Provider registries, long now) {
        return save(registries, now, false);
    }

    private CompoundTag save(HolderLookup.Provider registries, long origin, boolean withPlayers) {
        CompoundTag tag = new CompoundTag();
        tag.putBoolean("Enabled", enabled);
        tag.putInt("NextId", nextId);
        ListTag list = new ListTag();
        for (Product product : products) {
            if (!product.goods.isEmpty()) {
                list.add(saveProduct(product, registries, origin, withPlayers));
            }
        }
        tag.put("Products", list);
        return tag;
    }

    private static CompoundTag saveProduct(Product product, HolderLookup.Provider registries, long origin, boolean withPlayers) {
        CompoundTag tag = new CompoundTag();
        tag.putInt("Id", product.id);
        tag.put("Goods", product.goods.save(registries));
        tag.putInt("Amount", product.amount);
        ListTag prices = new ListTag();
        for (Price price : product.prices) {
            CompoundTag priceTag = new CompoundTag();
            priceTag.put("Item", price.item.save(registries));
            priceTag.putInt("Amount", price.amount);
            priceTag.putInt("SaleAmount", price.saleAmount);
            prices.add(priceTag);
        }
        tag.put("Prices", prices);
        tag.putString("StockMode", product.stockMode.name());
        tag.putInt("Stock", product.stock);
        tag.putBoolean("PerPlayer", product.perPlayer);
        tag.putInt("RestockTime", product.restockTime);
        tag.putString("RestockUnit", product.restockUnit.name());
        /* Una oferta vencida se muestra apagada en el editor. En el disco origin es 0 y nunca coincide. */
        boolean expired = product.saleEndsAt != 0L && product.saleEndsAt <= origin;
        tag.putBoolean("Sale", product.sale && !expired);
        if (product.saleEndsAt != 0L && !expired) {
            tag.putLong("SaleEnds", product.saleEndsAt - origin);
        }
        if (product.refillRequested) {
            tag.putBoolean("Refill", true);
        }
        if (product.sharedSales.count > 0) {
            tag.put("Sales", saveSales(product.sharedSales, origin));
        }
        if (withPlayers) {
            ListTag players = new ListTag();
            product.salesByPlayer.forEach((player, sales) -> {
                if (sales.count > 0) {
                    CompoundTag salesTag = saveSales(sales, origin);
                    salesTag.putUUID("Player", player);
                    players.add(salesTag);
                }
            });
            tag.put("PlayerSales", players);
        }
        return tag;
    }

    private static CompoundTag saveSales(Sales sales, long origin) {
        CompoundTag tag = new CompoundTag();
        tag.putInt("Count", sales.count);
        tag.putLong("Since", sales.since - origin);
        return tag;
    }

    public static NpcShop load(CompoundTag tag, HolderLookup.Provider registries) {
        return load(tag, registries, 0L);
    }

    public static NpcShop loadFromEditor(CompoundTag tag, HolderLookup.Provider registries, long now) {
        return load(tag, registries, now);
    }

    private static NpcShop load(CompoundTag tag, HolderLookup.Provider registries, long origin) {
        NpcShop shop = new NpcShop();
        shop.enabled = tag.getBoolean("Enabled");
        shop.nextId = Math.max(1, tag.getInt("NextId"));
        for (Tag value : tag.getList("Products", Tag.TAG_COMPOUND)) {
            CompoundTag productTag = (CompoundTag) value;
            int id = productTag.getInt("Id");
            ItemStack goods = ItemStack.parseOptional(registries, productTag.getCompound("Goods"));
            if (shop.products.size() >= MAX_PRODUCTS || id <= 0 || shop.find(id) != null || goods.isEmpty()) {
                continue;
            }
            shop.products.add(loadProduct(new Product(id, goods), productTag, registries, origin));
            shop.nextId = Math.max(shop.nextId, id + 1);
        }
        return shop;
    }

    private static Product loadProduct(Product product, CompoundTag tag, HolderLookup.Provider registries, long origin) {
        product.setAmount(tag.getInt("Amount"));
        for (Tag value : tag.getList("Prices", Tag.TAG_COMPOUND)) {
            CompoundTag priceTag = (CompoundTag) value;
            ItemStack item = ItemStack.parseOptional(registries, priceTag.getCompound("Item"));
            if (item.isEmpty()) {
                /* Falta un ítem del precio (por ejemplo, un mod quitado): mejor no venderlo que venderlo barato. */
                product.prices.clear();
                break;
            }
            if (product.prices.size() < MAX_PRICES) {
                product.prices.add(new Price(item, priceTag.getInt("Amount"), priceTag.getInt("SaleAmount")));
            }
        }
        product.stockMode = byName(StockMode.values(), tag.getString("StockMode"), StockMode.ALWAYS);
        product.setStock(tag.getInt("Stock"));
        product.perPlayer = tag.getBoolean("PerPlayer");
        product.setRestockTime(tag.getInt("RestockTime"));
        product.restockUnit = byName(RestockUnit.values(), tag.getString("RestockUnit"), RestockUnit.HOURS);
        product.sale = tag.getBoolean("Sale");
        if (tag.contains("SaleEnds", Tag.TAG_LONG)) {
            product.saleEndsAt = tag.getLong("SaleEnds") + origin;
        }
        product.refillRequested = tag.getBoolean("Refill");
        product.sharedSales = loadSales(tag.getCompound("Sales"), origin);
        for (Tag value : tag.getList("PlayerSales", Tag.TAG_COMPOUND)) {
            CompoundTag salesTag = (CompoundTag) value;
            if (salesTag.hasUUID("Player")) {
                product.salesByPlayer.put(salesTag.getUUID("Player"), loadSales(salesTag, origin));
            }
        }
        return product;
    }

    private static Sales loadSales(CompoundTag tag, long origin) {
        Sales sales = new Sales();
        sales.count = Math.max(0, tag.getInt("Count"));
        sales.since = sales.count == 0 ? 0L : tag.getLong("Since") + origin;
        return sales;
    }

    /** Quita las ventas de una tienda guardada. Se usa al copiar un NPC: la copia abre con todo lleno. */
    public static void clearSales(CompoundTag shopTag) {
        for (Tag value : shopTag.getList("Products", Tag.TAG_COMPOUND)) {
            ((CompoundTag) value).remove("Sales");
            ((CompoundTag) value).remove("PlayerSales");
        }
    }

    private static <T extends Enum<T>> T byName(T[] values, String name, T fallback) {
        for (T value : values) {
            if (value.name().equals(name)) {
                return value;
            }
        }
        return fallback;
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }
}

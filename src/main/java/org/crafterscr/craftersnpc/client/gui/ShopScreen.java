package org.crafterscr.craftersnpc.client.gui;

import org.crafterscr.craftersnpc.network.OpenShopPayload;
import org.crafterscr.craftersnpc.network.ShopActionPayload;
import org.crafterscr.craftersnpc.shop.ShopOffer;
import org.crafterscr.craftersnpc.shop.ShopTransaction;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;

/** Tienda del jugador: productos a la izquierda, el elegido a la derecha y su inventario debajo. */
public class ShopScreen extends PanelScreen {
    private static final int SEARCH_HEIGHT = 18;
    private static final int MAX_NAME_LINES = 5;
    private static final int CARD_GAP = 3;
    /** Margen entre el borde de la lista y las tarjetas. */
    private static final int LIST_PADDING = 3;
    private static final int PRICE_ICON = 12;
    /** Con menos espacio que esto junto a las etiquetas, o si ocuparía más de dos líneas, el nombre baja debajo. */
    private static final int MIN_NAME_WIDTH = 70;
    private static final int INVENTORY_WIDTH = 162;
    private static final int INVENTORY_HEIGHT = 75;
    private static final int GOOD = 0xFF7BD88F;
    private static final int BAD = 0xFFFF6B5E;
    private static final int SALE_BADGE = 0xFFB5482F;
    private static final int LIMITED_BADGE = 0xFF7A4FB5;
    private static final int TIMER_BADGE = 0xFF3D6FA5;

    private record Badge(String text, int color) {
    }

    /** Medidas de una tarjeta: crece si el nombre necesita más líneas. */
    private record RowLayout(List<String> name, List<Badge> badges, int nameY, int height) {
    }

    private OpenShopPayload view;
    private List<ShopOffer> offers;
    private String query = "";
    /** Diferencia entre el reloj del servidor y el de este equipo. */
    private long clockOffset;
    private int selectedId;
    private int lots = 1;
    private int scroll;
    private boolean waiting;
    private String message = "";
    private boolean success = true;
    private FlatButton buyButton;
    private ItemStack hovered = ItemStack.EMPTY;

    public ShopScreen(OpenShopPayload view) {
        super(Component.literal("Tienda de " + view.npcName()));
        this.view = view;
        this.offers = readOffers(view);
        this.clockOffset = view.serverTime() - System.currentTimeMillis();
        this.selectedId = offers.isEmpty() ? 0 : offers.get(0).id();
    }

    private static List<ShopOffer> readOffers(OpenShopPayload payload) {
        return ShopOffer.loadAll(payload.offers(), Minecraft.getInstance().level.registryAccess());
    }

    public boolean isWith(int entityId) {
        return view.entityId() == entityId;
    }

    /** Llega tras comprar, o cuando cambian las existencias o los precios. */
    public void update(OpenShopPayload next) {
        view = next;
        offers = readOffers(next);
        clockOffset = next.serverTime() - System.currentTimeMillis();
        if (!next.message().isEmpty()) {
            message = next.message();
            success = next.success();
            waiting = false;
            if (success) {
                lots = 1;
            }
        }
        if (selected() == null && !offers.isEmpty()) {
            selectedId = offers.get(0).id();
        }
        limitLots();
    }

    /** Productos que coinciden con la búsqueda, sin importar mayúsculas ni tildes. */
    private List<ShopOffer> matches() {
        String needle = ItemEntryView.normalize(query.strip());
        if (needle.isEmpty()) {
            return offers;
        }
        return offers.stream().filter(offer -> ItemEntryView.normalize(offer.goods().getHoverName().getString()).contains(needle)).toList();
    }

    /** Al escribir muestra enseguida el primer resultado. */
    private void search(String text) {
        query = text;
        scroll = 0;
        List<ShopOffer> found = matches();
        if (!found.isEmpty() && found.stream().noneMatch(offer -> offer.id() == selectedId)) {
            select(found.get(0));
        }
    }

    private void select(ShopOffer offer) {
        selectedId = offer.id();
        lots = 1;
        message = "";
    }

    private ShopOffer selected() {
        for (ShopOffer offer : offers) {
            if (offer.id() == selectedId) {
                return offer;
            }
        }
        return null;
    }

    private static List<ItemStack> inventory() {
        return Minecraft.getInstance().player.getInventory().items;
    }

    private void limitLots() {
        ShopOffer offer = selected();
        int limit = offer == null || offer.remaining() == ShopOffer.UNLIMITED ? ShopTransaction.MAX_LOTS : Math.min(ShopTransaction.MAX_LOTS, offer.remaining());
        lots = Math.max(1, Math.min(limit, lots));
    }

    // ---- Medidas ----

    private int listWidth() {
        return Math.min(200, contentWidth - INVENTORY_WIDTH - 8);
    }

    private int cardX() {
        return contentX + listWidth() + 6;
    }

    private int cardWidth() {
        return contentWidth - listWidth() - 6;
    }

    private int bottom() {
        return top + panelHeight - 8;
    }

    private int inventoryX() {
        return cardX() + (cardWidth() - INVENTORY_WIDTH) / 2;
    }

    private int inventoryY() {
        return bottom() - INVENTORY_HEIGHT;
    }

    private int listY() {
        return contentY + SEARCH_HEIGHT;
    }

    // ---- Construcción ----

    @Override
    protected void build() {
        addRenderableWidget(new FlatButton(left + panelWidth - 68, top + 5, 60, 15, view.canGoBack() ? "Volver" : "Cerrar", false, button -> leave()));

        EditBox search = new EditBox(font, contentX, contentY, listWidth(), 15, Component.literal("Buscar"));
        search.setHint(Component.literal("Buscar producto..."));
        search.setValue(query);
        search.setResponder(this::search);
        addRenderableWidget(search);

        int x = cardX() + 4;
        int y = contentY + 77;
        addRenderableWidget(new FlatButton(x, y, 14, 13, "-", false, button -> changeLots(-step())));
        addRenderableWidget(new FlatButton(x + 48, y, 14, 13, "+", false, button -> changeLots(step())));
        addRenderableWidget(new FlatButton(x + 66, y, 30, 13, "Máx", false, button -> {
            ShopOffer offer = selected();
            lots = offer == null ? 1 : Math.max(1, ShopTransaction.maxLots(inventory(), offer));
        }));
        buyButton = new FlatButton(x, y + 15, cardWidth() - 8, 14, "Comprar", true, button -> buy());
        addRenderableWidget(buyButton);
    }

    @Override
    protected void buildFooter(int y) {
    }

    private static int step() {
        return hasShiftDown() ? 10 : 1;
    }

    private void changeLots(int delta) {
        lots += delta;
        limitLots();
    }

    private void buy() {
        ShopOffer offer = selected();
        if (offer != null && !waiting) {
            waiting = true;
            PacketDistributor.sendToServer(new ShopActionPayload(view.entityId(), ShopActionPayload.BUY, offer.id(), lots, offer.signature()));
        }
    }

    private void leave() {
        if (view.canGoBack()) {
            PacketDistributor.sendToServer(ShopActionPayload.simple(view.entityId(), ShopActionPayload.BACK));
        } else {
            onClose();
        }
    }

    // ---- Dibujo ----

    @Override
    protected void renderContent(GuiGraphics graphics, int mouseX, int mouseY) {
        hovered = ItemStack.EMPTY;
        renderList(graphics, mouseX, mouseY);
        renderCard(graphics, mouseX, mouseY);
        renderInventory(graphics, mouseX, mouseY);
    }

    private void renderList(GuiGraphics graphics, int mouseX, int mouseY) {
        int listWidth = listWidth();
        graphics.fill(contentX, listY(), contentX + listWidth, bottom(), NpcUiTheme.SLOT);
        List<ShopOffer> found = matches();
        if (found.isEmpty()) {
            NpcUiTheme.label(graphics, font, shorten(offers.isEmpty() ? "No hay nada a la venta." : "No se encontró nada.", listWidth - 8), contentX + 4, listY() + 6);
            return;
        }

        /* Se reserva siempre el espacio de la barra, para que los nombres no cambien de línea al buscar. */
        int cardX = contentX + LIST_PADDING;
        int rowWidth = listWidth - LIST_PADDING * 2 - 4;
        List<RowLayout> rows = found.stream().map(offer -> layoutRow(offer, rowWidth)).toList();
        int maxScroll = maxScroll(rows);
        scroll = Math.max(0, Math.min(maxScroll, scroll));

        int y = listY() + LIST_PADDING;
        for (int index = scroll; index < rows.size() && y + rows.get(index).height() <= bottom() - LIST_PADDING; index++) {
            ShopOffer offer = found.get(index);
            RowLayout row = rows.get(index);
            Zone zone = new Zone(cardX, y, rowWidth, row.height(), () -> select(offer));
            zones.add(zone);
            boolean active = offer.id() == selectedId;
            boolean over = zone.contains(mouseX, mouseY);
            graphics.fill(cardX, y, cardX + rowWidth, y + row.height(), active ? NpcUiTheme.ACCENT : over ? 0xFF6B7A90 : 0xFF3A4456);
            graphics.fill(cardX + 1, y + 1, cardX + rowWidth - 1, y + row.height() - 1, active ? 0xFF2F5F5A : over ? 0xFF333C4C : 0xFF262C38);
            renderRow(graphics, offer, row, cardX, y, rowWidth);
            if (isInside(mouseX, mouseY, cardX + 4, y + (row.height() - 18) / 2, 18, 18)) {
                hovered = offer.goods();
            }
            y += row.height() + CARD_GAP;
        }

        if (maxScroll > 0) {
            int track = bottom() - listY();
            int thumb = Math.max(10, track * (rows.size() - maxScroll) / rows.size());
            int thumbY = listY() + (track - thumb) * scroll / maxScroll;
            graphics.fill(contentX + listWidth - 3, thumbY, contentX + listWidth, thumbY + thumb, NpcUiTheme.ACCENT);
        }
    }

    /** Primera fila desde la que caben todas las que siguen. */
    private int maxScroll(List<RowLayout> rows) {
        int space = bottom() - listY() - LIST_PADDING * 2;
        int index = rows.size();
        while (index > 0 && space >= rows.get(index - 1).height()) {
            index--;
            space -= rows.get(index).height() + CARD_GAP;
        }
        return Math.min(index, rows.size() - 1);
    }

    private RowLayout layoutRow(ShopOffer offer, int rowWidth) {
        List<Badge> badges = badges(offer);
        int fullWidth = rowWidth - 32;
        int besideBadges = fullWidth - badges.stream().mapToInt(badge -> NpcUiTheme.badgeWidth(font, badge.text()) + 2).sum();
        String fullName = offer.goods().getHoverName().getString();
        boolean ownLine = !badges.isEmpty()
                && (besideBadges < MIN_NAME_WIDTH || NpcUiTheme.wrap(font, fullName, besideBadges).size() > 2);
        int nameY = ownLine ? 16 : 4;
        List<String> name = NpcUiTheme.wrap(font, fullName, ownLine ? fullWidth : besideBadges, MAX_NAME_LINES);
        return new RowLayout(name, badges, nameY, nameY + name.size() * 10 + PRICE_ICON + 3);
    }

    private List<Badge> badges(ShopOffer offer) {
        List<Badge> badges = new ArrayList<>();
        if (offer.restockAt() > 0L) {
            badges.add(new Badge(countdown(offer), TIMER_BADGE));
        }
        if (offer.limited()) {
            badges.add(new Badge("Limitado", LIMITED_BADGE));
        }
        if (!offer.saleLabel().isEmpty() && !offer.isSoldOut()) {
            badges.add(new Badge(offer.saleLabel(), SALE_BADGE));
        }
        return badges;
    }

    private String countdown(ShopOffer offer) {
        return formatCountdown(offer.restockAt() - System.currentTimeMillis() - clockOffset);
    }

    /** "2 d 5 h", "3 h 07 min" o, en la última hora, "12:34". */
    static String formatCountdown(long millis) {
        long seconds = Math.max(0L, Math.ceilDiv(millis, 1000L));
        long minutes = seconds / 60L;
        long hours = minutes / 60L;
        if (hours >= 24L) {
            return hours / 24L + " d " + hours % 24L + " h";
        }
        if (hours > 0L) {
            return hours + " h " + twoDigits(minutes % 60L) + " min";
        }
        return minutes + ":" + twoDigits(seconds % 60L);
    }

    private static String twoDigits(long value) {
        return value < 10L ? "0" + value : Long.toString(value);
    }

    private void renderRow(GuiGraphics graphics, ShopOffer offer, RowLayout row, int cardX, int y, int rowWidth) {
        int x = cardX + 4;
        int slotY = y + (row.height() - 18) / 2;
        boolean soldOut = offer.isSoldOut();
        NpcUiTheme.slot(graphics, x, slotY, NpcUiTheme.BORDER);
        renderItem(graphics, offer.goods(), offer.amount(), x + 1, slotY + 1);

        int textX = x + 23;
        int right = cardX + rowWidth - 5;
        int badgeRight = right;
        for (Badge badge : row.badges()) {
            badgeRight -= NpcUiTheme.badge(graphics, font, badge.text(), badgeRight, y + 3, badge.color()) + 2;
        }
        int lineY = y + row.nameY();
        for (String line : row.name()) {
            graphics.drawString(font, line, textX, lineY, soldOut ? 0xFF7E8796 : NpcUiTheme.TEXT, false);
            lineY += 10;
        }

        for (ShopOffer.Cost cost : offer.costs()) {
            NpcUiTheme.scaledItem(graphics, cost.item(), textX, lineY, PRICE_ICON / 16.0F);
            String amount = Integer.toString(cost.amount());
            graphics.drawString(font, amount, textX + PRICE_ICON + 2, lineY + 3, soldOut ? 0xFF7E8796 : cost.isReduced() ? GOOD : NpcUiTheme.TEXT, false);
            textX += PRICE_ICON + 8 + font.width(amount);
        }
        String stock = stockText(offer);
        if (textX + font.width(stock) <= right) {
            graphics.drawString(font, stock, right - font.width(stock), lineY + 3, soldOut ? BAD : NpcUiTheme.WARNING, false);
        }
    }

    private static String stockText(ShopOffer offer) {
        if (offer.isSoldOut()) {
            return "Agotado";
        }
        return offer.remaining() == ShopOffer.UNLIMITED ? "" : offer.remaining() == 1 ? "Queda 1" : "Quedan " + offer.remaining();
    }

    private void renderCard(GuiGraphics graphics, int mouseX, int mouseY) {
        int x = cardX();
        int cardWidth = cardWidth();
        graphics.fill(x, contentY, x + cardWidth, inventoryY() - 4, NpcUiTheme.PANEL_INNER);
        ShopOffer offer = selected();
        if (offer == null) {
            buyButton.active = false;
            return;
        }

        graphics.fill(x + 4, contentY + 3, x + 38, contentY + 37, NpcUiTheme.BORDER);
        graphics.fill(x + 5, contentY + 4, x + 37, contentY + 36, NpcUiTheme.SLOT);
        NpcUiTheme.scaledItem(graphics, offer.goods(), x + 5, contentY + 4, 2.0F);
        if (isInside(mouseX, mouseY, x + 4, contentY + 3, 34, 34)) {
            hovered = offer.goods();
        }
        int textX = x + 43;
        int lineY = contentY + 4;
        for (String line : NpcUiTheme.wrap(font, offer.goods().getHoverName().getString(), cardWidth - 47, 2)) {
            graphics.drawString(font, line, textX, lineY, NpcUiTheme.TEXT, false);
            lineY += 10;
        }
        graphics.drawString(font, "Recibes " + (long) offer.amount() * lots, textX, lineY, NpcUiTheme.ACCENT, false);
        lineY += 10;
        String stock = offer.restockAt() > 0L ? "Vuelve en " + countdown(offer) : stockText(offer);
        graphics.drawString(font, stock, textX, lineY, offer.isSoldOut() ? BAD : NpcUiTheme.WARNING, false);
        int badgeRight = x + cardWidth - 4;
        for (Badge badge : badges(offer)) {
            boolean fits = badgeRight - NpcUiTheme.badgeWidth(font, badge.text()) >= textX + font.width(stock) + 3;
            if (badge.color() != TIMER_BADGE && fits) {
                badgeRight -= NpcUiTheme.badge(graphics, font, badge.text(), badgeRight, lineY - 2, badge.color()) + 2;
            }
        }

        int y = contentY + 43;
        for (ShopOffer.Cost cost : offer.costs()) {
            renderCost(graphics, cost, x + 4, y, cardWidth - 8, mouseX, mouseY);
            y += 17;
        }

        String amount = "x" + lots;
        graphics.drawString(font, amount, x + 35 - font.width(amount) / 2, contentY + 80, NpcUiTheme.TEXT, false);
        updateBuyButton(offer);
        if (!message.isEmpty()) {
            String shown = shorten(message, cardWidth - 8);
            graphics.drawString(font, shown, x + (cardWidth - font.width(shown)) / 2, contentY + 108, success ? GOOD : BAD, false);
        }
    }

    private void renderCost(GuiGraphics graphics, ShopOffer.Cost cost, int x, int y, int width, int mouseX, int mouseY) {
        long total = (long) cost.amount() * lots;
        int owned = ShopTransaction.count(inventory(), cost.item());
        graphics.renderItem(cost.item(), x, y);
        if (isInside(mouseX, mouseY, x, y, 16, 16)) {
            hovered = cost.item();
        }
        String text = Long.toString(total);
        graphics.drawString(font, text, x + 20, y + 4, NpcUiTheme.TEXT, false);
        if (cost.isReduced()) {
            String normal = Long.toString((long) cost.normalAmount() * lots);
            int normalX = x + 25 + font.width(text);
            graphics.drawString(font, normal, normalX, y + 4, NpcUiTheme.MUTED, false);
            graphics.fill(normalX - 1, y + 7, normalX + font.width(normal), y + 8, BAD);
        }
        String have = "Tienes " + owned;
        graphics.drawString(font, have, x + width - font.width(have), y + 4, owned >= total ? GOOD : BAD, false);
    }

    private void updateBuyButton(ShopOffer offer) {
        ShopTransaction.Status status = ShopTransaction.calculate(inventory(), offer, lots).status();
        String label = offer.isSoldOut() ? "Agotado" : switch (status) {
            case OK -> "Comprar";
            case CANNOT_PAY -> "No te alcanza";
            case NO_SPACE -> "No tienes espacio";
        };
        buyButton.setMessage(Component.literal(label));
        buyButton.active = !waiting && !offer.isSoldOut() && status == ShopTransaction.Status.OK;
    }

    /** Como en Minecraft: tres filas y debajo la barra rápida. Resalta lo que sirve para pagar. */
    private void renderInventory(GuiGraphics graphics, int mouseX, int mouseY) {
        List<ItemStack> items = inventory();
        ShopOffer offer = selected();
        for (int slot = 0; slot < Math.min(36, items.size()); slot++) {
            int row = slot < 9 ? 3 : slot / 9 - 1;
            int x = inventoryX() + slot % 9 * 18;
            int y = inventoryY() + row * 18 + (row == 3 ? 3 : 0);
            ItemStack stack = items.get(slot);
            boolean pays = offer != null && offer.costs().stream().anyMatch(cost -> ShopTransaction.matches(stack, cost.item()));
            NpcUiTheme.slot(graphics, x, y, pays ? NpcUiTheme.ACCENT : 0xFF2B3240);
            if (!stack.isEmpty()) {
                graphics.renderItem(stack, x + 1, y + 1);
                graphics.renderItemDecorations(font, stack, x + 1, y + 1);
                if (isInside(mouseX, mouseY, x, y, 18, 18)) {
                    hovered = stack;
                }
            }
        }
    }

    private void renderItem(GuiGraphics graphics, ItemStack stack, int amount, int x, int y) {
        graphics.renderItem(stack, x, y);
        if (amount > 1) {
            graphics.renderItemDecorations(font, stack, x, y, NpcUiTheme.compact(amount));
        }
    }

    @Override
    protected void renderOverlay(GuiGraphics graphics, int mouseX, int mouseY) {
        if (!hovered.isEmpty()) {
            graphics.renderTooltip(font, hovered, mouseX, mouseY);
        }
    }

    private static boolean isInside(int mouseX, int mouseY, int x, int y, int width, int height) {
        return mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + height;
    }

    // ---- Interacción ----

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double deltaX, double deltaY) {
        int direction = (int) Math.signum(deltaY);
        if (mouseX < cardX()) {
            scroll -= direction;
        } else {
            changeLots(direction * step());
        }
        return true;
    }

    /** El mundo sigue corriendo: el servidor responde las compras. */
    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    protected boolean hasChanges() {
        return false;
    }

    @Override
    protected void save() {
    }

    @Override
    public void onClose() {
        PacketDistributor.sendToServer(ShopActionPayload.simple(view.entityId(), ShopActionPayload.LEAVE));
        super.onClose();
    }
}

package org.crafterscr.craftersnpc.client;

import org.crafterscr.craftersnpc.ClientConfig;
import org.crafterscr.craftersnpc.mission.MissionCard;
import org.crafterscr.craftersnpc.mission.MissionObjective;

import com.mojang.math.Axis;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Misiones fijadas en la pantalla. No tienen marco: solo una sombra que se desvanece
 * hacia el centro, para leerlas sobre cualquier fondo. Lo que hay que conseguir lleva
 * su dibujo, y a dónde hay que ir, una flecha con la distancia.
 */
public final class MissionHud {
    private static final int GOLD = 0xFFFFD166;
    private static final int WHITE = 0xFFFFFFFF;
    private static final int GREEN = 0xFF8CEB9F;
    private static final int RED = 0xFFFF7A7A;
    private static final int DISTANCE = 0xFF9FE3DA;
    private static final int DARK = 0xFF10141A;
    /** Columna de los dibujos y flechas, pegada al borde. */
    private static final int COLUMN = 17;
    private static final int TITLE_HEIGHT = 14;
    private static final int LINE = 10;
    private static final int ITEM_HEIGHT = 14;
    private static final int BAR_HEIGHT = 5;
    private static final int BAR_WIDTH = 70;
    private static final int GAP = 5;
    /** Objetos de una entrega que se listan; el resto se resume. */
    private static final int MAX_ITEMS = 5;
    private static final int MAX_TEXT_WIDTH = 150;
    private static final int SHADOW_STRIP = 4;
    private static final int SHADOW_ALPHA = 0x70;
    private static final int SHADOW_ALPHA_HIGHLIGHTED = 0xB0;
    private static final long HIGHLIGHT_MILLIS = 4000L;
    /** Más cerca que esto ya no hace falta la flecha. */
    private static final int NEAR = 4;

    /** @param dimension vacío si no se conoce el destino */
    private record Entry(MissionCard card, String dimension, int x, int y, int z) {
        private int progress() {
            return card.step() * 100_000 + card.goals().stream().mapToInt(MissionCard.Goal::count).sum();
        }
    }

    private enum Kind {
        TITLE, ITEM, GUIDE
    }

    /**
     * @param extra contador o distancia, al lado de la primera línea
     * @param bar avance de 0 a 1, o negativo si no lleva barra
     * @param angle hacia dónde apunta la flecha en grados, o null si no se sabe
     * @param objective objetivo del que trata, o null; si es de un mob se dibuja ese mob
     */
    private record Row(Kind kind, List<String> text, String extra, int color, ItemStack icon, String barKey, float bar, Float angle, MissionObjective objective) {
        private Row(Kind kind, List<String> text, String extra, int color, ItemStack icon, String barKey, float bar, Float angle) {
            this(kind, text, extra, color, icon, barKey, bar, angle, null);
        }

        private int height() {
            int lines = (text.size() - 1) * LINE;
            return switch (kind) {
                case TITLE -> TITLE_HEIGHT + lines;
                case ITEM, GUIDE -> ITEM_HEIGHT + lines + (bar >= 0.0F ? BAR_HEIGHT : 0);
            };
        }

        private int width(Font font) {
            int widest = bar >= 0.0F ? BAR_WIDTH : 0;
            for (int index = 0; index < text.size(); index++) {
                widest = Math.max(widest, font.width(text.get(index)) + (index == 0 && !extra.isEmpty() ? font.width(extra) + 6 : 0));
            }
            return widest + COLUMN;
        }
    }

    private record Block(List<Row> rows, boolean highlighted) {
        private int height() {
            return rows.stream().mapToInt(Row::height).sum() + 4;
        }
    }

    private static List<Entry> entries = List.of();
    private static final Map<Integer, Integer> PROGRESS = new HashMap<>();
    private static final Map<Integer, Long> HIGHLIGHT_UNTIL = new HashMap<>();
    /** Lo que muestra cada barra ahora, para que avance con suavidad. */
    private static final Map<String, Float> BARS = new HashMap<>();

    private MissionHud() {
    }

    public static void update(CompoundTag data) {
        List<Entry> next = new ArrayList<>();
        for (Tag value : data.getList("Missions", Tag.TAG_COMPOUND)) {
            CompoundTag tag = (CompoundTag) value;
            Entry entry = new Entry(MissionCard.load(tag, Minecraft.getInstance().level.registryAccess()),
                    tag.getString("TargetDimension"), tag.getInt("TargetX"), tag.getInt("TargetY"), tag.getInt("TargetZ"));
            int id = entry.card().missionId();
            Integer before = PROGRESS.put(id, entry.progress());
            if (before == null || before != entry.progress()) {
                HIGHLIGHT_UNTIL.put(id, System.currentTimeMillis() + HIGHLIGHT_MILLIS);
            }
            next.add(entry);
        }
        entries = next;
        MissionMarks.update(data.getList("Marks", Tag.TAG_COMPOUND));
    }

    static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        entries = List.of();
        PROGRESS.clear();
        HIGHLIGHT_UNTIL.clear();
        BARS.clear();
        MissionMarks.clear();
        MobPortraits.clear();
    }

    static void onRenderGui(RenderGuiEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        boolean covered = minecraft.screen != null && !(minecraft.screen instanceof ChatScreen);
        if (entries.isEmpty() || covered || minecraft.player == null || !ClientConfig.HUD_VISIBLE.get()
                || minecraft.getDebugOverlay().showDebugScreen() || minecraft.options.keyPlayerList.isDown()) {
            return;
        }
        GuiGraphics graphics = event.getGuiGraphics();
        draw(graphics, minecraft.font, graphics.guiWidth(), graphics.guiHeight(), false);
    }

    // ---- Dibujo ----

    /**
     * Dibuja las misiones donde el jugador las puso.
     *
     * @param example sin misiones fijadas muestra una de ejemplo, para poder colocarla
     * @return zona que ocupa: x, y, ancho y alto
     */
    public static int[] draw(GuiGraphics graphics, Font font, int screenWidth, int screenHeight, boolean example) {
        List<Block> blocks = blocks(font, Math.min(MAX_TEXT_WIDTH, screenWidth / 2), example);
        int contentWidth = 90;
        int contentHeight = Math.max(0, blocks.size() - 1) * GAP;
        for (Block block : blocks) {
            contentHeight += block.height();
            for (Row row : block.rows()) {
                contentWidth = Math.max(contentWidth, row.width(font) + 12);
            }
        }

        float scale = ClientConfig.HUD_SCALE.get().floatValue();
        int width = Math.round(contentWidth * scale);
        int height = Math.round(contentHeight * scale);
        boolean right = ClientConfig.HUD_RIGHT.get();
        int anchorX = (int) Math.round(ClientConfig.HUD_X.get() * screenWidth);
        int anchorY = (int) Math.round(ClientConfig.HUD_Y.get() * screenHeight);
        int left = Mth.clamp(right ? anchorX - width : anchorX, 2, Math.max(2, screenWidth - width - 2));
        int top = Mth.clamp(ClientConfig.HUD_BOTTOM.get() ? anchorY - height : anchorY, 2, Math.max(2, screenHeight - height - 2));

        graphics.pose().pushPose();
        graphics.pose().translate(left, top, 0.0F);
        graphics.pose().scale(scale, scale, 1.0F);
        int y = 0;
        for (Block block : blocks) {
            int shadow = block.highlighted() ? SHADOW_ALPHA_HIGHLIGHTED : SHADOW_ALPHA;
            /* Más suave arriba y abajo, para que no parezca un cuadro. */
            fade(graphics, y - 1, 1, contentWidth, right, 0x000000, shadow / 3);
            fade(graphics, y, 1, contentWidth, right, 0x000000, shadow * 2 / 3);
            fade(graphics, y + 1, block.height() - 2, contentWidth, right, 0x000000, shadow);
            fade(graphics, y + block.height() - 1, 1, contentWidth, right, 0x000000, shadow * 2 / 3);
            fade(graphics, y + block.height(), 1, contentWidth, right, 0x000000, shadow / 3);
            int rowY = y + 2;
            for (Row row : block.rows()) {
                drawRow(graphics, font, row, rowY, contentWidth, right);
                rowY += row.height();
            }
            y += block.height() + GAP;
        }
        graphics.pose().popPose();
        return new int[]{left, top, width, height};
    }

    /** Franja que pierde fuerza al alejarse del borde. */
    private static void fade(GuiGraphics graphics, int y, int height, int width, boolean right, int color, int maxAlpha) {
        /* Agrupado en un solo envío a la gráfica, porque son muchas franjas pequeñas. */
        graphics.drawManaged(() -> {
            for (int offset = 0; offset < width; offset += SHADOW_STRIP) {
                int alpha = maxAlpha * (width - offset) / width;
                int strip = Math.min(SHADOW_STRIP, width - offset);
                int x = right ? width - offset - strip : offset;
                graphics.fill(x, y, x + strip, y + height, alpha << 24 | color);
            }
        });
    }

    private static void drawRow(GuiGraphics graphics, Font font, Row row, int y, int width, boolean right) {
        int columnX = right ? width - COLUMN : 0;
        int centerX = columnX + COLUMN / 2;
        int textY = y + (row.kind() == Kind.TITLE ? 1 : 3);
        switch (row.kind()) {
            case TITLE -> {
                diamond(graphics, centerX, y + 5, GOLD);
                int lineWidth = Math.min(width, row.width(font) + 10);
                int lineY = y + row.height() - 3;
                graphics.pose().pushPose();
                graphics.pose().translate(right ? width - lineWidth : 0, 0.0F, 0.0F);
                fade(graphics, lineY, 1, lineWidth, right, GOLD & 0xFFFFFF, 0xD0);
                graphics.pose().popPose();
            }
            case ITEM -> {
                graphics.pose().pushPose();
                graphics.pose().translate(columnX + 2, y, 0.0F);
                graphics.pose().scale(0.8F, 0.8F, 1.0F);
                if (row.objective() == null || !MissionGoals.drawMob(graphics, row.objective(), 0, 0)) {
                    graphics.renderItem(row.icon(), 0, 0);
                }
                graphics.pose().popPose();
            }
            case GUIDE -> {
                if (row.angle() == null) {
                    diamond(graphics, centerX, y + 6, DISTANCE);
                } else {
                    arrow(graphics, centerX, y + 6, row.angle());
                }
            }
        }

        for (int index = 0; index < row.text().size(); index++) {
            String line = row.text().get(index);
            String extra = index == 0 ? row.extra() : "";
            int extraWidth = extra.isEmpty() ? 0 : font.width(extra) + 6;
            int x = right ? columnX - 2 - extraWidth - font.width(line) : COLUMN + 2;
            int lineY = textY + index * LINE;
            graphics.drawString(font, line, x, lineY, row.color(), true);
            if (!extra.isEmpty()) {
                graphics.drawString(font, extra, x + font.width(line) + 6, lineY, row.kind() == Kind.GUIDE ? DISTANCE : row.color() == GREEN ? GREEN : GOLD, true);
            }
        }
        if (row.bar() >= 0.0F) {
            float shown = BARS.getOrDefault(row.barKey(), row.bar());
            shown = Math.abs(row.bar() - shown) < 0.005F ? row.bar() : shown + (row.bar() - shown) * 0.08F;
            BARS.put(row.barKey(), shown);
            int x = right ? columnX - 2 - BAR_WIDTH : COLUMN + 2;
            int barY = y + row.height() - 4;
            graphics.fill(x - 1, barY - 1, x + BAR_WIDTH + 1, barY + 3, 0xB0000000);
            graphics.fill(x, barY, x + BAR_WIDTH, barY + 2, 0xFF3B4250);
            graphics.fill(x, barY, x + Math.round(BAR_WIDTH * shown), barY + 2, row.color() == GREEN ? GREEN : GOLD);
        }
    }

    private static void diamond(GuiGraphics graphics, int centerX, int centerY, int color) {
        graphics.drawManaged(() -> {
            for (int layer = 3; layer >= 2; layer--) {
                for (int offset = -layer; offset <= layer; offset++) {
                    int half = layer - Math.abs(offset);
                    graphics.fill(centerX - half, centerY + offset, centerX + half + 1, centerY + offset + 1, layer == 3 ? DARK : color);
                }
            }
        });
    }

    /** Se gira de verdad en vez de usar letras: mide lo mismo en cualquier dirección. */
    private static void arrow(GuiGraphics graphics, int centerX, int centerY, float angle) {
        graphics.pose().pushPose();
        graphics.pose().translate(centerX + 0.5F, centerY + 0.5F, 0.0F);
        graphics.pose().mulPose(Axis.ZP.rotationDegrees(angle));
        graphics.pose().scale(0.5F, 0.5F, 1.0F);
        graphics.drawManaged(() -> {
            arrowShape(graphics, -2, 0, DARK);
            arrowShape(graphics, 2, 0, DARK);
            arrowShape(graphics, 0, -2, DARK);
            arrowShape(graphics, 0, 2, DARK);
            arrowShape(graphics, 0, 0, GOLD);
        });
        graphics.pose().popPose();
    }

    /** Punta hacia arriba, con una muesca abajo. */
    private static void arrowShape(GuiGraphics graphics, int x, int offsetY, int color) {
        for (int row = 0; row < 16; row++) {
            int y = row - 10 + offsetY;
            int half = row * 9 / 15 + 1;
            int notch = row < 11 ? 0 : (row - 10) * 9 / 6;
            if (notch == 0) {
                graphics.fill(x - half, y, x + half, y + 1, color);
            } else if (notch < half) {
                graphics.fill(x - half, y, x - notch, y + 1, color);
                graphics.fill(x + notch, y, x + half, y + 1, color);
            }
        }
    }

    // ---- Contenido ----

    private static List<Block> blocks(Font font, int maxWidth, boolean example) {
        List<Block> blocks = new ArrayList<>();
        if (entries.isEmpty() && example) {
            blocks.add(new Block(List.of(
                    new Row(Kind.TITLE, List.of("Misión de ejemplo"), "", GOLD, ItemStack.EMPTY, "", -1.0F, null),
                    new Row(Kind.ITEM, List.of("Manzana"), "3/5", WHITE, new ItemStack(Items.APPLE), "ejemplo", 0.6F, null),
                    new Row(Kind.GUIDE, List.of("Ve a la granja"), "24 m", WHITE, ItemStack.EMPTY, "", -1.0F, 45.0F)), true));
        }
        for (int index = 0; index < entries.size(); index++) {
            blocks.add(block(font, maxWidth, entries.get(index), index == 0));
        }
        return blocks;
    }

    /** La primera muestra todos sus objetivos pendientes; las demás solo el siguiente, para no llenar la pantalla. */
    private static Block block(Font font, int maxWidth, Entry entry, boolean main) {
        MissionCard card = entry.card();
        List<Row> rows = new ArrayList<>();
        rows.add(new Row(Kind.TITLE, TextLines.wrap(font, card.name(), maxWidth), "", GOLD, ItemStack.EMPTY, "", -1.0F, null));
        if (card.state() == MissionCard.State.READY) {
            rows.add(guide(font, maxWidth, "Regresa con " + card.closerName(), entry));
        }
        if (card.isTimed()) {
            rows.add(new Row(Kind.ITEM, List.of(MissionTimeText.clock(card.timing().remainingSeconds())), "", MissionTimeText.isUrgent(card) ? RED : WHITE,
                    new ItemStack(Items.CLOCK), "", -1.0F, null));
        }
        boolean first = true;
        boolean deliveryShown = false;
        for (MissionCard.Goal goal : card.goals()) {
            if (goal.isDone() || !first && !main) {
                continue;
            }
            if (goal.objective().type() == MissionObjective.Type.DELIVER) {
                if (!deliveryShown) {
                    deliveryShown = true;
                    addDeliveries(rows, font, maxWidth, card, main, first ? entry : null);
                }
                first = false;
                continue;
            }
            addGoal(rows, font, maxWidth, card.missionId(), goal, first ? entry : null);
            first = false;
        }
        return new Block(rows, HIGHLIGHT_UNTIL.getOrDefault(card.missionId(), 0L) > System.currentTimeMillis());
    }

    /** Todo lo que hay que entregar, y con quién regresar cuando ya está completo. */
    private static void addDeliveries(List<Row> rows, Font font, int maxWidth, MissionCard card, boolean main, Entry target) {
        List<MissionCard.Goal> goals = card.goals().stream()
                .filter(goal -> goal.objective().type() == MissionObjective.Type.DELIVER && !goal.isDone()).toList();
        /* En las misiones secundarias basta con lo primero que falta. */
        List<MissionCard.Goal> shown = main ? goals
                : List.of(goals.stream().filter(goal -> !goal.isCollected()).findFirst().orElse(goals.get(0)));
        int visible = shown.size() <= MAX_ITEMS ? shown.size() : MAX_ITEMS - 1;
        for (MissionCard.Goal goal : shown.subList(0, visible)) {
            rows.add(item(font, maxWidth, card.missionId(), goal, goals.size() == 1));
        }
        if (visible < goals.size()) {
            rows.add(new Row(Kind.GUIDE, List.of("y " + (goals.size() - visible) + " más"), "", WHITE, ItemStack.EMPTY, "", -1.0F, null));
        }
        List<String> visited = new ArrayList<>();
        for (MissionCard.Goal goal : goals) {
            String npc = goal.objective().npcName();
            if (card.isDeliveryReady(goal) && !visited.contains(npc)) {
                rows.add(guide(font, maxWidth, "Regresa con " + npc, visited.isEmpty() ? target : null));
                visited.add(npc);
            }
        }
    }

    /** @param withBar con varios objetos se omite la barra, para que la lista no crezca demasiado */
    private static Row item(Font font, int maxWidth, int missionId, MissionCard.Goal goal, boolean withBar) {
        MissionObjective objective = goal.objective();
        String counter = MissionGoals.counter(goal);
        return new Row(Kind.ITEM, TextLines.wrap(font, MissionGoals.title(goal), maxWidth - font.width(counter) - 6), counter, goal.isCollected() ? GREEN : WHITE,
                MissionGoals.icon(objective), missionId + "/" + objective.id(), withBar && objective.required() > 1 ? (float) goal.count() / objective.required() : -1.0F, null, objective);
    }

    /** @param target misión con el destino, o null si la flecha es de otro objetivo */
    private static void addGoal(List<Row> rows, Font font, int maxWidth, int missionId, MissionCard.Goal goal, Entry target) {
        MissionObjective objective = goal.objective();
        boolean usesItem = objective.type() == MissionObjective.Type.CARRY || objective.type().allowsPlace();
        if (usesItem) {
            rows.add(item(font, maxWidth, missionId, goal, true));
        }
        String guide = switch (objective.type()) {
            case DELIVER -> "";
            case CARRY -> "Ve con " + objective.npcName();
            case TALK, GO -> MissionGoals.title(goal);
            default -> goal.placeName().isBlank() ? "" : "En " + goal.placeName();
        };
        if (!guide.isEmpty()) {
            rows.add(guide(font, maxWidth, guide, target));
        }
    }

    /** Fila que dice a dónde ir. Sin flecha si no se sabe dónde está, si es otra dimensión o si ya está al lado. */
    private static Row guide(Font font, int maxWidth, String text, Entry target) {
        String distance = "";
        Float angle = null;
        Player player = Minecraft.getInstance().player;
        if (target != null && player != null && !target.dimension().isEmpty()
                && target.dimension().equals(player.level().dimension().location().toString())) {
            double dx = target.x() + 0.5D - player.getX();
            double dy = target.y() - player.getY();
            double dz = target.z() + 0.5D - player.getZ();
            int meters = (int) Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (meters > NEAR) {
                distance = meters + " m";
                /* En Minecraft mirar al sur es 0 grados y al oeste 90. */
                angle = (float) (Math.toDegrees(Math.atan2(-dx, dz)) - player.getYRot());
            }
        }
        return new Row(Kind.GUIDE, TextLines.wrap(font, text, maxWidth - font.width(distance) - 6), distance, WHITE, ItemStack.EMPTY, "", -1.0F, angle);
    }
}

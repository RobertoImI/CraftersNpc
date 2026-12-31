package org.crafterscr.craftersnpc.client;

import org.crafterscr.craftersnpc.entity.CnpcEntity;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import org.joml.Matrix4f;
import org.joml.Quaternionf;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

import java.util.HashMap;
import java.util.Map;

/**
 * Marca sobre la cabeza de un NPC, distinta para cada jugador: "!" si tiene una misión
 * que ofrecer y "?" si ya se le puede entregar algo o cobrar la recompensa.
 */
final class MissionMarks {
    private static final String[] OFFER = {"###", "###", "###", "###", "###", ".#.", "...", "###", "###"};
    private static final String[] READY = {".####.", "##..##", "##..##", "....##", "...##.", "..##..", "..##..", "......", "..##.."};
    private static final int OFFER_COLOR = 0xFFFFC93C;
    private static final int READY_COLOR = 0xFF6FE08A;
    private static final int OUTLINE_COLOR = 0xFF1B1408;
    private static final float PIXEL = 0.05F;
    private static final double MAX_DISTANCE_SQR = 48.0D * 48.0D;

    /** Por id de entidad: true si es "?" y false si es "!". */
    private static final Map<Integer, Boolean> MARKS = new HashMap<>();

    private MissionMarks() {
    }

    static void update(ListTag marks) {
        MARKS.clear();
        for (Tag value : marks) {
            MARKS.put(((CompoundTag) value).getInt("Id"), ((CompoundTag) value).getBoolean("Ready"));
        }
    }

    static void clear() {
        MARKS.clear();
    }

    /** Mientras el NPC habla no se dibuja, para no tapar su texto. */
    static void render(CnpcEntity npc, float partialTicks, PoseStack poseStack, MultiBufferSource buffer, Quaternionf cameraOrientation) {
        Boolean ready = MARKS.get(npc.getId());
        Minecraft minecraft = Minecraft.getInstance();
        if (ready == null || minecraft.player == null || npc.getDialogueTicks() > 0 || minecraft.options.hideGui
                || npc.distanceToSqr(minecraft.player) > MAX_DISTANCE_SQR || npc.isInvisibleTo(minecraft.player)) {
            return;
        }
        String[] shape = ready ? READY : OFFER;
        double floating = Math.sin((npc.tickCount + partialTicks) * 0.1D) * 0.05D;
        poseStack.pushPose();
        poseStack.translate(0.0D, npc.getBbHeight() + (npc.hasCustomName() ? 0.9D : 0.5D) + floating, 0.0D);
        poseStack.mulPose(cameraOrientation);
        poseStack.scale(PIXEL, -PIXEL, PIXEL);
        Matrix4f matrix = poseStack.last().pose();
        VertexConsumer vertices = buffer.getBuffer(RenderType.textBackground());
        /* Primero el contorno, un píxel más grande y un poco detrás. */
        drawShape(vertices, matrix, shape, 1.0F, -0.5F, OUTLINE_COLOR);
        drawShape(vertices, matrix, shape, 0.0F, 0.0F, ready ? READY_COLOR : OFFER_COLOR);
        poseStack.popPose();
    }

    private static void drawShape(VertexConsumer vertices, Matrix4f matrix, String[] shape, float grow, float z, int color) {
        float startX = -shape[0].length() / 2.0F;
        for (int row = 0; row < shape.length; row++) {
            String line = shape[row];
            int column = 0;
            while (column < line.length()) {
                if (line.charAt(column) != '#') {
                    column++;
                    continue;
                }
                int end = column;
                while (end < line.length() && line.charAt(end) == '#') {
                    end++;
                }
                float top = row - shape.length;
                quad(vertices, matrix, startX + column - grow, top - grow, startX + end + grow, top + 1.0F + grow, z, color);
                column = end;
            }
        }
    }

    private static void quad(VertexConsumer vertices, Matrix4f matrix, float left, float top, float right, float bottom, float z, int color) {
        vertices.addVertex(matrix, left, bottom, z).setColor(color).setLight(LightTexture.FULL_BRIGHT);
        vertices.addVertex(matrix, right, bottom, z).setColor(color).setLight(LightTexture.FULL_BRIGHT);
        vertices.addVertex(matrix, right, top, z).setColor(color).setLight(LightTexture.FULL_BRIGHT);
        vertices.addVertex(matrix, left, top, z).setColor(color).setLight(LightTexture.FULL_BRIGHT);
    }
}

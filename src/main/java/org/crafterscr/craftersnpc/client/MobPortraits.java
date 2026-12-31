package org.crafterscr.craftersnpc.client;

import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.vertex.PoseStack;

import org.joml.Matrix4f;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/** Dibuja la cara de un mob en el sitio de un ítem. Sirve para cualquier mob, también los de otros mods. */
public final class MobPortraits {
    private static final int SIZE = 16;
    /** Altura que se ve de un mob alto, para que se reconozca la cara. */
    private static final float FACE = 1.1F;
    private static final float TURN = 0.8F;

    /** Uno de muestra por tipo, que nunca aparece en el mundo. Null si no se pudo crear. */
    private static final Map<EntityType<?>, Entity> SAMPLES = new HashMap<>();
    /** Los que dieron error al dibujarse: se usa su ítem y no se vuelve a intentar. */
    private static final Set<EntityType<?>> BROKEN = new HashSet<>();

    private MobPortraits() {
    }

    /** Uno de muestra, o null si el mob no permite crearlo así. */
    public static Entity sample(EntityType<?> type) {
        if (!SAMPLES.containsKey(type)) {
            Entity sample = null;
            try {
                sample = type.create(Minecraft.getInstance().level);
            } catch (RuntimeException | LinkageError error) {
                /* Un mob de otro mod que solo existe dentro del mundo. */
            }
            SAMPLES.put(type, sample);
        }
        return SAMPLES.get(type);
    }

    /** Al salir del mundo, para no retenerlo en memoria. */
    static void clear() {
        SAMPLES.clear();
    }

    /** Devuelve false si no se pudo y hay que dibujar otra cosa. */
    public static boolean draw(GuiGraphics graphics, String mob, int x, int y) {
        ResourceLocation id = ResourceLocation.tryParse(mob);
        if (mob.isEmpty() || id == null || !BuiltInRegistries.ENTITY_TYPE.containsKey(id)) {
            return false;
        }
        EntityType<?> type = BuiltInRegistries.ENTITY_TYPE.get(id);
        if (BROKEN.contains(type) || !(sample(type) instanceof LivingEntity entity)) {
            return false;
        }
        PoseStack pose = graphics.pose();
        PoseStack.Pose before = pose.last();
        pose.pushPose();
        try {
            drawFace(graphics, entity, x, y);
        } catch (RuntimeException | LinkageError error) {
            BROKEN.add(type);
            graphics.disableScissor();
            Minecraft.getInstance().getEntityRenderDispatcher().setRenderShadow(true);
            Lighting.setupFor3DItems();
        }
        while (pose.last() != before) {
            pose.popPose();
        }
        return !BROKEN.contains(type);
    }

    private static void drawFace(GuiGraphics graphics, LivingEntity entity, int x, int y) {
        /* El recorte del juego ignora la posición y escala del dibujo, así que se pasa todo a medidas de pantalla. */
        Matrix4f matrix = graphics.pose().last().pose();
        float scale = matrix.m00();
        float offsetX = matrix.m30();
        float offsetY = matrix.m31();
        int left = Math.round(offsetX + x * scale);
        int top = Math.round(offsetY + y * scale);
        int size = Math.max(1, Math.round(SIZE * scale));

        float height = entity.getBbHeight();
        float visible = Math.max(entity.getBbWidth() * 1.5F, Math.min(height, FACE)) * 1.08F;
        /* Los altos se enfocan desde arriba; los que caben enteros, centrados. */
        float focus = Math.max(0.0F, (height * 1.04F - visible) / 2.0F);
        float centerX = left + size / 2.0F;
        float centerY = top + size / 2.0F;

        PoseStack pose = graphics.pose();
        pose.scale(1.0F / scale, 1.0F / scale, 1.0F);
        pose.translate(centerX - offsetX, centerY - offsetY, 60.0F);
        pose.scale(1.0F / visible, 1.0F / visible, 1.0F / visible);
        pose.translate(-centerX, -centerY, 0.0F);
        InventoryScreen.renderEntityInInventoryFollowsAngle(graphics, left, top, left + size, top + size, size, focus, TURN, 0.0F, entity);
    }
}

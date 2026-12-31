package org.crafterscr.craftersnpc.client;

import org.crafterscr.craftersnpc.client.animation.CnpcAnimationHooks;
import org.crafterscr.craftersnpc.client.animation.CnpcPlayerModel;
import org.crafterscr.craftersnpc.entity.CnpcEntity;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import org.joml.Matrix4f;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;

import java.util.List;

import net.minecraft.client.renderer.entity.layers.ItemInHandLayer;

public class CnpcRenderer
        extends HumanoidMobRenderer<
        CnpcEntity,
        CnpcPlayerModel
        > {

    private static final double MAX_DIALOGUE_DISTANCE_SQR =
            32.0D * 32.0D;

    private static final int MAX_DIALOGUE_LINE_WIDTH =
            200;

    private static final int DIALOGUE_LINE_SPACING =
            2;

    private static final float DIALOGUE_SCALE =
            0.025F;

    private static final int DIALOGUE_BACKGROUND =
            0x60000000;

    private static final float DIALOGUE_CAMERA_OFFSET =
            0.55F;

    // El fondo debe quedar detras de los glifos en lugar de taparlos.
    private static final float DIALOGUE_BACKGROUND_DEPTH = -1.0F;

    /** El retrato de una pantalla no muestra el texto flotante ni los emotes. */
    private static boolean drawingPortrait;

    private final CnpcPlayerModel wideModel;
    private final CnpcPlayerModel slimModel;

    /*
     * Modelos exclusivos del retrato. PlayerAnimator deja su estado dentro
     * del modelo, así que compartirlo con el mundo mostraría en el retrato
     * brazos o piernas doblados por el emote.
     */
    private final CnpcPlayerModel portraitWideModel;
    private final CnpcPlayerModel portraitSlimModel;

    public CnpcRenderer(
            EntityRendererProvider.Context context
    ) {

        super(
                context,
                new CnpcPlayerModel(
                        context.bakeLayer(
                                ModelLayers.PLAYER
                        ),
                        false
                ),
                0.5F
        );

        this.wideModel =
                this.getModel();

        this.slimModel =
                new CnpcPlayerModel(
                        context.bakeLayer(
                                ModelLayers.PLAYER_SLIM
                        ),
                        true
                );

        this.portraitWideModel =
                new CnpcPlayerModel(
                        context.bakeLayer(
                                ModelLayers.PLAYER
                        ),
                        false
                );

        this.portraitSlimModel =
                new CnpcPlayerModel(
                        context.bakeLayer(
                                ModelLayers.PLAYER_SLIM
                        ),
                        true
                );

        this.addLayer(
                new ItemInHandLayer<>(
                        this,
                        context.getItemInHandRenderer()
                )
        );
    }

    @Override
    public void render(
            CnpcEntity entity,
            float entityYaw,
            float partialTicks,
            PoseStack poseStack,
            MultiBufferSource buffer,
            int packedLight
    ) {

        this.model =
                drawingPortrait
                        ? (entity.isSlimModel() ? portraitSlimModel : portraitWideModel)
                        : (entity.isSlimModel() ? slimModel : wideModel);

        /*
         * IMPORTANTE:
         *
         * Ya NO aplicamos aquí el root del emote.
         *
         * Debe aplicarse dentro de setupRotations(),
         * exactamente igual que en AnimatedNpcRenderer.
         */
        super.render(
                entity,
                entityYaw,
                partialTicks,
                poseStack,
                buffer,
                packedLight
        );

        /*
         * El diálogo se renderiza aparte y no recibe
         * la transformación del emote.
         */
        renderDialogue(
                entity,
                poseStack,
                buffer
        );

        if (!drawingPortrait) {
            MissionMarks.render(entity, partialTicks, poseStack, buffer, entityRenderDispatcher.cameraOrientation());
        }
    }

    /*
     * ==========================================
     * ROOT / BODY DE PLAYERANIMATOR
     * ==========================================
     *
     * Minecraft primero aplica sus rotaciones normales.
     * Después el addon puede aplicar la transformación
     * global del emote.
     *
     * Este orden coincide con AnimatedNpcRenderer.
     */
    @Override
    protected void setupRotations(
            CnpcEntity entity,
            PoseStack poseStack,
            float bob,
            float yBodyRot,
            float partialTick,
            float scale
    ) {

        super.setupRotations(
                entity,
                poseStack,
                bob,
                yBodyRot,
                partialTick,
                scale
        );

        CnpcAnimationHooks.applyRootAnimation(
                entity,
                partialTick,
                poseStack
        );
    }

    /** Dibuja con la pose normal, aunque el NPC esté haciendo un emote en el mundo. */
    public static void drawPortrait(Runnable draw) {
        drawingPortrait = true;
        CnpcAnimationHooks.setSuspended(true);
        try {
            draw.run();
        } finally {
            CnpcAnimationHooks.setSuspended(false);
            drawingPortrait = false;
        }
    }

    private void renderDialogue(
            CnpcEntity entity,
            PoseStack poseStack,
            MultiBufferSource buffer
    ) {

        String text =
                entity.getDialogueText();

        Minecraft minecraft =
                Minecraft.getInstance();

        if (drawingPortrait
                || text.isEmpty()
                || entity.getDialogueTicks() <= 0
                || minecraft.player == null
                || entity.distanceToSqr(
                minecraft.player
        ) > MAX_DIALOGUE_DISTANCE_SQR
                || entity.isInvisibleTo(
                minecraft.player
        )) {

            return;
        }

        Font font =
                getFont();

        List<FormattedCharSequence> lines =
                font.split(
                        Component.literal(
                                text
                        ),
                        MAX_DIALOGUE_LINE_WIDTH
                );

        int lineStep =
                font.lineHeight
                        + DIALOGUE_LINE_SPACING;

        double paragraphLift =
                Math.max(
                        0,
                        lines.size() - 1
                )
                        * lineStep
                        * DIALOGUE_SCALE;

        poseStack.pushPose();

        poseStack.translate(
                0.0D,
                entity.getBbHeight()
                        + (
                        entity.hasCustomName()
                                ? 0.75D
                                : 0.5D
                )
                        + paragraphLift,
                0.0D
        );

        poseStack.mulPose(
                entityRenderDispatcher
                        .cameraOrientation()
        );

        /*
         * Separar el plano del texto del volumen del NPC hacia la camara.
         * Con el renderizado NORMAL, la cabeza ya no tapa letras al girar.
         * El desplazamiento se aplica antes de la escala del texto.
         */
        poseStack.translate(0.0F, 0.0F, DIALOGUE_CAMERA_OFFSET);

        poseStack.scale(
                DIALOGUE_SCALE,
                -DIALOGUE_SCALE,
                DIALOGUE_SCALE
        );

        Matrix4f matrix =
                poseStack.last()
                        .pose();

        for (
                int index = 0;
                index < lines.size();
                index++
        ) {

            FormattedCharSequence line =
                    lines.get(
                            index
                    );

            int lineWidth = font.width(line);
            float x = -lineWidth / 2.0F;

            float y =
                    index * lineStep;

            /*
             * El fondo en una geometria separada y atras evita que el fondo
             * semitransparente atenue o tape fragmentos de los glifos.
             * NO usar el parametro backgroundColor de drawInBatch en 1.21.1.
             */
            renderDialogueBackground(
                    matrix,
                    buffer,
                    x,
                    y,
                    lineWidth,
                    font.lineHeight
            );

            font.drawInBatch(
                    line,
                    x,
                    y,
                    0xFFFFFFFF,
                    false,
                    matrix,
                    buffer,
                    Font.DisplayMode.NORMAL,
                    0,
                    LightTexture.FULL_BRIGHT
            );
        }

        poseStack.popPose();
    }

    private static void renderDialogueBackground(
            Matrix4f matrix,
            MultiBufferSource buffer,
            float x,
            float y,
            int width,
            int lineHeight
    ) {
        float left = x - 1.0F;
        float right = x + width + 1.0F;
        float top = y - 1.0F;
        float bottom = y + lineHeight;

        // Shader del fondo de textos (POSITION_COLOR_LIGHTMAP).
        // La profundidad negativa lo coloca detras del texto y evita
        // que el fondo semitransparente pinte encima de las letras.
        VertexConsumer vertices = buffer.getBuffer(RenderType.textBackground());
        vertices.addVertex(matrix, left, bottom, DIALOGUE_BACKGROUND_DEPTH)
                .setColor(DIALOGUE_BACKGROUND)
                .setLight(LightTexture.FULL_BRIGHT);
        vertices.addVertex(matrix, right, bottom, DIALOGUE_BACKGROUND_DEPTH)
                .setColor(DIALOGUE_BACKGROUND)
                .setLight(LightTexture.FULL_BRIGHT);
        vertices.addVertex(matrix, right, top, DIALOGUE_BACKGROUND_DEPTH)
                .setColor(DIALOGUE_BACKGROUND)
                .setLight(LightTexture.FULL_BRIGHT);
        vertices.addVertex(matrix, left, top, DIALOGUE_BACKGROUND_DEPTH)
                .setColor(DIALOGUE_BACKGROUND)
                .setLight(LightTexture.FULL_BRIGHT);
    }

    @Override
    public ResourceLocation getTextureLocation(
            CnpcEntity entity
    ) {

        return entity.getSkinUrl()
                .isBlank()
                ? SkinTextureManager.resolveTexture(
                entity.getSkinId()
        )
                : SkinTextureManager.resolveUrlTexture(
                entity.getSkinUrl()
        );
    }
}

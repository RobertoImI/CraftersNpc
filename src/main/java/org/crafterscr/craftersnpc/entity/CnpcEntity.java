package org.crafterscr.craftersnpc.entity;

import org.crafterscr.craftersnpc.CraftersNpc;
import org.crafterscr.craftersnpc.route.RouteStorage;
import org.crafterscr.craftersnpc.conversation.NpcConversation;
import org.crafterscr.craftersnpc.entity.ai.NpcConversationController;
import org.crafterscr.craftersnpc.entity.ai.NpcReactionController;
import org.crafterscr.craftersnpc.shop.NpcShop;
import org.crafterscr.craftersnpc.entity.ai.NpcRouteController;
import org.crafterscr.craftersnpc.entity.ai.NpcSocialController;
import org.crafterscr.craftersnpc.storage.NpcDataMigrations;
import org.crafterscr.craftersnpc.storage.NpcSettingsStorage;
import org.crafterscr.craftersnpc.gift.NpcGiftData;
import org.crafterscr.craftersnpc.life.NpcLife;
import org.crafterscr.craftersnpc.life.NpcLifeController;
import org.crafterscr.craftersnpc.friendship.FriendshipService;

import org.crafterscr.craftersnpc.behavior.action.NpcAction;
import org.crafterscr.craftersnpc.behavior.action.NpcActionRegistry;
import org.crafterscr.craftersnpc.dialogue.DialogueBankStorage;
import org.crafterscr.craftersnpc.dialogue.DialogueEntry;
import org.crafterscr.craftersnpc.dialogue.DialogueService;

import com.google.gson.JsonObject;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

public class CnpcEntity extends PathfinderMob {
    public static final double DEFAULT_WALK_SPEED = 0.25D;
    public static final String DEFAULT_DISPLAY_NAME = "Humanoid";
    public static final int MAX_DISPLAY_NAME_LENGTH = 64;
    public static final int MAX_DIALOGUE_PHRASES = 256;
    public static final int MAX_DIALOGUE_PHRASE_LENGTH = 1024;
    private static final double MIN_WALK_SPEED = 0.05D;
    private static final double MAX_WALK_SPEED = 1.00D;
    private static final EntityDataAccessor<String> SKIN_ID = SynchedEntityData.defineId(CnpcEntity.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<String> SKIN_URL = SynchedEntityData.defineId(CnpcEntity.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<String> NPC_ID = SynchedEntityData.defineId(CnpcEntity.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<String> NPC_NAME = SynchedEntityData.defineId(CnpcEntity.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<String> ROUTE_ID = SynchedEntityData.defineId(CnpcEntity.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<Boolean> SLIM_MODEL = SynchedEntityData.defineId(CnpcEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<String> TEMPERAMENT = SynchedEntityData.defineId(CnpcEntity.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<String> DIALOGUE_TEXT = SynchedEntityData.defineId(CnpcEntity.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<Integer> DIALOGUE_TICKS = SynchedEntityData.defineId(CnpcEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> GIFTS_ENABLED = SynchedEntityData.defineId(CnpcEntity.class, EntityDataSerializers.BOOLEAN);

    /*
     * ==========================================
     * ESTADO DE ANIMACIÓN EXTERNA
     * ==========================================
     *
     * Estos datos no dependen de CraftersNpcAnimations.
     *
     * CraftersNpc simplemente almacena y sincroniza
     * qué animación externa tiene activa el NPC.
     */
    private static final EntityDataAccessor<String> ANIMATION_ID =
            SynchedEntityData.defineId(
                    CnpcEntity.class,
                    EntityDataSerializers.STRING
            );

    private static final EntityDataAccessor<Boolean> ANIMATION_LOOP =
            SynchedEntityData.defineId(
                    CnpcEntity.class,
                    EntityDataSerializers.BOOLEAN
            );

    private static final EntityDataAccessor<Long> ANIMATION_START =
            SynchedEntityData.defineId(
                    CnpcEntity.class,
                    EntityDataSerializers.LONG
            );

    private static final EntityDataAccessor<Float> ANIMATION_YAW =
            SynchedEntityData.defineId(
                    CnpcEntity.class,
                    EntityDataSerializers.FLOAT
            );

    private final List<RoutePoint> route = new ArrayList<>();
    private final List<RoutePoint> nightRefugePoints = new ArrayList<>();
    private final List<NpcScheduleEntry> schedule = new ArrayList<>();
    private final List<DialogueEntry> dialogueEntries = new ArrayList<>();
    private final NpcSocialController socialController = new NpcSocialController(this);
    private final NpcReactionController reactionController = new NpcReactionController(this);
    private final NpcRouteController routeController = new NpcRouteController(this);
    private final NpcConversationController conversationController = new NpcConversationController(this);
    private final NpcLifeController lifeController = new NpcLifeController(this);

    private int routeIndex;
    private boolean movingForward = true;
    private int waitTicks;
    private boolean routeEnabled;
    private boolean nightModeOnly;
    private int repathTicks;
    private int stuckTicks;
    private Vec3 lastProgressPos = Vec3.ZERO;
    private int noProgressTicks;
    private NpcAction activeRouteAction;
    private Map<String, String> activeRouteActionParameters = Map.of();
    private int activeRouteActionTicks;
    private String activeScheduleRouteId = "";
    private String dialogueBankId = "";
    private NpcGiftData giftData = new NpcGiftData();
    private NpcConversation conversation = new NpcConversation();
    private NpcShop shop = new NpcShop();

    private NightModeState nightModeState = NightModeState.NONE;
    private int nightRefugeIndex = -1;
    private int nightReturnRouteIndex;
    private BlockPos interactingDoorPos;
    private int doorCloseDelayTicks;

    private List<RoutePoint> cachedRoute = List.of();
    private List<RouteStorage.RoutePoint> cachedStoredRouteSource = List.of();

    private double walkSpeed = DEFAULT_WALK_SPEED;
    private UUID dialoguePlayerUuid;
    private int lastDialoguePhraseIndex = -1;
    private String lastDialogueText = "";

    protected CnpcEntity(EntityType<? extends PathfinderMob> entityType, Level level) {
        super(entityType, level);
    }

    public static AttributeSupplier.Builder createAttributes() {
        return PathfinderMob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, 20.0D)
                .add(Attributes.MOVEMENT_SPEED, DEFAULT_WALK_SPEED)
                .add(Attributes.ATTACK_DAMAGE, 3.0D)
                .add(Attributes.FOLLOW_RANGE, 24.0D);
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(1, new LookAtPlayerGoal(this, Player.class, 8.0F));
        goalSelector.addGoal(2, new RandomLookAroundGoal(this));
    }

    @Override
    protected PathNavigation createNavigation(Level level) {
        GroundPathNavigation navigation = new GroundPathNavigation(this, level);
        navigation.setCanOpenDoors(true);
        navigation.setCanPassDoors(true);
        return navigation;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(SKIN_ID, "steve");
        builder.define(SKIN_URL, "");
        builder.define(NPC_ID, "");
        builder.define(NPC_NAME, "");
        builder.define(ROUTE_ID, "");
        builder.define(SLIM_MODEL, false);
        builder.define(TEMPERAMENT, Temperament.PACIFICO.id);
        builder.define(DIALOGUE_TEXT, "");
        builder.define(DIALOGUE_TICKS, 0);
        builder.define(GIFTS_ENABLED, false);
        builder.define(
                ANIMATION_YAW,
                0.0F
        );

        builder.define(
                ANIMATION_ID,
                ""
        );

        builder.define(
                ANIMATION_LOOP,
                false
        );

        builder.define(
                ANIMATION_START,
                0L
        );
    }

    @Override
    public void tick() {
        super.tick();
        boolean conversing = !level().isClientSide && conversationController.tick();

        /*
         * Mientras exista un emote activo, PlayerAnimator debe tener
         * prioridad visual sobre la IA normal del NPC.
         *
         * Los goals vanilla (LookAtPlayerGoal, RandomLookAroundGoal),
         * LookControl, rutas y reacciones pueden modificar la orientación.
         * Por eso restauramos la rotación bloqueada después de super.tick().
         */
        if (isAnimationPlaying()) {
            lockAnimationRotation();

            if (!level().isClientSide) {
                /*
                 * El NPC permanece quieto durante el emote.
                 */
                getNavigation().stop();

                /*
                 * IMPORTANTE:
                 *
                 * Si el emote pertenece a una acción activa de ruta,
                 * debemos seguir actualizando routeController.
                 *
                 * Así waitTicks continúa bajando y, al llegar a 0,
                 * finishCurrentAction() ejecuta finish() de la acción
                 * "emote", que hace stopAnimation(), y la ruta continúa.
                 *
                 * En cambio, si el emote fue iniciado manualmente y no
                 * existe una acción de ruta activa, mantenemos al NPC
                 * congelado hasta que se use stop.
                 */
                if (activeRouteAction != null) {
                    routeController.tick();
                } else if (lifeController.isActing()) {
                    lifeController.tick();
                }

                return;
            }
        }

        if (!level().isClientSide) {
            if (tickDialogue() || conversing || lifeController.tickChat()) {
                return;
            }
            if (reactionController.tick()) {
                return;
            }
            if (!lifeController.tick()) {
                routeController.tick();
            }
        }
    }

    @Override
    public InteractionResult mobInteract(Player player, InteractionHand hand) {
        if (hand != InteractionHand.MAIN_HAND) {
            return InteractionResult.PASS;
        }
        if (level().isClientSide) {
            return InteractionResult.SUCCESS;
        }
        if (!(player instanceof ServerPlayer serverPlayer)) {
            return InteractionResult.PASS;
        }

        /* Si conversaba con otro NPC o dormía, atiende al jugador. */
        lifeController.leaveChat();
        lifeController.wakeUp();

        /* Agachado y con un objeto: regalar. Clic normal: hablar, con o sin objeto en la mano. */
        if (player.isShiftKeyDown() && acceptsGifts() && !player.getItemInHand(hand).isEmpty()) {
            return FriendshipService.giveGift(this, serverPlayer, player.getItemInHand(hand));
        }

        /* Con decisiones, tienda o misiones para este jugador abre una ventana; sin ellas, la frase sobre la cabeza de siempre. */
        if (conversationController.hasWindowFor(serverPlayer)) {
            /* Mientras huye o ataca no conversa: hablarle no debe servir para calmarlo. */
            if (reactionController.reactiveTicks() <= 0) {
                conversationController.start(serverPlayer);
            }
            return InteractionResult.CONSUME;
        }

        if (!canStartDialogue()) {
            return InteractionResult.CONSUME;
        }

        if (DialogueService.startConversation(this, serverPlayer)) {
            return InteractionResult.CONSUME;
        }
        return InteractionResult.PASS;
    }

    private boolean canStartDialogue() {
        return getDialogueTicks() <= 0;
    }

    private boolean tickDialogue() {
        int remainingTicks = getDialogueTicks();
        if (remainingTicks <= 0) {
            return false;
        }

        Player player = dialoguePlayerUuid == null ? null : level().getPlayerByUUID(dialoguePlayerUuid);
        if (player != null && player.isAlive()) {
            getLookControl().setLookAt(player, 30.0F, 30.0F);
        } else {
            lifeController.lookAtPartner();
        }
        getNavigation().stop();
        setDialogueTicks(remainingTicks - 1);
        if (remainingTicks == 1) {
            clearDialogue();
            reengageRouteNavigation();
            return false;
        }
        return true;
    }

    public void startDialogue(String text, int durationTicks, ServerPlayer player) {
        entityData.set(DIALOGUE_TEXT, text);
        setDialogueTicks(Math.max(1, durationTicks));
        dialoguePlayerUuid = player.getUUID();
        getNavigation().stop();
    }

    /** Dice algo sin que sea para un jugador, por ejemplo a otro NPC. */
    public void speak(String text, int durationTicks) {
        entityData.set(DIALOGUE_TEXT, text);
        setDialogueTicks(Math.max(1, durationTicks));
        dialoguePlayerUuid = null;
        getNavigation().stop();
    }

    public void stopSpeaking() {
        clearDialogue();
    }

    private void clearDialogue() {
        entityData.set(DIALOGUE_TEXT, "");
        setDialogueTicks(0);
        dialoguePlayerUuid = null;
    }

    private void setDialogueTicks(int ticks) {
        entityData.set(DIALOGUE_TICKS, Math.max(0, ticks));
    }

    public NpcGiftData getGiftData() {
        return giftData;
    }

    public void setGiftData(NpcGiftData giftData) {
        this.giftData = giftData == null ? new NpcGiftData() : giftData;
        syncGiftDataToClient();
    }

    public void markGiftDataChanged() {
        syncGiftDataToClient();
        setPersistenceRequired();
    }

    /** Disponible también en el cliente. Los gustos no se envían a los jugadores: tienen que descubrirlos. */
    public boolean acceptsGifts() {
        return entityData.get(GIFTS_ENABLED);
    }

    public NpcConversation getConversation() {
        return conversation;
    }

    public void setConversation(NpcConversation conversation) {
        this.conversation = conversation;
        setPersistenceRequired();
    }

    public NpcShop getShop() {
        return shop;
    }

    public void setShop(NpcShop shop) {
        this.shop = shop;
        setPersistenceRequired();
    }

    public NpcConversationController conversations() {
        return conversationController;
    }

    public NpcLifeController life() {
        return lifeController;
    }

    /** Si está huyendo o atacando. */
    public boolean isReacting() {
        return reactionController.reactiveTicks() > 0;
    }

    public NpcSocialController social() {
        return socialController;
    }

    private void syncGiftDataToClient() {
        entityData.set(GIFTS_ENABLED, giftData.isEnabled());
    }

    public String getDialogueText() {
        return entityData.get(DIALOGUE_TEXT);
    }

    public int getDialogueTicks() {
        return entityData.get(DIALOGUE_TICKS);
    }

    public List<String> getDialoguePhrases() {
        return dialogueEntries.stream().map(DialogueEntry::text).toList();
    }

    public List<DialogueEntry> getDialogueEntries() {
        return List.copyOf(dialogueEntries);
    }

    public int getLastDialoguePhraseIndex() {
        return lastDialoguePhraseIndex;
    }

    public String getLastDialogueText() {
        return lastDialogueText;
    }

    public String getDialogueBankId() {
        return dialogueBankId;
    }

    public void setDialogueBankId(String dialogueBankId) {
        this.dialogueBankId = DialogueBankStorage.normalizeBankId(dialogueBankId);
        setLastDialoguePhraseIndex(-1);
    }

    public void setLastDialoguePhraseIndex(int index) {
        lastDialoguePhraseIndex = index >= 0 && index < dialogueEntries.size() ? index : -1;
    }

    public void markDialogueUsed(int index, String text) {
        setLastDialoguePhraseIndex(index);
        lastDialogueText = DialogueEntry.normalizeText(text);
    }


    public boolean replaceDialogueEntries(List<DialogueEntry> entries) {
        if (entries.size() > MAX_DIALOGUE_PHRASES) {
            return false;
        }
        List<DialogueEntry> normalizedEntries = new ArrayList<>();
        for (DialogueEntry entry : entries) {
            if (entry.text().isEmpty() || entry.text().length() > MAX_DIALOGUE_PHRASE_LENGTH) {
                return false;
            }
            normalizedEntries.add(entry);
        }
        dialogueEntries.clear();
        dialogueEntries.addAll(normalizedEntries);
        lastDialoguePhraseIndex = -1;
        return true;
    }

    public boolean addDialoguePhrase(String phrase) {
        return addDialogueEntry(DialogueEntry.generic(phrase));
    }

    public boolean addDialogueEntry(DialogueEntry entry) {
        if (entry.text().isEmpty() || entry.text().length() > MAX_DIALOGUE_PHRASE_LENGTH || dialogueEntries.size() >= MAX_DIALOGUE_PHRASES) {
            return false;
        }
        dialogueEntries.add(entry);
        return true;
    }

    public boolean editDialoguePhrase(int index, String phrase) {
        String normalized = normalizeDialoguePhrase(phrase);
        if (index < 0 || index >= dialogueEntries.size() || normalized.isEmpty()) {
            return false;
        }
        dialogueEntries.set(index, new DialogueEntry(normalized));
        return true;
    }

    public boolean removeDialoguePhrase(int index) {
        if (index < 0 || index >= dialogueEntries.size()) {
            return false;
        }
        dialogueEntries.remove(index);
        if (lastDialoguePhraseIndex == index) {
            lastDialoguePhraseIndex = -1;
        } else if (lastDialoguePhraseIndex > index) {
            lastDialoguePhraseIndex--;
        }
        return true;
    }

    private static String normalizeDialoguePhrase(String phrase) {
        String normalized = phrase == null ? "" : phrase.strip();
        return normalized.length() <= MAX_DIALOGUE_PHRASE_LENGTH ? normalized : "";
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        /* El golpe afecta la amistad aunque el daño a NPCs esté desactivado. */
        if (!level().isClientSide && source.getEntity() instanceof ServerPlayer attacker) {
            FriendshipService.onHit(this, attacker);
        }

        if (!level().isClientSide && level() instanceof ServerLevel serverLevel && !NpcSettingsStorage.get(serverLevel).isNpcDamageEnabled()) {
            return false;
        }

        boolean damaged = super.hurt(source, amount);
        if (!damaged || level().isClientSide) {
            return damaged;
        }

        lifeController.leaveChat();
        if (source.getEntity() instanceof Player player && player.isAlive()) {
            conversationController.endAll();
            reactionController.start(player);
        }
        return true;
    }

    public void tickRouteInternal() {
        tickDoorInteraction();
        updateScheduledRoute();

        boolean routineRoute = lifeController.routeId() != null;
        if (!routeEnabled && !routineRoute) {
            resetMovementTracking();
            return;
        }

        List<RoutePoint> points = currentRoute();
        if (points.isEmpty()) {
            finishCurrentAction();
            resetMovementTracking();
            waitTicks = 0;
            resetNightState();
            closeInteractingDoorIfAny();
            getNavigation().stop();

            if (!routineRoute && schedule.isEmpty() && !getAssignedRouteId().isBlank()) {
                routeEnabled = false;
                CraftersNpc.LOGGER.debug("Desactivando ruta vacía para NPC {} (RouteId={})", getNpcId(), getAssignedRouteId());
            }
            return;
        }

        routeIndex = Mth.clamp(routeIndex, 0, points.size() - 1);
        nightReturnRouteIndex = Mth.clamp(nightReturnRouteIndex, 0, points.size() - 1);

        updateNightModeState(points);


        if (waitTicks > 0) {
            beginCurrentAction(points);
            tickCurrentAction();
            waitTicks--;
            getNavigation().stop();
            resetMovementTracking();

            if (waitTicks == 0) {
                advanceAfterReached(points);
                if (waitTicks > 0) {
                    return;
                }
                Vec3 nextCenter = currentTargetPos(points);
                getNavigation().moveTo(nextCenter.x, nextCenter.y, nextCenter.z, 1.0D);
            }
            return;
        }

        Vec3 center = currentTargetPos(points);
        boolean reachedPoint = distanceToSqr(center) <= 1.8D || (getNavigation().isDone() && distanceToSqr(center) <= 2.25D);
        if (reachedPoint) {
            getNavigation().stop();
            waitTicks = currentWaitTicks(points);
            beginCurrentAction(points);
            resetMovementTracking();
            lastProgressPos = position();
            if (waitTicks <= 0) {
                advanceAfterReached(points);
                Vec3 nextCenter = currentTargetPos(points);
                getNavigation().moveTo(nextCenter.x, nextCenter.y, nextCenter.z, 1.0D);
            }
            return;
        }

        trackMovementStall(points);

        repathTicks++;
        if (repathTicks >= 10 || getNavigation().isDone()) {
            repathTicks = 0;
            boolean hasPath = getNavigation().moveTo(center.x, center.y, center.z, 1.0D);
            if (!hasPath) {
                stuckTicks += 10;
                if (stuckTicks >= 40) {
                    stuckTicks = 0;
                    advanceAfterReached(points);
                }
            } else {
                stuckTicks = 0;
            }
        }
    }

    private void trackMovementStall(List<RoutePoint> points) {
        Vec3 currentPos = position();
        if (currentPos.distanceToSqr(lastProgressPos) <= 0.04D) {
            noProgressTicks++;
        } else {
            lastProgressPos = currentPos;
            noProgressTicks = 0;
        }

        if (noProgressTicks < 100) {
            return;
        }

        noProgressTicks = 0;
        recoverFromStall(points);
        Vec3 nextCenter = currentTargetPos(points);
        getNavigation().moveTo(nextCenter.x, nextCenter.y, nextCenter.z, 1.0D);
    }

    private void recoverFromStall(List<RoutePoint> baseRoute) {
        finishCurrentAction();
        waitTicks = 0;
        resetMovementTracking();

        if (nightModeState == NightModeState.GOING_TO_REFUGE || nightModeState == NightModeState.AT_REFUGE) {
            nightModeState = NightModeState.RETURNING_TO_ROUTE;
            nightReturnRouteIndex = Mth.clamp(nightReturnRouteIndex, 0, baseRoute.size() - 1);
            return;
        }

        advanceIndex(baseRoute);
    }

    /** Abre y cierra puertas cuando es la rutina la que mueve al NPC. */
    public void tickDoors() {
        tickDoorInteraction();
    }

    private void tickDoorInteraction() {
        boolean travelling = lifeController.controlsMovement() || lifeController.isWalkingAlong() ? !getNavigation().isDone() : isTravellingRoute();
        if (interactingDoorPos != null) {
            if (!isDoor(interactingDoorPos)) {
                interactingDoorPos = null;
                doorCloseDelayTicks = 0;
            } else {
                boolean crossing = travelling && distanceToSqr(Vec3.atCenterOf(interactingDoorPos)) <= 6.25D;
                if (crossing || isStandingInDoorway(interactingDoorPos)) {
                    doorCloseDelayTicks = 20;
                } else if (doorCloseDelayTicks > 0) {
                    doorCloseDelayTicks--;
                } else {
                    setDoorOpen(interactingDoorPos, false);
                    interactingDoorPos = null;
                }
            }
        }

        /*
         * Solo abre puertas mientras camina hacia un punto. Un NPC quieto o
         * esperando no debe mantener abierta la puerta que tiene delante.
         */
        if (!travelling) {
            return;
        }

        BlockPos frontDoorPos = findDoorInFront();
        if (frontDoorPos == null) {
            return;
        }

        if (interactingDoorPos != null && !interactingDoorPos.equals(frontDoorPos)) {
            setDoorOpen(interactingDoorPos, false);
        }

        interactingDoorPos = frontDoorPos;
        boolean opened = setDoorOpen(interactingDoorPos, true);
        doorCloseDelayTicks = 20;
        if (opened) {
            swing(InteractionHand.MAIN_HAND);
        }
    }

    /** Indica si el NPC todavía tiene que caminar para llegar a su punto actual. */
    public boolean isTravellingRoute() {
        if (!routeEnabled && lifeController.routeId() == null || waitTicks > 0) {
            return false;
        }
        List<RoutePoint> points = currentRoute();
        if (routeIndex < 0 || routeIndex >= points.size()
                || nightReturnRouteIndex < 0 || nightReturnRouteIndex >= points.size()) {
            return false;
        }
        return distanceToSqr(currentTargetPos(points)) > 2.25D;
    }

    private boolean isStandingInDoorway(BlockPos doorBasePos) {
        return getBoundingBox().intersects(new AABB(doorBasePos).expandTowards(0.0D, 1.0D, 0.0D));
    }

    private BlockPos findDoorInFront() {
        Vec3 movement = getDeltaMovement();
        Vec3 horizontalMovement = new Vec3(movement.x, 0.0D, movement.z);
        Vec3 facing = horizontalMovement.lengthSqr() > 1.0E-4D ? horizontalMovement.normalize() : new Vec3(getLookAngle().x, 0.0D, getLookAngle().z).normalize();
        if (facing.lengthSqr() <= 1.0E-4D) {
            return null;
        }

        Direction direction = Direction.getNearest(facing.x, 0.0D, facing.z);
        BlockPos origin = blockPosition();
        BlockPos[] candidates = new BlockPos[] {
                origin.relative(direction),
                origin.above().relative(direction),
                origin,
                origin.above()
        };

        for (BlockPos candidate : candidates) {
            BlockPos doorBase = getDoorBasePos(candidate);
            if (doorBase != null) {
                return doorBase;
            }
        }
        return null;
    }

    private boolean isDoor(BlockPos pos) {
        return getDoorBasePos(pos) != null;
    }

    private BlockPos getDoorBasePos(BlockPos pos) {
        BlockState state = level().getBlockState(pos);
        if (!(state.getBlock() instanceof DoorBlock)) {
            return null;
        }
        if (state.getValue(DoorBlock.HALF) == DoubleBlockHalf.LOWER) {
            return pos;
        }
        return pos.below();
    }

    /** Devuelve true solo si el estado de la puerta cambió. */
    private boolean setDoorOpen(BlockPos doorBasePos, boolean open) {
        BlockState doorState = level().getBlockState(doorBasePos);
        if (!(doorState.getBlock() instanceof DoorBlock doorBlock)) {
            return false;
        }
        if (doorState.getValue(DoorBlock.OPEN) == open) {
            return false;
        }
        doorBlock.setOpen(this, level(), doorState, doorBasePos, open);
        return true;
    }

    private void updateNightModeState(List<RoutePoint> baseRoute) {
        if (!nightModeOnly || nightRefugePoints.isEmpty()) {
            if (nightModeState == NightModeState.RETURNING_TO_ROUTE) {
                resetNightState();
            }
            return;
        }

        if (level().isNight()) {
            if (nightModeState == NightModeState.NONE) {
                finishCurrentAction();
                startNightRefugeDetour();
            }
            return;
        }

        if (nightModeState == NightModeState.GOING_TO_REFUGE || nightModeState == NightModeState.AT_REFUGE) {
            finishCurrentAction();
            nightModeState = NightModeState.RETURNING_TO_ROUTE;
            nightReturnRouteIndex = Mth.clamp(nightReturnRouteIndex, 0, baseRoute.size() - 1);
            waitTicks = 0;
            resetMovementTracking();
        }
    }

    private void startNightRefugeDetour() {
        if (nightRefugePoints.isEmpty()) {
            return;
        }
        int closest = 0;
        double best = Double.MAX_VALUE;
        for (int i = 0; i < nightRefugePoints.size(); i++) {
            double dist = distanceToSqr(nightRefugePoints.get(i).pos());
            if (dist < best) {
                best = dist;
                closest = i;
            }
        }
        nightRefugeIndex = closest;
        nightReturnRouteIndex = routeIndex;
        nightModeState = NightModeState.GOING_TO_REFUGE;
        waitTicks = 0;
        resetMovementTracking();
    }

    private Vec3 currentTargetPos(List<RoutePoint> baseRoute) {
        if ((nightModeState == NightModeState.GOING_TO_REFUGE || nightModeState == NightModeState.AT_REFUGE) && isValidNightTarget()) {
            return nightRefugePoints.get(nightRefugeIndex).pos();
        }
        if (nightModeState == NightModeState.GOING_TO_REFUGE || nightModeState == NightModeState.AT_REFUGE) {
            CraftersNpc.LOGGER.debug("Night target inválido para NPC {} (state={}, index={})", getNpcId(), nightModeState, nightRefugeIndex);
            resetNightState();
        }
        if (nightModeState == NightModeState.RETURNING_TO_ROUTE) {
            return baseRoute.get(nightReturnRouteIndex).pos();
        }

        return baseRoute.get(routeIndex).pos();
    }

    private int currentWaitTicks(List<RoutePoint> baseRoute) {
        if ((nightModeState == NightModeState.GOING_TO_REFUGE || nightModeState == NightModeState.AT_REFUGE) && isValidNightTarget()) {
            return nightRefugePoints.get(nightRefugeIndex).waitTicks();
        }
        if (nightModeState == NightModeState.GOING_TO_REFUGE || nightModeState == NightModeState.AT_REFUGE) {
            resetNightState();
            return baseRoute.get(routeIndex).waitTicks();
        }
        if (nightModeState == NightModeState.RETURNING_TO_ROUTE) {
            return 0;
        }

        return baseRoute.get(routeIndex).waitTicks();
    }

    private void advanceAfterReached(List<RoutePoint> baseRoute) {
        finishCurrentAction();
        if (nightModeState == NightModeState.GOING_TO_REFUGE) {
            nightModeState = NightModeState.AT_REFUGE;
            return;
        }
        if (nightModeState == NightModeState.AT_REFUGE) {
            if (nightModeOnly && level().isNight()) {
                waitTicks = 20;
                return;
            }
            nightModeState = NightModeState.RETURNING_TO_ROUTE;
            return;
        }
        if (nightModeState == NightModeState.RETURNING_TO_ROUTE) {
            resetNightState();
            return;
        }

        advanceIndex(baseRoute);
    }

    private void beginCurrentAction(List<RoutePoint> baseRoute) {
        if (activeRouteAction != null || nightModeState != NightModeState.NONE || routeIndex < 0 || routeIndex >= baseRoute.size()) {
            return;
        }
        RoutePoint point = baseRoute.get(routeIndex);
        NpcActionRegistry.find(point.actionId()).ifPresent(action -> {
            activeRouteAction = action;
            activeRouteActionParameters = point.actionParameters();
            activeRouteActionTicks = 0;
            action.start(this, activeRouteActionParameters);
        });
    }

    private void tickCurrentAction() {
        if (activeRouteAction != null) {
            activeRouteAction.tick(this, activeRouteActionParameters, activeRouteActionTicks++);
        }
    }

    public void finishCurrentAction() {
        if (activeRouteAction == null) {
            return;
        }
        activeRouteAction.finish(this, activeRouteActionParameters);
        activeRouteAction = null;
        activeRouteActionParameters = Map.of();
        activeRouteActionTicks = 0;
    }

    private void updateScheduledRoute() {
        String routineRoute = lifeController.routeId();
        if (routineRoute != null) {
            if (!routineRoute.equals(activeScheduleRouteId)) {
                switchEffectiveRoute(routineRoute);
            }
            return;
        }
        if (schedule.isEmpty()) {
            if (!activeScheduleRouteId.isEmpty()) {
                switchEffectiveRoute("");
            }
            return;
        }

        int dayTime = (int) Math.floorMod(level().getDayTime(), NpcScheduleEntry.DAY_TICKS);
        String effectiveRouteId = schedule.stream()
                .filter(entry -> entry.contains(dayTime))
                .map(NpcScheduleEntry::routeId)
                .findFirst()
                .orElseGet(() -> fallbackRouteId(dayTime));
        if (!effectiveRouteId.equals(activeScheduleRouteId)) {
            switchEffectiveRoute(effectiveRouteId);
        }
    }

    private String fallbackRouteId(int dayTime) {
        String assignedRouteId = getAssignedRouteId();
        if (!assignedRouteId.isBlank()) {
            return assignedRouteId;
        }

        return schedule.stream()
                .min(Comparator.comparingInt(entry -> Math.floorMod(dayTime - entry.endTime(), NpcScheduleEntry.DAY_TICKS)))
                .map(NpcScheduleEntry::routeId)
                .orElse("");
    }

    private void switchEffectiveRoute(String routeId) {
        finishCurrentAction();
        activeScheduleRouteId = routeId;
        cachedRoute = List.of();
        cachedStoredRouteSource = List.of();
        routeIndex = 0;
        movingForward = true;
        waitTicks = 0;
        resetMovementTracking();
        resetNightState();
        closeInteractingDoorIfAny();
        getNavigation().stop();
    }

    private String effectiveRouteId() {
        return schedule.isEmpty() && lifeController.routeId() == null ? getAssignedRouteId() : activeScheduleRouteId;
    }

    private List<RoutePoint> currentRoute() {
        String routeId = effectiveRouteId();
        if (level() instanceof ServerLevel serverLevel && !routeId.isBlank()) {
            List<RouteStorage.RoutePoint> stored = RouteStorage.get(serverLevel).getRoute(routeId);
            if (!stored.isEmpty()) {
                if (stored != cachedStoredRouteSource) {
                    cachedStoredRouteSource = stored;
                    cachedRoute = stored.stream()
                            .map(p -> new RoutePoint(new Vec3(p.x(), p.y(), p.z()), normalizeWaitTicks(p.waitTicks()), p.actionId(), p.actionParameters()))
                            .toList();
                }
                return cachedRoute;
            }
        }
        cachedStoredRouteSource = List.of();
        cachedRoute = List.of();
        return schedule.isEmpty() && lifeController.routeId() == null ? route : List.of();
    }

    private static int normalizeWaitTicks(int rawWait) {
        return Mth.clamp(rawWait, 0, 3600 * 20);
    }

    private void advanceIndex(List<RoutePoint> points) {
        int size = points.size();
        if (size <= 1) {
            return;
        }

        if (isLoopRoute(points)) {
            routeIndex = (routeIndex + 1) % size;
            return;
        }

        if (movingForward) {
            if (routeIndex >= size - 1) {
                movingForward = false;
                routeIndex--;
            } else {
                routeIndex++;
            }
        } else {
            if (routeIndex <= 0) {
                movingForward = true;
                routeIndex++;
            } else {
                routeIndex--;
            }
        }
    }

    private static boolean isLoopRoute(List<RoutePoint> points) {
        if (points.size() < 3) {
            return false;
        }

        BlockPos first = BlockPos.containing(points.get(0).pos());
        BlockPos last = BlockPos.containing(points.get(points.size() - 1).pos());
        return first.distManhattan(last) <= 1;
    }

    public void addNightRefugePoint(Vec3 pos, int waitSeconds) {
        nightRefugePoints.add(new RoutePoint(pos, Mth.clamp(waitSeconds, 0, 3600) * 20));
    }

    public void clearNightRefugePoints() {
        nightRefugePoints.clear();
        resetNightState();
        waitTicks = 0;
        resetMovementTracking();
        lastProgressPos = position();
        reengageRouteNavigation();
    }

    public List<String> nightRefugeSummary() {
        List<String> summary = new ArrayList<>();
        for (int i = 0; i < nightRefugePoints.size(); i++) {
            RoutePoint point = nightRefugePoints.get(i);
            summary.add("#" + i + " (" + Mth.floor(point.pos().x) + "," + Mth.floor(point.pos().y) + "," + Mth.floor(point.pos().z) + ") wait=" + (point.waitTicks() / 20) + "s");
        }
        return summary;
    }

    public List<NpcScheduleEntry> getSchedule() {
        return List.copyOf(schedule);
    }

    public void setScheduleEntry(NpcScheduleEntry entry) {
        for (NpcScheduleEntry existing : schedule) {
            boolean sameInterval = existing.startTime() == entry.startTime() && existing.endTime() == entry.endTime();
            if (!sameInterval && existing.overlaps(entry)) {
                throw new IllegalArgumentException("La franja se superpone con " + existing.startTime() + "-" + existing.endTime() + ".");
            }
        }
        schedule.removeIf(existing -> existing.startTime() == entry.startTime() && existing.endTime() == entry.endTime());
        schedule.add(entry);
        schedule.sort(Comparator.comparingInt(NpcScheduleEntry::startTime));
        routeEnabled = true;
        switchEffectiveRoute("");
    }

    public boolean isRouteEnabledForPreset() {
        return routeEnabled;
    }

    public List<RoutePoint> getPresetRoutePoints() {
        return List.copyOf(route);
    }

    public List<RoutePoint> getPresetNightRefugePoints() {
        return List.copyOf(nightRefugePoints);
    }

    public JsonObject socialConfigForPreset() {
        return socialController.presetConfig();
    }

    public void applyPresetData(String npcId, String npcName, String skinId, boolean slimModel, Temperament temperament, double walkSpeed,
                                String assignedRouteId, boolean routeEnabled, boolean nightModeOnly, List<DialogueEntry> dialogues,
                                List<RoutePoint> presetRoute, List<NpcScheduleEntry> scheduleEntries, List<RoutePoint> nightRefuges,
                                JsonObject socialConfig) {
        finishCurrentAction();
        setNpcId(npcId);
        setNpcName(npcName);
        setSkinId(skinId);
        setSlimModel(slimModel);
        setTemperament(temperament);
        setWalkSpeed(walkSpeed);
        setAssignedRouteId(assignedRouteId);
        replaceDialogueEntries(dialogues);

        schedule.clear();
        for (NpcScheduleEntry entry : scheduleEntries) {
            if (schedule.stream().noneMatch(existing -> existing.overlaps(entry))) {
                schedule.add(entry);
            }
        }
        schedule.sort(Comparator.comparingInt(NpcScheduleEntry::startTime));

        route.clear();
        route.addAll(presetRoute);
        nightRefugePoints.clear();
        nightRefugePoints.addAll(nightRefuges);
        this.routeEnabled = routeEnabled || !schedule.isEmpty();
        this.nightModeOnly = nightModeOnly;
        switchEffectiveRoute("");
        reengageRouteNavigation();
    }

    /** Lo que un preset guarda además de rutas y frases: regalos, conversación, tienda, skin por URL y manos. */
    public CompoundTag presetExtras() {
        CompoundTag tag = new CompoundTag();
        tag.putString("SkinUrl", getSkinUrl());
        tag.put("Gifts", giftData.save());
        tag.put("Conversation", conversation.save());
        CompoundTag shopTag = shop.save(registryAccess());
        /* Las compras de los jugadores son de este NPC, no del preset. */
        NpcShop.clearSales(shopTag);
        tag.put("Shop", shopTag);
        tag.put("Life", lifeController.config().save());
        tag.put("MainHand", getMainHandItem().saveOptional(registryAccess()));
        tag.put("OffHand", getOffhandItem().saveOptional(registryAccess()));
        return tag;
    }

    /** Los presets antiguos no traen estos datos; en ese caso no cambia nada. */
    public void applyPresetExtras(CompoundTag tag) {
        if (tag.isEmpty()) {
            return;
        }
        if (!tag.getString("SkinUrl").isBlank()) {
            setSkinUrl(tag.getString("SkinUrl"));
        }
        setGiftData(NpcGiftData.load(tag.getCompound("Gifts")).sanitize());
        setConversation(NpcConversation.load(tag.getCompound("Conversation")).sanitize());
        setShop(NpcShop.load(tag.getCompound("Shop"), registryAccess()));
        if (tag.contains("Life")) {
            lifeController.setConfig(NpcLife.load(tag.getCompound("Life")));
        }
        setItemInHand(InteractionHand.MAIN_HAND, ItemStack.parseOptional(registryAccess(), tag.getCompound("MainHand")));
        setItemInHand(InteractionHand.OFF_HAND, ItemStack.parseOptional(registryAccess(), tag.getCompound("OffHand")));
    }

    public boolean removeScheduleEntry(int index) {
        if (index < 0 || index >= schedule.size()) {
            return false;
        }
        schedule.remove(index);
        switchEffectiveRoute("");
        return true;
    }

    public int removeScheduleEntriesForRoute(String routeId) {
        int previousSize = schedule.size();
        schedule.removeIf(entry -> entry.routeId().equalsIgnoreCase(routeId));
        int removed = previousSize - schedule.size();
        if (removed > 0) {
            switchEffectiveRoute("");
        }
        return removed;
    }

    public void setRouteEnabled(boolean routeEnabled) {
        this.routeEnabled = routeEnabled;
        if (!routeEnabled) {
            finishCurrentAction();
            resetMovementTracking();
            waitTicks = 0;
            closeInteractingDoorIfAny();
            getNavigation().stop();
            return;
        }
        reengageRouteNavigation();
    }

    public String getSkinId() {
        return entityData.get(SKIN_ID);
    }

    public void setSkinId(String skinId) {
        entityData.set(SKIN_ID, normalizeId(skinId));
        entityData.set(SKIN_URL, "");
    }

    public String getSkinUrl() {
        return entityData.get(SKIN_URL);
    }

    public void setSkinUrl(String skinUrl) {
        entityData.set(SKIN_URL, skinUrl);
    }

    public void setNpcId(String npcId) {
        String previousNpcId = getNpcId();
        String normalizedNpcId = normalizeId(npcId);
        entityData.set(NPC_ID, normalizedNpcId);
        if (!level().isClientSide) {
            NpcRegistry.updateNpcId(this, previousNpcId, normalizedNpcId);
        }
    }

    public String getNpcId() {
        return entityData.get(NPC_ID);
    }

    public void setNpcName(String npcName) {
        String normalized = npcName == null ? "" : npcName.strip().replaceAll("\\p{Cc}", "");
        entityData.set(NPC_NAME, normalized.length() > MAX_DISPLAY_NAME_LENGTH
                ? normalized.substring(0, MAX_DISPLAY_NAME_LENGTH) : normalized);
    }

    public String getNpcName() {
        return entityData.get(NPC_NAME);
    }

    @Override
    public net.minecraft.network.chat.Component getName() {
        String npcName = getNpcName();
        return net.minecraft.network.chat.Component.literal(npcName.isBlank() ? DEFAULT_DISPLAY_NAME : npcName);
    }

    public void setAssignedRouteId(String routeId) {
        finishCurrentAction();
        entityData.set(ROUTE_ID, normalizeId(routeId));
        cachedRoute = List.of();
        cachedStoredRouteSource = List.of();
        routeIndex = 0;
        movingForward = true;
        waitTicks = 0;
        resetMovementTracking();
        resetNightState();
        closeInteractingDoorIfAny();
        reengageRouteNavigation();
    }

    public String getAssignedRouteId() {
        return entityData.get(ROUTE_ID);
    }

    public boolean isSlimModel() {
        return entityData.get(SLIM_MODEL);
    }

    public Temperament getTemperament() {
        return Temperament.fromId(entityData.get(TEMPERAMENT));
    }

    public void setTemperament(Temperament temperament) {
        entityData.set(TEMPERAMENT, temperament.id);
    }

    public void setSlimModel(boolean slimModel) {
        entityData.set(SLIM_MODEL, slimModel);
    }

    /*
     * ==========================================
     * ANIMACIONES EXTERNAS
     * ==========================================
     */

    public String getAnimationId() {
        return entityData.get(
                ANIMATION_ID
        );
    }

    public boolean isAnimationLooping() {
        return entityData.get(
                ANIMATION_LOOP
        );
    }

    public long getAnimationStart() {
        return entityData.get(
                ANIMATION_START
        );
    }

    public float getAnimationYaw() {
        return entityData.get(
                ANIMATION_YAW
        );
    }

    public boolean isAnimationPlaying() {
        return !getAnimationId()
                .isBlank();
    }

    /*
     * Inicia una animación.
     *
     * CraftersNpc NO sabe cómo renderizarla.
     * Únicamente sincroniza el estado.
     *
     * El addon CraftersNpcAnimations será quien
     * interprete animationId.
     */
    public void playAnimation(
            String animationId,
            boolean loop
    ) {

        if (animationId == null
                || animationId.isBlank()) {

            stopAnimation();
            return;
        }

        /*
         * Guardamos la orientación VISUAL REAL del cuerpo justo antes
         * de comenzar el emote.
         *
         * yBodyRot representa mejor la dirección que el jugador ve en
         * pantalla que getYRot(), que puede quedar desfasado respecto
         * al cuerpo después de que la IA haya mirado a otro lado.
         */
        float lockedYaw =
                yBodyRot;

        /*
         * Sincronizamos entidad, cuerpo y cabeza con esa dirección antes
         * de activar el emote para evitar que Minecraft interpole desde
         * una orientación anterior.
         */
        setYRot(
                lockedYaw
        );

        yRotO =
                lockedYaw;

        yBodyRot =
                lockedYaw;

        yBodyRotO =
                lockedYaw;

        yHeadRot =
                lockedYaw;

        yHeadRotO =
                lockedYaw;

        entityData.set(
                ANIMATION_YAW,
                lockedYaw
        );

        entityData.set(
                ANIMATION_ID,
                normalizeId(
                        animationId
                )
        );

        entityData.set(
                ANIMATION_LOOP,
                loop
        );

        entityData.set(
                ANIMATION_START,
                level().getGameTime()
        );

        /*
         * Detener navegación inmediatamente.
         */
        if (!level().isClientSide) {

            getNavigation().stop();
        }

        lockAnimationRotation();
    }

    /*
     * Detiene la animación externa y devuelve el control del NPC
     * a sus sistemas normales de movimiento, ruta e IA.
     */
    public void stopAnimation() {
        /*
         * Conservamos como orientación base la dirección actual del NPC
         * al terminar el emote. Así la IA puede volver a tomar control
         * sin saltar a una orientación antigua.
         */
        float currentYaw =
                getYRot();

        yBodyRot =
                currentYaw;

        yBodyRotO =
                currentYaw;

        yHeadRot =
                currentYaw;

        yHeadRotO =
                currentYaw;

        yRotO =
                currentYaw;

        entityData.set(
                ANIMATION_ID,
                ""
        );

        entityData.set(
                ANIMATION_LOOP,
                false
        );

        entityData.set(
                ANIMATION_START,
                0L
        );

        entityData.set(
                ANIMATION_YAW,
                currentYaw
        );

        if (!level().isClientSide) {
            resetMovementTracking();
            reengageRouteNavigation();
        }
    }

    /*
     * Mantiene fija la orientación que tenía el NPC cuando comenzó
     * el emote. Es necesario bloquear entidad, cuerpo y cabeza porque
     * Minecraft interpola estas rotaciones de forma independiente.
     */
    private void lockAnimationRotation() {
        float yaw =
                getAnimationYaw();

        setYRot(
                yaw
        );

        yRotO =
                yaw;

        yBodyRot =
                yaw;

        yBodyRotO =
                yaw;

        yHeadRot =
                yaw;

        yHeadRotO =
                yaw;

        /*
         * La inclinación vertical de la cabeza queda neutral como base.
         * Si el emote anima la cabeza, PlayerAnimator aplicará después
         * sus propios canales sobre el modelo.
         */
        setXRot(
                0.0F
        );

        xRotO =
                0.0F;
    }

    public boolean isNightModeOnly() {
        return nightModeOnly;
    }

    public double getWalkSpeed() {
        return walkSpeed;
    }

    public void setWalkSpeed(double speed) {
        walkSpeed = Mth.clamp(speed, MIN_WALK_SPEED, MAX_WALK_SPEED);
        if (getAttribute(Attributes.MOVEMENT_SPEED) != null) {
            getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(walkSpeed);
        }
    }

    public void setNightModeOnly(boolean nightModeOnly) {
        this.nightModeOnly = nightModeOnly;
        if (!nightModeOnly) {
            resetNightState();
            waitTicks = 0;
            resetMovementTracking();
            lastProgressPos = position();
            reengageRouteNavigation();
        }
    }

    public void forceRecoverFromStall() {
        if (!routeEnabled) {
            return;
        }
        List<RoutePoint> points = currentRoute();
        if (points.isEmpty()) {
            return;
        }
        routeIndex = Mth.clamp(routeIndex, 0, points.size() - 1);
        nightReturnRouteIndex = Mth.clamp(nightReturnRouteIndex, 0, points.size() - 1);
        recoverFromStall(points);
        lastProgressPos = position();
        Vec3 nextCenter = currentTargetPos(points);
        getNavigation().moveTo(nextCenter.x, nextCenter.y, nextCenter.z, 1.0D);
    }

    public String debugRouteState() {
        List<RoutePoint> points = currentRoute();
        String target = points.isEmpty() ? "none" : formatVec3(currentTargetPos(points));
        return "routeEnabled=" + routeEnabled
                + ", routeId=" + getAssignedRouteId()
                + ", effectiveRouteId=" + effectiveRouteId()
                + ", scheduleEntries=" + schedule.size()
                + ", routePoints=" + points.size()
                + ", routeIndex=" + routeIndex
                + ", movingForward=" + movingForward
                + ", waitTicks=" + waitTicks
                + ", repathTicks=" + repathTicks
                + ", stuckTicks=" + stuckTicks
                + ", noProgressTicks=" + noProgressTicks
                + ", nightModeOnly=" + nightModeOnly
                + ", walkSpeed=" + String.format(Locale.ROOT, "%.2f", walkSpeed)
                + ", temperament=" + getTemperament().id
                + ", reaction=" + reactionController.debugState()
                + ", reactiveTicks=" + reactionController.reactiveTicks()
                + ", nightState=" + nightModeState
                + ", nightRefugeIndex=" + nightRefugeIndex
                + ", nightRefugeCount=" + nightRefugePoints.size()
                + ", nightReturnRouteIndex=" + nightReturnRouteIndex
                + ", pos=" + formatVec3(position())
                + ", target=" + target;
    }

    private String formatVec3(Vec3 vec) {
        return "(" + Mth.floor(vec.x) + "," + Mth.floor(vec.y) + "," + Mth.floor(vec.z) + ")";
    }

    public void resetMovementTracking() {
        repathTicks = 0;
        stuckTicks = 0;
        noProgressTicks = 0;
    }

    private void resetNightState() {
        nightModeState = NightModeState.NONE;
        nightRefugeIndex = -1;
    }

    private boolean isValidNightTarget() {
        return nightRefugeIndex >= 0 && nightRefugeIndex < nightRefugePoints.size();
    }

    public void reengageRouteNavigation() {
        getNavigation().stop();
        if (lifeController.controlsMovement() || !routeEnabled && lifeController.routeId() == null) {
            return;
        }
        List<RoutePoint> points = currentRoute();
        if (points.isEmpty()) {
            return;
        }
        routeIndex = Mth.clamp(routeIndex, 0, points.size() - 1);
        nightReturnRouteIndex = Mth.clamp(nightReturnRouteIndex, 0, points.size() - 1);
        Vec3 nextCenter = currentTargetPos(points);
        getNavigation().moveTo(nextCenter.x, nextCenter.y, nextCenter.z, 1.0D);
    }

    public void stopRouteForReaction() {
        lifeController.interrupt();
        finishCurrentAction();
        waitTicks = 0;
        resetMovementTracking();
        closeInteractingDoorIfAny();
        getNavigation().stop();
    }

    private static boolean isFinite(Vec3 pos) {
        return Double.isFinite(pos.x) && Double.isFinite(pos.y) && Double.isFinite(pos.z);
    }

    private static String normalizeId(String raw) {
        return raw == null ? "" : raw.toLowerCase(Locale.ROOT);
    }

    private static int decodeWaitTicks(CompoundTag pointTag) {
        int rawWait = pointTag.getInt("Wait");
        if (pointTag.contains("WaitIsTicks", Tag.TAG_BYTE) && pointTag.getBoolean("WaitIsTicks")) {
            return normalizeWaitTicks(rawWait);
        }
        return normalizeWaitTicks(rawWait * 20);
    }

    public void closeInteractingDoorIfAny() {
        if (interactingDoorPos != null) {
            setDoorOpen(interactingDoorPos, false);
        }
        interactingDoorPos = null;
        doorCloseDelayTicks = 0;
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        NpcDataMigrations.writeCurrentVersion(tag);
        tag.putString("Skin", getSkinId());
        tag.putString("SkinUrl", getSkinUrl());
        tag.putString("NpcId", getNpcId());
        tag.putString("NpcName", getNpcName());
        tag.putString("RouteId", getAssignedRouteId());
        tag.putBoolean("SlimModel", isSlimModel());

        tag.putString(
                "ExternalAnimationId",
                getAnimationId()
        );

        tag.putBoolean(
                "ExternalAnimationLoop",
                isAnimationLooping()
        );

        tag.putLong(
                "ExternalAnimationStart",
                getAnimationStart()
        );

        tag.putFloat(
                "ExternalAnimationYaw",
                getAnimationYaw()
        );

        tag.putBoolean("RouteEnabled", routeEnabled);
        tag.putBoolean("NightModeOnly", nightModeOnly);
        tag.putDouble("WalkSpeed", walkSpeed);
        tag.putString("Temperament", getTemperament().id);
        tag.putString("DialogueBank", dialogueBankId);
        tag.putInt("RouteIndex", routeIndex);
        tag.putBoolean("MovingForward", movingForward);
        tag.putInt("WaitTicks", waitTicks);
        tag.putInt("RepathTicks", repathTicks);
        tag.putInt("StuckTicks", stuckTicks);
        tag.putInt("NightModeState", nightModeState.ordinal());
        tag.putInt("NightRefugeIndex", nightRefugeIndex);
        tag.putInt("NightReturnRouteIndex", nightReturnRouteIndex);

        ListTag dialogueTag = new ListTag();
        for (DialogueEntry entry : dialogueEntries) {
            dialogueTag.add(entry.save());
        }
        tag.put("DialoguePhrases", dialogueTag);
        tag.put("Gifts", giftData.save());
        tag.put("Conversation", conversation.save());
        tag.put("Shop", shop.save(registryAccess()));
        tag.put(NpcSocialController.MEMORIES_TAG, socialController.save());
        tag.put("Life", lifeController.save());


        ListTag scheduleTag = new ListTag();
        for (NpcScheduleEntry entry : schedule) {
            scheduleTag.add(entry.save());
        }
        tag.put("Schedule", scheduleTag);

        ListTag points = new ListTag();
        for (RoutePoint point : route) {
            CompoundTag p = new CompoundTag();
            p.putDouble("X", point.pos().x);
            p.putDouble("Y", point.pos().y);
            p.putDouble("Z", point.pos().z);
            p.putInt("Wait", point.waitTicks());
            p.putBoolean("WaitIsTicks", true);
            RouteStorage.writeAction(p, point.actionId(), point.actionParameters());
            points.add(p);
        }
        tag.put("Route", points);

        ListTag refugesTag = new ListTag();
        for (RoutePoint point : nightRefugePoints) {
            CompoundTag p = new CompoundTag();
            p.putDouble("X", point.pos().x);
            p.putDouble("Y", point.pos().y);
            p.putDouble("Z", point.pos().z);
            p.putInt("Wait", point.waitTicks());
            p.putBoolean("WaitIsTicks", true);
            refugesTag.add(p);
        }
        tag.put("NightRefuges", refugesTag);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        NpcDataMigrations.migrateEntityData(tag);
        setSkinId(tag.contains("Skin", Tag.TAG_STRING) ? tag.getString("Skin") : "steve");
        if (tag.contains("SkinUrl", Tag.TAG_STRING)) {
            setSkinUrl(tag.getString("SkinUrl"));
        }
        setNpcId(tag.contains("NpcId", Tag.TAG_STRING) ? tag.getString("NpcId") : "");
        setNpcName(tag.contains("NpcName", Tag.TAG_STRING) ? tag.getString("NpcName") : "");
        setAssignedRouteId(tag.contains("RouteId", Tag.TAG_STRING) ? tag.getString("RouteId") : "");
        setSlimModel(tag.getBoolean("SlimModel"));

        if (
                tag.contains(
                        "ExternalAnimationId",
                        Tag.TAG_STRING
                )
        ) {

            entityData.set(
                    ANIMATION_ID,
                    tag.getString(
                            "ExternalAnimationId"
                    )
            );
        }

        if (
                tag.contains(
                        "ExternalAnimationLoop",
                        Tag.TAG_BYTE
                )
        ) {

            entityData.set(
                    ANIMATION_LOOP,
                    tag.getBoolean(
                            "ExternalAnimationLoop"
                    )
            );
        }

        if (
                tag.contains(
                        "ExternalAnimationStart",
                        Tag.TAG_LONG
                )
        ) {

            entityData.set(
                    ANIMATION_START,
                    tag.getLong(
                            "ExternalAnimationStart"
                    )
            );
        }

        if (
                tag.contains(
                        "ExternalAnimationYaw",
                        Tag.TAG_FLOAT
                )
        ) {

            entityData.set(
                    ANIMATION_YAW,
                    tag.getFloat(
                            "ExternalAnimationYaw"
                    )
            );
        } else {

            /*
             * Compatibilidad con NPCs guardados antes de existir
             * ExternalAnimationYaw: conservamos su orientación actual.
             */
            entityData.set(
                    ANIMATION_YAW,
                    getYRot()
            );
        }

        routeEnabled = tag.getBoolean("RouteEnabled");
        nightModeOnly = tag.getBoolean("NightModeOnly");
        setWalkSpeed(tag.contains("WalkSpeed", Tag.TAG_DOUBLE) ? tag.getDouble("WalkSpeed") : DEFAULT_WALK_SPEED);
        setTemperament(Temperament.fromId(tag.getString("Temperament")));
        setDialogueBankId(tag.contains("DialogueBank", Tag.TAG_STRING) ? tag.getString("DialogueBank") : "");
        routeIndex = tag.getInt("RouteIndex");
        movingForward = tag.getBoolean("MovingForward");
        waitTicks = normalizeWaitTicks(tag.getInt("WaitTicks"));
        repathTicks = Mth.clamp(tag.getInt("RepathTicks"), 0, 200);
        stuckTicks = Mth.clamp(tag.getInt("StuckTicks"), 0, 200);

        int nightStateIndex = tag.getInt("NightModeState");
        nightModeState = nightStateIndex >= 0 && nightStateIndex < NightModeState.values().length ? NightModeState.values()[nightStateIndex] : NightModeState.NONE;
        nightRefugeIndex = tag.getInt("NightRefugeIndex");
        nightReturnRouteIndex = tag.getInt("NightReturnRouteIndex");

        dialogueEntries.clear();
        ListTag dialogueTag = tag.getList("DialoguePhrases", Tag.TAG_COMPOUND);
        for (Tag value : dialogueTag) {
            addDialogueEntry(DialogueEntry.load((CompoundTag) value));
        }
        setLastDialoguePhraseIndex(-1);
        clearDialogue();
        giftData = tag.contains("Gifts", Tag.TAG_COMPOUND) ? NpcGiftData.load(tag.getCompound("Gifts")) : new NpcGiftData();
        syncGiftDataToClient();
        conversation = NpcConversation.load(tag.getCompound("Conversation"));
        shop = NpcShop.load(tag.getCompound("Shop"), registryAccess());
        socialController.load(tag.getList(NpcSocialController.MEMORIES_TAG, Tag.TAG_COMPOUND));
        lifeController.load(tag.getCompound("Life"));

        schedule.clear();
        activeScheduleRouteId = "";
        ListTag scheduleTag = tag.getList("Schedule", Tag.TAG_COMPOUND);
        for (Tag value : scheduleTag) {
            NpcScheduleEntry.load((CompoundTag) value).ifPresent(entry -> {
                if (schedule.stream().noneMatch(existing -> existing.overlaps(entry))) {
                    schedule.add(entry);
                }
            });
        }
        schedule.sort(Comparator.comparingInt(NpcScheduleEntry::startTime));
        if (!schedule.isEmpty()) {
            routeEnabled = true;
        }

        route.clear();
        ListTag points = tag.getList("Route", Tag.TAG_COMPOUND);
        for (Tag t : points) {
            CompoundTag p = (CompoundTag) t;
            Vec3 pos = new Vec3(p.getDouble("X"), p.getDouble("Y"), p.getDouble("Z"));
            if (isFinite(pos)) {
                route.add(new RoutePoint(pos, decodeWaitTicks(p), p.getString("Action"), RouteStorage.readActionParameters(p)));
            }
        }
        if (!route.isEmpty()) {
            routeIndex = Mth.clamp(routeIndex, 0, route.size() - 1);
        } else {
            routeIndex = 0;
        }

        nightRefugePoints.clear();
        ListTag refuges = tag.getList("NightRefuges", Tag.TAG_COMPOUND);
        for (Tag t : refuges) {
            CompoundTag p = (CompoundTag) t;
            Vec3 pos = new Vec3(p.getDouble("X"), p.getDouble("Y"), p.getDouble("Z"));
            if (isFinite(pos)) {
                nightRefugePoints.add(new RoutePoint(pos, decodeWaitTicks(p)));
            }
        }
        if (nightRefugePoints.isEmpty() || nightRefugeIndex < 0 || nightRefugeIndex >= nightRefugePoints.size()) {
            nightModeState = NightModeState.NONE;
            nightRefugeIndex = -1;
        }
    }

    /**
     * Dormido no debe girar la cabeza ni moverse, y al conversar solo mira a quien le habla: si no, el juego
     * le hace mirar también al jugador y tiembla entre los dos. Se llama solo cada pocos ticks.
     */
    @Override
    public void updateControlFlags() {
        super.updateControlFlags();
        if (isSleeping()) {
            goalSelector.setControlFlag(Goal.Flag.MOVE, false);
        }
        if (isSleeping() || lifeController.isChatting()) {
            goalSelector.setControlFlag(Goal.Flag.LOOK, false);
        }
    }

    @Override
    public boolean removeWhenFarAway(double distanceToClosestPlayer) {
        return false;
    }

    @Override
    public void onAddedToLevel() {
        super.onAddedToLevel();
        if (!level().isClientSide) {
            NpcRegistry.track(this);
        }
    }

    @Override
    public void remove(RemovalReason reason) {
        finishCurrentAction();
        if (!level().isClientSide) {
            lifeController.leaveChat();
            lifeController.remember();
            conversationController.endAll();
            NpcRegistry.untrack(this);
            if (reason.shouldDestroy()) {
                NpcRegistry.releaseOnDestroy(this);
            }
        }
        super.remove(reason);
    }

    public static CnpcEntity spawn(ServerLevel level, Vec3 pos, String npcId, boolean slimModel) {
        CnpcEntity entity = ModEntities.CNPC.get().create(level);
        if (entity == null) {
            throw new IllegalStateException("No se pudo crear la entidad CNPC");
        }
        entity.moveTo(pos.x, pos.y, pos.z, 0.0F, 0.0F);
        entity.setNpcId(npcId);
        entity.setSlimModel(slimModel);
        level.addFreshEntity(entity);
        return entity;
    }

    private enum NightModeState {
        NONE,
        GOING_TO_REFUGE,
        AT_REFUGE,
        RETURNING_TO_ROUTE
    }

    public enum Temperament {
        PACIFICO("pacifico"),
        AGRESIVO("agresivo"),
        ALEATORIO("aleatorio");

        private final String id;

        Temperament(String id) {
            this.id = id;
        }

        public String id() {
            return id;
        }

        public static Temperament fromId(String value) {
            String normalized = value == null ? "" : value.toLowerCase(Locale.ROOT);
            for (Temperament temperament : values()) {
                if (temperament.id.equals(normalized)) {
                    return temperament;
                }
            }
            return PACIFICO;
        }
    }

    public record RoutePoint(Vec3 pos, int waitTicks, String actionId, Map<String, String> actionParameters) {
        public RoutePoint(Vec3 pos, int waitTicks) {
            this(pos, waitTicks, "", Map.of());
        }
    }

}

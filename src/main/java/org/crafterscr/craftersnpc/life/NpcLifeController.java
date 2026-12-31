package org.crafterscr.craftersnpc.life;

import org.crafterscr.craftersnpc.Config;
import org.crafterscr.craftersnpc.behavior.action.NpcAction;
import org.crafterscr.craftersnpc.behavior.action.NpcActionRegistry;
import org.crafterscr.craftersnpc.entity.CnpcEntity;
import org.crafterscr.craftersnpc.entity.FixedPositionNpc;
import org.crafterscr.craftersnpc.entity.NpcRegistry;
import org.crafterscr.craftersnpc.mission.MissionPlace;
import org.crafterscr.craftersnpc.mission.MissionStorage;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.ai.util.LandRandomPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Vida de un NPC: sigue su rutina y participa en charlas. Si la rutina está apagada, o toca seguir una
 * ruta grabada, no mueve nada y todo funciona como siempre.
 */
public final class NpcLifeController {
    private static final int REMEMBER_TICKS = 40;
    private static final int REPATH_TICKS = 20;
    private static final int STALL_TICKS = 60;
    private static final int DETOURS_BEFORE_GIVING_UP = 6;
    private static final int CATCH_UP_TICKS = 100;
    private static final double CATCH_UP_DISTANCE_SQR = 40.0D * 40.0D;
    /** A esta distancia de un jugador puede aparecer sin que se note. */
    private static final double UNSEEN_DISTANCE = 16.0D;
    private static final int VISIT_TICKS = 20 * 40;
    private static final int BED_SEARCH = 8;
    private static final int STEP_TICKS = 160;
    private static final int WALK_BACK_TICKS = 600;
    private static final int OUTING_AHEAD_TICKS = 2500;
    private static final double STEP_DISTANCE_SQR = 4.5D * 4.5D;

    private final CnpcEntity npc;
    private NpcLife config = new NpcLife();

    private Routine.Moment current;
    private Vec3 target;
    private boolean arrived;
    private Vec3 detour;
    private int detourTicks;
    private int detours;
    private int repathTicks;
    private int stallTicks;
    private int travelTicks;
    private Vec3 lastPosition = Vec3.ZERO;
    /** Cuenta atrás de lo que esté haciendo: cambiar de sitio, comer otra vez, buscar cama. */
    private int timer;
    private BlockPos bed;
    /** Lo que tenía en la mano antes de la actividad, o null si no se le cambió. */
    private ItemStack savedHand;
    private NpcAction emote;
    private int emoteTicks;
    /** La animación guardada con el mundo es de una actividad que hay que volver a empezar. */
    private boolean staleEmote;
    private UUID companion;
    private int companionTicks;
    private Outing outing;

    private NpcChat chat;
    /** A dónde se aparta después de despedirse, o null. */
    private Vec3 stepTarget;
    private int stepTicks;
    private int stepDelay;
    /** Sitio de un NPC sin rutina: vuelve a él al terminar, para que no se vaya alejando de charla en charla. */
    private Vec3 anchor;
    /** Dónde quedó tras la última charla. Si ya no está ahí es que se movió por otra razón. */
    private Vec3 leftAt;
    private long nextChatAt;
    private final RecentPhrases recentPhrases = new RecentPhrases();

    public NpcLifeController(CnpcEntity npc) {
        this.npc = npc;
    }

    public NpcLife config() {
        return config;
    }

    /** Cambia la configuración y empieza de nuevo la actividad que toque. */
    public void setConfig(NpcLife config) {
        stop();
        if (!config.isSocial()) {
            leaveChat();
        }
        this.config = config;
        remember();
    }

    boolean isFixed() {
        return npc instanceof FixedPositionNpc fixed && fixed.isFixedPosition();
    }

    // ---- Rutina ----

    /** Si la rutina decide ahora a dónde va el NPC, en lugar de su ruta. */
    public boolean controlsMovement() {
        return current != null && current.kind() != Routine.Kind.ROUTE;
    }

    /** Ruta grabada que toca seguir según la rutina, o null. */
    public String routeId() {
        return current != null && current.kind() == Routine.Kind.ROUTE ? current.routeId() : null;
    }

    /** Si hace una animación de la rutina, que hay que seguir atendiendo aunque el NPC esté quieto. */
    public boolean isActing() {
        return emote != null || staleEmote;
    }

    /** Devuelve true si se encargó del movimiento. */
    public boolean tick() {
        if (!(npc.level() instanceof ServerLevel level)) {
            return false;
        }
        if (staleEmote) {
            staleEmote = false;
            npc.stopAnimation();
        }
        if (npc.tickCount % REMEMBER_TICKS == 0) {
            remember();
        }
        if (outing != null) {
            /* El paseo mueve a los dos. */
            npc.tickDoors();
            return true;
        }
        if (stepTarget != null && tickStep()) {
            return true;
        }
        if (!config.routine().isEnabled() || config.routine().isEmpty() || isFixed()) {
            stop();
            return false;
        }
        Routine.Moment moment = config.routine().at(Routine.minuteOf(level.getDayTime()));
        if (!moment.equals(current)) {
            begin(moment);
        }
        if (moment.kind() == Routine.Kind.ROUTE) {
            return false;
        }
        npc.tickDoors();
        MissionPlace place = MissionStorage.get(level.getServer()).place(moment.placeId());
        if (place == null && moment.kind().needsPlace() || place != null && !place.dimension().equals(level.dimension().location().toString())) {
            /* Falta el lugar o está en otra dimensión: espera donde está. */
            npc.getNavigation().stop();
            return true;
        }
        switch (moment.kind()) {
            case SLEEP -> tickSleep(level, place);
            case FREE -> tickFree(level, place);
            default -> tickActivity(level, moment, place);
        }
        return true;
    }

    private void begin(Routine.Moment moment) {
        stop();
        npc.finishCurrentAction();
        npc.getNavigation().stop();
        current = moment;
    }

    /** Deja lo que hacía: suelta el objeto, se levanta y termina su animación. */
    private void stop() {
        if (current == null) {
            return;
        }
        current = null;
        target = null;
        arrived = false;
        bed = null;
        timer = 0;
        companion = null;
        resetTravel();
        finishEmote();
        if (npc.isSleeping()) {
            npc.stopSleeping();
        }
        if (savedHand != null) {
            npc.stopUsingItem();
            npc.setItemInHand(InteractionHand.MAIN_HAND, savedHand);
            savedHand = null;
        }
    }

    /** Al reaccionar a un golpe, desaparecer o descargarse. Después la actividad vuelve a empezar. */
    public void interrupt() {
        leaveChat();
        if (outing != null) {
            outing.cancel();
        }
        stepTarget = null;
        stop();
    }

    /** Guarda dónde está justo antes de descargarse su zona. */
    public void remember() {
        if (npc.level() instanceof ServerLevel level && !npc.getNpcId().isBlank()) {
            String name = npc.getNpcName().isBlank() ? npc.getNpcId() : npc.getNpcName();
            LifeStorage.get(level.getServer()).setRomance(npc.getUUID(), config.canRomance());
            LifeStorage.get(level.getServer()).remember(npc.getUUID(), name, level.dimension().location().toString(), npc.blockPosition(), config.routine());
        }
    }

    /** Si va de camino a su lugar y no tiene tiempo para una charla larga. */
    boolean isTravelling() {
        if (isFixed()) {
            return false;
        }
        if (current == null || current.kind() == Routine.Kind.ROUTE) {
            return npc.isTravellingRoute();
        }
        return !arrived && companion == null && target != null && npc.distanceToSqr(target) > 36.0D;
    }

    boolean isFree() {
        return current != null && current.kind() == Routine.Kind.FREE && !isFixed();
    }

    /** Lo siguiente que hará, para contarlo en una charla. */
    String nextPlan() {
        Routine.Moment next = current == null ? null : config.routine().after(current);
        return next == null ? "" : next.kind().plan();
    }

    // ---- Moverse ----

    private void goTo(Vec3 position) {
        target = position;
        arrived = false;
        resetTravel();
    }

    private void resetTravel() {
        detour = null;
        detours = 0;
        repathTicks = 0;
        stallTicks = 0;
        travelTicks = 0;
    }

    /** Camina hacia target. Devuelve true al llegar. */
    private boolean travel(ServerLevel level, MissionPlace place) {
        double distance = npc.distanceToSqr(target);
        if (distance <= 2.0D || npc.getNavigation().isDone() && distance <= 4.0D) {
            npc.getNavigation().stop();
            return true;
        }
        /* Si nadie lo ve y está lejos, no hace falta que cruce medio mapa. */
        if (travelTicks++ % CATCH_UP_TICKS == 0 && distance > CATCH_UP_DISTANCE_SQR && catchUp(level, place)) {
            return false;
        }
        if (npc.position().distanceToSqr(lastPosition) > 0.04D) {
            lastPosition = npc.position();
            stallTicks = 0;
        } else if (++stallTicks > STALL_TICKS) {
            stallTicks = 0;
            repathTicks = 0;
            if (++detours >= DETOURS_BEFORE_GIVING_UP) {
                detours = 0;
                if (distance <= 64.0D) {
                    /* Se queda cerca: el punto exacto no es alcanzable. */
                    target = npc.position();
                    return true;
                }
                if (!catchUp(level, place) && place != null) {
                    target = spot(level, place, 12);
                }
                return false;
            }
            detour = LandRandomPos.getPosTowards(npc, 12, 7, target);
            detourTicks = 100;
        }
        if (detour != null && (--detourTicks <= 0 || npc.distanceToSqr(detour) <= 2.5D)) {
            detour = null;
            repathTicks = 0;
        }
        repathTicks--;
        if (repathTicks <= 0 || npc.getNavigation().isDone() && repathTicks <= REPATH_TICKS / 2) {
            repathTicks = REPATH_TICKS;
            Vec3 goal = detour == null ? target : detour;
            npc.getNavigation().moveTo(goal.x, goal.y, goal.z, 1.0D);
        }
        return false;
    }

    /** Aparece cerca de su lugar, donde ningún jugador lo note. */
    private boolean catchUp(ServerLevel level, MissionPlace place) {
        if (place == null || !Config.npcCatchUp() || level.getNearestPlayer(npc, UNSEEN_DISTANCE * 2.0D) != null) {
            return false;
        }
        for (int attempt = 0; attempt < 16; attempt++) {
            /* Primero lo intenta cerca del centro y luego cada vez más lejos. */
            Vec3 position = randomSpot(level, place, 4.0D + attempt * 2.0D);
            if (position != null && level.isPositionEntityTicking(BlockPos.containing(position))
                    && level.getNearestPlayer(position.x, position.y, position.z, UNSEEN_DISTANCE, false) == null) {
                npc.getNavigation().stop();
                npc.teleportTo(position.x, position.y, position.z);
                resetTravel();
                return true;
            }
        }
        return false;
    }

    private static Vec3 center(MissionPlace place) {
        return new Vec3(place.x() + 0.5D, place.y(), place.z() + 0.5D);
    }

    /** Un sitio libre dentro del lugar; mejor si no hay al lado alguien que le cae mal. */
    private Vec3 spot(ServerLevel level, MissionPlace place, int range) {
        Vec3 fallback = null;
        for (int attempt = 0; attempt < 12; attempt++) {
            Vec3 position = randomSpot(level, place, Math.min(place.radius(), range));
            if (position != null) {
                fallback = position;
                if (!hasRivalNear(level, position)) {
                    return position;
                }
            }
        }
        return fallback == null ? center(place) : fallback;
    }

    private boolean hasRivalNear(ServerLevel level, Vec3 position) {
        if (!config.isSocial()) {
            return false;
        }
        LifeStorage storage = LifeStorage.get(level.getServer());
        return NpcRegistry.loaded(level.getServer()).stream().anyMatch(other -> other != npc && other.level() == level
                && other.position().distanceToSqr(position) < 25.0D && storage.relation(npc.getUUID(), other.getUUID()).level().isBad());
    }

    /** Un punto al azar donde cabe de pie, o null. */
    private Vec3 randomSpot(ServerLevel level, MissionPlace place, double range) {
        RandomSource random = npc.getRandom();
        double angle = random.nextDouble() * Math.PI * 2.0D;
        double distance = Math.sqrt(random.nextDouble()) * range;
        int x = (int) Math.floor(place.x() + 0.5D + Math.cos(angle) * distance);
        int z = (int) Math.floor(place.z() + 0.5D + Math.sin(angle) * distance);
        for (int step = 0; step <= 8; step++) {
            BlockPos pos = new BlockPos(x, place.y() + (step % 2 == 0 ? step / 2 : -(step + 1) / 2), z);
            if (level.hasChunkAt(pos) && canStand(level, pos)) {
                return Vec3.atBottomCenterOf(pos);
            }
        }
        return null;
    }

    private boolean canStand(ServerLevel level, BlockPos pos) {
        BlockPos below = pos.below();
        return !level.getBlockState(below).getCollisionShape(level, below).isEmpty()
                && level.getFluidState(pos).isEmpty() && level.getFluidState(below).isEmpty()
                && level.noCollision(npc, npc.getType().getDimensions().makeBoundingBox(pos.getX() + 0.5D, pos.getY(), pos.getZ() + 0.5D));
    }

    // ---- Actividades ----

    private void tickActivity(ServerLevel level, Routine.Moment moment, MissionPlace place) {
        int range = switch (moment.kind()) {
            case WORK -> 6;
            case STROLL -> 16;
            default -> 3;
        };
        if (target == null) {
            goTo(spot(level, place, range));
        }
        if (!arrived) {
            if (!travel(level, place)) {
                return;
            }
            arrived = true;
            timer = moment.kind() == Routine.Kind.EAT ? 0 : between(120, 280);
            if (moment.kind() == Routine.Kind.EAT || !moment.item().isEmpty()) {
                hold(moment.item().isEmpty() ? "minecraft:bread" : moment.item());
            }
            startEmote(moment.emote());
        }
        tickEmote(moment.emote());
        timer--;
        switch (moment.kind()) {
            case EAT -> {
                if (timer <= 0 && !npc.isUsingItem()) {
                    /* Al terminar de comer el objeto se gasta, así que vuelve a servirse. */
                    hold(moment.item().isEmpty() ? "minecraft:bread" : moment.item());
                    npc.startUsingItem(InteractionHand.MAIN_HAND);
                    timer = between(80, 160);
                }
            }
            case WORK, STROLL -> {
                if (moment.kind() == Routine.Kind.WORK && emote == null && !npc.getMainHandItem().isEmpty() && timer % 35 == 0) {
                    npc.swing(InteractionHand.MAIN_HAND);
                }
                if (timer <= 0 && emote == null) {
                    goTo(spot(level, place, range));
                }
            }
            default -> {
            }
        }
    }

    private void tickSleep(ServerLevel level, MissionPlace place) {
        if (npc.isSleeping()) {
            npc.getNavigation().stop();
            return;
        }
        if (arrived) {
            /* Sin cama libre se queda ahí, y cada cierto tiempo vuelve a mirar. */
            tickEmote(current.emote());
            if (--timer <= 0) {
                arrived = false;
                target = null;
                finishEmote();
            }
            return;
        }
        if (target == null) {
            bed = findBed(level, place);
            goTo(bed == null ? spot(level, place, 3) : Vec3.atBottomCenterOf(bed));
        }
        boolean besideBed = bed != null && npc.distanceToSqr(Vec3.atCenterOf(bed)) <= 6.25D;
        if (!besideBed && !travel(level, place)) {
            return;
        }
        arrived = true;
        timer = 400;
        if (besideBed && isFreeBed(level, bed)) {
            npc.getNavigation().stop();
            npc.startSleeping(bed);
        } else {
            startEmote(current.emote());
        }
    }

    private static boolean isFreeBed(ServerLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        return state.getBlock() instanceof BedBlock && state.getValue(BedBlock.PART) == BedPart.HEAD && !state.getValue(BedBlock.OCCUPIED);
    }

    private BlockPos findBed(ServerLevel level, MissionPlace place) {
        int range = Math.min(place.radius(), BED_SEARCH);
        BlockPos center = new BlockPos(place.x(), place.y(), place.z());
        BlockPos closest = null;
        for (BlockPos pos : BlockPos.betweenClosed(center.offset(-range, -3, -range), center.offset(range, 3, range))) {
            if (level.hasChunkAt(pos) && isFreeBed(level, pos) && (closest == null || pos.distSqr(center) < closest.distSqr(center))) {
                closest = pos.immutable();
            }
        }
        return closest;
    }

    /** Pasea, y a veces va a buscar a alguien para conversar. */
    private void tickFree(ServerLevel level, MissionPlace place) {
        if (companion != null) {
            tickCompanion(level);
            return;
        }
        if (target == null || arrived && --timer <= 0) {
            CnpcEntity friend = config.isSocial() && target != null && npc.getRandom().nextFloat() < 0.45F ? LifeDirector.companionFor(npc) : null;
            if (friend != null) {
                companion = friend.getUUID();
                companionTicks = VISIT_TICKS;
                goTo(friend.position());
                return;
            }
            Vec3 nearby = place != null ? spot(level, place, 16) : LandRandomPos.getPos(npc, 8, 4);
            goTo(nearby == null ? npc.position() : nearby);
        }
        if (!arrived && travel(level, place)) {
            arrived = true;
            timer = between(100, 240);
        }
    }

    /** Va a ver a un amigo. */
    private void tickCompanion(ServerLevel level) {
        if (!(level.getEntity(companion) instanceof CnpcEntity friend) || --companionTicks <= 0) {
            companion = null;
            goTo(npc.position());
            return;
        }
        if (npc.distanceToSqr(friend) > 9.0D) {
            if (companionTicks % 20 == 0) {
                target = friend.position();
                repathTicks = 0;
            }
            travel(level, null);
            return;
        }
        npc.getNavigation().stop();
        companion = null;
        goTo(npc.position());
        LifeDirector.visit(npc, friend);
    }

    private int between(int min, int max) {
        return min + npc.getRandom().nextInt(max - min + 1);
    }

    private void hold(String itemId) {
        ResourceLocation id = ResourceLocation.tryParse(itemId);
        if (savedHand == null) {
            savedHand = npc.getMainHandItem().copy();
        }
        boolean exists = id != null && BuiltInRegistries.ITEM.containsKey(id);
        npc.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(exists ? BuiltInRegistries.ITEM.get(id) : Items.BREAD));
    }

    // ---- Animaciones del addon ----

    private static Map<String, String> emoteParameters(String name) {
        return Map.of("emote", name, "loop", "true");
    }

    private void startEmote(String name) {
        if (!name.isBlank() && emote == null) {
            emote = NpcActionRegistry.find("emote").orElse(null);
            emoteTicks = 0;
            if (emote != null) {
                emote.start(npc, emoteParameters(name));
            }
        }
    }

    private void tickEmote(String name) {
        if (emote != null) {
            emote.tick(npc, emoteParameters(name), emoteTicks++);
        }
    }

    private void finishEmote() {
        if (emote != null) {
            NpcAction finished = emote;
            emote = null;
            finished.finish(npc, Map.of());
        }
    }

    // ---- Charlas ----

    void enterChat(NpcChat chat) {
        if (outing == null && stepTarget == null && (anchor == null || leftAt == null || leftAt.distanceToSqr(npc.position()) > 2.25D)) {
            anchor = npc.position();
        }
        stepTarget = null;
        this.chat = chat;
        npc.updateControlFlags();
    }

    void exitChat() {
        chat = null;
        leftAt = npc.position();
        npc.updateControlFlags();
        int frequency = Math.max(1, Config.npcChatFrequency());
        nextChatAt = npc.level().getGameTime() + between(900, 2000) * 100L / frequency;
        /* Si iba caminando, retoma el camino. */
        repathTicks = 0;
    }

    /** Al despedirse no se quedan parados uno frente al otro: con rutina se aparta unos pasos, y sin ella vuelve a su sitio. */
    void stepAway(List<CnpcEntity> others) {
        if (isFixed() || npc.isSleeping() || npc.isAnimationPlaying() || npc.isTravellingRoute() || isTravelling() || !(npc.level() instanceof ServerLevel level)) {
            return;
        }
        /* No arrancan todos en el mismo instante. */
        stepTicks = STEP_TICKS + between(5, 30);
        stepDelay = stepTicks - STEP_TICKS;
        if (!controlsMovement()) {
            stepTarget = anchor != null && anchor.distanceToSqr(npc.position()) > 2.25D ? anchor : null;
            return;
        }
        if (current.kind() == Routine.Kind.SLEEP) {
            return;
        }
        MissionPlace place = MissionStorage.get(level.getServer()).place(current.placeId());
        int range = current.kind() == Routine.Kind.FREE || current.kind() == Routine.Kind.STROLL ? 10 : 5;
        double best = 0.0D;
        for (int attempt = 0; attempt < 12; attempt++) {
            Vec3 option = place != null ? randomSpot(level, place, Math.min(place.radius(), range)) : LandRandomPos.getPos(npc, 6, 3);
            if (option == null || option.distanceToSqr(npc.position()) > 144.0D) {
                continue;
            }
            double nearest = others.stream().filter(other -> other != npc).mapToDouble(other -> other.position().distanceToSqr(option)).min().orElse(0.0D);
            if (nearest > best) {
                best = nearest;
                stepTarget = option;
            }
            if (nearest >= STEP_DISTANCE_SQR) {
                break;
            }
        }
    }

    // ---- Paseos ----

    boolean hasFreeTime() {
        return hasFreeTimeIn(0);
    }

    /** Si le queda bastante tiempo libre como para salir a pasear. */
    boolean hasTimeToGoOut() {
        return isFree() && hasFreeTimeIn(OUTING_AHEAD_TICKS);
    }

    private boolean hasFreeTimeIn(int ticks) {
        if (!config.routine().isEnabled() || config.routine().isEmpty() || isFixed()) {
            return false;
        }
        return config.routine().at(Routine.minuteOf(npc.level().getDayTime() + ticks)).kind() == Routine.Kind.FREE;
    }

    /** Si pasea con alguien o vuelve a su sitio, y entonces también abre puertas. */
    public boolean isWalkingAlong() {
        return outing != null || stepTarget != null;
    }

    void startOuting(Outing outing) {
        if (leftAt == null || leftAt.distanceToSqr(npc.position()) > 2.25D) {
            anchor = npc.position();
        }
        npc.finishCurrentAction();
        stop();
        stepTarget = null;
        this.outing = outing;
    }

    void endOuting(List<CnpcEntity> both) {
        outing = null;
        npc.getNavigation().stop();
        leftAt = npc.position();
        nextChatAt = Math.max(nextChatAt, npc.level().getGameTime() + 600L);
        if (npc.isAlive() && !npc.isRemoved()) {
            stepAway(both);
            /* Si se quedó lejos de su sitio necesita más tiempo para volver. */
            stepTicks += WALK_BACK_TICKS;
        }
    }

    private boolean tickStep() {
        npc.tickDoors();
        if (--stepTicks <= 0 || npc.distanceToSqr(stepTarget) <= 0.7D) {
            stepTarget = null;
            leftAt = npc.position();
            npc.getNavigation().stop();
            return false;
        }
        if (--stepDelay <= 0 && npc.getNavigation().isDone() && !npc.getNavigation().moveTo(stepTarget.x, stepTarget.y, stepTarget.z, 1.0D)) {
            stepTarget = null;
            leftAt = npc.position();
        }
        return true;
    }

    /** Un jugador le habla o alguien lo golpea: deja la charla y se le quita el texto. */
    public void leaveChat() {
        if (chat != null) {
            chat.leave(npc);
            npc.stopSpeaking();
        }
    }

    /** Mientras conversa no hace nada más. */
    public boolean tickChat() {
        if (chat == null) {
            return false;
        }
        chat.hold(npc);
        return true;
    }

    public boolean isChatting() {
        return chat != null;
    }

    public void lookAtPartner() {
        if (chat != null) {
            chat.lookAtPartner(npc);
        }
    }

    boolean canTalk() {
        return chat == null && outing == null && stepTarget == null && !mustStopTalking() && npc.getDialogueTicks() <= 0;
    }

    boolean mustStopTalking() {
        return !npc.isAlive() || npc.isSleeping() || npc.isReacting() || npc.conversations().isBusy() || !config.isSocial();
    }

    long nextChatAt() {
        return nextChatAt;
    }

    RecentPhrases recentPhrases() {
        return recentPhrases;
    }

    /** Un jugador lo despierta para hablarle; al rato se vuelve a acostar. */
    public void wakeUp() {
        if (npc.isSleeping()) {
            npc.stopSleeping();
            arrived = true;
            timer = 300;
        }
    }

    // ---- Guardado ----

    public CompoundTag save() {
        CompoundTag tag = config.save();
        if (savedHand != null) {
            tag.put("SavedHand", savedHand.saveOptional(npc.registryAccess()));
        }
        tag.putBoolean("Acting", emote != null);
        return tag;
    }

    public void load(CompoundTag tag) {
        config = NpcLife.load(tag);
        current = null;
        target = null;
        savedHand = null;
        if (tag.contains("SavedHand")) {
            npc.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.parseOptional(npc.registryAccess(), tag.getCompound("SavedHand")));
        }
        staleEmote = tag.getBoolean("Acting");
    }
}

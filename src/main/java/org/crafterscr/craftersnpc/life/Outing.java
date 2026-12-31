package org.crafterscr.craftersnpc.life;

import org.crafterscr.craftersnpc.entity.CnpcEntity;

import net.minecraft.world.entity.ai.util.LandRandomPos;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * Un paseo de dos NPCs, o una cita si se gustan: caminan un rato, se paran a conversar, siguen y al final
 * vuelven a donde empezaron. Una sola charla se reparte entre todas las paradas, así no repiten lo mismo.
 */
final class Outing {
    private static final double SPEED = 0.8D;
    private static final double HURRY = 1.05D;
    private static final double BESIDE = 1.3D;
    /** Si se separan más que esto, quien guía espera. */
    private static final double WAIT_DISTANCE_SQR = 6.0D * 6.0D;
    private static final double TOGETHER_SQR = 3.0D * 3.0D;
    private static final double MAX_FROM_START_SQR = 40.0D * 40.0D;
    private static final double MIN_LEG = 7.0D;
    private static final int LEG_TICKS = 20 * 25;
    private static final int STUCK_TICKS = 50;
    private static final int GATHER_TICKS = 20 * 12;
    /** Tope por si algo los demora, como un jugador que habla mucho rato con uno. */
    private static final int MAX_TICKS = 20 * 60 * 12;

    private final CnpcEntity guide;
    private final CnpcEntity partner;
    private final ChatBrain brain;
    private final List<ChatMember> members;
    private final Vec3 start;
    /** Pedido con el comando: no importa si es su tiempo libre. */
    private final boolean forced;
    private int stopsLeft;
    private int legsLeft;
    private Vec3 target;
    private Vec3 direction = Vec3.ZERO;
    private Vec3 lastPosition;
    private int legTicks;
    private int stuckTicks;
    private int restTicks;
    private int age;
    private boolean talking;
    private boolean over;
    private boolean lateForSomething;

    Outing(CnpcEntity guide, CnpcEntity partner, ChatBrain brain, List<ChatMember> members, int stops, boolean forced) {
        this.guide = guide;
        this.partner = partner;
        this.brain = brain;
        this.members = List.copyOf(members);
        this.forced = forced;
        start = guide.position();
        stopsLeft = stops;
        guide.life().startOuting(this);
        partner.life().startOuting(this);
        startLegs();
    }

    void cancel() {
        over = true;
    }

    /** Devuelve false cuando terminó. */
    boolean tick() {
        if (over || ++age > MAX_TICKS || !canGoOn(guide) || !canGoOn(partner) || guide.level() != partner.level()) {
            return false;
        }
        if (talking) {
            return true;
        }
        if (!forced && !lateForSomething && !(guide.life().hasFreeTime() && partner.life().hasFreeTime())) {
            /* Se acabó el tiempo libre: se despiden donde estén. */
            lateForSomething = true;
            stopsLeft = 1;
            legsLeft = 0;
            legTicks = 0;
            restTicks = 5;
        }
        if (guide.conversations().isBusy() || partner.conversations().isBusy()) {
            /* Un jugador habla con uno: el otro lo espera. */
            pause();
            return true;
        }
        if (legsLeft > 0) {
            walk();
        } else {
            gather();
        }
        return true;
    }

    private boolean canGoOn(CnpcEntity npc) {
        return npc.isAlive() && !npc.isRemoved() && !npc.isSleeping() && !npc.isReacting() && !npc.life().isFixed() && npc.life().config().isSocial();
    }

    private void pause() {
        guide.getNavigation().stop();
        partner.getNavigation().stop();
        guide.getLookControl().setLookAt(partner, 30.0F, 30.0F);
        partner.getLookControl().setLookAt(guide, 30.0F, 30.0F);
    }

    // ---- Caminar ----

    private void startLegs() {
        legsLeft = stopsLeft == 1 ? 8 : 5;
        nextLeg();
    }

    private void nextLeg() {
        legTicks = 0;
        stuckTicks = 0;
        lastPosition = guide.position();
        target = stopsLeft == 1 ? wayBack() : wayForward();
        if (target == null) {
            legsLeft = 0;
        } else {
            direction = target.subtract(guide.position()).normalize();
        }
    }

    /** Un punto más adelante, sin alejarse demasiado ni dar la vuelta de golpe. */
    private Vec3 wayForward() {
        Vec3 best = null;
        double bestScore = 0.0D;
        for (int attempt = 0; attempt < 10; attempt++) {
            Vec3 option = LandRandomPos.getPos(guide, 14, 5);
            if (option == null || option.distanceToSqr(start) > MAX_FROM_START_SQR) {
                continue;
            }
            Vec3 way = option.subtract(guide.position());
            double score = Math.min(14.0D, way.length()) + way.normalize().dot(direction) * 5.0D;
            if (way.length() >= MIN_LEG && (best == null || score > bestScore)) {
                best = option;
                bestScore = score;
            }
        }
        return best;
    }

    private Vec3 wayBack() {
        double distance = guide.position().distanceTo(start);
        return distance <= 2.5D ? null : distance <= 14.0D ? start : LandRandomPos.getPosTowards(guide, 14, 6, start);
    }

    private void walk() {
        legTicks++;
        boolean waits = guide.distanceToSqr(partner) > WAIT_DISTANCE_SQR;
        if (waits) {
            guide.getNavigation().stop();
            guide.getLookControl().setLookAt(partner, 30.0F, 30.0F);
        } else if (legTicks % 20 == 1 || guide.getNavigation().isDone() && legTicks % 5 == 0) {
            guide.getNavigation().moveTo(target.x, target.y, target.z, SPEED);
        }
        accompany();
        if (guide.position().distanceToSqr(lastPosition) > 0.25D) {
            lastPosition = guide.position();
            stuckTicks = 0;
        } else if (++stuckTicks > (waits ? GATHER_TICKS : STUCK_TICKS)) {
            legTicks = LEG_TICKS;
        }
        if (guide.position().distanceToSqr(target) <= 2.25D || legTicks >= LEG_TICKS) {
            legsLeft--;
            if (legsLeft > 0) {
                nextLeg();
            }
            if (legsLeft <= 0) {
                legsLeft = 0;
                legTicks = 0;
                restTicks = 30 + guide.getRandom().nextInt(40);
            }
        }
    }

    /** Camina al lado de quien guía, y se apura si se queda atrás. */
    private void accompany() {
        if (legTicks % 5 != 0) {
            return;
        }
        Vec3 side = guide.position().add(-direction.z * BESIDE, 0.0D, direction.x * BESIDE).add(direction.scale(0.8D));
        double distance = partner.position().distanceToSqr(side);
        if (distance > 0.6D && !partner.getNavigation().moveTo(side.x, side.y, side.z, distance > 6.0D ? HURRY : SPEED)) {
            partner.getNavigation().moveTo(guide, distance > 6.0D ? HURRY : SPEED);
        }
    }

    // ---- Pararse a conversar ----

    private void gather() {
        guide.getNavigation().stop();
        guide.getLookControl().setLookAt(partner, 30.0F, 30.0F);
        if (guide.distanceToSqr(partner) > TOGETHER_SQR) {
            if (++legTicks > GATHER_TICKS) {
                over = true;
            } else if (legTicks % 10 == 1) {
                partner.getNavigation().moveTo(guide, HURRY);
            }
            return;
        }
        partner.getNavigation().stop();
        partner.getLookControl().setLookAt(guide, 30.0F, 30.0F);
        if (--restTicks <= 0) {
            talking = true;
            brain.nextStop(members, stopsLeft == 1, stopsLeft == 2);
            LifeDirector.talkOnOuting(this, brain, guide, partner);
        }
    }

    /** Terminaron de conversar en esta parada. */
    void onChatEnd() {
        talking = false;
        if (--stopsLeft <= 0 || brain.endedBadly()) {
            over = true;
        } else {
            startLegs();
        }
    }

    /** Cada uno vuelve a lo suyo. */
    void end() {
        over = true;
        guide.life().endOuting(List.of(guide, partner));
        partner.life().endOuting(List.of(guide, partner));
    }
}

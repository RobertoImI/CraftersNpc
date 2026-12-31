package org.crafterscr.craftersnpc.life;

import org.crafterscr.craftersnpc.entity.CnpcEntity;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Una charla en marcha entre dos o tres NPCs: se acercan, hablan por turnos y se despiden. */
final class NpcChat {
    private static final double TALK_DISTANCE_SQR = 2.8D * 2.8D;
    private static final double MAX_DISTANCE_SQR = 7.0D * 7.0D;
    private static final int APPROACH_TICKS = 100;
    private static final int PAUSE_TICKS = 16;
    private static final int SILENCE_TICKS = 40;

    private final ChatBrain brain;
    private final Map<UUID, CnpcEntity> people = new LinkedHashMap<>();
    /** Quien camina hacia los demás antes de empezar, o null. */
    private CnpcEntity walker;
    /** El paseo del que esta charla es una parada, o null. */
    private Outing outing;
    private int walkTicks;
    private int waitTicks;
    private ChatBrain.Line line;
    /** Quien se unirá en la primera pausa, si se pidió con el comando. */
    private CnpcEntity guest;
    private ChatMember guestMember;

    NpcChat(ChatBrain brain, CnpcEntity starter, CnpcEntity other) {
        this.brain = brain;
        add(starter);
        add(other);
        walker = starter;
    }

    private void add(CnpcEntity npc) {
        people.put(npc.getUUID(), npc);
        npc.life().enterChat(this);
    }

    ChatBrain brain() {
        return brain;
    }

    CnpcEntity anyone() {
        return people.values().iterator().next();
    }

    boolean canJoin() {
        return walker == null && brain.canJoin();
    }

    void join(CnpcEntity npc, ChatMember member) {
        brain.join(member);
        add(npc);
        walker = npc;
        walkTicks = 0;
    }

    void onOuting(Outing outing) {
        this.outing = outing;
    }

    void invite(CnpcEntity npc, ChatMember member) {
        guest = npc;
        guestMember = member;
        brain.expectGuest();
    }

    /** Se va enseguida, sin despedirse. */
    void leave(CnpcEntity npc) {
        if (people.remove(npc.getUUID()) == null) {
            return;
        }
        brain.members().stream().filter(member -> member.id().equals(npc.getUUID())).findFirst().ifPresent(brain::leave);
        npc.life().exitChat();
        if (npc == walker) {
            walker = null;
        }
        if (line != null && line.speaker().id().equals(npc.getUUID())) {
            waitTicks = PAUSE_TICKS;
        }
    }

    /** Devuelve false cuando ya terminó. */
    boolean tick() {
        for (CnpcEntity npc : List.copyOf(people.values())) {
            if (!npc.isAlive() || npc.isRemoved() || npc.life().mustStopTalking() || npc.level() != anyone().level()
                    || walker == null && npc.distanceToSqr(anyone()) > MAX_DISTANCE_SQR) {
                leave(npc);
            }
            if (people.size() < 2) {
                return false;
            }
        }
        if (walker != null) {
            approach();
            return people.size() >= 2;
        }
        if (waitTicks-- > 0) {
            return true;
        }
        if (guest != null && canJoin()) {
            CnpcEntity newcomer = guest;
            guest = null;
            if (newcomer.isAlive() && newcomer.level() == anyone().level() && newcomer.life().canTalk()) {
                join(newcomer, guestMember);
                return true;
            }
        }
        ChatBrain.Line previous = line;
        line = brain.next();
        if (line == null) {
            line = previous;
            return false;
        }
        show(line);
        return true;
    }

    private void approach() {
        CnpcEntity goal = people.values().stream().filter(npc -> npc != walker).findFirst().orElseThrow();
        if (walker.distanceToSqr(goal) <= TALK_DISTANCE_SQR || walker.isAnimationPlaying() || walker.life().isFixed()) {
            walker.getNavigation().stop();
            walker = null;
        } else if (++walkTicks > APPROACH_TICKS) {
            CnpcEntity late = walker;
            leave(late);
            late.life().stepAway(List.of());
        } else if (walkTicks % 10 == 1) {
            walker.getNavigation().moveTo(goal, 1.0D);
        }
    }

    private void show(ChatBrain.Line said) {
        CnpcEntity speaker = people.get(said.speaker().id());
        if (speaker == null) {
            return;
        }
        int ticks = said.intent() == ChatBrain.Intent.SILENCE ? SILENCE_TICKS : Math.max(60, Math.min(160, 45 + said.text().length() * 2));
        speaker.speak(said.text(), ticks);
        waitTicks = ticks + PAUSE_TICKS;
        if (said.intent() == ChatBrain.Intent.GREET || said.intent() == ChatBrain.Intent.JOIN || said.intent() == ChatBrain.Intent.GIFT) {
            speaker.swing(InteractionHand.MAIN_HAND);
        }
        switch (said.intent()) {
            case FORGIVE, GIFT, ACCEPT_WALK, FLIRT_BACK, BECOME_COUPLE, AFFECTION -> particles(speaker, true);
            case OFFENDED -> particles(speaker, false);
            default -> {
            }
        }
    }

    private static void particles(CnpcEntity npc, boolean happy) {
        if (npc.level() instanceof ServerLevel level) {
            level.sendParticles(happy ? ParticleTypes.HEART : ParticleTypes.ANGRY_VILLAGER, npc.getX(), npc.getY() + 1.7D, npc.getZ(), happy ? 3 : 2, 0.3D, 0.3D, 0.3D, 0.02D);
        }
    }

    /** Mantiene quieto a quien escucha y lo hace mirar a quien habla. */
    void hold(CnpcEntity npc) {
        if (npc != walker) {
            npc.getNavigation().stop();
        }
        lookAtPartner(npc);
    }

    void lookAtPartner(CnpcEntity npc) {
        UUID focus = line == null ? null : line.speaker().id().equals(npc.getUUID()) ? line.target().id() : line.speaker().id();
        CnpcEntity partner = focus == null ? null : people.get(focus);
        if (partner == null || partner == npc) {
            partner = people.values().stream().filter(other -> other != npc).findFirst().orElse(null);
        }
        if (partner != null) {
            npc.getLookControl().setLookAt(partner, 30.0F, 30.0F);
        }
    }

    /** Suelta a todos y recuerda que ya hablaron, para no empezar otra vez enseguida. */
    void end(LifeStorage storage, long gameTime) {
        List<CnpcEntity> remaining = List.copyOf(people.values());
        boolean walkTogether = line != null && line.intent() == ChatBrain.Intent.ACCEPT_WALK && remaining.size() == 2;
        for (CnpcEntity one : remaining) {
            for (CnpcEntity other : remaining) {
                if (one != other && line != null) {
                    storage.edit(one.getUUID(), other.getUUID()).chatted(gameTime);
                }
            }
            one.life().exitChat();
            if (!walkTogether && outing == null && line != null) {
                one.life().stepAway(remaining);
            }
        }
        if (outing != null) {
            outing.onChatEnd();
        } else if (walkTogether) {
            /* Guía quien invitó. */
            CnpcEntity guide = people.get(line.target().id());
            CnpcEntity partner = people.get(line.speaker().id());
            if (guide != null && partner != null) {
                LifeDirector.goOut(guide, partner, brain, false);
            }
        }
        people.clear();
    }
}

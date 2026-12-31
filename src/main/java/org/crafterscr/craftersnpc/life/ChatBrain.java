package org.crafterscr.craftersnpc.life;

import org.crafterscr.craftersnpc.life.Phrase.Tone;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Decide qué se dicen los NPCs. No hay conversaciones escritas de principio a fin: en cada turno quien habla
 * mira lo último que oyó, quién se lo dijo y cómo es, y elige. Si la frase tiene respuestas propias escoge
 * una según su carácter; si no, responde a la intención; y cuando ya no hay nada que contestar, sigue con
 * algo parecido. Solo unas pocas veces cambia de tema, y entonces lo avisa o antes se hace un silencio.
 */
final class ChatBrain {
    static final int MAX_MEMBERS = 3;
    private static final int MAX_TURNS = 16;
    private static final int MAX_LOSS = 6;
    private static final int MAX_PEACE = 15;
    /** Un paseo une más que una charla. */
    private static final int OUTING_GAIN = 4;
    /** Con menos amistad que esto todavía no coquetea. */
    private static final int FLIRT_SCORE = 45;
    private static final int LOVE_TO_DECLARE = 40;

    enum Intent {
        GREET, JOIN, WELCOME, INTRODUCE, ASK, TELL, REACT, JOKE, TEASE, TEASE_BACK, OFFENDED, COMPLAIN, GOSSIP, RUMOR, NEWS, COMPLIMENT, BOAST, APOLOGY, FORGIVE,
        GIFT, INVITE, ACCEPT_WALK, SILENCE, FLIRT, FLIRT_BACK, DECLARE, BECOME_COUPLE, AFFECTION, MOVE_ON, FAREWELL
    }

    private enum Stop {
        NONE, MIDDLE, BEFORE_RETURN, LAST
    }

    private enum Subject {
        NONE, DAY, JOB, HOBBY, PLAN, SKY
    }

    /** @param good en un chisme, si habla bien de esa persona */
    private record Topic(Subject subject, Hobby hobby, boolean good, ChatWorld.Acquaintance person, ChatWorld.Acquaintance other, LifeNews news) {
        private static final Topic NONE = of(Subject.NONE);

        private static Topic of(Subject subject) {
            return new Topic(subject, null, true, null, null, null);
        }

        private static Topic about(ChatWorld.Acquaintance person, ChatWorld.Acquaintance other, boolean good) {
            return new Topic(Subject.NONE, null, good, person, other, null);
        }
    }

    record Line(ChatMember speaker, ChatMember target, Intent intent, String text, Phrase phrase) {
        private boolean hasReplies() {
            return !phrase.replies().isEmpty();
        }
    }

    private final Phrases phrases;
    private final ChatWorld world;
    private final Random random;
    private final List<ChatMember> members = new ArrayList<>();
    private final Set<ChatMember> greeted = new HashSet<>();
    private final Set<ChatMember> introduced = new HashSet<>();
    private final Set<ChatMember> saidGoodbye = new HashSet<>();
    private final Set<Intent> usedIntents = new HashSet<>();
    private final Set<Subject> usedSubjects = new HashSet<>();
    private final Set<String> usedPhrases = new HashSet<>();
    /** Cómo se llevaban al empezar, para que una sola charla no cambie demasiado la relación. */
    private final Map<Relation, Integer> startScores = new IdentityHashMap<>();
    /** Quién contó ya algo de cada asunto. */
    private final Map<Subject, Set<ChatMember>> told = new EnumMap<>(Subject.class);
    /** De qué se está hablando, y con qué ya se enlazó otro tema. */
    private final Set<Concept> concepts = EnumSet.noneOf(Concept.class);
    private final Set<Concept> linked = EnumSet.noneOf(Concept.class);
    private boolean brief;
    /** Si es una parada de un paseo: no se saludan, y se despiden solo en la última. */
    private Stop stop = Stop.NONE;
    /** Veces que todavía se puede pasar a algo que no tiene que ver. */
    private int changesLeft;
    private Line last;
    private Topic topic = Topic.NONE;
    private int turnsLeft;
    private boolean hadTopic;
    private boolean upset;
    private boolean finished;

    ChatBrain(Phrases phrases, ChatWorld world, Random random, ChatMember starter, ChatMember other) {
        this.phrases = phrases;
        this.world = world;
        this.random = random;
        members.add(starter);
        members.add(other);
        brief = starter.hurried() || other.hurried();
        turnsLeft = brief ? random.nextInt(5) < 2 ? 2 : 0 : length(starter, other);
        changesLeft = turnsLeft <= 4 ? 0 : turnsLeft <= 9 ? 1 : 2;
    }

    /** Cuánto da para hablar: más entre amigos y con tiempo libre, menos entre quienes no se caen bien. */
    private int length(ChatMember one, ChatMember other) {
        int turns = switch (relation(one, other).level()) {
            case RIVAL -> 1 + random.nextInt(3);
            case DISLIKE -> 2 + random.nextInt(3);
            case STRANGER -> 3 + random.nextInt(3);
            case KNOWN -> 4 + random.nextInt(4);
            case FRIEND -> 6 + random.nextInt(5);
            case BEST_FRIEND, FAMILY, IN_LOVE, COUPLE -> 7 + random.nextInt(6);
        };
        for (ChatMember member : List.of(one, other)) {
            turns += member.has(Trait.GOSSIP) || member.has(Trait.CHEERFUL) ? 1 : 0;
            turns -= member.has(Trait.SHY) ? 2 : 0;
            turns += member.free() ? 1 : 0;
        }
        /* Hay días en que nadie quiere hablar mucho, y otros en que se les va el tiempo. */
        double mood = random.nextDouble();
        turns = mood < 0.2D ? turns / 2 : mood > 0.85D ? turns * 3 / 2 : turns;
        return Math.max(1, Math.min(MAX_TURNS, turns));
    }

    List<ChatMember> members() {
        return members;
    }

    /** Si todavía queda charla para que valga la pena unirse. */
    boolean canJoin() {
        return !brief && !finished && stop == Stop.NONE && saidGoodbye.isEmpty() && members.size() < MAX_MEMBERS && turnsLeft >= 2 && greeted.size() == members.size()
                && last != null && !last.hasReplies() && isPause(last.intent());
    }

    /** Alargan la charla porque alguien más viene de camino. */
    void expectGuest() {
        brief = false;
        turnsLeft = Math.max(turnsLeft, 7);
        changesLeft = Math.max(changesLeft, 1);
    }

    /** Otra parada del paseo. Recuerda lo que ya se dijeron, pero vuelve a haber tiempo para hablar. */
    void nextStop(List<ChatMember> people, boolean isLast, boolean beforeReturn) {
        stop = isLast ? Stop.LAST : beforeReturn ? Stop.BEFORE_RETURN : Stop.MIDDLE;
        members.clear();
        members.addAll(people);
        greeted.addAll(people);
        saidGoodbye.clear();
        usedIntents.clear();
        usedSubjects.removeAll(EnumSet.of(Subject.HOBBY, Subject.JOB));
        /* Ya se sabe a dónde van. */
        usedSubjects.add(Subject.PLAN);
        linked.clear();
        concepts.clear();
        topic = Topic.NONE;
        last = null;
        brief = false;
        hadTopic = false;
        upset = false;
        finished = false;
        turnsLeft = isLast ? 2 + random.nextInt(3) : 6 + random.nextInt(5);
        changesLeft = isLast ? 0 : 1;
    }

    /** Alguien se fue molesto. */
    boolean endedBadly() {
        return upset;
    }

    /** Después de esto nadie está esperando una respuesta. */
    private static boolean isPause(Intent intent) {
        return intent == Intent.REACT || intent == Intent.GREET || intent == Intent.FORGIVE || intent == Intent.SILENCE;
    }

    /** Lo que no se dice delante de otros. */
    private static boolean isPrivate(Intent intent) {
        return switch (intent) {
            case FLIRT, FLIRT_BACK, DECLARE, BECOME_COUPLE, AFFECTION -> true;
            default -> false;
        };
    }

    /** Se une alguien que pasaba: será el próximo en hablar. */
    void join(ChatMember newcomer) {
        members.add(newcomer);
        turnsLeft = Math.min(MAX_TURNS, turnsLeft + 4);
        changesLeft++;
    }

    /** Se va sin despedirse, por ejemplo porque un jugador le habló. */
    void leave(ChatMember member) {
        members.remove(member);
        if (members.size() < 2) {
            finished = true;
        } else if (last != null && !(members.contains(last.speaker()) && members.contains(last.target()))) {
            last = null;
        }
    }

    Relation relation(ChatMember one, ChatMember other) {
        return world.relation(one.id(), other.id());
    }

    // ---- Turnos ----

    /** Lo siguiente que se dice, o null si la charla terminó. */
    Line next() {
        if (last != null && last.intent() == Intent.ACCEPT_WALK) {
            /* No se despiden: siguen juntos. */
            finish();
        }
        if (finished) {
            return null;
        }
        ChatMember speaker = nextSpeaker();
        ChatMember target = targetFor(speaker);
        last = choose(speaker, target, relation(speaker, target));
        if (saidGoodbye.containsAll(members)) {
            finish();
        }
        return last;
    }

    private void finish() {
        finished = true;
        boolean partway = stop == Stop.MIDDLE || stop == Stop.BEFORE_RETURN;
        for (int one = 0; one < members.size() && !brief && !partway; one++) {
            for (int other = one + 1; other < members.size(); other++) {
                Relation relation = relation(members.get(one), members.get(other));
                /* En un grupo no se presentan de uno en uno, pero al final ya se conocen. */
                relation.meet();
                relation.change(compatibility(members.get(one), members.get(other)));
            }
        }
        boolean madePeace = usedIntents.contains(Intent.APOLOGY);
        startScores.forEach((relation, start) -> relation.limit(start - MAX_LOSS, start + (madePeace && start < 25 ? MAX_PEACE : maxGain(start) + (stop == Stop.NONE ? 0 : OUTING_GAIN))));
    }

    /** Hacerse amigos es rápido; llegar a mejores amigos toma muchos días. */
    private static int maxGain(int score) {
        return score >= 60 ? 1 : score >= 25 ? 2 : 4;
    }

    /** Lo que congenian por su carácter y sus gustos, de -3 a 3. */
    static int compatibility(ChatMember one, ChatMember other) {
        int result = 0;
        for (Trait trait : one.life().traits()) {
            for (Trait otherTrait : other.life().traits()) {
                result += Trait.affinity(trait, otherTrait);
            }
        }
        for (Hobby hobby : one.life().hobbies()) {
            result += other.life().hobbies().contains(hobby) ? 1 : 0;
        }
        return Math.max(-3, Math.min(3, result));
    }

    private ChatMember nextSpeaker() {
        for (ChatMember member : members) {
            if (!greeted.contains(member) && (last == null || !member.equals(last.speaker()))) {
                return member;
            }
        }
        List<ChatMember> others = members.stream().filter(member -> last == null || !member.equals(last.speaker())).toList();
        if (!saidGoodbye.isEmpty()) {
            return others.stream().filter(member -> !saidGoodbye.contains(member)).findFirst().orElse(others.get(0));
        }
        /* Si le hablaron a alguien en concreto, contesta esa persona. */
        if (last != null && others.contains(last.target()) && (members.size() == 2 || last.intent() != Intent.REACT || last.hasReplies())) {
            return last.target();
        }
        return others.get(random.nextInt(others.size()));
    }

    private ChatMember targetFor(ChatMember speaker) {
        if (last != null && !last.speaker().equals(speaker)) {
            return last.speaker();
        }
        return members.stream().filter(member -> !member.equals(speaker)).findFirst().orElseThrow();
    }

    private Line choose(ChatMember speaker, ChatMember target, Relation relation) {
        if (greeted.add(speaker)) {
            return greet(speaker, target, relation);
        }
        if (saidGoodbye.isEmpty()) {
            /* Lo último siempre se contesta, aunque ya sea hora de despedirse. */
            Line answer = last == null ? null : answer(speaker, target, relation);
            if (answer != null) {
                turnsLeft--;
                return answer;
            }
            if (stop == Stop.NONE && !relation.hasMet() && !introduced.contains(speaker) && (!brief || introduced.contains(target) || chance(0.5D))) {
                return introduce(speaker, target, relation);
            }
            if (stop != Stop.NONE && last == null) {
                hadTopic = true;
                topic = Topic.NONE;
                return say(speaker, target, Intent.TELL, relation.level().isLove() ? "cita.comentario" : "paseo.comentario", 1);
            }
            if (turnsLeft > 0) {
                turnsLeft--;
                Line line = continueTalk(speaker, target, relation);
                if (line != null) {
                    return line;
                }
            }
            if (wantsToGoOut(speaker, target, relation)) {
                usedIntents.add(Intent.INVITE);
                topic = Topic.NONE;
                return say(speaker, target, Intent.INVITE, relation.level().isLove() ? "cita.invitar" : "invitar", 0);
            }
        }
        return sayGoodbye(speaker, target, relation);
    }

    /** En vez de despedirse, a veces uno propone seguir la conversación caminando. */
    private boolean wantsToGoOut(ChatMember speaker, ChatMember target, Relation relation) {
        if (stop != Stop.NONE || brief || upset || members.size() != 2 || !relation.level().isGood() || !speaker.free() || usedIntents.contains(Intent.INVITE)
                || relation.wentOutOn(world.day())) {
            return false;
        }
        double wish = relation.level().isLove() ? 0.6D : relation.level() == Relation.Level.BEST_FRIEND ? 0.35D : 0.2D;
        return chance(target.free() ? wish : wish * 0.3D);
    }

    private Line greet(ChatMember speaker, ChatMember target, Relation relation) {
        if (greeted.size() > 2) {
            return say(speaker, target, Intent.JOIN, "saludo.unirse", 0);
        }
        boolean firstToday = relation.greetOn(world.day());
        Relation.Level level = relation.level();
        int change = !firstToday || level == Relation.Level.STRANGER || level.isBad() ? 0 : 1;
        if (last != null && last.hasReplies()) {
            /* "¿Cómo estás?" se contesta con cómo está, y no con otro saludo. */
            return say(speaker, target, Intent.GREET, pickReply(speaker, relation, last.phrase().replies()), change);
        }
        String group = switch (level) {
            case STRANGER -> "saludo.desconocido";
            case RIVAL -> "saludo.rival";
            case DISLIKE -> "saludo.mal";
            case KNOWN -> "saludo.conocido";
            case FRIEND, IN_LOVE -> "saludo.amigo";
            case BEST_FRIEND -> "saludo.mejor_amigo";
            case FAMILY -> "saludo.familia";
            case COUPLE -> "saludo.pareja";
        };
        if (last == null && !level.isBad() && level != Relation.Level.STRANGER && level != Relation.Level.COUPLE && chance(0.35D)) {
            int hour = world.minute() / 60;
            group = hour >= 5 && hour < 12 ? "saludo.manana" : hour >= 12 && hour < 19 ? "saludo.tarde" : "saludo.noche";
        }
        /* Quien contesta un saludo sencillo no abre otra pregunta, y con prisa tampoco hay tiempo para una. */
        List<Phrase> options = phrases.group(group);
        List<Phrase> plain = options.stream().filter(phrase -> phrase.replies().isEmpty()).toList();
        /* Un saludo que ya pregunta cómo está cuenta como hablar de su día. */
        boolean simple = (last != null || brief) && !plain.isEmpty();
        Phrase phrase = pickPhrase(speaker, simple ? plain : options);
        if (!phrase.replies().isEmpty()) {
            usedSubjects.add(Subject.DAY);
        }
        return say(speaker, target, Intent.GREET, phrase, change);
    }

    private Line introduce(ChatMember speaker, ChatMember target, Relation relation) {
        introduced.add(speaker);
        topic = Topic.NONE;
        boolean answering = introduced.contains(target);
        if (answering) {
            relation.meet();
        }
        boolean tellsJob = !speaker.life().job().isEmpty() && !(speaker.has(Trait.SHY) && chance(0.6D));
        return say(speaker, target, Intent.INTRODUCE, (answering ? "presentarse.respuesta" : "presentarse") + (tellsJob ? ".oficio" : ""), answering ? 2 : 0);
    }

    private Line sayGoodbye(ChatMember speaker, ChatMember target, Relation relation) {
        saidGoodbye.add(speaker);
        topic = Topic.NONE;
        if (stop != Stop.NONE && !upset) {
            boolean firstToSay = saidGoodbye.size() == 1;
            if (stop == Stop.LAST) {
                return say(speaker, target, Intent.FAREWELL, (relation.level().isLove() ? "cita" : "paseo") + ".despedida" + (firstToSay ? "" : ".respuesta"), 0);
            }
            return say(speaker, target, Intent.MOVE_ON, !firstToSay ? "paseo.vamos" : stop == Stop.BEFORE_RETURN ? "paseo.volver" : "paseo.seguir", 0);
        }
        if (members.size() > 2) {
            return say(speaker, target, Intent.FAREWELL, "despedida.grupo", 0);
        }
        Relation.Level level = relation.level();
        int hour = world.minute() / 60;
        String group = level.isBad() || upset ? "despedida.rival"
                : brief || level == Relation.Level.STRANGER ? "despedida.corta"
                : level == Relation.Level.COUPLE ? "despedida.pareja"
                : !speaker.plan().isEmpty() && saidGoodbye.size() == 1 && chance(0.3D) ? "despedida.plan"
                : (hour >= 20 || hour < 4) && chance(0.6D) ? "despedida.noche"
                : level.isGood() ? "despedida.amigo" : "despedida.conocido";
        return say(speaker, target, Intent.FAREWELL, group, 0);
    }

    // ---- Responder ----

    /** Respuesta a lo último que se dijo, o null si no pide ninguna y se puede cambiar de tema. */
    private Line answer(ChatMember speaker, ChatMember target, Relation relation) {
        boolean bad = relation.level().isBad();
        boolean good = relation.level().isGood();
        return switch (last.intent()) {
            case JOIN -> say(speaker, target, Intent.WELCOME, bad ? "saludo.mal" : theme().isEmpty() ? "saludo.bienvenida" : "saludo.bienvenida.tema", bad ? 0 : 1);
            case ASK -> last.hasReplies() ? reply(speaker, target, relation) : tell(speaker, target, topic.subject());
            case TELL -> last.hasReplies() ? reactToTopic(speaker, target, relation) : react(speaker, target, relation);
            case JOKE -> {
                boolean amused = !chance(speaker.has(Trait.GRUMPY) ? 0.75D : speaker.has(Trait.CHEERFUL) ? 0.0D : bad ? 0.6D : 0.12D);
                yield last.hasReplies() ? reply(speaker, target, relation) : say(speaker, target, Intent.REACT, amused ? "risa" : "broma.mal", amused ? 3 : -3);
            }
            case TEASE, TEASE_BACK -> answerTease(speaker, target, good, bad);
            case OFFENDED -> {
                if (chance(speaker.has(Trait.KIND) ? 0.9D : good ? 0.75D : 0.2D)) {
                    usedIntents.add(Intent.APOLOGY);
                    yield say(speaker, target, Intent.APOLOGY, "disculpa", 0);
                }
                /* Se quedan molestos y ahí termina. */
                turnsLeft = 0;
                upset = true;
                yield sayGoodbye(speaker, target, relation);
            }
            case COMPLAIN -> bad ? say(speaker, target, Intent.REACT, "queja.harta", -3)
                    : last.hasReplies() ? reply(speaker, target, relation)
                    : say(speaker, target, Intent.REACT, speaker.has(Trait.GRUMPY) || chance(0.4D) ? "queja.igual" : "consuelo", 2);
            case GOSSIP -> answerGossip(speaker, target);
            case RUMOR -> say(speaker, target, Intent.REACT, chance(0.3D) ? "reaccion.sorpresa" : topic.good() ? "chisme.amor.reaccion" : "chisme.pelea.reaccion", 1);
            case NEWS -> {
                topic.news().tell(speaker.id());
                yield say(speaker, target, Intent.REACT, "noticia.reaccion", 1);
            }
            case COMPLIMENT -> say(speaker, target, Intent.REACT, "gracias", 3);
            case BOAST -> {
                if (last.hasReplies()) {
                    yield reply(speaker, target, relation);
                }
                boolean admires = !bad && !speaker.has(Trait.GRUMPY) && !speaker.has(Trait.BOASTFUL) && chance(speaker.has(Trait.KIND) || speaker.has(Trait.CHEERFUL) ? 0.9D : 0.5D);
                yield say(speaker, target, Intent.REACT, admires ? "presumir.bien" : "presumir.mal", admires ? 1 : -2);
            }
            case APOLOGY -> {
                boolean forgives = chance(speaker.has(Trait.KIND) ? 0.95D : speaker.has(Trait.GRUMPY) ? 0.35D : 0.65D);
                turnsLeft = forgives ? turnsLeft : 0;
                upset = !forgives;
                yield say(speaker, target, Intent.FORGIVE, forgives ? "perdon" : "perdon.no", forgives ? 14 : -1);
            }
            case GIFT -> last.hasReplies() ? say(speaker, target, Intent.REACT, pickReply(speaker, relation, last.phrase().replies()), 6)
                    : say(speaker, target, Intent.REACT, "regalo.gracias", 6);
            case INVITE -> {
                turnsLeft = 0;
                boolean accepts = speaker.free() && !brief;
                yield say(speaker, target, accepts ? Intent.ACCEPT_WALK : Intent.REACT, accepts ? relation.level().isLove() ? "cita.invitar.si" : "invitar.si" : "invitar.no", accepts ? 3 : 0);
            }
            case FLIRT -> answerFlirt(speaker, target, relation);
            case DECLARE -> {
                boolean accepts = chance(0.8D);
                if (accepts) {
                    relation.becomeCouple();
                } else {
                    relation.addLove(-10);
                }
                yield say(speaker, target, accepts ? Intent.BECOME_COUPLE : Intent.REACT, accepts ? "declaracion.si" : "declaracion.tiempo", accepts ? 5 : 0);
            }
            case AFFECTION -> last.hasReplies() ? reply(speaker, target, relation) : say(speaker, target, Intent.REACT, "pareja.respuesta", 2);
            default -> last.hasReplies() ? reply(speaker, target, relation) : null;
        };
    }

    /** Una de las respuestas propias de la frase, según el carácter de quien contesta. */
    private Line reply(ChatMember speaker, ChatMember target, Relation relation) {
        Phrase chosen = pickReply(speaker, relation, last.phrase().replies());
        int change = switch (chosen.tone()) {
            case GOOD -> 2;
            case HOSTILE -> -3;
            case JOKE, SAD -> 0;
            case NEUTRAL -> relation.level().isBad() ? 0 : 1;
        };
        boolean punchline = chosen.tone() == Tone.JOKE && last.intent() != Intent.BOAST && last.intent() != Intent.TELL;
        return say(speaker, target, punchline ? Intent.JOKE : isPrivate(last.intent()) ? Intent.FLIRT_BACK : Intent.REACT, chosen, change);
    }

    private Phrase pickReply(ChatMember speaker, Relation relation, List<Phrase> replies) {
        boolean bad = relation.level().isBad();
        Map<Phrase, Double> options = new LinkedHashMap<>();
        for (Phrase reply : replies) {
            double weight = switch (reply.tone()) {
                case GOOD -> bad ? 0.1D : speaker.has(Trait.KIND) || speaker.has(Trait.CHEERFUL) ? 2.0D : speaker.has(Trait.GRUMPY) ? 0.3D : 1.0D;
                case HOSTILE -> bad ? 6.0D : speaker.has(Trait.GRUMPY) ? 2.0D : speaker.has(Trait.KIND) ? 0.02D : 0.12D;
                case SAD -> speaker.has(Trait.GRUMPY) ? 2.5D : speaker.has(Trait.CHEERFUL) ? 0.3D : 0.8D;
                case JOKE -> speaker.has(Trait.JOKER) ? 2.5D : speaker.has(Trait.GRUMPY) ? 0.2D : 0.8D;
                case NEUTRAL -> 1.0D;
            };
            options.put(reply, weight * (speaker.recent().contains(reply.text()) ? 0.15D : 1.0D));
        }
        Phrase chosen = pickWeighted(options);
        remember(speaker, chosen);
        return chosen;
    }

    /** Escucha algo que le contaron: a veces descubre que comparten el gusto, y casi siempre comenta justo eso. */
    private Line reactToTopic(ChatMember speaker, ChatMember target, Relation relation) {
        boolean shares = topic.hobby() != null && speaker.life().hobbies().contains(topic.hobby());
        if (shares && usedIntents.add(Intent.REACT)) {
            return say(speaker, target, Intent.REACT, "reaccion.igual", 4);
        }
        return reply(speaker, target, relation);
    }

    private Line react(ChatMember speaker, ChatMember target, Relation relation) {
        boolean bad = relation.level().isBad();
        if (topic.subject() == Subject.SKY) {
            return say(speaker, target, Intent.REACT, "reaccion.clima", bad ? 0 : 1);
        }
        if (bad || speaker.has(Trait.GRUMPY) && chance(0.5D)) {
            return say(speaker, target, Intent.REACT, topic.hobby() != null ? "reaccion.mal" : "reaccion.neutra", bad ? -1 : 0);
        }
        return say(speaker, target, Intent.REACT, chance(0.7D) ? "reaccion.bien" : "reaccion.neutra", 1);
    }

    private Line answerTease(ChatMember speaker, ChatMember target, boolean good, boolean bad) {
        if (topic.other() != null) {
            return say(speaker, target, Intent.REACT, "burla.amor.respuesta", 1);
        }
        if (chance(speaker.has(Trait.GRUMPY) || speaker.has(Trait.SHY) ? 0.6D : speaker.has(Trait.JOKER) ? 0.1D : good ? 0.12D : 0.6D)) {
            return say(speaker, target, Intent.OFFENDED, "ofensa", -5);
        }
        return last.intent() == Intent.TEASE && chance(0.6D) ? say(speaker, target, Intent.TEASE_BACK, "burla.respuesta", bad ? -2 : 2)
                : say(speaker, target, Intent.REACT, bad ? "reaccion.neutra" : "risa", bad ? -1 : 2);
    }

    /** Lo que se dice de alguien cambia un poco lo que el otro piensa de esa persona. */
    private Line answerGossip(ChatMember speaker, ChatMember target) {
        Relation opinion = world.relation(speaker.id(), topic.person().id());
        String side = topic.good() ? ".bien" : ".mal";
        if (!opinion.hasMet()) {
            opinion.change(topic.good() ? 4 : -6);
            return say(speaker, target, Intent.REACT, "chisme.nuevo" + side, 1);
        }
        if (topic.good() ? opinion.level().isGood() : opinion.level().isBad()) {
            return say(speaker, target, Intent.REACT, "chisme.acuerdo" + side, 3);
        }
        if (!topic.good() && opinion.level().isGood()) {
            return say(speaker, target, Intent.REACT, "chisme.defensa", -3);
        }
        if (topic.good() && opinion.level().isBad()) {
            return say(speaker, target, Intent.REACT, "chisme.duda.bien", 0);
        }
        opinion.change(topic.good() ? 2 : -3);
        return say(speaker, target, Intent.REACT, topic.good() ? "chisme.acuerdo.bien" : "chisme.duda.mal", 1);
    }

    // ---- Romance ----

    /** Solo entre adultos que lo tengan activado, que ya sean buenos amigos y sin pareja con otra persona. */
    private boolean canFlirt(ChatMember speaker, ChatMember target, Relation relation) {
        return speaker.life().canRomance() && target.life().canRomance() && members.size() == 2 && !brief
                && relation.level() != Relation.Level.FAMILY && !relation.isCouple() && !relation.wasTurnedDown() && relation.score() >= FLIRT_SCORE
                && world.partnerOf(speaker.id()) == null && world.partnerOf(target.id()) == null && isAttracted(speaker, target);
    }

    /** No todos se gustan, ni siempre es mutuo. Para cada uno la respuesta es siempre la misma. */
    static boolean isAttracted(ChatMember who, ChatMember by) {
        long seed = who.id().getLeastSignificantBits() * 31L + by.id().getLeastSignificantBits() * 17L + who.id().getMostSignificantBits() * 7L + by.id().getMostSignificantBits();
        return new Random(seed * 0x9E3779B97F4A7C15L).nextInt(100) < 50 + compatibility(who, by) * 8;
    }

    private Line answerFlirt(ChatMember speaker, ChatMember target, Relation relation) {
        if (!isAttracted(speaker, target)) {
            /* No le interesa: lo dice con cariño, no cambia la amistad y no se vuelve a insistir. */
            relation.turnDown();
            return say(speaker, target, Intent.REACT, "coqueteo.no", 0);
        }
        relation.addLove(8);
        return say(speaker, target, Intent.FLIRT_BACK, speaker.has(Trait.SHY) || chance(0.25D) ? "coqueteo.timido" : "coqueteo.si", 3);
    }

    // ---- Sacar un tema ----

    private Line openTopic(ChatMember speaker, ChatMember target, Relation relation) {
        Relation.Level level = relation.level();
        boolean good = level.isGood();
        boolean bad = level.isBad();
        boolean stranger = level == Relation.Level.STRANGER;
        List<UUID> present = members.stream().map(ChatMember::id).toList();
        LifeNews news = bad ? null : world.newsFor(speaker.id(), target.id());
        List<ChatWorld.Acquaintance> known = world.acquaintances(speaker.id(), present).stream()
                .filter(person -> Math.abs(world.relation(speaker.id(), person.id()).score()) >= 10).toList();
        ChatWorld.Rumor rumor = bad || stranger ? null : world.rumorFor(speaker.id(), present);
        ChatWorld.Acquaintance crush = good ? world.loveOf(target.id()) : null;
        double gossip = speaker.has(Trait.GOSSIP) ? 4.0D : speaker.has(Trait.SHY) ? 0.3D : 1.0D;

        Map<Supplier<Line>, Double> options = new LinkedHashMap<>();
        if (news != null) {
            options.put(() -> {
                topic = new Topic(Subject.NONE, null, true, null, null, news);
                return say(speaker, target, Intent.NEWS, news.helped().equals(speaker.id()) ? "noticia.propia" : "noticia.mision", 0);
            }, speaker.has(Trait.GOSSIP) ? 12.0D : 5.0D);
        }
        if (!known.isEmpty() && !stranger && !usedIntents.contains(Intent.GOSSIP)) {
            options.put(() -> {
                ChatWorld.Acquaintance person = pick(known);
                boolean likes = world.relation(speaker.id(), person.id()).score() > 0;
                topic = Topic.about(person, null, likes);
                return say(speaker, target, Intent.GOSSIP, likes ? "chisme.bien" : "chisme.mal", 0);
            }, gossip);
        }
        if (rumor != null && !usedIntents.contains(Intent.RUMOR)) {
            options.put(() -> {
                topic = Topic.about(rumor.person(), rumor.other(), rumor.love());
                return say(speaker, target, Intent.RUMOR, rumor.love() ? "chisme.amor" : "chisme.pelea", 0);
            }, gossip * 0.8D);
        }
        if (crush != null && !present.contains(crush.id()) && !usedIntents.contains(Intent.TEASE)) {
            options.put(() -> {
                topic = Topic.about(null, crush, true);
                return say(speaker, target, Intent.TEASE, "burla.amor", 0);
            }, speaker.has(Trait.JOKER) || speaker.has(Trait.GOSSIP) ? 2.0D : 0.5D);
        }
        subject(options, speaker, target, Subject.JOB, speaker.life().job().isEmpty() ? 0.4D : speaker.has(Trait.HARDWORKING) ? 4.0D : 1.6D);
        subject(options, speaker, target, Subject.HOBBY, speaker.life().hobbies().isEmpty() ? 0.0D : 2.4D);
        subject(options, speaker, target, Subject.SKY, world.sky() == ChatWorld.Sky.CLEAR ? 0.8D : 2.0D);
        subject(options, speaker, target, Subject.PLAN, speaker.plan().isEmpty() ? 0.0D : 0.7D);
        subject(options, speaker, target, Subject.DAY, stranger ? 0.3D : 1.0D);
        ask(options, speaker, target, Subject.DAY, "preguntar.dia", stranger || bad ? 0.4D : 1.4D);
        ask(options, speaker, target, Subject.JOB, "preguntar.oficio", target.life().job().isEmpty() ? 0.0D : bad ? 0.3D : 1.2D);
        ask(options, speaker, target, Subject.HOBBY, "preguntar.gusto", target.life().hobbies().isEmpty() ? 0.0D : 0.9D);
        ask(options, speaker, target, Subject.PLAN, "preguntar.plan", 0.4D);
        open(options, speaker, target, Intent.JOKE, "broma", speaker.has(Trait.JOKER) ? 4.0D : speaker.has(Trait.GRUMPY) ? 0.0D : speaker.has(Trait.CHEERFUL) ? 1.3D : 0.5D);
        if (!stranger) {
            open(options, speaker, target, Intent.TEASE, bad ? "burla.rival" : "burla.amigo",
                    level == Relation.Level.RIVAL ? 4.0D : bad ? 1.8D : relation.score() < 8 ? 0.0D : speaker.has(Trait.JOKER) ? 1.5D : good ? 0.3D : 0.0D);
            open(options, speaker, target, Intent.COMPLIMENT, "halago", bad ? 0.0D : (good ? 0.8D : 0.1D) * (speaker.has(Trait.KIND) ? 3.0D : 1.0D));
            open(options, speaker, target, Intent.APOLOGY, "disculpa", !bad ? 0.0D : speaker.has(Trait.KIND) ? 3.0D : speaker.has(Trait.GRUMPY) ? 0.2D : 0.7D);
            open(options, speaker, target, Intent.GIFT, "regalo", good && !brief ? 0.35D : 0.0D);
            boolean flirts = canFlirt(speaker, target, relation);
            open(options, speaker, target, Intent.FLIRT, "coqueteo", !flirts ? 0.0D : speaker.has(Trait.SHY) ? 3.0D : 6.0D);
            open(options, speaker, target, Intent.DECLARE, "declaracion", flirts && relation.love() >= LOVE_TO_DECLARE ? 10.0D : 0.0D);
            open(options, speaker, target, Intent.AFFECTION, "pareja.carino", relation.isCouple() && members.size() == 2 ? stop == Stop.NONE ? 3.0D : 8.0D : 0.0D);
        }
        open(options, speaker, target, Intent.COMPLAIN, "queja", stop != Stop.NONE ? 0.1D : speaker.has(Trait.GRUMPY) ? 3.0D : speaker.has(Trait.CHEERFUL) ? 0.1D : 0.5D);
        open(options, speaker, target, Intent.BOAST, "presumir", speaker.has(Trait.BOASTFUL) ? 3.5D : 0.0D);
        if (options.isEmpty()) {
            turnsLeft = 0;
            return sayGoodbye(speaker, target, relation);
        }
        Line line = pickWeighted(options).get();
        usedIntents.add(line.intent());
        boolean changesSubject = hadTopic;
        hadTopic = true;
        concepts.clear();
        concepts.addAll(Concept.of(line.phrase().text()));
        if (!changesSubject || last == null || last.intent() == Intent.WELCOME) {
            return line;
        }
        boolean delicate = isPrivate(line.intent()) || line.intent() == Intent.COMPLIMENT;
        if (line.intent() == Intent.APOLOGY || line.intent() == Intent.GIFT || delicate && last.intent() == Intent.SILENCE) {
            return line;
        }
        return withPrefix(line, delicate ? "estilo.suave" : last.intent() == Intent.SILENCE ? "estilo.silencio" : "estilo.cambio");
    }

    // ---- Seguir la conversación ----

    /** Sigue con algo relacionado y, si no hay nada, cambia de tema sin que sea de golpe. Null si ya no hay de qué hablar. */
    private Line continueTalk(ChatMember speaker, ChatMember target, Relation relation) {
        if (!hadTopic || last == null || last.intent() == Intent.SILENCE) {
            return openTopic(speaker, target, relation);
        }
        Line line = chance(0.75D) ? returnQuestion(speaker, target, relation) : null;
        line = line == null && chance(0.8D) ? linkTopic(speaker, target, relation) : line;
        if (line != null) {
            return line;
        }
        if (changesLeft-- <= 0) {
            turnsLeft = 0;
            return null;
        }
        double silence = relation.level().isBad() || speaker.has(Trait.SHY) || target.has(Trait.SHY) ? 0.7D
                : relation.level() == Relation.Level.BEST_FRIEND || relation.level() == Relation.Level.COUPLE || speaker.has(Trait.CHEERFUL) ? 0.2D : 0.5D;
        return chance(silence) ? say(speaker, target, Intent.SILENCE, Phrase.of("..."), 0) : openTopic(speaker, target, relation);
    }

    /** Si uno ya contó cómo le va, lo normal es que ahora le toque al otro. */
    private Line returnQuestion(ChatMember speaker, ChatMember target, Relation relation) {
        Subject subject = topic.subject();
        Set<ChatMember> already = told.getOrDefault(subject, Set.of());
        if (subject == Subject.NONE || subject == Subject.SKY || already.contains(speaker) == already.contains(target) || relation.level().isBad() && chance(0.6D)) {
            return null;
        }
        ChatMember missing = already.contains(speaker) ? target : speaker;
        if (subject == Subject.HOBBY && missing.life().hobbies().isEmpty()) {
            return null;
        }
        if (missing == speaker) {
            return withPrefix(tell(speaker, target, subject), "estilo.compartir");
        }
        topic = Topic.of(subject);
        return say(speaker, target, Intent.ASK, switch (subject) {
            case JOB -> "devolver.oficio";
            case HOBBY -> "devolver.gusto";
            case PLAN -> "devolver.plan";
            default -> "devolver.dia";
        }, 0);
    }

    private record Link(Phrase phrase, Concept concept, Intent intent, Topic topic) {
    }

    /** Algo suyo que tenga que ver con lo que se hablaba: de la pesca se pasa a la comida, no a los zapatos. */
    private Line linkTopic(ChatMember speaker, ChatMember target, Relation relation) {
        if (last.intent() != Intent.REACT && last.intent() != Intent.WELCOME) {
            return null;
        }
        if (topic.person() != null || topic.news() != null) {
            ChatWorld.Rumor rumor = relation.level().isBad() || usedIntents.contains(Intent.RUMOR) ? null : world.rumorFor(speaker.id(), members.stream().map(ChatMember::id).toList());
            if (rumor == null) {
                return null;
            }
            usedIntents.add(Intent.RUMOR);
            topic = Topic.about(rumor.person(), rumor.other(), rumor.love());
            return withPrefix(say(speaker, target, Intent.RUMOR, rumor.love() ? "chisme.amor" : "chisme.pelea", 0), "estilo.gente");
        }
        List<Link> options = new ArrayList<>();
        for (Hobby hobby : speaker.life().hobbies()) {
            addLinks(options, speaker, hobby.phrases(), Intent.TELL, new Topic(Subject.HOBBY, hobby, true, null, null, null));
        }
        String trade = Trade.phrasesFor(speaker.life().job());
        if (!trade.isEmpty()) {
            addLinks(options, speaker, trade, Intent.TELL, Topic.of(Subject.JOB));
        }
        addLinks(options, speaker, world.sky().phrases(), Intent.TELL, Topic.of(Subject.SKY));
        addLinks(options, speaker, "contar.dia.bien", Intent.TELL, Topic.of(Subject.DAY));
        addLinks(options, speaker, "contar.dia.mal", Intent.TELL, Topic.of(Subject.DAY));
        if (!speaker.has(Trait.CHEERFUL)) {
            addLinks(options, speaker, "queja", Intent.COMPLAIN, Topic.NONE);
        }
        if (!speaker.has(Trait.GRUMPY)) {
            addLinks(options, speaker, "broma", Intent.JOKE, Topic.NONE);
        }
        Link link = pick(options);
        if (link == null) {
            return null;
        }
        linked.add(link.concept());
        topic = link.topic();
        usedSubjects.add(topic.subject());
        usedIntents.add(link.intent());
        told.computeIfAbsent(topic.subject(), ignored -> new HashSet<>()).add(speaker);
        remember(speaker, link.phrase());
        Line line = say(speaker, target, link.intent(), link.phrase(), 0);
        /* Se nombra lo que tienen en común antes de pasar a hablar de lo nuevo. */
        concepts.clear();
        concepts.add(link.concept());
        line = withPrefix(line, "estilo.enlace");
        concepts.addAll(Concept.of(link.phrase().text()));
        return line;
    }

    private void addLinks(List<Link> options, ChatMember speaker, String group, Intent intent, Topic about) {
        for (Phrase phrase : phrases.group(group)) {
            if (usedPhrases.contains(phrase.text()) || speaker.recent().contains(phrase.text())) {
                continue;
            }
            for (Concept concept : Concept.of(phrase.text())) {
                if (concepts.contains(concept) && !linked.contains(concept)) {
                    options.add(new Link(phrase, concept, intent, about));
                    break;
                }
            }
        }
    }

    /** De qué se habla, para decirlo en una frase, o vacío. */
    private String theme() {
        return concepts.isEmpty() ? topic.hobby() == null ? "" : topic.hobby().activity() : concepts.iterator().next().noun();
    }

    private void subject(Map<Supplier<Line>, Double> options, ChatMember speaker, ChatMember target, Subject subject, double weight) {
        if (weight > 0.0D && !usedSubjects.contains(subject)) {
            options.put(() -> {
                usedSubjects.add(subject);
                return tell(speaker, target, subject);
            }, weight);
        }
    }

    private void ask(Map<Supplier<Line>, Double> options, ChatMember speaker, ChatMember target, Subject subject, String group, double weight) {
        if (weight > 0.0D && !usedSubjects.contains(subject) && !told.getOrDefault(subject, Set.of()).contains(target)) {
            options.put(() -> {
                usedSubjects.add(subject);
                topic = Topic.of(subject);
                told.computeIfAbsent(subject, ignored -> new HashSet<>()).add(target);
                return say(speaker, target, Intent.ASK, group, 0);
            }, weight);
        }
    }

    private void open(Map<Supplier<Line>, Double> options, ChatMember speaker, ChatMember target, Intent intent, String group, double weight) {
        if (weight > 0.0D && !usedIntents.contains(intent)) {
            options.put(() -> {
                topic = Topic.NONE;
                return say(speaker, target, intent, group, 0);
            }, weight);
        }
    }

    /** Cuenta algo suyo, porque se lo preguntaron o porque quiere. */
    private Line tell(ChatMember speaker, ChatMember target, Subject subject) {
        topic = Topic.of(subject);
        told.computeIfAbsent(subject, ignored -> new HashSet<>()).add(speaker);
        boolean cheerful = !chance(speaker.has(Trait.GRUMPY) ? 0.7D : speaker.has(Trait.CHEERFUL) ? 0.1D : 0.35D);
        String group = switch (subject) {
            case JOB -> {
                String trade = Trade.phrasesFor(speaker.life().job());
                yield speaker.life().job().isEmpty() ? "contar.sin_oficio" : !trade.isEmpty() && chance(0.75D) ? trade : cheerful ? "contar.oficio.bien" : "contar.oficio.mal";
            }
            case PLAN -> speaker.plan().isEmpty() ? "contar.sin_plan" : "contar.plan";
            case SKY -> world.sky().phrases();
            case HOBBY -> {
                Hobby hobby = pick(new ArrayList<>(speaker.life().hobbies()));
                topic = new Topic(subject, hobby, true, null, null, null);
                yield hobby == null ? "contar.dia.bien" : hobby.phrases();
            }
            default -> cheerful ? "contar.dia.bien" : "contar.dia.mal";
        };
        return say(speaker, target, Intent.TELL, group, 0);
    }

    // ---- Frases ----

    private Line say(ChatMember speaker, ChatMember target, Intent intent, String group, int change) {
        Line line = say(speaker, target, intent, pickPhrase(speaker, phrases.group(group)), change);
        String style = style(speaker, intent, line.text());
        return style.isEmpty() ? line : withPrefix(line, style);
    }

    private Line say(ChatMember speaker, ChatMember target, Intent intent, Phrase phrase, int change) {
        Relation relation = relation(speaker, target);
        startScores.putIfAbsent(relation, relation.score());
        relation.change(change);
        concepts.addAll(Concept.of(phrase.text()));
        return new Line(speaker, target, intent, fill(speaker, target, phrase.text()), phrase);
    }

    /** Evita lo que ya se dijo en esta charla y lo que este NPC dijo hace poco. */
    private Phrase pickPhrase(ChatMember speaker, List<Phrase> all) {
        List<Phrase> unused = all.stream().filter(phrase -> !usedPhrases.contains(phrase.text())).toList();
        List<Phrase> fresh = unused.stream().filter(phrase -> !speaker.recent().contains(phrase.text())).toList();
        Phrase chosen = pick(!fresh.isEmpty() ? fresh : !unused.isEmpty() ? unused : all);
        if (chosen == null) {
            return Phrase.of("...");
        }
        remember(speaker, chosen);
        return chosen;
    }

    private void remember(ChatMember speaker, Phrase phrase) {
        usedPhrases.add(phrase.text());
        speaker.recent().add(phrase.text());
    }

    private String fill(ChatMember speaker, ChatMember target, String phrase) {
        String person = topic.person() != null ? topic.person().name() : topic.news() != null ? topic.news().helpedName() : "";
        return phrase.replace("{yo}", speaker.name()).replace("{tu}", target.name())
                .replace("{oficio}", speaker.life().job().toLowerCase(Locale.ROOT)).replace("{su_oficio}", target.life().job().toLowerCase(Locale.ROOT))
                .replace("{gusto}", topic.hobby() == null ? "" : topic.hobby().activity()).replace("{tema}", theme()).replace("{plan}", speaker.plan()).replace("{persona}", person).replace("{otro}", topic.other() == null ? "" : topic.other().name())
                .replace("{jugador}", topic.news() == null ? "" : topic.news().playerName());
    }

    /** De vez en cuando el carácter se nota en cómo empieza la frase. */
    private String style(ChatMember speaker, Intent intent, String text) {
        boolean fits = intent == Intent.TELL || intent == Intent.COMPLAIN || intent == Intent.GOSSIP || intent == Intent.RUMOR;
        /* Si ya hablaban de algo, la frase empieza por cómo se enlaza con lo anterior. */
        if (hadTopic && (last == null || last.intent() != Intent.ASK)) {
            return "";
        }
        if (!fits || !Character.isLetter(text.charAt(0)) || !chance(0.3D)) {
            return "";
        }
        return speaker.has(Trait.GRUMPY) ? "estilo.grunon" : speaker.has(Trait.SHY) ? "estilo.timido"
                : speaker.has(Trait.GOSSIP) && intent != Intent.TELL && intent != Intent.COMPLAIN ? "estilo.chismoso" : "";
    }

    private Line withPrefix(Line line, String group) {
        Phrase prefix = pick(phrases.group(group));
        /* Un solo comienzo por frase. */
        if (prefix == null || !line.text().equals(fill(line.speaker(), line.target(), line.phrase().text()))) {
            return line;
        }
        boolean startsWithName = line.phrase().text().startsWith("{");
        String start = fill(line.speaker(), line.target(), prefix.text());
        String text = prefix.text().endsWith(". ") || prefix.text().endsWith("? ") || startsWithName ? line.text() : lower(line.text());
        return new Line(line.speaker(), line.target(), line.intent(), start + text, line.phrase());
    }

    /** Primera letra en minúscula, también después de abrir una pregunta o exclamación. */
    private static String lower(String text) {
        int index = text.startsWith("¿") || text.startsWith("¡") ? 1 : 0;
        return index >= text.length() ? text : text.substring(0, index) + Character.toLowerCase(text.charAt(index)) + text.substring(index + 1);
    }

    // ---- Azar ----

    private boolean chance(double probability) {
        return random.nextDouble() < probability;
    }

    private <T> T pick(List<T> values) {
        return values.isEmpty() ? null : values.get(random.nextInt(values.size()));
    }

    private <T> T pickWeighted(Map<T, Double> options) {
        double roll = random.nextDouble() * options.values().stream().mapToDouble(Double::doubleValue).sum();
        T chosen = null;
        for (Map.Entry<T, Double> option : options.entrySet()) {
            chosen = option.getKey();
            roll -= option.getValue();
            if (roll < 0.0D) {
                break;
            }
        }
        return chosen;
    }
}

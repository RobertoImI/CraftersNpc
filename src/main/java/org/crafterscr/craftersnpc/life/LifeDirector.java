package org.crafterscr.craftersnpc.life;

import org.crafterscr.craftersnpc.Config;
import org.crafterscr.craftersnpc.entity.CnpcEntity;
import org.crafterscr.craftersnpc.entity.NpcRegistry;
import org.crafterscr.craftersnpc.mission.MissionPlace;
import org.crafterscr.craftersnpc.mission.MissionStorage;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biome;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

/** Mira qué NPCs coinciden y decide quién habla con quién. También trae a los que deberían estar donde hay jugadores. */
public final class LifeDirector {
    private static final int LOOK_TICKS = 20;
    private static final int RESIDENT_TICKS = 100;
    private static final int RESIDENT_RETRY_TICKS = 600;
    private static final int RESIDENTS_PER_PASS = 4;
    private static final double RESIDENT_PLAYER_DISTANCE = 64.0D;
    /** Se encuentran a esta distancia. */
    private static final double MEET_DISTANCE_SQR = 6.0D * 6.0D;
    private static final double TALK_NOW_DISTANCE_SQR = 12.0D * 12.0D;
    private static final double VISIT_DISTANCE_SQR = 48.0D * 48.0D;
    /** Solo conversan si hay alguien que pueda oírlos. */
    private static final double AUDIENCE_DISTANCE = 32.0D;
    private static final double CHAT_SPACING_SQR = 8.0D * 8.0D;
    private static final double PLAYER_COMMENT_DISTANCE = 5.0D;
    private static final long DAY_TICKS = 24000L;
    /** Lo mínimo para que la misma pareja vuelva a hablar. */
    private static final long PAIR_COOLDOWN = 6000L;

    /** Mantiene cargado unos segundos el chunk de un NPC, lo justo para que llegue a su lugar. */
    private static final TicketType<ChunkPos> RESIDENT = TicketType.create("craftersnpc_resident", Comparator.comparingLong(ChunkPos::toLong), 200);

    private static final Random RANDOM = new Random();
    private static final List<NpcChat> CHATS = new ArrayList<>();
    private static final List<Outing> OUTINGS = new ArrayList<>();
    private static final Map<UUID, Long> CALLED = new HashMap<>();
    private static Phrases phrases;

    private LifeDirector() {
    }

    public static void register() {
        NeoForge.EVENT_BUS.addListener(LifeDirector::onServerTick);
        NeoForge.EVENT_BUS.addListener(LifeDirector::onServerStopped);
    }

    private static void onServerStopped(ServerStoppedEvent event) {
        CHATS.clear();
        OUTINGS.clear();
        CALLED.clear();
        phrases = null;
    }

    /** Vuelve a leer las frases añadidas por el servidor. Devuelve cuántas hay en total. */
    public static int reload(MinecraftServer server) {
        phrases = Phrases.load(server.getFile("craftersnpc/charlas.json"));
        return phrases.size();
    }

    private static Phrases phrases(MinecraftServer server) {
        if (phrases == null) {
            reload(server);
        }
        return phrases;
    }

    private static void onServerTick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        long now = server.overworld().getGameTime();
        for (NpcChat chat : List.copyOf(CHATS)) {
            if (!chat.tick()) {
                chat.end(LifeStorage.get(server), now);
                CHATS.remove(chat);
            }
        }
        for (Outing outing : List.copyOf(OUTINGS)) {
            if (!outing.tick()) {
                OUTINGS.remove(outing);
                outing.end();
            }
        }
        if (now % LOOK_TICKS == 0L && Config.npcChatFrequency() > 0) {
            List<CnpcEntity> people = new ArrayList<>(NpcRegistry.loaded(server).stream().filter(npc -> npc.life().config().isSocial()).toList());
            Collections.shuffle(people, RANDOM);
            people.forEach(npc -> consider(server, npc, people, now));
        }
        if (now % RESIDENT_TICKS == 0L && Config.npcCatchUp()) {
            callResidents(server, now);
        }
    }

    // ---- Quién habla con quién ----

    private static void consider(MinecraftServer server, CnpcEntity npc, List<CnpcEntity> people, long now) {
        if (!npc.life().canTalk() || commentToPlayer(server, npc) || now < npc.life().nextChatAt()
                || !hasAudience(npc)) {
            return;
        }
        LifeStorage storage = LifeStorage.get(server);
        for (NpcChat chat : CHATS) {
            CnpcEntity member = chat.anyone();
            if (member.level() == npc.level() && member.distanceToSqr(npc) <= CHAT_SPACING_SQR) {
                /* Ya hay una charla aquí: o se une, o la deja en paz. */
                if (chat.canJoin() && member.distanceToSqr(npc) <= MEET_DISTANCE_SQR && !npc.life().isTravelling()
                        && RANDOM.nextDouble() < joinChance(storage, npc, chat)) {
                    chat.join(npc, member(npc, storage));
                }
                return;
            }
        }
        List<CnpcEntity> nearby = people.stream().filter(other -> other != npc && other.level() == npc.level() && other.life().canTalk()
                && other.distanceToSqr(npc) <= MEET_DISTANCE_SQR && Math.abs(other.getY() - npc.getY()) < 3.0D
                && now >= other.life().nextChatAt() && now - lastChat(storage, npc, other, now) >= pairCooldown() && npc.hasLineOfSight(other)).toList();
        double[] interest = nearby.stream().mapToDouble(other -> interest(storage, npc, other, now)).toArray();
        double best = 0.0D;
        double total = 0.0D;
        for (double value : interest) {
            best = Math.max(best, value);
            total += value;
        }
        if (nearby.isEmpty() || RANDOM.nextDouble() >= best * 0.3D) {
            return;
        }
        /* Se elige al azar según las ganas, así no habla siempre con el mismo. */
        double roll = RANDOM.nextDouble() * total;
        for (int index = 0; index < interest.length; index++) {
            roll -= interest[index];
            if (roll < 0.0D) {
                start(server, npc, nearby.get(index));
                return;
            }
        }
    }

    /**
     * Hace que dos NPCs conversen ya, sin esperar, para probar. Devuelve por qué no se puede, o vacío.
     *
     * @param guest quien se les unirá a media charla, o null
     */
    public static String talkNow(CnpcEntity npc, CnpcEntity other, CnpcEntity guest) {
        String problem = whyNotNow(npc, other, guest);
        if (!problem.isEmpty()) {
            return problem;
        }
        NpcChat chat = start(npc.getServer(), npc, other);
        if (guest != null) {
            chat.invite(guest, member(guest, LifeStorage.get(npc.getServer())));
        }
        return "";
    }

    /** Hace que dos NPCs salgan a pasear ya, aunque no sea su tiempo libre, para probar. */
    public static String walkNow(CnpcEntity npc, CnpcEntity other) {
        String problem = whyNotNow(npc, other, null);
        for (CnpcEntity one : List.of(npc, other)) {
            if (problem.isEmpty() && (one.life().isFixed() || one.isAnimationPlaying())) {
                problem = one.getNpcId() + " está fijo o con una animación, así que no puede caminar.";
            }
        }
        if (problem.isEmpty()) {
            LifeStorage storage = LifeStorage.get(npc.getServer());
            ChatBrain brain = new ChatBrain(phrases(npc.getServer()), new World(storage, npc), RANDOM, member(npc, storage), member(other, storage));
            goOut(npc, other, brain, true);
        }
        return problem;
    }

    /** Salen a pasear: con más paradas si se gustan. */
    static void goOut(CnpcEntity guide, CnpcEntity partner, ChatBrain brain, boolean forced) {
        Relation relation = LifeStorage.get(guide.getServer()).edit(guide.getUUID(), partner.getUUID());
        relation.goOutOn(today(guide));
        OUTINGS.add(new Outing(guide, partner, brain, brain.members(), relation.level().isLove() ? 4 : 3, forced));
    }

    static void talkOnOuting(Outing outing, ChatBrain brain, CnpcEntity guide, CnpcEntity partner) {
        NpcChat chat = new NpcChat(brain, partner, guide);
        chat.onOuting(outing);
        CHATS.add(chat);
    }

    private static String whyNotNow(CnpcEntity npc, CnpcEntity other, CnpcEntity guest) {
        if (npc == other || npc == guest || other == guest) {
            return "Elige NPCs distintos.";
        }
        List<CnpcEntity> everyone = guest == null ? List.of(npc, other) : List.of(npc, other, guest);
        for (CnpcEntity one : everyone) {
            if (!one.life().config().isSocial()) {
                return one.getNpcId() + " tiene \"Conversa: no\".";
            }
            if (!one.life().canTalk()) {
                return one.getNpcId() + " está ocupado: conversa, pasea, duerme o atiende a un jugador.";
            }
        }
        if (everyone.stream().anyMatch(one -> one.level() != other.level() || one.distanceToSqr(other) > TALK_NOW_DISTANCE_SQR)) {
            return "Están muy lejos: acércalos a menos de 12 bloques.";
        }
        return "";
    }

    private static boolean hasAudience(CnpcEntity npc) {
        return npc.level().getNearestPlayer(npc, AUDIENCE_DISTANCE) != null;
    }

    private static long pairCooldown() {
        return PAIR_COOLDOWN * 100L / Math.max(1, Config.npcChatFrequency());
    }

    /** Momento de la última charla de los dos; si nunca hablaron, hace mucho. */
    private static long lastChat(LifeStorage storage, CnpcEntity one, CnpcEntity other, long now) {
        return Math.max(now - 10L * DAY_TICKS, storage.relation(one.getUUID(), other.getUUID()).lastChat());
    }

    /** Ganas de hablar con alguien, de 0 a 1. Sube si hace tiempo que no conversan. */
    private static double interest(LifeStorage storage, CnpcEntity npc, CnpcEntity other, long now) {
        double interest = switch (storage.relation(npc.getUUID(), other.getUUID()).level()) {
            case STRANGER -> 0.3D;
            case RIVAL -> 0.2D;
            case DISLIKE -> 0.15D;
            case KNOWN -> 0.4D;
            case FRIEND, FAMILY -> 0.7D;
            case BEST_FRIEND, IN_LOVE -> 0.8D;
            case COUPLE -> 1.0D;
        };
        var traits = npc.life().config().traits();
        interest *= traits.contains(Trait.SHY) ? 0.4D : traits.contains(Trait.GOSSIP) || traits.contains(Trait.CHEERFUL) ? 1.4D : 1.0D;
        interest *= newsFor(storage, today(npc), npc.getUUID(), other.getUUID()) != null ? 1.6D : 1.0D;
        interest *= npc.life().isTravelling() || other.life().isTravelling() ? 0.5D : 1.0D;
        return Math.min(1.0D, interest * (0.35D + 0.65D * Math.min(1.0D, (double) (now - lastChat(storage, npc, other, now)) / DAY_TICKS)));
    }

    private static double joinChance(LifeStorage storage, CnpcEntity npc, NpcChat chat) {
        var traits = npc.life().config().traits();
        double chance = traits.contains(Trait.SHY) ? 0.03D : traits.contains(Trait.GOSSIP) ? 0.3D : 0.12D;
        for (ChatMember member : chat.brain().members()) {
            Relation.Level level = storage.relation(npc.getUUID(), member.id()).level();
            chance *= level.isBad() ? 0.1D : level.isGood() ? 1.6D : 1.0D;
        }
        return chance;
    }

    private static NpcChat start(MinecraftServer server, CnpcEntity npc, CnpcEntity other) {
        LifeStorage storage = LifeStorage.get(server);
        /* Se acerca quien pueda moverse. */
        boolean swap = npc.isAnimationPlaying() || npc.life().isFixed();
        CnpcEntity starter = swap ? other : npc;
        CnpcEntity partner = swap ? npc : other;
        ChatBrain brain = new ChatBrain(phrases(server), new World(storage, starter), RANDOM, member(starter, storage), member(partner, storage));
        NpcChat chat = new NpcChat(brain, starter, partner);
        CHATS.add(chat);
        return chat;
    }

    /** Uno buscó al otro en su tiempo libre y ya lo encontró. */
    static void visit(CnpcEntity npc, CnpcEntity other) {
        MinecraftServer server = npc.getServer();
        long now = server.overworld().getGameTime();
        if (npc.life().canTalk() && other.life().canTalk() && Config.npcChatFrequency() > 0 && hasAudience(npc)
                && now - lastChat(LifeStorage.get(server), npc, other, now) >= pairCooldown() / 2L) {
            start(server, npc, other);
        }
    }

    /** A quién le gustaría ir a ver, o null. Prefiere a quienes le caen bien y hace tiempo que no ve. */
    static CnpcEntity companionFor(CnpcEntity npc) {
        MinecraftServer server = npc.getServer();
        long now = server.overworld().getGameTime();
        LifeStorage storage = LifeStorage.get(server);
        CnpcEntity chosen = null;
        double total = 0.0D;
        for (CnpcEntity other : NpcRegistry.loaded(server)) {
            if (other == npc || other.level() != npc.level() || !other.life().config().isSocial() || !other.life().canTalk() || other.life().isTravelling()
                    || other.distanceToSqr(npc) > VISIT_DISTANCE_SQR || storage.relation(npc.getUUID(), other.getUUID()).level().isBad()
                    || now - lastChat(storage, npc, other, now) < pairCooldown() / 2L) {
                continue;
            }
            double interest = interest(storage, npc, other, now);
            total += interest;
            if (RANDOM.nextDouble() * total < interest) {
                chosen = other;
            }
        }
        return chosen;
    }

    private static ChatMember member(CnpcEntity npc, LifeStorage storage) {
        String name = npc.getNpcName().isBlank() ? npc.getNpcId() : npc.getNpcName();
        return new ChatMember(npc.getUUID(), name, npc.life().config(), npc.life().nextPlan(), npc.life().isTravelling(), npc.life().hasTimeToGoOut(), npc.life().recentPhrases());
    }

    // ---- Noticias ----

    /** Un jugador terminó una misión: quien se la pidió se lo contará a otros. */
    public static void onMissionCompleted(ServerPlayer player, UUID helped, String helpedName) {
        if (helped != null) {
            LifeStorage.get(player.getServer()).addNews(new LifeNews(player.getUUID(), player.getGameProfile().getName(), helped, helpedName,
                    Math.floorDiv(player.serverLevel().getDayTime(), DAY_TICKS)));
        }
    }

    private static LifeNews newsFor(LifeStorage storage, long today, UUID speaker, UUID listener) {
        for (LifeNews news : storage.news(today)) {
            if (news.isKnownBy(speaker) && !news.isKnownBy(listener)) {
                return news;
            }
        }
        return null;
    }

    private static long today(CnpcEntity npc) {
        return Math.floorDiv(npc.level().getDayTime(), DAY_TICKS);
    }

    /** Si otro NPC le contó algo bueno de un jugador que está al lado, se lo dice. */
    private static boolean commentToPlayer(MinecraftServer server, CnpcEntity npc) {
        Player nearest = npc.level().getNearestPlayer(npc, PLAYER_COMMENT_DISTANCE);
        if (!(nearest instanceof ServerPlayer player) || !npc.hasLineOfSight(player)) {
            return false;
        }
        LifeStorage storage = LifeStorage.get(server);
        for (LifeNews news : storage.news(today(npc))) {
            if (news.player().equals(player.getUUID()) && news.canMention(npc.getUUID())) {
                List<Phrase> options = phrases(server).group("jugador.noticia");
                if (options.isEmpty()) {
                    return false;
                }
                news.mention(npc.getUUID());
                storage.setDirty();
                String text = options.get(RANDOM.nextInt(options.size())).text().replace("{jugador}", player.getGameProfile().getName()).replace("{persona}", news.helpedName());
                npc.startDialogue(text, 90, player);
                return true;
            }
        }
        return false;
    }

    // ---- Residentes ----

    /**
     * Si un jugador llega a la plaza y Carla debería estar ahí, pero se quedó en una zona sin cargar, carga
     * su chunk un momento. Al despertar, su rutina la lleva a un punto cercano que nadie esté mirando.
     */
    private static void callResidents(MinecraftServer server, long now) {
        int called = 0;
        for (Map.Entry<UUID, LifeStorage.Resident> entry : Map.copyOf(LifeStorage.get(server).residents()).entrySet()) {
            LifeStorage.Resident resident = entry.getValue();
            ResourceLocation dimension = ResourceLocation.tryParse(resident.dimension());
            ServerLevel level = dimension == null ? null : level(server, dimension);
            if (level == null || called >= RESIDENTS_PER_PASS || now - CALLED.getOrDefault(entry.getKey(), -RESIDENT_RETRY_TICKS * 2L) < RESIDENT_RETRY_TICKS || level.getEntity(entry.getKey()) != null) {
                continue;
            }
            Routine.Moment moment = resident.routine().at(Routine.minuteOf(level.getDayTime()));
            MissionPlace place = moment == null || !moment.kind().usesPlace() ? null : MissionStorage.get(server).place(moment.placeId());
            if (place == null || !place.dimension().equals(resident.dimension())
                    || level.getNearestPlayer(place.x(), place.y(), place.z(), RESIDENT_PLAYER_DISTANCE, false) == null) {
                continue;
            }
            CALLED.put(entry.getKey(), now);
            called++;
            ChunkPos chunk = new ChunkPos(resident.pos());
            level.getChunkSource().addRegionTicket(RESIDENT, chunk, 2, chunk);
        }
    }

    private static ServerLevel level(MinecraftServer server, ResourceLocation dimension) {
        for (ServerLevel level : server.getAllLevels()) {
            if (level.dimension().location().equals(dimension)) {
                return level;
            }
        }
        return null;
    }

    /** Lo que ve una charla: las relaciones guardadas y el tiempo que hace donde ocurre. */
    private record World(LifeStorage storage, CnpcEntity where) implements ChatWorld {
        @Override
        public Relation relation(UUID one, UUID other) {
            return storage.edit(one, other);
        }

        @Override
        public Sky sky() {
            BlockPos pos = where.blockPosition();
            Biome biome = where.level().getBiome(pos).value();
            boolean snows = biome.coldEnoughToSnow(pos);
            if (where.level().isRaining() && (biome.hasPrecipitation() || snows)) {
                return snows ? Sky.SNOW : where.level().isThundering() ? Sky.STORM : Sky.RAIN;
            }
            int hour = minute() / 60;
            return hour >= 20 || hour < 5 ? Sky.NIGHT : biome.getBaseTemperature() >= 1.5F ? Sky.HOT : Sky.CLEAR;
        }

        @Override
        public int minute() {
            return Routine.minuteOf(where.level().getDayTime());
        }

        @Override
        public long day() {
            return today(where);
        }

        @Override
        public List<Acquaintance> acquaintances(UUID npc, Collection<UUID> except) {
            return storage.known(npc).stream().filter(other -> !except.contains(other) && !storage.nameOf(other).isBlank())
                    .map(other -> new Acquaintance(other, storage.nameOf(other))).toList();
        }

        @Override
        public UUID partnerOf(UUID npc) {
            return storage.loveOf(npc, true);
        }

        @Override
        public Acquaintance loveOf(UUID npc) {
            UUID love = storage.loveOf(npc, false);
            return love == null || storage.nameOf(love).isBlank() ? null : new Acquaintance(love, storage.nameOf(love));
        }

        @Override
        public Rumor rumorFor(UUID speaker, Collection<UUID> except) {
            List<UUID[]> pairs = storage.gossipAmong(acquaintances(speaker, except).stream().map(Acquaintance::id).toList());
            if (pairs.isEmpty()) {
                return null;
            }
            UUID[] pair = pairs.get(RANDOM.nextInt(pairs.size()));
            return new Rumor(new Acquaintance(pair[0], storage.nameOf(pair[0])), new Acquaintance(pair[1], storage.nameOf(pair[1])),
                    storage.relation(pair[0], pair[1]).level().isLove());
        }

        @Override
        public LifeNews newsFor(UUID speaker, UUID listener) {
            return LifeDirector.newsFor(storage, day(), speaker, listener);
        }
    }
}

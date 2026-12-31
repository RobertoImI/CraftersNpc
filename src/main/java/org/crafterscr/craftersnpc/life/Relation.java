package org.crafterscr.craftersnpc.life;

import net.minecraft.nbt.CompoundTag;

/** Cómo se llevan dos NPCs. Es la misma para los dos. */
public final class Relation {
    public static final int MAX_SCORE = 100;

    public enum Level {
        STRANGER("No se conocen"), RIVAL("Rivales"), DISLIKE("Se caen mal"), KNOWN("Conocidos"), FRIEND("Amigos"), BEST_FRIEND("Mejores amigos"), FAMILY("Familia"), IN_LOVE("Se gustan"), COUPLE("Pareja");

        private final String displayName;

        Level(String displayName) {
            this.displayName = displayName;
        }

        public String displayName() {
            return displayName;
        }

        public boolean isGood() {
            return this == FRIEND || this == BEST_FRIEND || this == FAMILY || isLove();
        }

        public boolean isLove() {
            return this == IN_LOVE || this == COUPLE;
        }

        public boolean isBad() {
            return this == RIVAL || this == DISLIKE;
        }
    }

    private static final int RIVAL = -40;
    private static final int DISLIKE = -12;
    private static final int FRIEND = 25;
    private static final int BEST_FRIEND = 70;
    private static final int IN_LOVE = 15;
    /** Con menos amistad que esto, la pareja se rompe. */
    private static final int COUPLE = 15;

    private int score;
    private boolean met;
    private boolean family;
    /** Cuánto se gustan, de 0 a 100. */
    private int love;
    private boolean couple;
    /** Uno coqueteó y el otro dijo que no: no se insiste más. */
    private boolean turnedDown;
    private long lastChat = Long.MIN_VALUE;
    private long lastGreetingDay = -1L;
    private long lastOutingDay = -1L;

    public int score() {
        return score;
    }

    /** Si ya se presentaron. */
    public boolean hasMet() {
        return met;
    }

    void meet() {
        met = true;
    }

    /** Momento de la última charla, en ticks del mundo; Long.MIN_VALUE si nunca hablaron. */
    long lastChat() {
        return lastChat;
    }

    void chatted(long gameTime) {
        lastChat = gameTime;
    }

    /** Devuelve true solo la primera vez que se saludan ese día. */
    /** Salen a pasear como mucho una vez al día. */
    boolean wentOutOn(long day) {
        return lastOutingDay == day;
    }

    void goOutOn(long day) {
        lastOutingDay = day;
    }

    boolean greetOn(long day) {
        boolean first = lastGreetingDay != day;
        lastGreetingDay = day;
        return first;
    }

    /** Cuanto más fuerte es la amistad o la rivalidad, más cuesta que siga creciendo. */
    void change(int amount) {
        boolean stronger = Integer.signum(amount) == Integer.signum(score);
        int resistance = !stronger ? 1 : Math.abs(score) >= BEST_FRIEND ? 3 : Math.abs(score) >= FRIEND ? 2 : 1;
        int applied = Integer.signum(amount) * ((Math.abs(amount) + resistance - 1) / resistance);
        score = Math.max(-MAX_SCORE, Math.min(MAX_SCORE, score + applied));
    }

    void limit(int min, int max) {
        score = Math.max(min, Math.min(max, score));
    }

    int love() {
        return love;
    }

    void addLove(int amount) {
        love = Math.max(0, Math.min(100, love + amount));
    }

    boolean isCouple() {
        return couple && score >= COUPLE;
    }

    void becomeCouple() {
        couple = true;
        love = 100;
    }

    boolean wasTurnedDown() {
        return turnedDown;
    }

    void turnDown() {
        turnedDown = true;
        love = 0;
    }

    /** Uno de los dos ya no participa en romances: quedan como amigos. */
    boolean clearLove() {
        boolean changed = love > 0 || couple;
        love = 0;
        couple = false;
        return changed;
    }

    public Level level() {
        if (!met) {
            return Level.STRANGER;
        }
        if (score <= RIVAL) {
            return Level.RIVAL;
        }
        if (score <= DISLIKE) {
            return Level.DISLIKE;
        }
        if (family) {
            return Level.FAMILY;
        }
        if (score < COUPLE) {
            /* Si la amistad se enfría tanto, también se acaba lo demás. */
            clearLove();
        }
        if (couple || love >= IN_LOVE) {
            return couple ? Level.COUPLE : Level.IN_LOVE;
        }
        return score >= BEST_FRIEND ? Level.BEST_FRIEND : score >= FRIEND ? Level.FRIEND : Level.KNOWN;
    }

    /** Lo pone a mano quien edita. Después sigue cambiando sola con las charlas. */
    public void set(Level level) {
        met = level != Level.STRANGER;
        family = level == Level.FAMILY;
        turnedDown = false;
        couple = level == Level.COUPLE;
        love = level == Level.COUPLE ? 100 : level == Level.IN_LOVE ? 25 : 0;
        score = switch (level) {
            case STRANGER, KNOWN -> 0;
            case RIVAL -> -60;
            case DISLIKE -> -25;
            case FRIEND -> 40;
            case IN_LOVE -> 60;
            case BEST_FRIEND, FAMILY, COUPLE -> 80;
        };
    }

    CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putInt("Score", score);
        tag.putBoolean("Met", met);
        tag.putBoolean("Family", family);
        tag.putInt("Love", love);
        tag.putBoolean("Couple", couple);
        tag.putBoolean("TurnedDown", turnedDown);
        tag.putLong("LastChat", lastChat);
        tag.putLong("GreetingDay", lastGreetingDay);
        tag.putLong("OutingDay", lastOutingDay);
        return tag;
    }

    static Relation load(CompoundTag tag) {
        Relation relation = new Relation();
        relation.score = Math.max(-MAX_SCORE, Math.min(MAX_SCORE, tag.getInt("Score")));
        relation.met = tag.getBoolean("Met");
        relation.family = tag.getBoolean("Family");
        relation.addLove(tag.getInt("Love"));
        relation.couple = tag.getBoolean("Couple");
        relation.turnedDown = tag.getBoolean("TurnedDown");
        relation.lastChat = tag.contains("LastChat") ? tag.getLong("LastChat") : Long.MIN_VALUE;
        relation.lastGreetingDay = tag.getLong("GreetingDay");
        relation.lastOutingDay = tag.contains("OutingDay") ? tag.getLong("OutingDay") : -1L;
        return relation;
    }
}

package org.crafterscr.craftersnpc.gift;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.util.RandomSource;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Frases del NPC para cada momento de la amistad. */
public class NpcGiftMessages {
    public static final String LOVED = "favorite";
    public static final String LIKED = "liked";
    public static final String NEUTRAL = "unknown";
    public static final String DISLIKED = "disliked";
    public static final String DAILY_LIMIT = "cooldown";
    public static final String REWARD = "reward";
    public static final String LEVEL_UP = "levelup";
    private static final String TALK_PREFIX = "talk";

    public static final int MAX_PHRASES = 64;
    public static final int MAX_PHRASE_LENGTH = 256;

    public static final List<String> TYPES = List.of(LOVED, LIKED, NEUTRAL, DISLIKED, DAILY_LIMIT, REWARD, LEVEL_UP,
            talkType(1), talkType(2), talkType(3));

    /** Tipo de versiones anteriores: era la respuesta habitual a un regalo aceptado sin premio. */
    private static final String LEGACY_NO_REWARD = "noReward";

    private static final Map<String, String> DEFAULTS = Map.of(
            LOVED, "¡Wow! ¡Esto me encanta!",
            LIKED, "¡Muchas gracias! Esto me gusta mucho.",
            NEUTRAL, "Ah, gracias por el detalle.",
            DISLIKED, "Eh... esto no me gusta nada.",
            DAILY_LIMIT, "Ya recibí suficientes regalos hoy. ¡Vuelve mañana!",
            REWARD, "Toma, quiero darte esto a cambio.",
            LEVEL_UP, "¡Cada vez me caes mejor!"
    );
    private final Map<String, List<String>> messages = new HashMap<>();

    /** Frases de conversación que se desbloquean al llegar a un nivel de amistad (1 a 3). */
    public static String talkType(int level) {
        return TALK_PREFIX + level;
    }

    public static boolean isValidType(String type) {
        return TYPES.contains(type);
    }

    /** Frase que se usa si no hay ninguna configurada, o vacío si en ese caso no dice nada. */
    public static String defaultFor(String type) {
        return DEFAULTS.getOrDefault(type, "");
    }

    public List<String> get(String type) {
        return List.copyOf(messages.getOrDefault(type, List.of()));
    }

    public int count(String type) {
        return messages.getOrDefault(type, List.of()).size();
    }

    public boolean add(String type, String text) {
        String clean = clean(text);
        if (!isValidType(type) || clean.isEmpty() || count(type) >= MAX_PHRASES) {
            return false;
        }
        messages.computeIfAbsent(type, key -> new ArrayList<>()).add(clean);
        return true;
    }

    public boolean set(String type, int index, String text) {
        List<String> list = messages.get(type);
        String clean = clean(text);
        if (list == null || index < 0 || index >= list.size() || clean.isEmpty()) {
            return false;
        }
        list.set(index, clean);
        return true;
    }

    public boolean remove(String type, int oneBasedIndex) {
        List<String> list = messages.get(type);
        if (list == null || oneBasedIndex < 1 || oneBasedIndex > list.size()) {
            return false;
        }
        list.remove(oneBasedIndex - 1);
        return true;
    }

    public void clear(String type) {
        messages.remove(type);
    }

    public Optional<String> randomOptional(String type, RandomSource random) {
        List<String> list = messages.get(type);
        return list == null || list.isEmpty() ? Optional.empty() : Optional.of(list.get(random.nextInt(list.size())));
    }

    public String random(String type, RandomSource random) {
        return randomOptional(type, random).orElse(defaultFor(type));
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        for (String type : TYPES) {
            ListTag list = new ListTag();
            for (String message : messages.getOrDefault(type, List.of())) {
                list.add(StringTag.valueOf(message));
            }
            if (!list.isEmpty()) {
                tag.put(type, list);
            }
        }
        return tag;
    }

    public static NpcGiftMessages load(CompoundTag tag) {
        NpcGiftMessages result = new NpcGiftMessages();
        for (String type : TYPES) {
            result.read(tag, type, type);
        }
        result.read(tag, LEGACY_NO_REWARD, LIKED);
        return result;
    }

    private void read(CompoundTag tag, String key, String type) {
        for (Tag value : tag.getList(key, Tag.TAG_STRING)) {
            add(type, value.getAsString());
        }
    }

    private static String clean(String text) {
        String clean = text == null ? "" : text.strip();
        return clean.length() > MAX_PHRASE_LENGTH ? clean.substring(0, MAX_PHRASE_LENGTH) : clean;
    }
}

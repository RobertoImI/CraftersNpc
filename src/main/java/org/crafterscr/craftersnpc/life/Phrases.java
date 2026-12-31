package org.crafterscr.craftersnpc.life;

import org.crafterscr.craftersnpc.CraftersNpc;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.GsonBuilder;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Piezas con las que se arman las charlas. Las del mod vienen en charlas.json dentro del jar;
 * cada servidor puede añadir las suyas en craftersnpc/charlas.json.
 */
public final class Phrases {
    private static final String RESOURCE = "/craftersnpc/charlas.json";
    private static final int MAX_LENGTH = 120;
    private static final int MAX_DEPTH = 6;
    /** Los grupos que empiezan así son notas para quien edita el archivo. */
    private static final String NOTE = "_";

    private final Map<String, List<Phrase>> groups = new TreeMap<>();

    /** Solo las del mod. */
    public static Phrases builtIn() {
        Phrases phrases = new Phrases();
        try (InputStream stream = Phrases.class.getResourceAsStream(RESOURCE)) {
            if (stream != null) {
                phrases.add(new InputStreamReader(stream, StandardCharsets.UTF_8));
            }
        } catch (IOException | RuntimeException exception) {
            CraftersNpc.LOGGER.error("No se pudieron leer las charlas del mod.", exception);
        }
        return phrases;
    }

    /** Las del mod más las del servidor. Si no hay archivo, crea uno con los grupos vacíos para rellenar. */
    public static Phrases load(Path file) {
        Phrases phrases = builtIn();
        try {
            if (Files.isRegularFile(file)) {
                try (Reader reader = Files.newBufferedReader(file)) {
                    phrases.add(reader);
                }
            } else {
                JsonObject template = new JsonObject();
                JsonArray help = new JsonArray();
                help.add("Añade tus frases en cada grupo. Puede ser un texto, o una frase con sus respuestas:");
                help.add("{\"di\": \"¿Viste el eclipse?\", \"si\": [\"No, ¿cuándo fue?\", \"Sí, fue precioso.\"]}");
                help.add("Después usa /cnpc life reload. Marcas: {yo} {tu} {oficio} {persona} {otro} {jugador} {plan} {gusto} {tema}");
                template.add(NOTE + "ayuda", help);
                phrases.groups.keySet().forEach(group -> template.add(group, new JsonArray()));
                Files.createDirectories(file.getParent());
                Files.writeString(file, new GsonBuilder().setPrettyPrinting().create().toJson(template));
            }
        } catch (IOException | RuntimeException exception) {
            CraftersNpc.LOGGER.warn("No se pudieron leer las charlas de {}: {}", file, exception.getMessage());
        }
        return phrases;
    }

    private void add(Reader reader) {
        for (Map.Entry<String, JsonElement> entry : JsonParser.parseReader(reader).getAsJsonObject().entrySet()) {
            if (!entry.getKey().startsWith(NOTE)) {
                groups.computeIfAbsent(entry.getKey(), ignored -> new ArrayList<>()).addAll(read(entry.getValue(), 0));
            }
        }
    }

    /** Cada elemento es un texto, o {"di": texto, "tono": tono, "si": [respuestas]}. */
    private static List<Phrase> read(JsonElement json, int depth) {
        List<Phrase> phrases = new ArrayList<>();
        for (JsonElement element : json.getAsJsonArray()) {
            JsonObject object = element.isJsonObject() ? element.getAsJsonObject() : null;
            String text = (object == null ? element : object.get("di")).getAsString().replaceAll("\\p{Cc}", "");
            if (text.isBlank() || text.length() > MAX_LENGTH) {
                continue;
            }
            Phrase.Tone tone = Phrase.Tone.byId(object != null && object.has("tono") ? object.get("tono").getAsString() : "");
            phrases.add(new Phrase(text, tone, object != null && object.has("si") && depth < MAX_DEPTH ? List.copyOf(read(object.get("si"), depth + 1)) : List.of()));
        }
        return phrases;
    }

    List<Phrase> group(String name) {
        return groups.getOrDefault(name, List.of());
    }

    public int size() {
        return groups.values().stream().flatMap(List::stream).mapToInt(Phrase::count).sum();
    }
}

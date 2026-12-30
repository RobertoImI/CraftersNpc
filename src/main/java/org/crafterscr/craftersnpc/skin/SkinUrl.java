package org.crafterscr.craftersnpc.skin;

import java.net.URI;

/** Validación de URL de skin, compartida por el comando y la pantalla de edición. */
public final class SkinUrl {
    public static final int MAX_LENGTH = 2048;

    private SkinUrl() {
    }

    /**
     * Devuelve la URL lista para guardar. Acepta que venga entre comillas, como se escribe en el comando.
     *
     * @throws IllegalArgumentException con un mensaje para el usuario si no es válido
     */
    public static String validate(String value) {
        String url = value.strip();
        if (url.length() >= 2 && url.startsWith("\"") && url.endsWith("\"")) {
            url = url.substring(1, url.length() - 1).strip();
        }
        if (url.isEmpty()) {
            throw new IllegalArgumentException("Falta la URL de la skin.");
        }
        if (url.length() > MAX_LENGTH) {
            throw new IllegalArgumentException("La URL de la skin es demasiado larga (máximo " + MAX_LENGTH + " caracteres).");
        }
        URI uri;
        try {
            uri = URI.create(url);
        } catch (IllegalArgumentException exception) {
            throw new IllegalArgumentException("La URL de la skin no es válida.");
        }
        if (!("https".equalsIgnoreCase(uri.getScheme()) || "http".equalsIgnoreCase(uri.getScheme())) || uri.getHost() == null) {
            throw new IllegalArgumentException("La skin debe usar una URL http o https absoluta.");
        }
        String ascii = uri.toASCIIString();
        if (ascii.length() > MAX_LENGTH) {
            throw new IllegalArgumentException("La URL de la skin es demasiado larga (máximo " + MAX_LENGTH + " caracteres).");
        }
        return ascii;
    }
}

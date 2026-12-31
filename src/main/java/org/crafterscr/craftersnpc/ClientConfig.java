package org.crafterscr.craftersnpc;

import net.neoforged.neoforge.common.ModConfigSpec;

/** Preferencias de cada jugador (config/craftersnpc-client.toml). Se cambian desde el diario. */
public final class ClientConfig {
    private static final ModConfigSpec.Builder BUILDER = new ModConfigSpec.Builder();

    public static final ModConfigSpec.BooleanValue HUD_VISIBLE = BUILDER
        .comment("Si se ven las misiones fijadas en la pantalla.")
        .define("missionHudVisible", true);

    public static final ModConfigSpec.DoubleValue HUD_X = BUILDER
        .comment("Posición de las misiones fijadas, de 0 a 1. Es más cómodo moverlas desde el diario.")
        .defineInRange("missionHudX", 0.99D, 0.0D, 1.0D);

    public static final ModConfigSpec.DoubleValue HUD_Y = BUILDER
        .defineInRange("missionHudY", 0.25D, 0.0D, 1.0D);

    public static final ModConfigSpec.BooleanValue HUD_RIGHT = BUILDER
        .comment("true: el texto se alinea a la derecha y crece hacia la izquierda.")
        .define("missionHudAlignRight", true);

    public static final ModConfigSpec.BooleanValue HUD_BOTTOM = BUILDER
        .comment("true: crece hacia arriba, para cuando está en la parte baja.")
        .define("missionHudAlignBottom", false);

    public static final ModConfigSpec.DoubleValue HUD_SCALE = BUILDER
        .comment("Tamaño del texto.")
        .defineInRange("missionHudScale", 1.0D, 0.5D, 2.0D);

    static final ModConfigSpec SPEC = BUILDER.build();

    private ClientConfig() {
    }

    public static void save() {
        SPEC.save();
    }
}

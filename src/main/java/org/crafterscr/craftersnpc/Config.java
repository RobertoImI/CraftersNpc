package org.crafterscr.craftersnpc;

import net.neoforged.neoforge.common.ModConfigSpec;

/**
 * Configuración general (config/craftersnpc-common.toml).
 *
 * <p>Los valores por defecto conservan el comportamiento que tenía el mod
 * antes de que este archivo se registrara. Un límite en 0 significa "sin límite".</p>
 */
public final class Config {
    private static final ModConfigSpec.Builder BUILDER = new ModConfigSpec.Builder();

    private static final ModConfigSpec.BooleanValue DEFAULT_DAMAGE_ALLOWED = BUILDER
        .comment("Si los NPCs reciben daño en mundos donde nunca se usó '/cnpc npc damage on|off'.",
                "Ese comando siempre tiene prioridad sobre este valor.")
        .define("defaultDamageAllowed", true);

    private static final ModConfigSpec.IntValue MAX_NPCS_PER_WORLD = BUILDER
        .comment("Máximo de NPCs en todo el mundo, sumando dimensiones. 0 = sin límite.",
                "Solo impide crear, copiar o importar NPCs nuevos; nunca elimina los existentes.")
        .defineInRange("maxNpcsPerWorld", 0, 0, 10_000);

    private static final ModConfigSpec.IntValue MAX_NPCS_PER_CHUNK = BUILDER
        .comment("Máximo de NPCs por chunk al crear, copiar o importar. 0 = sin límite.")
        .defineInRange("maxNpcsPerChunk", 0, 0, 256);

    private static final ModConfigSpec.IntValue MAX_ROUTES_PER_WORLD = BUILDER
        .comment("Máximo de rutas guardadas por mundo. 0 = sin límite. Editar una ruta existente siempre se permite.")
        .defineInRange("maxRoutesPerWorld", 0, 0, 10_000);

    private static final ModConfigSpec.IntValue MAX_ROUTE_POINTS = BUILDER
        .comment("Máximo de puntos por ruta. 0 = sin límite.")
        .defineInRange("maxRoutePoints", 0, 0, 1_024);

    private static final ModConfigSpec.IntValue MAX_ACTIVE_MISSIONS = BUILDER
        .comment("Máximo de misiones que un jugador puede tener en curso a la vez. 0 = sin límite.")
        .defineInRange("maxActiveMissions", 10, 0, 1_000);

    private static final ModConfigSpec.IntValue NPC_CHAT_FREQUENCY = BUILDER
        .comment("Cada cuánto conversan entre sí los NPCs que lo tienen activado, en porcentaje.",
                "100 = normal, 200 = el doble, 0 = nunca.")
        .defineInRange("npcChatFrequency", 100, 0, 500);

    private static final ModConfigSpec.BooleanValue NPC_CATCH_UP = BUILDER
        .comment("Si un NPC con rutina puede aparecer cerca de su lugar cuando está lejos y ningún jugador lo ve.",
                "Con false siempre camina, y no estará en su lugar si la zona donde se quedó no está cargada.")
        .define("npcCatchUp", true);

    static final ModConfigSpec SPEC = BUILDER.build();

    private Config() {
    }

    public static boolean defaultDamageAllowed() {
        return DEFAULT_DAMAGE_ALLOWED.get();
    }

    public static int maxNpcsPerWorld() {
        return MAX_NPCS_PER_WORLD.get();
    }

    public static int maxNpcsPerChunk() {
        return MAX_NPCS_PER_CHUNK.get();
    }

    public static int maxRoutesPerWorld() {
        return MAX_ROUTES_PER_WORLD.get();
    }

    public static int maxRoutePoints() {
        return MAX_ROUTE_POINTS.get();
    }

    public static int maxActiveMissions() {
        return MAX_ACTIVE_MISSIONS.get();
    }

    public static int npcChatFrequency() {
        return NPC_CHAT_FREQUENCY.get();
    }

    public static boolean npcCatchUp() {
        return NPC_CATCH_UP.get();
    }

    /** Indica si una cantidad supera un límite, teniendo en cuenta que 0 lo desactiva. */
    public static boolean exceeds(int amount, int limit) {
        return limit > 0 && amount > limit;
    }
}

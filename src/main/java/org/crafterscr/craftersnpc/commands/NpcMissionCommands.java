package org.crafterscr.craftersnpc.commands;

import org.crafterscr.craftersnpc.mission.Mission;
import org.crafterscr.craftersnpc.mission.MissionScreens;
import org.crafterscr.craftersnpc.mission.MissionService;
import org.crafterscr.craftersnpc.mission.MissionStorage;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

import java.util.List;
import java.util.concurrent.CompletableFuture;

/** Misiones: abrir el editor y reiniciar las de un jugador, por ejemplo para probarlas otra vez. */
final class NpcMissionCommands {
    private NpcMissionCommands() {
    }

    static LiteralArgumentBuilder<CommandSourceStack> register() {
        return Commands.literal("mission")
                .then(Commands.literal("gui").executes(context -> {
                    MissionScreens.openList(context.getSource().getPlayerOrException());
                    return 1;
                }))
                .then(Commands.literal("reset").then(Commands.argument("player", EntityArgument.player())
                        .then(Commands.literal("all").executes(context -> reset(context, 0)))
                        .then(Commands.argument("mission", IntegerArgumentType.integer(1)).suggests(NpcMissionCommands::suggestMissions)
                                .executes(context -> reset(context, IntegerArgumentType.getInteger(context, "mission"))))));
    }

    private static CompletableFuture<Suggestions> suggestMissions(CommandContext<CommandSourceStack> context, SuggestionsBuilder builder) {
        for (Mission mission : MissionStorage.get(context.getSource().getServer()).missions()) {
            builder.suggest(mission.id(), Component.literal(mission.name()));
        }
        return builder.buildFuture();
    }

    private static int reset(CommandContext<CommandSourceStack> context, int missionId) throws CommandSyntaxException {
        ServerPlayer player = EntityArgument.getPlayer(context, "player");
        List<Integer> ids = missionId != 0 ? List.of(missionId)
                : MissionStorage.get(context.getSource().getServer()).missions().stream().map(Mission::id).toList();
        int changed = (int) ids.stream().filter(id -> MissionService.reset(player, id)).count();
        String name = player.getGameProfile().getName();
        context.getSource().sendSuccess(() -> Component.literal(changed == 0 ? name + " no tenía avance en eso."
                : "Misiones reiniciadas para " + name + ": " + changed), true);
        return changed;
    }
}

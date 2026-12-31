package org.crafterscr.craftersnpc.commands;

import org.crafterscr.craftersnpc.entity.CnpcEntity;
import org.crafterscr.craftersnpc.entity.NpcRegistry;
import org.crafterscr.craftersnpc.life.LifeDirector;
import org.crafterscr.craftersnpc.life.LifeScreens;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.DynamicCommandExceptionType;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;

/** Rutina, carácter y relaciones de un NPC, y las frases de las charlas. */
final class NpcLifeCommands {
    private static final DynamicCommandExceptionType NO_NPC = new DynamicCommandExceptionType(id -> Component.literal("NPC no encontrado: " + id));

    private NpcLifeCommands() {
    }

    static LiteralArgumentBuilder<CommandSourceStack> register() {
        return Commands.literal("life")
                .then(Commands.literal("gui")
                        .executes(context -> open(context, CnpcCommandUtils.requireLookedNpc(context)))
                        .then(npcArg("npcId").executes(context -> open(context, npc(context, "npcId")))))
                .then(Commands.literal("talk").then(npcArg("npcId").then(npcArg("other").executes(context -> talk(context, null))
                        .then(npcArg("guest").executes(context -> talk(context, npc(context, "guest")))))))
                .then(Commands.literal("walk").then(npcArg("npcId").then(npcArg("other").executes(NpcLifeCommands::walk))))
                .then(Commands.literal("reload").executes(context -> {
                    int phrases = LifeDirector.reload(context.getSource().getServer());
                    context.getSource().sendSuccess(() -> Component.literal("Frases para las charlas: " + phrases + ". Añade las tuyas en craftersnpc/charlas.json."), true);
                    return phrases;
                }));
    }

    private static RequiredArgumentBuilder<CommandSourceStack, String> npcArg(String name) {
        return Commands.argument(name, StringArgumentType.word()).suggests(CnpcCommandSuggestions::suggestNpcIds);
    }

    private static CnpcEntity npc(CommandContext<CommandSourceStack> context, String argument) throws CommandSyntaxException {
        String npcId = StringArgumentType.getString(context, argument);
        return NpcRegistry.findById(context.getSource().getServer(), npcId).orElseThrow(() -> NO_NPC.create(npcId));
    }

    private static int talk(CommandContext<CommandSourceStack> context, CnpcEntity guest) throws CommandSyntaxException {
        CnpcEntity npc = npc(context, "npcId");
        CnpcEntity other = npc(context, "other");
        String problem = LifeDirector.talkNow(npc, other, guest);
        if (!problem.isEmpty()) {
            context.getSource().sendFailure(Component.literal(problem));
            return 0;
        }
        context.getSource().sendSuccess(() -> Component.literal(npc.getNpcId() + " y " + other.getNpcId() + " van a conversar" + (guest == null ? "." : ", y " + guest.getNpcId() + " se les unirá.")), false);
        return 1;
    }

    private static int walk(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        CnpcEntity npc = npc(context, "npcId");
        CnpcEntity other = npc(context, "other");
        String problem = LifeDirector.walkNow(npc, other);
        if (!problem.isEmpty()) {
            context.getSource().sendFailure(Component.literal(problem));
            return 0;
        }
        context.getSource().sendSuccess(() -> Component.literal(npc.getNpcId() + " y " + other.getNpcId() + " salen a pasear."), false);
        return 1;
    }

    private static int open(CommandContext<CommandSourceStack> context, CnpcEntity npc) throws CommandSyntaxException {
        LifeScreens.open(context.getSource().getPlayerOrException(), npc);
        return 1;
    }
}

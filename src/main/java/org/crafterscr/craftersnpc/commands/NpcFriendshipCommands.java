package org.crafterscr.craftersnpc.commands;

import org.crafterscr.craftersnpc.entity.CnpcEntity;
import org.crafterscr.craftersnpc.entity.NpcPlayerMemory;
import org.crafterscr.craftersnpc.entity.NpcRegistry;
import org.crafterscr.craftersnpc.friendship.FriendshipService;
import org.crafterscr.craftersnpc.gift.NpcGiftData;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.DynamicCommandExceptionType;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.CompletableFuture;

/** Consulta y ajuste de la amistad de un jugador con un NPC. */
final class NpcFriendshipCommands {
    private static final DynamicCommandExceptionType NO_NPC = new DynamicCommandExceptionType(id -> Component.literal("NPC no encontrado: " + id));
    private static final DynamicCommandExceptionType NO_PLAYER = new DynamicCommandExceptionType(name -> Component.literal("Ese NPC no recuerda a " + name + " y el jugador no está conectado."));

    private NpcFriendshipCommands() {
    }

    static LiteralArgumentBuilder<CommandSourceStack> register() {
        return Commands.literal("friendship")
                .then(Commands.literal("list").then(npcArg().executes(NpcFriendshipCommands::list)))
                .then(Commands.literal("get").then(npcArg().then(playerArg().executes(NpcFriendshipCommands::get))))
                .then(Commands.literal("set").then(npcArg().then(playerArg()
                        .then(Commands.argument("points", IntegerArgumentType.integer(0, NpcGiftData.MAX_THRESHOLD))
                                .executes(context -> change(context, false))))))
                .then(Commands.literal("add").then(npcArg().then(playerArg()
                        .then(Commands.argument("points", IntegerArgumentType.integer(-NpcGiftData.MAX_THRESHOLD, NpcGiftData.MAX_THRESHOLD))
                                .executes(context -> change(context, true))))))
                .then(Commands.literal("reset").then(npcArg().then(playerArg().executes(NpcFriendshipCommands::reset))));
    }

    private static RequiredArgumentBuilder<CommandSourceStack, String> npcArg() {
        return Commands.argument("npcId", StringArgumentType.word()).suggests(CnpcCommandSuggestions::suggestNpcIds);
    }

    private static RequiredArgumentBuilder<CommandSourceStack, String> playerArg() {
        return Commands.argument("player", StringArgumentType.word()).suggests(NpcFriendshipCommands::suggestPlayers);
    }

    private static CompletableFuture<Suggestions> suggestPlayers(CommandContext<CommandSourceStack> context, SuggestionsBuilder builder) {
        Set<String> names = new TreeSet<>(context.getSource().getOnlinePlayerNames());
        NpcRegistry.findById(context.getSource().getServer(), StringArgumentType.getString(context, "npcId"))
                .ifPresent(npc -> npc.social().memories().forEach(memory -> names.add(memory.lastKnownName())));
        return SharedSuggestionProvider.suggest(names, builder);
    }

    private static CnpcEntity npc(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        String npcId = StringArgumentType.getString(context, "npcId");
        return NpcRegistry.findById(context.getSource().getServer(), npcId).orElseThrow(() -> NO_NPC.create(npcId));
    }

    private static NpcPlayerMemory memory(CommandContext<CommandSourceStack> context, CnpcEntity npc) throws CommandSyntaxException {
        String name = StringArgumentType.getString(context, "player");
        ServerPlayer online = context.getSource().getServer().getPlayerList().getPlayerByName(name);
        if (online != null) {
            return npc.social().getOrCreatePlayerMemory(online);
        }
        return npc.social().findPlayerMemory(name).orElseThrow(() -> NO_PLAYER.create(name));
    }

    private static int list(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        CnpcEntity npc = npc(context);
        List<NpcPlayerMemory> memories = npc.social().memories();
        if (memories.isEmpty()) {
            context.getSource().sendSuccess(() -> Component.literal(npc.getNpcId() + " todavía no recuerda a nadie."), false);
            return 0;
        }
        for (NpcPlayerMemory memory : memories.subList(0, Math.min(20, memories.size()))) {
            context.getSource().sendSuccess(() -> Component.literal(describe(npc, memory)), false);
        }
        return memories.size();
    }

    private static int get(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        CnpcEntity npc = npc(context);
        NpcPlayerMemory memory = memory(context, npc);
        context.getSource().sendSuccess(() -> Component.literal(describe(npc, memory)
                + ". Regalos: " + memory.giftCount() + ", charlas y regalos: " + memory.interactionCount() + ", golpes: " + memory.hitCount()), false);
        return memory.friendshipPoints();
    }

    private static int change(CommandContext<CommandSourceStack> context, boolean relative) throws CommandSyntaxException {
        CnpcEntity npc = npc(context);
        NpcPlayerMemory memory = memory(context, npc);
        int points = IntegerArgumentType.getInteger(context, "points");
        memory.setFriendshipPoints(relative ? memory.friendshipPoints() + points : points, npc.getGiftData().maxPoints());
        context.getSource().sendSuccess(() -> Component.literal(describe(npc, memory)), true);
        return 1;
    }

    /** Borra todo lo que recuerda del jugador, incluidos los premios ya entregados. */
    private static int reset(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        CnpcEntity npc = npc(context);
        NpcPlayerMemory memory = memory(context, npc);
        npc.social().forget(memory.playerUuid());
        context.getSource().sendSuccess(() -> Component.literal(npc.getNpcId() + " olvidó a " + memory.lastKnownName() + ". Podrá volver a ganar los premios de nivel."), true);
        return 1;
    }

    private static String describe(CnpcEntity npc, NpcPlayerMemory memory) {
        return memory.lastKnownName() + " con " + FriendshipService.statusText(npc.getNpcId(), npc.getGiftData(), memory.friendshipPoints(), 0);
    }
}

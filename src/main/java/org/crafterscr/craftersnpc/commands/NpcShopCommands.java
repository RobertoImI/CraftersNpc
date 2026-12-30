package org.crafterscr.craftersnpc.commands;

import org.crafterscr.craftersnpc.entity.CnpcEntity;
import org.crafterscr.craftersnpc.entity.NpcRegistry;
import org.crafterscr.craftersnpc.network.OpenNpcShopEditorPayload;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.DynamicCommandExceptionType;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;

/** Tienda de un NPC: abrir el editor, abrirla, cerrarla y reponer existencias. */
final class NpcShopCommands {
    private static final DynamicCommandExceptionType NO_NPC = new DynamicCommandExceptionType(id -> Component.literal("NPC no encontrado: " + id));

    private NpcShopCommands() {
    }

    static LiteralArgumentBuilder<CommandSourceStack> register() {
        return Commands.literal("shop")
                .then(Commands.literal("gui").then(npcArg().executes(NpcShopCommands::openEditor)))
                .then(Commands.literal("enable").then(npcArg().executes(context -> setEnabled(context, true))))
                .then(Commands.literal("disable").then(npcArg().executes(context -> setEnabled(context, false))))
                .then(Commands.literal("restock").then(npcArg().executes(NpcShopCommands::restock)));
    }

    private static RequiredArgumentBuilder<CommandSourceStack, String> npcArg() {
        return Commands.argument("npcId", StringArgumentType.word()).suggests(CnpcCommandSuggestions::suggestNpcIds);
    }

    private static CnpcEntity npc(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        String npcId = StringArgumentType.getString(context, "npcId");
        return NpcRegistry.findById(context.getSource().getServer(), npcId).orElseThrow(() -> NO_NPC.create(npcId));
    }

    private static int openEditor(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        ServerPlayer player = context.getSource().getPlayerOrException();
        CnpcEntity npc = npc(context);
        String name = npc.getNpcName().isBlank() ? npc.getNpcId() : npc.getNpcName();
        PacketDistributor.sendToPlayer(player, new OpenNpcShopEditorPayload(npc.getId(), name,
                npc.getShop().saveForEditor(npc.registryAccess(), System.currentTimeMillis())));
        return 1;
    }

    private static int setEnabled(CommandContext<CommandSourceStack> context, boolean enabled) throws CommandSyntaxException {
        CnpcEntity npc = npc(context);
        npc.getShop().setEnabled(enabled);
        if (enabled && !npc.getShop().isOpen()) {
            context.getSource().sendFailure(Component.literal("Activada, pero no tiene productos con precio. Añádelos con /cnpc shop gui " + npc.getNpcId()));
            return 0;
        }
        context.getSource().sendSuccess(() -> Component.literal("Tienda de " + npc.getNpcId() + (enabled ? " abierta." : " cerrada.")), true);
        return 1;
    }

    /** Rellena todas las existencias sin esperar el tiempo de recarga. */
    private static int restock(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        CnpcEntity npc = npc(context);
        npc.getShop().refillAll();
        context.getSource().sendSuccess(() -> Component.literal("Existencias de " + npc.getNpcId() + " rellenadas."), true);
        return 1;
    }
}

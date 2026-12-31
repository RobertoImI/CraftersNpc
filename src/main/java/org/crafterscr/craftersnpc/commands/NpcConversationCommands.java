package org.crafterscr.craftersnpc.commands;

import org.crafterscr.craftersnpc.entity.CnpcEntity;
import org.crafterscr.craftersnpc.entity.NpcRegistry;
import org.crafterscr.craftersnpc.mission.MissionScreens;
import org.crafterscr.craftersnpc.network.OpenNpcConversationEditorPayload;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.DynamicCommandExceptionType;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;

/** Conversaciones con decisiones: abrir el editor y activarlas o desactivarlas. */
final class NpcConversationCommands {
    private static final DynamicCommandExceptionType NO_NPC = new DynamicCommandExceptionType(id -> Component.literal("NPC no encontrado: " + id));

    private NpcConversationCommands() {
    }

    static LiteralArgumentBuilder<CommandSourceStack> register() {
        return Commands.literal("conversation")
                .then(Commands.literal("gui").then(npcArg().executes(NpcConversationCommands::openEditor)))
                .then(Commands.literal("enable").then(npcArg().executes(context -> setEnabled(context, true))))
                .then(Commands.literal("disable").then(npcArg().executes(context -> setEnabled(context, false))));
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
        CompoundTag data = npc.getConversation().save();
        data.put("Missions", MissionScreens.names(player.getServer()));
        PacketDistributor.sendToPlayer(player, new OpenNpcConversationEditorPayload(npc.getId(), name, data));
        return 1;
    }

    private static int setEnabled(CommandContext<CommandSourceStack> context, boolean enabled) throws CommandSyntaxException {
        CnpcEntity npc = npc(context);
        if (enabled && npc.getConversation().nodes().isEmpty()) {
            context.getSource().sendFailure(Component.literal("Ese NPC no tiene conversación. Créala con /cnpc conversation gui " + npc.getNpcId()));
            return 0;
        }
        npc.getConversation().setEnabled(enabled);
        context.getSource().sendSuccess(() -> Component.literal("Conversación de " + npc.getNpcId() + (enabled ? " activada." : " desactivada: usará sus frases normales.")), true);
        return 1;
    }
}

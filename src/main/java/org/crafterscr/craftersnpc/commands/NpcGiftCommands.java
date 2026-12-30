package org.crafterscr.craftersnpc.commands;

import com.mojang.brigadier.arguments.*;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.*;
import org.crafterscr.craftersnpc.entity.*;
import org.crafterscr.craftersnpc.gift.*;
import net.minecraft.commands.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import org.crafterscr.craftersnpc.network.OpenNpcGiftEditorPayload;

import java.util.*;

final class NpcGiftCommands {
    private static final SimpleCommandExceptionType BAD_ITEM = new SimpleCommandExceptionType(Component.literal("El ítem indicado no existe."));
    private static final DynamicCommandExceptionType NO_NPC = new DynamicCommandExceptionType(id -> Component.literal("No existe un NPC con id " + id + "."));
    private NpcGiftCommands() {}
    static LiteralArgumentBuilder<CommandSourceStack> register() {
        return Commands.literal("gift").requires(s -> s.hasPermission(2))
                .then(Commands.literal("enable").then(npcArg().executes(c -> enable(c,true))))
                .then(Commands.literal("disable").then(npcArg().executes(c -> enable(c,false))))
                .then(Commands.literal("info").then(npcArg().executes(NpcGiftCommands::info)))
                .then(taste("favorite", NpcGiftData.Reaction.LOVED)).then(taste("like", NpcGiftData.Reaction.LIKED)).then(taste("dislike", NpcGiftData.Reaction.DISLIKED))
                .then(Commands.literal("reward").then(Commands.literal("add").then(npcArg().then(itemArg().then(Commands.argument("min", IntegerArgumentType.integer(1)).then(Commands.argument("max", IntegerArgumentType.integer(1)).then(Commands.argument("weight", IntegerArgumentType.integer(1)).executes(NpcGiftCommands::rewardAdd)))))))
                        .then(Commands.literal("remove").then(npcArg().then(itemArg().executes(NpcGiftCommands::rewardRemove))))
                        .then(Commands.literal("list").then(npcArg().executes(NpcGiftCommands::rewardList)))
                        .then(Commands.literal("clear").then(npcArg().executes(NpcGiftCommands::rewardClear))))
                .then(Commands.literal("config")
                        .then(Commands.literal("rewardChance").then(npcArg().then(Commands.argument("value", DoubleArgumentType.doubleArg(0,100)).executes(c -> setChance(c, DoubleArgumentType.getDouble(c,"value")) ))))
                        .then(Commands.literal("giftsPerDay").then(npcArg().then(Commands.argument("amount", IntegerArgumentType.integer(0, 64)).executes(c -> setGiftsPerDay(c, IntegerArgumentType.getInteger(c,"amount")) ))))
                        .then(Commands.literal("consume").then(npcArg().then(Commands.argument("value", BoolArgumentType.bool()).executes(c -> setConsume(c, BoolArgumentType.getBool(c,"value")))))))
                .then(Commands.literal("message")
                        .then(Commands.literal("add").then(npcArg().then(typeArg().then(Commands.argument("text", StringArgumentType.greedyString()).executes(NpcGiftCommands::msgAdd)))))
                        .then(Commands.literal("remove").then(npcArg().then(typeArg().then(Commands.argument("index", IntegerArgumentType.integer(1)).executes(NpcGiftCommands::msgRemove)))))
                        .then(Commands.literal("list").then(npcArg().then(typeArg().executes(NpcGiftCommands::msgList))))
                        .then(Commands.literal("clear").then(npcArg().then(typeArg().executes(NpcGiftCommands::msgClear)))))
                .then(Commands.literal("gui").then(npcArg().executes(NpcGiftCommands::gui)));
    }
    private static RequiredArgumentBuilder<CommandSourceStack,String> npcArg(){return Commands.argument("npcId", StringArgumentType.word()).suggests(CnpcCommandSuggestions::suggestNpcIds);}
    private static RequiredArgumentBuilder<CommandSourceStack,String> itemArg(){return Commands.argument("item", StringArgumentType.string()).suggests((c,b)->SharedSuggestionProvider.suggest(BuiltInRegistries.ITEM.keySet().stream().map(ResourceLocation::toString), b));}
    private static RequiredArgumentBuilder<CommandSourceStack,String> typeArg(){return Commands.argument("type", StringArgumentType.word()).suggests((c,b)->SharedSuggestionProvider.suggest(NpcGiftMessages.TYPES,b));}
    private static RequiredArgumentBuilder<CommandSourceStack,String> tasteArg(){return Commands.argument("item", StringArgumentType.string()).suggests((c,b)->SharedSuggestionProvider.suggest(java.util.stream.Stream.concat(BuiltInRegistries.ITEM.keySet().stream().map(id -> "\"" + id + "\""), BuiltInRegistries.ITEM.getTagNames().map(tag -> "\"#" + tag.location() + "\"")), b));}
    private static LiteralArgumentBuilder<CommandSourceStack> taste(String name, NpcGiftData.Reaction reaction){ return Commands.literal(name).then(Commands.literal("add").then(npcArg().then(tasteArg().executes(c->tasteAdd(c,reaction))))).then(Commands.literal("remove").then(npcArg().then(tasteArg().executes(c->tasteRemove(c,reaction))))).then(Commands.literal("list").then(npcArg().executes(c->tasteList(c,reaction)))); }
    private static CnpcEntity npc(CommandContext<CommandSourceStack> c) throws CommandSyntaxException { String id=StringArgumentType.getString(c,"npcId"); return NpcRegistry.findById(c.getSource().getServer(), id).orElseThrow(() -> NO_NPC.create(id)); }
    private static String item(CommandContext<CommandSourceStack> c) throws CommandSyntaxException { String raw=StringArgumentType.getString(c,"item"); ResourceLocation id=ResourceLocation.tryParse(raw); if(id==null||!BuiltInRegistries.ITEM.containsKey(id)) throw BAD_ITEM.create(); return id.toString(); }
    private static int save(CnpcEntity npc){ npc.markGiftDataChanged(); return 1; }
    private static int enable(CommandContext<CommandSourceStack> c, boolean v) throws CommandSyntaxException { CnpcEntity n=npc(c); n.getGiftData().setEnabled(v); c.getSource().sendSuccess(()->Component.literal("Regalos "+(v?"activados":"desactivados")+" para el NPC "+n.getNpcId()+"."), true); return save(n); }
    /** Acepta un ítem o un grupo que empiece con '#'. */
    private static String tasteEntry(CommandContext<CommandSourceStack> c) throws CommandSyntaxException { String raw=StringArgumentType.getString(c,"item"); if(!NpcGiftData.isGroup(raw)) return item(c); ResourceLocation id=ResourceLocation.tryParse(raw.substring(1)); if(id==null) throw BAD_ITEM.create(); return "#"+id; }
    private static int tasteAdd(CommandContext<CommandSourceStack> c,NpcGiftData.Reaction r)throws CommandSyntaxException{ CnpcEntity n=npc(c); String it=tasteEntry(c); boolean ok=n.getGiftData().addTaste(r,it); c.getSource().sendSuccess(()->Component.literal((ok?"Se agregó ":"Ya estaba o no hay espacio para ")+it+" en '"+r.displayName()+"' de "+n.getNpcId()+"."),true); return save(n);}
    private static int tasteRemove(CommandContext<CommandSourceStack> c,NpcGiftData.Reaction r)throws CommandSyntaxException{ CnpcEntity n=npc(c); String it=tasteEntry(c); boolean ok=n.getGiftData().removeTaste(r,it); c.getSource().sendSuccess(()->Component.literal((ok?"Se removió ":"No estaba ")+it+" en '"+r.displayName()+"' de "+n.getNpcId()+"."),true); return save(n);}
    private static int tasteList(CommandContext<CommandSourceStack> c,NpcGiftData.Reaction r)throws CommandSyntaxException{ CnpcEntity n=npc(c); List<String> s=n.getGiftData().tastes(r); c.getSource().sendSuccess(()->Component.literal("'"+r.displayName()+"' de "+n.getNpcId()+": "+(s.isEmpty()?"(vacío)":String.join(", ",s))),false); return s.size();}
    private static int rewardAdd(CommandContext<CommandSourceStack> c)throws CommandSyntaxException{ CnpcEntity n=npc(c); String it=item(c); int min=IntegerArgumentType.getInteger(c,"min"), max=IntegerArgumentType.getInteger(c,"max"), w=IntegerArgumentType.getInteger(c,"weight"); if(max<min) throw new SimpleCommandExceptionType(Component.literal("max debe ser igual o mayor que min.")).create(); n.getGiftData().removeReward(it); if(n.getGiftData().rewardPool().size()>=NpcGiftData.MAX_REWARDS) throw new SimpleCommandExceptionType(Component.literal("Ya hay "+NpcGiftData.MAX_REWARDS+" premios.")).create(); n.getGiftData().rewardPool().add(new NpcGiftReward(it,min,max,w)); c.getSource().sendSuccess(()->Component.literal("Se agregó recompensa "+it+" x"+min+"-"+max+" con peso "+w+"."),true); return save(n);}
    private static int rewardRemove(CommandContext<CommandSourceStack> c)throws CommandSyntaxException{ CnpcEntity n=npc(c); String it=item(c); boolean ok=n.getGiftData().removeReward(it); c.getSource().sendSuccess(()->Component.literal((ok?"Se removió":"No existe")+" recompensa "+it+"."),true); return save(n);}
    private static int rewardList(CommandContext<CommandSourceStack> c)throws CommandSyntaxException{ CnpcEntity n=npc(c); String out=n.getGiftData().rewardPool().isEmpty()?"(vacío)":String.join(", ", n.getGiftData().rewardPool().stream().map(r->r.item()+" x"+r.min()+"-"+r.max()+" peso "+r.weight()).toList()); c.getSource().sendSuccess(()->Component.literal("Recompensas de "+n.getNpcId()+": "+out),false); return n.getGiftData().rewardPool().size();}
    private static int rewardClear(CommandContext<CommandSourceStack> c)throws CommandSyntaxException{ CnpcEntity n=npc(c); n.getGiftData().rewardPool().clear(); c.getSource().sendSuccess(()->Component.literal("Recompensas limpiadas para "+n.getNpcId()+"."),true); return save(n);}
    private static int setChance(CommandContext<CommandSourceStack> c,double v)throws CommandSyntaxException{ CnpcEntity n=npc(c); n.getGiftData().setRewardChance(v); c.getSource().sendSuccess(()->Component.literal("Probabilidad de recompensa de "+n.getNpcId()+" configurada a "+v+"%."),true); return save(n);}
    private static int setGiftsPerDay(CommandContext<CommandSourceStack> c,int v)throws CommandSyntaxException{ CnpcEntity n=npc(c); n.getGiftData().setGiftsPerDay(v); c.getSource().sendSuccess(()->Component.literal(n.getNpcId()+" acepta "+(v==0?"regalos sin límite.":v+" regalo(s) por día de cada jugador.")),true); return save(n);}
    private static int setConsume(CommandContext<CommandSourceStack> c,boolean v)throws CommandSyntaxException{ CnpcEntity n=npc(c); n.getGiftData().setConsumesGift(v); c.getSource().sendSuccess(()->Component.literal(n.getNpcId()+(v?" se queda":" devuelve")+" los regalos."),true); return save(n);}
    private static int msgAdd(CommandContext<CommandSourceStack> c)throws CommandSyntaxException{ CnpcEntity n=npc(c); String t=StringArgumentType.getString(c,"type"); if(!n.getGiftData().messages().add(t,StringArgumentType.getString(c,"text"))){ c.getSource().sendFailure(Component.literal("No se agregó: revisa el tipo o el máximo de "+NpcGiftMessages.MAX_PHRASES+" frases.")); return 0; } c.getSource().sendSuccess(()->Component.literal("Se agregó una frase "+t+" para "+n.getNpcId()+"."),true); return save(n);}
    private static int msgRemove(CommandContext<CommandSourceStack> c)throws CommandSyntaxException{ CnpcEntity n=npc(c); String t=StringArgumentType.getString(c,"type"); boolean ok=n.getGiftData().messages().remove(t,IntegerArgumentType.getInteger(c,"index")); c.getSource().sendSuccess(()->Component.literal(ok?"Frase removida.":"No existe esa frase."),true); return save(n);}
    private static int msgList(CommandContext<CommandSourceStack> c)throws CommandSyntaxException{ CnpcEntity n=npc(c); String t=StringArgumentType.getString(c,"type"); List<String> list=n.getGiftData().messages().get(t); c.getSource().sendSuccess(()->Component.literal(list.isEmpty()?"El tipo de mensaje "+t+" no tiene frases configuradas.":t+": "+list),false); return list.size();}
    private static int msgClear(CommandContext<CommandSourceStack> c)throws CommandSyntaxException{ CnpcEntity n=npc(c); String t=StringArgumentType.getString(c,"type"); n.getGiftData().messages().clear(t); c.getSource().sendSuccess(()->Component.literal("Frases "+t+" limpiadas para "+n.getNpcId()+"."),true); return save(n);}
    private static int info(CommandContext<CommandSourceStack> c)throws CommandSyntaxException{ CnpcEntity n=npc(c); NpcGiftData d=n.getGiftData(); c.getSource().sendSuccess(()->Component.literal("Amistad de "+n.getNpcId()+": "+(d.isEnabled()?"activada":"desactivada")+", le encantan="+d.tastes(NpcGiftData.Reaction.LOVED).size()+", le gustan="+d.tastes(NpcGiftData.Reaction.LIKED).size()+", no le gustan="+d.tastes(NpcGiftData.Reaction.DISLIKED).size()+", niveles="+d.threshold(1)+"/"+d.threshold(2)+"/"+d.threshold(3)+", premios sorpresa="+d.rewardPool().size()+" ("+d.rewardChance()+"%), regalos por día="+d.giftsPerDay()+", jugadores que recuerda="+n.social().memories().size()),false); return 1; }
    private static int gui(CommandContext<CommandSourceStack> c)throws CommandSyntaxException{ ServerPlayer p=c.getSource().getPlayerOrException(); CnpcEntity n=npc(c); String name=n.getNpcName().isBlank()?n.getNpcId():n.getNpcName(); PacketDistributor.sendToPlayer(p, new OpenNpcGiftEditorPayload(n.getId(), name, n.getGiftData().save())); return 1; }
}

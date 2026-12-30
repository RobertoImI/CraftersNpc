package org.crafterscr.craftersnpc.commands;

import org.crafterscr.craftersnpc.Config;
import org.crafterscr.craftersnpc.entity.*;
import org.crafterscr.craftersnpc.dialogue.*;
import org.crafterscr.craftersnpc.route.*;
import org.crafterscr.craftersnpc.skin.*;
import org.crafterscr.craftersnpc.storage.*;
import org.crafterscr.craftersnpc.behavior.action.*;

import com.mojang.brigadier.arguments.*;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.*;
import com.mojang.brigadier.suggestion.*;
import net.minecraft.commands.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.*;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.*;

import java.util.*;
import java.util.concurrent.CompletableFuture;

final class CnpcCommandUtils {
    private static final SimpleCommandExceptionType MUST_LOOK_CNPC = new SimpleCommandExceptionType(Component.literal("Debes mirar un CNPC a menos de 8 bloques."));
    private static final SimpleCommandExceptionType WRONG_ENTITY = new SimpleCommandExceptionType(Component.literal("La entidad observada no es un CNPC."));

    private static final int MAX_NPC_ID_LENGTH = 64;

    private CnpcCommandUtils() {}

    static Optional<CnpcEntity> findNpc(CommandContext<CommandSourceStack> context, String npcId) throws CommandSyntaxException {
        return NpcRegistry.findById(context.getSource().getPlayerOrException().getServer(), npcId);
    }

    /** Comprueba ID y límites antes de añadir un NPC. Si no se puede, avisa y devuelve false. */
    static boolean canAddNpc(CommandSourceStack source, ServerPlayer player, String npcId) {
        String problem = addNpcProblem(player, npcId);
        if (problem == null) {
            return true;
        }
        source.sendFailure(Component.literal(problem));
        return false;
    }

    private static String addNpcProblem(ServerPlayer player, String npcId) {
        if (npcId.length() > MAX_NPC_ID_LENGTH) {
            return "El ID del NPC no puede superar " + MAX_NPC_ID_LENGTH + " caracteres.";
        }
        if (NpcRegistry.findById(player.getServer(), npcId).isPresent()) {
            return "Ya existe un NPC con ID: " + npcId;
        }
        if (NpcRegistry.isIdTaken(player.getServer(), npcId, null)) {
            return "Ya existe un NPC con ID: " + npcId + ", en una zona que no está cargada. Si sabes que ya no existe, usa /cnpc npc freeid " + npcId;
        }
        int worldLimit = Config.maxNpcsPerWorld();
        if (Config.exceeds(NpcIdStorage.get(player.getServer()).size() + 1, worldLimit)) {
            return "Se alcanzó el máximo de " + worldLimit + " NPCs por mundo (maxNpcsPerWorld).";
        }
        int chunkLimit = Config.maxNpcsPerChunk();
        if (chunkLimit > 0 && Config.exceeds(countNpcsInChunk(player) + 1, chunkLimit)) {
            return "Se alcanzó el máximo de " + chunkLimit + " NPCs en este chunk (maxNpcsPerChunk).";
        }
        return null;
    }

    private static int countNpcsInChunk(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        var chunk = player.chunkPosition();
        AABB area = new AABB(chunk.getMinBlockX(), level.getMinBuildHeight(), chunk.getMinBlockZ(),
                chunk.getMaxBlockX() + 1.0D, level.getMaxBuildHeight(), chunk.getMaxBlockZ() + 1.0D);
        return level.getEntitiesOfClass(CnpcEntity.class, area, npc -> npc.chunkPosition().equals(chunk)).size();
    }

    static String formatScheduleEntry(NpcScheduleEntry entry) {
        return entry.startTime() + "-" + entry.endTime() + " -> " + entry.routeId();
    }
    static CnpcEntity requireLookedNpc(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        ServerPlayer player = context.getSource().getPlayerOrException();

        EntityHitResult hitResult = raycastEntity(player, 8.0D)
                .orElseThrow(MUST_LOOK_CNPC::create);

        Entity entity = hitResult.getEntity();
        if (!(entity instanceof CnpcEntity npc)) {
            throw WRONG_ENTITY.create();
        }
        return npc;
    }

    static Optional<EntityHitResult> raycastEntity(ServerPlayer player, double maxDistance) {
        Vec3 eyePos = player.getEyePosition();
        Vec3 view = player.getViewVector(1.0F);
        Vec3 endPos = eyePos.add(view.scale(maxDistance));

        AABB box = player.getBoundingBox().expandTowards(view.scale(maxDistance)).inflate(1.0D);

        return player.level().getEntities(player, box, e -> e instanceof CnpcEntity)
                .stream()
                .map(entity -> {
                    AABB aabb = entity.getBoundingBox().inflate(entity.getPickRadius());
                    return aabb.clip(eyePos, endPos).map(vec3 -> new EntityHitResult(entity, vec3));
                })
                .flatMap(Optional::stream)
                .min(Comparator.comparingDouble(hit -> hit.getLocation().distanceToSqr(eyePos)));
    }
}

package org.crafterscr.craftersnpc.mission;

import org.crafterscr.craftersnpc.mission.MissionObjective.Type;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractFurnaceMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.CocoaBlock;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.NetherWartBlock;
import net.minecraft.world.level.block.SweetBerryBushBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.block.state.properties.Property;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.IShearable;
import net.neoforged.neoforge.common.ItemAbilities;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.neoforge.event.StatAwardEvent;
import net.neoforged.neoforge.event.entity.living.AnimalTameEvent;
import net.neoforged.neoforge.event.entity.living.BabyEntitySpawnEvent;
import net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent;
import net.neoforged.neoforge.event.entity.player.ItemFishedEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.BlockEvent;

import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;

/**
 * Avisa a las misiones de trabajos, animales y acciones. Solo observa: nunca cambia ni cancela nada.
 * Escucha al final para no contar lo que otro mod impidió, como romper en una zona protegida.
 */
final class MissionWork {
    private MissionWork() {
    }

    static void register() {
        IEventBus bus = NeoForge.EVENT_BUS;
        bus.addListener(EventPriority.LOWEST, MissionWork::onBreak);
        bus.addListener(EventPriority.LOWEST, MissionWork::onPlace);
        bus.addListener(EventPriority.LOWEST, MissionWork::onUseBlock);
        bus.addListener(EventPriority.LOWEST, MissionWork::onCraft);
        bus.addListener(EventPriority.LOWEST, MissionWork::onSmelt);
        bus.addListener(EventPriority.LOWEST, MissionWork::onStat);
        bus.addListener(EventPriority.LOWEST, MissionWork::onFish);
        bus.addListener(EventPriority.LOWEST, MissionWork::onConsume);
        bus.addListener(EventPriority.LOWEST, MissionWork::onTame);
        bus.addListener(EventPriority.LOWEST, MissionWork::onBreed);
        bus.addListener(EventPriority.LOWEST, MissionWork::onShear);
    }

    // ---- Bloques ----

    private static void onBreak(BlockEvent.BreakEvent event) {
        if (!(event.getPlayer() instanceof ServerPlayer player) || !(event.getLevel() instanceof ServerLevel level)) {
            return;
        }
        BlockState state = event.getState();
        BlockPos pos = event.getPos();
        ItemStack block = new ItemStack(state.getBlock());
        boolean placed = PlacedBlocks.remove(level, pos, state.getBlock());
        if (isCrop(state)) {
            /* Un cultivo lo planta el jugador, así que lo que importa es que haya madurado. */
            if (isRipe(state)) {
                MissionService.onBlock(player, Type.BREAK, pos, wanted -> wanted.accepts(block)
                        || Block.getDrops(state, level, pos, level.getBlockEntity(pos), player, player.getMainHandItem()).stream().anyMatch(wanted::accepts));
                return;
            }
        } else if (!placed) {
            MissionService.onBlock(player, Type.BREAK, pos, wanted -> wanted.accepts(block));
        }
        if (placed) {
            MissionService.onPlacedRemoved(player, pos, block);
        }
    }

    private static boolean isCrop(BlockState state) {
        Block block = state.getBlock();
        return block instanceof CropBlock || block instanceof NetherWartBlock || block instanceof CocoaBlock || block instanceof SweetBerryBushBlock
                || state.is(BlockTags.CROPS);
    }

    private static boolean isRipe(BlockState state) {
        if (state.getBlock() instanceof CropBlock crop) {
            return crop.isMaxAge(state);
        }
        for (Property<?> property : state.getProperties()) {
            if (property instanceof IntegerProperty age && age.getName().equals("age")) {
                return state.getValue(age).equals(Collections.max(age.getPossibleValues()));
            }
        }
        return true;
    }

    private static void onPlace(BlockEvent.EntityPlaceEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !(event.getLevel() instanceof ServerLevel level)) {
            return;
        }
        Block block = event.getPlacedBlock().getBlock();
        ItemStack stack = new ItemStack(block);
        /* El juego también avisa al arar, quitar corteza o hacer crecer un árbol: eso no es colocar. */
        if (stack.isEmpty() || !player.getMainHandItem().is(stack.getItem()) && !player.getOffhandItem().is(stack.getItem())) {
            return;
        }
        if (MissionService.isTrackedBlock(level.getServer(), stack)) {
            if (event instanceof BlockEvent.EntityMultiPlaceEvent multiple) {
                for (BlockSnapshot snapshot : multiple.getReplacedBlockSnapshots()) {
                    PlacedBlocks.add(level, snapshot.getPos(), block);
                }
            } else {
                PlacedBlocks.add(level, event.getPos(), block);
            }
        }
        MissionService.onBlock(player, Type.PLACE, event.getPos(), wanted -> wanted.accepts(stack));
    }

    private static void onUseBlock(PlayerInteractEvent.RightClickBlock event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || event.getHand() != InteractionHand.MAIN_HAND || event.getUseBlock() == TriState.FALSE) {
            return;
        }
        /* Agachado y con algo en la mano no se usa el bloque: se coloca o usa lo que lleva. */
        if (player.isSecondaryUseActive() && !(player.getMainHandItem().isEmpty() && player.getOffhandItem().isEmpty())) {
            return;
        }
        ItemStack block = new ItemStack(player.level().getBlockState(event.getPos()).getBlock());
        MissionService.onBlock(player, Type.USE, event.getPos(), wanted -> wanted.accepts(block));
    }

    // ---- Objetos ----

    private static void onCraft(PlayerEvent.ItemCraftedEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            MissionService.onItem(player, Type.CRAFT, event.getCrafting(), event.getCrafting().getCount());
        }
    }

    /** Los hornos de Minecraft y los que se basan en ellos se cuentan en onStat, que da la cantidad exacta. */
    private static void onSmelt(PlayerEvent.ItemSmeltedEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && !(player.containerMenu instanceof AbstractFurnaceMenu)) {
            MissionService.onItem(player, Type.SMELT, event.getSmelting(), event.getSmelting().getCount());
        }
    }

    private static void onStat(StatAwardEvent event) {
        if (event.getStat().getType() == Stats.ITEM_CRAFTED && event.getEntity() instanceof ServerPlayer player
                && player.containerMenu instanceof AbstractFurnaceMenu && event.getStat().getValue() instanceof Item item) {
            MissionService.onItem(player, Type.SMELT, new ItemStack(item), event.getValue());
        }
    }

    private static void onFish(ItemFishedEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            for (ItemStack stack : event.getDrops()) {
                MissionService.onItem(player, Type.FISH, stack, stack.getCount());
            }
        }
    }

    private static void onConsume(LivingEntityUseItemEvent.Finish event) {
        if (event.getEntity() instanceof ServerPlayer player && Type.CONSUME.accepts(event.getItem())) {
            MissionService.onItem(player, Type.CONSUME, event.getItem(), 1);
        }
    }

    // ---- Animales ----

    private static void onTame(AnimalTameEvent event) {
        if (event.getTamer() instanceof ServerPlayer player) {
            MissionService.onAnimal(player, Type.TAME, List.of(event.getAnimal()));
        }
    }

    private static void onBreed(BabyEntitySpawnEvent event) {
        if (event.getCausedByPlayer() instanceof ServerPlayer player) {
            List<Entity> family = Stream.<Entity>of(event.getParentA(), event.getParentB(), event.getChild()).filter(Objects::nonNull).toList();
            MissionService.onAnimal(player, Type.BREED, family);
        }
    }

    private static void onShear(PlayerInteractEvent.EntityInteract event) {
        Player shearer = event.getEntity();
        ItemStack tool = event.getItemStack();
        if (shearer instanceof ServerPlayer player && tool.canPerformAction(ItemAbilities.SHEARS_HARVEST) && event.getTarget() instanceof IShearable animal
                && animal.isShearable(player, tool, event.getLevel(), event.getTarget().blockPosition())) {
            MissionService.onAnimal(player, Type.SHEAR, List.of(event.getTarget()));
        }
    }
}

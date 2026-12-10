package com.jams.relicforge.rune;

import com.jams.relicforge.core.rune.works.Cell;
import com.jams.relicforge.core.rune.works.ModuleKind;
import com.jams.relicforge.core.rune.works.WorksRules;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.BambooStalkBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.BubbleColumnBlock;
import net.minecraft.world.level.block.CactusBlock;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.NetherWartBlock;
import net.minecraft.world.level.block.SugarCaneBlock;
import net.minecraft.world.level.block.SweetBerryBushBlock;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * The modules that work the world rather than items (Runeworks step 5, rf354): the Bore mines the column under its
 * hole, the Reaper harvests and replants its field. What they take goes into their output buffer for an outflow to
 * carry off; what's fed into them passes straight through (a Reaper keeps seeds and saplings back to plant).
 */
final class WorksField {
    private WorksField() {}

    /** A Bore's pick by its frame's tier: crude stone, tempered iron, resonant diamond. */
    private static final Item[] PICKS = {Items.STONE_PICKAXE, Items.IRON_PICKAXE, Items.DIAMOND_PICKAXE};
    /** Most empty layers a Bore looks past in one cycle (it finds its way down a cave over a few). */
    static final int LAYERS_PER_CYCLE = 16;
    /** Most logs one felling takes, and how far from its trunk a branch may reach. */
    static final int MAX_LOGS = 128, BRANCH_REACH = 6;

    // --- Bore ----------------------------------------------------------------------------------------

    static void bore(WorksRuntime.Cycle c, WorksRuntime.Node n, WorksRuntime.Work w) {
        ModuleState m = n.ins.module;
        ServerLevel level = c.level;
        passAll(m, w);
        List<Cell> hole = new ArrayList<>(m.shape.space());
        if (hole.isEmpty()) return;
        int top = hole.get(0).y();
        long at0 = new BlockPos(hole.get(0).x(), top, hole.get(0).z()).asLong() * 31 + hole.size();
        if (m.boreAt != at0) {
            // A different hole (rebuilt, or widened): down from the top again.
            m.boreAt = at0;
            m.depth = 0;
            c.data.setDirty();
        }
        ItemStack pick = pick(m.shape.tier());
        int layers = 0;
        while (m.progress >= 1) {
            int y = top - 1 - m.depth;
            if (y < level.getMinBuildHeight()) {
                w.status = "works.relicforge.status.bore_done";
                return;
            }
            if (m.roomOut() <= 0) {
                w.status = "works.relicforge.status.blocked";
                return;
            }
            BlockPos at = null;
            int bedrock = 0;
            for (Cell h : hole) {
                BlockPos p = new BlockPos(h.x(), y, h.z());
                if (!level.isLoaded(p)) {
                    w.status = "works.relicforge.status.bore_unloaded";
                    return;
                }
                BlockState here = level.getBlockState(p);
                if (here.is(Blocks.BEDROCK)) bedrock++;
                else if (diggable(here)) {
                    at = p;
                    break;
                }
            }
            if (at == null && bedrock == hole.size()) {
                // Solid bedrock under the whole hole: as deep as it goes.
                w.status = "works.relicforge.status.bore_done";
                return;
            }
            if (at == null) {
                // That layer's clear: on down.
                m.depth++;
                c.data.setDirty();
                if (++layers >= LAYERS_PER_CYCLE) return;
                continue;
            }
            BlockState s = level.getBlockState(at);
            // Bedrock, a Hold's walls, anything unbreakable; or a chest, a spawner, a block with something kept in it.
            if (s.getDestroySpeed(level, at) < 0 || level.getBlockEntity(at) != null) {
                w.status = "works.relicforge.status.bore_stuck";
                return;
            }
            if (s.requiresCorrectToolForDrops() && !pick.isCorrectToolForDrops(s)) {
                w.status = "works.relicforge.status.bore_tough";
                return;
            }
            double mana = n.cost(WorksRules.manaPerItem(ModuleKind.BORE));
            if (n.ins.charge < mana) {
                w.status = "works.relicforge.status.no_mana";
                return;
            }
            if (!Machines.allowed(level, n.ins.owner, at, null)) {
                w.status = "works.relicforge.status.bore_protected";
                return;
            }
            n.ins.charge -= mana;
            List<ItemStack> drops = Block.getDrops(s, level, at, null, null, pick);
            level.levelEvent(2001, at, Block.getId(s));
            // A waterlogged block leaves its water behind.
            level.removeBlock(at, false);
            // rf391: a carving on the block goes with it (its focus and buffers drop), as when a player breaks it.
            InscriptionService.lose(level, at);
            for (ItemStack d : drops) ModuleState.add(m.out, d);
            m.progress -= 1;
            w.worked++;
            w.last = drops.isEmpty() ? new ItemStack(s.getBlock()) : drops.get(0);
            c.lastTarget.put(n.id, at);
            w.status = null;
        }
    }

    /** A Bore's pick for its frame's tier. */
    static ItemStack pick(int tier) {
        return new ItemStack(PICKS[Math.max(0, Math.min(PICKS.length - 1, tier))]);
    }

    /** Something a Bore breaks (fluids it leaves be). */
    static boolean diggable(BlockState s) {
        return !s.isAir() && !(s.getBlock() instanceof LiquidBlock) && !(s.getBlock() instanceof BubbleColumnBlock);
    }

    // --- Reaper --------------------------------------------------------------------------------------

    static void reaper(WorksRuntime.Cycle c, WorksRuntime.Node n, WorksRuntime.Work w) {
        ModuleState m = n.ins.module;
        ServerLevel level = c.level;
        // Seeds and saplings stay to be planted; anything else goes on.
        for (int i = 0; i < m.in.size() && m.roomOut() > 0; i++) {
            if (plantable(m.in.get(i)) == null) {
                ModuleState.add(m.out, m.in.remove(i--));
                w.passes++;
            }
        }
        List<Cell> field = new ArrayList<>(m.shape.space());
        if (field.isEmpty()) return;
        double mana = n.cost(WorksRules.manaPerItem(ModuleKind.REAPER));
        int looked = 0;
        while (m.progress >= 1 && looked < field.size()) {
            if (m.roomOut() <= 0) {
                w.status = "works.relicforge.status.blocked";
                return;
            }
            if (n.ins.charge < mana) {
                w.status = "works.relicforge.status.no_mana";
                return;
            }
            Cell f = field.get(Math.floorMod(m.reapAt++, field.size()));
            looked++;
            BlockPos p = WorksTerrain.pos(f).above();
            if (!level.isLoaded(p)) continue;
            List<ItemStack> got = reap(level, n.ins.owner, p, m);
            if (got == null) continue;
            n.ins.charge -= mana;
            for (ItemStack d : got) ModuleState.add(m.out, d);
            m.progress -= 1;
            w.worked++;
            if (!got.isEmpty()) w.last = got.get(0);
            c.lastTarget.put(n.id, p);
            w.status = null;
        }
    }

    /** What reaping the plot at {@code p} gave (empty when it only planted), or null when there was nothing to do there. */
    static List<ItemStack> reap(ServerLevel level, UUID owner, BlockPos p, ModuleState m) {
        BlockState s = level.getBlockState(p);
        Block b = s.getBlock();
        if (s.isAir()) return plant(level, owner, p, m) ? List.of() : null;
        if (Machines.ripe(s) && (b instanceof CropBlock || b instanceof NetherWartBlock || b instanceof SweetBerryBushBlock)) {
            if (!Machines.allowed(level, owner, p, s)) return null;
            List<ItemStack> drops = new ArrayList<>(Block.getDrops(s, level, p, null));
            BlockState again;
            if (b instanceof CropBlock crop) {
                again = crop.getStateForAge(0);
                Machines.keepOne(drops, crop.getCloneItemStack(level, p, s));
            } else if (b instanceof NetherWartBlock) {
                again = s.setValue(NetherWartBlock.AGE, 0);
                Machines.keepOne(drops, new ItemStack(Items.NETHER_WART));
            } else {
                // Berries are picked; the bush stays.
                again = s.setValue(SweetBerryBushBlock.AGE, 1);
            }
            level.levelEvent(2001, p, Block.getId(s));
            level.setBlock(p, again, Block.UPDATE_ALL);
            return drops;
        }
        if (b instanceof SugarCaneBlock || b instanceof CactusBlock || b instanceof BambooStalkBlock) {
            // Everything above the bottom block, top first so nothing pops off.
            BlockPos q = p.above();
            List<BlockPos> stalk = new ArrayList<>();
            while (level.getBlockState(q).is(b) && stalk.size() < 32) {
                stalk.add(q);
                q = q.above();
            }
            if (stalk.isEmpty()) return null;
            List<ItemStack> drops = new ArrayList<>();
            for (int i = stalk.size() - 1; i >= 0; i--) {
                BlockPos at = stalk.get(i);
                BlockState here = level.getBlockState(at);
                if (!Machines.allowed(level, owner, at, null)) return drops.isEmpty() ? null : drops;
                drops.addAll(Block.getDrops(here, level, at, null));
                level.setBlock(at, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                InscriptionService.lose(level, at);
            }
            level.levelEvent(2001, p.above(), Block.getId(s));
            return drops;
        }
        if (s.is(Blocks.MELON) || s.is(Blocks.PUMPKIN)) {
            if (!Machines.allowed(level, owner, p, null)) return null;
            List<ItemStack> drops = Block.getDrops(s, level, p, null);
            level.levelEvent(2001, p, Block.getId(s));
            level.removeBlock(p, false);
            InscriptionService.lose(level, p);
            return drops;
        }
        if (s.is(BlockTags.LOGS)) return fell(level, owner, p, s, m);
        return null;
    }

    /**
     * A tree on the plot comes down whole and a sapling goes in. Only a tree: logs of the base's own kind, joined to
     * leaves that grew there (not placed), within {@link #BRANCH_REACH} of the trunk; a log post or a cabin wall is left be.
     */
    private static List<ItemStack> fell(ServerLevel level, UUID owner, BlockPos base, BlockState trunk, ModuleState m) {
        Block kind = trunk.getBlock();
        List<BlockPos> logs = new ArrayList<>();
        Set<BlockPos> seen = new HashSet<>();
        ArrayDeque<BlockPos> next = new ArrayDeque<>();
        next.add(base);
        seen.add(base);
        boolean leafy = false;
        while (!next.isEmpty() && logs.size() < MAX_LOGS) {
            BlockPos at = next.poll();
            logs.add(at);
            for (int dx = -1; dx <= 1; dx++) {
                for (int dy = 0; dy <= 1; dy++) {
                    for (int dz = -1; dz <= 1; dz++) {
                        BlockPos o = at.offset(dx, dy, dz);
                        if (Math.abs(o.getX() - base.getX()) > BRANCH_REACH || Math.abs(o.getZ() - base.getZ()) > BRANCH_REACH) continue;
                        if (!seen.add(o) || !level.isLoaded(o)) continue;
                        BlockState s = level.getBlockState(o);
                        if (s.is(kind)) next.add(o);
                        else if (s.getBlock() instanceof net.minecraft.world.level.block.LeavesBlock
                                && !s.getValue(net.minecraft.world.level.block.LeavesBlock.PERSISTENT)) leafy = true;
                    }
                }
            }
        }
        if (!leafy) return null;
        ItemStack axe = new ItemStack(Items.IRON_AXE);
        List<ItemStack> drops = new ArrayList<>();
        int felled = 0;
        for (BlockPos at : logs) {
            if (!Machines.allowed(level, owner, at, null)) {
                if (felled == 0) return null;
                continue;
            }
            BlockState here = level.getBlockState(at);
            drops.addAll(Block.getDrops(here, level, at, null, null, axe));
            level.setBlock(at, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            InscriptionService.lose(level, at);
            felled++;
        }
        level.levelEvent(2001, base, Block.getId(trunk));
        // Its own sapling if one came down with it, else any waiting that will grow there.
        Item own = sapling(trunk);
        if (!replant(level, owner, base, drops, own)) plant(level, owner, base, m);
        return drops;
    }

    /** The sapling a log grows from (oak_log to oak_sapling, crimson_stem to crimson_fungus), or null. */
    static Item sapling(BlockState log) {
        ResourceLocation id = BuiltInRegistries.BLOCK.getKey(log.getBlock());
        String path = id.getPath().replace("stripped_", "").replace("_wood", "_log").replace("_hyphae", "_stem");
        String seed = path.endsWith("_log") ? path.substring(0, path.length() - 4) + "_sapling"
                : path.endsWith("_stem") ? path.substring(0, path.length() - 5) + "_fungus" : null;
        if (seed == null) return null;
        if (seed.equals("mangrove_sapling")) seed = "mangrove_propagule";
        Item item = BuiltInRegistries.ITEM.get(new ResourceLocation(id.getNamespace(), seed));
        return item == Items.AIR ? null : item;
    }

    /** Plants {@code own} at {@code p} from the drops, if it's there and will grow. */
    private static boolean replant(ServerLevel level, UUID owner, BlockPos p, List<ItemStack> drops, Item own) {
        if (own == null) return false;
        for (ItemStack d : drops) {
            if (!d.is(own)) continue;
            BlockState put = plantable(d);
            if (put == null || !level.isEmptyBlock(p) || !put.canSurvive(level, p) || !Machines.allowed(level, owner, p, put)) return false;
            level.setBlock(p, put, Block.UPDATE_ALL);
            d.shrink(1);
            return true;
        }
        return false;
    }

    /** Plants the first seed or sapling waiting in the Reaper that will grow at {@code p}. */
    private static boolean plant(ServerLevel level, UUID owner, BlockPos p, ModuleState m) {
        if (!level.isEmptyBlock(p)) return false;
        for (int i = 0; i < m.in.size(); i++) {
            ItemStack s = m.in.get(i);
            BlockState put = plantable(s);
            if (put == null || !put.canSurvive(level, p)) continue;
            if (!Machines.allowed(level, owner, p, put)) return false;
            level.setBlock(p, put, Block.UPDATE_ALL);
            level.playSound(null, p, put.getSoundType().getPlaceSound(), net.minecraft.sounds.SoundSource.BLOCKS, 0.8f, 1f);
            s.shrink(1);
            if (s.isEmpty()) m.in.remove(i);
            return true;
        }
        return false;
    }

    /** What planting {@code s} puts in the ground, or null if it isn't a seed, sapling or the like. */
    static BlockState plantable(ItemStack s) {
        if (!(s.getItem() instanceof BlockItem bi)) return null;
        Block b = bi.getBlock();
        // Two-block plants would go in as a lower half alone and pop off.
        return b instanceof net.minecraftforge.common.IPlantable && !(b instanceof net.minecraft.world.level.block.DoublePlantBlock)
                ? b.defaultBlockState() : null;
    }

    /** Everything fed into a module that doesn't use it goes straight out. */
    private static void passAll(ModuleState m, WorksRuntime.Work w) {
        while (!m.in.isEmpty() && m.roomOut() > 0) {
            ModuleState.add(m.out, m.in.remove(0));
            w.passes++;
        }
    }
}

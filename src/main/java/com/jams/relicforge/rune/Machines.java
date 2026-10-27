package com.jams.relicforge.rune;

import com.jams.relicforge.block.RuneFieldBlock;
import com.jams.relicforge.core.rune.Program;
import com.jams.relicforge.core.rune.Scheduler;
import com.jams.relicforge.network.MachineFxPacket;
import com.jams.relicforge.network.ModNetwork;
import com.jams.relicforge.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CocoaBlock;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.FarmBlock;
import net.minecraft.world.level.block.NetherWartBlock;
import net.minecraft.world.level.block.SweetBerryBushBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.piston.MovingPistonBlock;
import net.minecraft.world.level.block.piston.PistonHeadBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.IPlantable;
import net.minecraftforge.common.PlantType;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.items.ItemHandlerHelper;
import net.minecraftforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Machine runes (rf102, Runic Awling step 6): what an array does to the world rather than to creatures.
 * Each runs once per firing (not per target). Signals hop to linked arrays; pulse_out, latch and kindle
 * work through a {@link RuneFieldBlock} in front of the face; shove slides a block like a piston; ferry,
 * harvest, sow and craft move items, and every item they move is seen flying ({@link MachineFxPacket}).
 */
final class Machines {
    private Machines() {}

    /** A signal is heard for this long after the tick it arrives (an array resting then misses it). */
    static final int HEARING_TICKS = 10;
    /** Farthest a ferry looks for the container it faces. */
    static final int FERRY_REACH = 8;
    /** Most crops reaped or seeds sown per firing. */
    static final int MAX_PLOTS = 16;
    /** Ticks between the hops of a block shoved more than one block. */
    static final int SLIDE_GAP = 3;
    /** Farthest a farming rune reaches, however widened. */
    static final int MAX_RADIUS = 8;
    /** Flights shown per firing, at most (the rest of the items still move). */
    private static final int MAX_FLIGHTS = 6;

    /** One machine action. True when it did something (so the face jolts). */
    static boolean run(ServerLevel level, InscriptionData data, ArrayRuntime.Sense sense, Program.Step a) {
        Flights flights = new Flights(level, sense.pos);
        return switch (a.type()) {
            case "signal" -> signal(level, data, sense);
            case "pulse_out" -> {
                sense.ins.pulseUntil = sense.now + Math.max(2, Math.round(a.num("ticks", 10)));
                data.setDirty();
                front(level, sense.pos, sense.face, sense.ins);
                level.playSound(null, sense.pos, SoundEvents.STONE_BUTTON_CLICK_ON, SoundSource.BLOCKS, 0.5f, 0.7f);
                yield true;
            }
            case "latch" -> {
                sense.ins.latched = !sense.ins.latched;
                data.setDirty();
                front(level, sense.pos, sense.face, sense.ins);
                level.playSound(null, sense.pos, SoundEvents.LEVER_CLICK, SoundSource.BLOCKS, 0.5f, sense.ins.latched ? 0.6f : 0.5f);
                yield true;
            }
            case "kindle" -> {
                sense.ins.litUntil = sense.now + Math.max(20, Math.round(a.num("seconds", 10) * 20));
                data.setDirty();
                front(level, sense.pos, sense.face, sense.ins);
                level.playSound(null, sense.pos, SoundEvents.FIRECHARGE_USE, SoundSource.BLOCKS, 0.4f, 1.3f);
                yield true;
            }
            case "shove" -> shove(level, sense.ins.owner, sense.pos.relative(sense.face), sense.face, (int) Math.max(1, Math.min(8, Math.round(a.num("distance", 1)))));
            case "ferry" -> ferry(level, sense, (int) Math.max(1, Math.round(a.num("count", 16))), flights);
            case "harvest" -> harvest(level, sense, radius(a), flights);
            case "sow" -> sow(level, sense, radius(a), flights);
            case "craft" -> craft(level, sense, flights);
            default -> false;
        };
    }

    private static int radius(Program.Step a) {
        return (int) Math.max(1, Math.min(MAX_RADIUS, Math.round(a.num("radius", 4))));
    }

    // --- signals -------------------------------------------------------------------------------------

    /** Arrays of the same carver that listen for signals, the nearest few within range, hear it next tick. */
    private static boolean signal(ServerLevel level, InscriptionData data, ArrayRuntime.Sense sense) {
        long self = ArrayRuntime.id(sense.pos, sense.face);
        Map<Long, InscriptionData.Face> listening = new HashMap<>();
        List<Scheduler.Node> nodes = new ArrayList<>();
        for (InscriptionData.Face f : data.all()) {
            Inscription ins = f.inscription();
            if (!ins.owner.equals(sense.ins.owner) || !ins.live() || !ins.compiled().program().triggeredBy("signal")) continue;
            long id = ArrayRuntime.id(f.pos(), f.face());
            Vec3 at = ArrayRuntime.faceCentre(f.pos(), f.face());
            listening.put(id, f);
            nodes.add(new Scheduler.Node(id, at.x, at.y, at.z));
        }
        List<Long> heard = Scheduler.links(new Scheduler.Node(self, sense.at.x, sense.at.y, sense.at.z), nodes);
        int block = Block.getId(level.getBlockState(sense.pos));
        for (long id : heard) {
            InscriptionData.Face f = listening.get(id);
            f.inscription().heardAt = sense.now;
            send(level, sense.pos, new MachineFxPacket(MachineFxPacket.SIGNAL, sense.at, ArrayRuntime.faceCentre(f.pos(), f.face()), ItemStack.EMPTY, block));
        }
        return !heard.isEmpty();
    }

    static boolean hears(Inscription ins, long now) {
        return ins.heardAt != Long.MIN_VALUE && now > ins.heardAt && now - ins.heardAt <= HEARING_TICKS;
    }

    // --- redstone and light, through the field in front --------------------------------------------

    /**
     * Brings the field in front of a face in line with its array: powered while latched or pulsing, lit
     * while kindled, gone when neither (or when the array no longer runs). Only ever placed in air.
     */
    static void front(ServerLevel level, BlockPos pos, Direction face, Inscription ins) {
        long now = level.getGameTime();
        boolean live = ins != null && ins.live();
        boolean powered = live && (ins.latched || now < ins.pulseUntil);
        boolean lit = live && now < ins.litUntil;
        BlockPos at = pos.relative(face);
        BlockState st = level.getBlockState(at);
        boolean ours = st.is(ModBlocks.RUNE_FIELD.get()) && st.getValue(RuneFieldBlock.FACING) == face;
        // A writ's Ring holds this field (WorksQuill.rings): it's the writ's to keep or let go.
        if (ours && st.getValue(RuneFieldBlock.POWER) > 0) return;
        if (!powered && !lit) {
            if (ours) level.setBlock(at, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            return;
        }
        if (!ours && !st.isAir()) return;
        BlockState want = ModBlocks.RUNE_FIELD.get().defaultBlockState().setValue(RuneFieldBlock.FACING, face)
                .setValue(RuneFieldBlock.POWERED, powered).setValue(RuneFieldBlock.LIT, lit);
        if (st != want) level.setBlock(at, want, Block.UPDATE_ALL);
    }

    // --- shove ---------------------------------------------------------------------------------------

    private record Slide(java.util.UUID owner, BlockPos at, Direction dir, int left, long when) {}

    private static final Map<ResourceKey<Level>, List<Slide>> SLIDES = new HashMap<>();

    /** Slides the block at {@code at} one block along {@code dir} like a piston would; more hops follow. */
    static boolean shove(ServerLevel level, java.util.UUID owner, BlockPos at, Direction dir, int distance) {
        BlockState state = level.getBlockState(at);
        BlockPos to = at.relative(dir);
        if (!movable(level, at, state) || !level.isInWorldBounds(to)) return false;
        BlockState there = level.getBlockState(to);
        if (!there.isAir() && !there.canBeReplaced()) return false;
        // rf295: the carver's own hand moves the block, so claims and spawn protection are asked for both ends.
        if (!allowed(level, owner, at, null) || !allowed(level, owner, to, state)) return false;
        if (!there.isAir()) level.destroyBlock(to, true);
        BlockState moving = Blocks.MOVING_PISTON.defaultBlockState().setValue(MovingPistonBlock.FACING, dir);
        level.setBlock(at, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_MOVE_BY_PISTON);
        level.setBlock(to, moving, Block.UPDATE_INVISIBLE | Block.UPDATE_MOVE_BY_PISTON);
        level.setBlockEntity(MovingPistonBlock.newMovingBlockEntity(to, moving, state, dir, true, false));
        level.updateNeighborsAt(at, Blocks.AIR);
        level.updateNeighborsAt(to, Blocks.MOVING_PISTON);
        level.playSound(null, at, SoundEvents.PISTON_EXTEND, SoundSource.BLOCKS, 0.35f, 0.6f);
        level.playSound(null, at, state.getSoundType().getStepSound(), SoundSource.BLOCKS, 1f, 0.6f);
        if (distance > 1) SLIDES.computeIfAbsent(level.dimension(), k -> new ArrayList<>()).add(new Slide(owner, to, dir, distance - 1, level.getGameTime() + SLIDE_GAP));
        return true;
    }

    private static boolean movable(ServerLevel level, BlockPos at, BlockState state) {
        if (state.isAir() || state.is(ModBlocks.RUNE_FIELD.get()) || state.hasBlockEntity() || state.getDestroySpeed(level, at) < 0) return false;
        if (state.is(Blocks.OBSIDIAN) || state.is(Blocks.CRYING_OBSIDIAN) || state.is(Blocks.RESPAWN_ANCHOR) || state.getBlock() instanceof PistonHeadBlock) return false;
        PushReaction r = state.getPistonPushReaction();
        if (r != PushReaction.NORMAL && r != PushReaction.PUSH_ONLY) return false;
        // A carved block keeps its carving where it is; it isn't slid out from under it.
        for (Direction d : Direction.values()) if (InscriptionData.get(level).get(at, d) != null) return false;
        return true;
    }

    /** Hops due for blocks shoved farther than one block. */
    static void slides(ServerLevel level, long now) {
        List<Slide> list = SLIDES.get(level.dimension());
        if (list == null || list.isEmpty()) return;
        List<Slide> due = new ArrayList<>();
        list.removeIf(s -> {
            if (s.when > now) return false;
            due.add(s);
            return true;
        });
        for (Slide s : due) if (level.isLoaded(s.at)) shove(level, s.owner, s.at, s.dir, s.left);
    }

    static void clear() {
        SLIDES.clear();
    }

    /**
     * rf295: may the carver of an array change the block at {@code pos} (into {@code into}, or just take it away)? Asked
     * as the carver would be by hand, through a stand-in carrying their id, so a claim that trusts them lets their
     * machines work there and one that doesn't refuses them. Wild arrays (worldgen traps) are part of their ruin.
     */
    static boolean allowed(ServerLevel level, java.util.UUID owner, BlockPos pos, @javax.annotation.Nullable BlockState into) {
        if (Inscription.WILD.equals(owner)) return true;
        net.minecraft.world.entity.player.Player hand = level.getPlayerByUUID(owner);
        if (hand == null) hand = net.minecraftforge.common.util.FakePlayerFactory.get(level,
                new com.mojang.authlib.GameProfile(owner, "[Rune Machine]"));
        net.minecraft.world.entity.player.Player actor = hand;
        // rf354: asking claim mods mustn't count as breaking a carved block (that would lose its carving).
        return InscriptionService.probe(() -> com.jams.relicforge.cast.Casters.mayEdit(level, actor, pos, into));
    }

    // --- items ---------------------------------------------------------------------------------------

    /** The items of the block at {@code pos}, reached from {@code side}, if it holds any. */
    static IItemHandler items(Level level, BlockPos pos, Direction side) {
        BlockEntity be = level.getBlockEntity(pos);
        return be == null ? null : be.getCapability(ForgeCapabilities.ITEM_HANDLER, side).resolve().orElse(null);
    }

    /** Items seen flying this firing (a few; the rest just arrive). */
    private static final class Flights {
        final ServerLevel level;
        final BlockPos pos;
        int sent;

        Flights(ServerLevel level, BlockPos pos) {
            this.level = level;
            this.pos = pos;
        }

        void fly(ItemStack stack, Vec3 from, Vec3 to) {
            if (stack.isEmpty() || sent++ >= MAX_FLIGHTS) return;
            send(level, pos, new MachineFxPacket(MachineFxPacket.ITEM, from, to, stack.copyWithCount(1), 0));
        }
    }

    /** Puts {@code stack} into {@code into} (flying from {@code from}); what won't fit drops at {@code from}. */
    private static void deliver(ServerLevel level, IItemHandler into, ItemStack stack, Vec3 from, Vec3 to, Flights flights) {
        if (stack.isEmpty()) return;
        ItemStack left = into == null ? stack : ItemHandlerHelper.insertItemStacked(into, stack, false);
        if (left.getCount() < stack.getCount()) flights.fly(stack, from, to);
        if (!left.isEmpty()) Block.popResource(level, BlockPos.containing(from), left);
    }

    /** Items from the container it's carved on to the first one it faces, within reach. */
    private static boolean ferry(ServerLevel level, ArrayRuntime.Sense sense, int count, Flights flights) {
        IItemHandler from = items(level, sense.pos, sense.face);
        if (from == null) return false;
        IItemHandler to = null;
        BlockPos dest = null;
        for (int i = 1; i <= FERRY_REACH && to == null; i++) {
            BlockPos p = sense.pos.relative(sense.face, i);
            to = items(level, p, sense.face.getOpposite());
            if (to != null) dest = p;
            else if (level.getBlockState(p).isCollisionShapeFullBlock(level, p)) break;
        }
        if (to == null) return false;
        Vec3 land = ArrayRuntime.faceCentre(dest, sense.face.getOpposite());
        int left = count;
        for (int slot = 0; slot < from.getSlots() && left > 0; slot++) {
            ItemStack can = from.extractItem(slot, left, true);
            if (can.isEmpty()) continue;
            ItemStack rest = ItemHandlerHelper.insertItemStacked(to, can, true);
            int n = can.getCount() - rest.getCount();
            if (n <= 0) continue;
            ItemStack moved = from.extractItem(slot, n, false);
            ItemStack back = ItemHandlerHelper.insertItemStacked(to, moved, false);
            if (!back.isEmpty()) ItemHandlerHelper.insertItemStacked(from, back, false);
            flights.fly(moved, sense.at, land);
            left -= moved.getCount() - back.getCount();
        }
        return left < count;
    }

    // --- farming -------------------------------------------------------------------------------------

    /** Where a farming rune's square is centred: the block in front of the face. */
    private static List<BlockPos> plot(ArrayRuntime.Sense sense, int r) {
        BlockPos c = sense.pos.relative(sense.face);
        List<BlockPos> out = new ArrayList<>();
        for (BlockPos p : BlockPos.betweenClosed(c.offset(-r, -2, -r), c.offset(r, 2, r))) out.add(p.immutable());
        out.sort(java.util.Comparator.comparingDouble(p -> p.distSqr(c)));
        return out;
    }

    static boolean ripe(BlockState s) {
        if (s.getBlock() instanceof CropBlock c) return c.isMaxAge(s);
        if (s.getBlock() instanceof NetherWartBlock) return s.getValue(NetherWartBlock.AGE) >= 3;
        if (s.getBlock() instanceof CocoaBlock) return s.getValue(CocoaBlock.AGE) >= 2;
        if (s.getBlock() instanceof SweetBerryBushBlock) return s.getValue(SweetBerryBushBlock.AGE) >= 3;
        return false;
    }

    /** A crop within {@code r} of the face is fully grown. */
    static boolean anyRipe(ServerLevel level, ArrayRuntime.Sense sense, double r) {
        int ri = (int) Math.max(1, Math.min(MAX_RADIUS, Math.round(r)));
        for (BlockPos p : plot(sense, ri)) if (level.isLoaded(p) && ripe(level.getBlockState(p))) return true;
        return false;
    }

    /** Ripe crops are reaped and replanted (one seed of each kept back); drops go to the carved container. */
    private static boolean harvest(ServerLevel level, ArrayRuntime.Sense sense, int r, Flights flights) {
        IItemHandler into = items(level, sense.pos, sense.face);
        sense.ins.ripeLooked = Long.MIN_VALUE;
        int n = 0;
        for (BlockPos p : plot(sense, r)) {
            if (n >= MAX_PLOTS) break;
            if (!level.isLoaded(p)) continue;
            BlockState s = level.getBlockState(p);
            if (!ripe(s) || !allowed(level, sense.ins.owner, p, s)) continue; // rf295: a claimed field isn't the carver's to reap
            List<ItemStack> drops = new ArrayList<>(Block.getDrops(s, level, p, null));
            BlockState replant;
            if (s.getBlock() instanceof CropBlock c) {
                replant = c.getStateForAge(0);
                keepOne(drops, c.getCloneItemStack(level, p, s));
            } else if (s.getBlock() instanceof NetherWartBlock) {
                replant = s.setValue(NetherWartBlock.AGE, 0);
                keepOne(drops, new ItemStack(net.minecraft.world.item.Items.NETHER_WART));
            } else if (s.getBlock() instanceof CocoaBlock) {
                replant = s.setValue(CocoaBlock.AGE, 0);
                keepOne(drops, new ItemStack(net.minecraft.world.item.Items.COCOA_BEANS));
            } else {
                replant = s.setValue(SweetBerryBushBlock.AGE, 1);
                keepOne(drops, new ItemStack(net.minecraft.world.item.Items.SWEET_BERRIES));
            }
            level.levelEvent(2001, p, Block.getId(s));
            level.setBlock(p, replant, Block.UPDATE_ALL);
            Vec3 from = Vec3.atCenterOf(p);
            for (ItemStack d : drops) {
                if (into == null) Block.popResource(level, p, d);
                else deliver(level, into, d, from, sense.at, flights);
            }
            n++;
        }
        return n > 0;
    }

    /** Takes one {@code seed} out of {@code drops} (the crop keeps it to grow again). */
    static void keepOne(List<ItemStack> drops, ItemStack seed) {
        for (ItemStack d : drops) {
            if (!d.isEmpty() && ItemStack.isSameItem(d, seed)) {
                d.shrink(1);
                return;
            }
        }
    }

    /** Bare farmland is planted from the carved container. */
    private static boolean sow(ServerLevel level, ArrayRuntime.Sense sense, int r, Flights flights) {
        IItemHandler from = items(level, sense.pos, sense.face);
        if (from == null) return false;
        int n = 0;
        for (BlockPos p : plot(sense, r)) {
            if (n >= MAX_PLOTS) break;
            if (!level.isLoaded(p)) continue;
            BlockState soil = level.getBlockState(p);
            BlockPos above = p.above();
            if (!(soil.getBlock() instanceof FarmBlock) || !level.isEmptyBlock(above)) continue;
            if (!allowed(level, sense.ins.owner, above, Blocks.WHEAT.defaultBlockState())) continue; // rf295: nor to plant
            int slot = seedSlot(level, from, soil, p);
            if (slot < 0) continue;
            ItemStack seed = from.extractItem(slot, 1, false);
            if (seed.isEmpty() || !(seed.getItem() instanceof BlockItem bi) || !(bi.getBlock() instanceof IPlantable plant)) continue;
            level.setBlock(above, plant.getPlant(level, above), Block.UPDATE_ALL);
            level.playSound(null, above, SoundEvents.CROP_PLANTED, SoundSource.BLOCKS, 0.8f, 1f);
            flights.fly(seed, sense.at, Vec3.atBottomCenterOf(above));
            n++;
        }
        return n > 0;
    }

    private static int seedSlot(ServerLevel level, IItemHandler from, BlockState soil, BlockPos p) {
        for (int i = 0; i < from.getSlots(); i++) {
            ItemStack s = from.getStackInSlot(i);
            if (s.isEmpty() || !(s.getItem() instanceof BlockItem bi) || !(bi.getBlock() instanceof IPlantable plant)) continue;
            if (plant.getPlantType(level, p.above()) == PlantType.CROP && soil.canSustainPlant(level, p, Direction.UP, plant)) return i;
        }
        return -1;
    }

    // --- crafting ------------------------------------------------------------------------------------

    /** The item framed on the carved block is crafted from the carved container, into it; the frame turns a notch. */
    private static boolean craft(ServerLevel level, ArrayRuntime.Sense sense, Flights flights) {
        IItemHandler box = items(level, sense.pos, sense.face);
        if (box == null) return false;
        ItemFrame frame = null;
        for (ItemFrame f : level.getEntitiesOfClass(ItemFrame.class, new AABB(sense.pos).inflate(0.3))) {
            if (f.getPos().relative(f.getDirection().getOpposite()).equals(sense.pos) && !f.getItem().isEmpty()) {
                frame = f;
                break;
            }
        }
        if (frame == null) return false;
        ItemStack want = frame.getItem();
        for (CraftingRecipe recipe : level.getRecipeManager().getAllRecipesFor(RecipeType.CRAFTING)) {
            ItemStack result = recipe.getResultItem(level.registryAccess());
            if (result.isEmpty() || !ItemStack.isSameItem(result, want)) continue;
            int[] slots = match(box, recipe.getIngredients());
            if (slots == null) continue;
            Vec3 at = frame.position();
            for (int slot : slots) {
                ItemStack used = box.extractItem(slot, 1, false);
                if (used.hasCraftingRemainingItem()) deliver(level, box, used.getCraftingRemainingItem(), at, sense.at, flights);
            }
            deliver(level, box, result.copy(), at, sense.at, flights);
            frame.setRotation(frame.getRotation() + 1);
            level.playSound(null, sense.pos, SoundEvents.ITEM_FRAME_ROTATE_ITEM, SoundSource.BLOCKS, 0.8f, 0.8f);
            level.playSound(null, sense.pos, SoundEvents.WOOD_HIT, SoundSource.BLOCKS, 0.6f, 1.2f);
            return true;
        }
        return false;
    }

    /** One slot per ingredient that can pay for it from {@code box} (each slot as often as it has items), or null. */
    static int[] match(IItemHandler box, List<Ingredient> ingredients) {
        int[] have = new int[box.getSlots()];
        for (int i = 0; i < have.length; i++) have[i] = box.getStackInSlot(i).getCount();
        List<Integer> out = new ArrayList<>();
        for (Ingredient ing : ingredients) {
            if (ing.isEmpty()) continue;
            int found = -1;
            for (int i = 0; i < have.length && found < 0; i++) if (have[i] > 0 && ing.test(box.getStackInSlot(i))) found = i;
            if (found < 0) return null;
            have[found]--;
            out.add(found);
        }
        return out.isEmpty() ? null : out.stream().mapToInt(Integer::intValue).toArray();
    }

    private static void send(ServerLevel level, BlockPos pos, MachineFxPacket msg) {
        ModNetwork.CHANNEL.send(PacketDistributor.TRACKING_CHUNK.with(() -> level.getChunkAt(pos)), msg);
    }
}

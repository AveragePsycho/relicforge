package com.jams.relicforge.rune;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.artifact.ArtifactAwlItem;
import com.jams.relicforge.core.rune.works.Cell;
import com.jams.relicforge.core.rune.works.ConservatorRules;
import com.jams.relicforge.core.rune.works.ConservatorRules.Order;
import com.jams.relicforge.core.rune.works.Shapes;
import com.jams.relicforge.core.rune.works.WorksRules;
import com.jams.relicforge.core.ui.panel.Txt;
import com.jams.relicforge.core.withheld.Reserves;
import com.jams.relicforge.registry.ModBlocks;
import com.jams.relicforge.rune.conserve.PreservedGhostBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.EnderMan;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.AbstractMinecart;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.LeadItem;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.block.piston.PistonStructureResolver;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.EntityMobGriefingEvent;
import net.minecraftforge.event.entity.EntityMountEvent;
import net.minecraftforge.event.entity.EntityTeleportEvent;
import net.minecraftforge.event.entity.living.LivingDestroyBlockEvent;
import net.minecraftforge.event.entity.player.FillBucketEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.event.level.ExplosionEvent;
import net.minecraftforge.event.level.PistonEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Vector3f;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Preservation Orders (Vault dungeons step 2, design "Vault dungeons, the Conservator, and Vaults that hold their ground";
 * numbers in core.rune.works.ConservatorRules). A player's Conservator module keeps an order over its box while it can
 * pay (never binding its carver's side); a House Conservator, or dungeon code through {@link #house}, keeps one that binds
 * everyone. Creative and spectating players are never bound (they build the rooms).
 *
 * <p>Hold works by watching: a block a bound hand would break (a pick, a relic power through Casters.mayEdit, a rune
 * machine asking claim mods) is noted with its block entity, and if by the end of that tick it's gone, its drops never
 * land and a ghost of it stands there to regrow. Blasts are ghosted at once; creatures can't break or take kept blocks.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class Conservators {
    private Conservators() {}

    /** Works setting: the game tick a fallen order may rise again. */
    static final String FALLEN = "conserve_fallen";

    /**
     * One order up: its box, orders, whose it is (null: the House's, binding everyone), its keystone (a player's), and
     * until when it holds without being renewed.
     */
    public record Kept(String key, Reserves.Box box, int orders, @Nullable UUID owner, @Nullable BlockPos keystone, @Nullable Direction face,
                       long until) {
        boolean has(Order o) {
            return ConservatorRules.has(orders, o);
        }
    }

    private static final Map<ResourceKey<Level>, Map<String, Kept>> KEPT = new HashMap<>();

    /** A block a bound hand was about to break, checked at the end of the tick. */
    private record Watch(BlockState was, @Nullable CompoundTag entity, boolean placed, String kept, long tick) {}

    private static final Map<ResourceKey<Level>, Map<Long, Watch>> WATCHED = new HashMap<>();

    /** A block placed under Plumb: when it creaks and crumbles. */
    private record Plumbed(BlockPos pos, BlockState placed, long at) {}

    private static final Map<ResourceKey<Level>, List<Plumbed>> PLUMBED = new HashMap<>();

    /** Relic powers asking whether they may change a block (Casters.mayEdit): Bar and Plumb let their own blocks be. */
    private static int asking;

    /** Last bell each player rang on a kept block. */
    private static final Map<UUID, Long> RUNG = new HashMap<>();

    /** Whose ground a carver's order may stand on, checked now and then (key to game tick it's good until). */
    private static final Map<String, Long> GROUND = new HashMap<>();

    // --- the module's cycle ----------------------------------------------------------------------------------

    static void run(WorksRuntime.Cycle c, WorksRuntime.Node n) {
        ModuleState m = n.ins.module;
        Inscription ins = n.ins;
        String key = key(n);
        if (fallen(ins) > c.now) {
            down(c, key, m, "works.relicforge.status.conserve_fallen");
            return;
        }
        int orders = orders(ins);
        if (orders == 0) {
            down(c, key, m, "works.relicforge.status.conserve_none");
            return;
        }
        if (!n.on(c.level, c.now)) {
            down(c, key, m, "works.relicforge.status.gated");
            return;
        }
        Reserves.Box box = box(m.shape);
        if (!ground(c.level, key, ins.owner, box, c.now)) {
            down(c, key, m, "works.relicforge.status.conserve_ground");
            return;
        }
        if (clash(c.level, key, ins.owner, box)) {
            down(c, key, m, "works.relicforge.status.conserve_overlap");
            return;
        }
        double cost = ConservatorRules.upkeep(orders, box.volume()) * WorksRules.CYCLE_TICKS / 20.0 * WritService.blots(ins);
        if (ins.charge < cost) {
            fall(c.level, ins);
            down(c, key, m, "works.relicforge.status.conserve_fallen");
            c.level.playSound(null, n.pos, SoundEvents.BEACON_DEACTIVATE, SoundSource.BLOCKS, 1f, 0.7f);
            return;
        }
        double before = ins.charge;
        ins.charge -= cost;
        c.data.setDirty();
        WorksRuntime.syncCharge(c, n, before);
        put(c.level, new Kept(key, box, orders, ins.owner, n.pos, n.dir, c.now + 2L * WorksRules.CYCLE_TICKS));
        m.status = "works.relicforge.status.conserving";
        show(c.level, box, orders);
    }

    /** It's broken, cracked or out of shape this cycle: its order drops. */
    static void idle(WorksRuntime.Cycle c, WorksRuntime.Node n) {
        lift(c.level, key(n));
    }

    private static void down(WorksRuntime.Cycle c, String key, ModuleState m, String why) {
        m.status = why;
        lift(c.level, key);
    }

    private static String key(WorksRuntime.Node n) {
        return "works:" + n.id;
    }

    /** The box a formed Conservator keeps: round its plinth's middle (one below the block its shape works in). */
    static Reserves.Box box(Shapes.Shape s) {
        Cell mid = s.space().iterator().next();
        return ConservatorRules.box(mid.x(), mid.y() - 1, mid.z(), ConservatorRules.half(s.tier(), s.size()));
    }

    static int orders(Inscription ins) {
        int bits = 0;
        for (Order o : Order.values()) if ("true".equals(ins.settings.get(ConservatorRules.SETTING + o.id()))) bits |= o.bit();
        return bits;
    }

    private static long fallen(Inscription ins) {
        return (long) com.jams.relicforge.core.rune.works.WorksPanel.number(ins.settings.get(FALLEN), 0);
    }

    private static void fall(ServerLevel level, Inscription ins) {
        ins.settings.put(FALLEN, Long.toString(level.getGameTime() + ConservatorRules.FALL_TICKS));
        InscriptionData.get(level).setDirty();
    }

    /** Whether its carver may build at its box's corners and middle (as a rune machine asks claim mods), checked every 10 s. */
    private static boolean ground(ServerLevel level, String key, UUID owner, Reserves.Box b, long now) {
        Long good = GROUND.get(key);
        if (good != null && good > now) return true;
        int[] xs = {b.minX(), b.maxX()}, ys = {b.minY(), b.maxY()}, zs = {b.minZ(), b.maxZ()};
        List<BlockPos> ask = new ArrayList<>();
        for (int x : xs) for (int y : ys) for (int z : zs) ask.add(new BlockPos(x, y, z));
        ask.add(new BlockPos((b.minX() + b.maxX()) / 2, (b.minY() + b.maxY()) / 2, (b.minZ() + b.maxZ()) / 2));
        for (BlockPos p : ask) {
            if (!level.isLoaded(p) || !level.isInWorldBounds(p)) continue;
            if (!Machines.allowed(level, owner, p, null)) {
                GROUND.remove(key);
                return false;
            }
        }
        GROUND.put(key, now + 200);
        return true;
    }

    /** Whether its box meets another's order: the House's, or a carver's not on its side. */
    private static boolean clash(ServerLevel level, String key, UUID owner, Reserves.Box box) {
        Map<String, Kept> all = KEPT.get(level.dimension());
        if (all == null) return false;
        long now = level.getGameTime();
        for (Kept k : all.values()) {
            if (k.key.equals(key) || k.until < now || !ConservatorRules.meet(k.box, box)) continue;
            if (k.owner == null) return true;
            if (!k.owner.equals(owner) && !com.jams.relicforge.party.Crews.of(level.getServer()).same(owner, k.owner)) return true;
        }
        return false;
    }

    // --- orders up ----------------------------------------------------------------------------------------------

    private static void put(ServerLevel level, Kept k) {
        KEPT.computeIfAbsent(level.dimension(), d -> new LinkedHashMap<>()).put(k.key, k);
    }

    /**
     * A House order (dungeons, House Conservators): binds everyone in {@code box} to {@code orders} until game tick
     * {@code until} ({@link Long#MAX_VALUE} for a standing order), renewed by calling again.
     */
    public static void house(ServerLevel level, String key, Reserves.Box box, int orders, long until) {
        put(level, new Kept(key, box, orders & ConservatorRules.ALL, null, null, null, until));
    }

    /** An order drops. */
    public static void lift(ServerLevel level, String key) {
        Map<String, Kept> all = KEPT.get(level.dimension());
        if (all != null) all.remove(key);
    }

    /** Every order up in {@code level} (for its command). */
    public static List<Kept> kept(ServerLevel level) {
        Map<String, Kept> all = KEPT.get(level.dimension());
        return all == null ? List.of() : List.copyOf(all.values());
    }

    /** The order over {@code pos} keeping {@code o} that binds {@code who} (null: no one in particular), or null. */
    @Nullable
    public static Kept binding(Level level, BlockPos pos, Order o, @Nullable Entity who) {
        if (!(level instanceof ServerLevel sl)) return null;
        Map<String, Kept> all = KEPT.get(sl.dimension());
        if (all == null || all.isEmpty()) return null;
        if (who instanceof Player p && (p.isCreative() || p.isSpectator())) return null;
        long now = sl.getGameTime();
        for (Kept k : all.values()) {
            if (k.until < now || !k.has(o) || !k.box.contains(pos.getX(), pos.getY(), pos.getZ())) continue;
            if (k.owner != null && who != null && WorksAllies.ally(sl.getServer(), k.owner, who)) continue;
            return k;
        }
        return null;
    }

    private static boolean any(Level level) {
        if (!(level instanceof ServerLevel sl)) return false;
        Map<String, Kept> all = KEPT.get(sl.dimension());
        return all != null && !all.isEmpty();
    }

    /** Something turned aside: a carver's keystone pays, and its order falls if it can't. The House never runs dry. */
    private static void strain(ServerLevel level, Kept k, double cost) {
        if (k.owner == null || k.keystone == null) return;
        Inscription ins = InscriptionData.get(level).get(k.keystone, k.face);
        if (ins == null) return;
        ins.charge = Math.max(0, ins.charge - cost);
        InscriptionData.get(level).setDirty();
        if (ins.charge <= 0) {
            fall(level, ins);
            lift(level, k.key);
            level.playSound(null, k.keystone, SoundEvents.BEACON_DEACTIVATE, SoundSource.BLOCKS, 1.5f, 0.6f);
        }
    }

    // --- Hold: breaking -----------------------------------------------------------------------------------------

    /** Casters.mayEdit wraps its questions in this, so Bar and Plumb know a relic power's own blocks. */
    public static boolean asking(java.util.function.BooleanSupplier ask) {
        asking++;
        try {
            return ask.getAsBoolean();
        } finally {
            asking--;
        }
    }

    /** A creature's power (Casters.mayEdit, no player) may change {@code pos}: under Hold, it regrows. */
    public static void asked(ServerLevel level, @Nullable Entity actor, BlockPos pos) {
        Kept k = binding(level, pos, Order.HOLD, actor);
        if (k != null) watch(level, pos, k);
    }

    private static void watch(ServerLevel level, BlockPos pos, Kept k) {
        BlockState s = level.getBlockState(pos);
        if (!keepable(level, pos, s)) return;
        Map<Long, Watch> w = WATCHED.computeIfAbsent(level.dimension(), d -> new HashMap<>());
        if (w.containsKey(pos.asLong())) return;
        BlockEntity be = level.getBlockEntity(pos);
        boolean placed = com.jams.relicforge.realm.PlacedBlocks.get(level).placed(pos);
        w.put(pos.asLong(), new Watch(s, be == null ? null : be.saveWithoutMetadata(), placed, k.key, level.getGameTime()));
        // A door's other half, a bed's other end, a tall plant's top: they go with it.
        for (Direction d : Direction.values()) {
            BlockPos q = pos.relative(d);
            BlockState t = level.getBlockState(q);
            if (t.is(s.getBlock()) && !w.containsKey(q.asLong()) && k.box.contains(q.getX(), q.getY(), q.getZ())) {
                BlockEntity qe = level.getBlockEntity(q);
                w.put(q.asLong(), new Watch(t, qe == null ? null : qe.saveWithoutMetadata(),
                        com.jams.relicforge.realm.PlacedBlocks.get(level).placed(q), k.key, level.getGameTime()));
            }
        }
    }

    /** A block an order keeps: anything solid or standing that can be broken at all (not air, fluid, or a ghost). */
    private static boolean keepable(ServerLevel level, BlockPos pos, BlockState s) {
        return !s.isAir() && !(s.getBlock() instanceof LiquidBlock) && !s.is(ModBlocks.PRESERVED_GHOST.get()) && s.getDestroySpeed(level, pos) >= 0;
    }

    /** Leaves a ghost of {@code was} at {@code pos}, dropping nothing, to regrow. */
    static void ghost(ServerLevel level, BlockPos pos, BlockState was, @Nullable CompoundTag entity, boolean placed) {
        // The block entity goes first, so a chest spills nothing.
        level.removeBlockEntity(pos);
        level.setBlock(pos, ModBlocks.PRESERVED_GHOST.get().defaultBlockState(), Block.UPDATE_ALL | Block.UPDATE_SUPPRESS_DROPS);
        if (level.getBlockEntity(pos) instanceof PreservedGhostBlockEntity g) {
            g.setup(was, entity, level.getGameTime() + ConservatorRules.REGROW_TICKS, placed);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onBreak(BlockEvent.BreakEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !any(level)) return;
        Kept k = binding(level, event.getPos(), Order.HOLD, event.getPlayer());
        if (k == null) return;
        event.setExpToDrop(0);
        watch(level, event.getPos(), k);
    }

    /** What a watched block drops (its loot, a chest's contents, its experience) never lands. */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onJoin(EntityJoinLevelEvent event) {
        if (!(event.getEntity() instanceof ItemEntity || event.getEntity() instanceof ExperienceOrb)) return;
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        Map<Long, Watch> w = WATCHED.get(level.dimension());
        if (w == null || w.isEmpty()) return;
        BlockPos at = event.getEntity().blockPosition();
        Watch watch = w.get(at.asLong());
        if (watch == null || watch.tick != level.getGameTime()) return;
        if (level.getBlockState(at) != watch.was) event.setCanceled(true);
    }

    /** Hold under a blast: kept blocks are ghosted rather than blown. */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onExplode(ExplosionEvent.Detonate event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !any(level)) return;
        Entity by = event.getExplosion().getIndirectSourceEntity();
        Map<Kept, Integer> paid = new HashMap<>();
        event.getAffectedBlocks().removeIf(pos -> {
            Kept k = binding(level, pos, Order.HOLD, by);
            if (k == null) return false;
            BlockState s = level.getBlockState(pos);
            if (!keepable(level, pos, s)) return true;
            BlockEntity be = level.getBlockEntity(pos);
            ghost(level, pos, s, be == null ? null : be.saveWithoutMetadata(), com.jams.relicforge.realm.PlacedBlocks.get(level).placed(pos));
            paid.merge(k, 1, Integer::sum);
            return true;
        });
        paid.forEach((k, n) -> strain(level, k, n * ConservatorRules.BLAST_COST));
    }

    /** Hold slows mining four times over. */
    @SubscribeEvent
    public static void onBreakSpeed(PlayerEvent.BreakSpeed event) {
        Player p = event.getEntity();
        if (p.level().isClientSide() || !any(p.level())) return;
        event.getPosition().ifPresent(pos -> {
            if (binding(p.level(), pos, Order.HOLD, p) != null) event.setNewSpeed(event.getNewSpeed() / ConservatorRules.MINE_SLOW);
        });
    }

    /** A kept block rings like a struck bell when someone starts on it. */
    @SubscribeEvent
    public static void onLeftClick(PlayerInteractEvent.LeftClickBlock event) {
        if (event.getAction() != PlayerInteractEvent.LeftClickBlock.Action.START || !(event.getLevel() instanceof ServerLevel level) || !any(level)) return;
        Player p = event.getEntity();
        if (binding(level, event.getPos(), Order.HOLD, p) == null || level.getBlockState(event.getPos()).isAir()) return;
        long now = level.getGameTime();
        Long last = RUNG.get(p.getUUID());
        if (last != null && now - last < 10) return;
        RUNG.put(p.getUUID(), now);
        BlockPos pos = event.getPos();
        level.playSound(null, pos, SoundEvents.BELL_BLOCK, SoundSource.BLOCKS, 0.35f, 1.6f + level.random.nextFloat() * 0.2f);
    }

    /** Hold and Fix: creatures don't break or take kept blocks (a Wither, a Ravager, the dragon). */
    @SubscribeEvent
    public static void onCreatureBreak(LivingDestroyBlockEvent event) {
        Level level = event.getEntity().level();
        if (!any(level)) return;
        if (binding(level, event.getPos(), Order.HOLD, event.getEntity()) != null || binding(level, event.getPos(), Order.FIX, event.getEntity()) != null) {
            event.setCanceled(true);
        }
    }

    /** Fix: an Enderman near a kept box doesn't take blocks (or set them down). */
    @SubscribeEvent
    public static void onGriefing(EntityMobGriefingEvent event) {
        if (!(event.getEntity() instanceof EnderMan e) || !any(e.level())) return;
        BlockPos at = e.blockPosition();
        for (BlockPos p : new BlockPos[] {at, at.above(), at.offset(2, 0, 0), at.offset(-2, 0, 0), at.offset(0, 0, 2), at.offset(0, 0, -2)}) {
            if (binding(e.level(), p, Order.FIX, e) != null) {
                event.setResult(Event.Result.DENY);
                return;
            }
        }
    }

    // --- Bar, Plumb, Unsnared: placing ---------------------------------------------------------------------------

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onPlace(BlockEvent.EntityPlaceEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !any(level)) return;
        BlockPos pos = event.getPos();
        Entity who = event.getEntity();
        BlockState placed = event.getPlacedBlock();
        if (placed.is(Blocks.COBWEB)) {
            Kept k = binding(level, pos, Order.UNSNARED, who);
            if (k != null) {
                event.setCanceled(true);
                strain(level, k, ConservatorRules.REFUSE_COST);
                return;
            }
        }
        // A relic power's own short-lived blocks go in (Hold still keeps what they'd replace).
        if (asking > 0) return;
        Kept bar = binding(level, pos, Order.BAR, who);
        if (bar != null) {
            event.setCanceled(true);
            strain(level, bar, ConservatorRules.REFUSE_COST);
            return;
        }
        // Plumb: only what's really been set down (claim checks post this event too, with nothing placed).
        if (binding(level, pos, Order.PLUMB, who) != null && level.getBlockState(pos) == placed) {
            PLUMBED.computeIfAbsent(level.dimension(), d -> new ArrayList<>())
                    .add(new Plumbed(pos.immutable(), placed, level.getGameTime() + ConservatorRules.PLUMB_TICKS));
        }
    }

    // --- Dam ------------------------------------------------------------------------------------------------------

    /** Dam: no bucket poured inside. */
    @SubscribeEvent
    public static void onBucket(FillBucketEvent event) {
        Level level = event.getLevel();
        if (!any(level) || !(event.getEmptyBucket().getItem() instanceof BucketItem bucket) || bucket.getFluid() == Fluids.EMPTY) return;
        HitResult hit = event.getTarget();
        if (!(hit instanceof BlockHitResult b) || b.getType() != HitResult.Type.BLOCK) return;
        for (BlockPos p : new BlockPos[] {b.getBlockPos(), b.getBlockPos().relative(b.getDirection())}) {
            Kept k = binding(level, p, Order.DAM, event.getEntity());
            if (k != null) {
                event.setCanceled(true);
                strain((ServerLevel) level, k, ConservatorRules.REFUSE_COST);
                return;
            }
        }
    }

    /** Dam: fluid creeping in at its box's shell, fed from outside, is taken back out. */
    private static void dam(ServerLevel level, Kept k) {
        Reserves.Box b = k.box;
        if (ConservatorRules.shellSize(b) > ConservatorRules.DAM_SHELL_MOST) return;
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        int took = 0;
        for (int y = b.minY(); y <= b.maxY(); y++) {
            if (y < level.getMinBuildHeight() || y >= level.getMaxBuildHeight()) continue;
            boolean capY = y == b.minY() || y == b.maxY();
            for (int z = b.minZ(); z <= b.maxZ(); z++) {
                boolean capZ = z == b.minZ() || z == b.maxZ();
                for (int x = b.minX(); x <= b.maxX(); x++) {
                    if (!capY && !capZ && x != b.minX() && x != b.maxX()) {
                        x = b.maxX() - 1;
                        continue;
                    }
                    p.set(x, y, z);
                    if (!level.isLoaded(p)) continue;
                    FluidState f = level.getFluidState(p);
                    if (f.isEmpty() || !fedFromOutside(level, b, p, f)) continue;
                    BlockState s = level.getBlockState(p);
                    if (s.getBlock() instanceof LiquidBlock) level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
                    else if (s.hasProperty(BlockStateProperties.WATERLOGGED)) level.setBlock(p, s.setValue(BlockStateProperties.WATERLOGGED, false), Block.UPDATE_ALL);
                    else continue;
                    took++;
                }
            }
        }
        if (took > 0) strain(level, k, took * ConservatorRules.DAM_COST);
    }

    private static boolean fedFromOutside(ServerLevel level, Reserves.Box b, BlockPos p, FluidState f) {
        for (Direction d : Direction.values()) {
            BlockPos q = p.relative(d);
            if (b.contains(q.getX(), q.getY(), q.getZ())) continue;
            if (level.isLoaded(q) && level.getFluidState(q).getType().isSame(f.getType())) return true;
        }
        return false;
    }

    // --- Fix: pistons ---------------------------------------------------------------------------------------------

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onPiston(PistonEvent.Pre event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !any(level)) return;
        List<BlockPos> touched = new ArrayList<>();
        touched.add(event.getFaceOffsetPos());
        PistonStructureResolver moving = event.getStructureHelper();
        if (moving != null && moving.resolve()) {
            Direction dir = moving.getPushDirection();
            for (BlockPos p : moving.getToPush()) {
                touched.add(p);
                touched.add(p.relative(dir));
            }
            touched.addAll(moving.getToDestroy());
        }
        for (BlockPos p : touched) {
            if (binding(level, p, Order.FIX, null) != null) {
                event.setCanceled(true);
                return;
            }
        }
    }

    // --- Bolt -----------------------------------------------------------------------------------------------------

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onTeleport(EntityTeleportEvent event) {
        if (!(event instanceof EntityTeleportEvent.EnderPearl || event instanceof EntityTeleportEvent.ChorusFruit
                || event instanceof EntityTeleportEvent.EnderEntity)) return;
        Entity e = event.getEntity();
        if (!(e.level() instanceof ServerLevel level) || !any(level)) return;
        BlockPos to = BlockPos.containing(event.getTargetX(), event.getTargetY(), event.getTargetZ());
        Kept k = binding(level, to, Order.BOLT, e);
        if (k == null) return;
        event.setCanceled(true);
        level.playSound(null, to, SoundEvents.CHORUS_FRUIT_TELEPORT, SoundSource.PLAYERS, 0.8f, 0.5f);
        level.playSound(null, e.blockPosition(), SoundEvents.SHIELD_BLOCK, SoundSource.PLAYERS, 0.6f, 0.6f);
        strain(level, k, ConservatorRules.PEARL_COST);
    }

    // --- Unsnared -------------------------------------------------------------------------------------------------

    @SubscribeEvent
    public static void onLeash(PlayerInteractEvent.EntityInteract event) {
        if (!(event.getItemStack().getItem() instanceof LeadItem) || !(event.getTarget() instanceof Mob mob) || !any(event.getLevel())) return;
        Kept k = binding(event.getLevel(), mob.blockPosition(), Order.UNSNARED, event.getEntity());
        if (k == null) return;
        event.setCanceled(true);
        event.setCancellationResult(net.minecraft.world.InteractionResult.FAIL);
        strain((ServerLevel) event.getLevel(), k, ConservatorRules.REFUSE_COST);
    }

    @SubscribeEvent
    public static void onMount(EntityMountEvent event) {
        if (!event.isMounting() || event.getEntityMounting() instanceof Player) return;
        Entity vehicle = event.getEntityBeingMounted();
        if (!(vehicle instanceof Boat || vehicle instanceof AbstractMinecart) || !(event.getLevel() instanceof ServerLevel level) || !any(level)) return;
        Kept k = binding(level, vehicle.blockPosition(), Order.UNSNARED, event.getEntityMounting());
        if (k != null) event.setCanceled(true);
    }

    // --- every tick -------------------------------------------------------------------------------------------------

    @SubscribeEvent
    public static void onTick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.level instanceof ServerLevel level)) return;
        long now = level.getGameTime();
        Map<Long, Watch> w = WATCHED.get(level.dimension());
        if (w != null && !w.isEmpty()) {
            Map<String, Kept> all = KEPT.getOrDefault(level.dimension(), Map.of());
            Map<Kept, Integer> paid = new HashMap<>();
            for (Map.Entry<Long, Watch> e : List.copyOf(w.entrySet())) {
                BlockPos pos = BlockPos.of(e.getKey());
                Watch watch = e.getValue();
                BlockState now2 = level.getBlockState(pos);
                if (!now2.is(watch.was.getBlock()) && !now2.is(ModBlocks.PRESERVED_GHOST.get()) && level.isLoaded(pos)) {
                    ghost(level, pos, watch.was, watch.entity, watch.placed);
                    Kept k = all.get(watch.kept);
                    if (k != null) paid.merge(k, 1, Integer::sum);
                }
            }
            w.clear();
            paid.forEach((k, n) -> strain(level, k, n * ConservatorRules.REGROW_COST));
        }
        List<Plumbed> plumbed = PLUMBED.get(level.dimension());
        if (plumbed != null && !plumbed.isEmpty()) {
            for (Iterator<Plumbed> it = plumbed.iterator(); it.hasNext(); ) {
                Plumbed p = it.next();
                if (now == p.at - ConservatorRules.CREAK_BEFORE && level.getBlockState(p.pos) == p.placed) {
                    level.playSound(null, p.pos, SoundEvents.SCAFFOLDING_BREAK, SoundSource.BLOCKS, 0.9f, 0.5f);
                }
                if (now < p.at) continue;
                it.remove();
                if (level.isLoaded(p.pos) && level.getBlockState(p.pos) == p.placed) level.destroyBlock(p.pos, true);
            }
        }
        Map<String, Kept> all = KEPT.get(level.dimension());
        if (all == null || all.isEmpty()) return;
        if (now % 4 == 0) {
            for (Kept k : List.copyOf(all.values())) if (k.until >= now && k.has(Order.DAM)) dam(level, k);
        }
        if (now % 20 == 0) {
            all.values().removeIf(k -> k.until < now);
            for (Kept k : all.values()) if (k.owner == null) show(level, k.box, k.orders);
        }
        if (now % 1200 == 0) RUNG.clear();
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        KEPT.clear();
        WATCHED.clear();
        PLUMBED.clear();
        RUNG.clear();
        GROUND.clear();
    }

    // --- its line on the ground ------------------------------------------------------------------------------------

    private static final DustParticleOptions LINE = new DustParticleOptions(new Vector3f(0.92f, 0.86f, 0.62f), 0.6f);

    /**
     * Its box's edge, drawn as a faint line at a player's feet: for anyone holding an awl inside or near it, or standing
     * within a few blocks of its side.
     */
    private static void show(ServerLevel level, Reserves.Box b, int orders) {
        for (ServerPlayer p : level.players()) {
            double px = p.getX(), py = p.getY(), pz = p.getZ();
            if (px < b.minX() - 16 || px > b.maxX() + 17 || pz < b.minZ() - 16 || pz > b.maxZ() + 17) continue;
            if (py < b.minY() - 4 || py > b.maxY() + 4) continue;
            boolean awl = p.getMainHandItem().getItem() instanceof ArtifactAwlItem || p.getOffhandItem().getItem() instanceof ArtifactAwlItem;
            double edge = Math.min(Math.min(Math.abs(px - b.minX()), Math.abs(px - (b.maxX() + 1))), Math.min(Math.abs(pz - b.minZ()), Math.abs(pz - (b.maxZ() + 1))));
            if (!awl && edge > 3) continue;
            double y = Math.max(b.minY(), Math.min(b.maxY() + 1, Math.floor(py))) + 0.05;
            int reach = 8;
            for (int i = -reach; i <= reach; i += 1) {
                double x = Math.floor(px) + i + 0.5, z = Math.floor(pz) + i + 0.5;
                if (x >= b.minX() && x <= b.maxX() + 1) {
                    level.sendParticles(p, LINE, false, x, y, b.minZ(), 1, 0, 0, 0, 0);
                    level.sendParticles(p, LINE, false, x, y, b.maxZ() + 1, 1, 0, 0, 0, 0);
                }
                if (z >= b.minZ() && z <= b.maxZ() + 1) {
                    level.sendParticles(p, LINE, false, b.minX(), y, z, 1, 0, 0, 0, 0);
                    level.sendParticles(p, LINE, false, b.maxX() + 1, y, z, 1, 0, 0, 0, 0);
                }
            }
        }
    }

    // --- its page ------------------------------------------------------------------------------------------------

    static void notes(ServerLevel level, Inscription ins, ModuleState m, List<Map<String, Object>> notes) {
        if (m.shape == null || !m.shape.ok()) return;
        Reserves.Box b = box(m.shape);
        int across = b.maxX() - b.minX() + 1;
        notes.add(Txt.of("works.relicforge.note.conserve_box", (double) across, (double) across, (double) across));
        int orders = orders(ins);
        if (orders != 0) notes.add(Txt.of("works.relicforge.note.conserve_upkeep", Math.round(ConservatorRules.upkeep(orders, b.volume()) * 10) / 10.0));
        long fallen = fallen(ins);
        if (fallen > level.getGameTime()) notes.add(Txt.of("works.relicforge.note.conserve_fallen", (double) ((fallen - level.getGameTime()) / 20)));
    }
}

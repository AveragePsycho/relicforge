package com.jams.relicforge.withheld.refiling;

import com.jams.relicforge.cast.SceneFx;
import com.jams.relicforge.core.visual.SceneLook;
import com.jams.relicforge.core.visual.SceneVerb;
import com.jams.relicforge.RelicForge;
import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.Casters;
import com.jams.relicforge.cast.EffectPrimitives;
import com.jams.relicforge.cast.PressBindings;
import com.jams.relicforge.cast.Targeting;
import com.jams.relicforge.core.cast.CastBindings;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.rite.RefileRite;
import com.jams.relicforge.core.rite.Rite;
import com.jams.relicforge.core.withheld.RefilingRules;
import com.jams.relicforge.effect.RelicScheduler;
import com.jams.relicforge.effect.RelicSounds;
import com.jams.relicforge.registry.ModBlocks;
import com.jams.relicforge.rite.RiteHandler;
import com.jams.relicforge.support.Allies;
import com.jams.relicforge.withheld.Vaults;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Re-filing in play (core.rite.RefileRite, Withheld Index S7). Each bearer's two folders (in memory): a cast at a block
 * marks the cube round it, a second cast another, and with both marked a cast swaps them whole: blocks (each change
 * asked of Casters.mayEdit, nothing with a block entity, nothing unbreakable, nothing in a Vault), creatures and items.
 * Swapped blocks drift back after 30 s wherever they're still as the swap left them. A Mythic sneak-cast with no folders
 * is Misfile: the cube you aim at is a room of the Lobby for ten seconds, and what's in it is shut in.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class RefilingService {
    private RefilingService() {}

    static final class Folders {
        BlockPos a, b;
        int half;
        net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> dim;
    }

    private static final Map<UUID, Folders> FOLDERS = new ConcurrentHashMap<>();

    /** Blocks waiting to drift back: where, what was there, what the swap put. */
    record Drift(ServerLevel level, List<BlockPos> at, List<BlockState> was, List<BlockState> put) {}

    private static final List<Drift> DRIFTS = new ArrayList<>();
    private static final int INK = 0xD9CC99;

    public static final RiteHandler HANDLER = new RiteHandler() {
        @Override
        public Targeting.Hit cast(CastContext ctx, Rite rite) {
            if (!(ctx.caster() instanceof ServerPlayer p) || ctx.echo() || ctx.depth() > 0) return Targeting.Hit.none();
            String action = PressBindings.taken(p, ctx.genome());
            com.jams.relicforge.advancement.CodeAdvancements.award(p, "cornerstones/root");
            ServerLevel level = p.serverLevel();
            Folders f = FOLDERS.get(p.getUUID());
            if (f != null && f.dim != level.dimension()) {
                FOLDERS.remove(p.getUUID());
                f = null;
            }
            if (RefileRite.CLEAR.equals(action)) {
                FOLDERS.remove(p.getUUID());
                RelicSounds.play(level, p.getX(), p.getY(), p.getZ(), SoundEvents.BOOK_PUT, SoundSource.PLAYERS, 1f, 0.7f);
                return Targeting.Hit.none();
            }
            BlockPos aimed = aimed(p, rite.integer("reach", 16));
            if (RefileRite.MISFILE.equals(action) && rite.flag("misfile")) {
                if (aimed != null && misfile(ctx, p, aimed.above(RefilingRules.MISFILE_HALF)))
                    com.jams.relicforge.advancement.CodeAdvancements.award(p, "cornerstones/refile_mythic");
                return Targeting.Hit.none();
            }
            if (f != null && f.a != null && f.b != null) {
                if (swap(ctx, p, f)) {
                    com.jams.relicforge.advancement.CodeAdvancements.award(p, "cornerstones/refile");
                    FOLDERS.remove(p.getUUID());
                }
                return Targeting.Hit.none();
            }
            if (aimed == null) {
                RelicSounds.play(level, p.getX(), p.getY(), p.getZ(), SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 0.6f, 0.5f);
                return Targeting.Hit.none();
            }
            if (f == null) {
                f = new Folders();
                f.dim = level.dimension();
                FOLDERS.put(p.getUUID(), f);
            }
            f.half = rite.integer("half", 1);
            if (f.a == null) f.a = aimed;
            else if (!RefilingRules.overlap(new int[]{f.a.getX(), f.a.getY(), f.a.getZ()}, new int[]{aimed.getX(), aimed.getY(), aimed.getZ()}, f.half)) f.b = aimed;
            outline(level, aimed, f.half);
            RelicSounds.play(level, aimed.getX(), aimed.getY(), aimed.getZ(), SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 1f, f.b != null ? 1.2f : 0.9f);
            return Targeting.Hit.none();
        }

        @Override
        public List<CastBindings.Action> actions(ServerPlayer player, RelicGenome genome, Rite rite) {
            Folders f = FOLDERS.get(player.getUUID());
            boolean marked = f != null && f.a != null, both = marked && f.b != null;
            return RefileRite.actions(marked, both, rite.flag("misfile"));
        }

        @Override
        public com.jams.relicforge.core.ui.panel.Page panel(ServerPlayer player, net.minecraft.world.item.ItemStack stack, RelicGenome genome,
                Rite rite, Map<String, String> view) {
            Folders f = FOLDERS.get(player.getUUID());
            if (f != null && f.dim != player.level().dimension()) f = null;
            List<int[]> rooms = new ArrayList<>();
            String here = player.level().dimension().location().toString();
            for (Room r : rooms(stack)) {
                int dist = r.dim().equals(here) ? (int) Math.round(Math.sqrt(player.blockPosition().distSqr(r.at()))) : -1;
                rooms.add(new int[] {r.at().getX(), r.at().getY(), r.at().getZ(), dist});
            }
            int half = f != null ? f.half : rite.integer("half", 1);
            return com.jams.relicforge.core.withheld.WithheldPages.indexOfRooms(f == null || f.a == null ? null : xyz(f.a),
                    f == null || f.b == null ? null : xyz(f.b), half, rooms, RefilingRules.rooms(rite.integer("half", 1)));
        }

        @Override
        public void apply(ServerPlayer player, net.minecraft.world.item.ItemStack stack, RelicGenome genome, Rite rite,
                com.jams.relicforge.core.ui.panel.PanelAction action, Map<String, String> view) {
            String w = action.widget();
            ServerLevel level = player.serverLevel();
            Folders f = FOLDERS.get(player.getUUID());
            if (f != null && f.dim != level.dimension()) {
                FOLDERS.remove(player.getUUID());
                f = null;
            }
            List<Room> rooms = new ArrayList<>(rooms(stack));
            if (w.equals(com.jams.relicforge.core.withheld.WithheldPages.CLEAR)) {
                FOLDERS.remove(player.getUUID());
                RelicSounds.play(level, player.getX(), player.getY(), player.getZ(), SoundEvents.BOOK_PUT, SoundSource.PLAYERS, 1f, 0.7f);
            } else if (w.equals(com.jams.relicforge.core.withheld.WithheldPages.FILE_A)) {
                if (f == null || f.a == null || rooms.size() >= RefilingRules.rooms(rite.integer("half", 1))) return;
                rooms.add(new Room(level.dimension().location().toString(), f.a.immutable()));
                saveRooms(stack, rooms);
                RelicSounds.play(level, player.getX(), player.getY(), player.getZ(), SoundEvents.BOOK_PUT, SoundSource.PLAYERS, 1f, 1.2f);
            } else {
                boolean open = w.startsWith(com.jams.relicforge.core.withheld.WithheldPages.OPEN);
                String prefix = open ? com.jams.relicforge.core.withheld.WithheldPages.OPEN : com.jams.relicforge.core.withheld.WithheldPages.FORGET;
                if (!w.startsWith(prefix)) return;
                int i;
                try {
                    i = Integer.parseInt(w.substring(prefix.length()));
                } catch (NumberFormatException e) {
                    return;
                }
                if (i < 0 || i >= rooms.size()) return;
                if (!open) {
                    rooms.remove(i);
                    saveRooms(stack, rooms);
                    return;
                }
                Room r = rooms.get(i);
                if (!r.dim().equals(level.dimension().location().toString())
                        || player.blockPosition().distSqr(r.at()) > (double) RefilingRules.ROOM_REACH * RefilingRules.ROOM_REACH) return;
                if (f == null) {
                    f = new Folders();
                    f.dim = level.dimension();
                    f.half = rite.integer("half", 1);
                    FOLDERS.put(player.getUUID(), f);
                }
                if (f.a == null) f.a = r.at();
                else if (f.b == null && !RefilingRules.overlap(xyz(f.a), xyz(r.at()), f.half)) f.b = r.at();
                else return;
                outline(level, r.at(), f.half);
                RelicSounds.play(level, player.getX(), player.getY(), player.getZ(), SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 1f, 1.1f);
            }
        }
    };

    // --- the Index of Rooms -------------------------------------------------------------------------------------------

    /** A filed room: its dimension and its folder's centre. */
    record Room(String dim, BlockPos at) {}

    static final String ROOMS = "RelicRooms";

    static List<Room> rooms(net.minecraft.world.item.ItemStack stack) {
        net.minecraft.nbt.CompoundTag tag = stack.getTag();
        if (tag == null) return List.of();
        List<Room> out = new ArrayList<>();
        for (net.minecraft.nbt.Tag t : tag.getList(ROOMS, net.minecraft.nbt.Tag.TAG_COMPOUND)) {
            net.minecraft.nbt.CompoundTag c = (net.minecraft.nbt.CompoundTag) t;
            out.add(new Room(c.getString("Dim"), BlockPos.of(c.getLong("At"))));
        }
        return out;
    }

    static void saveRooms(net.minecraft.world.item.ItemStack stack, List<Room> rooms) {
        if (stack.isEmpty()) return;
        if (rooms.isEmpty()) {
            stack.removeTagKey(ROOMS);
            return;
        }
        net.minecraft.nbt.ListTag list = new net.minecraft.nbt.ListTag();
        for (Room r : rooms) {
            net.minecraft.nbt.CompoundTag c = new net.minecraft.nbt.CompoundTag();
            c.putString("Dim", r.dim());
            c.putLong("At", r.at().asLong());
            list.add(c);
        }
        stack.getOrCreateTag().put(ROOMS, list);
    }

    static int[] xyz(BlockPos p) {
        return new int[] {p.getX(), p.getY(), p.getZ()};
    }

    /** The block {@code p} looks at within {@code reach}, or null. */
    @Nullable
    static BlockPos aimed(ServerPlayer p, int reach) {
        Vec3 eye = p.getEyePosition();
        BlockHitResult hit = p.level().clip(new ClipContext(eye, eye.add(p.getLookAngle().scale(reach)), ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, p));
        return hit.getType() == HitResult.Type.BLOCK ? hit.getBlockPos() : null;
    }

    /** A folder's edges, drawn in ink. */
    static void outline(ServerLevel level, BlockPos c, int half) {
        double lo = -half, hi = half + 1;
        // its twelve edges, one trail each (was an INK dust packet every half block of them)
        Vec3 o = new Vec3(c.getX(), c.getY(), c.getZ());
        for (double[] e : new double[][]{{lo, lo, lo, hi, lo, lo}, {lo, hi, lo, hi, hi, lo}, {lo, lo, hi, hi, lo, hi}, {lo, hi, hi, hi, hi, hi},
                {lo, lo, lo, lo, hi, lo}, {hi, lo, lo, hi, hi, lo}, {lo, lo, hi, lo, hi, hi}, {hi, lo, hi, hi, hi, hi},
                {lo, lo, lo, lo, lo, hi}, {hi, lo, lo, hi, lo, hi}, {lo, hi, lo, lo, hi, hi}, {hi, hi, lo, hi, hi, hi}})
            SceneFx.tint(level, INK, SceneVerb.TRAIL, SceneLook.PAPER, o.add(e[0], e[1], e[2]), o.add(e[3], e[4], e[5]), 0.2f, 1);
    }

    /** Whether a block may be re-filed: not unbreakable, no block entity, not part of a Vault, and the caster may edit it. */
    static boolean refilable(CastContext ctx, ServerLevel level, BlockPos q, BlockState into) {
        BlockState s = level.getBlockState(q);
        if (s.hasBlockEntity() || into.hasBlockEntity() || s.getDestroySpeed(level, q) < 0 || Vaults.inside(level, q) != null) return false;
        return Casters.mayEdit(ctx, q, into);
    }

    /** The two folders' contents trade places. */
    static boolean swap(CastContext ctx, ServerPlayer p, Folders f) {
        ServerLevel level = p.serverLevel();
        int h = f.half;
        List<BlockPos> at = new ArrayList<>();
        List<BlockState> was = new ArrayList<>(), put = new ArrayList<>();
        for (int dx = -h; dx <= h; dx++)
            for (int dy = -h; dy <= h; dy++)
                for (int dz = -h; dz <= h; dz++) {
                    BlockPos qa = f.a.offset(dx, dy, dz), qb = f.b.offset(dx, dy, dz);
                    BlockState sa = level.getBlockState(qa), sb = level.getBlockState(qb);
                    if (sa == sb || !refilable(ctx, level, qa, sb) || !refilable(ctx, level, qb, sa)) continue;
                    at.add(qa); was.add(sa); put.add(sb);
                    at.add(qb); was.add(sb); put.add(sa);
                }
        // What's in each folder goes with it.
        Vec3 shift = Vec3.atLowerCornerOf(f.b.subtract(f.a));
        AABB boxA = new AABB(f.a).inflate(h), boxB = new AABB(f.b).inflate(h);
        List<Entity> inA = level.getEntities((Entity) null, boxA, e -> rides(p, e)), inB = level.getEntities((Entity) null, boxB, e -> rides(p, e));
        if (at.isEmpty() && inA.isEmpty() && inB.isEmpty()) return false;
        for (int i = 0; i < at.size(); i++) level.setBlock(at.get(i), put.get(i), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        for (Entity e : inA) e.teleportTo(e.getX() + shift.x, e.getY() + shift.y, e.getZ() + shift.z);
        for (Entity e : inB) e.teleportTo(e.getX() - shift.x, e.getY() - shift.y, e.getZ() - shift.z);
        RefilingFx.paper(level, Vec3.atCenterOf(f.a), Vec3.atCenterOf(f.b));
        RelicSounds.play(level, f.a.getX(), f.a.getY(), f.a.getZ(), SoundEvents.CHISELED_BOOKSHELF_PICKUP, SoundSource.PLAYERS, 1.5f, 0.5f);
        RelicSounds.play(level, f.b.getX(), f.b.getY(), f.b.getZ(), SoundEvents.CHISELED_BOOKSHELF_INSERT, SoundSource.PLAYERS, 1.5f, 0.5f);
        if (!at.isEmpty()) later(new Drift(level, at, was, put), RefilingRules.DRIFT);
        return true;
    }

    /** What a swap carries along: items and the like, the caster, their side, and foes they may touch (not bosses). */
    static boolean rides(ServerPlayer p, Entity e) {
        if (e.isPassenger() || e.isVehicle() || e.isSpectator()) return false;
        if (!(e instanceof LivingEntity l)) return e instanceof net.minecraft.world.entity.item.ItemEntity
                || e instanceof net.minecraft.world.entity.ExperienceOrb || e instanceof net.minecraft.world.entity.item.FallingBlockEntity;
        if (l == p) return true;
        if (EffectPrimitives.boss(l)) return false;
        if (l instanceof Player) return Allies.takesAlong(p, l) || Allies.pvp(p, l);
        return true;
    }

    /** Misfile (Mythic): the cube at {@code c} is a room of the Lobby for ten seconds; what's in it is shut in. */
    static boolean misfile(CastContext ctx, ServerPlayer p, BlockPos c) {
        ServerLevel level = p.serverLevel();
        int h = RefilingRules.MISFILE_HALF;
        List<BlockPos> at = new ArrayList<>();
        List<BlockState> was = new ArrayList<>(), put = new ArrayList<>();
        for (int dx = -h; dx <= h; dx++)
            for (int dy = -h; dy <= h; dy++)
                for (int dz = -h; dz <= h; dz++) {
                    BlockPos q = c.offset(dx, dy, dz);
                    BlockState s;
                    if (dy == -h) s = ModBlocks.BACKROOMS_CARPET.get().defaultBlockState();
                    else if (dy == h) s = dx % 3 == 0 && dz % 3 == 0 ? ModBlocks.FLUORESCENT_PANEL.get().defaultBlockState()
                            : ModBlocks.BACKROOMS_CEILING.get().defaultBlockState();
                    else if (Math.abs(dx) == h || Math.abs(dz) == h) s = ModBlocks.BACKROOMS_WALLPAPER.get().defaultBlockState();
                    else s = Blocks.AIR.defaultBlockState();
                    BlockState here = level.getBlockState(q);
                    if (here == s || !refilable(ctx, level, q, s)) continue;
                    at.add(q); was.add(here); put.add(s);
                }
        if (at.isEmpty()) return false;
        for (int i = 0; i < at.size(); i++) level.setBlock(at.get(i), put.get(i), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(c).inflate(h - 1), e -> Allies.foe(p, e) && !EffectPrimitives.boss(e))) {
            e.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, RefilingRules.MISFILE_TICKS, 1, false, true, true));
            if (e instanceof Player) e.addEffect(new MobEffectInstance(MobEffects.CONFUSION, 100, 0, false, false, true));
        }
        RelicSounds.play(level, c.getX(), c.getY(), c.getZ(), com.jams.relicforge.secret.BuildingSounds.HUM_DROP, SoundSource.PLAYERS, 1.5f, 0.8f);
        later(new Drift(level, at, was, put), RefilingRules.MISFILE_TICKS);
        return true;
    }

    static void later(Drift d, int ticks) {
        synchronized (DRIFTS) {
            DRIFTS.add(d);
        }
        RelicScheduler.later(ticks, () -> back(d));
    }

    /** Swapped blocks drift back, wherever they're still as the swap left them. */
    static void back(Drift d) {
        synchronized (DRIFTS) {
            if (!DRIFTS.remove(d)) return;
        }
        for (int i = 0; i < d.at().size(); i++) {
            BlockPos q = d.at().get(i);
            if (d.level().isLoaded(q) && d.level().getBlockState(q) == d.put().get(i))
                d.level().setBlock(q, d.was().get(i), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        }
        if (!d.at().isEmpty()) {
            BlockPos q = d.at().get(0);
            RelicSounds.play(d.level(), q.getX(), q.getY(), q.getZ(), SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 1f, 0.6f);
        }
    }

    /** Marked folders show their edges to everyone every second. */
    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || FOLDERS.isEmpty() || !(event.player instanceof ServerPlayer p) || p.tickCount % 20 != 0) return;
        Folders f = FOLDERS.get(p.getUUID());
        if (f == null || f.dim != p.level().dimension()) return;
        if (f.a != null) outline(p.serverLevel(), f.a, f.half);
        if (f.b != null) outline(p.serverLevel(), f.b, f.half);
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        FOLDERS.remove(event.getEntity().getUUID());
    }

    /** Everything still swapped goes back before the world saves. */
    @SubscribeEvent
    public static void onStop(ServerStoppingEvent event) {
        List<Drift> all;
        synchronized (DRIFTS) {
            all = new ArrayList<>(DRIFTS);
        }
        for (Drift d : all) back(d);
        FOLDERS.clear();
    }
}

package com.jams.relicforge.entity.boss;

import com.jams.relicforge.backrooms.BackroomsFurnitureBlock;
import com.jams.relicforge.backrooms.FluorescentPanelBlock;
import com.jams.relicforge.core.backrooms.PoolLevel;
import com.jams.relicforge.core.backrooms.Tile;
import com.jams.relicforge.core.backrooms.boss.BossSheet;
import com.jams.relicforge.effect.LentBlocks;
import com.jams.relicforge.entity.DepartmentHead;
import com.jams.relicforge.realm.PlacedBlocks;
import com.jams.relicforge.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.LiquidBlockContainer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * The Lifeguard's room moves in the Pool Rooms' lido hall (rf282, design 3.4): Undertow (its signature), Whistle, Lane
 * Rope, Belly Flop and Quiet; what its parts are pulled from (the walls' tiles, the high board, the loungers, the pool
 * lights); and the water, which rises a step up the deck at each stage, lent and kerbed in at the hall's arches so it
 * never leaves the hall, and given back when it dies (or when its time is up, or the region is redrawn).
 */
public final class PoolRoom implements RoomMoves {
    private static final DustParticleOptions LIGHT = new DustParticleOptions(new Vector3f(0.45f, 1.0f, 0.85f), 1.6f);
    private static final DustParticleOptions ROPE_RED = new DustParticleOptions(new Vector3f(0.85f, 0.15f, 0.12f), 1.0f);
    private static final DustParticleOptions ROPE_WHITE = new DustParticleOptions(new Vector3f(0.95f, 0.95f, 0.95f), 1.0f);
    /** How long its moves last, and how far they reach. */
    static final int UNDERTOW_TICKS = 100, ROPE_TICKS = 30, QUIET_TICKS = 120, FLOP_FALL_TICKS = 40;
    static final double WHISTLE_RADIUS = 8, ROPE_REACH = 18, FLOP_HIT = 2.5, FLOP_WAVE = 7;
    /** The water stays at most this long without it (half an hour), if nothing gives it back first. */
    static final long WATER_TICKS = 36000;

    /**
     * What one Lifeguard has going (server side only; lost on a reload). rf282: a reload's fresh one re-kerbs the hall's
     * arches to its stage (the doorways it was waiting on included), and a water layer held back for them is kept on the
     * boss ({@link #LATER}), so nothing is stuck and no doorway is left open by that.
     */
    private static final class State {
        int undertow, rope, flopFall, quiet, markFollows;
        boolean onBoard, fresh = true;
        LivingEntity roped;
        Vec3 mark;
        List<BlockPos> pool, tips;
        final List<BlockPos> kerbLater = new ArrayList<>();
    }

    private final Map<DepartmentHead, State> states = new WeakHashMap<>();
    /** rf282: the water layers (y) a stage raised but held back till every doorway is kerbed; in the boss's room data. */
    static final String LATER = "PoolLater";

    private State state(DepartmentHead h) {
        return states.computeIfAbsent(h, k -> new State());
    }

    /** rf285 (Jams): it walks on the pool, all but while it's gone Quiet under it. */
    @Override
    public boolean walksOnWater(DepartmentHead h) {
        State st = states.get(h);
        return st == null || st.quiet <= 0;
    }

    // ---- the room ----------------------------------------------------------------------------------

    /** Whether its arena is the lair's lido hall as PoolLevel draws it (not some other room it was put in). */
    static boolean hall(DepartmentHead h, ServerLevel sl) {
        int[] a = h.arena();
        if (a == null || a[1] != PoolLevel.STOREY + 1 || a[4] - a[1] != 2 * PoolLevel.STOREY - 1) return false;
        int[] d = PoolLevel.deepEnd(a);
        BlockPos deep = new BlockPos(d[0], d[1] + 2, d[2]);
        return sl.isLoaded(deep) && sl.getFluidState(deep).is(Fluids.WATER);
    }

    @Override
    public boolean madeOf(String part, BlockState s) {
        Block b = s.getBlock();
        int piece = b == ModBlocks.POOL_FIXTURE.get() ? BackroomsFurnitureBlock.piece(s) : -1;
        return switch (BossSheet.id(part)) {
            case "tile_hide" -> b == ModBlocks.POOL_TILE.get();
            case "high_board" -> piece == Tile.POOL_BOARD || piece == Tile.POOL_BOARD_TIP || piece == Tile.POOL_STAND;
            case "lounger_cage" -> b == ModBlocks.POOL_LOUNGER.get();
            case "pool_light_eyes" -> b == ModBlocks.POOL_LIGHT.get() || piece == Tile.POOL_LAMP || piece == Tile.POOL_PENDANT;
            case "lane_ropes" -> piece == Tile.POOL_ROPE;
            default -> false;
        };
    }

    /** Its tile hide comes off the walls only: a tile above the deck with the room's air (or water) beside it. */
    @Override
    public boolean madeOf(String part, ServerLevel sl, BlockPos pos, BlockState s) {
        if (!madeOf(part, s)) return false;
        if (!BossSheet.id(part).equals("tile_hide")) return true;
        if (pos.getY() <= PoolLevel.STOREY + 1) return false;   // the deck, and the pool's lip and floor, stay
        for (Direction d : Direction.Plane.HORIZONTAL) {
            BlockState n = sl.getBlockState(pos.relative(d));
            if (n.isAir() || n.getFluidState().is(Fluids.WATER)) return true;
        }
        return false;
    }

    /** A wall's tiles leave its bare concrete, as do the pool lights; the board, the loungers and the lamps leave nothing. */
    @Override
    public BlockState stripped(ServerLevel sl, BlockPos pos, BlockState was) {
        Block b = was.getBlock();
        if (b == ModBlocks.POOL_TILE.get() || b == ModBlocks.POOL_LIGHT.get()) return ModBlocks.BACKROOMS_CONCRETE.get().defaultBlockState();
        return Blocks.AIR.defaultBlockState();
    }

    /** The pool's top: the water level with the deck, every column of it (found once). */
    private static List<BlockPos> pool(DepartmentHead h, ServerLevel sl, State st) {
        if (st.pool != null) return st.pool;
        List<BlockPos> out = new ArrayList<>();
        int[] a = h.arena();
        if (a != null) {
            for (int x = a[0] + 1; x < a[3]; x++)
                for (int z = a[2] + 1; z < a[5]; z++) {
                    BlockPos p = new BlockPos(x, a[1], z);
                    if (sl.isLoaded(p) && sl.getFluidState(p).isSource() && sl.getFluidState(p).is(Fluids.WATER)) out.add(p);
                }
        }
        st.pool = out;
        return out;
    }

    /** The water nearest a place, or null. */
    private static BlockPos nearestWater(List<BlockPos> pool, Vec3 from) {
        BlockPos best = null;
        double bd = Double.MAX_VALUE;
        for (BlockPos p : pool) {
            double d = Vec3.atCenterOf(p).distanceToSqr(from);
            if (d < bd) {
                bd = d;
                best = p;
            }
        }
        return best;
    }

    // ---- the moves ---------------------------------------------------------------------------------

    @Override
    public int tellTicks(String move) {
        return switch (move) {
            case BossSheet.PoolMoves.UNDERTOW -> 30;
            case BossSheet.PoolMoves.BELLY_FLOP -> 40;
            default -> 20;
        };
    }

    @Override
    public boolean ready(DepartmentHead h, String move, LivingEntity target) {
        double d = h.distanceTo(target);
        if (!(h.level() instanceof ServerLevel sl)) return false;
        return switch (move) {
            case BossSheet.PoolMoves.UNDERTOW -> d <= 24 && state(h).undertow <= 0;
            case BossSheet.PoolMoves.WHISTLE -> d <= WHISTLE_RADIUS;
            case BossSheet.PoolMoves.LANE_ROPE -> d <= ROPE_REACH && d > 3 && h.hasLineOfSight(target) && state(h).rope <= 0;
            case BossSheet.PoolMoves.BELLY_FLOP -> d >= 4 && d <= 20 && h.onGround();
            case BossSheet.PoolMoves.QUIET -> {
                BlockPos w = nearestWater(pool(h, sl, state(h)), h.position());
                yield w != null && Vec3.atCenterOf(w).distanceTo(h.position()) <= 12 && state(h).quiet <= 0;
            }
            default -> d <= 24;
        };
    }

    @Override
    public void startTell(DepartmentHead h, ServerLevel sl, String move) {
        switch (move) {
            case BossSheet.PoolMoves.UNDERTOW -> sl.playSound(null, h.getX(), h.getY(), h.getZ(), SoundEvents.BUBBLE_COLUMN_WHIRLPOOL_AMBIENT, SoundSource.HOSTILE, 3.0f, 0.5f);
            case BossSheet.PoolMoves.WHISTLE -> sl.playSound(null, h.getX(), h.getY(), h.getZ(), SoundEvents.NOTE_BLOCK_FLUTE.value(), SoundSource.HOSTILE, 2.0f, 1.4f);
            case BossSheet.PoolMoves.LANE_ROPE -> sl.playSound(null, h.getX(), h.getY(), h.getZ(), SoundEvents.FISHING_BOBBER_THROW, SoundSource.HOSTILE, 2.0f, 0.5f);
            case BossSheet.PoolMoves.BELLY_FLOP -> climb(h, sl);
            case BossSheet.PoolMoves.QUIET -> sl.playSound(null, h.getX(), h.getY(), h.getZ(), SoundEvents.CONDUIT_DEACTIVATE, SoundSource.HOSTILE, 2.0f, 0.6f);
            default -> {}
        }
    }

    @Override
    public void tell(DepartmentHead h, ServerLevel sl, String move) {
        switch (move) {
            case BossSheet.PoolMoves.UNDERTOW -> {
                // The water drains: bubbles going down over the deep end, a gurgle.
                if (h.tickCount % 2 == 0) {
                    Vec3 d = drain(h, sl, state(h));
                    sl.sendParticles(ParticleTypes.CURRENT_DOWN, d.x, d.y + 0.9, d.z, 12, 2.0, 0.1, 2.0, 0.02);
                    sl.sendParticles(ParticleTypes.BUBBLE_POP, d.x, d.y + 1.0, d.z, 6, 2.5, 0, 2.5, 0);
                }
                if (h.tickCount % 10 == 0) sl.playSound(null, h.getX(), h.getY(), h.getZ(), SoundEvents.BUBBLE_COLUMN_WHIRLPOOL_INSIDE, SoundSource.HOSTILE, 2.0f, 0.5f);
            }
            case BossSheet.PoolMoves.WHISTLE -> {
                if (h.tickCount % 4 == 0) sl.sendParticles(ParticleTypes.NOTE, h.getX(), h.getY(0.9), h.getZ(), 2, 0.4, 0.2, 0.4, 0.5);
            }
            case BossSheet.PoolMoves.LANE_ROPE -> {
                if (h.tickCount % 2 == 0) sl.sendParticles(ParticleTypes.SPLASH, h.getX(), h.getY(0.5), h.getZ(), 6, h.getBbWidth() * 0.5, 0.3, h.getBbWidth() * 0.5, 0);
            }
            case BossSheet.PoolMoves.BELLY_FLOP -> {
                // Up on the board it sways, and where it'll land is marked: a ring of splashes round its target's place.
                State st = state(h);
                h.setDeltaMovement(Vec3.ZERO);
                if (st.mark != null && h.tickCount % 3 == 0) {
                    for (int i = 0; i < 12; i++) {
                        double ang = i * Math.PI * 2 / 12 + h.tickCount * 0.05;
                        sl.sendParticles(ParticleTypes.SPLASH, st.mark.x + Math.cos(ang) * FLOP_HIT, st.mark.y + 0.1, st.mark.z + Math.sin(ang) * FLOP_HIT, 2, 0.1, 0, 0.1, 0);
                    }
                }
                // The mark follows its target for the first half, then holds: time to get out from under it.
                LivingEntity t = h.getTarget();
                if (t != null && st.markFollows > 0) {
                    st.markFollows--;
                    st.mark = t.position();
                }
            }
            case BossSheet.PoolMoves.QUIET -> {
                if (h.tickCount % 2 == 0) sl.sendParticles(ParticleTypes.BUBBLE, h.getX(), h.getY(0.5), h.getZ(), 6, h.getBbWidth() * 0.5, 0.4, h.getBbWidth() * 0.5, 0);
            }
            default -> {}
        }
    }

    @Override
    public void land(DepartmentHead h, ServerLevel sl, String move, LivingEntity target) {
        switch (move) {
            case BossSheet.PoolMoves.UNDERTOW -> {
                state(h).undertow = UNDERTOW_TICKS;
                sl.playSound(null, h.getX(), h.getY(), h.getZ(), SoundEvents.BUBBLE_COLUMN_WHIRLPOOL_INSIDE, SoundSource.HOSTILE, 3.0f, 0.4f);
            }
            case BossSheet.PoolMoves.WHISTLE -> whistle(h, sl);
            case BossSheet.PoolMoves.LANE_ROPE -> {
                State st = state(h);
                st.roped = target;
                st.rope = ROPE_TICKS;
                sl.playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.FISHING_BOBBER_RETRIEVE, SoundSource.HOSTILE, 2.0f, 0.6f);
            }
            case BossSheet.PoolMoves.BELLY_FLOP -> flop(h, sl);
            case BossSheet.PoolMoves.QUIET -> quiet(h, sl);
            default -> {}
        }
    }

    /** A blast on the whistle: everyone near is thrown back, toward the nearest water. */
    private void whistle(DepartmentHead h, ServerLevel sl) {
        List<BlockPos> pool = pool(h, sl, state(h));
        double r = WHISTLE_RADIUS * Math.max(1, h.rangeScale() * 0.75);
        for (Player p : sl.getEntitiesOfClass(Player.class, h.getBoundingBox().inflate(r))) {
            if (p.isCreative() || p.isSpectator() || p.distanceTo(h) > r) continue;
            BlockPos w = nearestWater(pool, p.position());
            Vec3 away = w != null && Vec3.atCenterOf(w).distanceTo(p.position()) < 14 ? Vec3.atCenterOf(w).subtract(p.position())
                    : p.position().subtract(h.position());
            away = new Vec3(away.x, 0, away.z);
            if (away.lengthSqr() < 1e-4) away = new Vec3(0, 0, 1);
            away = away.normalize().scale(1.3);
            p.push(away.x, 0.4, away.z);
            p.hurtMarked = true;
        }
        for (int i = 0; i < 32; i++) {
            double ang = i * Math.PI * 2 / 32;
            sl.sendParticles(ParticleTypes.CLOUD, h.getX() + Math.cos(ang) * 2, h.getY(0.5), h.getZ() + Math.sin(ang) * 2, 0, Math.cos(ang), 0, Math.sin(ang), 0.6);
        }
        sl.playSound(null, h.getX(), h.getY(), h.getZ(), SoundEvents.NOTE_BLOCK_FLUTE.value(), SoundSource.HOSTILE, 4.0f, 1.9f);
        sl.playSound(null, h.getX(), h.getY(), h.getZ(), SoundEvents.NOTE_BLOCK_FLUTE.value(), SoundSource.HOSTILE, 4.0f, 2.0f);
    }

    /**
     * Belly Flop's start: up onto the high board's tip, standing on it (no board it fits on: it crouches where it is,
     * and leaps instead).
     */
    private void climb(DepartmentHead h, ServerLevel sl) {
        State st = state(h);
        LivingEntity t = h.getTarget();
        st.mark = t == null ? h.position() : t.position();
        st.markFollows = tellTicks(BossSheet.PoolMoves.BELLY_FLOP) / 2;
        st.onBoard = false;
        Vec3 from = h.position();
        sl.playSound(null, from.x, from.y, from.z, SoundEvents.LADDER_STEP, SoundSource.HOSTILE, 2.0f, 0.5f);
        for (BlockPos tip : tips(h, sl, st)) {
            // rf282: the board may have been pulled off since (the high_board stage): only a tip still there will hold it.
            if (!tip(sl, tip)) continue;
            Vec3 at = new Vec3(tip.getX() + 0.5, tip.getY() + 1, tip.getZ() + 0.5);
            if (!sl.noCollision(h, h.getBoundingBox().move(at.subtract(from)))) continue;
            h.teleportTo(at.x, at.y, at.z);
            h.getNavigation().stop();
            st.onBoard = true;
            sl.sendParticles(ParticleTypes.SPLASH, at.x, at.y + 0.2, at.z, 20, 0.6, 0.1, 0.6, 0);
            sl.playSound(null, at.x, at.y, at.z, SoundEvents.WOOD_STEP, SoundSource.HOSTILE, 2.0f, 0.4f);
            return;
        }
    }

    /** The high board's tips in the hall (found once). */
    private static List<BlockPos> tips(DepartmentHead h, ServerLevel sl, State st) {
        if (st.tips != null) return st.tips;
        List<BlockPos> out = new ArrayList<>();
        int[] a = h.arena();
        if (a != null) {
            BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
            for (int y = a[4] - 1; y > a[1]; y--)
                for (int x = a[0]; x <= a[3]; x++)
                    for (int z = a[2]; z <= a[5]; z++) {
                        p.set(x, y, z);
                        if (!sl.isLoaded(p)) continue;
                        if (tip(sl, p)) out.add(p.immutable());
                    }
        }
        st.tips = out;
        return out;
    }

    private static boolean tip(ServerLevel sl, BlockPos p) {
        if (!sl.isLoaded(p)) return false;
        BlockState s = sl.getBlockState(p);
        return s.getBlock() == ModBlocks.POOL_FIXTURE.get() && BackroomsFurnitureBlock.piece(s) == Tile.POOL_BOARD_TIP;
    }

    /** Off the board: over the mark, as high as the galleries let it be, and straight down on it (else a leap at it). */
    private void flop(DepartmentHead h, ServerLevel sl) {
        State st = state(h);
        Vec3 mark = st.mark == null ? h.position() : st.mark;
        Vec3 from = h.position();
        Vec3 over = null;
        for (double y = Math.max(mark.y, from.y); st.onBoard && y >= mark.y; y -= 1) {
            Vec3 at = new Vec3(mark.x, y, mark.z);
            if (sl.noCollision(h, h.getBoundingBox().move(at.subtract(from)))) {
                over = at;
                break;
            }
        }
        if (over != null) {
            h.teleportTo(over.x, over.y, over.z);
            h.setDeltaMovement(0, -1.6, 0);
        } else {
            Vec3 to = mark.subtract(from).multiply(0.1, 0, 0.1);
            if (to.length() > 2) to = to.normalize().scale(2);
            h.setDeltaMovement(to.x, 0.9, to.z);
        }
        h.hasImpulse = true;
        h.hurtMarked = true;
        st.onBoard = false;
        st.flopFall = FLOP_FALL_TICKS;
        sl.playSound(null, h.getX(), h.getY(), h.getZ(), SoundEvents.PLAYER_SPLASH_HIGH_SPEED, SoundSource.HOSTILE, 2.0f, 0.4f);
    }

    /** The flop lands: a slam where it hits, and a wave out from it that shoves and slows. */
    private void slam(DepartmentHead h, ServerLevel sl) {
        State st = state(h);
        st.flopFall = 0;
        st.mark = null;
        h.fallDistance = 0;
        float hit = (float) (h.getAttributeValue(Attributes.ATTACK_DAMAGE) * 1.25);
        for (LivingEntity e : sl.getEntitiesOfClass(LivingEntity.class, h.getBoundingBox().inflate(FLOP_WAVE))) {
            if (h.spares(e) || (e instanceof Player p && (p.isCreative() || p.isSpectator()))) continue;   // rf282: and its lessers
            double d = Math.max(0, e.distanceTo(h) - h.getBbWidth() * 0.5);
            if (d > FLOP_WAVE) continue;
            if (d <= FLOP_HIT) e.hurt(sl.damageSources().mobAttack(h), hit);
            Vec3 out = e.position().subtract(h.position()).multiply(1, 0, 1);
            if (out.lengthSqr() < 1e-4) out = new Vec3(1, 0, 0);
            double push = 1.2 * (1 - d / (FLOP_WAVE + 1));
            e.push(out.normalize().x * push, 0.3, out.normalize().z * push);
            e.hurtMarked = true;
            e.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 60, 1), h);
        }
        for (int i = 0; i < 48; i++) {
            double ang = i * Math.PI * 2 / 48;
            for (double rr : new double[] {2, 4, 6}) {
                sl.sendParticles(ParticleTypes.SPLASH, h.getX() + Math.cos(ang) * rr, h.getY() + 0.3, h.getZ() + Math.sin(ang) * rr, 2, 0.1, 0.2, 0.1, 0);
            }
        }
        sl.sendParticles(ParticleTypes.BUBBLE_POP, h.getX(), h.getY() + 0.5, h.getZ(), 40, h.getBbWidth() * 0.5, 0.4, h.getBbWidth() * 0.5, 0.1);
        sl.playSound(null, h.getX(), h.getY(), h.getZ(), SoundEvents.GENERIC_SPLASH, SoundSource.HOSTILE, 3.0f, 0.4f);
        sl.playSound(null, h.getX(), h.getY(), h.getZ(), SoundEvents.GENERIC_EXPLODE, SoundSource.HOSTILE, 1.2f, 0.6f);
    }

    /** It slides into the water and goes quiet: nothing to see of it but its two lights. */
    private void quiet(DepartmentHead h, ServerLevel sl) {
        State st = state(h);
        BlockPos w = nearestWater(pool(h, sl, st), h.position());
        if (w != null && !h.isInWater()) {
            // Down into the water if it fits there, else at its edge.
            Vec3 from = h.position();
            for (int dy = 0; dy >= -4; dy--) {
                Vec3 at = new Vec3(w.getX() + 0.5, w.getY() + dy, w.getZ() + 0.5);
                if (sl.noCollision(h, h.getBoundingBox().move(at.subtract(from)))) {
                    h.teleportTo(at.x, at.y, at.z);
                    break;
                }
            }
        }
        sl.sendParticles(ParticleTypes.SPLASH, h.getX(), h.getY() + 1, h.getZ(), 30, h.getBbWidth() * 0.5, 0.3, h.getBbWidth() * 0.5, 0);
        sl.playSound(null, h.getX(), h.getY(), h.getZ(), SoundEvents.PLAYER_SPLASH, SoundSource.HOSTILE, 1.5f, 0.5f);
        h.addEffect(new MobEffectInstance(MobEffects.INVISIBILITY, QUIET_TICKS, 0, false, false, false));
        h.setSilent(true);
        st.quiet = QUIET_TICKS;
    }

    // ---- every tick --------------------------------------------------------------------------------

    @Override
    public void tick(DepartmentHead h, ServerLevel sl) {
        // Grown into its pool: it never drowns in it (rf282: whatever its state, a reload's too).
        if (h.isInWater()) h.setAirSupply(h.getMaxAirSupply());
        State st = state(h);
        if (st.fresh) {
            // rf282: new, or a reload's: a Quiet it cut short ends, and the arches are kerbed again to the water's stage.
            st.fresh = false;
            if (st.quiet <= 0 && h.isSilent()) h.setSilent(false);
            if (h.stage() > 0 && hall(h, sl)) kerb(h, sl, ring(h.arena(), h.stage()), st);
        }
        // rf285: gone Quiet it stays under (it walks on the water otherwise, and would bob back up).
        if (st.quiet > 0 && h.isInWater()) h.setDeltaMovement(h.getDeltaMovement().x, Math.min(h.getDeltaMovement().y, -0.06), h.getDeltaMovement().z);
        if (st.undertow > 0) undertow(h, sl, st);
        if (st.rope > 0) reel(h, sl, st);
        // The flop comes down (a few ticks in, so a leap's take-off doesn't count as landing).
        if (st.flopFall > 0 && --st.flopFall < FLOP_FALL_TICKS - 2 && (h.onGround() || h.isInWater() || st.flopFall == 0)) slam(h, sl);
        if (st.quiet > 0) {
            if (--st.quiet <= 0 || !h.hasEffect(MobEffects.INVISIBILITY)) {
                st.quiet = 0;
                h.setSilent(false);
                h.removeEffect(MobEffects.INVISIBILITY);
            } else if (h.tickCount % 2 == 0) {
                // Its two lights, all there is to see of it.
                Vec3 look = Vec3.directionFromRotation(0, h.getYRot());
                Vec3 side = new Vec3(-look.z, 0, look.x).scale(Math.max(0.3, h.getBbWidth() * 0.18));
                Vec3 eyes = h.position().add(0, h.getBbHeight() * 0.85, 0).add(look.scale(h.getBbWidth() * 0.35));
                for (int s = -1; s <= 1; s += 2) {
                    Vec3 e = eyes.add(side.scale(s));
                    sl.sendParticles(LIGHT, e.x, e.y, e.z, 2, 0.04, 0.04, 0.04, 0);
                }
            }
        }
        if (h.tickCount % 10 == 0) {
            if (!st.kerbLater.isEmpty()) kerb(h, sl, new ArrayList<>(st.kerbLater), st);
            // rf282: every doorway kerbed: the water held back for them comes up now.
            if (st.kerbLater.isEmpty() && h.roomData().contains(LATER)) {
                int[] later = h.roomData().getIntArray(LATER);
                h.roomData().remove(LATER);
                if (hall(h, sl)) for (int y : later) flood(h, sl, y);
            }
        }
    }

    /** Everyone in the hall is pulled toward the deep end; in the water, dragged down, and their air goes fast. */
    private void undertow(DepartmentHead h, ServerLevel sl, State st) {
        st.undertow--;
        int[] a = h.arena();
        Vec3 deep = drain(h, sl, st);
        AABB room = a != null ? new AABB(a[0], a[1] - PoolLevel.STOREY, a[2], a[3] + 1, a[4] + 1, a[5] + 1) : h.getBoundingBox().inflate(16);
        for (Player p : sl.getEntitiesOfClass(Player.class, room)) {
            if (p.isCreative() || p.isSpectator()) continue;
            Vec3 to = deep.subtract(p.position()).multiply(1, 0, 1);
            double dist = to.length();
            if (dist > 0.6) {
                to = to.scale(0.045 / dist);
                p.push(to.x, 0, to.z);
            }
            if (p.isInWater()) {
                p.push(0, -0.035, 0);
                p.setAirSupply(Math.max(-19, p.getAirSupply() - 2));
            }
            p.hurtMarked = true;
        }
        if (h.tickCount % 2 == 0) sl.sendParticles(ParticleTypes.CURRENT_DOWN, deep.x, deep.y + 0.9, deep.z, 10, 2.0, 0.1, 2.0, 0.02);
    }

    /** Where the Undertow drains to: the lido hall's deep end; elsewhere the water nearest it, or itself. */
    private static Vec3 drain(DepartmentHead h, ServerLevel sl, State st) {
        int[] a = h.arena();
        if (a != null && hall(h, sl)) {
            int[] d = PoolLevel.deepEnd(a);
            return new Vec3(d[0] + 0.5, a[1], d[2] + 0.5);
        }
        BlockPos w = nearestWater(pool(h, sl, st), h.position());
        return w != null ? new Vec3(w.getX() + 0.5, w.getY(), w.getZ() + 0.5) : h.position();
    }

    /** The lane rope's reel: its target hauled toward the nearest water (or itself, with none). */
    private void reel(DepartmentHead h, ServerLevel sl, State st) {
        st.rope--;
        LivingEntity t = st.roped;
        if (t == null || !t.isAlive() || t.level() != sl || t.distanceTo(h) > ROPE_REACH * 1.5
                || (t instanceof Player p && (p.isCreative() || p.isSpectator()))) {
            st.rope = 0;
            st.roped = null;
            return;
        }
        BlockPos w = nearestWater(pool(h, sl, st), t.position());
        Vec3 goal = w != null ? Vec3.atCenterOf(w) : h.position();
        Vec3 to = goal.subtract(t.position()).multiply(1, 0, 1);
        if (to.length() > 0.8) {
            to = to.normalize().scale(0.12);
            t.push(to.x, t.onGround() ? 0.05 : 0, to.z);
            t.hurtMarked = true;
        }
        // The rope: from its side to them, red and white floats along a white cord.
        Vec3 from = h.position().add(0, h.getBbHeight() * 0.55, 0), at = t.position().add(0, t.getBbHeight() * 0.5, 0);
        int n = (int) Math.max(4, from.distanceTo(at) * 2);
        for (int i = 0; i <= n; i++) {
            double f = i / (double) n;
            Vec3 q = from.lerp(at, f).add(0, -Math.sin(f * Math.PI) * 0.6, 0);
            sl.sendParticles(i % 4 == 0 ? ROPE_RED : ROPE_WHITE, q.x, q.y, q.z, 1, 0, 0, 0, 0);
        }
        if (st.rope <= 0) st.roped = null;
    }

    // ---- the water ---------------------------------------------------------------------------------

    /**
     * Each stage the water rises a block up the deck (lent, quietly), the hall's arches and doorways kerbed with tile to
     * that height so none of it leaves the hall; the way out is over the kerb, from the water's top.
     */
    @Override
    public void onStage(DepartmentHead h, ServerLevel sl, int stage) {
        State st = state(h);
        st.tips = null;   // rf282: a stage may have pulled the high board off: look for its tips again
        if (!hall(h, sl)) return;
        int[] a = h.arena();
        // The kerb first, so the water has nowhere to go.
        kerb(h, sl, ring(a, stage), st);
        int y = a[1] + stage;
        if (st.kerbLater.isEmpty()) {
            flood(h, sl, y);
        } else {
            // rf282: someone stands in an arch: water there now would run out through it, so this layer waits for them.
            int[] was = h.roomData().getIntArray(LATER);
            int[] later = java.util.Arrays.copyOf(was, was.length + 1);
            later[was.length] = y;
            h.roomData().putIntArray(LATER, later);
        }
        for (int i = 0; i < 40; i++) {
            double x = a[0] + 1 + h.getRandom().nextDouble() * (a[3] - a[0] - 1), z = a[2] + 1 + h.getRandom().nextDouble() * (a[5] - a[2] - 1);
            sl.sendParticles(ParticleTypes.SPLASH, x, y + 1, z, 3, 0.3, 0, 0.3, 0);
        }
        sl.playSound(null, h.getX(), h.getY(), h.getZ(), SoundEvents.BUCKET_EMPTY, SoundSource.HOSTILE, 3.0f, 0.4f);
        sl.playSound(null, h.getX(), h.getY(), h.getZ(), SoundEvents.AMBIENT_UNDERWATER_ENTER, SoundSource.HOSTILE, 3.0f, 0.6f);
    }

    /** The hall's wall ring (where arches and doorways get kerbed) from the deck up to the water's {@code stage}. */
    private static List<BlockPos> ring(int[] a, int stage) {
        List<BlockPos> ring = new ArrayList<>();
        for (int y = a[1] + 1; y <= a[1] + stage; y++)
            for (int x = a[0]; x <= a[3]; x++)
                for (int z = a[2]; z <= a[5]; z++)
                    if (x == a[0] || x == a[3] || z == a[2] || z == a[5]) ring.add(new BlockPos(x, y, z));
        return ring;
    }

    /** One layer of water at {@code y} across the hall inside its walls, lent quietly. */
    private static void flood(DepartmentHead h, ServerLevel sl, int y) {
        int[] a = h.arena();
        LentBlocks lent = LentBlocks.get(sl);
        PlacedBlocks placed = PlacedBlocks.get(sl);
        long due = sl.getGameTime() + WATER_TICKS;
        BlockState water = Blocks.WATER.defaultBlockState();
        for (int x = a[0] + 1; x < a[3]; x++)
            for (int z = a[2] + 1; z < a[5]; z++) {
                BlockPos p = new BlockPos(x, y, z);
                if (!sl.isLoaded(p) || lent.lent(p) || placed.placed(p)) continue;
                BlockState s = sl.getBlockState(p);
                if (s.isAir() || floods(s)) lent.lendQuietly(sl, p, water, due);
            }
    }

    /**
     * Whether water would wash a block away (it flows into anything that doesn't stop it but a door, a ladder or what
     * holds water itself): lent water goes there too, so it's given back, not washed off and dropped.
     */
    private static boolean floods(BlockState s) {
        Block b = s.getBlock();
        return !s.blocksMotion() && s.getFluidState().isEmpty() && !(b instanceof DoorBlock) && !(b instanceof LadderBlock)
                && !(b instanceof LiquidBlockContainer);
    }

    /**
     * Tile in every gap of the hall's wall ring at these places; one with someone in it waits till they've gone (rf282:
     * a creature or player only: a dropped item or an arrow is just pushed out of the tile's way).
     */
    private void kerb(DepartmentHead h, ServerLevel sl, List<BlockPos> ring, State st) {
        LentBlocks lent = LentBlocks.get(sl);
        PlacedBlocks placed = PlacedBlocks.get(sl);
        long due = sl.getGameTime() + WATER_TICKS;
        BlockState tile = ModBlocks.POOL_TILE.get().defaultBlockState();
        for (BlockPos p : ring) {
            st.kerbLater.remove(p);
            if (!sl.isLoaded(p) || lent.lent(p) || placed.placed(p)) continue;
            BlockState s = sl.getBlockState(p);
            if (!s.isAir() && !floods(s)) continue;
            if (!sl.getEntitiesOfClass(LivingEntity.class, new AABB(p), e -> e.isAlive() && !e.isSpectator()).isEmpty()) {
                st.kerbLater.add(p);
                continue;
            }
            lent.lendQuietly(sl, p, tile, due);
        }
    }

    /** It's gone: its water drains away (and the kerbs go) at once. */
    @Override
    public void gone(DepartmentHead h, ServerLevel sl) {
        states.remove(h);
        if (!hall(h, sl)) return;
        int[] a = h.arena();
        LentBlocks lent = LentBlocks.get(sl);
        // The water first (from the top down), so the kerbs never let any out going.
        for (int y = a[1] + 2; y > a[1]; y--)
            for (int x = a[0] + 1; x < a[3]; x++)
                for (int z = a[2] + 1; z < a[5]; z++) {
                    BlockPos p = new BlockPos(x, y, z);
                    if (lent.lent(p) && sl.isLoaded(p) && sl.getBlockState(p).getBlock() == Blocks.WATER) lent.giveBackNow(sl, p);
                }
        for (int y = a[1] + 1; y <= a[1] + 2; y++)
            for (int x = a[0]; x <= a[3]; x++)
                for (int z = a[2]; z <= a[5]; z++) {
                    if (x != a[0] && x != a[3] && z != a[2] && z != a[5]) continue;
                    BlockPos p = new BlockPos(x, y, z);
                    if (lent.lent(p) && sl.isLoaded(p) && sl.getBlockState(p).getBlock() == ModBlocks.POOL_TILE.get()) lent.giveBackNow(sl, p);
                }
        sl.playSound(null, h.getX(), h.getY(), h.getZ(), SoundEvents.BUBBLE_COLUMN_WHIRLPOOL_AMBIENT, SoundSource.HOSTILE, 3.0f, 0.4f);
    }
}

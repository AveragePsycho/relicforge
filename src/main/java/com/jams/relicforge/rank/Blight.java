package com.jams.relicforge.rank;

import com.jams.relicforge.core.element.ElementBook;
import com.jams.relicforge.RelicForge;
import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.PayloadApplier;
import com.jams.relicforge.cast.Targeting;
import com.jams.relicforge.cast.Visuals;
import com.jams.relicforge.core.rank.BlightCalamity;
import com.jams.relicforge.core.rite.Rite;
import com.jams.relicforge.effect.RelicScheduler;
import com.jams.relicforge.effect.RelicSounds;
import com.jams.relicforge.network.VfxPacket;
import com.jams.relicforge.registry.ModEffects;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Blight (rf126, core.rank.BlightCalamity): the element creeps over the ground from where you aim. Each tick
 * the front takes a few more columns, racing the way the caster faces ({@link BlightCalamity#steer}): their top
 * block turns to the element's stuff (water it meets freezes for ice), or for a corrosive relic is eaten away.
 * Everything standing on it is gnawed each second, with a touch of the element (frost slows, moss roots,
 * soul soil withers, magma burns). When it ends it recedes, last first, and the ground is as it was, unless the
 * relic keeps its terrain. Every change goes through {@link Earthworks#takeable}, so claims hold. In memory only.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class Blight {
    private Blight() {}

    /** Ticks between bites, and how long it takes to recede after it ends. */
    static final int BITE_EVERY = 20;
    /** Most changes shown a tick (the rest change silently). */
    static final int SHOWN = 4;
    static final int[][] DIRS = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}, {1, 1}, {1, -1}, {-1, 1}, {-1, -1}};

    record Change(BlockPos pos, BlockState was, BlockState now) {}

    static final class Run {
        final CastContext ctx;
        final ServerPlayer caster;
        final Rite c;
        final ServerLevel level;
        final BlockPos origin;
        final BlightCalamity.Spread spread;
        final BlockState block;
        final long end;
        final int perTick, reach;
        final double bite;
        final Map<Long, BlockPos> cells = new HashMap<>();
        final List<BlockPos> front = new ArrayList<>();
        final List<Change> changes = new ArrayList<>();
        final List<Earthworks.Taken> eaten = new ArrayList<>();

        Run(CastContext ctx, ServerPlayer caster, Rite c, BlockPos origin, int ticks) {
            this.ctx = ctx;
            this.caster = caster;
            this.c = c;
            this.level = ctx.level();
            this.origin = origin;
            String lead = ctx.genome().elements().isEmpty() ? "" : ctx.genome().elements().get(0);
            this.spread = BlightCalamity.spread(lead);
            this.block = BuiltInRegistries.BLOCK.getOptional(new ResourceLocation(spread.block())).orElse(Blocks.STONE).defaultBlockState();
            this.end = level.getGameTime() + ticks;
            this.perTick = c.integer("spread", 6);
            this.reach = c.integer("reach", 24);
            this.bite = c.num("bite", 0.3);
        }
    }

    private static final List<Run> ACTIVE = new ArrayList<>();

    static final CalamityHandler HANDLER = (CastContext ctx, Rite c) -> {
        if (!(ctx.caster() instanceof ServerPlayer p)) return false;
        Vec3 at = SetPieces.aim(ctx, c.num("range", 32), 0);
        BlockPos ground = surface(ctx.level(), BlockPos.containing(at.x, at.y - 0.5, at.z));
        if (ground == null || !p.mayBuild()) {
            CalamityService.bar(p, Component.translatable("message.relicforge.calamity.blight.nowhere"), ChatFormatting.GRAY);
            return false;
        }
        Run r = new Run(ctx.withIntensity(1.0), p, c, ground, (int) Math.round(c.num("seconds", 18) * 20));
        if (!claim(r, ground)) {
            CalamityService.bar(p, Component.translatable("message.relicforge.calamity.blight.nowhere"), ChatFormatting.GRAY);
            return false;
        }
        ACTIVE.add(r);
        Visuals.send(r.level, VfxPacket.Kind.BLIGHT, ctx.genome(), Vec3.atCenterOf(ground).add(0, 0.5, 0), Vec3.ZERO, 1, -1);
        RelicSounds.play(r.level, at.x, at.y, at.z, SoundEvents.SCULK_CATALYST_BLOOM, SoundSource.PLAYERS, 2.0f, 0.6f);
        RelicSounds.play(r.level, at.x, at.y, at.z, SoundEvents.WARDEN_HEARTBEAT, SoundSource.PLAYERS, 1.5f, 0.7f);
        return true;
    };

    private static long key(int x, int z) {
        return ((long) x << 32) ^ (z & 0xffffffffL);
    }

    /** Turns one column (its top block at {@code top}); false if it can't be had. */
    private static boolean claim(Run r, BlockPos top) {
        long k = key(top.getX(), top.getZ());
        if (r.cells.containsKey(k)) return false;
        BlockState was = r.level.getBlockState(top);
        boolean water = was.getFluidState().is(FluidTags.WATER) && was.getFluidState().isSource();
        if (water) {
            if (r.spread.kind() != BlightCalamity.Kind.FREEZE || !r.level.mayInteract(r.caster, top)) return false;
            r.level.setBlock(top, Blocks.ICE.defaultBlockState(), 2 | 16);
            r.changes.add(new Change(top, was, Blocks.ICE.defaultBlockState()));
        } else if (r.spread.kind() == BlightCalamity.Kind.EAT) {
            List<BlockPos> both = new ArrayList<>(List.of(top));
            if (!r.level.getBlockState(top.above()).isAir()) both.add(0, top.above());
            List<Earthworks.Taken> t = Earthworks.take(r.ctx, both);
            if (t.isEmpty()) return false;
            r.eaten.addAll(t);
            show(r, top, Block.getId(was), 0);
        } else {
            if (was.is(r.block.getBlock())) return false;
            if (!Earthworks.takeable(r.ctx, top)) return false;
            r.level.setBlock(top, r.block, 2 | 16);
            r.changes.add(new Change(top, was, r.block));
            show(r, top, Block.getId(r.block), 1);
        }
        r.cells.put(k, top);
        r.front.add(top);
        return true;
    }

    /**
     * The top of a column near {@code from}'s height (three up or down): the highest solid block with nothing solid
     * on it (plants on top don't count), or a water source under open air.
     */
    static BlockPos surface(ServerLevel level, BlockPos from) {
        for (int dy = 3; dy >= -3; dy--) {
            BlockPos p = from.above(dy);
            BlockState s = level.getBlockState(p);
            if (s.isAir()) continue;
            boolean water = s.getFluidState().is(FluidTags.WATER) && s.getFluidState().isSource();
            if (!water && s.getCollisionShape(level, p).isEmpty()) continue;
            BlockState above = level.getBlockState(p.above());
            if (above.getCollisionShape(level, p.above()).isEmpty() && above.getFluidState().isEmpty()) return p;
        }
        return null;
    }

    private static int shownThisTick;

    private static void show(Run r, BlockPos top, int stateId, int kind) {
        if (shownThisTick++ >= SHOWN) return;
        Visuals.send(r.level, VfxPacket.Kind.BLIGHT, r.ctx.genome(), Vec3.atCenterOf(top).add(0, 0.5, 0), new Vec3(kind, 0, 0), 0, stateId);
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || ACTIVE.isEmpty()) return;
        for (Run r : List.copyOf(ACTIVE)) {
            shownThisTick = 0;
            long now = r.level.getGameTime();
            if (now >= r.end || r.caster.isRemoved()) {
                ACTIVE.remove(r);
                recede(r);
                CalamityService.ended(r.caster, r.ctx.genome());
                continue;
            }
            grow(r);
            if (now % BITE_EVERY == 0) bite(r);
            if (now % 30 == 0) {
                Vec3 o = Vec3.atCenterOf(r.origin);
                RelicSounds.play(r.level, o.x, o.y, o.z, SoundEvents.SCULK_BLOCK_SPREAD, SoundSource.PLAYERS, 1.4f, 0.6f);
            }
        }
    }

    /** The front takes {@code perTick} more columns, fastest the way the caster faces. */
    private static void grow(Run r) {
        if (r.front.isEmpty()) return;
        Vec3 look = r.caster.getLookAngle();
        double lx = look.x, lz = look.z, ll = Math.sqrt(lx * lx + lz * lz);
        if (ll > 1e-3) {
            lx /= ll;
            lz /= ll;
        }
        var rand = r.level.random;
        int took = 0;
        for (int attempt = 0; attempt < r.perTick * 8 && took < r.perTick; attempt++) {
            int i = rand.nextInt(r.front.size());
            BlockPos from = r.front.get(i);
            int[] d = DIRS[rand.nextInt(DIRS.length)];
            if (rand.nextDouble() * 4 > BlightCalamity.steer(d[0], d[1], lx, lz)) continue;
            int x = from.getX() + d[0], z = from.getZ() + d[1];
            if (r.cells.containsKey(key(x, z))) continue;
            double dx = x - r.origin.getX(), dz = z - r.origin.getZ();
            if (dx * dx + dz * dz > (double) r.reach * r.reach) continue;
            BlockPos top = surface(r.level, new BlockPos(x, from.getY(), z));
            if (top == null) continue;
            if (!r.level.getBlockState(top).getFluidState().isEmpty() && r.spread.kind() != BlightCalamity.Kind.FREEZE) continue;
            if (claim(r, top)) took++;
            // A cell with nowhere left to go stops being front, so the edge keeps moving.
            if (r.front.size() > 400 && rand.nextInt(4) == 0) r.front.remove(rand.nextInt(r.front.size()));
        }
    }

    /** Gnaws everything standing on it, with a touch of the element. */
    private static void bite(Run r) {
        String lead = r.ctx.genome().elements().isEmpty() ? "" : r.ctx.genome().elements().get(0);
        double reach = r.reach + 2;
        Vec3 o = Vec3.atCenterOf(r.origin);
        AABB box = new AABB(o, o).inflate(reach, 8, reach);
        for (LivingEntity e : r.level.getEntitiesOfClass(LivingEntity.class, box, e -> e != r.caster && e.isAlive())) {
            BlockPos under = e.blockPosition();
            BlockPos cell = r.cells.get(key(under.getX(), under.getZ()));
            if (cell == null || Math.abs(cell.getY() + 1 - e.getY()) > 2.5 || !Targeting.isValidTarget(r.ctx, e)) continue;
            PayloadApplier.applyTo(r.ctx.withIntensity(r.bite), e);
            switch (ElementBook.base(lead)) {
                case "ice" -> e.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 30, 2, false, true));
                case "verdant" -> e.addEffect(new MobEffectInstance(ModEffects.ROOTED.get(), 15, 0, false, true));
                case "necrotic" -> e.addEffect(new MobEffectInstance(MobEffects.WITHER, 30, 0, false, true));
                case "fire" -> e.setSecondsOnFire(2);
                default -> {}
            }
        }
    }

    /** Gives the ground back, the newest first, a batch a tick; eaten ground grows back like a crater. */
    private static void recede(Run r) {
        if (Earthworks.keeps(r.ctx)) return;
        List<Change> order = new ArrayList<>(r.changes);
        java.util.Collections.reverse(order);
        int step = Math.max(1, order.size() / 60 + 1);
        for (int k = 0; k < order.size(); k += step) {
            List<Change> batch = order.subList(k, Math.min(order.size(), k + step));
            RelicScheduler.later(10 + k / step, () -> {
                int shown = 0;
                for (Change ch : batch) {
                    if (!r.level.getBlockState(ch.pos()).is(ch.now().getBlock())) continue; // someone changed it since
                    r.level.setBlock(ch.pos(), ch.was(), 3);
                    if (shown++ < 2) Visuals.send(r.level, VfxPacket.Kind.BLIGHT, r.ctx.genome(), Vec3.atCenterOf(ch.pos()).add(0, 0.5, 0),
                            new Vec3(2, 0, 0), 0, Block.getId(ch.now()));
                }
            });
        }
        Earthworks.regrow(r.ctx, r.eaten, 40);
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        // The world is saving as it stops: put the ground back first, so nothing blighted is left behind.
        for (Run r : ACTIVE) {
            for (Change ch : r.changes) if (r.level.getBlockState(ch.pos()).is(ch.now().getBlock())) r.level.setBlock(ch.pos(), ch.was(), 2);
            Earthworks.restore(r.level, r.eaten);
        }
        ACTIVE.clear();
    }
}

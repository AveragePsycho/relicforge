package com.jams.relicforge.cast;

import com.jams.relicforge.core.cast.CastProfile;
import com.jams.relicforge.core.cast.DeliveryRules;
import com.jams.relicforge.core.kinesis.KinesisRules;
import com.jams.relicforge.core.kinesis.KinesisRules.Material;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.effect.AfflictionService;
import com.jams.relicforge.effect.BorrowedBlocks;
import com.jams.relicforge.effect.RelicScheduler;
import com.jams.relicforge.realm.PlacedBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobType;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.level.BlockEvent;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Element kinesis on the server (rf99, {@link KinesisRules}). Each pulse of a held kinesis relic moves its
 * mass to where the caster looks, pulls more material into it (real blocks and fluids borrowed out of the
 * world through {@link BorrowedBlocks}, or blood drawn out of creatures), and strikes whatever it touches.
 * Letting go hurls it; letting go while sneaking shapes it (solid: a wall where it hangs, liquid: a whip);
 * anything else that ends the hold drops it where it is. The borrowed blocks go back a while later.
 */
public final class Kinesis {
    private Kinesis() {}

    private record Key(UUID caster, long seed) {}

    private static final class Mass {
        final Material material;
        double volume;
        Vec3 center;
        long lastPulse;
        final List<Long> borrowed = new ArrayList<>();
        /** Creature id to the tick the mass last struck it. */
        final Map<Integer, Long> touched = new HashMap<>();

        Mass(Material material, Vec3 center, long now) {
            this.material = material;
            this.center = center;
            this.lastPulse = now;
        }
    }

    private static final Map<Key, Mass> MASSES = new ConcurrentHashMap<>();

    public static boolean is(RelicGenome g) {
        return g.delivery().equals(KinesisRules.DELIVERY);
    }

    /** Whether {@code caster} holds a mass for this relic (for the release binding). */
    public static boolean holding(LivingEntity caster, RelicGenome genome) {
        return MASSES.containsKey(new Key(caster.getUUID(), genome.seed()));
    }

    // --- held ---------------------------------------------------------------------------------------

    /** One pulse of the hold: steer, gather, strike. A firing that isn't held (an echo, a rite) throws at once. */
    public static void pulse(CastContext ctx) {
        LivingEntity caster = ctx.caster();
        ServerLevel level = ctx.level();
        long now = level.getGameTime();
        Key key = new Key(caster.getUUID(), ctx.genome().seed());
        Mass m = MASSES.get(key);
        if (m == null || m.lastPulse < now - Math.max(5, ctx.pulseTicks()) * 3L) {
            if (m != null) spend(level, m, now + KinesisRules.RETURN_TICKS);
            m = new Mass(KinesisRules.material(ctx.genome().elements()), hold(ctx, KinesisRules.radius(0)), now);
            MASSES.put(key, m);
        }
        m.lastPulse = now;
        int rarity = ctx.genome().rarity().ordinal();
        m.center = hold(ctx, KinesisRules.radius(m.volume));
        double room = KinesisRules.capacity(rarity) - m.volume;
        if (room > 0.01) gather(ctx, m, Math.min(room, KinesisRules.gather(m.material, rarity)));
        BorrowedBlocks.get(level).due(m.borrowed, now + KinesisRules.HOLD_GRACE + KinesisRules.RETURN_TICKS);
        touch(ctx, m, now);
        Visuals.kinesisMass(ctx, m.center, caster.getId(), m.volume, m.material.ordinal(), (float) KinesisRules.fill(m.volume, rarity));
        if (!ctx.sustained()) {
            // A single firing (an echo, a rite casting it) has nothing to let go of: it throws what it pulled.
            release(caster, ctx.genome(), ctx.profile(), false);
        }
    }

    /**
     * Whether a kinesis relic has anything to draw on where {@code caster} stands (Jams: no material near, no cast):
     * a block or source it may borrow, or for blood a living creature, within reach of where the mass would hang.
     */
    public static boolean available(LivingEntity caster, RelicGenome genome, CastProfile profile) {
        if (!(caster.level() instanceof ServerLevel)) return false;
        CastContext ctx = CastContext.of(caster, genome, profile, 1.0, true, 5);
        if (caster instanceof net.minecraft.world.entity.Mob mob && mob.getTarget() != null) {
            ctx = ctx.aimed(mob.getTarget().getBoundingBox().getCenter().subtract(ctx.eye()).normalize());
        }
        Mass probe = new Mass(KinesisRules.material(genome.elements()), hold(ctx, KinesisRules.radius(0)), 0);
        if (probe.material == Material.BLOOD) {
            return Targeting.around(ctx, probe.center, KinesisRules.GATHER_RADIUS).stream()
                    .anyMatch(e -> e.getMobType() != MobType.UNDEAD && !EffectPrimitives.boss(e));
        }
        return Casters.mayAlterTerrain(ctx) && !sources(ctx, probe, 1).isEmpty();
    }

    /** Where the mass hangs: in front of the eyes along the aim, short of any wall. */
    private static Vec3 hold(CastContext ctx, double radius) {
        Vec3 eye = ctx.eye(), look = ctx.look();
        Vec3 want = eye.add(look.scale(KinesisRules.holdDistance(radius)));
        BlockHitResult hit = ctx.level().clip(new ClipContext(eye, want, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, ctx.caster()));
        if (hit.getType() == HitResult.Type.MISS) return want;
        Vec3 at = hit.getLocation().subtract(look.scale(radius));
        return at.distanceToSqr(eye) < 1 ? eye.add(look) : at;
    }

    private static void gather(CastContext ctx, Mass m, double want) {
        if (m.material == Material.BLOOD) {
            drawBlood(ctx, m, want);
            return;
        }
        ServerLevel level = ctx.level();
        int n = (int) Math.ceil(want - 1e-6);
        List<BlockPos> found = Casters.mayAlterTerrain(ctx) ? sources(ctx, m, n) : List.of();
        if (found.isEmpty()) return; // nothing left within reach: the mass stays as it is
        BorrowedBlocks borrowed = BorrowedBlocks.get(level);
        long due = level.getGameTime() + KinesisRules.HOLD_GRACE + KinesisRules.RETURN_TICKS;
        for (BlockPos p : found) {
            BlockState state = level.getBlockState(p);
            // Ice relics freeze what they draw: water comes up as ice.
            BlockState looks = m.material == Material.ICE && state.getFluidState().is(FluidTags.WATER) ? Blocks.ICE.defaultBlockState() : state;
            borrowed.borrow(level, p, state, due);
            m.borrowed.add(p.asLong());
            m.volume += want / n;
            Visuals.kinesisPull(ctx, Vec3.atCenterOf(p), m.center, ctx.caster().getId(), net.minecraft.world.level.block.Block.getId(looks));
        }
    }

    /** Up to {@code n} blocks this mass can borrow, nearest first to the ground below where it hangs. */
    private static List<BlockPos> sources(CastContext ctx, Mass m, int n) {
        ServerLevel level = ctx.level();
        LivingEntity caster = ctx.caster();
        // Earth is torn from the ground under where you look; fluids are drawn from anywhere round the mass.
        Vec3 near = m.material == Material.EARTH ? ground(ctx, m.center) : m.center;
        int r = (int) Math.ceil(KinesisRules.GATHER_RADIUS);
        BlockPos c = BlockPos.containing(near);
        List<BlockPos> out = new ArrayList<>();
        PlacedBlocks placed = PlacedBlocks.get(level);
        BlockPos feet = caster.blockPosition();
        for (BlockPos p : BlockPos.betweenClosed(c.offset(-r, -r, -r), c.offset(r, r, r))) {
            if (p.distToCenterSqr(near) > KinesisRules.GATHER_RADIUS * KinesisRules.GATHER_RADIUS) continue;
            BlockState s = level.getBlockState(p);
            if (!takes(m.material, s) || !level.getBlockState(p.above()).isAir() && s.getFluidState().isEmpty()) continue;
            // Never the ground under your own feet.
            if (Math.abs(p.getX() - feet.getX()) <= 1 && Math.abs(p.getZ() - feet.getZ()) <= 1 && p.getY() < feet.getY()) continue;
            if (placed.placed(p)) continue;
            out.add(p.immutable());
        }
        out.sort(Comparator.comparingDouble(p -> p.distToCenterSqr(near)));
        // Asked last and only as far as needed: whether the caster may break it (a claim, spawn protection).
        List<BlockPos> picked = new ArrayList<>();
        for (BlockPos p : out) {
            if (picked.size() >= n) break;
            if (mayBorrow(ctx, p, level.getBlockState(p))) picked.add(p);
        }
        return picked;
    }

    /** What each material can draw on. Solid blocks only from the natural ground, never with anything on top. */
    private static boolean takes(Material m, BlockState s) {
        if (s.hasBlockEntity()) return false;
        return switch (m) {
            case WATER -> source(s, FluidTags.WATER);
            case MAGMA -> source(s, FluidTags.LAVA) || s.is(Blocks.MAGMA_BLOCK);
            case ICE -> source(s, FluidTags.WATER) || s.is(Blocks.ICE) || s.is(Blocks.PACKED_ICE) || s.is(Blocks.BLUE_ICE)
                    || s.is(Blocks.SNOW_BLOCK) || s.is(Blocks.SNOW) || s.is(Blocks.POWDER_SNOW); // snow counts (Jams)
            case EARTH -> s.is(BlockTags.DIRT) || s.is(BlockTags.SAND) || s.is(BlockTags.BASE_STONE_OVERWORLD)
                    || s.is(BlockTags.BASE_STONE_NETHER) || s.is(BlockTags.TERRACOTTA) || s.is(BlockTags.NYLIUM)
                    || s.is(Blocks.GRAVEL) || s.is(Blocks.CLAY) || s.is(Blocks.SNOW_BLOCK) || s.is(Blocks.SOUL_SAND)
                    || s.is(Blocks.SOUL_SOIL) || s.is(Blocks.COBBLESTONE) || s.is(Blocks.MOSSY_COBBLESTONE);
            case BLOOD -> false;
        };
    }

    private static boolean source(BlockState s, net.minecraft.tags.TagKey<net.minecraft.world.level.material.Fluid> fluid) {
        return s.getBlock() instanceof LiquidBlock && s.getFluidState().is(fluid) && s.getFluidState().isSource();
    }

    /** A player borrows only where they could break the block (claims, spawn protection); a mob only with mob griefing on. */
    private static boolean mayBorrow(CastContext ctx, BlockPos p, BlockState s) {
        ServerPlayer player = ctx.player();
        if (player == null) return true; // mayAlterTerrain already asked the mob griefing rule
        if (!ctx.level().mayInteract(player, p)) return false;
        return !MinecraftForge.EVENT_BUS.post(new BlockEvent.BreakEvent(ctx.level(), p, s, player));
    }

    /** The ground below {@code at} (or the aim point, if it hangs over nothing). */
    private static Vec3 ground(CastContext ctx, Vec3 at) {
        BlockHitResult down = ctx.level().clip(new ClipContext(at, at.add(0, -8, 0), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, ctx.caster()));
        if (down.getType() != HitResult.Type.MISS) return down.getLocation().add(0, -0.5, 0);
        return Targeting.blockEnd(ctx, ctx.eye(), ctx.look(), KinesisRules.GATHER_RADIUS * 2).add(0, -0.5, 0);
    }

    /** Blood relics draw from the living round the mass: each draw hurts, and a gout flies to the mass. */
    private static void drawBlood(CastContext ctx, Mass m, double want) {
        List<LivingEntity> donors = Targeting.around(ctx, m.center, KinesisRules.GATHER_RADIUS).stream()
                .filter(e -> e.getMobType() != MobType.UNDEAD && !EffectPrimitives.boss(e))
                .sorted(Comparator.comparingDouble(e -> e.distanceToSqr(m.center)))
                .limit(KinesisRules.BLOOD_SOURCES).toList();
        if (donors.isEmpty()) return;
        double perSecond = ctx.intensity() * (20.0 / Math.max(1, ctx.pulseTicks()));
        for (LivingEntity e : donors) {
            AfflictionService.damage(ctx, e, ctx.profile().damage() * KinesisRules.BLOOD_DRAW_SHARE * perSecond);
            m.volume += want;
            Visuals.kinesisPull(ctx, e.getBoundingBox().getCenter(), m.center, ctx.caster().getId(), -1);
        }
    }

    /** What the hanging mass touches is struck, at most once each {@link KinesisRules#CONTACT_TICKS}. */
    private static void touch(CastContext ctx, Mass m, long now) {
        double radius = KinesisRules.radius(m.volume);
        double perSecond = ctx.intensity() * (20.0 / Math.max(1, ctx.pulseTicks()));
        CastContext hit = ctx.withIntensity(perSecond * KinesisRules.contactShare(KinesisRules.fill(m.volume, ctx.genome().rarity().ordinal())));
        AABB box = new AABB(m.center, m.center).inflate(radius + 0.2);
        double dealt = 0;
        for (LivingEntity e : ctx.level().getEntitiesOfClass(LivingEntity.class, box, e -> Targeting.isValidTarget(ctx, e))) {
            Long last = m.touched.get(e.getId());
            if (last != null && now - last < KinesisRules.CONTACT_TICKS) continue;
            m.touched.put(e.getId(), now);
            dealt += PayloadApplier.applyTo(hit, e);
            if (!EffectPrimitives.boss(e)) {
                Vec3 away = e.position().subtract(m.center).multiply(1, 0, 1);
                away = away.lengthSqr() < 1e-4 ? ctx.look() : away.normalize();
                e.push(away.x * 0.4, 0.15, away.z * 0.4);
                e.hurtMarked = true;
            }
        }
        EffectRunner.heal(hit, dealt);
        if (m.touched.size() > 32) m.touched.values().removeIf(t -> now - t > KinesisRules.CONTACT_TICKS);
    }

    // --- let go -------------------------------------------------------------------------------------

    /** The hold is released: hurl the mass, or with {@code shape} make it a wall or a whip. */
    public static void release(LivingEntity caster, RelicGenome genome, CastProfile profile, boolean shape) {
        if (!(caster.level() instanceof ServerLevel level)) return;
        Mass m = MASSES.remove(new Key(caster.getUUID(), genome.seed()));
        if (m == null) return;
        long now = level.getGameTime();
        CastContext ctx = CastContext.of(caster, genome, profile, 1.0, false, 0);
        if (caster instanceof net.minecraft.world.entity.Mob mob && mob.getTarget() != null) {
            ctx = ctx.aimed(mob.getTarget().getBoundingBox().getCenter().subtract(ctx.eye()).normalize());
        }
        double fill = KinesisRules.fill(m.volume, genome.rarity().ordinal());
        if (m.volume < 0.25) {
            spend(level, m, now + KinesisRules.RETURN_TICKS);
            Visuals.kinesisThrow(ctx, ground(ctx, m.center), caster.getId(), m.volume, 2);
            return;
        }
        if (!shape && caster instanceof net.minecraft.server.level.ServerPlayer sp) com.jams.relicforge.advancement.CodeAdvancements.award(sp, "relics/kinesis");
        if (!shape) hurl(ctx, m, fill);
        else if (m.material.solid) wall(ctx, m, fill);
        else whip(ctx, m, fill);
    }

    private static void hurl(CastContext base, Mass m, double fill) {
        CastContext ctx = base.withIntensity(KinesisRules.hurlShare(fill));
        ServerLevel level = ctx.level();
        LivingEntity caster = ctx.caster();
        Vec3 eye = ctx.eye(), look = ctx.look();
        Vec3 far = eye.add(look.scale(KinesisRules.HURL_RANGE));
        BlockHitResult block = level.clip(new ClipContext(eye, far, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, caster));
        Vec3 to = block.getType() == HitResult.Type.MISS ? far : block.getLocation();
        double radius = KinesisRules.radius(m.volume);
        EntityHitResult ent = ProjectileUtil.getEntityHitResult(level, caster, eye, to, new AABB(eye, to).inflate(1 + radius),
                e -> Targeting.body(e) instanceof LivingEntity le && Targeting.isValidTarget(ctx, le), (float) (0.3 + radius * 0.5));
        if (ent != null) to = ent.getEntity().getBoundingBox().getCenter(); // (a Facsimile's arm or head: where it was aimed)
        int ticks = KinesisRules.flightTicks(m.center.distanceTo(to));
        Visuals.kinesisThrow(ctx, to, caster.getId(), m.volume, 0);
        spend(level, m, level.getGameTime() + ticks + KinesisRules.RETURN_TICKS);
        final Vec3 end = to, dir = to.subtract(m.center).normalize();
        final double splash = KinesisRules.splash(m.volume);
        RelicScheduler.later(ticks, () -> {
            if (caster.isRemoved() || caster.level() != level) return;
            List<LivingEntity> struck = Targeting.around(ctx, end, splash);
            for (LivingEntity e : struck) {
                if (EffectPrimitives.boss(e)) continue;
                double k = 0.3 + 0.6 * fill;
                e.push(dir.x * k, 0.2 + 0.2 * k, dir.z * k);
                e.hurtMarked = true;
            }
            EffectRunner.resolve(ctx, struck, end);
        });
    }

    /** A solid mass slammed down where it hangs, rising as a wall across your aim. */
    private static void wall(CastContext base, Mass m, double fill) {
        CastContext ctx = base.withIntensity(0.6 + 0.4 * fill);
        ServerLevel level = ctx.level();
        Vec3 at = ground(ctx, m.center).add(0, 0.5, 0);
        Visuals.kinesisThrow(ctx, at, ctx.caster().getId(), m.volume, 1);
        // The wall stands for as long as conjured terrain does; its borrowed blocks go back once it's down.
        spend(level, m, level.getGameTime() + DeliveryRules.TERRAIN_TICKS + KinesisRules.RETURN_TICKS);
        Targeting.Hit hit = Conjuring.wall(ctx, at, ctx.look(), KinesisRules.wallHalf(fill));
        EffectRunner.resolve(ctx, hit.targets(), null);
    }

    /** A liquid mass cracked as a whip across everything in front of you. */
    private static void whip(CastContext base, Mass m, double fill) {
        CastContext ctx = base.withIntensity(KinesisRules.whipShare(fill));
        ServerLevel level = ctx.level();
        LivingEntity caster = ctx.caster();
        double reach = KinesisRules.whipReach(fill);
        Vec3 flat = new Vec3(ctx.look().x, 0, ctx.look().z);
        Vec3 dir = flat.lengthSqr() < 1e-4 ? new Vec3(1, 0, 0) : flat.normalize();
        Vec3 right = new Vec3(-dir.z, 0, dir.x);
        Vec3 feet = ctx.feet();
        Visuals.kinesisWhip(ctx, feet.add(0, caster.getBbHeight() * 0.6, 0), dir, reach, caster.getId(), m.material.ordinal());
        spend(level, m, level.getGameTime() + KinesisRules.RETURN_TICKS);
        double cos = Math.cos(KinesisRules.WHIP_HALF_ANGLE);
        RelicScheduler.later(KinesisRules.WHIP_TICKS * 2 / 3, () -> {
            if (caster.isRemoved() || caster.level() != level) return;
            List<LivingEntity> struck = Targeting.inArea(ctx, feet, reach).stream().filter(e -> {
                Vec3 to = new Vec3(e.getX() - feet.x, 0, e.getZ() - feet.z);
                return to.lengthSqr() < 1.0 || to.normalize().dot(dir) > cos;
            }).toList();
            for (LivingEntity e : struck) {
                if (EffectPrimitives.boss(e)) continue;
                // The lash sweeps left to right: it throws what it catches to the right.
                e.push(right.x * 0.7 + dir.x * 0.2, 0.25, right.z * 0.7 + dir.z * 0.2);
                e.hurtMarked = true;
            }
            EffectRunner.resolve(ctx, struck, null);
        });
    }

    /** The hold ended some other way (ran dry, the relic left its slot): the mass falls where it hangs. */
    public static void end(LivingEntity caster, RelicGenome genome) {
        if (!is(genome) || !(caster.level() instanceof ServerLevel level)) return;
        Mass m = MASSES.remove(new Key(caster.getUUID(), genome.seed()));
        if (m == null) return;
        CastContext ctx = CastContext.of(caster, genome, 0);
        Visuals.kinesisThrow(ctx, ground(ctx, m.center), caster.getId(), m.volume, 2);
        spend(level, m, level.getGameTime() + KinesisRules.RETURN_TICKS);
    }

    /** The mass's borrowed blocks come due at {@code due}, a little apart so the ground knits back. */
    private static void spend(ServerLevel level, Mass m, long due) {
        BorrowedBlocks data = BorrowedBlocks.get(level);
        for (int i = 0; i < m.borrowed.size(); i++) data.due(List.of(m.borrowed.get(i)), due + (long) i * KinesisRules.RETURN_STAGGER);
        MASSES.entrySet().removeIf(e -> e.getValue().lastPulse < level.getGameTime() - 400);
    }
}

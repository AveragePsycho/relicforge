package com.jams.relicforge.effect;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.EffectPrimitives;
import com.jams.relicforge.core.control.ChainRules;
import com.jams.relicforge.core.stats.Attribute;
import com.jams.relicforge.network.ChainPacket;
import com.jams.relicforge.network.ModNetwork;
import com.jams.relicforge.registry.ModEffects;
import com.jams.relicforge.stats.StatValues;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Chains between creatures and the world (rf97). Chained: chains burst from the blocks around a
 * creature and hold it until it has struggled each one loose (numbers in core.control.ChainRules).
 * Each chain keeps the point it holds (a little above the creature's feet) within its length of the
 * block it bit into, so a creature held from every side can't move, and one held by a single chain can
 * only swing about it.
 *
 * <p>The server owns the bindings and sends them to everyone who can see the creature
 * ({@link ChainPacket}); clients draw the chains (client.vfx.Chains) and hold their own player to them,
 * since a player's movement is worked out on their own machine. In memory only: a restart frees everyone.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class ChainService {
    private ChainService() {}

    /** What a binding is for. */
    public enum Style {
        /** Chains from the blocks all around: struggle every one loose. */
        CHAINED,
        /** The caster's own hook in the terrain, reeling them in (they let go by jumping). */
        GRAPPLE,
        /** A creature caught by the hook, staked to the ground at the caster's feet and reeled in. */
        YANK
    }

    static final int SYNC_TICKS = 10;

    /** One chain: the block it bit into, the point on its face, its length and health. */
    public static final class Link {
        final BlockPos block;
        final Vec3 anchor;
        double length, health;
        final double maxHealth, start;

        Link(BlockPos block, Vec3 anchor, double length, double health) {
            this.block = block;
            this.anchor = anchor;
            this.length = this.start = length;
            this.health = this.maxHealth = health;
        }

        boolean holds() {
            return health > 0;
        }
    }

    public static final class Binding {
        final LivingEntity entity;
        final Style style;
        final List<Link> links;
        final long seed;
        final int tint;
        int age, hold, lastWrench = -100;
        /** Grapples reel in this much a tick, down to minLength. */
        double reel, minLength;
        boolean changed = true;

        Binding(LivingEntity entity, Style style, List<Link> links, long seed, int tint, int hold) {
            this.entity = entity;
            this.style = style;
            this.links = links;
            this.seed = seed;
            this.tint = tint;
            this.hold = hold;
        }

        boolean anyHolds() {
            for (Link l : links) if (l.holds()) return true;
            return false;
        }
    }

    private static final Map<UUID, Binding> BOUND = new HashMap<>();

    @Nullable
    public static Binding of(LivingEntity e) {
        return BOUND.get(e.getUUID());
    }

    public static boolean isChained(LivingEntity e) {
        Binding b = BOUND.get(e.getUUID());
        return b != null && b.style == Style.CHAINED;
    }

    /** The point a chain holds on this creature: a little below its middle. */
    public static Vec3 holdPoint(LivingEntity e) {
        return e.position().add(0, e.getBbHeight() * 0.45, 0);
    }

    // --- Chained ----------------------------------------------------------------------------------

    /**
     * Chained: up to {@code count} chains from the blocks around {@code target}, holding it for at most
     * {@code holdTicks}. Binding something already chained tops its chains back up. With nothing within
     * reach to bite into (high in the air) it's only rooted for a moment.
     */
    public static void chain(CastContext ctx, LivingEntity target, int count, int holdTicks) {
        if (!target.isAlive() || target == ctx.caster() || target.isSpectator()) return;
        if (target instanceof Player p && (p.isCreative() || p.isSpectator())) return;
        boolean player = target instanceof Player;
        // Status resistance and the Might control cut (rf81) size the hold.
        int hold = Math.min(player ? ChainRules.PLAYER_MAX_TICKS : Integer.MAX_VALUE,
                com.jams.relicforge.stats.StatEffects.statusTicks(target, ModEffects.ROOTED.get(), holdTicks));
        Binding existing = BOUND.get(target.getUUID());
        if (existing != null && existing.style == Style.CHAINED) {
            for (Link l : existing.links) if (l.holds()) l.health = l.maxHealth;
            existing.hold = Math.max(existing.hold, existing.age + hold);
            existing.changed = true;
            return;
        }
        if (existing != null) release(existing, ChainPacket.END_SNAP);
        // The fresh root is the one roll against Might (ControlResistance, rf81): shrugged off, the
        // chains never bite (the cue has played: clods burst at its feet).
        if (!target.hasEffect(ModEffects.ROOTED.get())
                && !target.addEffect(new MobEffectInstance(ModEffects.ROOTED.get(), Math.min(hold, 12), 0, false, false, true), ctx.caster())) return;
        ServerLevel level = ctx.level();
        List<Link> links = anchors(level, target, count, ctx.genome().seed() ^ target.getId());
        if (links.isEmpty()) {
            target.addEffect(new MobEffectInstance(ModEffects.ROOTED.get(), Math.min(hold, 30), 0, false, true), ctx.caster());
            return;
        }
        Binding b = new Binding(target, Style.CHAINED, links, ctx.genome().seed(), ctx.primary().color(), hold);
        BOUND.put(target.getUUID(), b);
        if (target instanceof Mob mob) mob.getNavigation().stop();
        for (Link l : links) {
            BlockState state = level.getBlockState(l.block);
            level.playSound(null, l.anchor.x, l.anchor.y, l.anchor.z, state.getSoundType().getBreakSound(), SoundSource.BLOCKS, 0.7f, 0.8f);
        }
        Vec3 at = holdPoint(target);
        level.playSound(null, at.x, at.y, at.z, SoundEvents.CHAIN_PLACE, SoundSource.PLAYERS, 1.2f, 0.7f);
        sync(b);
    }

    /** Blocks around the creature for chains to bite into, one per chain, each a different block. */
    static List<Link> anchors(ServerLevel level, LivingEntity target, int count, long seed) {
        List<Link> out = new ArrayList<>();
        Vec3 from = holdPoint(target);
        for (double[] d : ChainRules.directions(count, seed)) {
            if (out.size() >= count) break;
            Vec3 to = from.add(d[0] * ChainRules.REACH, d[1] * ChainRules.REACH, d[2] * ChainRules.REACH);
            BlockHitResult hit = level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, target));
            if (hit.getType() != HitResult.Type.BLOCK) continue;
            BlockPos pos = hit.getBlockPos();
            BlockState state = level.getBlockState(pos);
            if (state.isAir() || out.stream().anyMatch(l -> l.block.equals(pos))) continue;
            Vec3 anchor = hit.getLocation();
            out.add(new Link(pos, anchor, anchor.distanceTo(from), ChainRules.CHAIN_HEALTH));
        }
        return out;
    }

    // --- grappling ------------------------------------------------------------------------------------

    /**
     * The grapple delivery: a hook on a chain flies from the hand along the aim. Into a creature, it is
     * staked to the ground at the caster's feet and reeled in (bosses only take the hit); into terrain, it
     * bites and reels the caster in, who swings on it and lets go by jumping. A second grapple replaces the first.
     */
    public static com.jams.relicforge.cast.Targeting.Hit grapple(CastContext ctx) {
        LivingEntity caster = ctx.caster();
        ServerLevel level = ctx.level();
        Binding old = BOUND.get(caster.getUUID());
        if (old != null && old.style == Style.GRAPPLE) release(old, ChainPacket.END_RETRACT);
        else if (old != null) return com.jams.relicforge.cast.Targeting.Hit.none(); // chained or being yanked: no hook to throw
        Vec3 eye = ctx.eye(), look = ctx.look();
        double range = ctx.profile().range();
        Vec3 end = com.jams.relicforge.cast.Targeting.blockEnd(ctx, eye, look, range);
        List<LivingEntity> along = com.jams.relicforge.cast.Targeting.alongRay(ctx, eye, end);
        level.playSound(null, caster.getX(), caster.getEyeY(), caster.getZ(), SoundEvents.CHAIN_PLACE, SoundSource.PLAYERS, 1f, 1.4f);
        if (!along.isEmpty()) {
            LivingEntity target = along.get(0);
            if (!ctx.fromAfar() && !EffectPrimitives.boss(target)) yank(ctx, target);
            return new com.jams.relicforge.cast.Targeting.Hit(List.of(target), target.position(), 1.0, false);
        }
        BlockHitResult hit = level.clip(new ClipContext(eye, eye.add(look.scale(range)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, caster));
        if (hit.getType() != HitResult.Type.BLOCK || ctx.fromAfar()) {
            com.jams.relicforge.cast.Visuals.line(ctx, ctx.hand(), end, 1);
            return com.jams.relicforge.cast.Targeting.Hit.none();
        }
        Vec3 anchor = hit.getLocation();
        Link link = new Link(hit.getBlockPos(), anchor, anchor.distanceTo(holdPoint(caster)), ChainRules.CHAIN_HEALTH);
        Binding b = new Binding(caster, Style.GRAPPLE, new ArrayList<>(List.of(link)), ctx.genome().seed(), ctx.primary().color(),
                ChainRules.GRAPPLE_TICKS);
        // A player climbs and lets out their own chain on their machine; only a creature's grapple reels by itself.
        b.reel = caster instanceof Player ? 0 : ChainRules.GRAPPLE_REEL;
        b.minLength = ChainRules.GRAPPLE_MIN;
        BOUND.put(caster.getUUID(), b);
        BlockState state = level.getBlockState(hit.getBlockPos());
        level.playSound(null, anchor.x, anchor.y, anchor.z, state.getSoundType().getBreakSound(), SoundSource.BLOCKS, 0.9f, 0.7f);
        level.playSound(null, anchor.x, anchor.y, anchor.z, SoundEvents.ANVIL_PLACE, SoundSource.PLAYERS, 0.3f, 1.6f);
        sync(b);
        return new com.jams.relicforge.cast.Targeting.Hit(List.of(), anchor, 1.0, false);
    }

    /** The hook caught a creature: staked to the ground at the caster's feet (or where they stand, in the air) and reeled to it. */
    private static void yank(CastContext ctx, LivingEntity target) {
        if (target instanceof Player p && (p.isCreative() || p.isSpectator())) return;
        Binding existing = BOUND.get(target.getUUID());
        if (existing != null) {
            if (existing.style == Style.CHAINED) return; // already held fast
            release(existing, ChainPacket.END_RETRACT);
        }
        LivingEntity caster = ctx.caster();
        ServerLevel level = ctx.level();
        Vec3 feet = caster.position();
        BlockHitResult down = level.clip(new ClipContext(feet.add(0, 0.2, 0), feet.add(0, -3, 0), ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, caster));
        Vec3 anchor = down.getType() == HitResult.Type.BLOCK ? down.getLocation() : feet;
        BlockPos block = down.getType() == HitResult.Type.BLOCK ? down.getBlockPos() : BlockPos.containing(feet);
        Link link = new Link(block, anchor, anchor.distanceTo(holdPoint(target)), ChainRules.CHAIN_HEALTH);
        Binding b = new Binding(target, Style.YANK, new ArrayList<>(List.of(link)), ctx.genome().seed(), ctx.primary().color(),
                ChainRules.YANK_TICKS);
        b.reel = ChainRules.YANK_REEL;
        b.minLength = ChainRules.YANK_MIN;
        BOUND.put(target.getUUID(), b);
        if (target instanceof Mob mob) mob.getNavigation().stop();
        Vec3 at = holdPoint(target);
        level.playSound(null, at.x, at.y, at.z, SoundEvents.CHAIN_HIT, SoundSource.PLAYERS, 1.1f, 0.7f);
        sync(b);
    }

    /** The length a player's own grapple chain is at now, from their client (clamped; others are told). */
    public static void grappleLength(ServerPlayer player, float length) {
        Binding b = BOUND.get(player.getUUID());
        if (b == null || b.style != Style.GRAPPLE || b.links.isEmpty() || !Float.isFinite(length)) return;
        Link l = b.links.get(0);
        double clamped = Math.max(ChainRules.GRAPPLE_MIN, Math.min(ChainRules.GRAPPLE_MAX_LENGTH, length));
        if (Math.abs(clamped - l.length) > 0.05) {
            l.length = clamped;
            b.changed = true;
        }
    }

    /** Is {@code player} hanging on a grapple thrown by this relic? (Casting it again then lets go: rf72 cast bindings.) */
    public static boolean grappling(LivingEntity player, long seed) {
        Binding b = BOUND.get(player.getUUID());
        return b != null && b.style == Style.GRAPPLE && b.seed == seed;
    }

    /** Lets go of your own grapple; the speed you had carries you on. */
    public static void letGo(LivingEntity caster) {
        Binding b = BOUND.get(caster.getUUID());
        if (b == null || b.style != Style.GRAPPLE) return;
        BOUND.remove(caster.getUUID());
        send(b, ChainPacket.END_RETRACT);
        Vec3 at = holdPoint(caster);
        RelicSounds.play(caster.level(), at.x, at.y, at.z, SoundEvents.CHAIN_BREAK, SoundSource.PLAYERS, 0.6f, 1.5f);
    }

    /**
     * A bound player tugged at their chains (sent by their client): chained, an attack swing wrenches the
     * weakest chain; grappling, a jump lets go (their own client already leapt).
     */
    public static void wrench(ServerPlayer player) {
        Binding b = BOUND.get(player.getUUID());
        if (b != null && b.style == Style.GRAPPLE) {
            release(b, ChainPacket.END_RETRACT);
            player.fallDistance = 0;
            return;
        }
        if (b == null || b.style != Style.CHAINED || b.age < ChainRules.SHOOT_TICKS || b.age - b.lastWrench < ChainRules.WRENCH_TICKS) return;
        b.lastWrench = b.age;
        double might = StatValues.attributes(player).getOrDefault(Attribute.MIGHT, 0.0);
        wear(b, ChainRules.wrench(might));
        Vec3 at = holdPoint(player);
        RelicSounds.play(player.level(), at.x, at.y, at.z, SoundEvents.CHAIN_HIT, SoundSource.PLAYERS, 0.9f, 0.8f + player.getRandom().nextFloat() * 0.3f);
    }

    /** Takes {@code amount} off the weakest chain; it snaps at zero. */
    private static void wear(Binding b, double amount) {
        double[] health = new double[b.links.size()];
        for (int i = 0; i < health.length; i++) health[i] = b.links.get(i).health;
        int i = ChainRules.weakest(health);
        if (i < 0) return;
        Link l = b.links.get(i);
        double before = l.health;
        l.health = Math.max(0, l.health - amount);
        // The display only needs to hear about it in steps (and at once when it snaps).
        if (l.health <= 0) {
            snapped(b, l);
            b.changed = true;
        } else if ((int) (before / l.maxHealth * 4) != (int) (l.health / l.maxHealth * 4)) b.changed = true;
    }

    private static void snapped(Binding b, Link l) {
        if (!(b.entity.level() instanceof ServerLevel level)) return;
        Vec3 mid = l.anchor.lerp(holdPoint(b.entity), 0.5);
        level.playSound(null, mid.x, mid.y, mid.z, SoundEvents.CHAIN_BREAK, SoundSource.PLAYERS, 1.3f, 0.6f + level.random.nextFloat() * 0.2f);
        level.playSound(null, mid.x, mid.y, mid.z, SoundEvents.ANVIL_LAND, SoundSource.PLAYERS, 0.25f, 1.7f);
    }

    // --- every tick ---------------------------------------------------------------------------------

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || BOUND.isEmpty()) return;
        Iterator<Binding> it = BOUND.values().iterator();
        while (it.hasNext()) {
            Binding b = it.next();
            LivingEntity e = b.entity;
            // Creative players can't be held by someone else's chains, but their own grapple still works.
            if (e.isRemoved() || !e.isAlive()
                    || (e instanceof Player p && (p.isSpectator() || (p.isCreative() && b.style != Style.GRAPPLE)))) {
                it.remove();
                send(b, ChainPacket.END_SNAP);
                continue;
            }
            b.age++;
            if (b.style == Style.CHAINED) {
                if (b.age >= ChainRules.SHOOT_TICKS) struggle(b);
                if (!b.anyHolds()) {
                    it.remove();
                    freed(b);
                    continue;
                }
                if (b.age >= b.hold) {
                    it.remove();
                    send(b, ChainPacket.END_RETRACT);
                    unroot(e);
                    continue;
                }
                if (b.age % 5 == 0) e.addEffect(new MobEffectInstance(ModEffects.ROOTED.get(), 12, 0, false, false, true));
            }
            if (b.style != Style.CHAINED) {
                if (b.age >= b.hold || (b.style == Style.YANK && b.age > ChainRules.SHOOT_TICKS + 4 && arrived(b))) {
                    it.remove();
                    send(b, ChainPacket.END_RETRACT);
                    continue;
                }
                // A player's own grapple is climbed and let out on their machine (grappleLength); a creature's reels in here.
                boolean ownGrapple = b.style == Style.GRAPPLE && e instanceof Player;
                boolean payOut = b.style == Style.GRAPPLE && e.isShiftKeyDown();
                if (!ownGrapple) for (Link l : b.links) {
                    if (b.age < ChainRules.SHOOT_TICKS) continue;
                    l.length = payOut ? Math.min(l.start + ChainRules.GRAPPLE_PAY_OUT_MAX, l.length + ChainRules.GRAPPLE_PAY_OUT)
                            : Math.max(b.minLength, l.length - b.reel);
                }
            }
            // Players hold themselves to their chains on their own machine; everything else is held here.
            if (!(e instanceof Player) && b.age >= ChainRules.SHOOT_TICKS) hold(b);
            e.fallDistance = 0;
            if (b.changed || b.age % SYNC_TICKS == 0) sync(b);
        }
    }

    private static void struggle(Binding b) {
        LivingEntity e = b.entity;
        double rate;
        if (e instanceof Player p) rate = ChainRules.playerStruggle(StatValues.attributes(p).getOrDefault(Attribute.MIGHT, 0.0));
        else rate = ChainRules.struggle(e.getMaxHealth(), EffectPrimitives.boss(e));
        wear(b, rate);
        if (e instanceof Mob mob) {
            mob.getNavigation().stop();
            // Now and then it heaves against its chains: the client sees the jolt and the chains rattle.
            if (e.tickCount % 17 == 0 && e.getRandom().nextFloat() < 0.6f) {
                Vec3 at = holdPoint(e);
                RelicSounds.play(e.level(), at.x, at.y, at.z, SoundEvents.CHAIN_STEP, SoundSource.HOSTILE, 0.6f, 0.7f + e.getRandom().nextFloat() * 0.4f);
            }
        }
    }

    /** A yanked creature has been reeled all the way in. */
    private static boolean arrived(Binding b) {
        for (Link l : b.links) if (l.length > b.minLength + 0.05 || holdPoint(b.entity).distanceTo(l.anchor) > b.minLength + 0.8) return false;
        return true;
    }

    /** Keeps the held point within each holding chain's length of its anchor (a few passes), and the body's speed with it. */
    private static void hold(Binding b) {
        LivingEntity e = b.entity;
        if (b.style == Style.GRAPPLE) {
            // A mob on its own grapple is hauled like a player is on their machine: a pull, so it swings.
            Link l = b.links.get(0);
            Vec3 to = l.anchor.subtract(holdPoint(e));
            double over = to.length() - l.length;
            if (over > 0) {
                Vec3 dir = to.normalize(), v = e.getDeltaMovement();
                double away = -v.dot(dir);
                if (away > 0) v = v.add(dir.scale(away));
                e.setDeltaMovement(v.add(dir.scale(ChainRules.pull(over))));
                e.hurtMarked = true;
            }
            return;
        }
        Vec3 p = holdPoint(e);
        Vec3 start = p;
        for (int pass = 0; pass < 3; pass++) {
            for (Link l : b.links) {
                if (!l.holds()) continue;
                Vec3 off = p.subtract(l.anchor);
                double d = off.length(), max = l.length + ChainRules.SLACK;
                if (d > max && d > 1e-6) p = l.anchor.add(off.scale(max / d));
            }
        }
        Vec3 moved = p.subtract(start);
        if (moved.lengthSqr() < 1e-8) return;
        // Moved with collision, so a chain drags a creature along the ground and up against walls, never through them.
        e.move(net.minecraft.world.entity.MoverType.SELF, moved);
        // Reeled against a ledge or slope: it scrambles up rather than sticking at the foot of it.
        if (b.style == Style.YANK && e.horizontalCollision && e.onGround()) {
            e.setDeltaMovement(e.getDeltaMovement().x, 0.42, e.getDeltaMovement().z);
        }
        Vec3 v = e.getDeltaMovement();
        Vec3 dir = moved.normalize();
        double out = v.dot(dir.scale(-1));
        // Take away the speed that pulled against the chain; what's left swings it about the anchor.
        if (out > 0) e.setDeltaMovement(v.add(dir.scale(out)));
        e.hurtMarked = true;
    }

    private static void freed(Binding b) {
        send(b, ChainPacket.END_SNAP);
        unroot(b.entity);
        Vec3 at = holdPoint(b.entity);
        b.entity.level().playSound(null, at.x, at.y, at.z, SoundEvents.CHAIN_FALL, SoundSource.PLAYERS, 1f, 0.8f);
    }

    /** The short rooting the chains kept topped up goes with them. */
    private static void unroot(LivingEntity e) {
        MobEffectInstance r = e.getEffect(ModEffects.ROOTED.get());
        if (r != null && r.getDuration() <= 12) e.removeEffect(ModEffects.ROOTED.get());
    }

    /** Ends a binding now: {@code end} is how the chains leave (ChainPacket.END_SNAP or END_RETRACT). */
    public static void release(Binding b, int end) {
        if (BOUND.remove(b.entity.getUUID()) == null) return;
        send(b, end);
        if (b.style == Style.CHAINED) unroot(b.entity);
    }

    public static void release(LivingEntity e, int end) {
        Binding b = BOUND.get(e.getUUID());
        if (b != null) release(b, end);
    }

    private static void sync(Binding b) {
        b.changed = false;
        send(b, ChainPacket.UPDATE);
    }

    private static void send(Binding b, int mode) {
        LivingEntity e = b.entity;
        if (e.level().isClientSide()) return;
        List<ChainPacket.Link> links = new ArrayList<>(b.links.size());
        for (Link l : b.links) links.add(new ChainPacket.Link(l.anchor, l.length, (float) (l.health / l.maxHealth)));
        ModNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> e),
                new ChainPacket(e.getId(), mode, b.style.ordinal(), b.seed, b.tint, b.age, (float) b.reel, (float) b.minLength, links));
    }

    @SubscribeEvent
    public static void onDeath(LivingDeathEvent event) {
        Binding b = BOUND.get(event.getEntity().getUUID());
        if (b != null) release(b, ChainPacket.END_SNAP);
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        BOUND.clear();
    }
}

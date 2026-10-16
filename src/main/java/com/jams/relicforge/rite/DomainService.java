package com.jams.relicforge.rite;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.block.RelicSpikeBlock;
import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.Casters;
import com.jams.relicforge.cast.ElementStyle;
import com.jams.relicforge.cast.PayloadApplier;
import com.jams.relicforge.cast.Targeting;
import com.jams.relicforge.cast.Visuals;
import com.jams.relicforge.core.rite.DomainRules;
import com.jams.relicforge.core.rite.Rite;
import com.jams.relicforge.core.stats.Stats;
import com.jams.relicforge.core.visual.ConjureMotion;
import com.jams.relicforge.core.visual.ShellShape;
import com.jams.relicforge.effect.AfflictionService;
import com.jams.relicforge.effect.RelicScheduler;
import com.jams.relicforge.effect.RelicSounds;
import com.jams.relicforge.effect.TerrainSpikes;
import com.jams.relicforge.network.VfxPacket;
import com.jams.relicforge.registry.ModBlocks;
import com.jams.relicforge.spatial.SpatialCore;
import com.jams.relicforge.stats.StatValues;
import com.jams.relicforge.support.SupportService;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityTeleportEvent;
import net.minecraftforge.event.entity.ProjectileImpactEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.event.level.ExplosionEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Established domains in play (core.rite.DomainRite, rf91). Casting closes a sphere of the relic's own
 * material over the caster and everything near: masonry walls grinding up out of the ground, a crystal
 * crown closing last. While it stands:
 * <ul>
 *   <li>nothing inside gets out: its blocks can't be broken from inside, the ground inside can't be dug,
 *       and pearls, chorus fruit and endermen can't jump the wall;</li>
 *   <li>from outside it can be cracked: blows, digging, explosions and arrows on the shell wear down its
 *       integrity, cracks spreading from each blow, and at nothing it caves in;</li>
 *   <li>every beat, a shard tears out of the wall into every enemy inside and lands the relic's payload:
 *       the sure-hit. A barrier shell (support) is the simple domain: the shard only strikes the shell;</li>
 *   <li>casting another domain into it is a clash: the stronger stands, the weaker collapses.</li>
 * </ul>
 * When it falls (ended, released, cracked, lost a clash, or its caster gone) every relic the caster
 * holds burns out for a while. Players only (RiteRuntime.PLAYER_ONLY). In memory only: the shell's
 * blocks carry a scheduled melt as a backstop, so a restart mid-domain still clears them.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class DomainService {
    private DomainService() {}

    /** Ticks the shell comes down over, crown first. */
    static final int FALL_TICKS = 16;
    /** A struck shell rings at most this often (blows land every tick in creative). */
    static final int HIT_SOUND_EVERY = 3;

    enum End { EXPIRED, RELEASED, CRACKED, CLASH, GONE }

    static final class Domain {
        final CastContext ctx;
        final Rite rite;
        final ServerLevel level;
        final BlockPos center;
        final Vec3 middle;
        final int radius;
        final long closedAt, endsAt;
        final double maxIntegrity;
        final Set<Long> blocks = new HashSet<>();
        double integrity;
        long nextBeat;
        long lastHitSound;
        int crackStage = -1;
        /** Shell blocks showing cracks (only these need them cleared when it falls). */
        final Set<Long> cracked = new HashSet<>();
        /** Where each creature inside last stood inside, to put back anything that gets out anyway. */
        final Map<UUID, Vec3> inside = new HashMap<>();
        boolean ended;

        Domain(CastContext ctx, Rite rite, BlockPos center, int radius, long now) {
            this.ctx = ctx;
            this.rite = rite;
            this.level = ctx.level();
            this.center = center;
            this.middle = Vec3.atBottomCenterOf(center);
            this.radius = radius;
            this.closedAt = now + ConjureMotion.placeDelay(DomainRules.CLOSE_TICKS);
            this.endsAt = now + Math.round(rite.num("seconds", 14) * 20);
            this.maxIntegrity = Math.max(1, rite.num("integrity", 60));
            this.integrity = maxIntegrity;
            this.nextBeat = closedAt;
        }

        UUID owner() {
            return ctx.caster().getUUID();
        }

        double distance(Vec3 p) {
            return p.distanceTo(middle);
        }

        boolean contains(Vec3 p) {
            return DomainRules.inside(distance(p), radius);
        }

        /** Within the shell's reach: inside it, or in it. */
        boolean encloses(BlockPos pos) {
            return !DomainRules.outside(distance(Vec3.atBottomCenterOf(pos)), radius);
        }

        double power() {
            return DomainRules.power(ctx.profile().damage(), StatValues.effective(ctx.caster(), Stats.ELEMENT_POWER), integrity);
        }
    }

    private static final List<Domain> ACTIVE = new ArrayList<>();
    /** Shell blocks by level and position. */
    private static final Map<ResourceKey<Level>, Map<Long, Domain>> SHELL = new HashMap<>();

    public static final RiteHandler HANDLER = new RiteHandler() {
        @Override
        public Targeting.Hit cast(CastContext ctx, Rite rite) {
            if (ctx.caster() instanceof ServerPlayer p && !ctx.echo() && ctx.depth() == 0) establish(p, ctx, rite);
            return Targeting.Hit.none();
        }
    };

    // --- establishing ------------------------------------------------------------------------------

    static void establish(ServerPlayer p, CastContext ctx, Rite rite) {
        // Casting while your domain stands lets it fall (whichever relic you cast: you hold one domain at a time).
        Domain own = ownedBy(p);
        if (own != null) {
            collapse(own, End.RELEASED);
            return;
        }
        if (!Casters.mayAlterTerrain(ctx) || !p.mayBuild()) return;
        ServerLevel level = ctx.level();
        long now = level.getGameTime();
        BlockPos center = p.blockPosition();
        int radius = Math.max(4, rite.integer("radius", 8));
        Domain d = new Domain(ctx.withIntensity(1.0), rite, center, radius, now);

        // A clash: every domain this one would cut into weighs against it.
        for (Domain other : List.copyOf(ACTIVE)) {
            if (other.level != level || !DomainRules.overlap(other.distance(d.middle), radius, other.radius)) continue;
            int verdict = DomainRules.clash(d.power(), other.power());
            String theirs = other.ctx.genome().signature().name(), mine = ctx.genome().signature().name();
            if (verdict > 0) {
                tell(other.ctx.caster(), Component.translatable("message.relicforge.rite.domain.clash_lost", mine));
                tell(p, Component.translatable("message.relicforge.rite.domain.clash_won", theirs));
                collapse(other, End.CLASH);
                continue;
            }
            if (verdict < 0) {
                tell(p, Component.translatable("message.relicforge.rite.domain.clash_lost", theirs));
                tell(other.ctx.caster(), Component.translatable("message.relicforge.rite.domain.clash_won", mine));
            } else {
                tell(p, Component.translatable("message.relicforge.rite.domain.clash_even"));
                tell(other.ctx.caster(), Component.translatable("message.relicforge.rite.domain.clash_even"));
                collapse(other, End.CLASH);
            }
            // This one never forms, and its caster pays for it.
            Visuals.send(level, VfxPacket.Kind.DOMAIN_CLOSE, ctx.genome(), Vec3.atLowerCornerOf(center), Vec3.atLowerCornerOf(center),
                    radius, 1);
            burnout(p, rite);
            return;
        }

        String element = ctx.genome().elements().isEmpty() ? "" : ctx.genome().elements().get(0);
        BlockState wall = state(element, false), crown = state(element, true);
        int meltTicks = (int) (d.endsAt - now) + 100; // a backstop: the shell is taken down well before
        int planned = 0;
        for (DomainRules.Cell c : DomainRules.shell(radius)) {
            BlockPos pos = center.offset(c.dx(), c.dy(), c.dz());
            if (!level.isInWorldBounds(pos) || !level.isLoaded(pos) || !level.mayInteract(p, pos)) continue;
            // Ground and walls already there are part of it; a shell that just lost a clash makes way.
            if (!level.getBlockState(pos).canBeReplaced() && !fallen(level, pos)) continue;
            BlockState state = c.crown() ? crown : wall;
            planned++;
            RelicScheduler.later(ConjureMotion.placeDelay(c.delay()), () -> place(d, pos, state, meltTicks));
        }
        if (planned == 0) {
            tell(p, Component.translatable("message.relicforge.rite.domain.no_room"));
            return;
        }
        ACTIVE.add(d);
        Visuals.send(level, VfxPacket.Kind.DOMAIN_OPEN, ctx.genome(), Vec3.atLowerCornerOf(center), Vec3.atLowerCornerOf(center), radius,
                d.endsAt - now);
        RelicSounds.play(level, d.middle.x, d.middle.y, d.middle.z, SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 1.2f, 0.5f);
        announce(d);
    }

    /** The shell's two materials: masonry walls and a crystal crown, in the relic's element. */
    public static BlockState state(String element, boolean crown) {
        return (crown ? ModBlocks.RELIC_WALL.get() : ModBlocks.RELIC_RAMPART.get()).defaultBlockState()
                .setValue(RelicSpikeBlock.ELEMENT, ElementStyle.index(element))
                .setValue(RelicSpikeBlock.PERMANENT, false);
    }

    /** One shell block arrives. Whoever stands in its way is shoved to the side of the wall they're on. */
    private static void place(Domain d, BlockPos pos, BlockState state, int meltTicks) {
        if (d.ended || !d.level.isLoaded(pos)) return;
        if (fallen(d.level, pos)) {
            Domain old = shellAt(d.level, pos);
            SHELL.get(d.level.dimension()).remove(pos.asLong());
            TerrainSpikes.vanish(d.level, pos, old.cracked.contains(pos.asLong()));
        }
        if (!d.level.getBlockState(pos).canBeReplaced()) return;
        for (LivingEntity e : d.level.getEntitiesOfClass(LivingEntity.class, new AABB(pos), Entity::isAlive)) shove(d, e);
        TerrainSpikes.conjure(d.ctx, pos, state, false, meltTicks);
        d.blocks.add(pos.asLong());
        SHELL.computeIfAbsent(d.level.dimension(), k -> new HashMap<>()).put(pos.asLong(), d);
    }

    /** A block of a shell that has already fallen and is still coming down. */
    private static boolean fallen(Level level, BlockPos pos) {
        Domain old = shellAt(level, pos);
        return old != null && old.ended;
    }

    /** Whether {@code pos} is a block of a standing domain's shell (its backstop melt then waits). */
    public static boolean standing(Level level, BlockPos pos) {
        Domain d = shellAt(level, pos);
        return d != null && !d.ended;
    }

    private static void shove(Domain d, LivingEntity e) {
        Vec3 off = e.position().subtract(d.middle).multiply(1, 0, 1);
        Vec3 dir = off.lengthSqr() < 1e-6 ? new Vec3(1, 0, 0) : off.normalize();
        boolean in = d.distance(e.getBoundingBox().getCenter()) < d.radius;
        double to = in ? d.radius - 1.4 : d.radius + 1.4;
        Vec3 dest = d.middle.add(dir.scale(to));
        e.teleportTo(dest.x, e.getY(), dest.z);
    }

    private static void announce(Domain d) {
        Component title = Component.translatable("title.relicforge.domain").withStyle(ChatFormatting.DARK_RED);
        Component name = Component.literal(d.ctx.genome().signature().name()).withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC);
        for (ServerPlayer sp : d.level.getEntitiesOfClass(ServerPlayer.class, new AABB(d.middle, d.middle).inflate(d.radius + 2))) {
            if (d.distance(sp.position()) > d.radius + 1) continue;
            sp.connection.send(new ClientboundSetTitlesAnimationPacket(4, 36, 12));
            sp.connection.send(new ClientboundSetSubtitleTextPacket(name));
            sp.connection.send(new ClientboundSetTitleTextPacket(title));
        }
    }

    // --- while it stands ---------------------------------------------------------------------------

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || ACTIVE.isEmpty()) return;
        for (Domain d : List.copyOf(ACTIVE)) {
            LivingEntity caster = d.ctx.caster();
            long now = d.level.getGameTime();
            if (Casters.gone(caster) || caster.level() != d.level) {
                collapse(d, End.GONE);
                continue;
            }
            if (now >= d.endsAt) {
                collapse(d, End.EXPIRED);
                continue;
            }
            if (now >= d.closedAt) keepIn(d);
            if (now >= d.nextBeat) {
                d.nextBeat = now + DomainRules.beatTicks(d.rite.num("beat", 2));
                for (LivingEntity target : targets(d)) strike(d, target);
            }
        }
    }

    /**
     * The safety net under the seal: a creature that was inside last tick and is now well outside got
     * through some gap (a door in the wall, a trapdoor, a power that moves it) and is put back.
     */
    private static void keepIn(Domain d) {
        Map<UUID, Vec3> now = new HashMap<>();
        for (LivingEntity e : d.level.getEntitiesOfClass(LivingEntity.class, new AABB(d.middle, d.middle).inflate(d.radius + 4),
                Entity::isAlive)) {
            double dist = d.distance(e.position());
            Vec3 was = d.inside.get(e.getUUID());
            if (d.contains(e.position())) now.put(e.getUUID(), e.position());
            else if (was != null && DomainRules.outside(dist - 1, d.radius)) {
                e.teleportTo(was.x, was.y, was.z);
                e.setDeltaMovement(Vec3.ZERO);
                now.put(e.getUUID(), was);
                if (e instanceof Player pl) tell(pl, Component.translatable("message.relicforge.rite.domain.holds"));
            } else if (was != null) now.put(e.getUUID(), was); // at the wall: still in
        }
        d.inside.clear();
        d.inside.putAll(now);
    }

    /** Every enemy inside: whatever the relic may hit, but never the caster's team or pets. */
    private static List<LivingEntity> targets(Domain d) {
        LivingEntity caster = d.ctx.caster();
        return d.level.getEntitiesOfClass(LivingEntity.class, new AABB(d.middle, d.middle).inflate(d.radius),
                e -> Targeting.isValidTarget(d.ctx, e) && d.contains(e.getBoundingBox().getCenter()) && !caster.isAlliedTo(e)
                        && !(e instanceof TamableAnimal pet && pet.isOwnedBy(caster)));
    }

    /** A shard tears out of the wall behind the target and lands on it: the payload, when it arrives. */
    private static void strike(Domain d, LivingEntity target) {
        Vec3 aim = target.getBoundingBox().getCenter();
        Vec3 out = aim.subtract(d.middle);
        if (out.lengthSqr() < 0.25) out = new Vec3(0, 1, 0);
        Vec3 dir = out.normalize();
        // From the wall past them, a little above, so it comes down at them.
        Vec3 from = d.middle.add(dir.scale(d.radius - 0.7));
        if (from.y < d.middle.y + 1.5) from = new Vec3(from.x, d.middle.y + 1.5 + d.level.random.nextDouble(), from.z);
        int flight = ShellShape.flight(from.distanceTo(aim)) / 2 + 2;
        Visuals.send(d.level, VfxPacket.Kind.DOMAIN_STRIKE, d.ctx.genome(), from, aim, flight, 0);
        RelicScheduler.later(flight, () -> {
            if (d.ended || !target.isAlive() || !d.contains(target.getBoundingBox().getCenter())) return;
            double share = d.rite.num("share", 0.5);
            if (SupportService.hasBarrier(target)) {
                // The simple domain: the shard spends itself on the shell, and nothing else of the payload lands.
                AfflictionService.damage(d.ctx, target, d.ctx.profile().damage() * share);
            } else {
                PayloadApplier.applyTo(d.ctx.withIntensity(share), target);
            }
        });
    }

    // --- sealed in, cracked from outside -----------------------------------------------------------

    @Nullable
    private static Domain shellAt(Level level, BlockPos pos) {
        Map<Long, Domain> m = SHELL.get(level.dimension());
        return m == null ? null : m.get(pos.asLong());
    }

    /** A standing domain whose shell reaches {@code pos}, or null. */
    @Nullable
    private static Domain enclosing(Level level, BlockPos pos) {
        for (Domain d : ACTIVE) if (d.level == level && d.encloses(pos)) return d;
        return null;
    }

    private static boolean layer(Domain d, BlockPos pos) {
        return DomainRules.inShell(pos.getX() - d.center.getX(), pos.getY() - d.center.getY(), pos.getZ() - d.center.getZ(), d.radius);
    }

    @Nullable
    private static Domain holding(Entity e) {
        for (Domain d : ACTIVE) if (d.level == e.level() && d.contains(e.position())) return d;
        return null;
    }

    @Nullable
    private static Domain ownedBy(LivingEntity caster) {
        for (Domain d : ACTIVE) if (d.ctx.caster() == caster) return d;
        return null;
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onBreak(BlockEvent.BreakEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level) || ACTIVE.isEmpty()) return;
        BlockPos pos = event.getPos();
        Player player = event.getPlayer();
        Domain shell = shellAt(level, pos);
        if (shell != null) {
            event.setCanceled(true);
            if (DomainRules.outside(shell.distance(player.position()), shell.radius)) wear(shell, DomainRules.DIG_DAMAGE, pos);
            else tell(player, Component.translatable("message.relicforge.rite.domain.holds"));
            return;
        }
        // The ground inside is part of it, and so is whatever stands in the shell's layer: no digging out (or in).
        Domain d = enclosing(level, pos);
        if (d == null) return;
        boolean out = DomainRules.outside(d.distance(player.position()), d.radius);
        if (layer(d, pos)) {
            event.setCanceled(true);
            if (out) wear(d, DomainRules.DIG_DAMAGE, pos);
            else tell(player, Component.translatable("message.relicforge.rite.domain.holds"));
        } else if (!out) {
            event.setCanceled(true);
            tell(player, Component.translatable("message.relicforge.rite.domain.holds"));
        }
    }

    @SubscribeEvent
    public static void onLeftClick(PlayerInteractEvent.LeftClickBlock event) {
        if (!(event.getLevel() instanceof ServerLevel level) || ACTIVE.isEmpty()) return;
        if (event.getAction() != PlayerInteractEvent.LeftClickBlock.Action.START) return;
        Domain shell = shellAt(level, event.getPos());
        if (shell == null) return;
        Player player = event.getEntity();
        if (!DomainRules.outside(shell.distance(player.position()), shell.radius)) return;
        double blow = player.getAttributeValue(Attributes.ATTACK_DAMAGE) * Math.max(0.2, player.getAttackStrengthScale(0.5f));
        wear(shell, Math.max(1, blow), event.getPos());
    }

    @SubscribeEvent
    public static void onExplosion(ExplosionEvent.Detonate event) {
        if (!(event.getLevel() instanceof ServerLevel level) || ACTIVE.isEmpty()) return;
        Map<Domain, BlockPos> struck = new HashMap<>();
        event.getAffectedBlocks().removeIf(pos -> {
            Domain shell = shellAt(level, pos);
            if (shell != null) {
                struck.putIfAbsent(shell, pos);
                return true;
            }
            return enclosing(level, pos) != null; // nor does the ground inside, or in its layer, give way
        });
        Vec3 at = event.getExplosion().getPosition();
        struck.forEach((d, pos) -> {
            if (DomainRules.outside(d.distance(at), d.radius)) wear(d, DomainRules.EXPLOSION_DAMAGE, pos);
        });
    }

    @SubscribeEvent
    public static void onProjectile(ProjectileImpactEvent event) {
        if (!(event.getRayTraceResult() instanceof BlockHitResult hit) || !(event.getEntity().level() instanceof ServerLevel level)) return;
        if (ACTIVE.isEmpty()) return;
        Domain shell = shellAt(level, hit.getBlockPos());
        if (shell != null && DomainRules.outside(shell.distance(event.getEntity().position()), shell.radius)) {
            wear(shell, DomainRules.PROJECTILE_DAMAGE, hit.getBlockPos());
        }
    }

    @SubscribeEvent
    public static void onPearl(EntityTeleportEvent.EnderPearl event) {
        sealed(event);
    }

    @SubscribeEvent
    public static void onChorus(EntityTeleportEvent.ChorusFruit event) {
        sealed(event);
    }

    @SubscribeEvent
    public static void onEnderman(EntityTeleportEvent.EnderEntity event) {
        sealed(event);
    }

    /** No jumping the wall, either way. */
    private static void sealed(EntityTeleportEvent event) {
        if (ACTIVE.isEmpty()) return;
        Entity e = event.getEntity();
        Vec3 from = new Vec3(event.getPrevX(), event.getPrevY(), event.getPrevZ());
        for (Domain d : ACTIVE) {
            if (d.level != e.level()) continue;
            if (d.contains(from) != d.contains(event.getTarget())) {
                event.setCanceled(true);
                if (e instanceof Player p) tell(p, Component.translatable("message.relicforge.rite.domain.holds"));
                return;
            }
        }
    }

    /** A blow on the shell at {@code pos}: it wears, cracks spread around the blow, and at nothing it caves in. */
    private static void wear(Domain d, double amount, BlockPos pos) {
        if (d.ended) return;
        d.integrity -= amount;
        long now = d.level.getGameTime();
        BlockState state = d.level.getBlockState(pos);
        if (now - d.lastHitSound >= HIT_SOUND_EVERY) {
            d.lastHitSound = now;
            Visuals.crumble(d.level, pos, state); // chips fly off where it was struck
            RelicSounds.play(d.level, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, state.getSoundType().getBreakSound(),
                    SoundSource.BLOCKS, 0.9f, 0.6f);
        }
        if (d.integrity <= 0) {
            Component name = Component.literal(d.ctx.genome().signature().name());
            for (ServerPlayer sp : d.level.getEntitiesOfClass(ServerPlayer.class, new AABB(d.middle, d.middle).inflate(d.radius + 8))) {
                tell(sp, Component.translatable("message.relicforge.rite.domain.cracked", name));
            }
            collapse(d, End.CRACKED);
            return;
        }
        int stage = DomainRules.crackStage(d.integrity, d.maxIntegrity);
        // Cracks spread only when they deepen; between, only the struck block shows them (a packet, not dozens).
        if (stage == d.crackStage) {
            if (shellAt(d.level, pos) == d && d.cracked.add(pos.asLong())) d.level.destroyBlockProgress(TerrainSpikes.breakerId(pos), pos, stage);
            return;
        }
        d.crackStage = stage;
        double spread = DomainRules.CRACK_SPREAD;
        int s = (int) Math.ceil(spread);
        for (int dx = -s; dx <= s; dx++) for (int dy = -s; dy <= s; dy++) for (int dz = -s; dz <= s; dz++) {
            if (dx * dx + dy * dy + dz * dz > spread * spread) continue;
            BlockPos p = pos.offset(dx, dy, dz);
            if (shellAt(d.level, p) != d) continue;
            // Cracks are deepest where it was struck.
            int here = Math.max(0, stage - (int) Math.round(Math.sqrt(dx * dx + dy * dy + dz * dz)));
            d.level.destroyBlockProgress(TerrainSpikes.breakerId(p), p, here);
            d.cracked.add(p.asLong());
        }
    }

    // --- falling -----------------------------------------------------------------------------------

    static void collapse(Domain d, End why) {
        if (d.ended) return;
        d.ended = true;
        ACTIVE.remove(d);
        Map<Long, Domain> shell = SHELL.get(d.level.dimension());
        List<BlockPos> blocks = new ArrayList<>();
        for (long l : d.blocks) blocks.add(BlockPos.of(l));
        // Crown first, the walls after it, down to the ground.
        blocks.sort(Comparator.comparingInt((BlockPos b) -> b.getY()).reversed());
        int per = Math.max(1, (int) Math.ceil(blocks.size() / (double) FALL_TICKS));
        for (int i = 0; i < blocks.size(); i += per) {
            List<BlockPos> wave = blocks.subList(i, Math.min(blocks.size(), i + per));
            List<BlockPos> copy = List.copyOf(wave);
            RelicScheduler.later(1 + i / per, () -> {
                for (BlockPos pos : copy) {
                    // Only its own blocks: a clash's winner may already have built over this spot.
                    if (shell == null || shell.get(pos.asLong()) != d) continue;
                    shell.remove(pos.asLong());
                    if (d.level.getBlockState(pos).getBlock() instanceof RelicSpikeBlock) {
                        TerrainSpikes.vanish(d.level, pos, d.cracked.contains(pos.asLong()));
                    }
                }
            });
        }
        Visuals.send(d.level, VfxPacket.Kind.DOMAIN_CLOSE, d.ctx.genome(), Vec3.atLowerCornerOf(d.center), Vec3.atLowerCornerOf(d.center),
                d.radius, why == End.CRACKED || why == End.CLASH ? 1 : 0);
        RelicSounds.play(d.level, d.middle.x, d.middle.y + d.radius * 0.5, d.middle.z,
                why == End.CRACKED ? SoundEvents.GLASS_BREAK : SoundEvents.DEEPSLATE_BRICKS_BREAK, SoundSource.BLOCKS, 1.4f, 0.5f);
        if (d.ctx.caster() instanceof ServerPlayer p) {
            if (why == End.GONE) burnNow(p, d.rite); // they may be leaving: it must land before they're saved
            else burnout(p, d.rite);
        }
    }

    /** A caster logging out takes their domain down first, so the burnout is saved with them. */
    @SubscribeEvent
    public static void onLogout(net.minecraftforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent event) {
        if (ACTIVE.isEmpty()) return;
        Domain own = ownedBy(event.getEntity());
        if (own != null) collapse(own, End.GONE);
    }

    /**
     * Every relic the caster holds burns out. Next tick, so a release cast's own cooldown (set after the
     * cast) doesn't shorten it.
     */
    private static void burnout(ServerPlayer p, Rite rite) {
        RelicScheduler.later(1, () -> burnNow(p, rite));
    }

    private static void burnNow(ServerPlayer p, Rite rite) {
        int ticks = (int) Math.round(rite.num("burnout", 40) * 20);
        SpatialCore.get(p).ifPresent(core -> {
            for (int i = 0; i < SpatialCore.SEATS; i++) core.setCooldown(i, Math.max(core.cooldown(i), ticks));
            if (!p.isRemoved()) tell(p, Component.translatable("message.relicforge.rite.domain.burnout", ticks / 20));
        });
    }

    private static void tell(LivingEntity who, Component message) {
        if (who instanceof ServerPlayer sp) sp.displayClientMessage(message.copy().withStyle(ChatFormatting.DARK_RED), true);
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        ACTIVE.clear();
        SHELL.clear();
    }
}

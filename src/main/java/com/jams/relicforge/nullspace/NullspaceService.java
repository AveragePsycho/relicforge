package com.jams.relicforge.nullspace;

import com.jams.relicforge.rite.CornerstoneSounds;
import com.jams.relicforge.RelicForge;
import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.PayloadApplier;
import com.jams.relicforge.cast.Targeting;
import com.jams.relicforge.cast.Visuals;
import com.jams.relicforge.core.cast.CastBindings;
import com.jams.relicforge.core.cast.ResourceKind;
import com.jams.relicforge.core.nullspace.Hush;
import com.jams.relicforge.core.nullspace.NullRules;
import com.jams.relicforge.core.nullspace.NullSpec;
import com.jams.relicforge.core.nullspace.NullspacePanel;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.rite.NullspaceRite;
import com.jams.relicforge.core.rite.Rite;
import com.jams.relicforge.core.ui.panel.Page;
import com.jams.relicforge.core.ui.panel.PanelAction;
import com.jams.relicforge.effect.RelicSounds;
import com.jams.relicforge.network.VfxPacket;
import com.jams.relicforge.rite.RiteHandler;
import com.jams.relicforge.spatial.SpatialCore;
import com.jams.relicforge.summon.ThrallService;
import com.jams.relicforge.support.Allies;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.AbstractHurtingProjectile;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.Tags;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Nullspace in play (rf445, core.rite.NullspaceRite). The field follows a player whose {@code null_field} relic is
 * toggled on (CastingService pays its upkeep, through {@link #upkeep}); its points stand where they were set, by
 * sneak-cast ({@link #point}) or by a hit ({@link #HANDLER}'s trigger). Everything is in memory: a field is
 * re-raised by the toggle after a restart, a point simply ends. The Hush lives on the relic's stack
 * ({@link #HUSH}), written every couple of seconds while the field learns.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class NullspaceService {
    private NullspaceService() {}

    /** The stack tag holding the relic's Hush (core.nullspace.Hush as JSON). */
    public static final String HUSH = "RelicforgeHush";
    /** The slowing a field puts on creatures wading in (one id, so it never stacks). */
    static final UUID SLOW_ID = UUID.fromString("5d0e7c8a-3b1f-4e7a-9c42-6f0b1a2d3e43");
    /** Ticks between Hush writes, field pulses to the client, and between point presses. */
    static final int FLUSH_EVERY = 40, PULSE_EVERY = 10, POINT_GAP = 8;

    /** A player's raised field. */
    static final class Field {
        final ServerPlayer player;
        /** Where it was raised: what it holds is let go here, even after its bearer has moved on. */
        final ServerLevel level;
        /** Shots it sent back (entity ids): they fly on, never banked at the edge. */
        final Set<Integer> returned = new HashSet<>();
        RelicGenome genome;
        NullSpec spec;
        long since;
        Hush hush;
        /** Shots it holds: entity id to how to let them go. */
        final Map<Integer, Held> held = new HashMap<>();
        /** Creatures it has slowed (entity ids), to lift the slowing off. */
        final Set<Integer> slowed = new HashSet<>();
        /** Things already counted into the Hush this time the field is up (entity ids). */
        final Set<Integer> counted = new HashSet<>();
        /** Stops not yet written to the stack: kind to (name, count). */
        final Map<String, Object[]> pending = new LinkedHashMap<>();

        Field(ServerPlayer player, RelicGenome genome, NullSpec spec, long now) {
            this.player = player;
            this.level = player.serverLevel();
            this.genome = genome;
            this.spec = spec;
            this.since = now;
        }

        Vec3 centre() {
            return player.position().add(0, player.getBbHeight() * 0.55, 0);
        }

        double poise() {
            return NullRules.poise(player.level().getGameTime() - since, spec.poiseSeconds());
        }

        boolean known(String kind) {
            return hush != null && hush.known(kind, spec.know());
        }
    }

    /**
     * How to let a held shot go: whether it had gravity off before, and (for your own shots banked at the edge) the
     * motion it goes on with, else null to just fall.
     */
    record Held(boolean noGravity, Vec3 motion) {}

    /** A standing point. */
    static final class Point {
        final LivingEntity owner;
        final CastContext ctx;
        final NullRules.Point kind;
        final ServerLevel level;
        final Vec3 centre;
        final double radius;
        final long start, end;
        final boolean refract;

        Point(CastContext ctx, NullRules.Point kind, Vec3 centre, double radius, int ticks, boolean refract) {
            this.owner = ctx.caster();
            this.ctx = ctx;
            this.kind = kind;
            this.level = ctx.level();
            this.centre = centre;
            this.radius = radius;
            this.start = level.getGameTime();
            this.end = start + ticks;
            this.refract = refract;
        }

        double grown(long now) {
            return Math.min(1, (now - start) / 20.0);
        }
    }

    private static final Map<UUID, Field> FIELDS = new ConcurrentHashMap<>();
    private static final List<Point> POINTS = new ArrayList<>();
    /** When each player may set their next point (game time). */
    private static final Map<UUID, Long> NEXT_POINT = new ConcurrentHashMap<>();

    // --- the rite handler ------------------------------------------------------------------------------

    public static final RiteHandler HANDLER = new RiteHandler() {
        /** The field is the toggle itself (its pulses land here and do nothing); points come through {@link #point}. */
        @Override
        public Targeting.Hit cast(CastContext ctx, Rite rite) {
            return Targeting.Hit.none();
        }

        @Override
        public List<CastBindings.Action> actions(ServerPlayer player, RelicGenome genome, Rite rite) {
            return NullspaceRite.actions(NullSpec.of(rite).points() > 0);
        }

        /** A hit (or kill) opens a point on what it struck. */
        @Override
        public void trigger(CastContext ctx, Rite rite, String trigger, LivingEntity subject) {
            if (ctx.echo() || subject == null) return;
            NullSpec spec = NullSpec.of(rite);
            NullRules.Point kind = NullRules.Point.PULL;
            if (rite.integer("pushes", 0) > 0 && ctx.caster() instanceof Player p) {
                ItemStack stack = ThrallService.relicStack(p, ctx.genome().seed());
                Hush hush = hush(stack);
                kind = NullRules.next(hush.tune().next(), hush.last());
                if (!stack.isEmpty()) setHush(stack, hush.placed(kind));
            }
            open(ctx.withIntensity(1.0), spec, kind, subject.getBoundingBox().getCenter(), spec.pointRadius(), spec.pointSeconds() * 20);
        }

        @Override
        public Page panel(ServerPlayer player, ItemStack stack, RelicGenome genome, Rite rite, Map<String, String> view) {
            NullSpec spec = NullSpec.of(rite);
            Field f = FIELDS.get(player.getUUID());
            boolean on = f != null && f.genome.seed() == genome.seed();
            int standing = (int) POINTS.stream().filter(p -> p.owner == player && p.ctx.genome().seed() == genome.seed()).count();
            return NullspacePanel.page(spec, hush(stack), new NullspacePanel.State(on, on ? f.poise() : 0, standing),
                    rite.integer("pushes", 0) > 0, view);
        }

        @Override
        public void apply(ServerPlayer player, ItemStack stack, RelicGenome genome, Rite rite, PanelAction action, Map<String, String> view) {
            Field f = FIELDS.get(player.getUUID());
            if (f != null && f.genome.seed() == genome.seed()) flush(f);
            Hush next = NullspacePanel.apply(hush(stack), action, view);
            if (next == null) return;
            setHush(stack, next);
            if (f != null && f.genome.seed() == genome.seed()) f.hush = next;
            SpatialCore.get(player).ifPresent(SpatialCore::markAllDirty);
        }
    };

    public static Hush hush(ItemStack stack) {
        return stack.hasTag() && stack.getTag().contains(HUSH) ? Hush.fromJson(stack.getTag().getString(HUSH)) : Hush.EMPTY;
    }

    static void setHush(ItemStack stack, Hush hush) {
        if (stack.isEmpty()) return;
        if (hush.entries().isEmpty() && hush.tune().equals(Hush.Tune.DEFAULT)) stack.removeTagKey(HUSH);
        else stack.getOrCreateTag().putString(HUSH, hush.toJson());
    }

    // --- the field's upkeep (CastingService) ------------------------------------------------------

    /** The field's upkeep this tick: less the steadier it has held. */
    public static double upkeep(ServerPlayer player, RelicGenome genome, double drain) {
        Field f = FIELDS.get(player.getUUID());
        if (f == null || f.genome.seed() != genome.seed()) return drain;
        return NullRules.upkeep(drain, f.poise(), f.spec.poiseDiscount());
    }

    // --- sneak-cast: a point (CastingService) --------------------------------------------------

    /** Sets a point where the player aims: the kind the panel picked, fused into an erasure at Mythic when it can. */
    public static void point(ServerPlayer player, SpatialCore core, int slot, RelicGenome genome) {
        Rite rite = genome.signature().rite();
        if (!rite.kind().equals(NullspaceRite.ID)) return;
        NullSpec spec = NullSpec.of(rite);
        if (spec.points() <= 0) return;
        long now = player.level().getGameTime();
        // Silence and null zones are asked by CastingService before this (CastingService.stilled).
        if (now < NEXT_POINT.getOrDefault(player.getUUID(), 0L)) return;
        if (!core.pool(ResourceKind.MANA).trySpend(spec.pointCost())) {
            player.displayClientMessage(Component.translatable("message.relicforge.rite.nullspace.no_mana", (int) Math.ceil(spec.pointCost()))
                    .withStyle(ChatFormatting.GRAY), true);
            com.jams.relicforge.juice.Juice.refused(player, slot, com.jams.relicforge.core.juice.JuiceRules.Refusal.MANA);
            return;
        }
        NEXT_POINT.put(player.getUUID(), now + POINT_GAP);
        ItemStack stack = core.seatStack(slot);
        Hush hush = hush(stack);
        NullRules.Point kind = NullRules.next(hush.tune().next(), hush.last());
        setHush(stack, hush.placed(kind));
        Field f = FIELDS.get(player.getUUID());
        if (f != null && f.genome.seed() == genome.seed()) f.hush = f.hush == null ? null : f.hush.placed(kind);
        CastContext ctx = CastContext.of(player, genome, 1.0);
        Vec3 at = aim(ctx, 24, 1.0);
        open(ctx, spec, kind, at, spec.pointRadius(), spec.pointSeconds() * 20);
    }

    /** Where a point lands: the first creature along the aim, else just short of the first block. */
    static Vec3 aim(CastContext ctx, double range, double back) {
        LivingEntity caster = ctx.caster();
        Vec3 eye = caster.getEyePosition();
        Vec3 look = caster.getLookAngle();
        Vec3 end = Targeting.blockEnd(ctx, eye, look, range);
        List<LivingEntity> along = Targeting.alongRay(ctx, eye, end);
        if (!along.isEmpty()) return along.get(0).getBoundingBox().getCenter();
        double dist = Math.max(1.5, eye.distanceTo(end) - back);
        return eye.add(look.scale(Math.min(dist, eye.distanceTo(end))));
    }

    /** Opens a point (or, beside one of the other kind at Mythic, fuses the two into an erasure). */
    static void open(CastContext ctx, NullSpec spec, NullRules.Point kind, Vec3 at, double radius, int ticks) {
        LivingEntity owner = ctx.caster();
        long seed = ctx.genome().seed();
        Point other = null;
        for (Point p : POINTS) {
            if (p.owner != owner || p.level != ctx.level()) continue;
            if (NullRules.fuses(kind, p.kind, p.centre.distanceTo(at), spec.erase()) && (other == null
                    || p.centre.distanceToSqr(at) < other.centre.distanceToSqr(at))) other = p;
        }
        if (owner instanceof ServerPlayer sp) {
            com.jams.relicforge.advancement.CodeAdvancements.award(sp, "cornerstones/root");
            com.jams.relicforge.advancement.CodeAdvancements.award(sp, "cornerstones/nullspace");
            if (other != null) com.jams.relicforge.juice.Juice.mythic(sp, "nullspace", 0x9AA0B0); // two points fused into an erasure
        }
        if (other != null) {
            close(other, false);
            Vec3 mid = other.centre.add(at).scale(0.5);
            add(new Point(ctx, NullRules.Point.ERASE, mid, Math.max(radius, other.radius), NullRules.ERASE_SECONDS * 20, spec.refract()), spec, seed);
            RelicSounds.play(ctx.level(), mid.x, mid.y, mid.z, SoundEvents.WARDEN_SONIC_CHARGE, SoundSource.PLAYERS, 1.6f, 0.6f);
            RelicSounds.play(ctx.level(), mid.x, mid.y, mid.z, SoundEvents.END_PORTAL_SPAWN, SoundSource.PLAYERS, 0.8f, 1.6f);
            return;
        }
        add(new Point(ctx, kind, at, radius, ticks, spec.refract()), spec, seed);
        RelicSounds.play(ctx.level(), at.x, at.y, at.z, kind == NullRules.Point.PULL ? SoundEvents.PORTAL_TRIGGER : CornerstoneSounds.NULLSPACE.cast(),
                SoundSource.PLAYERS, 0.8f, kind == NullRules.Point.PULL ? 1.8f : 0.6f);
    }

    private static void add(Point p, NullSpec spec, long seed) {
        // The oldest of this relic's points gives way past the most that may stand.
        List<Point> mine = new ArrayList<>();
        for (Point q : POINTS) if (q.owner == p.owner && q.ctx.genome().seed() == seed) mine.add(q);
        int max = Math.max(1, spec.points());
        while (mine.size() >= max) close(mine.remove(0), false);
        POINTS.add(p);
        sendPoint(p, (int) (p.end - p.start));
    }

    private static void sendPoint(Point p, int ticksLeft) {
        Visuals.send(p.level, VfxPacket.Kind.NULL_POINT, p.ctx.genome(), p.centre, new Vec3(p.owner.getId(), p.kind.ordinal(), 0),
                (float) p.radius, ticksLeft);
    }

    private static void close(Point p, boolean timedOut) {
        POINTS.remove(p);
        sendPoint(p, 0);
        if (timedOut && p.kind == NullRules.Point.ERASE) {
            RelicSounds.play(p.level, p.centre.x, p.centre.y, p.centre.z, CornerstoneSounds.NULLSPACE.end(), SoundSource.PLAYERS, 1.0f, 0.4f);
        }
    }

    // --- every tick -----------------------------------------------------------------------------

    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer player)) return;
        RelicGenome genome = raised(player);
        Field f = FIELDS.get(player.getUUID());
        if (genome == null) {
            if (f != null) drop(f);
            return;
        }
        long now = player.level().getGameTime();
        // A new body (respawned out of the End) or another dimension: the old field drops where it stood.
        if (f != null && (f.player != player || f.level != player.serverLevel())) {
            drop(f);
            f = null;
        }
        if (f == null || f.genome.seed() != genome.seed()) {
            if (f != null) drop(f);
            f = new Field(player, genome, NullSpec.of(genome.signature().rite()), now);
            FIELDS.put(player.getUUID(), f);
            f.hush = hush(ThrallService.relicStack(player, genome.seed()));
            com.jams.relicforge.advancement.CodeAdvancements.award(player, "cornerstones/root");
            com.jams.relicforge.advancement.CodeAdvancements.award(player, "cornerstones/nullspace");
            Vec3 c = f.centre();
            RelicSounds.play(player.level(), c.x, c.y, c.z, CornerstoneSounds.NULLSPACE.cast(), SoundSource.PLAYERS, 0.8f, 0.5f);
            RelicSounds.play(player.level(), c.x, c.y, c.z, CornerstoneSounds.NULLSPACE.cast(), SoundSource.PLAYERS, 1.0f, 0.6f);
        }
        f.genome = genome; // the same relic, maybe levelled
        hold(f);
        if (now % PULSE_EVERY == 0) {
            Visuals.send(player.serverLevel(), VfxPacket.Kind.NULL_FIELD, genome, f.centre(), new Vec3(player.getId(), f.poise(), 0),
                    (float) f.spec.radius(), PULSE_EVERY + 4);
        }
        if (now % FLUSH_EVERY == 0) flush(f);
    }

    /** The player's toggled-on field relic, or null. */
    static RelicGenome raised(ServerPlayer player) {
        if (!player.isAlive() || player.isSpectator()) return null;
        SpatialCore core = SpatialCore.get(player).orElse(null);
        if (core == null) return null;
        for (int i = 0; i < SpatialCore.SEATS; i++) {
            RelicGenome g = core.genome(i);
            if (g == null || !core.isToggled(i) || !g.delivery().equals(NullspaceRite.DELIVERY)) continue;
            Rite rite = g.signature().rite();
            if (rite.kind().equals(NullspaceRite.ID) && rite.trigger().equals(Rite.CAST)) return g;
        }
        return null;
    }

    /** One tick of the field: what's coming at you slows, what stops is held and remembered. */
    private static void hold(Field f) {
        ServerPlayer player = f.player;
        ServerLevel level = player.serverLevel();
        Vec3 c = f.centre();
        double r = f.spec.radius();
        Hush.Tune tune = f.hush == null ? Hush.Tune.DEFAULT : f.hush.tune();
        Set<Integer> stillHeld = new HashSet<>(), stillSlowed = new HashSet<>();
        for (Entity e : level.getEntities(player, new AABB(c, c).inflate(r + 1), x -> !x.isSpectator())) {
            Vec3 at = e.getBoundingBox().getCenter();
            Vec3 rel = at.subtract(c);
            double d = rel.length();
            if (d > r) continue;
            if (e instanceof Projectile shot) {
                if (shot.getOwner() == player && !f.returned.contains(shot.getId())) {
                    if (!tune.ownShots()) bank(f, shot, d, stillHeld);
                    continue;
                }
                if (f.returned.contains(shot.getId()) || passes(f, shot, tune)) continue;
                shot(f, shot, rel, d, tune, stillHeld);
            } else if (e instanceof LivingEntity le) {
                if (!foe(player, le, tune) || le.getRootVehicle() == player.getRootVehicle()) continue;
                creature(f, le, rel, d, stillSlowed);
            } else if ((e instanceof ItemEntity || e instanceof ExperienceOrb) && !tune.items()) {
                Vec3 v = damp(e.getDeltaMovement(), rel, NullRules.keep(d, r, f.spec.slow(), false));
                e.setDeltaMovement(v);
                e.hurtMarked = true;
            }
        }
        for (Integer id : new ArrayList<>(f.held.keySet())) if (!stillHeld.contains(id)) let(f, level.getEntity(id), f.held.remove(id));
        for (Integer id : new ArrayList<>(f.slowed)) {
            if (stillSlowed.contains(id)) continue;
            f.slowed.remove(id);
            if (level.getEntity(id) instanceof LivingEntity le) unslow(le);
        }
    }

    /** Whether someone else's shot goes through the field untouched: a ghost arrow, or (tuned so) an ally's. */
    private static boolean passes(Field f, Projectile shot, Hush.Tune tune) {
        Entity owner = shot.getOwner();
        if (shot instanceof AbstractArrow arrow && arrow.isNoPhysics()) return true;
        if (owner instanceof LivingEntity le && tune.allies() && friend(f.player, le)) return true;
        return false;
    }

    /** A friend for the field: an ally that isn't a player you may fight (a teamless player in PvP is no friend). */
    static boolean friend(ServerPlayer player, LivingEntity other) {
        if (other == player) return true;
        if (other instanceof Player op) {
            if (!Allies.pvp(player, op)) return true;
            return player.getTeam() != null && op.getTeam() != null && player.isAlliedTo(op);
        }
        return Allies.of(player, other);
    }

    private static boolean foe(ServerPlayer player, LivingEntity le, Hush.Tune tune) {
        if (le instanceof Player p && (p.isCreative() || !Allies.pvp(player, p))) return false;
        if (tune.allies() && friend(player, le)) return false;
        return !(le instanceof net.minecraft.world.entity.decoration.ArmorStand);
    }

    /**
     * Your own shots, with the field tuned to keep them: each hangs at the field's edge, and when the field drops
     * every one of them flies on as it was loosed (a barrage banked shot by shot).
     */
    private static void bank(Field f, Projectile shot, double d, Set<Integer> stillHeld) {
        Held h = f.held.get(shot.getId());
        if (h == null) {
            if (d < f.spec.radius() - 0.6) return;
            Vec3 v = shot.getDeltaMovement();
            if (v.lengthSqr() < 0.01) return;
            h = new Held(originalGravity(shot), v);
            f.held.put(shot.getId(), h);
            stop(f, shot.position(), 0);
        }
        stillHeld.add(shot.getId());
        shot.setNoGravity(true);
        shot.setDeltaMovement(Vec3.ZERO);
        if (shot instanceof AbstractHurtingProjectile hp) {
            hp.xPower = 0;
            hp.yPower = 0;
            hp.zPower = 0;
        }
        shot.hurtMarked = true;
        syncPushed(f, shot);
    }

    private static void shot(Field f, Projectile shot, Vec3 rel, double d, Hush.Tune tune, Set<Integer> stillHeld) {
        String kind = kind(shot);
        boolean known = f.known(kind);
        Vec3 v = shot.getDeltaMovement();
        double approach = NullRules.approach(arr(v), arr(rel));
        boolean holding = f.held.containsKey(shot.getId());
        if (!holding && approach <= 0.01) return; // going past or away
        // A known shot, met for the first time, goes straight back at whoever loosed it.
        if (!holding && known && tune.returns() && returnable(shot) && shot.getOwner() instanceof LivingEntity from && from.isAlive()) {
            Vec3 back = from.getEyePosition().subtract(shot.position());
            double speed = Math.max(1.2, v.length());
            Vec3 nv = back.lengthSqr() < 1e-4 ? rel.normalize().scale(speed) : back.normalize().scale(speed);
            shot.setOwner(f.player);
            f.returned.add(shot.getId());
            shot.setDeltaMovement(nv);
            if (shot instanceof AbstractHurtingProjectile h) {
                h.xPower = nv.x * 0.1;
                h.yPower = nv.y * 0.1;
                h.zPower = nv.z * 0.1;
            }
            shot.hurtMarked = true;
            count(f, shot, kind);
            stop(f, shot.position(), 1);
            return;
        }
        double keep = NullRules.keep(d, f.spec.radius(), f.spec.slow(), known);
        Vec3 nv = damp(v, rel, keep);
        if (shot instanceof AbstractHurtingProjectile h) {
            // A fireball pushes itself along: its push is slowed with it.
            Vec3 power = damp(new Vec3(h.xPower, h.yPower, h.zPower), rel, keep);
            h.xPower = power.x;
            h.yPower = power.y;
            h.zPower = power.z;
        }
        if (NullRules.approach(arr(nv), arr(rel)) < NullRules.STOPPED || d <= NullRules.INNER + 0.2) {
            // Stopped: it hangs where it is, short of you, until the field lets it go.
            if (!holding) {
                f.held.put(shot.getId(), new Held(originalGravity(shot), null));
                count(f, shot, kind);
                stop(f, shot.position(), 0);
            }
            shot.setNoGravity(true);
            nv = nv.scale(0.3);
        }
        if (f.held.containsKey(shot.getId())) stillHeld.add(shot.getId());
        shot.setDeltaMovement(nv);
        shot.hurtMarked = true;
        syncPushed(f, shot);
    }

    /**
     * A fireball's push is only sent when it spawns, so the client keeps flying it at full push: its place is sent
     * every other tick while the field works on it, so it hangs (or crawls) there too instead of snapping back.
     */
    private static void syncPushed(Field f, Projectile shot) {
        if (shot instanceof AbstractHurtingProjectile && shot.tickCount % 2 == 0) {
            f.level.getChunkSource().broadcast(shot, new net.minecraft.network.protocol.game.ClientboundTeleportEntityPacket(shot));
        }
    }

    /** Whether a shot had gravity off before any field took hold of it (another field may hold it already). */
    private static boolean originalGravity(Entity shot) {
        for (Field other : FIELDS.values()) {
            Held h = other.held.get(shot.getId());
            if (h != null && other.level == shot.level()) return h.noGravity();
        }
        return shot.isNoGravity();
    }

    /**
     * A shot the field may send back, or a point unmake: a thing that hurts, never one that carries an item or a player
     * (a trident would be yours to pick up, a pearl would take you, a hook would leave its angler's rod stuck).
     */
    static boolean returnable(Projectile shot) {
        return !(shot instanceof net.minecraft.world.entity.projectile.ThrownTrident)
                && !(shot instanceof net.minecraft.world.entity.projectile.ThrownEnderpearl)
                && !(shot instanceof net.minecraft.world.entity.projectile.FishingHook)
                && !(shot instanceof net.minecraft.world.entity.projectile.FireworkRocketEntity)
                && (shot instanceof AbstractArrow || shot instanceof AbstractHurtingProjectile
                || shot instanceof net.minecraft.world.entity.projectile.ThrowableProjectile
                || shot instanceof net.minecraft.world.entity.projectile.ShulkerBullet);
    }

    /** A held shot let go (the field dropped, or it drifted out): it falls, or a banked one flies on as it was loosed. */
    private static void let(Field f, Entity e, Held h) {
        if (e == null || e.isRemoved() || h == null) return;
        e.setNoGravity(h.noGravity());
        if (h.motion() == null && e instanceof AbstractHurtingProjectile hp) {
            // A fireball has no gravity of its own: it sinks and bursts on the ground rather than hang for ever.
            hp.xPower = 0;
            hp.yPower = -0.05;
            hp.zPower = 0;
        }
        if (h.motion() != null) {
            e.setDeltaMovement(h.motion());
            if (e instanceof AbstractHurtingProjectile hp) {
                hp.xPower = h.motion().x * 0.1;
                hp.yPower = h.motion().y * 0.1;
                hp.zPower = h.motion().z * 0.1;
            }
        }
        e.hurtMarked = true;
    }

    private static void creature(Field f, LivingEntity le, Vec3 rel, double d, Set<Integer> stillSlowed) {
        String kind = kind(le);
        boolean known = f.known(kind);
        Vec3 v = le.getDeltaMovement();
        double keep = NullRules.keep(d, f.spec.radius(), f.spec.slow(), known);
        // Mythic: a known kind can't come in at all.
        boolean shut = known && f.spec.erase() && !le.getType().is(Tags.EntityTypes.BOSSES);
        if (shut) keep = 0;
        Vec3 out = rel.lengthSqr() < 1e-6 ? Vec3.ZERO : rel.normalize();
        if (le instanceof ServerPlayer foe) {
            // A player moves themselves: slowness does the field's work on them.
            int amp = (int) Math.round((1 - keep) * 4);
            if (amp > 0) foe.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 6, amp - 1, false, false, false));
        } else {
            Vec3 nv = damp(v, rel, keep);
            if (d < NullRules.INNER + 0.4 || shut) nv = nv.add(out.scale(shut ? 0.18 : 0.08));
            le.setDeltaMovement(nv);
            le.hurtMarked = true;
            slow(le, 1 - keep);
            stillSlowed.add(le.getId());
            f.slowed.add(le.getId());
        }
        // Pressed against the inner edge (or shut out): the field learns it.
        if ((d < NullRules.INNER + 0.6 || shut) && f.counted.add(le.getId())) {
            count(f, le, kind);
            stop(f, le.getBoundingBox().getCenter(), shut ? 2 : 0);
        }
    }

    private static void slow(LivingEntity le, double share) {
        AttributeInstance a = le.getAttribute(Attributes.MOVEMENT_SPEED);
        if (a == null) return;
        double amount = -Math.max(0, Math.min(0.95, share));
        AttributeModifier m = a.getModifier(SLOW_ID);
        if (m != null && Math.abs(m.getAmount() - amount) < 0.02) return;
        if (m != null) a.removeModifier(SLOW_ID);
        if (amount < -0.01) a.addTransientModifier(new AttributeModifier(SLOW_ID, "relicforge nullspace", amount, AttributeModifier.Operation.MULTIPLY_TOTAL));
    }

    private static void unslow(LivingEntity le) {
        AttributeInstance a = le.getAttribute(Attributes.MOVEMENT_SPEED);
        if (a != null && a.getModifier(SLOW_ID) != null) a.removeModifier(SLOW_ID);
    }

    /** One more of {@code kind} for the Hush (once per thing per raising). */
    private static void count(Field f, Entity e, String kind) {
        if (e instanceof Projectile && !f.counted.add(e.getId())) return;
        Object[] p = f.pending.computeIfAbsent(kind, k -> new Object[] {e.getType().getDescriptionId(), 0});
        p[1] = (Integer) p[1] + 1;
    }

    private static void stop(Field f, Vec3 at, int how) {
        Visuals.send(f.player.serverLevel(), VfxPacket.Kind.NULL_STOP, f.genome, at, f.centre(), 0.6f, how);
        if (how == 1) RelicSounds.play(f.player.level(), at.x, at.y, at.z, CornerstoneSounds.NULLSPACE.pulse(), SoundSource.PLAYERS, 0.8f, 1.6f);
        else if (f.player.level().random.nextInt(3) == 0) {
            RelicSounds.play(f.player.level(), at.x, at.y, at.z, CornerstoneSounds.NULLSPACE.pulse(), SoundSource.PLAYERS, 0.6f, 0.5f);
        }
    }

    /** Writes what the field has learnt to the relic, and reads back its Hush (the panel may have changed it). */
    private static void flush(Field f) {
        ItemStack stack = ThrallService.relicStack(f.player, f.genome.seed());
        if (stack.isEmpty()) return;
        Hush h = hush(stack);
        if (!f.pending.isEmpty()) {
            Hush before = h;
            for (Map.Entry<String, Object[]> e : f.pending.entrySet()) {
                boolean wasKnown = h.known(e.getKey(), f.spec.know());
                h = h.stopped(e.getKey(), (String) e.getValue()[0], (Integer) e.getValue()[1], f.spec.hush());
                if (!wasKnown && h.known(e.getKey(), f.spec.know())) {
                    f.player.displayClientMessage(Component.translatable("message.relicforge.rite.nullspace.learnt",
                            Component.translatable((String) e.getValue()[0])).withStyle(ChatFormatting.LIGHT_PURPLE), true);
                    Vec3 c = f.centre();
                    RelicSounds.play(f.player.level(), c.x, c.y, c.z, CornerstoneSounds.NULLSPACE.pulse(), SoundSource.PLAYERS, 1.2f, 0.8f);
                }
            }
            f.pending.clear();
            if (h != before) {
                setHush(stack, h);
                SpatialCore.get(f.player).ifPresent(SpatialCore::markAllDirty);
            }
        }
        f.hush = h;
        f.spec = NullSpec.of(f.genome.signature().rite());
        // Things counted long ago are gone or far off; a creature met again later counts again.
        if (f.counted.size() > 512) f.counted.clear();
        if (f.returned.size() > 512) f.returned.clear();
    }

    /** The field drops: what it held is let go, what it slowed walks free, what it learnt is written down. */
    private static void drop(Field f) {
        FIELDS.remove(f.player.getUUID(), f);
        ServerLevel level = f.level;
        for (Map.Entry<Integer, Held> h : f.held.entrySet()) let(f, level.getEntity(h.getKey()), h.getValue());
        f.held.clear();
        for (Integer id : f.slowed) if (level.getEntity(id) instanceof LivingEntity le) unslow(le);
        f.slowed.clear();
        flush(f);
        Visuals.send(level, VfxPacket.Kind.NULL_FIELD, f.genome, f.centre(), new Vec3(f.player.getId(), 0, 0), (float) f.spec.radius(), 0);
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || POINTS.isEmpty()) return;
        for (Point p : List.copyOf(POINTS)) {
            long now = p.level.getGameTime();
            if (now >= p.end || !p.owner.isAlive() || p.owner.level() != p.level) {
                close(p, true);
                continue;
            }
            if ((p.end - now) % PULSE_EVERY == 0) sendPoint(p, (int) (p.end - now));
            work(p, now);
        }
    }

    /** One tick of a point: things drawn in or thrown out, your shots bent round it, what reaches an erasure unmade. */
    private static void work(Point p, long now) {
        double reach = p.refract ? p.radius * 1.5 : p.radius;
        AABB box = new AABB(p.centre, p.centre).inflate(reach);
        for (Entity e : p.level.getEntities((Entity) null, box, x -> x != p.owner && !x.isSpectator())) {
            Vec3 to = e.getBoundingBox().getCenter().subtract(p.centre);
            double d = to.length();
            if (e instanceof Projectile shot && shot.getOwner() == p.owner) {
                if (p.refract) refract(p, shot, to, d);
                continue;
            }
            if (d > p.radius) continue;
            if (e instanceof Projectile shot && shot.getOwner() instanceof LivingEntity from && from != p.owner
                    && (p.owner instanceof ServerPlayer sp ? friend(sp, from) : Allies.of(p.owner, from))) continue;
            if (e instanceof LivingEntity le) {
                if (le instanceof Player pl && (pl.isCreative() || (p.owner instanceof ServerPlayer sp ? friend(sp, pl) : !Allies.pvp(p.owner, pl)))) continue;
                if (p.owner instanceof ServerPlayer sp ? friend(sp, le) : Allies.of(p.owner, le)) continue;
            } else if (!(e instanceof Projectile) && !(e instanceof ItemEntity) && !(e instanceof ExperienceOrb)) {
                continue;
            }
            if (p.kind == NullRules.Point.ERASE && d < NullRules.HEART) {
                if (e instanceof Projectile shot && returnable(shot)) {
                    Visuals.send(p.level, VfxPacket.Kind.NULL_STOP, p.ctx.genome(), e.position(), p.centre, 0.5f, 2);
                    e.discard();
                    continue;
                }
                if (e instanceof LivingEntity le && (now - p.start) % 10 == 0 && Targeting.isValidTarget(p.ctx, le)) {
                    // Twice a second while it stays in the heart: over time, so it never confirms as a blow (rf442).
                    com.jams.relicforge.juice.Juice.quietly(() -> PayloadApplier.applyTo(p.ctx.withIntensity(0.4), le));
                    Visuals.send(p.level, VfxPacket.Kind.NULL_STOP, p.ctx.genome(), le.getBoundingBox().getCenter(), p.centre, 0.9f, 2);
                }
            }
            Vec3 out = d < 1e-3 ? new Vec3(0, 1, 0) : to.scale(1 / d);
            double k = NullRules.radial(p.kind, d, p.radius, p.grown(now));
            Vec3 around = new Vec3(-out.z, 0, out.x);
            if (around.lengthSqr() > 1e-6) around = around.normalize();
            Vec3 v = e.getDeltaMovement();
            if (p.kind == NullRules.Point.ERASE && d < NullRules.HEART) v = v.scale(0.3);
            v = v.add(out.scale(k)).add(around.scale(Math.abs(k) * NullRules.swirl(p.kind)));
            if (p.kind != NullRules.Point.PUSH && e instanceof LivingEntity) v = v.add(0, 0.05, 0);
            if (v.length() > 1.2) v = v.normalize().scale(1.2);
            e.setDeltaMovement(v);
            if (p.kind != NullRules.Point.PUSH) e.fallDistance = 0;
            e.hurtMarked = true;
        }
    }

    /** Refraction: one of your shots bent round a point, keeping its speed. */
    private static void refract(Point p, Projectile shot, Vec3 to, double d) {
        double b = NullRules.bend(p.kind, d, p.radius);
        if (b == 0) return;
        Vec3 v = shot.getDeltaMovement();
        double speed = v.length();
        if (speed < 0.05) return;
        Vec3 in = to.scale(-1 / Math.max(1e-6, d));
        Vec3 nv = v.add(in.scale(b * speed));
        nv = nv.normalize().scale(speed);
        shot.setDeltaMovement(nv);
        if (shot instanceof AbstractHurtingProjectile h) {
            double pw = Math.sqrt(h.xPower * h.xPower + h.yPower * h.yPower + h.zPower * h.zPower);
            Vec3 dir = nv.normalize().scale(pw);
            h.xPower = dir.x;
            h.yPower = dir.y;
            h.zPower = dir.z;
        }
        shot.hurtMarked = true;
    }

    // --- blows through the field ---------------------------------------------------------------

    /** A blow struck from inside the field lands blunted; one big enough breaks the field's poise. */
    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onHurt(LivingHurtEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        Field f = FIELDS.get(player.getUUID());
        if (f == null) return;
        Entity by = event.getSource().getDirectEntity();
        if (by != null && by != player && by.getBoundingBox().getCenter().distanceTo(f.centre()) <= f.spec.radius() + 0.5) {
            boolean known = f.known(kind(by)) || (event.getSource().getEntity() != null && f.known(kind(event.getSource().getEntity())));
            event.setAmount((float) NullRules.blunted(event.getAmount(), f.spec.blunt(), known));
        }
        if (event.getAmount() >= NullRules.POISE_BREAK && event.getSource().getEntity() != null) {
            boolean had = f.poise() > 0.25;
            f.since = player.level().getGameTime();
            if (had) {
                Vec3 c = f.centre();
                RelicSounds.play(player.level(), c.x, c.y, c.z, CornerstoneSounds.NULLSPACE.end(), SoundSource.PLAYERS, 1.0f, 0.7f);
                Visuals.send(player.serverLevel(), VfxPacket.Kind.NULL_STOP, f.genome, c, c, (float) f.spec.radius(), 3);
            }
        }
    }

    // --- housekeeping -----------------------------------------------------------------------------

    static String kind(Entity e) {
        ResourceLocation key = BuiltInRegistries.ENTITY_TYPE.getKey(e.getType());
        return key == null ? "unknown" : key.toString();
    }

    private static Vec3 damp(Vec3 v, Vec3 rel, double keep) {
        double[] out = NullRules.damp(arr(v), arr(rel), keep);
        return new Vec3(out[0], out[1], out[2]);
    }

    private static double[] arr(Vec3 v) {
        return new double[] {v.x, v.y, v.z};
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        Field f = FIELDS.get(event.getEntity().getUUID());
        if (f != null) drop(f);
        POINTS.removeIf(p -> p.owner == event.getEntity());
        NEXT_POINT.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        FIELDS.clear();
        POINTS.clear();
        NEXT_POINT.clear();
    }
}

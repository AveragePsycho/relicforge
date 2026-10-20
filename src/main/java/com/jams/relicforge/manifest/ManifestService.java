package com.jams.relicforge.manifest;

import com.jams.relicforge.RelicContent;
import com.jams.relicforge.RelicForge;
import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.EffectPrimitives;
import com.jams.relicforge.cast.ElementStyle;
import com.jams.relicforge.cast.PayloadApplier;
import com.jams.relicforge.cast.Targeting;
import com.jams.relicforge.cast.Visuals;
import com.jams.relicforge.core.cast.CastBindings;
import com.jams.relicforge.core.compose.EffectSpec;
import com.jams.relicforge.core.effect.EffectProfile;
import com.jams.relicforge.core.manifest.StandPanel;
import com.jams.relicforge.core.manifest.StandRules;
import com.jams.relicforge.core.manifest.StandState;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.rite.ManifestRite;
import com.jams.relicforge.core.rite.Rite;
import com.jams.relicforge.effect.RelicSounds;
import com.jams.relicforge.entity.ManifestSpirit;
import com.jams.relicforge.item.RelicNbt;
import com.jams.relicforge.network.VfxPacket;
import com.jams.relicforge.registry.ModEntities;
import com.jams.relicforge.rite.RiteHandler;
import com.jams.relicforge.spatial.SpatialCore;
import com.jams.relicforge.summon.ThrallService;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Vector3f;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Manifest in play (core.rite.ManifestRite): the spirit at your shoulder, its rush, guard and errands, its blows, and
 * what it learns.
 *
 * <ul>
 *   <li>Cast with no spirit out calls it from the relic. With it out, cast rushes the creature you look at within its
 *       reach (a barrage of blows, each the relic's payloads at its Power), else sends it to the spot you look at,
 *       where it fights whatever comes near; cast again with nothing in your sights calls it back.</li>
 *   <li>Sneak-cast has it stand guard in front of you, taking a share of each blow on you; again, it withdraws.</li>
 *   <li>An automatic spirit fights whatever is near you by itself, farther out, and casting only calls or
 *       withdraws it.</li>
 *   <li>Blows on it hurt you instead (its Durability decides how much). Its own kills train it (points on the
 *       sheet), and a Mythic one counts its deed; done, it evolves and strikes back at whatever hits you.</li>
 * </ul>
 * One spirit per player: calling another withdraws the first. It is never saved; a restart sends it home.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class ManifestService {
    private ManifestService() {}

    /** On the relic stack: the spirit's sheet and progress ({@link StandState#encode}). */
    public static final String TAG = "RelicManifest";

    /** What a spirit is doing beyond its mode, server side. */
    private static final class Run {
        RelicGenome genome;
        Rite rite;
        StandState state;
        boolean dirty;
        @Nullable UUID target;
        int blowsLeft;
        long nextBlow;
        /** Where it was sent (null: at your side). */
        @Nullable Vec3 sentTo;
        boolean guarding;
        /** When an evolved spirit may next counter. */
        long counterReady;
        /** It was guarding when a counter pulled it away: back on guard after. */
        boolean resumeGuard;
        long lastSearch;
    }

    private static final Map<UUID, ManifestSpirit> SPIRITS = new ConcurrentHashMap<>();
    private static final Map<UUID, Run> RUNS = new ConcurrentHashMap<>();
    /** Who struck what last, and when, for in_sync: target to (owner, game time). */
    private record Struck(UUID owner, long time) {}
    private static final Map<UUID, Struck> SPIRIT_HIT = new ConcurrentHashMap<>(), OWNER_HIT = new ConcurrentHashMap<>();
    /** True while a spirit's blow is landing (its owner is the damage's source, but it isn't their own hit). */
    private static final ThreadLocal<Boolean> STRIKING = ThreadLocal.withInitial(() -> false);

    public static final RiteHandler HANDLER = new RiteHandler() {
        @Override
        public Targeting.Hit cast(CastContext ctx, Rite rite) {
            if (ctx.echo() || ctx.depth() > 0 || !(ctx.caster() instanceof ServerPlayer p)) return Targeting.Hit.none();
            press(p, ctx.genome(), rite, com.jams.relicforge.cast.PressBindings.taken(p, ctx.genome()));
            return Targeting.Hit.none();
        }

        @Override
        public List<CastBindings.Action> actions(ServerPlayer player, RelicGenome genome, Rite rite) {
            ManifestSpirit s = spirit(player, genome.seed());
            Run run = s == null ? null : RUNS.get(s.getUUID());
            boolean steered = !rite.flag("automatic");
            String cast = StandRules.castAction(s != null, s != null && aimed(player, s, run) != null,
                    run != null && (run.sentTo != null || run.target != null), steered);
            String sneak = StandRules.sneakAction(s != null, run != null && run.guarding, steered);
            java.util.List<CastBindings.Action> out = new java.util.ArrayList<>();
            out.add(CastBindings.Action.of(cast, StandRules.PRIORITY, CastBindings.Input.CAST));
            if (sneak != null) out.add(CastBindings.Action.of(sneak, StandRules.PRIORITY, CastBindings.Input.SNEAK_CAST));
            return out;
        }

        @Override
        public com.jams.relicforge.core.ui.panel.Page panel(ServerPlayer player, ItemStack stack, RelicGenome genome, Rite rite,
                Map<String, String> view) {
            StandState s = StandRules.fit(rite, genome.level(), state(stack));
            return StandPanel.page(rite, genome.level(), s, genome.signature().name().isEmpty() ? genome.name() : genome.signature().name());
        }

        @Override
        public void apply(ServerPlayer player, ItemStack stack, RelicGenome genome, Rite rite,
                com.jams.relicforge.core.ui.panel.PanelAction action, Map<String, String> view) {
            StandState before = StandRules.fit(rite, genome.level(), state(stack));
            StandState after = StandPanel.apply(rite, genome.level(), before, action);
            if (after.equals(state(stack))) return;
            setState(stack, after);
            ManifestSpirit s = spirit(player, genome.seed());
            Run run = s == null ? null : RUNS.get(s.getUUID());
            // Only the grades come from the sheet: the run may hold kills and deed progress not yet saved.
            if (run != null) run.state = new StandState(after.grades(), run.state.kills(), run.state.deed(), run.state.evolved() || after.evolved());
        }
    };

    // --- the relic's stack --------------------------------------------------------------------------

    public static StandState state(ItemStack stack) {
        var tag = stack.getTag();
        return tag == null || !tag.contains(TAG) ? StandState.FRESH : StandState.decode(tag.getString(TAG));
    }

    public static void setState(ItemStack stack, StandState s) {
        if (!stack.isEmpty()) stack.getOrCreateTag().putString(TAG, s.encode());
    }

    // --- presses --------------------------------------------------------------------------------

    /** A free command (send, call back, guard, withdraw) from CastingService, before cooldown and cost. */
    public static void command(ServerPlayer p, RelicGenome genome, String action) {
        Rite rite = genome.signature().rite();
        if (!rite.kind().equals(ManifestRite.ID)) return;
        press(p, genome, rite, action);
    }

    private static void press(ServerPlayer p, RelicGenome genome, Rite rite, @Nullable String action) {
        ManifestSpirit s = spirit(p, genome.seed());
        if (s == null) {
            if (action == null || action.equals(StandRules.SUMMON)) summon(p, genome, rite);
            return;
        }
        Run run = RUNS.get(s.getUUID());
        if (run == null) {
            withdraw(s);
            return;
        }
        if (action == null) action = StandRules.castAction(true, aimed(p, s, run) != null, run.sentTo != null || run.target != null,
                !rite.flag("automatic"));
        switch (action) {
            case StandRules.RUSH -> {
                LivingEntity t = aimed(p, s, run);
                if (t != null) rush(s, run, t, StandRules.blows(run.state.grade(StandRules.SPEED)), false);
            }
            case StandRules.SEND -> {
                double reach = reach(run);
                Vec3 eye = p.getEyePosition();
                Vec3 to = Targeting.blockEnd(CastContext.of(p, genome, 1.0), eye, p.getLookAngle(), reach);
                // Stand it on the ground under the spot, not inside the block.
                run.sentTo = to.subtract(p.getLookAngle().scale(0.6));
                run.guarding = false;
                run.target = null;
                s.setMode(ManifestSpirit.SENT);
                RelicSounds.play(p.level(), s.getX(), s.getY(), s.getZ(), SoundEvents.PHANTOM_FLAP, SoundSource.PLAYERS, 0.6f, 1.4f);
            }
            case StandRules.CALL_BACK -> {
                unlure(s, p);
                run.sentTo = null;
                run.target = null;
                run.blowsLeft = 0;
                s.setMode(ManifestSpirit.IDLE);
                RelicSounds.play(p.level(), s.getX(), s.getY(), s.getZ(), SoundEvents.PHANTOM_FLAP, SoundSource.PLAYERS, 0.6f, 0.9f);
            }
            case StandRules.GUARD -> {
                unlure(s, p);
                run.guarding = true;
                run.sentTo = null;
                run.target = null;
                run.blowsLeft = 0;
                s.setMode(ManifestSpirit.GUARD);
                RelicSounds.play(p.level(), p.getX(), p.getY(), p.getZ(), SoundEvents.SHIELD_BLOCK, SoundSource.PLAYERS, 0.7f, 0.8f);
            }
            default -> withdraw(s);
        }
    }

    /** The creature in the player's sights within the spirit's reach of them, or null. */
    @Nullable
    private static LivingEntity aimed(ServerPlayer p, ManifestSpirit s, @Nullable Run run) {
        if (run == null) return null;
        double reach = reach(run);
        CastContext ctx = CastContext.of(p, run.genome, 1.0);
        Vec3 eye = p.getEyePosition();
        Vec3 end = Targeting.blockEnd(ctx, eye, p.getLookAngle(), reach + 2);
        for (LivingEntity e : Targeting.alongRay(ctx, eye, end)) {
            if (e == s || e.distanceTo(p) > reach + 1 || !com.jams.relicforge.support.Allies.pvp(p, e)) continue;
            return e;
        }
        return null;
    }

    private static double reach(Run run) {
        return StandRules.reach(run.state.grade(StandRules.RANGE), run.rite.flag("automatic"));
    }

    // --- coming and going -----------------------------------------------------------------------

    private static void summon(ServerPlayer p, RelicGenome genome, Rite rite) {
        ManifestSpirit old = SPIRITS.get(p.getUUID());
        if (old != null) withdraw(old);
        ItemStack stack = ThrallService.relicStack(p, genome.seed());
        if (stack.isEmpty()) return;
        ManifestSpirit s = ModEntities.MANIFEST_SPIRIT.get().create(p.serverLevel());
        if (s == null) return;
        StandState state = StandRules.fit(rite, genome.level(), state(stack));
        Vec3 at = shoulder(p, 0);
        s.moveTo(at.x, at.y, at.z, p.getYRot(), 0);
        String lead = genome.elements().isEmpty() ? "" : genome.elements().get(0);
        s.bind(p, genome.seed(), ElementStyle.of(lead).color(), state.evolved());
        s.setCustomName(Component.literal(name(genome, state)));
        s.setCustomNameVisible(false);
        Run run = new Run();
        run.genome = genome;
        run.rite = rite;
        run.state = state;
        p.serverLevel().addFreshEntity(s);
        SPIRITS.put(p.getUUID(), s);
        RUNS.put(s.getUUID(), run);
        com.jams.relicforge.advancement.CodeAdvancements.award(p, "cornerstones/root");
        com.jams.relicforge.advancement.CodeAdvancements.award(p, "cornerstones/manifest");
        Visuals.send(p.serverLevel(), VfxPacket.Kind.DOPPELGANGER, genome, at, p.position(), s.getBbHeight(), 1);
        RelicSounds.play(p.level(), at.x, at.y, at.z, SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 0.7f, 1.6f);
        RelicSounds.play(p.level(), at.x, at.y, at.z, SoundEvents.ILLUSIONER_PREPARE_MIRROR, SoundSource.PLAYERS, 0.8f, 1.2f);
        p.displayClientMessage(Component.translatable("message.relicforge.manifest.out", name(genome, state)).withStyle(ChatFormatting.GOLD), true);
    }

    private static String name(RelicGenome g, StandState state) {
        String n = g.signature().name().isEmpty() ? g.name() : g.signature().name();
        return state.evolved() ? n + " Requiem" : n;
    }

    /** The spirit goes back into its relic (its progress kept). */
    public static void withdraw(ManifestSpirit s) {
        Run run = RUNS.get(s.getUUID());
        ServerPlayer p = player(s);
        if (run != null && p != null && s.level() instanceof ServerLevel level) {
            unlure(s, p);
            Visuals.send(level, VfxPacket.Kind.DOPPELGANGER, run.genome, s.position(), s.position(), s.getBbHeight(), 0);
            RelicSounds.play(s.level(), s.getX(), s.getY(), s.getZ(), SoundEvents.BEACON_DEACTIVATE, SoundSource.PLAYERS, 0.6f, 1.6f);
        }
        forget(s);
        s.discard();
    }

    /** The spirit is gone from the world, however it went: its progress saved, its entries dropped. */
    public static void forget(ManifestSpirit s) {
        Run run = RUNS.remove(s.getUUID());
        s.ownerId().ifPresent(id -> SPIRITS.remove(id, s));
        ServerPlayer p = player(s);
        if (run != null && p != null) flush(p, run);
    }

    /** Its owner wherever they are on the server (they may have left its level already). */
    @Nullable
    private static ServerPlayer player(ManifestSpirit s) {
        var server = s.getServer();
        return server == null ? null : s.ownerId().map(id -> server.getPlayerList().getPlayer(id)).orElse(null);
    }

    /** What it drew comes back off it: back after its owner. */
    private static void unlure(ManifestSpirit s, ServerPlayer p) {
        for (Mob m : s.level().getEntitiesOfClass(Mob.class, s.getBoundingBox().inflate(24), m -> m.getTarget() == s)) {
            m.setTarget(p.level() == m.level() ? p : null);
        }
    }

    /** The player's spirit out of the relic with this seed, or null. */
    @Nullable
    public static ManifestSpirit spirit(LivingEntity owner, long relic) {
        ManifestSpirit s = SPIRITS.get(owner.getUUID());
        return s != null && !s.isRemoved() && s.relic() == relic ? s : null;
    }

    /** The player's spirit, whichever relic it came from, or null. */
    @Nullable
    public static ManifestSpirit spirit(LivingEntity owner) {
        ManifestSpirit s = SPIRITS.get(owner.getUUID());
        return s != null && !s.isRemoved() ? s : null;
    }

    private static void flush(ServerPlayer p, Run run) {
        if (!run.dirty) return;
        ItemStack stack = ThrallService.relicStack(p, run.genome.seed());
        if (stack.isEmpty()) return;
        // Keep what the panel set since; take the kills and deed from the run.
        StandState now = state(stack);
        setState(stack, new StandState(now.grades(), Math.max(now.kills(), run.state.kills()), Math.max(now.deed(), run.state.deed()),
                now.evolved() || run.state.evolved()));
        SpatialCore.get(p).ifPresent(SpatialCore::markAllDirty);
        run.dirty = false;
    }

    // --- every tick -----------------------------------------------------------------------------

    /** Where it floats when it is at your side: behind your shoulder, bobbing. */
    private static Vec3 shoulder(LivingEntity o, int age) {
        Vec3 look = Vec3.directionFromRotation(0, o.getYRot());
        Vec3 side = look.yRot((float) -Math.PI / 2);
        return o.position().add(look.scale(-0.75)).add(side.scale(0.55)).add(0, 0.25 + 0.06 * Math.sin(age * 0.12), 0);
    }

    public static void tick(ManifestSpirit s) {
        Run run = RUNS.get(s.getUUID());
        LivingEntity o = s.owner();
        if (run == null || !(o instanceof ServerPlayer p) || !p.isAlive() || p.level() != s.level() || p.isSpectator()) {
            withdraw(s);
            return;
        }
        long now = s.level().getGameTime();
        if (s.tickCount % 200 == 0) prune(now);
        if (s.tickCount % 20 == 0) {
            ItemStack stack = ThrallService.relicStack(p, run.genome.seed());
            if (stack.isEmpty()) {
                withdraw(s);
                return;
            }
            flush(p, run);
            // The relic may have levelled or changed since it was called: read it again.
            RelicGenome g = RelicNbt.fromStack(stack).orElse(null);
            if (g == null || !g.signature().rite().kind().equals(ManifestRite.ID)) {
                withdraw(s);
                return;
            }
            run.genome = g;
            run.rite = g.signature().rite();
            StandState fresh = StandRules.fit(run.rite, run.genome.level(), state(stack));
            run.state = fresh;
            s.setEvolved(fresh.evolved());
        }
        double reach = reach(run);
        boolean automatic = run.rite.flag("automatic");
        int speed = run.state.grade(StandRules.SPEED);
        double travel = StandRules.travel(speed);

        // Too far from its owner (they walked off, or it chased too long): it snaps back to their side.
        if (s.distanceTo(p) > reach + 6) {
            run.sentTo = null;
            run.target = null;
            run.blowsLeft = 0;
            Vec3 at = shoulder(p, s.tickCount);
            s.teleportTo(at.x, at.y, at.z);
        }

        LivingEntity target = run.target == null ? null : living(s, run.target);
        if (target != null && (!target.isAlive() || target.distanceTo(p) > reach + 3 || run.blowsLeft <= 0)) {
            target = null;
            run.target = null;
        }
        if (target == null && run.resumeGuard) {
            run.resumeGuard = false;
            run.guarding = true;
        }
        // On its own (sent, or automatic, or evolved and idle) it looks for something to hit.
        if (target == null && (run.sentTo != null || automatic) && now - run.lastSearch >= 10) {
            run.lastSearch = now;
            Vec3 from = run.sentTo != null ? s.position() : p.position();
            LivingEntity found = nearestFoe(p, run, from, run.sentTo != null ? 4.5 : reach);
            if (found != null) {
                target = found;
                rush(s, run, found, StandRules.blows(speed), false);
            }
        }

        Vec3 goal;
        float yaw;
        if (target != null) {
            Vec3 tc = target.position();
            Vec3 away = s.position().subtract(tc).multiply(1, 0, 1);
            away = away.lengthSqr() < 1e-4 ? p.position().subtract(tc).multiply(1, 0, 1) : away;
            away = away.lengthSqr() < 1e-4 ? new Vec3(1, 0, 0) : away.normalize();
            goal = tc.add(away.scale(target.getBbWidth() / 2 + 0.75)).add(0, Math.max(0, target.getBbHeight() * 0.5 - 1.1), 0);
            yaw = yawTo(goal, tc);
            s.setMode(ManifestSpirit.RUSH);
            if (s.position().distanceTo(goal) < 1.4 && now >= run.nextBlow) {
                blow(p, s, run, target, run.blowsLeft == 1);
                run.blowsLeft--;
                run.nextBlow = now + StandRules.blowGap(speed);
                if (run.blowsLeft <= 0) run.target = null;
            }
        } else if (run.guarding) {
            Vec3 look = Vec3.directionFromRotation(0, p.getYRot());
            goal = p.position().add(look.scale(0.95)).add(look.yRot((float) -Math.PI / 2).scale(0.35)).add(0, 0.1, 0);
            yaw = p.getYRot();
            s.setMode(ManifestSpirit.GUARD);
        } else if (run.sentTo != null) {
            // Held within its reach of you, wherever you go.
            Vec3 to = run.sentTo;
            Vec3 off = to.subtract(p.position());
            if (off.length() > reach) to = p.position().add(off.normalize().scale(reach));
            goal = to;
            yaw = s.position().distanceToSqr(to) > 0.25 ? yawTo(s.position(), to) : s.getYRot();
            s.setMode(ManifestSpirit.SENT);
            lure(s, p);
        } else {
            goal = shoulder(p, s.tickCount);
            yaw = p.getYRot();
            s.setMode(ManifestSpirit.IDLE);
        }

        // Glide there: quick, but never a jump (a rush is fast with Speed).
        Vec3 here = s.position();
        Vec3 d = goal.subtract(here);
        double step = target != null ? travel : Math.max(travel, d.length() * 0.35);
        Vec3 next = d.length() <= step ? goal : here.add(d.normalize().scale(step));
        s.setDeltaMovement(next.subtract(here));
        s.setPos(next.x, next.y, next.z);
        s.setYRot(yaw);
        s.yBodyRot = yaw;
        s.setYHeadRot(yaw);
        if (target != null) s.setXRot((float) -Math.toDegrees(Math.atan2(target.getEyeY() - s.getEyeY(),
                Math.max(0.1, Math.hypot(target.getX() - s.getX(), target.getZ() - s.getZ())))));
        else s.setXRot(0);

        // A faint trail of its colour.
        if (s.level() instanceof ServerLevel level && s.tickCount % 3 == 0) {
            int c = s.tint();
            level.sendParticles(new DustParticleOptions(new Vector3f(((c >> 16) & 255) / 255f, ((c >> 8) & 255) / 255f, (c & 255) / 255f), 0.8f),
                    s.getX(), s.getY() + 1.0, s.getZ(), 1, 0.25, 0.4, 0.25, 0);
        }
    }

    private static float yawTo(Vec3 from, Vec3 to) {
        return (float) (Mth.atan2(to.z - from.z, to.x - from.x) * (180 / Math.PI)) - 90f;
    }

    @Nullable
    private static LivingEntity living(ManifestSpirit s, UUID id) {
        return s.level() instanceof ServerLevel l && l.getEntity(id) instanceof LivingEntity le ? le : null;
    }

    private static void rush(ManifestSpirit s, Run run, LivingEntity t, int blows, boolean counter) {
        run.target = t.getUUID();
        run.blowsLeft = Math.max(1, blows);
        run.resumeGuard = counter && (run.guarding || run.resumeGuard);
        run.guarding = false;
        s.setMode(ManifestSpirit.RUSH);
        RelicSounds.play(s.level(), s.getX(), s.getY(), s.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 0.7f, 1.3f);
    }

    /** The nearest thing worth hitting near {@code from}: a monster, or anything after its owner. */
    @Nullable
    private static LivingEntity nearestFoe(ServerPlayer p, Run run, Vec3 from, double radius) {
        CastContext ctx = CastContext.of(p, run.genome, 1.0);
        LivingEntity best = null;
        double bestD = Double.MAX_VALUE;
        for (LivingEntity e : Targeting.around(ctx, from, radius)) {
            if (e instanceof ManifestSpirit) continue;
            boolean foe = e instanceof Enemy || (e instanceof Mob m && m.getTarget() == p) || e.getLastHurtByMob() == p
                    || (e instanceof Mob m2 && m2.getTarget() instanceof ManifestSpirit ms && ms.ownedBy(p));
            if (!foe || !com.jams.relicforge.support.Allies.foe(p, e)) continue;
            // Never through walls: you or (sent) the spirit must see it.
            ManifestSpirit s = spirit(p);
            if (!p.hasLineOfSight(e) && !(run.sentTo != null && s != null && s.hasLineOfSight(e))) continue;
            if (e.distanceTo(p) > reach(run) + 1) continue;
            double d = e.position().distanceToSqr(from);
            if (d < bestD) {
                bestD = d;
                best = e;
            }
        }
        return best;
    }

    /** A spirit sent off alone draws what hunts its owner nearby: they go for it, and its hurts come home. */
    private static void lure(ManifestSpirit s, ServerPlayer p) {
        if (s.tickCount % 20 != 0) return;
        for (Mob m : s.level().getEntitiesOfClass(Mob.class, s.getBoundingBox().inflate(6),
                m -> m instanceof Enemy && m.getTarget() == p)) {
            m.setTarget(s);
        }
    }

    // --- blows ----------------------------------------------------------------------------------

    private static void blow(ServerPlayer p, ManifestSpirit s, Run run, LivingEntity target, boolean last) {
        if (!com.jams.relicforge.support.Allies.pvp(p, target)) {
            run.blowsLeft = 1; // the rush ends here
            return;
        }
        int power = run.state.grade(StandRules.POWER);
        Vec3 dir = target.getBoundingBox().getCenter().subtract(s.getEyePosition()).normalize();
        CastContext ctx = CastContext.of(p, run.genome, StandRules.blowPower(power)).from(s.position(), dir);
        long now = s.level().getGameTime();
        boolean boss = EffectPrimitives.boss(target);
        target.invulnerableTime = 0;
        STRIKING.set(true);
        try {
            // Its fists always land something, even on a relic whose payloads only bind or heal.
            if (EffectProfile.hitShare(run.genome.payloads(), RelicContent.pool(), ctx.scale()) <= 0) {
                EffectPrimitives.apply(ctx, EffectSpec.of("damage", "share", 0.6), target, target.position());
                target.invulnerableTime = 0;
            }
            PayloadApplier.applyTo(ctx, target);
            if (last && target.isAlive()) finisher(p, run, target);
        } finally {
            STRIKING.set(false);
        }
        SPIRIT_HIT.put(target.getUUID(), new Struck(p.getUUID(), now));
        // The knock of each blow: a few sparks of its colour where the fist lands.
        Vec3 hit = target.getBoundingBox().getCenter().add(dir.scale(-target.getBbWidth() / 2));
        if (s.level() instanceof ServerLevel level) {
            level.sendParticles(ParticleTypes.CRIT, hit.x, hit.y, hit.z, last ? 10 : 3, 0.15, 0.15, 0.15, 0.25);
            if (last) level.sendParticles(ParticleTypes.EXPLOSION, hit.x, hit.y, hit.z, 1, 0, 0, 0, 0);
        }
        RelicSounds.play(s.level(), hit.x, hit.y, hit.z, last ? SoundEvents.PLAYER_ATTACK_KNOCKBACK : SoundEvents.PLAYER_ATTACK_STRONG,
                SoundSource.PLAYERS, last ? 1.0f : 0.55f, 0.9f + s.getRandom().nextFloat() * 0.5f);

        // What it learns.
        StandState st = run.state;
        String deed = run.rite.str("deed", "");
        if (deed.equals("thousand_blows")) st = st.withDeed(st.deed() + 1);
        if (target.isDeadOrDying()) {
            st = st.withKills(st.kills() + 1);
            int before = StandRules.trainedPoints(run.state.kills());
            if (StandRules.trainedPoints(st.kills()) > before) {
                p.displayClientMessage(Component.translatable("message.relicforge.manifest.trained", s.getName()).withStyle(ChatFormatting.GOLD), true);
            }
            switch (deed) {
                case "giant_slayer" -> { if (boss) st = st.withDeed(st.deed() + 1); }
                case "reaper" -> st = st.withDeed(st.deed() + 1);
                case "long_arm" -> { if (target.distanceTo(p) >= StandRules.LONG_ARM_DISTANCE) st = st.withDeed(st.deed() + 1); }
                default -> {}
            }
        }
        progressed(p, s, run, st);
    }

    /** The last blow of a rush: the spirit's ability (Fabled), absolute once it has evolved. */
    private static void finisher(ServerPlayer p, Run run, LivingEntity target) {
        String id = run.rite.str("ability", "");
        if (id.isEmpty()) return;
        StandRules.Ability a = StandRules.abilityById(id);
        CastContext ctx = CastContext.of(p, run.genome, 1.0);
        for (EffectSpec e : run.state.evolved() ? a.absolute() : a.finisher()) {
            target.invulnerableTime = 0;
            EffectPrimitives.apply(ctx, e, target, target.position());
        }
    }

    private static void progressed(ServerPlayer p, ManifestSpirit s, Run run, StandState st) {
        if (st.equals(run.state)) return;
        String deed = run.rite.str("deed", "");
        if (!st.evolved() && !deed.isEmpty() && StandRules.deedDone(deed, st.deed())) {
            st = st.evolve();
            evolve(p, s, run);
        }
        run.state = st;
        run.dirty = true;
        if (st.evolved() || st.kills() != 0 && StandRules.TRAINING.contains(st.kills())) flush(p, run);
    }

    /** The deed is done: the spirit evolves (once, for good). */
    private static void evolve(ServerPlayer p, ManifestSpirit s, Run run) {
        s.setEvolved(true);
        com.jams.relicforge.advancement.CodeAdvancements.award(p, "cornerstones/manifest_mythic");
        String n = name(run.genome, run.state.evolve());
        s.setCustomName(Component.literal(n));
        if (s.level() instanceof ServerLevel level) {
            level.sendParticles(ParticleTypes.END_ROD, s.getX(), s.getY() + 1, s.getZ(), 60, 0.6, 1.0, 0.6, 0.12);
            level.sendParticles(ParticleTypes.FLASH, s.getX(), s.getY() + 1, s.getZ(), 1, 0, 0, 0, 0);
        }
        RelicSounds.play(s.level(), s.getX(), s.getY(), s.getZ(), SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundSource.PLAYERS, 1.0f, 1.0f);
        RelicSounds.play(s.level(), s.getX(), s.getY(), s.getZ(), SoundEvents.WITHER_SPAWN, SoundSource.PLAYERS, 0.4f, 1.6f);
        p.displayClientMessage(Component.translatable("message.relicforge.manifest.evolved", n).withStyle(ChatFormatting.LIGHT_PURPLE), false);
        // Evolving is the Stand's Mythic moment: a banner, as the other cornerstones' big moments are (rf442).
        com.jams.relicforge.juice.Juice.banner(p, Component.translatable("message.relicforge.manifest.evolved", n), null,
                com.jams.relicforge.effect.Statuses.colour(run.genome), "banner");
    }

    // --- hurts ----------------------------------------------------------------------------------

    /** Something struck the spirit: its owner takes a share of it, as if struck themselves. */
    public static void hurt(ManifestSpirit s, DamageSource source, float amount) {
        Run run = RUNS.get(s.getUUID());
        LivingEntity o = s.owner();
        if (run == null || o == null || amount <= 0 || HURTING.get()) return;
        float share = (float) StandRules.feedback(run.state.grade(StandRules.DURABILITY));
        HURTING.set(true);
        try {
            o.hurt(source, amount * share);
        } finally {
            HURTING.set(false);
        }
    }

    private static final ThreadLocal<Boolean> HURTING = ThreadLocal.withInitial(() -> false);

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onHurt(LivingHurtEvent event) {
        LivingEntity victim = event.getEntity();
        if (victim.level().isClientSide()) return;
        long now = victim.level().getGameTime();
        // The owner's own blow (not their spirit's), for in_sync.
        if (!STRIKING.get() && event.getSource().getEntity() instanceof ServerPlayer p && spirit(p) != null) {
            OWNER_HIT.put(victim.getUUID(), new Struck(p.getUUID(), now));
        }
        if (!(victim instanceof ServerPlayer p)) return;
        ManifestSpirit s = spirit(p);
        Run run = s == null ? null : RUNS.get(s.getUUID());
        if (run == null) return;
        // Guarding: it takes its share of the blow (and the deed of a guardian counts it).
        // Only blows and shots: it can't stand between you and lava, a fall or a cactus.
        if (run.guarding && event.getSource().getEntity() != null && !HURTING.get()
                && !event.getSource().is(net.minecraft.tags.DamageTypeTags.BYPASSES_ARMOR)) {
            double taken = event.getAmount() * StandRules.guard(run.state.grade(StandRules.DURABILITY));
            event.setAmount((float) (event.getAmount() - taken));
            if (s.level() instanceof ServerLevel level) level.sendParticles(ParticleTypes.CRIT, s.getX(), s.getY() + 1.2, s.getZ(), 4, 0.3, 0.3, 0.3, 0.1);
            RelicSounds.play(s.level(), s.getX(), s.getY(), s.getZ(), SoundEvents.SHIELD_BLOCK, SoundSource.PLAYERS, 0.5f, 1.3f);
            if (run.rite.str("deed", "").equals("guardian")) progressed(p, s, run, run.state.withDeed(run.state.deed() + taken));
        }
        // Evolved: it strikes back at whatever hits you, by itself.
        if (run.state.evolved() && run.target == null && now >= run.counterReady
                && event.getSource().getEntity() instanceof LivingEntity attacker && attacker != p && attacker.isAlive()
                && attacker.distanceTo(p) <= reach(run) + 1 && com.jams.relicforge.support.Allies.foe(p, attacker)) {
            run.counterReady = now + StandRules.COUNTER_GAP;
            rush(s, run, attacker, Math.max(2, StandRules.blows(run.state.grade(StandRules.SPEED)) / 2), true);
        }
    }

    // --- the entries that only matter beside a spirit -------------------------------------------

    /**
     * The in_sync payload: whether {@code target} was struck a moment ago by the other half of the pair. For a
     * spirit's blow, by its owner; for the owner's own power, by their spirit.
     */
    public static boolean inSync(LivingEntity caster, LivingEntity target) {
        Map<UUID, Struck> other = STRIKING.get() ? OWNER_HIT : SPIRIT_HIT;
        Struck s = other.get(target.getUUID());
        return s != null && s.owner().equals(caster.getUUID()) && caster.level().getGameTime() - s.time() <= StandRules.SYNC_WINDOW;
    }

    /**
     * The remote motif: a relic cast while your spirit is away from your side is cast from where it stands, aimed at
     * what you look at.
     */
    public static CastContext remote(CastContext ctx) {
        if (ctx.depth() > 0 || ctx.echo() || ctx.sustained() || ctx.fromAfar() || !(ctx.caster() instanceof ServerPlayer p)) return ctx;
        if (!ctx.genome().activeMotifs().contains("remote") || ctx.genome().delivery().equals(ManifestRite.DELIVERY)) return ctx;
        ManifestSpirit s = spirit(p);
        Run run = s == null ? null : RUNS.get(s.getUUID());
        if (s == null || run == null || s.level() != p.level() || s.distanceTo(p) < 2.5 || s.distanceTo(p) > reach(run) + 2
                || !p.hasLineOfSight(s)) return ctx;
        Vec3 eye = p.getEyePosition();
        Vec3 aim = Targeting.blockEnd(ctx, eye, p.getLookAngle(), 64);
        Vec3 from = s.getEyePosition();
        Vec3 look = aim.subtract(from);
        if (look.lengthSqr() < 1e-4) return ctx;
        return ctx.from(s.position(), look.normalize());
    }

    /** Your own spirit is never in the way of your powers. */
    public static boolean serves(LivingEntity e, LivingEntity caster) {
        return e instanceof ManifestSpirit s && s.ownedBy(caster);
    }

    // --- housekeeping ---------------------------------------------------------------------------

    /** Each player's spirit, checked from their side too: one left far behind (a teleport) comes home or goes back in. */
    @SubscribeEvent
    public static void onPlayerTick(net.minecraftforge.event.TickEvent.PlayerTickEvent event) {
        if (event.phase != net.minecraftforge.event.TickEvent.Phase.END || !(event.player instanceof ServerPlayer p) || p.tickCount % 10 != 0) return;
        ManifestSpirit s = SPIRITS.get(p.getUUID());
        if (s == null) return;
        Run run = RUNS.get(s.getUUID());
        if (s.isRemoved() || run == null || s.level() != p.level() || !p.isAlive()) {
            if (!s.isRemoved()) withdraw(s);
            else forget(s);
            return;
        }
        if (s.distanceTo(p) > reach(run) + 8) {
            unlure(s, p);
            run.sentTo = null;
            run.target = null;
            run.blowsLeft = 0;
            Vec3 at = shoulder(p, s.tickCount);
            s.teleportTo(at.x, at.y, at.z);
        }
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        ManifestSpirit s = SPIRITS.get(event.getEntity().getUUID());
        if (s != null) withdraw(s);
    }

    @SubscribeEvent
    public static void onChangeDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        ManifestSpirit s = SPIRITS.get(event.getEntity().getUUID());
        if (s != null) withdraw(s);
    }

    @SubscribeEvent
    public static void onStopped(ServerStoppedEvent event) {
        SPIRITS.clear();
        RUNS.clear();
        SPIRIT_HIT.clear();
        OWNER_HIT.clear();
    }

    /** Forgets old hits now and then (called from the spirit ticks; cheap). */
    static void prune(long now) {
        SPIRIT_HIT.values().removeIf(s -> now - s.time() > StandRules.SYNC_WINDOW * 4);
        OWNER_HIT.values().removeIf(s -> now - s.time() > StandRules.SYNC_WINDOW * 4);
    }
}

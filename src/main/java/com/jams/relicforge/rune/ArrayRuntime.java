package com.jams.relicforge.rune;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.PayloadApplier;
import com.jams.relicforge.cast.Visuals;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.rune.ArrayClock;
import com.jams.relicforge.core.rune.Clause;
import com.jams.relicforge.core.rune.RuneTypes;
import com.jams.relicforge.core.rune.Program;
import com.jams.relicforge.core.rune.Scheduler;
import com.jams.relicforge.entity.Facsimile;
import com.jams.relicforge.entity.RelicProjectile;
import com.jams.relicforge.network.ArrayFxPacket;
import com.jams.relicforge.network.ModNetwork;
import com.jams.relicforge.network.TurretPacket;
import com.jams.relicforge.registry.ModEffects;
import com.mojang.authlib.GameProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobType;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.ProjectileImpactEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Carved arrays at work (rf92, Runic Awling step 4): each tick a level's live arrays (carved without a
 * problem, in a ticking chunk) are served round robin within {@link Scheduler#BUDGET}; each senses its
 * triggers, pays its charge, and its firings go off when {@link ArrayClock} says. The focus's payload,
 * bolt and spikes go out as the focus relic cast by the array itself (a stand-in caster at the face,
 * never its carver, so a carver's own arrays can't hurt them, and their stats don't follow them home).
 * Machine runes (signals, redstone, movers, ferrying, farming, crafting) are {@link Machines} (rf102): they
 * run once per firing, not once per target. A Sustain rune holds a channel or toggle focus on what it picked
 * ({@link Hold}), pulsing as its bearer's would, so a beam stays on.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class ArrayRuntime {
    private ArrayRuntime() {}

    /** How far an array whose triggers have no reach of their own (a pulse, a blow) picks targets. */
    static final double REACH = 8;
    /** A blow counts as "struck" this long. */
    static final int STRUCK_TICKS = 10;
    /** Charge lost before clients are told again (the grooves' fill). */
    private static final double SYNC_STEP = 0.02;

    private static final Map<ResourceKey<Level>, Scheduler> SCHEDULERS = new HashMap<>();
    private static final Map<ResourceKey<Level>, Map<Long, Long>> STRUCK = new HashMap<>();

    @SubscribeEvent
    public static void onLevelTick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.level instanceof ServerLevel level)) return;
        long now = level.getGameTime();
        Map<Long, Long> struck = STRUCK.get(level.dimension());
        if (struck != null && now % 100 == 0) struck.values().removeIf(t -> now - t > STRUCK_TICKS);
        InscriptionData data = InscriptionData.get(level);
        tickHolds(level, data, now);
        if (data.isEmpty()) return;
        Machines.slides(level, now);
        Map<Long, InscriptionData.Face> live = new HashMap<>();
        // Whole chunks out of ticking range are skipped before their faces are listed (worldgen traps
        // pile up all over a world, and most of them sit far from anyone). Only loaded chunks are asked,
        // from a list redone once a second or when a chunk gains or loses its faces (rf474: asking every
        // chunk every tick was half this tick's cost on a server).
        for (long chunk : Loaded.of(level, data, now)) {
            if (!level.isPositionEntityTicking(new ChunkPos(chunk).getWorldPosition())) continue;
            for (InscriptionData.Face f : data.inChunk(chunk)) tickFace(level, data, f, now, live);
        }
        if (live.isEmpty()) return;
        Scheduler s = SCHEDULERS.computeIfAbsent(level.dimension(), k -> new Scheduler());
        for (long id : s.pick(live.keySet())) run(level, data, live.get(id), now);
    }

    /** The loaded chunks holding faces in one level, redone now and then ({@link #onLevelTick}). */
    private static final class Loaded {
        private static final int REFRESH_TICKS = 20;
        private static final Map<ResourceKey<Level>, Loaded> BY_LEVEL = new HashMap<>();

        private InscriptionData data;
        private int version;
        private long at = Long.MIN_VALUE;
        private long[] chunks = new long[0];

        static long[] of(ServerLevel level, InscriptionData data, long now) {
            Loaded l = BY_LEVEL.computeIfAbsent(level.dimension(), k -> new Loaded());
            if (l.data != data || l.version != data.chunkSetVersion() || now - l.at >= REFRESH_TICKS || now < l.at) {
                l.data = data;
                l.version = data.chunkSetVersion();
                l.at = now;
                l.chunks = data.chunks().stream().mapToLong(Long::longValue)
                        .filter(c -> level.hasChunk(ChunkPos.getX(c), ChunkPos.getZ(c))).toArray();
            }
            return l.chunks;
        }
    }

    /** How often a wild array looks whether its stone is still there (staggered by face). */
    private static final int CARVED_CHECK_TICKS = 20;

    private static void tickFace(ServerLevel level, InscriptionData data, InscriptionData.Face f, long now,
            Map<Long, InscriptionData.Face> live) {
        Inscription ins = f.inscription();
        // A pulse of power or a kindling ran out: the field in front goes dark or quiet.
        if ((ins.pulseUntil != 0 && now >= ins.pulseUntil) || (ins.litUntil != 0 && now >= ins.litUntil)) {
            if (now >= ins.pulseUntil) ins.pulseUntil = 0;
            if (now >= ins.litUntil) ins.litUntil = 0;
            data.changed(ins);
            Machines.front(level, f.pos(), f.face(), ins);
        }
        if (!ins.live()) return;
        // Works faces (Runeworks) run in WorksRuntime, once a cycle.
        if (ins.worksRole() != null) return;
        long id = id(f.pos(), f.face());
        boolean idle = ins.clock.resting(now) && ins.clock.idle();
        // A wild array whose stone went some way no event saw (a Backrooms shift) goes with it. One that
        // could fire looks every tick; a sleeping one only once a second (staggered), as walls rarely move.
        if (ins.wild() && (!idle || Math.floorMod(now + id, CARVED_CHECK_TICKS) == 0)
                && !RuneTraps.stillCarved(level, f.pos(), f.face())) {
            RuneTraps.forget(level, data, f.pos(), f.face());
            return;
        }
        // Audit 2026-10-25 (P3): a wild trap run dry is worn away rather than kept in the save for good (only a player
        // pouring Mana into a dungeon's trap would ever refill one). Looked at once a second, staggered, as above.
        if (ins.wild() && idle && Math.floorMod(now + id, CARVED_CHECK_TICKS) == 0) {
            Program wp = ins.compiled().program();
            if (wp != null && wp.cost() > 0 && ins.charge < wp.cost()) {
                RuneTraps.forget(level, data, f.pos(), f.face());
                return;
            }
        }
        if (!idle) live.put(id, f);
    }

    private static void run(ServerLevel level, InscriptionData data, InscriptionData.Face f, long now) {
        Inscription ins = f.inscription();
        Program p = ins.compiled().program();
        Sense sense = new Sense(level, f.pos(), f.face(), p, ins, now);
        if (!ins.clock.resting(now) && ArrayClock.holds(p, sense::holds) && ins.clock.trigger(now, p, ins.charge)) {
            ins.heardAt = Long.MIN_VALUE;
            double before = ins.charge;
            ins.charge = Math.max(0, ins.charge - p.cost());
            data.changed(ins);
            double max = com.jams.relicforge.core.rune.SlatePanel.MAX_CHARGE[ins.awl.rank()];
            if (Math.floor(before / max / SYNC_STEP) != Math.floor(ins.charge / max / SYNC_STEP) || ins.charge < p.cost()) {
                InscriptionService.sync(level, f.pos(), f.face());
            }
        }
        for (int i = ins.clock.due(now); i > 0; i--) fire(level, data, sense, ins, p);
        if (Turrets.is(level, f.pos(), f.face(), ins)) watch(level, sense, ins, p);
    }

    /** A turret's head turns after the nearest thing it could shoot (clients follow it smoothly). */
    private static void watch(ServerLevel level, Sense sense, Inscription ins, Program p) {
        LivingEntity t = p.picks() ? sense.pool().stream()
                .min(java.util.Comparator.comparingDouble(e -> e.distanceToSqr(sense.at))).orElse(null) : null;
        int id = t == null ? -1 : t.getId();
        if (id == ins.watching) return;
        ins.watching = id;
        ModNetwork.CHANNEL.send(PacketDistributor.TRACKING_CHUNK.with(() -> level.getChunkAt(sense.pos)), new TurretPacket(sense.pos.asLong(), id));
    }

    // --- firing --------------------------------------------------------------------------------------

    private static void fire(ServerLevel level, InscriptionData data, Sense sense, Inscription ins, Program p) {
        // The Research Floor's own arrays: a plate stepped on, a watching wall that saw someone, rouse the building.
        if (ins.house()) com.jams.relicforge.secret.HouseRunes.fired(level, sense.pos, sense.face, sense.pool());
        List<LivingEntity> targets = p.picks()
                ? ArrayClock.pick(sense.pool().stream()
                        .map(e -> new ArrayClock.Candidate<LivingEntity>(e, Math.sqrt(e.distanceToSqr(sense.at)), e.getHealth())).toList(),
                        p.pick(), Math.max(1, p.max()) * Math.max(1, p.mods().forks()))
                : List.of();
        RelicGenome g = ins.focusGenome();
        FakePlayer caster = g == null ? null : caster(level, ins.owner, sense);
        boolean fired = false, turret = Turrets.is(level, sense.pos, sense.face, ins), dosed = false;
        // A flask in the socket (rf114): its brew, while it has doses.
        com.jams.relicforge.core.alchemy.Brew dosing = com.jams.relicforge.alchemy.Doses.brew(ins.focus);
        double fresh = dosing == null ? 0 : dosing.freshness(com.jams.relicforge.alchemy.BrewNbt.daysOld(ins.focus, level.getGameTime()));
        LivingEntity owner = level.getPlayerByUUID(ins.owner);
        int colour = InscriptionService.focusColor(ins.focus);
        Program.Step sustain = null;
        List<LivingEntity> held = new ArrayList<>();
        for (Program.Step a : p.actions()) {
            RuneTypes.Type type = RuneTypes.get(Clause.WHAT, a.type());
            if (type != null && !type.targets()) {
                fired |= Machines.run(level, data, sense, a);
                continue;
            }
            double share = a.num("share", 1) * p.mods().power();
            for (LivingEntity t : targets) {
                Vec3 aim = aim(sense.at, t, p.mods().lead());
                switch (a.type()) {
                    case "emit" -> {
                        if (caster == null) continue;
                        CastContext ctx = context(caster, g, sense, aim, share);
                        PayloadApplier.applyTo(ctx, t);
                        Visuals.strike(ctx, t, sense.at);
                    }
                    case "bolt" -> {
                        if (caster == null) continue;
                        CastContext ctx = context(caster, g, sense, aim, share);
                        Vec3 from = sense.at.add(sense.normal.scale(0.4));
                        if (turret) {
                            from = Turrets.muzzle(sense.pos, aim);
                            aim = aim(from, t, p.mods().lead());
                        }
                        RelicProjectile.launchFrom(ctx, from, aim, share);
                    }
                    case "spike" -> {
                        if (caster == null) continue;
                        CastContext ctx = context(caster, g, sense, aim, share);
                        Visuals.eruption(ctx, t.position(), 0.9);
                        PayloadApplier.applyTo(ctx, t);
                        if (!t.getType().is(net.minecraftforge.common.Tags.EntityTypes.BOSSES)) {
                            t.setDeltaMovement(t.getDeltaMovement().add(0, 0.45, 0));
                            t.hurtMarked = true;
                        }
                    }
                    case "sustain" -> {
                        if (caster == null) continue;
                        sustain = a;
                        held.add(t);
                    }
                    case "dose" -> {
                        if (dosing == null) continue;
                        com.jams.relicforge.alchemy.AlchemyService.dose(t, dosing,
                                com.jams.relicforge.core.alchemy.Brewing.SPLASH_STRENGTH * share * fresh, owner != null ? owner : t);
                        dosed = true;
                    }
                    case "snare" -> t.addEffect(new MobEffectInstance(ModEffects.ROOTED.get(), ticks(a, "seconds", 3), 0));
                    case "slow" -> t.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, ticks(a, "seconds", 4), 1));
                    case "pull", "push" -> {
                        Vec3 to = sense.at.subtract(t.position());
                        double len = Math.max(0.5, to.length());
                        double k = (0.5 * a.num("strength", 1) + 0.2) * (a.type().equals("pull") ? 1 : -1);
                        t.setDeltaMovement(t.getDeltaMovement().add(to.x / len * k, 0.2, to.z / len * k));
                        t.hurtMarked = true;
                    }
                    default -> {
                        continue;
                    }
                }
                fired = true;
                // Mobs hit by an array can't hunt the stand-in that cast it.
                if (t instanceof Mob m && caster != null && m.getTarget() == caster) m.setTarget(null);
            }
        }
        if (sustain != null && g != null) hold(level, sense, g, sustain, held, p.mods().power());
        if (dosed) {
            if (owner instanceof net.minecraft.server.level.ServerPlayer sp && !(owner instanceof net.minecraftforge.common.util.FakePlayer))
                com.jams.relicforge.advancement.CodeAdvancements.award(sp, "workshop/dose");
            if (com.jams.relicforge.alchemy.Doses.spend(level, sense.pos, sense.face, ins)) InscriptionService.sync(level, sense.pos, sense.face);
            data.changed(ins);
        }
        if (fired) {
            ModNetwork.CHANNEL.send(PacketDistributor.TRACKING_CHUNK.with(() -> level.getChunkAt(sense.pos)),
                    new ArrayFxPacket(sense.pos.asLong(), (byte) sense.face.get3DDataValue(), colour));
            if (g != null && p.triggers().stream().anyMatch(t -> t.type().equals("pressure") || t.type().equals("ward"))) {
                Visuals.trap(level, g, sense.at, 1.2, true);
            }
        }
    }

    // --- held casts (Sustain) -------------------------------------------------------------------------

    /**
     * A Sustain rune's held cast: its focus relic's channel or toggle, pulsing at what the array picked every
     * {@link CastingService#pulseTicks} as a player's would (so a beam is drawn held on), until {@code until}. A target
     * that dies, leaves or stops counting is let go; with none left the array takes the nearest it would pick, or the
     * hold ends early. The charge was paid for the whole hold when it fired, and the array rests until the hold and the
     * relic's lockout are over (ArrayCompiler.sustainRest). Not saved: a hold cut short by a restart is simply over.
     */
    private static final class Hold {
        final BlockPos pos;
        final Direction face;
        final long seed, start, until;
        final double intensity;
        final int pulse, count;
        List<LivingEntity> targets;

        Hold(BlockPos pos, Direction face, long seed, long start, long until, double intensity, int pulse, List<LivingEntity> targets) {
            this.pos = pos;
            this.face = face;
            this.seed = seed;
            this.start = start;
            this.until = until;
            this.intensity = intensity;
            this.pulse = pulse;
            this.count = targets.size();
            this.targets = targets;
        }
    }

    private static final Map<ResourceKey<Level>, Map<Long, Hold>> HOLDS = new HashMap<>();

    private static void hold(ServerLevel level, Sense sense, RelicGenome g, Program.Step a, List<LivingEntity> targets, double power) {
        if (targets.isEmpty()) return;
        com.jams.relicforge.core.cast.CastProfile profile = com.jams.relicforge.core.cast.CastProfile.of(g, com.jams.relicforge.RelicContent.pool());
        if (!profile.sustained()) return;
        int pulse = com.jams.relicforge.cast.CastingService.pulseTicks(profile.mode(), g.delivery());
        long now = sense.now;
        Hold h = new Hold(sense.pos, sense.face, g.seed(), now, now + com.jams.relicforge.core.rune.ArrayCompiler.holdTicks(a),
                a.num("share", 1) * power, pulse, new ArrayList<>(targets));
        HOLDS.computeIfAbsent(level.dimension(), k -> new HashMap<>()).put(id(sense.pos, sense.face), h);
        pulse(level, sense, h, g);
    }

    private static void tickHolds(ServerLevel level, InscriptionData data, long now) {
        Map<Long, Hold> holds = HOLDS.get(level.dimension());
        if (holds == null || holds.isEmpty()) return;
        for (var it = holds.values().iterator(); it.hasNext(); ) {
            Hold h = it.next();
            Inscription ins = data.get(h.pos, h.face);
            RelicGenome g = ins == null ? null : ins.focusGenome();
            // Scraped, emptied, a new focus set, or its chunk gone still: the hold is over.
            if (now >= h.until || g == null || g.seed() != h.seed || !ins.live() || !level.isPositionEntityTicking(h.pos)) {
                it.remove();
                continue;
            }
            if ((now - h.start) % h.pulse != 0) continue;
            Program p = ins.compiled().program();
            if (p == null || !pulse(level, new Sense(level, h.pos, h.face, p, ins, now), h, g)) it.remove();
        }
    }

    /** One pulse of a hold; false when it has nothing left to hold on. */
    private static boolean pulse(ServerLevel level, Sense sense, Hold h, RelicGenome g) {
        double reach = sense.reach() + 2;
        h.targets.removeIf(t -> !sense.counts(t) || t.level() != level || t.distanceToSqr(sense.at) > reach * reach);
        if (h.targets.isEmpty()) {
            h.targets = new ArrayList<>(ArrayClock.pick(sense.near().stream()
                    .map(e -> new ArrayClock.Candidate<LivingEntity>(e, Math.sqrt(e.distanceToSqr(sense.at)), e.getHealth())).toList(),
                    sense.p.pick(), h.count));
        }
        if (h.targets.isEmpty()) return false;
        FakePlayer caster = caster(level, sense.ins.owner, sense);
        if (com.jams.relicforge.effect.NullZones.nullified(caster)) return false;
        boolean beam = com.jams.relicforge.cast.Targeting.shapeOf(g.delivery()) == com.jams.relicforge.cast.Targeting.Shape.BEAM;
        int style = switch (com.jams.relicforge.cast.Targeting.settings(g.delivery()).look()) {
            case "searing" -> com.jams.relicforge.core.visual.BeamLook.SEARING;
            case "sodium" -> com.jams.relicforge.core.visual.BeamLook.SODIUM;
            case "peephole" -> com.jams.relicforge.core.visual.BeamLook.PEEPHOLE;
            default -> 0;
        };
        for (int i = 0; i < h.targets.size(); i++) {
            LivingEntity t = h.targets.get(i);
            Vec3 aim = aim(sense.at, t, sense.p.mods().lead());
            CastContext ctx = context(caster, g, sense, aim, h.intensity).pulse(h.intensity * h.pulse / 20.0, h.pulse);
            Vec3 to = t.getBoundingBox().getCenter();
            if (beam) {
                Visuals.heldBeam(ctx, sense.at, to, com.jams.relicforge.core.visual.BeamLook.channelPower(ctx.profile().damage(),
                        ctx.intensity(), h.pulse), i, style);
                Visuals.burst(ctx, to, 5);
            } else {
                Visuals.strike(ctx, t, sense.at);
            }
            // Only what the array picked is held on (never its carver, their side, or players where PvP is off), and no
            // point effects: the stand-in never ticks, so pulse-paced extras (spikes every few seconds) would come every pulse.
            com.jams.relicforge.cast.EffectRunner.resolve(ctx, List.of(t), null);
            if (t instanceof Mob m && m.getTarget() == caster) m.setTarget(null);
        }
        return true;
    }

    private static int ticks(Program.Step a, String key, double fallback) {
        return (int) Math.round(a.num(key, fallback) * 20);
    }

    private static CastContext context(FakePlayer caster, RelicGenome g, Sense sense, Vec3 aim, double intensity) {
        caster.setYRot((float) Math.toDegrees(Math.atan2(-aim.x, aim.z)));
        caster.setXRot((float) Math.toDegrees(-Math.asin(Math.max(-1, Math.min(1, aim.y)))));
        return CastContext.of(caster, g, intensity).from(sense.at.subtract(0, caster.getEyeHeight(), 0), aim);
    }

    /** Toward {@code t}'s middle, ahead of it when the array leads its targets. */
    static Vec3 aim(Vec3 from, LivingEntity t, boolean lead) {
        Vec3 at = t.position().add(0, t.getBbHeight() * 0.55, 0);
        if (lead) at = at.add(t.getDeltaMovement().scale(Math.min(20, from.distanceTo(at) / 1.5)));
        Vec3 d = at.subtract(from);
        return d.lengthSqr() < 1e-6 ? new Vec3(0, 1, 0) : d.normalize();
    }

    /** The stand-in that casts an array's focus: one per carver per level, standing at the face. */
    private static FakePlayer caster(ServerLevel level, UUID owner, Sense sense) {
        FakePlayer fake = FakePlayerFactory.get(level, new GameProfile(casterId(owner), "[Rune Array]"));
        fake.setPos(sense.at.x, sense.at.y - fake.getEyeHeight(), sense.at.z);
        return fake;
    }

    /** The id of the stand-in that casts {@code owner}'s arrays (research forgets any dossier it was given). */
    public static UUID casterId(UUID owner) {
        return UUID.nameUUIDFromBytes(("relicforge:array:" + owner).getBytes(StandardCharsets.UTF_8));
    }

    /** An array's id among its level's: its block and face. */
    static long id(BlockPos pos, Direction face) {
        return pos.asLong() * 6 + face.ordinal();
    }

    /** Just proud of the middle of a face. */
    static Vec3 faceCentre(BlockPos pos, Direction face) {
        return Vec3.atCenterOf(pos).add(face.getStepX() * 0.51, face.getStepY() * 0.51, face.getStepZ() * 0.51);
    }

    /** The field at {@code at} (in front of a face) stays only while its array wants it. */
    public static void checkFront(ServerLevel level, BlockPos at, net.minecraft.world.level.block.state.BlockState state) {
        Direction face = state.getValue(com.jams.relicforge.block.RuneFieldBlock.FACING);
        BlockPos carved = at.relative(face.getOpposite());
        Machines.front(level, carved, face, InscriptionData.get(level).get(carved, face));
    }

    /** The carving on a face changed or went: its field follows (a scraped latch lets go). */
    public static void front(ServerLevel level, BlockPos pos, Direction face) {
        Machines.front(level, pos, face, InscriptionData.get(level).get(pos, face));
    }

    // --- sensing -------------------------------------------------------------------------------------

    /** What one array senses this tick, worked out as its triggers ask. */
    static final class Sense {
        final ServerLevel level;
        final BlockPos pos;
        final Direction face;
        final Program p;
        final Inscription ins;
        final long now;
        /** The face's centre and its outward normal. */
        final Vec3 at, normal;
        private List<LivingEntity> near;

        Sense(ServerLevel level, BlockPos pos, Direction face, Program p, Inscription ins, long now) {
            this.level = level;
            this.pos = pos;
            this.face = face;
            this.p = p;
            this.ins = ins;
            this.now = now;
            this.normal = new Vec3(face.getStepX(), face.getStepY(), face.getStepZ());
            this.at = faceCentre(pos, face);
        }

        double reach() {
            double r = REACH;
            for (Program.Step t : p.triggers()) {
                r = Math.max(r, switch (t.type()) {
                    case "ward" -> t.num("radius", 3);
                    case "tripwire" -> t.num("length", 8);
                    case "sight" -> t.num("range", 16);
                    default -> 0;
                });
            }
            return Math.min(r, 32);
        }

        /** Creatures within reach the array may sense and pick (its WHO filters; never its carver or theirs). */
        List<LivingEntity> near() {
            if (near != null) return near;
            AABB box = new AABB(at, at).inflate(reach());
            if ((ins.wild() || ins.house()) && wildPlayersOnly()) {
                // Most wild traps only ever pick players: walk the level's few players, not every mob nearby.
                near = new java.util.ArrayList<>();
                for (Player pl : level.players()) if (pl.getBoundingBox().intersects(box) && counts(pl)) near.add(pl);
            } else {
                near = level.getEntitiesOfClass(LivingEntity.class, box, this::counts);
            }
            return near;
        }

        boolean counts(LivingEntity e) {
            if (!e.isAlive() || e.isSpectator() || e instanceof FakePlayer) return false;
            if (e.getUUID().equals(ins.owner)) return false;
            if (e instanceof Player pl && pl.isCreative()) return false;
            if (e instanceof Facsimile f && ins.owner.equals(f.thrallOwner())) return false;
            if (e instanceof TamableAnimal pet && ins.owner.equals(pet.getOwnerUUID())) return false;
            if (ins.wild() || ins.house()) return wildCounts(e);   // (the House is nobody's ally either)
            // A carver's trap spares their whole side, Crew and team too, carver online or not (audit P2).
            if (WorksAllies.ally(level.getServer(), ins.owner, e)) return false;
            boolean pvp = com.jams.relicforge.pvp.PvpZones.pvpIn(level);
            if (p.filters().isEmpty()) return !(e instanceof Player) || pvp;
            for (String f : p.filters()) {
                boolean ok = switch (f) {
                    case "enemies" -> e instanceof Enemy || (e instanceof Player && pvp);
                    case "monsters" -> e instanceof Enemy;
                    case "players" -> e instanceof Player && pvp;
                    case "animals" -> e instanceof Animal;
                    case "undead" -> e.getMobType() == MobType.UNDEAD;
                    default -> false;
                };
                if (ok) return true;
            }
            return false;
        }

        private boolean wildPlayersOnly() {
            for (String f : p.filters()) if (!f.equals("enemies") && !f.equals("players")) return false;
            return true;
        }

        /** A wild array's: players are its enemies (monsters live alongside it), and it picks nothing else unless told. */
        private boolean wildCounts(LivingEntity e) {
            if (p.filters().isEmpty()) return e instanceof Player;
            for (String f : p.filters()) {
                boolean ok = switch (f) {
                    case "enemies", "players" -> e instanceof Player;
                    case "monsters" -> e instanceof Enemy;
                    case "animals" -> e instanceof Animal;
                    case "undead" -> e.getMobType() == MobType.UNDEAD;
                    default -> false;
                };
                if (ok) return true;
            }
            return false;
        }

        boolean holds(Program.Step t) {
            return switch (t.type()) {
                case "ward" -> near().stream().anyMatch(e -> inWard(e, t));
                case "tripwire" -> near().stream().anyMatch(e -> onWire(e, t));
                case "pressure" -> near().stream().anyMatch(this::pressing);
                case "sight" -> near().stream().anyMatch(e -> seen(e, t.num("range", 16)));
                case "pulse" -> ins.clock.pulse(now, (int) Math.round(t.num("seconds", 2) * 20));
                case "struck" -> {
                    Long when = STRUCK.getOrDefault(level.dimension(), Map.of()).get(pos.asLong());
                    yield when != null && now - when <= STRUCK_TICKS;
                }
                case "powered" -> powered();
                case "stocked" -> stocked();
                case "signal" -> Machines.hears(ins, now);
                case "measure" -> WorksRuntime.measure(level, pos, face) < t.num("level", 8);
                case "ripe" -> {
                    if (ins.ripeLooked == Long.MIN_VALUE || now - ins.ripeLooked >= 10) {
                        ins.ripeLooked = now;
                        ins.ripeSeen = Machines.anyRipe(level, this, t.num("radius", 4));
                    }
                    yield ins.ripeSeen;
                }
                default -> false;
            };
        }

        /** Power from anywhere but its own field (a latch mustn't set itself off). */
        private boolean powered() {
            for (Direction d : Direction.values()) {
                BlockPos n = pos.relative(d);
                if (d == face && level.getBlockState(n).is(com.jams.relicforge.registry.ModBlocks.RUNE_FIELD.get())) continue;
                if (level.getSignal(n, d) > 0) return true;
            }
            return false;
        }

        private boolean stocked() {
            if (level.getBlockEntity(pos) instanceof Container c) return !c.isEmpty();
            var items = Machines.items(level, pos, face);
            if (items == null) return false;
            for (int i = 0; i < items.getSlots(); i++) if (!items.getStackInSlot(i).isEmpty()) return true;
            return false;
        }

        private boolean inWard(LivingEntity e, Program.Step t) {
            double r = t.num("radius", 3);
            return e.getBoundingBox().distanceToSqr(at) <= r * r;
        }

        private boolean onWire(LivingEntity e, Program.Step t) {
            Vec3 end = at.add(normal.scale(t.num("length", 8)));
            AABB bb = e.getBoundingBox().inflate(0.1);
            return bb.contains(at) || bb.clip(at, end).isPresent();
        }

        private boolean pressing(LivingEntity e) {
            return e.getBoundingBox().intersects(new AABB(pos.relative(face)).deflate(0.02));
        }

        private boolean seen(LivingEntity e, double range) {
            Vec3 eye = e.getEyePosition();
            Vec3 d = eye.subtract(at);
            if (d.lengthSqr() > range * range || d.normalize().dot(normal) < 0.15) return false;
            BlockHitResult hit = level.clip(new ClipContext(at.add(normal.scale(0.1)), eye, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, e));
            return hit.getType() == HitResult.Type.MISS;
        }

        /** Who a firing may pick: whoever set off a sensing trigger, or (for a pulse, a blow, power) anyone in sight in front. */
        List<LivingEntity> pool() {
            List<LivingEntity> out = new ArrayList<>();
            boolean spatial = false;
            for (Program.Step t : p.triggers()) {
                if (t.negated()) continue;
                switch (t.type()) {
                    case "ward" -> { spatial = true; near().stream().filter(e -> inWard(e, t)).forEach(out::add); }
                    case "tripwire" -> { spatial = true; near().stream().filter(e -> onWire(e, t)).forEach(out::add); }
                    case "pressure" -> { spatial = true; near().stream().filter(this::pressing).forEach(out::add); }
                    case "sight" -> { spatial = true; near().stream().filter(e -> seen(e, t.num("range", 16))).forEach(out::add); }
                    default -> { }
                }
            }
            if (!spatial) near().stream().filter(e -> seen(e, REACH)).forEach(out::add);
            return out.stream().distinct().toList();
        }
    }

    // --- blows on carved blocks ----------------------------------------------------------------------

    static void struck(Level level, BlockPos pos) {
        if (level instanceof ServerLevel sl) STRUCK.computeIfAbsent(sl.dimension(), k -> new HashMap<>()).put(pos.asLong(), sl.getGameTime());
    }

    @SubscribeEvent
    public static void onLeftClick(PlayerInteractEvent.LeftClickBlock event) {
        if (!event.getLevel().isClientSide()) struck(event.getLevel(), event.getPos());
    }

    @SubscribeEvent
    public static void onImpact(ProjectileImpactEvent event) {
        if (event.getRayTraceResult() instanceof BlockHitResult b && b.getType() == HitResult.Type.BLOCK) {
            struck(event.getProjectile().level(), b.getBlockPos());
        }
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        SCHEDULERS.clear();
        HOLDS.clear();
        STRUCK.clear();
        Machines.clear();
    }
}

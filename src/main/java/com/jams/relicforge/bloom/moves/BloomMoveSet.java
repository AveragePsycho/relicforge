package com.jams.relicforge.bloom.moves;

import com.jams.relicforge.bloom.BloomKin;
import com.jams.relicforge.bloom.BloomPlayers;
import com.jams.relicforge.bloom.dress.BloomSounds;
import com.jams.relicforge.bloom.dress.BloomVoices;
import com.jams.relicforge.core.bloom.BloomMove;
import com.jams.relicforge.core.bloom.BloomMoveRules;
import com.jams.relicforge.core.bloom.BloomMoves;
import com.jams.relicforge.core.facsimile.FacsimileKit;
import com.jams.relicforge.core.infected.BloomKind;
import com.jams.relicforge.core.infected.BloomStrain;
import com.jams.relicforge.core.struggle.StruggleRules;
import com.jams.relicforge.entity.BloomShot;
import com.jams.relicforge.entity.BloomedFacsimile;
import com.jams.relicforge.horde.HordeService;
import com.jams.relicforge.struggle.Struggles;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.WeakHashMap;

/**
 * One Bloomed's moves (outbreak thread E): the goal that picks and makes its active moves, its reactions (Hiss, Last
 * Breath, the Shell Turn), and how a Blind hunts by ear. The numbers live in core.bloom.BloomMoveRules; which moves a body
 * has, given what has been shot off it, in core.bloom.BloomMoves.
 */
public final class BloomMoveSet {
    private final net.minecraft.world.entity.Mob b;
    private final BloomBody body;
    /** Which of its moves it may use: all for a Bloomed, a risen copy only its strain's Rooted move (E8). */
    private final java.util.function.Predicate<BloomMove> allowed;
    private final Map<BloomMove, Integer> cooldowns = new EnumMap<>(BloomMove.class);
    private final MoveGoal goal = new MoveGoal();

    /** Ward: sacs on its back, and the clock that regrows them. */
    private int sacs = BloomMoveRules.SACS, sacClock;
    /** Quillgunner: shots left in its bandolier. */
    private int shots = BloomMoveRules.BURST_SHOTS, bandolierClock;
    /** Bulwark: turned away from whoever is shooting it, this many more ticks. */
    private int turnedAway;
    @Nullable
    private Vec3 turnFrom;
    /** Stunned against a wall after a missed Charge: its back is open. */
    private int stunned;
    /** Dweller: a grab from the side is due (Corner Wait). */
    private boolean ambush;
    /** Ticks until an idle Dweller next thinks of a doorway; a fresh body waits first (it doesn't rush off at once). */
    private int idleThink = -1;
    /** Blind: who it heard moving, and when; the spot it is rushing; how long it has listened. */
    private final Map<UUID, Long> heard = new HashMap<>();
    private final Map<UUID, Vec3> lastSeenAt = new HashMap<>();
    @Nullable
    private Vec3 rushTo;
    private int listening = -1, rushing;
    private long lastNoise;
    private int stillFor;

    /** Everyone held by a Bloom grab or Lockjaw right now, so one player is held by one at a time. */
    private static final Map<LivingEntity, net.minecraft.world.entity.Mob> HELD = new WeakHashMap<>();
    private static final UUID LURCH_ID = UUID.fromString("0b5d7c2e-61f4-4b1a-9d3e-7a8c2f4e6b10");

    public BloomMoveSet(BloomedFacsimile b) {
        this((net.minecraft.world.entity.Mob) b, (BloomBody) b, m -> true);
    }

    /** A Bloomed's voice (a risen copy has none of its own). */
    private void voice(String what) {
        if (b instanceof BloomedFacsimile f) BloomVoices.say(f, what);
    }

    public <T extends net.minecraft.world.entity.Mob & BloomBody> BloomMoveSet(T b, java.util.function.Predicate<BloomMove> allowed) {
        this((net.minecraft.world.entity.Mob) b, (BloomBody) b, allowed);
    }

    private BloomMoveSet(net.minecraft.world.entity.Mob b, BloomBody body, java.util.function.Predicate<BloomMove> allowed) {
        this.b = b;
        this.body = body;
        this.allowed = allowed;
    }

    public Goal goal() {
        return goal;
    }

    /** Whether one of its moves is under way (a wind-up, a grab, a charge): it does nothing else meanwhile. */
    public boolean busy() {
        return goal.move != null || goal.held != null || stunned > 0;
    }

    private ServerLevel level() {
        return (ServerLevel) b.level();
    }

    private BloomKind kind() {
        return body.kind();
    }

    private boolean ashen() {
        return kind().biome() == 1;
    }

    private boolean has(BloomMove m) {
        return allowed.test(m) && BloomMoves.can(kind(), body.moveBody(), m);
    }

    private double attack() {
        return b.getAttributeValue(Attributes.ATTACK_DAMAGE);
    }

    // --- every tick ---------------------------------------------------------------------------------------------------

    public void tick() {
        for (Map.Entry<BloomMove, Integer> e : cooldowns.entrySet()) if (e.getValue() > 0) e.setValue(e.getValue() - 1);
        if (kind().strain() == BloomStrain.WARD && sacs < BloomMoveRules.SACS && ++sacClock >= BloomMoveRules.SAC_REGROW) {
            sacClock = 0;
            sacs++;
        }
        if (kind().strain() == BloomStrain.QUILLGUNNER && shots <= 0 && ++bandolierClock >= BloomMoveRules.BANDOLIER_REGROW) {
            bandolierClock = 0;
            shots = BloomMoveRules.BURST_SHOTS;
        }
        if (stunned > 0) {
            stunned--;
            b.getNavigation().stop();
        }
        if (turnedAway > 0 && turnFrom != null && goal.move == null) {
            turnedAway--;
            // Its shell to the gunfire: the crowd behind it is covered.
            Vec3 away = b.position().subtract(turnFrom);
            float yaw = (float) (Math.toDegrees(Math.atan2(-away.x, away.z)));
            b.setYRot(yaw);
            b.yBodyRot = yaw;
            b.yHeadRot = yaw;
        }
        if (kind().strain() == BloomStrain.BLIND && has(BloomMove.LISTEN_RUSH)) ears();
        if (kind().strain() == BloomStrain.DWELLER && b.getTarget() == null && has(BloomMove.CORNER_WAIT)) cornerWait();
        Knocks.tick(level(), b, this);
    }

    // --- the Dweller's Corner Wait ------------------------------------------------------------------------------------

    private void cornerWait() {
        // Someone passing close, upright: it takes them from the side, with no arm-raise.
        if (b.tickCount % 4 == 0) {
            for (Player p : level().players()) {
                if (!targetable(p) || p.isCrouching() || p.distanceTo(b) > BloomMoveRules.CORNER_REACH) continue;
                b.setTarget(p);
                ambush = true;
                return;
            }
        }
        // Idle, it drifts over to stand beside a doorway, at a shamble (Jams 2026-12-16: fresh bodies all rushed for
        // the nearest building the moment they were made).
        if (idleThink < 0) idleThink = 200 + b.getRandom().nextInt(400);
        if (--idleThink > 0 || !b.getNavigation().isDone()) return;
        idleThink = 300 + b.getRandom().nextInt(400);
        BlockPos spot = Doorways.beside(level(), b.blockPosition(), 10, b.getRandom());
        if (spot != null && spot.distSqr(b.blockPosition()) > 1) b.getNavigation().moveTo(spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5, 0.45);
    }

    // --- the Blind's ears ---------------------------------------------------------------------------------------------

    /** Whether it may take {@code target} (a Blind only what it has heard lately, or what hit it). */
    public boolean mayTarget(LivingEntity target) {
        if (kind().strain() != BloomStrain.BLIND || !(target instanceof Player)) return true;
        Long at = heard.get(target.getUUID());
        return at != null && level().getGameTime() - at < 60 || target.distanceTo(b) < 1.6;
    }

    /** A Blind hears a player moving within its hearing (sprint 8, walk 4, crouch nothing), doubled. */
    void heardPlayer(Player p) {
        heard.put(p.getUUID(), level().getGameTime());
    }

    private static double footfall(Player p, Vec3 moved) {
        double v = moved.horizontalDistance();
        if (v < 0.04 && moved.y < 0.2) return 0;
        if (p.isCrouching()) return 0;
        return p.isSprinting() ? 8 : 4;
    }

    private void ears() {
        long now = level().getGameTime();
        if (b.tickCount % 5 == 0) {
            for (Player p : level().players()) {
                if (!targetable(p) || p.distanceToSqr(b) > 40 * 40) continue;
                Vec3 was = lastSeenAt.put(p.getUUID(), p.position());
                if (was == null) continue;
                double r = footfall(p, p.position().subtract(was)) * BloomMoveRules.BLIND_HEARING;
                if (r > 0 && p.distanceTo(b) <= r) {
                    heardPlayer(p);
                    if (b.getTarget() == null && listening < 0 && rushing <= 0) listen(p.position());
                }
            }
        }
        // It ignores whoever stands still.
        LivingEntity t = b.getTarget();
        if (t instanceof Player p && goal.move == null) {
            Long at = heard.get(p.getUUID());
            if (at == null || now - at > 30) stillFor++;
            else stillFor = 0;
            if (stillFor > 20 && p.distanceTo(b) > 1.6) {
                b.setTarget(null);
                b.getNavigation().stop();
                stillFor = 0;
            }
        }
        // A noise elsewhere: it freezes, shelves flexing toward it, then rushes the spot, not you.
        if (b.getTarget() == null && listening < 0 && rushing <= 0) {
            BloomEars.Noise n = BloomEars.last(level(), b.position(), BloomMoveRules.BLIND_HEARING, 1, 40, lastNoise);
            if (n != null) {
                lastNoise = n.time();
                listen(n.at());
            }
        }
        if (listening >= 0) {
            b.getNavigation().stop();
            if (rushTo != null) b.getLookControl().setLookAt(rushTo.x, rushTo.y, rushTo.z);
            if (listening++ >= BloomMove.LISTEN_RUSH.windup) {
                listening = -1;
                rushing = BloomMove.LISTEN_RUSH.active * 2;
                if (rushTo != null) b.getNavigation().moveTo(rushTo.x, rushTo.y, rushTo.z, 1.5);
            }
        } else if (rushing > 0) {
            rushing--;
            if (rushTo == null || b.position().distanceToSqr(rushTo) < 2.5 || b.getTarget() != null) rushing = 0;
        }
    }

    private void listen(Vec3 at) {
        rushTo = at;
        listening = 0;
        voice("alert");
        play(SoundEvents.BONE_BLOCK_STEP, 0.9f, 0.5f);
        play(SoundEvents.SCAFFOLDING_BREAK, 0.6f, 0.6f);
    }

    // --- reactions ----------------------------------------------------------------------------------------------------

    /** A blow landing on it: the Shell Turn, Hiss, a hit that frees whoever it holds. Returns the blow's damage. */
    public float hurt(DamageSource source, float amount) {
        Entity by = source.getEntity();
        Vec3 from = source.getSourcePosition();
        if (by instanceof Player p) heardPlayer(p);
        // Anyone else's hit (a teammate's, a pet's) frees whoever it holds at once; the held one's own hits fill the ring.
        LivingEntity held = goal.held;
        if (held != null && by != null) {
            if (by == held) {
                if (held instanceof ServerPlayer sp) Struggles.add(sp, goal.struggle(), StruggleRules.OWN_HIT);
            } else if (by instanceof Player || by instanceof TamableAnimal pet && pet.isTame()) {
                goal.letGo(true);
            }
        }
        if (from != null) {
            Vec3 to = from.subtract(b.position());
            Vec3 facing = Vec3.directionFromRotation(0, b.yBodyRot);
            boolean behind = new Vec3(to.x, 0, to.z).normalize().dot(facing) < -0.3;
            boolean above = to.y > b.getBbHeight() + 1.5 && new Vec3(to.x, 0, to.z).length() < to.y;
            // Hiss: struck from behind, a stalk vents.
            if (behind && has(BloomMove.HISS) && cooldowns.getOrDefault(BloomMove.HISS, 0) <= 0) {
                cooldowns.put(BloomMove.HISS, BloomMove.HISS.cooldown);
                BloomClouds.bloom(level(), BloomClouds.Kind.SPORE, b.position().add(facing.scale(-0.5)), BloomMoveRules.HISS_RADIUS, 2,
                        BloomMoveRules.HISS_SECONDS, 0.7f, ashen());
                play(BloomSounds.STALK_VENT.get(), 1f, 1.1f);
                noise(BloomMove.HISS);
            }
            // Shell Turn: what comes from behind and above lands on the shell; it turns its back to gunfire.
            if (has(BloomMove.SHELL_TURN)) {
                if (behind || above) {
                    amount *= (float) BloomMoveRules.SHELL_SHARE;
                    play(SoundEvents.SHIELD_BLOCK, 0.6f, 0.6f);
                }
                if (source.getDirectEntity() instanceof Projectile && to.length() > 6) {
                    turnFrom = from;
                    turnedAway = 40;
                }
            }
        }
        if (stunned > 0) amount *= 1.5f;   // its back open after a missed Charge
        return amount;
    }

    /** It died: a Ward burst by a melee kill breathes its Last Breath; whatever it held goes free. */
    public void died(DamageSource source) {
        goal.letGo(false);
        if (has(BloomMove.LAST_BREATH) && source.getDirectEntity() instanceof LivingEntity && source.getDirectEntity() == source.getEntity()) {
            BloomClouds.bloom(level(), BloomClouds.Kind.SPORE, b.position(), BloomMoveRules.LAST_BREATH_RADIUS, 2.5,
                    BloomMoveRules.LAST_BREATH_SECONDS, 1f, ashen());
            play(BloomSounds.SAC_BURST.get(), 1.4f, 0.7f);
            noise(BloomMove.LAST_BREATH);
        }
    }

    // --- helpers ------------------------------------------------------------------------------------------------------

    static boolean targetable(LivingEntity e) {
        return e.isAlive() && !(e instanceof Player p && (p.isCreative() || p.isSpectator()));
    }

    private void play(@Nullable SoundEvent s, float volume, float pitch) {
        if (s != null) level().playSound(null, b.getX(), b.getY(), b.getZ(), s, SoundSource.HOSTILE, volume, pitch);
    }

    private void noise(BloomMove m) {
        if (m.noise > 0) HordeService.noise(level(), b.getX(), b.getY(), b.getZ(), m.noise, Math.min(1f, m.noise / 48f), true);
    }

    private BlockParticleOption crumb() {
        return new BlockParticleOption(ParticleTypes.BLOCK, (ashen() ? Blocks.MUSHROOM_STEM : Blocks.BROWN_MUSHROOM_BLOCK).defaultBlockState());
    }

    private static Vec3 flat(Vec3 v) {
        Vec3 h = new Vec3(v.x, 0, v.z);
        double l = h.length();
        return l < 1e-6 ? new Vec3(0, 0, 1) : h.scale(1 / l);
    }

    /** The pose the client already draws that reads closest to a move's tell. */
    private static FacsimileKit.Move pose(BloomMove m) {
        return switch (m) {
            case GRAB_BITE -> FacsimileKit.Move.GRAB;
            case CALL, CAP_BREATH -> FacsimileKit.Move.ROAR;
            case RETCH, SAC_TOSS, POD_VOLLEY, BARREL_BURST, PINNING_SHOT -> FacsimileKit.Move.SPIT;
            case MEND_BLOOM, SMOKESTACK -> FacsimileKit.Move.BROOD;
            case SHOULDER_SHOVE, CHARGE -> FacsimileKit.Move.RAM;
            case CLUB_SLAM, KNOCK -> FacsimileKit.Move.SLAM;
            case QUILL_FLICK, STRAND_CURTAIN -> FacsimileKit.Move.BLADE;
            case LOCKJAW -> FacsimileKit.Move.THRASH;
            default -> null;
        };
    }

    /** The wind over a level this ten minutes: where a Smokestack's haze lies. */
    public static Vec3 wind(ServerLevel level) {
        long h = level.getSeed() * 31 + level.getGameTime() / 12000;
        h ^= h >>> 29;
        h *= 0xbf58476d1ce4e5b9L;
        double a = (h >>> 11) * 0x1.0p-53 * Math.PI * 2;
        return new Vec3(Math.cos(a), 0, Math.sin(a));
    }

    // --- the active moves ---------------------------------------------------------------------------------------------

    final class MoveGoal extends Goal {
        @Nullable
        BloomMove move;
        @Nullable
        private BloomMove pending;
        private FacsimileKit.Phase phase = FacsimileKit.Phase.NONE;
        private int ticks, think, lag;
        @Nullable
        private LivingEntity victim;
        @Nullable
        LivingEntity held;
        private int holdTicks, walled;
        @Nullable
        private Vec3 aim, chargeDir, chargeFrom;
        @Nullable
        private BlockPos doorway;
        private int fired;

        MoveGoal() {
            setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK, Flag.JUMP));
        }

        /** A clear line to them: eye to eye, or chest to chest (a grab reaches over a low sill, never through a wall). */
        private boolean clear(LivingEntity t) {
            if (b.hasLineOfSight(t)) return true;
            Vec3 from = b.position().add(0, b.getBbHeight() * 0.6, 0), to = t.position().add(0, t.getBbHeight() * 0.6, 0);
            return b.level().clip(new net.minecraft.world.level.ClipContext(from, to, net.minecraft.world.level.ClipContext.Block.COLLIDER,
                    net.minecraft.world.level.ClipContext.Fluid.NONE, b)).getType() == net.minecraft.world.phys.HitResult.Type.MISS;
        }

        String struggle() {
            return move == BloomMove.LOCKJAW ? "bloom_lockjaw" : "bloom_grab";
        }

        @Override
        public boolean canUse() {
            if (stunned > 0 || listening >= 0) return false;
            LivingEntity t = b.getTarget();
            if (t == null || !targetable(t) || BloomKin.spares(t)) return false;
            if (ambush) {
                ambush = false;
                if (has(BloomMove.GRAB_BITE) && !HELD.containsKey(t) && t.distanceTo(b) <= BloomMoveRules.CORNER_REACH + 0.5 && clear(t)) {
                    pending = BloomMove.GRAB_BITE;
                    return true;
                }
            }
            if (--think > 0) return false;
            think = 4;
            BloomMoves.Fight fight = new BloomMoves.Fight((b.distanceTo(t) - t.getBbWidth() / 2) / body.rangeScale(),
                    kind().strain() != BloomStrain.BLIND && b.getSensing().hasLineOfSight(t));
            Optional<BloomMove> pick = BloomMoves.choose(BloomMoves.moves(kind(), body.moveBody()), fight, cooldowns, m -> allowed.test(m) && ready(m, t),
                    b.getRandom().nextDouble());
            pending = pick.orElse(null);
            return pending != null;
        }

        /** What the world must allow for a move. */
        private boolean ready(BloomMove m, LivingEntity t) {
            ServerLevel level = level();
            return switch (m) {
                case GRAB_BITE, LOCKJAW -> !HELD.containsKey(t) && clear(t);
                case CALL -> t instanceof Player;
                case STRAND_CURTAIN -> !StrandCurtains.hasOwn(level, b) && (doorway = Doorways.open(level, b.blockPosition(), 12, b.getRandom())) != null;
                case SAC_TOSS -> sacs > 0;
                case BARREL_BURST -> shots > 0;
                case MEND_BLOOM -> hurtKin() != null;
                case POD_VOLLEY -> (aim = podTarget()) != null;
                case CHARGE -> Math.abs(t.getY() - b.getY()) < 1.5;
                case KNOCK -> !Knocks.near(level, b.position(), 16);
                case SMOKESTACK -> b.onGround();
                default -> true;
            };
        }

        @Nullable
        private Vec3 podTarget() {
            BloomEars.Noise n = BloomEars.last(level(), b.position(), 1, 12, BloomMoveRules.NOISE_MEMORY, 0);
            return n == null || n.at().distanceTo(b.position()) > BloomMove.POD_VOLLEY.maxRange ? null : n.at();
        }

        @Nullable
        private LivingEntity hurtKin() {
            for (LivingEntity e : level().getEntitiesOfClass(LivingEntity.class, b.getBoundingBox().inflate(BloomMoveRules.MEND_RANGE))) {
                if (!BloomKin.kin(e) || !e.isAlive()) continue;
                var limbs = com.jams.relicforge.gore.Limbs.get(e);
                if (e.getHealth() < e.getMaxHealth() * 0.85 || limbs != null && limbs.state() != 0) return e;
            }
            return null;
        }

        @Override
        public void start() {
            move = pending;
            ran = move;
            pending = null;
            victim = b.getTarget();
            fired = 0;
            lag = victim instanceof ServerPlayer sp ? Math.min(3, Math.max(0, sp.latency) / 50) : 0;
            enter(FacsimileKit.Phase.WINDUP);
            if (move != BloomMove.LURCH) b.getNavigation().stop();
            tell();
        }

        private void enter(FacsimileKit.Phase p) {
            phase = p;
            ticks = 0;
            body.showMove(pose(move), p);
        }

        /** The tell: what a player sees and hears before it lands. */
        private void tell() {
            switch (move) {
                case LURCH -> {
                    voice("alert");
                    play(SoundEvents.ZOMBIE_AMBIENT, 0.5f, 0.6f);
                }
                case GRAB_BITE -> voice("attack");
                case CALL -> play(BloomSounds.get("crier_swell"), 1.6f, 0.8f);
                case STRAND_CURTAIN -> play(SoundEvents.WEEPING_VINES_STEP, 1f, 0.6f);
                case CAP_BREATH -> play(SoundEvents.SNIFFER_DROP_SEED, 0.8f, 0.5f);
                case RETCH -> {
                    play(SoundEvents.PLAYER_BURP, 0.8f, 0.4f);
                    play(SoundEvents.SLIME_SQUISH, 0.6f, 0.5f);
                }
                case SAC_TOSS -> play(SoundEvents.SLIME_BLOCK_BREAK, 0.8f, 0.6f);
                case MEND_BLOOM -> play(SoundEvents.SLIME_BLOCK_STEP, 1.2f, 0.4f);
                case SMOKESTACK -> play(BloomSounds.STALK_FLARE.get(), 1.4f, 0.7f);
                case POD_VOLLEY -> play(BloomSounds.STALK_FLARE.get(), 1.6f, 1.3f);
                case SHOULDER_SHOVE -> play(SoundEvents.RAVAGER_STEP, 0.6f, 1.2f);
                case CHARGE -> play(SoundEvents.RAVAGER_ROAR, 0.6f, 1.3f);
                case CLUB_SLAM -> play(SoundEvents.RAVAGER_ATTACK, 0.9f, 0.6f);
                case QUILL_FLICK -> play(SoundEvents.CROSSBOW_LOADING_START, 0.6f, 0.6f);
                case BARREL_BURST -> play(SoundEvents.CROSSBOW_LOADING_MIDDLE, 1f, 0.4f);
                case PINNING_SHOT -> play(SoundEvents.CROSSBOW_LOADING_END, 1f, 0.4f);
                case LOCKJAW -> {
                    if (victim != null && victim.distanceTo(b) < 3) play(SoundEvents.SCAFFOLDING_BREAK, 1f, 0.5f);
                }
                case KNOCK -> {}
                default -> {}
            }
        }

        @Override
        public boolean canContinueToUse() {
            if (move == null || stunned > 0 && phase != FacsimileKit.Phase.RECOVER) return false;
            return move == BloomMove.KNOCK || move == BloomMove.MEND_BLOOM || move == BloomMove.SMOKESTACK || move == BloomMove.POD_VOLLEY
                    || victim != null && victim.isAlive();
        }

        @Override
        public boolean requiresUpdateEveryTick() {
            return true;
        }

        @Override
        public boolean isInterruptable() {
            return false;
        }

        @Override
        public void tick() {
            // A move can end under it mid-tick (a bite that kills, a hit back that frees, the goal stopped from outside);
            // the selector only checks canContinueToUse every other tick, so a tick can come with no move (Jams crash).
            if (move == null) return;
            ticks++;
            if (victim != null && phase == FacsimileKit.Phase.WINDUP && move != BloomMove.SMOKESTACK && move != BloomMove.MEND_BLOOM)
                b.getLookControl().setLookAt(victim, 30, 30);
            switch (phase) {
                case WINDUP -> {
                    windupTick();
                    if (move == null) return;
                    int windup = move == BloomMove.GRAB_BITE && kind().strain() == BloomStrain.DWELLER && victim != null
                            && victim.distanceTo(b) <= BloomMoveRules.CORNER_REACH + 0.5 && fromSide() ? 2 : move.windup;
                    if (ticks >= windup + lag) {
                        enter(FacsimileKit.Phase.ACTIVE);
                        if (!fire() && move != null) {
                            enter(FacsimileKit.Phase.RECOVER);
                        }
                    }
                }
                case ACTIVE -> {
                    boolean going = during();
                    if (move == null) return;
                    if (!going || ticks >= move.active + (move == BloomMove.CHARGE ? 40 : 0)) {
                        finish();
                        enter(FacsimileKit.Phase.RECOVER);
                    }
                }
                case RECOVER -> {
                    if (ticks >= move.recover + (stunned > 0 ? BloomMoveRules.CHARGE_STUN : 0)) move = null;
                }
                default -> move = null;
            }
        }

        /** A grab from beside a doorway, not from in front: no arm-raise. */
        private boolean fromSide() {
            return victim != null && !b.getSensing().hasLineOfSight(victim) || victim instanceof Player p && !p.isCrouching();
        }

        private void windupTick() {
            ServerLevel level = level();
            switch (move) {
                case CHARGE -> {
                    if (ticks % 3 == 0) level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, b.getBlockStateOn()),
                            b.getX(), b.getY() + 0.1, b.getZ(), 4, 0.3, 0.05, 0.3, 0.05);
                    if (ticks % 5 == 0) play(SoundEvents.GRAVEL_STEP, 0.8f, 0.6f);
                }
                case MEND_BLOOM -> {
                    if (ticks % 6 == 0) play(SoundEvents.SLIME_BLOCK_STEP, 1f, 0.5f);
                }
                case CAP_BREATH -> {
                    if (ticks % 4 == 0) level.sendParticles(crumb(), b.getX(), b.getEyeY() + 0.3, b.getZ(), 3, 0.25, 0.1, 0.25, 0.02);
                }
                case SMOKESTACK, POD_VOLLEY -> {
                    if (ticks % 4 == 0) level.sendParticles(ParticleTypes.SMOKE, b.getX(), b.getY() + b.getBbHeight() + 0.2, b.getZ(), 2, 0.2, 0.1, 0.2, 0.01);
                }
                case KNOCK -> {
                    if (ticks == move.windup / 2 || ticks == move.windup - 1) knock();
                }
                case LOCKJAW -> {
                    if (victim != null && victim.distanceTo(b) < 3 && ticks % 5 == 0) play(SoundEvents.SCAFFOLDING_BREAK, 0.8f, 0.5f);
                }
                default -> {}
            }
        }

        private void knock() {
            play(SoundEvents.ANVIL_LAND, 0.4f, 0.5f);
            play(SoundEvents.STONE_HIT, 1.4f, 0.5f);
            BlockState under = b.getBlockStateOn();
            for (int i = 0; i < 16; i++) {
                double a = i * Math.PI / 8;
                level().sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, under), b.getX() + Math.cos(a) * 1.2, b.getY() + 0.05,
                        b.getZ() + Math.sin(a) * 1.2, 2, 0.05, 0.02, 0.05, 0.1);
            }
        }

        /** The move lands. Returns false if there was nothing for it to do. */
        private boolean fire() {
            ServerLevel level = level();
            LivingEntity v = victim;
            noise(move);
            switch (move) {
                case LURCH -> {
                    AttributeInstance a = b.getAttribute(Attributes.MOVEMENT_SPEED);
                    if (a != null && a.getModifier(LURCH_ID) == null)
                        a.addTransientModifier(new AttributeModifier(LURCH_ID, "Bloom lurch", BloomMoveRules.LURCH_SPEED - 1, AttributeModifier.Operation.MULTIPLY_TOTAL));
                    return true;
                }
                case GRAB_BITE, LOCKJAW -> {
                    double reach = (move == BloomMove.LOCKJAW ? 2.2 : 2.4) * body.rangeScale() + b.getBbWidth() / 2 + (v == null ? 0 : v.getBbWidth() / 2);
                    // Never through a wall (Jams 2026-12-16): the hand must have a clear way to them.
                    if (v == null || b.distanceTo(v) > reach || HELD.containsKey(v) || !clear(v)) return false;
                    if (body.moveBody().arms() <= 0 && move == BloomMove.GRAB_BITE) {
                        // No arms: a bite on a lunge.
                        Vec3 at = flat(v.position().subtract(b.position()));
                        b.setDeltaMovement(at.x * 0.6, 0.2, at.z * 0.6);
                        b.doHurtTarget(v);
                        return false;
                    }
                    hold(v);
                    return true;
                }
                case CALL -> {
                    voice("alert");
                    play(BloomSounds.get("crier_cry"), 3f, 0.7f);
                    HordeService.noise(level, b.getX(), b.getY(), b.getZ(), BloomMoveRules.CALL_RADIUS, 1f, true);
                    return true;
                }
                case STRAND_CURTAIN -> {
                    if (doorway == null) return false;
                    return StrandCurtains.hang(level, b, doorway, ashen());
                }
                case CAP_BREATH -> {
                    BloomClouds.bloom(level, BloomClouds.Kind.SPORE, b.position(), BloomMoveRules.CAP_RADIUS, 2.2, BloomMoveRules.CAP_SECONDS, 1f, ashen());
                    play(BloomSounds.STALK_VENT.get(), 1.4f, 0.5f);
                    play(SoundEvents.HORSE_BREATHE, 1f, 0.4f);
                    return true;
                }
                case RETCH -> {
                    if (v == null) return false;
                    shoot(BloomShot.Kind.GLOB, v.position(), 1.0f, 4f, true, (float) attack() * 0.5f);
                    return true;
                }
                case SAC_TOSS -> {
                    if (v == null || sacs <= 0) return false;
                    sacs--;
                    shoot(BloomShot.Kind.SAC, v.position(), 0.9f, 3f, true, (float) attack() * 0.3f);
                    play(SoundEvents.SLIME_BLOCK_BREAK, 1f, 0.5f);
                    level.sendParticles(crumb(), b.getX(), b.getY() + b.getBbHeight() * 0.8, b.getZ(), 10, 0.2, 0.2, 0.2, 0.1);
                    return true;
                }
                case MEND_BLOOM -> {
                    mend();
                    return true;
                }
                case SMOKESTACK -> {
                    double s = BloomMoves.strength(move, body.moveBody());
                    BloomClouds.bloom(level, BloomClouds.Kind.PLUME, b.position().add(0, b.getBbHeight(), 0), 1.2, BloomMoveRules.PLUME_HEIGHT * s,
                            (int) Math.ceil(move.active / 20.0 * s) + 2, 0.4f, ashen());
                    return true;
                }
                case POD_VOLLEY -> {
                    return aim != null;
                }
                case SHOULDER_SHOVE -> {
                    if (v == null || b.distanceTo(v) > 2.8 * body.rangeScale() + v.getBbWidth() / 2) return false;
                    Vec3 d = flat(v.position().subtract(b.position()));
                    if (v.hurt(b.damageSources().mobAttack(b), (float) attack() * 0.6f)) {
                        v.knockback(BloomMoveRules.SHOVE_KNOCK, -d.x, -d.z);
                        if (v instanceof Player p && p.isBlocking()) {
                            p.getCooldowns().addCooldown(Items.SHIELD, BloomMoveRules.SHIELD_DOWN);
                            p.stopUsingItem();
                            level.broadcastEntityEvent(p, (byte) 30);
                        }
                    }
                    play(SoundEvents.PLAYER_ATTACK_KNOCKBACK, 1f, 0.6f);
                    return true;
                }
                case CHARGE -> {
                    if (v == null) return false;
                    chargeDir = flat(v.position().subtract(b.position()));
                    chargeFrom = b.position();
                    return true;
                }
                case CLUB_SLAM -> {
                    slam();
                    return true;
                }
                case QUILL_FLICK -> {
                    if (v == null) return false;
                    shoot(BloomShot.Kind.QUILL, v.getEyePosition().add(0, -0.4, 0), 1.8f, 2f, false, (float) (attack() * BloomMoveRules.QUILL_DAMAGE));
                    play(SoundEvents.ARROW_SHOOT, 0.8f, 0.5f);
                    return true;
                }
                case BARREL_BURST -> {
                    if (v == null || shots <= 0) return false;
                    shots--;
                    for (int i = 0; i < BloomMoveRules.BURST_QUILLS; i++)
                        shoot(BloomShot.Kind.QUILL, v.getEyePosition().add(0, -0.5, 0), 2.0f, (float) BloomMoveRules.BURST_CONE * 0.55f, false,
                                (float) (attack() * BloomMoveRules.QUILL_DAMAGE));
                    play(SoundEvents.CROSSBOW_SHOOT, 1.4f, 0.4f);
                    play(BloomSounds.PUFFBALL_POP.get(), 1f, 0.6f);
                    level.sendParticles(crumb(), b.getX(), b.getY() + 1.2, b.getZ(), 12, 0.2, 0.1, 0.2, 0.15);
                    // Recoil: it rocks back, then pushes a puffball from its bandolier into the barrel.
                    Vec3 back = flat(b.getLookAngle()).scale(-0.35);
                    b.setDeltaMovement(b.getDeltaMovement().add(back.x, 0.05, back.z));
                    return true;
                }
                case PINNING_SHOT -> {
                    if (v == null) return false;
                    if (b.getSensing().hasLineOfSight(v)) {
                        shoot(BloomShot.Kind.PIN, v.position().add(0, 0.2, 0), 2.2f, 1f, false, (float) attack() * 0.4f);
                        play(SoundEvents.CROSSBOW_SHOOT, 1.2f, 0.3f);
                    } else if (v.distanceTo(b) <= BloomMoveRules.PUFFBALL_RANGE) {
                        // Behind cover: a puffball lobbed over it flushes them out.
                        shoot(BloomShot.Kind.PUFFBALL, v.position(), 0.9f, 2f, true, 0);
                        play(SoundEvents.SNOWBALL_THROW, 1f, 0.5f);
                    } else {
                        return false;
                    }
                    return true;
                }
                case KNOCK -> {
                    Knocks.start(level, b.position());
                    return true;
                }
                default -> {
                    return false;
                }
            }
        }

        /** Each tick of the move. False ends it early. */
        private boolean during() {
            ServerLevel level = level();
            switch (move) {
                case LURCH -> {
                    if (victim != null) b.getNavigation().moveTo(victim, 1.0);
                    return true;
                }
                case GRAB_BITE, LOCKJAW -> {
                    LivingEntity h = held;
                    if (h == null || !h.isAlive() || b.distanceTo(h) > 4) return false;
                    // A wall come between them (a door shut, a block placed) breaks the hold.
                    walled = clear(h) ? 0 : walled + 1;
                    if (walled > 4) return false;
                    holdTicks++;
                    Vec3 hold = b.position().add(flat(b.getLookAngle()).scale(0.6 + b.getBbWidth() / 2 + h.getBbWidth() / 2));
                    Vec3 pull = hold.subtract(h.position()).scale(0.35);
                    h.setDeltaMovement(pull.x, Math.min(0, h.getDeltaMovement().y), pull.z);
                    h.hurtMarked = true;
                    b.getLookControl().setLookAt(h, 30, 30);
                    int bite = move == BloomMove.LOCKJAW ? BloomMoveRules.LOCKJAW_HOLD : BloomMoveRules.GRAB_HOLD;
                    if (move == BloomMove.LOCKJAW && holdTicks % 6 == 0) play(SoundEvents.SCAFFOLDING_BREAK, 0.7f, 0.4f);
                    if (holdTicks >= bite) {
                        bite(h);
                        return false;
                    }
                    return true;
                }
                case SMOKESTACK -> {
                    // It stays planted and vents; every two seconds the haze lane grows downwind.
                    b.getNavigation().stop();
                    if (ticks % 10 == 0) play(BloomSounds.STALK_VENT.get(), 1.2f, 0.6f + ticks / 400f);
                    if (ticks % 40 == 20) {
                        double s = BloomMoves.strength(move, body.moveBody());
                        Vec3 w = wind(level);
                        int lane = ticks / 40;
                        double along = 3 + lane * BloomMoveRules.HAZE_LENGTH * s / 5;
                        if (along <= BloomMoveRules.HAZE_LENGTH * s + 3) {
                            BloomClouds.bloom(level, BloomClouds.Kind.HAZE, b.position().add(w.scale(along)), BloomMoveRules.HAZE_RADIUS, 3,
                                    BloomMoveRules.HAZE_SECONDS, 0.6f, ashen());
                        }
                    }
                    return true;
                }
                case POD_VOLLEY -> {
                    if (aim == null) return false;
                    double s = BloomMoves.strength(move, body.moveBody());
                    int pods = (int) Math.round((BloomMoveRules.PODS_MIN + b.getRandom().nextInt(BloomMoveRules.PODS_MAX - BloomMoveRules.PODS_MIN + 1)) * Math.max(0.5, s));
                    if (ticks % 4 == 1 && fired < pods) {
                        fired++;
                        Vec3 spot = aim.add((b.getRandom().nextDouble() - 0.5) * 6, 0, (b.getRandom().nextDouble() - 0.5) * 6);
                        BloomShot pod = new BloomShot(level, b, BloomShot.Kind.POD, (float) attack() * 0.3f, ashen());
                        pod.aim(b.position().add(0, b.getBbHeight() + 0.3, 0), spot, 1.1f, 2f, true);
                        level.addFreshEntity(pod);
                        play(SoundEvents.FIREWORK_ROCKET_LAUNCH, 0.7f, 0.4f);
                    }
                    return fired < pods || ticks < 8;
                }
                case CHARGE -> {
                    return charge();
                }
                default -> {
                    return true;
                }
            }
        }

        private void finish() {
            AttributeInstance a = b.getAttribute(Attributes.MOVEMENT_SPEED);
            if (a != null) a.removeModifier(LURCH_ID);
        }

        @Override
        public void stop() {
            finish();
            letGo(false);
            if (ran != null) cooldowns.put(ran, ran.cooldown);
            ran = null;
            move = null;
            phase = FacsimileKit.Phase.NONE;
            body.showMove(null, FacsimileKit.Phase.NONE);
        }

        /** The move it began, for its cooldown however it ended. */
        @Nullable
        private BloomMove ran;

        // --- grabs -----------------------------------------------------------------------------------------------------

        private void hold(LivingEntity v) {
            held = v;
            holdTicks = 0;
            walled = 0;
            HELD.put(v, b);
            if (v instanceof ServerPlayer sp) {
                double need = move == BloomMove.LOCKJAW ? StruggleRules.LOCKJAW : StruggleRules.GRASP;
                Struggles.start(sp, struggle(), need, () -> {
                    if (held == sp) letGo(true);
                });
            }
            play(SoundEvents.PLAYER_ATTACK_STRONG, 0.8f, 0.5f);
        }

        /** Lets go of whoever it holds (shaken off when {@code freed}: it stumbles back a step). */
        void letGo(boolean freed) {
            LivingEntity h = held;
            if (h == null) return;
            held = null;
            HELD.remove(h);
            if (h instanceof ServerPlayer sp) Struggles.end(sp, struggle());
            if (freed) {
                Vec3 back = flat(b.position().subtract(h.position())).scale(0.4);
                b.setDeltaMovement(back.x, 0.1, back.z);
                play(SoundEvents.ZOMBIE_HURT, 0.6f, 0.5f);
                if (move == BloomMove.GRAB_BITE || move == BloomMove.LOCKJAW) {
                    ticks = Math.max(ticks, move.active);   // the hold is over
                }
            }
        }

        private void bite(LivingEntity h) {
            letGo(false);
            if (move == BloomMove.LOCKJAW) {
                // A heavy bite: a share of your health, and much Bloom.
                h.hurt(b.damageSources().mobAttack(b), (float) (h.getMaxHealth() * BloomMoveRules.LOCKJAW_SHARE));
                if (h instanceof ServerPlayer p) {
                    BloomPlayers.bite(p, 3);
                    BloomPlayers.bite(p, 3);
                }
                play(SoundEvents.PLAYER_HURT_SWEET_BERRY_BUSH, 1.2f, 0.4f);
            } else {
                h.hurt(b.damageSources().mobAttack(b), (float) (attack() * BloomMoveRules.BITE_DAMAGE));
            }
            voice("attack");
            level().sendParticles(crumb(), h.getX(), h.getY(0.7), h.getZ(), 8, 0.2, 0.2, 0.2, 0.05);
        }

        // --- the rest --------------------------------------------------------------------------------------------------

        private void shoot(BloomShot.Kind kind, Vec3 at, float speed, float spread, boolean lob, float damage) {
            BloomShot s = new BloomShot(level(), b, kind, damage, ashen());
            Vec3 from = b.getEyePosition().add(flat(at.subtract(b.position())).scale(0.5)).add(0, -0.3, 0);
            s.aim(from, at, speed, spread, lob);
            level().addFreshEntity(s);
        }

        private void mend() {
            ServerLevel level = level();
            play(BloomSounds.SAC_BURST.get(), 1.2f, 0.5f);
            level.sendParticles(crumb(), b.getX(), b.getY() + 1.4, b.getZ(), 20, 0.5, 0.3, 0.5, 0.1);
            BloomClouds.bloom(level, BloomClouds.Kind.SPORE, b.position(), 2.5, 2.2, 3, 0.5f, ashen());
            for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, b.getBoundingBox().inflate(BloomMoveRules.MEND_RANGE))) {
                if (!BloomKin.kin(e) || !e.isAlive()) continue;
                e.heal((float) (e.getMaxHealth() * BloomMoveRules.MEND_SHARE));
                Mending.start(level, e);
            }
        }

        private void slam() {
            ServerLevel level = level();
            double r = BloomMoveRules.SLAM_RADIUS * (body.grownArms() >= 2 ? 1 : 0.5);
            Vec3 c = b.position().add(flat(b.getLookAngle()).scale(1.2));
            BlockState under = b.getBlockStateOn();
            for (int i = 0; i < 24; i++) {
                double a = i * Math.PI / 12;
                level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, under), c.x + Math.cos(a) * r * 0.8, b.getY() + 0.1,
                        c.z + Math.sin(a) * r * 0.8, 3, 0.2, 0.05, 0.2, 0.15);
            }
            play(SoundEvents.GENERIC_EXPLODE, 0.6f, 1.4f);
            play(SoundEvents.ANVIL_LAND, 0.5f, 0.5f);
            for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, b.getBoundingBox().inflate(r, 1, r))) {
                if (e == b || BloomKin.spares(e) || !e.onGround() || e.position().distanceTo(c) > r) continue;
                if (e.hurt(b.damageSources().mobAttack(b), (float) attack() * 1.2f)) {
                    e.setDeltaMovement(e.getDeltaMovement().add(0, BloomMoveRules.SLAM_UP, 0));
                    e.hurtMarked = true;
                    e.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, BloomMoveRules.SLAM_SLOW, 1, false, true, true));
                }
            }
        }

        /** Runs straight, breaking what is weak, throwing aside what it meets; into a wall, it stuns itself. */
        private boolean charge() {
            if (chargeDir == null || chargeFrom == null) return false;
            ServerLevel level = level();
            Vec3 v = chargeDir.scale(BloomMoveRules.CHARGE_SPEED);
            b.setDeltaMovement(v.x, b.getDeltaMovement().y, v.z);
            b.setYRot((float) Math.toDegrees(Math.atan2(-chargeDir.x, chargeDir.z)));
            b.yBodyRot = b.getYRot();
            if (ticks % 3 == 0) play(SoundEvents.RAVAGER_STEP, 0.9f, 1.1f);
            // What's weak in front breaks (never in settled ground, never where mobs may not grief).
            BlockPos ahead = BlockPos.containing(b.position().add(chargeDir.scale(b.getBbWidth() / 2 + 0.6)));
            boolean wall = false;
            for (int dy = 0; dy < 2; dy++) {
                BlockPos p = ahead.above(dy);
                BlockState s = level.getBlockState(p);
                if (s.getCollisionShape(level, p).isEmpty()) continue;
                if (HordeService.Instance.weak(s) && !com.jams.relicforge.realm.PlacedBlocks.get(level).settled(p)
                        && com.jams.relicforge.cast.Casters.mayEdit(level, b, p, null)) {
                    level.destroyBlock(p, false, b);
                } else {
                    wall = true;
                }
            }
            for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, b.getBoundingBox().inflate(0.6))) {
                if (e == b || BloomKin.spares(e)) continue;
                if (e.hurt(b.damageSources().mobAttack(b), (float) attack())) {
                    Vec3 side = new Vec3(-chargeDir.z, 0, chargeDir.x);
                    if (side.dot(e.position().subtract(b.position())) < 0) side = side.scale(-1);
                    e.setDeltaMovement(side.x * BloomMoveRules.CHARGE_KNOCK, 0.35, side.z * BloomMoveRules.CHARGE_KNOCK);
                    e.hurtMarked = true;
                }
            }
            if (wall || b.horizontalCollision) {
                // Into a wall: stunned, its back open.
                stunned = BloomMoveRules.CHARGE_STUN;
                play(SoundEvents.ANVIL_LAND, 0.7f, 0.6f);
                level.sendParticles(crumb(), b.getX(), b.getEyeY(), b.getZ(), 14, 0.3, 0.3, 0.3, 0.1);
                return false;
            }
            return b.position().distanceTo(chargeFrom) < BloomMoveRules.CHARGE_RANGE;
        }
    }
}

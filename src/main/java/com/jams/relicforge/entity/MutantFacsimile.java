package com.jams.relicforge.entity;

import com.jams.relicforge.RelicContent;
import com.jams.relicforge.bearer.BearerEvents;
import com.jams.relicforge.bearer.BearerService;
import com.jams.relicforge.bearer.RelicBearer;
import com.jams.relicforge.core.facsimile.BodyAssembly;
import com.jams.relicforge.core.facsimile.BodyGenerator;
import com.jams.relicforge.core.facsimile.BodyGenome;
import com.jams.relicforge.core.facsimile.BodyPool;
import com.jams.relicforge.core.facsimile.BodyStats;
import com.jams.relicforge.core.facsimile.FacsimileKit;
import com.jams.relicforge.core.facsimile.Mutant;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.item.RelicNbt;
import com.jams.relicforge.item.RelicShardItem;
import com.jams.relicforge.registry.ModEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.BossEvent;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import org.joml.Vector3f;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * The Mutant Facsimile: a boss (core.facsimile.Mutant). A Facsimile's body grown to about twice
 * the size, much tougher, with moves of its own (slam, leap, throw, roar) and relics up to Fabled.
 *
 * <ul>
 *   <li>It rises out of the ground when it arrives, untouchable for a few seconds, its heartbeat
 *       carrying a long way.</li>
 *   <li>At two thirds and one third of its health it convulses (taking half damage), then mutates:
 *       a new part grows, often with a new move; it sheds lesser Facsimiles; it roars; it hits
 *       harder and moves faster. Its Fabled relic awakens at the first mutation; at the second its
 *       relics all grow stronger.</li>
 *   <li>A boss bar that darkens the sky, a pulse of darkness when it finds you, footfalls you feel.</li>
 *   <li>It never drops its relics: heaps of Uncommon and Rare shards, its remains, and whatever the
 *       {@code relicforge:gameplay/mutant_artifacts} loot table adds (artifacts, once they exist).</li>
 * </ul>
 * It appears very rarely in place of a deep Facsimile spawn, or when summoned with an effigy.
 */
public class MutantFacsimile extends Facsimile {
    private final ServerBossEvent bossEvent = (ServerBossEvent) new ServerBossEvent(
            net.minecraft.network.chat.Component.translatable("entity.relicforge.mutant_facsimile"),
            BossEvent.BossBarColor.PURPLE, BossEvent.BossBarOverlay.NOTCHED_6).setDarkenScreen(true);
    private static final DustParticleOptions FLESH = new DustParticleOptions(new Vector3f(0.5f, 0.05f, 0.07f), 2.0f);

    /** How many times it has mutated (0, 1 or 2). */
    private int stage;
    private int mutateTicks, emergeTicks;
    /** Players it last counted fighting it (see {@link Mutant#partyHealthScale}), and the countdown to the next count. */
    private int party = 1, partyCheck;
    private static final UUID PARTY_HEALTH = UUID.fromString("5b1c6a0e-3f0b-4d55-9a57-2f7c1e0d4a31");
    private final List<UUID> sheds = new ArrayList<>();
    private boolean hadTarget;
    /** Client: ticks it has been seen rising, and how far it has walked since its last footfall. */
    private int emergeSeen;
    private double strideLeft;
    /** rf127: whose Behemoth it is (rank.Behemoth), or null; a mount has no relics, no boss bar and no will. */
    @Nullable
    private UUID mountOf;
    private int mountShown, riderless;
    private boolean mountLeaping, mountLanded;

    public MutantFacsimile(EntityType<? extends MutantFacsimile> type, Level level) {
        super(type, level);
        xpReward = Mutant.XP;
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Facsimile.createAttributes()
                .add(Attributes.MAX_HEALTH, Mutant.BASE_HEALTH)
                .add(Attributes.ATTACK_DAMAGE, com.jams.relicforge.core.facsimile.BodyStats.BASE_ATTACK * Mutant.ATTACK_SCALE)
                .add(Attributes.ARMOR, Mutant.ARMOR_BONUS)
                .add(Attributes.KNOCKBACK_RESISTANCE, Mutant.KNOCKBACK_RESISTANCE)
                .add(Attributes.FOLLOW_RANGE, Mutant.FOLLOW);
    }

    // --- what makes it a mutant -------------------------------------------------------------------

    @Override
    protected BodyStats computeStats(BodyPool pool, BodyGenome g, BodyAssembly.Assembled a) {
        return Mutant.stats(BodyStats.of(pool, g, a), g, a);
    }

    @Override
    protected BodyGenome rollBody(BodyPool pool, long seed) {
        return Mutant.body(pool, seed);
    }

    @Override
    protected void applyStats(BodyStats s) {
        super.applyStats(s);
        base(Attributes.ATTACK_DAMAGE, s.attack() * Mutant.ATTACK_BY_STAGE[Math.min(stage, 2)]);
        base(Attributes.MOVEMENT_SPEED, s.speed() * Mutant.SPEED_BY_STAGE[Math.min(stage, 2)]);
    }

    @Override
    public double rangeScale() {
        BodyGenome g = genome();
        return Mutant.rangeScale(g == null ? 1 : g.scale());
    }

    @Override
    public double castPower() {
        return Mutant.CAST_POWER;
    }

    @Override
    public double castCooldownScale() {
        return Mutant.COOLDOWN_SCALE;
    }

    @Override
    public boolean isMutant() {
        return true;
    }

    @Override
    float loudness() {
        return 2.2f;
    }

    @Override
    protected FacsimileSounds.Cue ambientCue() {
        return FacsimileSounds.Cue.MUTANT_AMBIENT;
    }

    @Override
    protected FacsimileSounds.Cue hurtCue() {
        return FacsimileSounds.Cue.MUTANT_HURT;
    }

    @Override
    protected FacsimileSounds.Cue deathCue() {
        return FacsimileSounds.Cue.MUTANT_DEATH;
    }

    @Override
    public int getAmbientSoundInterval() {
        return 160;
    }

    @Override
    protected void playStepSound(BlockPos pos, BlockState state) {
        BodyGenome g = genome();
        if (g != null && g.gait().equals("glide")) return;
        if (tickCount % 2 == 0) sounds().play(FacsimileSounds.Cue.MUTANT_STEP, 0.5f);
    }

    /** Its leaps come down hard on whatever's under it, not on itself. */
    @Override
    public boolean causeFallDamage(float distance, float multiplier, DamageSource source) {
        return false;
    }

    @Override
    public boolean removeWhenFarAway(double distance) {
        return false;
    }

    @Override
    public boolean canChangeDimensions() {
        return false;
    }

    // --- relics -------------------------------------------------------------------------------------

    /** Two Rares to start with, a few levels up; its Fabled one awakens when it first mutates. */
    @Override
    protected void arm(ServerLevel level, RandomSource random) {
        if (mountOf != null) return;
        RelicBearer b = RelicBearer.get(this).orElse(null);
        BodyStats s = stats();
        if (b == null || s == null) return;
        b.clear();
        b.markRolled();
        SeededRandom rng = new SeededRandom(random.nextLong() ^ getUUID().getMostSignificantBits());
        for (Rarity r : Mutant.START_RELICS) give(b, r, Mutant.START_LEVEL, rng, s);
        if (isAddedToWorld()) BearerEvents.armed(this, b);
    }

    private void give(RelicBearer b, Rarity rarity, int level, SeededRandom rng, BodyStats s) {
        for (int tries = 0; tries < 8; tries++) {
            RelicGenome g = RelicContent.generator().generate(rarity, rng.nextLong(), s.affinity());
            if (!BearerService.usable(this, g)) continue;
            b.add(RelicNbt.toStack(g.withLevel(level)));
            return;
        }
    }

    // --- arriving -----------------------------------------------------------------------------------

    @Nullable
    @Override
    public SpawnGroupData finalizeSpawn(ServerLevelAccessor level, DifficultyInstance difficulty, MobSpawnType reason,
                                        @Nullable SpawnGroupData data, @Nullable CompoundTag tag) {
        SpawnGroupData out = super.finalizeSpawn(level, difficulty, reason, data, tag);
        setPersistenceRequired();
        emergeTicks = Mutant.EMERGE_TICKS;
        flag(4, true);
        return out;
    }

    /**
     * Takes the place of a deep Facsimile spawn, if there's room and no other mutant nearby;
     * everyone within a long way hears it come.
     */
    static boolean replace(Facsimile old, ServerLevel level) {
        AABB near = old.getBoundingBox().inflate(Mutant.SPAWN_SPACING);
        if (!level.getEntitiesOfClass(MutantFacsimile.class, near).isEmpty()) return false;
        MutantFacsimile m = ModEntities.MUTANT_FACSIMILE.get().create(level);
        if (m == null) return false;
        m.moveTo(old.getX(), old.getY(), old.getZ(), old.getYRot(), 0);
        m.finalizeSpawn(level, level.getCurrentDifficultyAt(old.blockPosition()), MobSpawnType.NATURAL, null, null);
        if (!level.noCollision(m)) return false;
        level.addFreshEntity(m);
        old.discard();
        m.warnFarAndWide(level);
        return true;
    }

    /** A sound heard from far off by everyone within 96 blocks, from its direction. */
    void warnFarAndWide(ServerLevel level) {
        for (ServerPlayer p : level.players()) {
            double d = p.distanceTo(this);
            if (d > 96) continue;
            Vec3 toward = position().subtract(p.position()).normalize().scale(Math.min(d, 12));
            Vec3 at = p.position().add(toward);
            level.playSound(null, at.x, at.y, at.z, net.minecraft.sounds.SoundEvents.WARDEN_ROAR, SoundSource.HOSTILE, 1.4f, 0.5f);
            level.playSound(null, at.x, at.y, at.z, net.minecraft.sounds.SoundEvents.WARDEN_HEARTBEAT, SoundSource.HOSTILE, 1.2f, 0.5f);
        }
    }

    // --- the fight ----------------------------------------------------------------------------------

    @Override
    public void aiStep() {
        super.aiStep();
        if (level().isClientSide() || !(level() instanceof ServerLevel sl)) return;
        if (--partyCheck <= 0) {
            partyCheck = Mutant.PARTY_CHECK_TICKS;
            countParty(sl);
        }
        bossEvent.setProgress(getHealth() / Math.max(1f, getMaxHealth()));
        if (emergeTicks > 0) {
            tickEmerging(sl);
            return;
        }
        if (mountOf != null) {
            tickMount(sl);
            return;
        }
        LivingEntity target = getTarget();
        boolean has = target != null && target.isAlive();
        if (has && !hadTarget) darkness(sl, 100);   // it has found you
        hadTarget = has;
        if (mutateTicks > 0) {
            tickMutating(sl);
            return;
        }
        // Wounded past a threshold: it mutates, as soon as whatever it's doing is done.
        boolean busy = move() != null || RelicBearer.get(this).map(RelicBearer::busy).orElse(false);
        if (stage < 2 && Mutant.stageFor(getHealth(), getMaxHealth()) > stage && !busy) {
            mutateTicks = Mutant.MUTATE_TICKS;
            flag(3, true);
            getNavigation().stop();
            sounds().play(FacsimileSounds.Cue.MUTATE);
            darkness(sl, 120);
        }
    }

    /**
     * Counts the players fighting it and, when that changes, scales its max health to match. Its
     * share of health is kept, so players joining or leaving neither heals nor wounds it. The
     * modifier is saved with its attributes (loaded before its health), and the count with it.
     */
    private void countParty(ServerLevel sl) {
        double r2 = Mutant.PARTY_RANGE * Mutant.PARTY_RANGE;
        int n = 0;
        for (ServerPlayer p : sl.players()) {
            if (p.isAlive() && !p.isSpectator() && !p.isCreative() && p.distanceToSqr(this) <= r2) n++;
        }
        n = Math.max(1, Math.min(Mutant.PARTY_MAX, n));
        if (n == party) return;
        party = n;
        AttributeInstance max = getAttribute(Attributes.MAX_HEALTH);
        if (max == null) return;
        float share = getHealth() / Math.max(1f, getMaxHealth());
        max.removeModifier(PARTY_HEALTH);
        double bonus = Mutant.partyHealthScale(n) - 1;
        if (bonus > 0) {
            max.addPermanentModifier(new AttributeModifier(PARTY_HEALTH, "Mutant party", bonus, AttributeModifier.Operation.MULTIPLY_TOTAL));
        }
        setHealth(Math.max(1f, share * getMaxHealth()));
    }

    private void tickEmerging(ServerLevel sl) {
        if (emergeTicks == Mutant.EMERGE_TICKS) sounds().play(FacsimileSounds.Cue.EMERGE);
        emergeTicks--;
        getNavigation().stop();
        BlockState ground = sl.getBlockState(blockPosition().below());
        if (!ground.isAir() && tickCount % 2 == 0) {
            sl.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, ground), getX(), getY() + 0.1, getZ(), 12,
                    getBbWidth() * 0.5, 0.1, getBbWidth() * 0.5, 0.2);
        }
        if (emergeTicks <= 0) {
            flag(4, false);
            if (mountOf == null) MutantMoves.roar(this, MutantMoves.ROAR_RADIUS * rangeScale() * 0.6);
            sounds().play(FacsimileSounds.Cue.ROAR);
        }
    }

    private void tickMutating(ServerLevel sl) {
        mutateTicks--;
        getNavigation().stop();
        if (tickCount % 3 == 0) {
            sl.sendParticles(FLESH, getX(), getY(0.55), getZ(), 6, getBbWidth() * 0.4, getBbHeight() * 0.3, getBbWidth() * 0.4, 0);
            sl.sendParticles(ParticleTypes.SCULK_SOUL, getX(), getY(0.5), getZ(), 1, getBbWidth() * 0.3, getBbHeight() * 0.3, getBbWidth() * 0.3, 0.02);
        }
        if (mutateTicks > 0) return;
        flag(3, false);
        stage++;
        BodyPool pool = RelicContent.bodies();
        BodyGenome g = genome();
        if (g != null && pool.complete()) {
            float share = getHealth() / Math.max(1f, getMaxHealth());
            setBody(Mutant.mutate(pool, g, g.seed() ^ getUUID().getLeastSignificantBits(), stage));
            BodyStats s = stats();
            if (s != null) {
                applyStats(s);
                setHealth(Math.max(1f, share * getMaxHealth()));   // a new part doesn't heal it
            }
        }
        RelicBearer b = RelicBearer.get(this).orElse(null);
        BodyStats s = stats();
        if (b != null && s != null) {
            Rarity awakens = Mutant.awakened(stage);
            SeededRandom rng = new SeededRandom(getUUID().getLeastSignificantBits() * 31 + stage);
            if (awakens != null) give(b, awakens, Mutant.START_LEVEL, rng, s);
            if (stage == 2) levelUp(b, Mutant.LEVEL_UP_AT_SECOND);
            BearerEvents.armed(this, b);
        }
        shed(sl, Mutant.SHED[Math.min(stage, Mutant.SHED.length) - 1]);
        MutantMoves.roar(this, MutantMoves.ROAR_RADIUS * rangeScale());
        sounds().play(FacsimileSounds.Cue.ROAR);
        sl.sendParticles(FLESH, getX(), getY(0.5), getZ(), 60, getBbWidth() * 0.6, getBbHeight() * 0.4, getBbWidth() * 0.6, 0);
    }

    private void levelUp(RelicBearer b, int levels) {
        List<RelicGenome> all = new ArrayList<>();
        for (int i = 0; i < b.count(); i++) all.add(b.genome(i));
        b.clear();
        for (RelicGenome g : all) b.add(RelicNbt.toStack(g.withLevel(g.level() + levels)));
    }

    /** Lesser Facsimiles torn off its body: they hunt with it and die with it. */
    private void shed(ServerLevel sl, int count) {
        BodyPool pool = RelicContent.bodies();
        if (!pool.complete()) return;
        for (int i = 0; i < count; i++) {
            Facsimile child = ModEntities.FACSIMILE.get().create(sl);
            if (child == null) continue;
            BodyGenome g = BodyGenerator.generate(pool, getRandom().nextLong());
            List<String> quirks = new ArrayList<>();
            for (String q : g.quirks()) if (Mutant.QUIRKS.contains(q)) quirks.add(q);
            g = new BodyGenome(g.seed(), g.plan(), g.torso(), g.segments(), g.head(), g.armL(), g.armR(), g.legL(), g.legR(),
                    g.growths(), g.skin(), g.gait(), List.copyOf(quirks), g.scale(), g.tint());
            child.becomeShed(this, g);
            RelicBearer.get(child).ifPresent(RelicBearer::markRolled);
            double a = getRandom().nextDouble() * Math.PI * 2;
            Vec3 at = position().add(Math.cos(a) * (getBbWidth() * 0.5 + 0.8), 0.2, Math.sin(a) * (getBbWidth() * 0.5 + 0.8));
            child.moveTo(at.x, at.y, at.z, getRandom().nextFloat() * 360, 0);
            if (!sl.noCollision(child)) child.moveTo(getX(), getY(), getZ(), yBodyRot, 0);
            child.setDeltaMovement(Math.cos(a) * 0.35, 0.3, Math.sin(a) * 0.35);
            if (getTarget() != null) child.setTarget(getTarget());
            sl.addFreshEntity(child);
            sheds.add(child.getUUID());
        }
    }

    private void darkness(ServerLevel sl, int ticks) {
        for (Player p : sl.getEntitiesOfClass(Player.class, getBoundingBox().inflate(32))) {
            if (p.isCreative() || p.isSpectator()) continue;
            p.addEffect(new MobEffectInstance(MobEffects.DARKNESS, ticks, 0, false, false), this);
        }
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (emerging() && !source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return false;
        if (mutating()) amount *= (float) Mutant.MUTATE_DAMAGE_TAKEN;
        return super.hurt(source, amount);
    }

    @Override
    public void die(DamageSource source) {
        super.die(source);
        if (level() instanceof ServerLevel sl) {
            for (UUID id : sheds) if (sl.getEntity(id) instanceof Facsimile f && f.isAlive()) f.kill();
            sheds.clear();
        }
    }

    // --- loot -------------------------------------------------------------------------------------

    /** Its relics stay with it; it leaves heaps of shards, steered by its body. */
    @Override
    protected void dropCustomDeathLoot(DamageSource source, int looting, boolean recentlyHit) {
        if (mountOf != null) return;
        super.dropCustomDeathLoot(source, looting, recentlyHit);
        if (!recentlyHit) return;
        BodyStats s = stats();
        java.util.Set<String> affinity = s == null ? java.util.Set.of() : s.affinity();
        Mutant.Loot loot = Mutant.loot(new SeededRandom(getRandom().nextLong()), looting);
        spawnAtLocation(RelicShardItem.create(Rarity.UNCOMMON, affinity, loot.uncommonShards()));
        spawnAtLocation(RelicShardItem.create(Rarity.RARE, affinity, loot.rareShards()));
    }

    // --- a Behemoth (rf127, rank.Behemoth) ----------------------------------------------------------

    /** Ticks a Behemoth takes to rise out of the ground under its rider (a wild one takes {@link Mutant#EMERGE_TICKS}). */
    public static final int MOUNT_RISE = 24;

    /**
     * A Behemoth for {@code rider}: it rises out of the ground where they stand and they climb on when it's up.
     * No relics, no boss bar, no loot, no will of its own: it goes where its rider steers (see {@link #tickMount}).
     */
    @Nullable
    public static MutantFacsimile behemoth(ServerLevel level, ServerPlayer rider) {
        MutantFacsimile m = ModEntities.MUTANT_FACSIMILE.get().create(level);
        if (m == null) return null;
        m.mountOf = rider.getUUID();
        m.xpReward = 0;
        m.moveTo(rider.getX(), rider.getY(), rider.getZ(), rider.getYRot(), 0);
        m.finalizeSpawn(level, level.getCurrentDifficultyAt(rider.blockPosition()), MobSpawnType.MOB_SUMMONED, null, null);
        m.emergeTicks = MOUNT_RISE;
        m.goalSelector.disableControlFlag(net.minecraft.world.entity.ai.goal.Goal.Flag.MOVE);
        m.goalSelector.disableControlFlag(net.minecraft.world.entity.ai.goal.Goal.Flag.LOOK);
        m.goalSelector.disableControlFlag(net.minecraft.world.entity.ai.goal.Goal.Flag.JUMP);
        m.targetSelector.disableControlFlag(net.minecraft.world.entity.ai.goal.Goal.Flag.TARGET);
        level.addFreshEntity(m);
        return m;
    }

    public boolean isMount() {
        return mountOf != null;
    }

    @Nullable
    public UUID mountOf() {
        return mountOf;
    }

    @Override
    protected boolean shouldDropLoot() {
        return mountOf == null && super.shouldDropLoot();
    }

    @Override
    public boolean isAlliedTo(net.minecraft.world.entity.Entity other) {
        return mountOf != null && other.getUUID().equals(mountOf) || super.isAlliedTo(other);
    }

    /** Its rider climbs on once it's up; then it goes where they steer, the way they face. */
    private void tickMount(ServerLevel sl) {
        setTarget(null);
        if (mountShown > 0 && --mountShown == 0) setMove(null, FacsimileKit.Phase.NONE);
        if (mountLeaping && onGround() && getDeltaMovement().y <= 0.01) {
            mountLeaping = false;
            mountLanded = true;
            setMove(FacsimileKit.Move.LEAP, FacsimileKit.Phase.RECOVER);
            mountShown = 8;
        }
        Player rider = getFirstPassenger() instanceof Player p ? p : null;
        if (rider == null) {
            Player owner = sl.getPlayerByUUID(mountOf);
            if (riderless == 0 && owner != null && owner.isAlive() && owner.distanceTo(this) < 6) {
                owner.startRiding(this, true);
                riderless = 1;
                return;
            }
            if (++riderless > 40) discard();   // left alone (or loaded back in with no one to ride it)
            return;
        }
        riderless = 1;
        float yaw = rider.getYRot();
        setYRot(yaw);
        yBodyRot = yaw;
        yHeadRot = yaw;
        double fwd = rider.zza, side = rider.xxa;
        if (Math.abs(fwd) + Math.abs(side) < 0.05) {
            getNavigation().stop();
            getMoveControl().setWantedPosition(getX(), getY(), getZ(), 0);
            setZza(0);
            setXxa(0);
            return;
        }
        Vec3 forward = Vec3.directionFromRotation(0, yaw);
        Vec3 left = forward.yRot((float) (Math.PI / 2));
        Vec3 dir = forward.scale(fwd).add(left.scale(side)).normalize();
        getMoveControl().setWantedPosition(getX() + dir.x * 4, getY(), getZ() + dir.z * 4, fwd < 0 ? 0.6 : 1.1);
        if (horizontalCollision && onGround()) getJumpControl().jump();
    }

    /** It slams the ground at {@code at}: the look and the sound (rank.Behemoth does the hitting). */
    public void mountSlam(Vec3 at, double radius) {
        setMove(FacsimileKit.Move.SLAM, FacsimileKit.Phase.ACTIVE);
        mountShown = 10;
        swing(net.minecraft.world.InteractionHand.MAIN_HAND);
        sounds().play(FacsimileSounds.Cue.SLAM);
        if (level() instanceof ServerLevel sl) MutantMoves.dust(sl, at, radius);
    }

    /** It leaps for {@code target}; {@link #mountLanded} says when it comes down. */
    public void mountLeap(Vec3 target) {
        setMove(FacsimileKit.Move.LEAP, FacsimileKit.Phase.ACTIVE);
        mountShown = 0;
        mountLeaping = true;
        sounds().play(FacsimileSounds.Cue.LEAP);
        MutantMoves.leap(this, target);
    }

    public boolean mountLeaping() {
        return mountLeaping;
    }

    /** True once, the tick a leap comes down. */
    public boolean mountLanded() {
        boolean was = mountLanded;
        mountLanded = false;
        return was;
    }

    // --- the boss bar -------------------------------------------------------------------------------

    @Override
    public void startSeenByPlayer(ServerPlayer player) {
        super.startSeenByPlayer(player);
        if (mountOf == null) bossEvent.addPlayer(player);
    }

    @Override
    public void stopSeenByPlayer(ServerPlayer player) {
        super.stopSeenByPlayer(player);
        bossEvent.removePlayer(player);
    }

    @Override
    public void setCustomName(@Nullable net.minecraft.network.chat.Component name) {
        super.setCustomName(name);
        bossEvent.setName(getDisplayName());
    }

    // --- saving -------------------------------------------------------------------------------------

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putInt("Stage", stage);
        tag.putInt("Emerge", emergeTicks);
        tag.putInt("Party", party);
        if (mountOf != null) tag.putUUID("MountOf", mountOf);
        ListTag list = new ListTag();
        for (UUID id : sheds) list.add(NbtUtils.createUUID(id));
        tag.put("Sheds", list);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        stage = tag.getInt("Stage");
        emergeTicks = tag.getInt("Emerge");
        party = Math.max(1, tag.getInt("Party"));
        if (tag.hasUUID("MountOf")) mountOf = tag.getUUID("MountOf");
        flag(4, emergeTicks > 0);
        sheds.clear();
        for (Tag t : tag.getList("Sheds", Tag.TAG_INT_ARRAY)) sheds.add(NbtUtils.loadUUID(t));
        if (hasCustomName()) bossEvent.setName(getDisplayName());
        // A mutation cut off by saving is finished on load.
        if (Mutant.stageFor(getHealth(), getMaxHealth()) > stage) mutateTicks = 1;
    }

    // --- presence (client) --------------------------------------------------------------------------

    @Override
    public void tick() {
        super.tick();
        if (!level().isClientSide()) return;
        emergeSeen = emerging() ? emergeSeen + 1 : 0;
        // Footfalls you feel: a jolt every stride while it walks.
        double moved = Math.sqrt((getX() - xo) * (getX() - xo) + (getZ() - zo) * (getZ() - zo));
        if (onGround() && moved > 0.01 && !stilled()) {
            strideLeft -= moved;
            if (strideLeft <= 0) {
                strideLeft = 1.1 * rangeScale();
                DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.jams.relicforge.client.ClientHooks.mutantImpact(this, 0.18f, 14));
            }
        }
    }

    @Override
    public float sunk(float partial) {
        if (!emerging()) return 0;
        return Math.max(0, 1 - (emergeSeen + partial) / Mutant.EMERGE_TICKS);
    }

    @Override
    protected void onMoveSeen(@Nullable FacsimileKit.Move move, FacsimileKit.Phase phase) {
        float power = move == FacsimileKit.Move.SLAM && phase == FacsimileKit.Phase.ACTIVE ? 0.7f
                : move == FacsimileKit.Move.LEAP && phase == FacsimileKit.Phase.RECOVER ? 0.8f
                : move == FacsimileKit.Move.ROAR && phase == FacsimileKit.Phase.ACTIVE ? 0.55f : 0;
        if (power > 0) {
            DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.jams.relicforge.client.ClientHooks.mutantImpact(this, power, 24));
        }
    }
}

package com.jams.relicforge.grove;

import com.jams.relicforge.cast.ElementStyle;
import com.jams.relicforge.cast.Targeting;
import com.jams.relicforge.core.grove.GroveSpec;
import com.jams.relicforge.core.grove.Seed;
import com.jams.relicforge.core.grove.Species;
import com.jams.relicforge.effect.RelicSounds;
import com.jams.relicforge.fight.BossFights;
import com.jams.relicforge.juice.Juice;
import com.jams.relicforge.registry.ModDamageTypes;
import com.jams.relicforge.support.Allies;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * A Grove plant (core.rite.GroveRite): a seed from a relic's library growing where it was planted, over real time,
 * into what its {@link Species} makes it, then doing that species' work (and its graft's, more weakly) for its keeper
 * and their allies. Walls stand in the way; everything else can be walked through. A plant grows faster in a tended
 * grove (its own kind close by, its keeper near, a World Tree standing) and catches up on the time it spent unloaded,
 * untended. Allies can't hurt it; foes, blasts and the keeper's sneak-cast can.
 *
 * <p>One relic's plants are counted in {@link GroveSavedData}: a plant that loads and finds itself struck off there
 * withers. A stray (a seedling hit off a relic with no Grove) is never counted and withers on its own clock.
 * Drawn by {@code client.grove.GrovePlantRenderer} from vanilla block models.
 */
public class GrovePlant extends Entity {
    private static final EntityDataAccessor<String> SPECIES = SynchedEntityData.defineId(GrovePlant.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<String> GRAFT = SynchedEntityData.defineId(GrovePlant.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<Float> GROWTH = SynchedEntityData.defineId(GrovePlant.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Boolean> TREE = SynchedEntityData.defineId(GrovePlant.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Float> AIM = SynchedEntityData.defineId(GrovePlant.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Integer> COLOR = SynchedEntityData.defineId(GrovePlant.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<java.util.Optional<UUID>> OWNER = SynchedEntityData.defineId(GrovePlant.class, EntityDataSerializers.OPTIONAL_UUID);

    /** Ticks between rereads of its grove (neighbours, keeper, tree) and roll calls. */
    static final int SURVEY = 40;

    @Nullable private UUID owner;
    private long relic;
    private Seed seed = Seed.wild(Species.THORN.id());
    private double growth, health = 20, maxHealth = 20, damage = 4, power = 1, grow = 180;
    private String element = "verdant";
    private long lastTick = -1, expires = -1;
    private int rest = 20, graftRest = 30;
    private int neighbours;
    private boolean keeperNear, treeStanding;
    @Nullable private ServerPlayer keeper;

    public GrovePlant(EntityType<? extends GrovePlant> type, Level level) {
        super(type, level);
        setNoGravity(true);
    }

    /**
     * Sets a new plant up before it's added to the world.
     *
     * @param damage  what one of its relic's hits deals (its species' shares are of this)
     * @param expires game time it withers on its own (a stray), or -1
     */
    void setup(UUID owner, long relic, Seed seed, GroveSpec spec, double damage, String element, boolean tree, long expires) {
        this.owner = owner;
        entityData.set(OWNER, java.util.Optional.ofNullable(owner));
        this.relic = relic;
        this.seed = seed;
        this.maxHealth = tree ? GroveSpec.TREE_HEALTH : spec.health(seed);
        this.health = maxHealth;
        this.damage = damage;
        this.power = spec.power();
        this.grow = tree ? spec.grow() * 2 : spec.grow();
        this.element = element == null ? "" : element;
        this.expires = expires;
        entityData.set(SPECIES, seed.species());
        entityData.set(GRAFT, seed.graft());
        entityData.set(TREE, tree);
        entityData.set(COLOR, ElementStyle.of(this.element).color());
        setGrowth(0.02);
    }

    @Override
    protected void defineSynchedData() {
        entityData.define(SPECIES, Species.THORN.id());
        entityData.define(GRAFT, "");
        entityData.define(GROWTH, 0f);
        entityData.define(TREE, false);
        entityData.define(AIM, 0f);
        entityData.define(COLOR, 0x7FD36B);
        entityData.define(OWNER, java.util.Optional.empty());
    }

    // --- what the client draws ---------------------------------------------------------------------

    public String species() {
        return entityData.get(SPECIES);
    }

    public String graft() {
        return entityData.get(GRAFT);
    }

    public float growth() {
        return entityData.get(GROWTH);
    }

    public boolean tree() {
        return entityData.get(TREE);
    }

    /** The way a spitting pod faces (the last foe it spat at). */
    public float aim() {
        return entityData.get(AIM);
    }

    public int color() {
        return entityData.get(COLOR);
    }

    @Nullable
    public UUID owner() {
        return owner;
    }

    public long relic() {
        return relic;
    }

    /** Grown far enough to work (server side). */
    public boolean working() {
        return growth >= GroveSpec.ACT_FROM;
    }

    /** Its most health (server side). */
    public double maxHealth() {
        return maxHealth;
    }

    /** Torn out by a boss reading the fight (fight.BossFight, rf502). */
    public void weeded() {
        if (level() instanceof ServerLevel sl)
            sl.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.ROOTED_DIRT.defaultBlockState()), getX(), getY() + 0.1, getZ(),
                    16, 0.3, 0.05, 0.3, 0.15);
        wither(true);
    }

    /** How big it is drawn and stands: a seedling a quarter of its size, grown its whole size. */
    public static float scale(float growth) {
        return 0.25f + 0.75f * Mth.clamp(growth, 0, 1);
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (GROWTH.equals(key) || TREE.equals(key) || SPECIES.equals(key)) refreshDimensions();
    }

    @Override
    public EntityDimensions getDimensions(Pose pose) {
        float s = scale(growth());
        if (tree()) return EntityDimensions.scalable(1.6f, 6.0f).scale(s);
        if (Species.of(species()).solid()) return EntityDimensions.scalable(1.0f, 2.0f).scale(1, s);
        return EntityDimensions.scalable(0.8f, 1.6f).scale(s);
    }

    @Override
    public boolean canBeCollidedWith() {
        return !tree() && Species.of(species()).solid() && growth() >= GroveSpec.ACT_FROM;
    }

    @Override
    public boolean isPickable() {
        if (isRemoved()) return false;
        // Your own swings go through your plants to what's behind them (Jams, rf463); sneak to look one over.
        if (level().isClientSide) {
            Player me = net.minecraftforge.fml.DistExecutor.unsafeCallWhenOn(net.minecraftforge.api.distmarker.Dist.CLIENT,
                    () -> com.jams.relicforge.client.ClientHooks::localPlayer);
            return me == null || me.isShiftKeyDown() || !keptBy(me);
        }
        return true;
    }

    /** Whether {@code p} keeps this plant (known on both sides). */
    public boolean keptBy(Entity p) {
        return entityData.get(OWNER).map(p.getUUID()::equals).orElse(false);
    }

    @Override
    public boolean isPushable() {
        return false;
    }

    @Override
    public boolean fireImmune() {
        return true;
    }

    /** Rooted: no portal, piston or current moves it off the spot its roll call keeps. */
    @Override
    public boolean canChangeDimensions() {
        return false;
    }

    @Override
    public PushReaction getPistonPushReaction() {
        return PushReaction.IGNORE;
    }

    @Override
    public boolean isPushedByFluid() {
        return false;
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double d) {
        return d < (tree() ? 256 * 256 : 96 * 96);
    }

    // --- harm ---------------------------------------------------------------------------------------

    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (level().isClientSide || isRemoved() || isInvulnerableTo(source) || amount <= 0) return false;
        if (source.is(DamageTypeTags.IS_FIRE) || source.is(DamageTypeTags.IS_FALL) || source.is(DamageTypeTags.IS_DROWNING)) return false;
        Entity by = source.getEntity();
        if (by != null && by.getUUID().equals(owner)) return false;
        ServerPlayer k = keeper();
        if (k != null && by instanceof LivingEntity le && Allies.of(k, le)) return false;
        // No raiding a grove while its keeper is away (Allies can't be asked without them).
        if (k == null && by instanceof Player) return false;
        health -= amount;
        ServerLevel sl = (ServerLevel) level();
        sl.sendParticles(leaves(), getX(), getY() + getBbHeight() * 0.6, getZ(), 6, getBbWidth() * 0.4, getBbHeight() * 0.3, getBbWidth() * 0.4, 0.05);
        sound(SoundEvents.AZALEA_LEAVES_HIT, 0.9f, 0.8f);
        if (health <= 0) wither(true);
        return true;
    }

    /** Withers it away (felled, uprooted or struck off): leaves fall, it's off the roll call and gone. */
    void wither(boolean felled) {
        if (level() instanceof ServerLevel sl) {
            sl.sendParticles(leaves(), getX(), getY() + getBbHeight() * 0.5, getZ(), tree() ? 80 : 24,
                    getBbWidth() * 0.5, getBbHeight() * 0.4, getBbWidth() * 0.5, 0.1);
            sound(felled ? SoundEvents.AZALEA_LEAVES_BREAK : SoundEvents.ROOTED_DIRT_BREAK, 1.0f, tree() ? 0.6f : 1.0f);
        }
        discard();
    }

    @Override
    public void remove(RemovalReason reason) {
        if (!level().isClientSide && reason.shouldDestroy() && level().getServer() != null) GroveSavedData.get(level().getServer()).remove(getUUID());
        super.remove(reason);
    }

    // --- life ---------------------------------------------------------------------------------------

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide) {
            ambient();
            return;
        }
        ServerLevel sl = (ServerLevel) level();
        long now = sl.getGameTime();
        if (owner == null) {
            discard();
            return;
        }
        if (expires >= 0 && now >= expires) {
            wither(false);
            return;
        }
        if (expires < 0 && tickCount % SURVEY == 1 && !GroveSavedData.get(sl.getServer()).has(getUUID())) {
            wither(false);
            return;
        }
        keeper = sl.getServer().getPlayerList().getPlayer(owner);
        if (tickCount % SURVEY == 1) {
            survey(sl);
            // The ground it grew in was dug out: it falls with it rather than hang in the air.
            if (!tree() && sl.getBlockState(blockPosition().below()).getCollisionShape(sl, blockPosition().below()).isEmpty()) {
                wither(false);
                return;
            }
        }
        // Time spent unloaded grows it as an untended plant.
        long elapsed = lastTick < 0 ? 1 : Math.max(1, now - lastTick);
        lastTick = now;
        if (growth < 1) {
            GroveSpec g = spec();
            double gained = g.growth(seed, GroveSpec.tended(neighbours, keeperNear, treeStanding), 1)
                    + (elapsed > 1 ? g.growth(seed, 1, elapsed - 1) : 0);
            double before = growth;
            setGrowth(Math.min(1, growth + gained));
            grewFrom(sl, before);
        } else if (tickCount % 100 == 0 && health < maxHealth) {
            health = Math.min(maxHealth, health + 1);
        }
        act(sl);
    }

    private GroveSpec spec() {
        return new GroveSpec(1, grow, power, maxHealth, 2, false, false, 0);
    }

    private void setGrowth(double g) {
        growth = Mth.clamp(g, 0, 1);
        // Synced in steps, so the client redraws (and resizes) a growing plant every so often, not every tick.
        float stepped = (float) (Math.floor(growth * 50) / 50.0);
        if (growth >= 1) stepped = 1;
        if (stepped != entityData.get(GROWTH)) entityData.set(GROWTH, stepped);
    }

    /** Grows {@code share} at once (the overgrowth motif). */
    void tend(double share) {
        if (growth >= 1 || !(level() instanceof ServerLevel sl)) return;
        double before = growth;
        setGrowth(growth + share);
        sl.sendParticles(ParticleTypes.HAPPY_VILLAGER, getX(), getY() + getBbHeight() * 0.5, getZ(), 4, 0.3, 0.3, 0.3, 0);
        grewFrom(sl, before);
    }

    /** The overgrowth motif's hit: a working pod (or a plant grafted with one) spits at {@code t} at once. */
    void volley(LivingEntity t) {
        if (tree() || !(level() instanceof ServerLevel sl) || !foe(t)) return;
        double str = GroveSpec.strength(growth);
        if (str <= 0) return;
        double hard = str * power * seed.vigour();
        Vec3 mid = new Vec3(getX(), getY() + getBbHeight() * 0.5, getZ());
        if (t.distanceToSqr(mid) > Species.SPITTER.radius() * seed.reach() * Species.SPITTER.radius() * seed.reach()) return;
        if (seed.kind().role().equals(Species.SHOOT)) spit(sl, mid, t, seed.kind().share() * hard);
        else if (seed.grafted() && Species.of(seed.graft()).role().equals(Species.SHOOT))
            spit(sl, mid, t, Species.of(seed.graft()).share() * hard * Seed.GRAFT_STRENGTH);
    }

    /** The moments worth a look: it sprouts (starts working) and it's grown. */
    private void grewFrom(ServerLevel sl, double before) {
        if (before < GroveSpec.ACT_FROM && growth >= GroveSpec.ACT_FROM && growth < 1) sprouted(sl);
        if (before < 1 && growth >= 1) grown(sl);
    }

    private void sprouted(ServerLevel sl) {
        sl.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.ROOTED_DIRT.defaultBlockState()), getX(), getY() + 0.1, getZ(),
                12, 0.3, 0.05, 0.3, 0.1);
        sl.sendParticles(ParticleTypes.HAPPY_VILLAGER, getX(), getY() + getBbHeight() * 0.5, getZ(), 8, 0.4, 0.4, 0.4, 0);
        sound(SoundEvents.BIG_DRIPLEAF_PLACE, 0.9f, 1.2f);
    }

    private void grown(ServerLevel sl) {
        sl.sendParticles(ParticleTypes.HAPPY_VILLAGER, getX(), getY() + getBbHeight() * 0.6, getZ(), 14, 0.5, 0.6, 0.5, 0);
        sound(tree() ? SoundEvents.AMETHYST_BLOCK_RESONATE : SoundEvents.AZALEA_LEAVES_PLACE, 1.0f, tree() ? 0.5f : 1.1f);
    }

    private void survey(ServerLevel sl) {
        int n = 0;
        for (GrovePlant p : sl.getEntitiesOfClass(GrovePlant.class, getBoundingBox().inflate(GroveSpec.NEIGHBOUR_REACH),
                p -> p != this && !p.isRemoved() && owner.equals(p.owner) && p.relic == relic)) n++;
        neighbours = n;
        keeperNear = keeper != null && keeper.level() == sl && keeper.distanceToSqr(this) <= GroveSpec.KEEPER_REACH * GroveSpec.KEEPER_REACH;
        GroveSavedData.Plant t = GroveSavedData.get(sl.getServer()).tree(owner, relic);
        treeStanding = t != null && !t.id().equals(getUUID()) && t.dimension().equals(sl.dimension());
    }

    // --- work ---------------------------------------------------------------------------------------

    private void act(ServerLevel sl) {
        double str = GroveSpec.strength(growth);
        if (str <= 0) return;
        if (tree()) {
            if (tickCount % 40 == 0) treeWork(sl, str);
            return;
        }
        double hard = str * power * seed.vigour();
        Species main = seed.kind();
        if (--rest <= 0) rest = work(sl, main, hard, seed.reach());
        if (seed.grafted()) {
            Species g = Species.of(seed.graft());
            if (--graftRest <= 0) graftRest = work(sl, g, hard * Seed.GRAFT_STRENGTH, seed.reach());
            if (g.role().equals(Species.WARD) && tickCount % 2 == 0) stopShots(sl, g.radius() * seed.reach() * 0.8);
        }
        if (main.role().equals(Species.WARD) && tickCount % 2 == 0) stopShots(sl, main.radius() * seed.reach() * 0.8);
    }

    /** One act of {@code s}'s work at {@code hard} strength. @return ticks until it next tries. */
    private int work(ServerLevel sl, Species s, double hard, double reach) {
        double r = s.radius() * reach;
        Vec3 mid = new Vec3(getX(), getY() + getBbHeight() * 0.5, getZ());
        switch (s.role()) {
            case Species.WALL -> {
                for (LivingEntity e : foes(sl, getBoundingBox().inflate(0.35 * reach), mid, 99)) {
                    harm(e, s.share() * hard);
                    effect(sl, e, s.effect(), hard, mid);
                    // rf502: a boss tramples a thornwall rather than bounce off it (fight.BossFight).
                    if (BossFights.reads(e)) continue;
                    Vec3 away = e.position().subtract(position()).multiply(1, 0, 1);
                    if (away.lengthSqr() > 1e-4) e.push(away.normalize().x * 0.3, 0.05, away.normalize().z * 0.3);
                    e.hurtMarked = true;
                }
                return s.interval();
            }
            case Species.HEAL -> {
                boolean any = false;
                for (LivingEntity e : allies(sl, mid, r)) {
                    if (e.getHealth() >= e.getMaxHealth() || !mendNow(e, sl.getGameTime())) continue;
                    e.heal((float) (e.getMaxHealth() * s.share() * hard));
                    sl.sendParticles(ParticleTypes.HAPPY_VILLAGER, e.getX(), e.getY() + e.getBbHeight() * 0.6, e.getZ(), 4, 0.3, 0.4, 0.3, 0);
                    any = true;
                }
                if (any) {
                    sl.sendParticles(ParticleTypes.SPORE_BLOSSOM_AIR, mid.x, mid.y + 0.5, mid.z, 10, r * 0.4, 0.4, r * 0.4, 0);
                    sound(SoundEvents.AMETHYST_BLOCK_CHIME, 0.6f, 1.4f);
                }
                return s.interval();
            }
            case Species.SHOOT -> {
                LivingEntity t = nearestFoe(sl, mid, r);
                if (t == null) return 5;
                spit(sl, mid, t, s.share() * hard);
                return s.interval();
            }
            case Species.WARD -> {
                for (LivingEntity e : allies(sl, mid, r)) {
                    e.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 50, 0, true, false, true));
                }
                sl.sendParticles(ParticleTypes.FALLING_SPORE_BLOSSOM, mid.x, getY() + getBbHeight(), mid.z, 3, r * 0.4, 0.1, r * 0.4, 0);
                return s.interval();
            }
            case Species.AURA -> {
                List<LivingEntity> foes = foes(sl, getBoundingBox().inflate(r), mid, r);
                for (LivingEntity e : foes) effect(sl, e, s.effect(), hard, mid);
                if (!foes.isEmpty()) {
                    sl.sendParticles(aura(s), mid.x, mid.y, mid.z, 8, r * 0.35, 0.4, r * 0.35, 0.02);
                    if (s.share() > 0) for (LivingEntity e : foes) drain(sl, e, s.share() * hard, mid, r);
                }
                return s.interval();
            }
            case Species.BURST -> {
                List<LivingEntity> foes = foes(sl, getBoundingBox().inflate(r), mid, r);
                if (foes.isEmpty()) return 5;
                for (LivingEntity e : foes) {
                    if (s.share() > 0 && !s.effect().equals("drain")) harm(e, s.share() * hard);
                    effect(sl, e, s.effect(), hard, mid);
                }
                sl.sendParticles(aura(s), mid.x, mid.y, mid.z, 30, r * 0.4, 0.5, r * 0.4, 0.15);
                sound(burstSound(s), 1.0f, 1.0f);
                return s.interval();
            }
            default -> {
                return s.interval();
            }
        }
    }

    /** The World Tree's work: it wards and mends everyone of its keeper's near it, and mends their plants. */
    private void treeWork(ServerLevel sl, double str) {
        Vec3 mid = new Vec3(getX(), getY() + 1, getZ());
        for (LivingEntity e : allies(sl, mid, GroveSpec.TREE_REACH)) {
            e.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 60, 0, true, false, true));
            if (e.getHealth() < e.getMaxHealth()) e.heal((float) (e.getMaxHealth() * 0.03 * str));
        }
        for (GrovePlant p : sl.getEntitiesOfClass(GrovePlant.class, getBoundingBox().inflate(24),
                p -> p != this && owner.equals(p.owner) && p.relic == relic && p.health < p.maxHealth)) {
            p.health = Math.min(p.maxHealth, p.health + 2);
        }
        sl.sendParticles(ParticleTypes.CHERRY_LEAVES, getX(), getY() + getBbHeight() * 0.8, getZ(), 6, 2.5, 0.8, 2.5, 0);
    }

    private void spit(ServerLevel sl, Vec3 from, LivingEntity t, double share) {
        Vec3 to = t.getBoundingBox().getCenter();
        Vec3 d = to.subtract(from);
        entityData.set(AIM, (float) (Mth.atan2(d.z, d.x) * Mth.RAD_TO_DEG) - 90f);
        int steps = (int) Math.max(3, d.length() * 2);
        for (int i = 1; i <= steps; i++) {
            Vec3 p = from.add(d.scale(i / (double) steps));
            sl.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.MOSS_BLOCK.defaultBlockState()), p.x, p.y, p.z, 1, 0.02, 0.02, 0.02, 0);
        }
        sound(SoundEvents.LLAMA_SPIT, 0.9f, 1.3f);
        harm(t, share);
        t.knockback(0.25, -d.x, -d.z);
    }

    private void drain(ServerLevel sl, LivingEntity e, double share, Vec3 mid, double r) {
        float before = e.getHealth();
        harm(e, share);
        float took = Math.max(0, before - e.getHealth());
        if (took <= 0) return;
        for (LivingEntity a : allies(sl, mid, r * 2)) {
            a.heal(took * 0.5f);
            sl.sendParticles(ParticleTypes.DAMAGE_INDICATOR, a.getX(), a.getY() + a.getBbHeight() * 0.6, a.getZ(), 2, 0.2, 0.2, 0.2, 0);
        }
    }

    private void effect(ServerLevel sl, LivingEntity e, String effect, double hard, Vec3 mid) {
        switch (effect) {
            case "slow" -> {
                e.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 50, hard >= 1 ? 1 : 0), this);
                e.setTicksFrozen(Math.min(e.getTicksRequiredToFreeze() + 10, e.getTicksFrozen() + 30));
            }
            case "poison" -> e.addEffect(new MobEffectInstance(MobEffects.POISON, 60, 0), this);
            case "burn" -> e.setSecondsOnFire(3);
            case "root" -> {
                e.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 50, 4), this);
                // rf502: a boss that shook the hold off (its control-chain shrug) isn't held still either.
                if (BossFights.reads(e) && !e.hasEffect(MobEffects.MOVEMENT_SLOWDOWN)) return;
                e.setDeltaMovement(0, Math.min(0, e.getDeltaMovement().y), 0);
                e.hurtMarked = true;
            }
            case "pull" -> {
                if (BossFights.reads(e)) return;
                Vec3 in = mid.subtract(e.position()).multiply(1, 0, 1);
                if (in.lengthSqr() > 1.5) {
                    Vec3 v = in.normalize().scale(0.18 * Math.min(1.5, hard));
                    e.push(v.x, 0, v.z);
                    e.hurtMarked = true;
                }
            }
            case "blink" -> {
                if (e.getType().is(net.minecraftforge.common.Tags.EntityTypes.BOSSES) || BossFights.reads(e)) return;
                for (int i = 0; i < 8; i++) {
                    double x = e.getX() + (random.nextDouble() - 0.5) * 12, z = e.getZ() + (random.nextDouble() - 0.5) * 12;
                    double y = Mth.clamp(e.getY() + random.nextInt(6) - 3, sl.getMinBuildHeight(), sl.getMinBuildHeight() + sl.getLogicalHeight() - 1);
                    if (e.randomTeleport(x, y, z, true)) {
                        sound(SoundEvents.CHORUS_FRUIT_TELEPORT, 0.8f, 1.2f);
                        break;
                    }
                }
            }
            case "reveal" -> e.addEffect(new MobEffectInstance(MobEffects.GLOWING, 60, 0, true, false), this);
            case "blind" -> {
                e.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, 60, 0), this);
                e.addEffect(new MobEffectInstance(MobEffects.CONFUSION, 80, 0), this);
            }
            default -> { }
        }
    }

    /** When each creature was last mended by a mendtree, game time (rf502). */
    private static final java.util.Map<LivingEntity, Long> MENDED = new java.util.WeakHashMap<>();

    /**
     * Whether a mendtree may mend {@code e} now. In a boss's fight (fight.BossFights#fighting) only one mendtree mends
     * a creature each round of mending (rf502: stacked mendtrees made a keeper unkillable); outside one they all do.
     */
    static boolean mendNow(LivingEntity e, long now) {
        if (!BossFights.fighting(e)) return true;
        Long last = MENDED.get(e);
        if (last != null && now - last < Species.MEND.interval()) return false;
        MENDED.put(e, now);
        return true;
    }

    private void harm(LivingEntity e, double share) {
        float amount = (float) (damage * share);
        if (amount <= 0) return;
        Entity by = keeper != null && keeper.level() == level() ? keeper : null;
        // The grove's work, not the keeper's blow: it doesn't flash a hit confirm (rf442; its kills still do).
        Juice.quietly(() -> e.hurt(ModDamageTypes.source(level(), ElementStyle.of(element).damage(), this, by), amount));
    }

    /** Foes' arrows, bolts and spells stop in a ward's crown. */
    private void stopShots(ServerLevel sl, double r) {
        for (Projectile p : sl.getEntitiesOfClass(Projectile.class, getBoundingBox().inflate(r))) {
            if (!(p.getOwner() instanceof LivingEntity shooter) || !foe(shooter) || p.getDeltaMovement().lengthSqr() < 0.01) continue;
            // rf502: a boss's shots go through the crown.
            if (BossFights.reads(shooter)) continue;
            sl.sendParticles(leaves(), p.getX(), p.getY(), p.getZ(), 6, 0.2, 0.2, 0.2, 0.05);
            RelicSounds.play(sl, p.getX(), p.getY(), p.getZ(), SoundEvents.AZALEA_LEAVES_HIT, SoundSource.BLOCKS, 0.8f, 1.2f);
            p.discard();
        }
    }

    // --- who's who ----------------------------------------------------------------------------------

    /** Its keeper, as of now (a motif's hit can reach it between its own ticks). */
    void keeperNow(ServerPlayer p) {
        keeper = p;
    }

    @Nullable
    ServerPlayer keeper() {
        if (owner == null || level().getServer() == null) return null;
        return level().getServer().getPlayerList().getPlayer(owner);
    }

    boolean foe(LivingEntity e) {
        if (!e.isAlive() || e.isSpectator() || Targeting.disguised(e)) return false;
        ServerPlayer k = keeper;
        if (k == null) return e instanceof Enemy;
        if (Allies.of(k, e)) return false;
        if (e instanceof Mob m && m.getTarget() != null && (m.getTarget() == k || Allies.of(k, m.getTarget()))) return true;
        if (e instanceof Player p) return !p.isCreative() && Allies.pvp(k, p);
        return e instanceof Enemy;
    }

    private boolean ally(LivingEntity e) {
        if (!e.isAlive() || e.isSpectator()) return false;
        return keeper != null ? Allies.of(keeper, e) : e instanceof Player;
    }

    private List<LivingEntity> foes(ServerLevel sl, net.minecraft.world.phys.AABB box, Vec3 mid, double r) {
        double r2 = (r + 0.5) * (r + 0.5);
        List<LivingEntity> out = new ArrayList<>();
        for (LivingEntity e : sl.getEntitiesOfClass(LivingEntity.class, box, this::foe)) {
            if (e.getBoundingBox().getCenter().distanceToSqr(mid) <= r2) out.add(e);
        }
        return out;
    }

    private List<LivingEntity> allies(ServerLevel sl, Vec3 mid, double r) {
        double r2 = r * r;
        List<LivingEntity> out = new ArrayList<>();
        for (LivingEntity e : sl.getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(r), this::ally)) {
            if (e.position().distanceToSqr(mid) <= r2) out.add(e);
        }
        return out;
    }

    @Nullable
    private LivingEntity nearestFoe(ServerLevel sl, Vec3 mid, double r) {
        LivingEntity best = null;
        double bestD = Double.MAX_VALUE;
        for (LivingEntity e : foes(sl, getBoundingBox().inflate(r), mid, r)) {
            double d = e.distanceToSqr(mid);
            if (d >= bestD) continue;
            Vec3 at = e.getBoundingBox().getCenter();
            if (sl.clip(new ClipContext(mid, at, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this)).getType() != HitResult.Type.MISS) continue;
            best = e;
            bestD = d;
        }
        return best;
    }

    // --- looks and sounds ---------------------------------------------------------------------------

    private ParticleOptions leaves() {
        BlockState s = switch (species()) {
            case "frost" -> Blocks.SNOW_BLOCK.defaultBlockState();
            case "cactus" -> Blocks.CACTUS.defaultBlockState();
            case "ember" -> Blocks.NETHER_WART_BLOCK.defaultBlockState();
            case "chorus" -> Blocks.CHORUS_PLANT.defaultBlockState();
            case "chitin" -> Blocks.BONE_BLOCK.defaultBlockState();
            case "lamp" -> Blocks.OCHRE_FROGLIGHT.defaultBlockState();
            case "spore" -> Blocks.RED_MUSHROOM_BLOCK.defaultBlockState();
            default -> tree() ? Blocks.FLOWERING_AZALEA_LEAVES.defaultBlockState() : Blocks.OAK_LEAVES.defaultBlockState();
        };
        return new BlockParticleOption(ParticleTypes.BLOCK, s);
    }

    private static ParticleOptions aura(Species s) {
        return switch (s.effect()) {
            case "slow" -> ParticleTypes.SNOWFLAKE;
            case "poison" -> ParticleTypes.ITEM_SLIME;
            case "burn" -> ParticleTypes.FLAME;
            case "pull" -> ParticleTypes.BUBBLE_POP;
            case "blink" -> ParticleTypes.PORTAL;
            case "reveal" -> ParticleTypes.END_ROD;
            case "drain" -> ParticleTypes.SCULK_SOUL;
            case "blind" -> ParticleTypes.SPORE_BLOSSOM_AIR;
            case "root" -> new BlockParticleOption(ParticleTypes.BLOCK, Blocks.ROOTED_DIRT.defaultBlockState());
            default -> new BlockParticleOption(ParticleTypes.BLOCK, Blocks.CACTUS.defaultBlockState());
        };
    }

    private static SoundEvent burstSound(Species s) {
        return switch (s.effect()) {
            case "root" -> SoundEvents.ROOTED_DIRT_PLACE;
            case "blind" -> SoundEvents.BIG_DRIPLEAF_TILT_DOWN;
            case "blink" -> SoundEvents.CHORUS_FLOWER_GROW;
            default -> SoundEvents.SWEET_BERRY_BUSH_PICK_BERRIES;
        };
    }

    private void sound(SoundEvent s, float volume, float pitch) {
        RelicSounds.play(level(), getX(), getY(), getZ(), s, SoundSource.BLOCKS, volume, pitch); // gated, so a busy grove doesn't drum
    }

    /** A little life on the client: a hum-lily's motes, an emberroot's sparks, a World Tree's falling petals. */
    private void ambient() {
        if (growth() < GroveSpec.ACT_FROM || random.nextInt(tree() ? 3 : 12) != 0) return;
        ParticleOptions p = tree() ? ParticleTypes.CHERRY_LEAVES : switch (species()) {
            case "lamp" -> ParticleTypes.END_ROD;
            case "ember" -> ParticleTypes.SMALL_FLAME;
            case "frost" -> ParticleTypes.SNOWFLAKE;
            case "spore" -> ParticleTypes.SPORE_BLOSSOM_AIR;
            case "bog" -> ParticleTypes.BUBBLE_POP;
            case "chitin" -> ParticleTypes.SCULK_SOUL;
            case "chorus" -> ParticleTypes.PORTAL;
            case "mend" -> ParticleTypes.FALLING_SPORE_BLOSSOM;
            default -> null;
        };
        if (p == null) return;
        double w = getBbWidth() * 0.6;
        level().addParticle(p, getX() + (random.nextDouble() - 0.5) * w, getY() + getBbHeight() * (0.4 + random.nextDouble() * 0.6),
                getZ() + (random.nextDouble() - 0.5) * w, 0, 0.01, 0);
    }

    // --- looking at it ------------------------------------------------------------------------------

    @Override
    public InteractionResult interact(Player player, InteractionHand hand) {
        if (level().isClientSide) return InteractionResult.SUCCESS;
        Component name = tree() ? Component.translatable("grove.relicforge.world_tree")
                : seed.grafted() ? Component.translatable("grove.relicforge.hybrid", Component.translatable("grove.relicforge.species." + seed.species()),
                        Component.translatable("grove.relicforge.species." + seed.graft()))
                : Component.translatable("grove.relicforge.species." + seed.species());
        Component state = growth >= 1 ? Component.translatable("panel.relicforge.grove.grown")
                : Component.translatable("panel.relicforge.grove.growing", Math.round(growth * 100) + "%");
        player.displayClientMessage(Component.translatable("message.relicforge.grove.plant", name, state,
                Math.round(health), Math.round(maxHealth)), true);
        return InteractionResult.CONSUME;
    }

    // --- saving -------------------------------------------------------------------------------------

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        if (owner != null) tag.putUUID("Owner", owner);
        tag.putLong("Relic", relic);
        tag.putString("Seed", seed.encode());
        tag.putDouble("Growth", growth);
        tag.putDouble("Health", health);
        tag.putDouble("MaxHealth", maxHealth);
        tag.putDouble("Damage", damage);
        tag.putBoolean("PlainDamage", true);
        tag.putDouble("Power", power);
        tag.putDouble("Grow", grow);
        tag.putString("Element", element);
        tag.putLong("LastTick", lastTick);
        tag.putLong("Expires", expires);
        tag.putBoolean("Tree", tree());
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        owner = tag.hasUUID("Owner") ? tag.getUUID("Owner") : null;
        entityData.set(OWNER, java.util.Optional.ofNullable(owner));
        relic = tag.getLong("Relic");
        Seed s = Seed.decode(tag.getString("Seed"));
        if (s != null) seed = s;
        health = tag.getDouble("Health");
        maxHealth = Math.max(1, tag.getDouble("MaxHealth"));
        damage = tag.getDouble("Damage");
        power = tag.contains("Power") ? tag.getDouble("Power") : 1;
        // rf512: plants from before it carried their power twice over (once here, once again as they worked) and the
        // relic's damage before the Grove cut: brought into line with a plant planted now.
        if (!tag.getBoolean("PlainDamage")) damage = damage / Math.max(0.05, power * seed.vigour()) * GroveSpec.DAMAGE_CUT;
        grow = Math.max(10, tag.getDouble("Grow"));
        element = tag.getString("Element");
        lastTick = tag.contains("LastTick") ? tag.getLong("LastTick") : -1;
        expires = tag.contains("Expires") ? tag.getLong("Expires") : -1;
        entityData.set(SPECIES, seed.species());
        entityData.set(GRAFT, seed.graft());
        entityData.set(TREE, tag.getBoolean("Tree"));
        entityData.set(COLOR, ElementStyle.of(element).color());
        setGrowth(tag.getDouble("Growth"));
    }
}

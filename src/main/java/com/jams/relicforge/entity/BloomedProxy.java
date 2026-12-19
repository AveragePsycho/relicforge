package com.jams.relicforge.entity;

import com.jams.relicforge.core.horde.AgentEvents;
import com.jams.relicforge.core.infected.BloomKind;
import com.jams.relicforge.core.infected.BloomStats;
import com.jams.relicforge.core.infected.BloomStrain;
import com.jams.relicforge.horde.HordeService;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;

import java.util.Collections;
import java.util.Locale;

/**
 * A crowd body's hit proxy (horde rework W4): an invisible hitbox that follows one horde agent, so everything written
 * against entities (melee, projectiles, relic targeting and procs, Jade, pets, effects, kill events) works on the
 * bodies nearest players. It has no AI, no pathfinding, no physics and draws nothing (the crowd renderer draws the
 * body); it is never saved. The horde ({@link HordeService}) places it on its agent each tick, and on the client it
 * snaps to where that agent's body is drawn, so the crosshair meets what the player sees.
 *
 * <p>Vanilla hurts it (armour from its kind, enchantments, effects, the hurt and damage events, so relic procs fire);
 * what it actually took goes on to the agent, and its health is the agent's. A killing blow runs vanilla's death (the
 * death event, the Bloomed's loot table and the global loot modifiers, XP, kill stats) and takes the agent away with
 * nothing paid a second time. Knockback it takes becomes the agent's.
 */
public class BloomedProxy extends LivingEntity implements Enemy, BloomedLike {
    private static final EntityDataAccessor<Integer> HORDE_ID = SynchedEntityData.defineId(BloomedProxy.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Long> SEED = SynchedEntityData.defineId(BloomedProxy.class, EntityDataSerializers.LONG);
    private static final EntityDataAccessor<Byte> LOST = SynchedEntityData.defineId(BloomedProxy.class, EntityDataSerializers.BYTE);

    /** Client: where the crowd draws agent {@code id} this frame (CrowdRenderer.position); false if it isn't drawn. */
    public interface DrawnAt {
        boolean at(int agentId, double[] out3);
    }

    public static DrawnAt clientPos = (id, out) -> false;
    private static final double[] POS = new double[3];

    /** XP a Bloomed is worth (Facsimile's xpReward; as the crowd's own deaths pay, HordeFights.XP). */
    public static final int XP = 12;

    private BloomKind kind = BloomKind.of(0);
    /** The share of health last set from its agent (a rise past it is a heal to pass on). */
    private float lastSet = -1;

    public BloomedProxy(EntityType<? extends BloomedProxy> type, Level level) {
        super(type, level);
        noPhysics = true;
        setNoGravity(true);
    }

    public static AttributeSupplier.Builder createAttributes() {
        return LivingEntity.createLivingAttributes()
                .add(Attributes.MAX_HEALTH, 20)
                .add(Attributes.MOVEMENT_SPEED, 0.25)
                .add(Attributes.ARMOR, 0)
                .add(Attributes.KNOCKBACK_RESISTANCE, 0)
                .add(Attributes.ATTACK_DAMAGE, 3);
    }

    @Override
    protected void defineSynchedData() {
        super.defineSynchedData();
        entityData.define(HORDE_ID, 0);
        entityData.define(SEED, 0L);
        entityData.define(LOST, (byte) 0);
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (SEED.equals(key)) kind = BloomKind.of(entityData.get(SEED));
        if (SEED.equals(key) || LOST.equals(key)) refreshDimensions();
    }

    // ------------------------------------------------------------------------------------------ the agent it stands for

    /** The crowd agent it follows (0 none). */
    public int hordeId() {
        return entityData.get(HORDE_ID);
    }

    public long seed() {
        return entityData.get(SEED);
    }

    @Override
    public BloomKind kind() {
        return kind;
    }

    /** Its agent's lost parts (AgentEvents.LOST_*). */
    public int lost() {
        return entityData.get(LOST) & 0xFF;
    }

    /**
     * Server: takes over agent {@code agentId} (a fresh proxy, or one from the pool moved to another body): its kind's
     * numbers, its health share, its lost parts; effects, fire and the last attacker cleared. One metadata packet,
     * no despawn and spawn.
     */
    public void assign(int agentId, long seed, float healthShare, int lostParts, double x, double y, double z, float yaw) {
        entityData.set(HORDE_ID, agentId);
        entityData.set(SEED, seed);
        entityData.set(LOST, (byte) lostParts);
        kind = BloomKind.of(seed);
        BloomStats s = BloomStats.of(kind);
        base(Attributes.MAX_HEALTH, s.health());
        base(Attributes.MOVEMENT_SPEED, s.speed());
        base(Attributes.ARMOR, s.armor());
        base(Attributes.KNOCKBACK_RESISTANCE, s.knockbackResistance());
        base(Attributes.ATTACK_DAMAGE, s.attack());
        removeAllEffects();
        clearFire();
        setTicksFrozen(0);
        hurtTime = 0;
        invulnerableTime = 0;
        deathTime = 0;
        lastHurtByPlayer = null;
        lastHurtByPlayerTime = 0;
        setLastHurtByMob(null);
        setArrowCount(0);
        lastSet = -1;
        follow(healthShare, lostParts, x, y, z, yaw);
        refreshDimensions();
    }

    private void base(net.minecraft.world.entity.ai.attributes.Attribute a, double v) {
        var inst = getAttribute(a);
        if (inst != null && inst.getBaseValue() != v) inst.setBaseValue(v);
    }

    /** Server, each tick: stands where its agent stands, faces its way, has its health and its lost parts. */
    public void follow(float healthShare, int lostParts, double x, double y, double z, float yaw) {
        setPos(x, y, z);
        xo = xOld = x;
        yo = yOld = y;
        zo = zOld = z;
        setYRot(yaw);
        yRotO = yaw;
        yBodyRot = yBodyRotO = yaw;
        yHeadRot = yHeadRotO = yaw;
        if ((byte) lostParts != entityData.get(LOST)) entityData.set(LOST, (byte) lostParts);
        float want = Math.max(0.5f, healthShare * getMaxHealth());
        if (isAlive() && Math.abs(getHealth() - want) > 0.01f) setHealth(want);
        lastSet = getHealth();
    }

    /** Server: health it gained since its agent last set it (a Ward's mending, a healing relic), or 0. */
    public float healed() {
        return lastSet < 0 || !isAlive() ? 0 : Math.max(0, getHealth() - lastSet);
    }

    /** The speed share its effects leave it (slowness, freezes) against its kind's own; 0 while rooted. */
    public float slowShare() {
        var inst = getAttribute(Attributes.MOVEMENT_SPEED);
        if (inst == null || inst.getBaseValue() <= 0) return 1f;
        if (hasEffect(com.jams.relicforge.registry.ModEffects.ROOTED.get())) return 0f;
        float share = (float) (inst.getValue() / inst.getBaseValue());
        if (isFullyFrozen()) share *= 0.3f;
        return Math.max(0f, Math.min(1f, share));
    }

    /** Ticks left on a stun (the mod's Stunned effect), or 0. */
    public int stunTicks() {
        var e = getEffect(com.jams.relicforge.registry.ModEffects.STUNNED.get());
        return e == null ? 0 : e.getDuration();
    }

    // ------------------------------------------------------------------------------------------ ticking: essentials only

    @Override
    public void tick() {
        if (level().isClientSide()) {
            int id = hordeId();
            if (id != 0 && clientPos.at(id, POS)) {
                setPos(POS[0], POS[1], POS[2]);
                xo = xOld = POS[0];
                yo = yOld = POS[1];
                zo = zOld = POS[2];
            }
        }
        // Effects, fire, hurt time, invulnerability (LivingEntity.baseTick): no travel, no AI step, no pushing, no falls.
        baseTick();
        getCombatTracker().recheckStatus();
        if (!level().isClientSide() && isDeadOrDying() && !isRemoved()) tickDeath();
    }

    @Override
    protected void tickDeath() {
        // Gone at once, the crowd body falls in its place; vanilla pays the kill's XP at the end of its 20-tick fall
        // (tickDeath), so it is paid here instead.
        if (level().isClientSide() || isRemoved()) return;
        dropExperience();
        discard();
    }

    @Override
    public boolean isInWall() {
        return false;
    }

    @Override
    public boolean canBreatheUnderwater() {
        return true;
    }

    @Override
    public boolean isPushable() {
        return false;
    }

    @Override
    public void push(net.minecraft.world.entity.Entity e) {
    }

    @Override
    protected void doPush(net.minecraft.world.entity.Entity e) {
    }

    @Override
    public boolean causeFallDamage(float distance, float mul, DamageSource source) {
        return false;
    }

    @Override
    public boolean shouldBeSaved() {
        return false;
    }

    @Override
    public boolean isAffectedByPotions() {
        return true;
    }

    @Override
    public EntityDimensions getDimensions(Pose pose) {
        // By kind, on both sides, with no body built: the crowd's box (0.6 x 1.9), a Bulwark's broader; a body missing
        // a leg crawls, low.
        int lost = lost();
        boolean bulwark = kind.strain() == BloomStrain.BULWARK;
        float w = bulwark ? 0.8f : 0.6f, h = bulwark ? 2.0f : 1.9f;
        if ((lost & (AgentEvents.LOST_LEG_L | AgentEvents.LOST_LEG_R)) != 0) h = 0.8f;
        return EntityDimensions.scalable(w, h);
    }

    // ------------------------------------------------------------------------------------------ hurt, knocked, killed

    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (level().isClientSide()) return false;
        if (!HordeService.proxyReady(this)) return false;   // its agent is gone (the pool lets it go this tick)
        return super.hurt(source, amount);
    }

    @Override
    protected void actuallyHurt(DamageSource source, float amount) {
        float before = getHealth();
        super.actuallyHurt(source, amount);
        float taken = before - getHealth();
        // (Health past death, for the killing blow's gore: the blow as struck, less what it had left.)
        if (taken > 0 && level() instanceof ServerLevel) HordeService.proxyHurt(this, source, taken, getHealth() <= 0, amount - before);
    }

    @Override
    public void knockback(double strength, double x, double z) {
        // Vanilla's knockback(s, x, z) throws it away from (x, z): the agent takes it, along its nav, as a knock.
        if (!level().isClientSide()) HordeService.proxyKnocked(this, strength, -x, -z);
    }

    @Override
    public void die(DamageSource source) {
        boolean was = dead;
        super.die(source);
        if (!was && dead && level() instanceof ServerLevel) HordeService.proxyDied(this, source);
    }

    @Override
    public int getExperienceReward() {
        return XP;
    }

    /** A Bloomed of its seed where it stands, never added to the world: the loot and kill credit read it. */
    private BloomedFacsimile standIn() {
        BloomedFacsimile body = com.jams.relicforge.registry.ModEntities.BLOOMED.get().create(level());
        if (body == null) return null;
        body.moveTo(getX(), getY(), getZ(), getYRot(), 0);
        body.bloom(seed());
        return body;
    }

    @Override
    protected void dropFromLootTable(DamageSource source, boolean hitByPlayer) {
        if (!(level() instanceof ServerLevel sl)) return;
        BloomedFacsimile body = standIn();
        if (body == null) return;
        // The Bloomed's table and the global modifiers (relic, shard and artifact drops, the chunk relic budget) read
        // a Bloomed of this kind here, as the crowd's own deaths do (HordeFights); the items drop from this entity.
        LootParams.Builder b = new LootParams.Builder(sl)
                .withParameter(LootContextParams.THIS_ENTITY, body)
                .withParameter(LootContextParams.ORIGIN, position())
                .withParameter(LootContextParams.DAMAGE_SOURCE, source)
                .withOptionalParameter(LootContextParams.KILLER_ENTITY, source.getEntity())
                .withOptionalParameter(LootContextParams.DIRECT_KILLER_ENTITY, source.getDirectEntity());
        if (hitByPlayer && lastHurtByPlayer != null)
            b = b.withParameter(LootContextParams.LAST_DAMAGE_PLAYER, lastHurtByPlayer).withLuck(lastHurtByPlayer.getLuck());
        sl.getServer().getLootData().getLootTable(body.getLootTable())
                .getRandomItems(b.create(LootContextParamSets.ENTITY), getLootTableSeed(), this::spawnAtLocation);
        com.jams.relicforge.bloom.relic.BloomDrops.died(body, source);
        // Kill credit as a Bloomed (stats, "kill a Bloomed" advancements); the proxy's own credit is vanilla's.
        if (source.getEntity() instanceof Player p) p.awardKillScore(body, 0, source);
        body.discard();
    }

    @Override
    protected void playHurtSound(DamageSource source) {
        if (level() instanceof ServerLevel sl) com.jams.relicforge.bloom.dress.BloomVoices.say(sl, getX(), getY(), getZ(), seed(), "hurt");
    }

    @Override
    protected net.minecraft.sounds.SoundEvent getDeathSound() {
        return net.minecraft.sounds.SoundEvents.ZOMBIE_DEATH;
    }

    @Override
    protected float getSoundVolume() {
        return 0.6f;
    }

    /** "Rooted Ward", "Fruiting Blind": as the Bloomed it stands for (Jade, death messages). */
    @Override
    protected Component getTypeName() {
        BloomKind k = kind;
        return Component.translatable("entity.relicforge.bloomed.named",
                Component.translatable("entity.relicforge.bloomed.stage." + k.stage()),
                Component.translatable("entity.relicforge.bloomed." + k.strain().name().toLowerCase(Locale.ROOT)));
    }

    // ------------------------------------------------------------------------------------------ no equipment, no save

    @Override
    public Iterable<ItemStack> getArmorSlots() {
        return Collections.emptyList();
    }

    @Override
    public ItemStack getItemBySlot(EquipmentSlot slot) {
        return ItemStack.EMPTY;
    }

    @Override
    public void setItemSlot(EquipmentSlot slot, ItemStack stack) {
    }

    @Override
    public HumanoidArm getMainArm() {
        return HumanoidArm.RIGHT;
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
    }
}

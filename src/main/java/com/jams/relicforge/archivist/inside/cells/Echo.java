package com.jams.relicforge.archivist.inside.cells;

import com.jams.relicforge.archivist.ArchivistSounds;
import com.jams.relicforge.archivist.inside.Inside;
import com.jams.relicforge.core.archivist.inside.cells.CellMix;
import com.jams.relicforge.registry.ModDamageTypes;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;
import java.util.Map;

/**
 * An Echo (ring two, blight/archivist-inside-design.md R3A): the Archivist's memory of you. A pale vellum copy of
 * someone who fought it in ring one, the size of a player, swinging a copy of a sword that hits with the damage type the
 * server used most against ring one's cells ({@code RingProgress#favourite}); plain melee while it has learned nothing.
 * Its blade is tinted that type's colour. Its desk crumbles it once cleansed ({@link StacksSpawning}).
 */
public class Echo extends Cell {
    private static final EntityDataAccessor<Integer> BLADE = SynchedEntityData.defineId(Echo.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<String> COPY = SynchedEntityData.defineId(Echo.class, EntityDataSerializers.STRING);

    /** A blade nothing has been learned for: plain steel. */
    public static final int STEEL = 0xB8C2CC;

    /** The damage type it hits with (null: plain melee), looked up again every so often. */
    @Nullable
    private ResourceKey<DamageType> strike;

    public Echo(EntityType<? extends Echo> type, Level level) {
        super(type, level);
        xpReward = 5;
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Monster.createMonsterAttributes()
                .add(Attributes.MAX_HEALTH, 22)
                .add(Attributes.ARMOR, 2)
                .add(Attributes.MOVEMENT_SPEED, 0.3)
                .add(Attributes.ATTACK_DAMAGE, 5)
                .add(Attributes.FOLLOW_RANGE, 40);
    }

    @Override
    public CellMix.Kind kind() {
        return CellMix.Kind.ECHO;
    }

    @Override
    protected void defineSynchedData() {
        super.defineSynchedData();
        entityData.define(BLADE, STEEL);
        entityData.define(COPY, "");
    }

    /** Its blade's colour (the damage type it hits with). */
    public int blade() {
        return entityData.get(BLADE);
    }

    /** Whose copy it is (a name; empty for nobody in particular). */
    public String copy() {
        return entityData.get(COPY);
    }

    void copyOf(Player p) {
        entityData.set(COPY, p.getGameProfile().getName());
    }

    /** "Echo of Alex", so a death by one says whose. */
    @Override
    protected Component getTypeName() {
        String c = copy();
        return c.isEmpty() ? super.getTypeName() : Component.translatable("entity.relicforge.echo_of", c);
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(2, new MeleeAttackGoal(this, 1.1, true));
        goalSelector.addGoal(6, new WaterAvoidingRandomStrollGoal(this, 0.7));
        goalSelector.addGoal(7, new LookAtPlayerGoal(this, Player.class, 10));
        goalSelector.addGoal(8, new RandomLookAroundGoal(this));
        targetSelector.addGoal(1, new HurtByTargetGoal(this));
        targetSelector.addGoal(2, new FoeGoal(this));
    }

    @Override
    protected void customServerAiStep() {
        super.customServerAiStep();
        if (tickCount % 100 == 1) learnStrike();
    }

    /** What ring one's cells learned best becomes its strike, and its blade's colour. */
    private void learnStrike() {
        MinecraftServer server = level().getServer();
        if (server == null) return;
        strike = keyOf(level(), Inside.progress(server).favourite());
        entityData.set(BLADE, strike == null ? STEEL : colour(strike));
    }

    /**
     * The damage type the ring learned as {@code msgId} (it learns a hit by its type's message id, CellEvents#type), or
     * null: none learned, or one that would ignore armour and invulnerability outright (that stays the game's own).
     */
    @Nullable
    static ResourceKey<DamageType> keyOf(Level level, @Nullable String msgId) {
        if (msgId == null || msgId.equals("mob")) return null; // a plain blow is what it does anyway
        Registry<DamageType> types = level.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE);
        for (Map.Entry<ResourceKey<DamageType>, DamageType> e : types.entrySet()) {
            if (!e.getValue().msgId().equals(msgId)) continue;
            if (types.getHolderOrThrow(e.getKey()).is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return null;
            return e.getKey();
        }
        return null;
    }

    /** A blade's colour for a damage type: a relic element's colour where it has one, else steel. */
    static int colour(ResourceKey<DamageType> key) {
        return switch (key.location().getPath()) {
            case "slashing" -> 0x3FA9F5;
            case "scalding", "steam" -> 0xFF6A2B;
            case "cold" -> 0xBDEBFF;
            case "piercing" -> 0xA07A4A;
            case "corrosive", "chemical_burn" -> 0x9BE33A;
            case "kinetic", "gale" -> 0xE8E8E8;
            case "psychic", "sonic" -> 0xC77DFF;
            case "shock" -> 0xFFE44D;
            case "hemorrhage", "rending" -> 0xB3122E;
            case "void", "umbral" -> 0x5B4A8A;
            case "spatial" -> 0x7FE0D0;
            case "necrotic" -> 0x9CAF88;
            case "verdant" -> 0x5DBB3F;
            case "radiant" -> 0xFFF0B0;
            case "on_fire", "in_fire", "lava", "fireball" -> 0xFF8A3D;
            case "magic", "indirect_magic" -> 0xB06BFF;
            default -> STEEL;
        };
    }

    /** It hits with what it learned: the favourite type, with its weapon's knockback; plain melee if none. */
    @Override
    public boolean doHurtTarget(Entity target) {
        if (strike == null) return super.doHurtTarget(target);
        float amount = (float) getAttributeValue(Attributes.ATTACK_DAMAGE);
        DamageSource source = ModDamageTypes.source(level(), strike, this);
        boolean hit = target.hurt(source, amount);
        if (hit) {
            if (target instanceof LivingEntity l) {
                double dx = Math.sin(Math.toRadians(getYRot())), dz = -Math.cos(Math.toRadians(getYRot()));
                l.knockback(0.4, dx, dz);
            }
            doEnchantDamageEffects(this, target);
            setLastHurtMob(target);
        }
        return hit;
    }

    @Override
    public void addAdditionalSaveData(CompoundTag t) {
        super.addAdditionalSaveData(t);
        t.putString("Copy", copy());
    }

    @Override
    public void readAdditionalSaveData(CompoundTag t) {
        super.readAdditionalSaveData(t);
        entityData.set(COPY, t.getString("Copy"));
    }

    @Override
    protected SoundEvent getAmbientSound() {
        return ArchivistSounds.PAGES;
    }

    @Override
    protected SoundEvent getHurtSound(DamageSource source) {
        return ArchivistSounds.TOME;
    }

    @Override
    protected SoundEvent getDeathSound() {
        return SoundEvents.VILLAGER_WORK_CARTOGRAPHER;
    }
}

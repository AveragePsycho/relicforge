package com.jams.relicforge.entity;

import com.jams.relicforge.blight.BlightSetPieces;
import com.jams.relicforge.core.blight.Sovereign;
import com.jams.relicforge.core.blight.hegemon.HegemonGenome;
import com.jams.relicforge.core.blight.hegemon.HegemonPart;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Vex;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * A Hegemon's bud out on a Recursion (rf263): the bud itself, gone from its body, a small construct of its own subtree
 * (drawn from its Hegemon's genome) that flies as a Vex and carries the move its copied parts make, every few seconds
 * at whoever it hunts. Its place on the body stands empty till it comes home (or it's broken). Never saved: it lives
 * only as long as its Recursion.
 */
public class HegemonBud extends Vex {
    private static final EntityDataAccessor<Integer> HEGEMON = SynchedEntityData.defineId(HegemonBud.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> PART = SynchedEntityData.defineId(HegemonBud.class, EntityDataSerializers.INT);
    /** Ticks between its carried moves. */
    public static final int EVERY = 60;
    private int strain;
    private final MobVoice voice = new MobVoice(this, SoundSource.HOSTILE, () -> MobVoice.idVoice(this));

    public HegemonBud(EntityType<? extends HegemonBud> type, Level level) {
        super(type, level);
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Vex.createAttributes().add(Attributes.MAX_HEALTH, 30).add(Attributes.ARMOR, 4);
    }

    @Override
    protected void defineSynchedData() {
        super.defineSynchedData();
        entityData.define(HEGEMON, -1);
        entityData.define(PART, -1);
    }

    /** It's bud {@code part} of {@code h}. */
    public void bind(BlightHegemon h, int part) {
        entityData.set(HEGEMON, h.getId());
        entityData.set(PART, part);
        strain = h.strain();
        var hp = getAttribute(Attributes.MAX_HEALTH);
        if (hp != null) hp.setBaseValue(20 + strain * 0.25);
        setHealth(getMaxHealth());
    }

    /** The Hegemon it came off, while it stands. */
    public BlightHegemon hegemon() {
        return level().getEntity(entityData.get(HEGEMON)) instanceof BlightHegemon h && h.isAlive() ? h : null;
    }

    public int part() {
        return entityData.get(PART);
    }

    /** The kind of part its copies are (what move it carries): its first budded child's, else its own. */
    public HegemonPart.Kind carries() {
        BlightHegemon h = hegemon();
        HegemonGenome g = h == null ? null : h.genome();
        int part = part();
        if (g == null || part < 0 || part >= g.parts().size()) return HegemonPart.Kind.BUD;
        for (int i = part + 1; i < g.parts().size(); i++) {
            HegemonPart p = g.parts().get(i);
            if (p.parent() == part && p.has(HegemonPart.BUDDED)) return p.kind();
        }
        return HegemonPart.Kind.BUD;
    }

    @Override
    public void tick() {
        super.tick();
        if (!(level() instanceof ServerLevel sl)) return;
        voice.tick();
        BlightHegemon h = hegemon();
        if (h == null) {
            discard();
            return;
        }
        LivingEntity target = getTarget();
        if (target == null || tickCount % EVERY != EVERY / 2) return;
        // The move it copied, at whoever it hunts.
        int colour = h.aspect().colour;
        float dmg = (float) (Sovereign.strikeDamage(strain) * 0.5);
        Vec3 at = target.position();
        switch (carries()) {
            case CORE -> BlightSetPieces.wave(sl, h, position(), 0.5, 8, dmg, colour);
            case CROWN -> {
                for (int k = 0; k < 5; k++) {
                    double a = k * Math.PI * 2 / 5;
                    BlightSetPieces.strike(sl, h, at.add(Math.cos(a) * 2.5, 0, Math.sin(a) * 2.5), 1.2, dmg, 20 + k * 3, colour);
                }
            }
            case SPAR, FILAMENT -> {
                Vec3 dir = at.subtract(position()).multiply(1, 0, 1).normalize();
                for (int k = 1; k <= 4; k++) BlightSetPieces.strike(sl, h, at.add(dir.scale(k * 1.5 - 3)), 1.0, dmg, 16 + k * 2, colour);
            }
            default -> BlightSetPieces.strike(sl, h, at, 2.0, dmg, 20, colour);
        }
        voice.play(BlightVoices.BUD_STRIKE, 1.5f);
    }

    @Override
    public boolean shouldBeSaved() {
        return false;
    }

    @Override
    protected net.minecraft.sounds.SoundEvent getAmbientSound() {
        return null;
    }

    // rf312: layered (BlightVoices); a Vex's charge shriek becomes the bud's own.
    @Override
    public void playSound(net.minecraft.sounds.SoundEvent sound, float volume, float pitch) {
        if (sound == net.minecraft.sounds.SoundEvents.VEX_CHARGE) voice.play(BlightVoices.BUD_CHARGE, volume);
        else super.playSound(sound, volume, pitch);
    }

    @Override
    protected void playHurtSound(net.minecraft.world.damagesource.DamageSource source) {
        voice.play(BlightVoices.BUD_HURT, getSoundVolume());
    }

    @Override
    public void die(net.minecraft.world.damagesource.DamageSource source) {
        boolean wasDead = dead;
        super.die(source);
        if (!wasDead && !level().isClientSide()) voice.play(BlightVoices.BUD_DEATH, getSoundVolume());
    }

    @Override
    protected net.minecraft.sounds.SoundEvent getHurtSound(net.minecraft.world.damagesource.DamageSource source) {
        return null;
    }

    @Override
    protected net.minecraft.sounds.SoundEvent getDeathSound() {
        return null;
    }
}

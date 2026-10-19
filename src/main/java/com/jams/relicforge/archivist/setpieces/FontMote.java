package com.jams.relicforge.archivist.setpieces;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;

/**
 * A mote of the Font (the Return reworked, Jams R6A): dropped where a seam breaks, a finger is severed or one of its
 * eyes is struck. Only a player at their own size can pick one up (walk into it); they carry it to a giant
 * ({@link Motes}), who stays Ascended longer for it. It hangs in the air, bobbing, until picked up or it fades.
 */
public class FontMote extends Entity {
    /** How long (ticks) a mote lasts before it fades. */
    static final int LASTS = 2400;
    /** Font this mote gives back to whoever picks it up (dropped inside the Archivist; 0: a giant's mote, carried to them). */
    float share;

    public FontMote(EntityType<? extends FontMote> type, Level level) {
        super(type, level);
        noPhysics = true;
        setNoGravity(true);
    }

    @Override
    protected void defineSynchedData() {}

    @Override
    public void tick() {
        super.tick();
        double bob = Math.sin((tickCount + getId()) * 0.12) * 0.02;
        setPos(getX(), getY() + bob, getZ());
        if (level().isClientSide) {
            if (tickCount % 3 == 0) level().addParticle(ParticleTypes.END_ROD, getX(), getY() + 0.3, getZ(), 0, 0.02, 0);
            return;
        }
        if (tickCount > LASTS) {
            discard();
            return;
        }
        if (tickCount % 2 != 0 || tickCount < 10) return;
        for (net.minecraft.world.entity.player.Player p : level().getEntitiesOfClass(net.minecraft.world.entity.player.Player.class, getBoundingBox().inflate(1.4))) {
            if (!(p instanceof ServerPlayer sp) || sp.isSpectator() || !sp.isAlive() || Ascension.ascended(sp)) continue;
            if (share > 0) {
                com.jams.relicforge.archivist.ArchivistState.addShare(sp.server, sp.getUUID(), share);
                com.jams.relicforge.archivist.beyond.Beyond.sync(sp);
                level().playSound(null, blockPosition(), net.minecraft.sounds.SoundEvents.AMETHYST_BLOCK_CHIME, net.minecraft.sounds.SoundSource.PLAYERS, 0.8f, 1.4f);
                discard();
                return;
            }
            Motes.carry(sp, 1);
            discard();
            return;
        }
    }

    /** A mote of {@code amount} share at (x, y, z), for anyone at their own size to walk into (inside the Archivist: a fallen player's Font, a cell's). */
    public static void share(net.minecraft.server.level.ServerLevel level, double x, double y, double z, float amount) {
        FontMote m = SetPieceContent.MOTE.get().create(level);
        if (m == null) return;
        m.share = amount;
        m.moveTo(x, y, z, 0, 0);
        level.addFreshEntity(m);
    }

    @Override
    public boolean isPickable() {
        return false;
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double d) {
        return d < 160 * 160;
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag t) {}

    @Override
    protected void addAdditionalSaveData(CompoundTag t) {}
}

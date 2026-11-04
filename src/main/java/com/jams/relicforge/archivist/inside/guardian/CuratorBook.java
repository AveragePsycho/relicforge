package com.jams.relicforge.archivist.inside.guardian;

import com.jams.relicforge.archivist.ArchivistSounds;
import com.jams.relicforge.core.archivist.inside.guardian.CuratorMoves;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.ThrowableItemProjectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * A book the Curator throws (G6A): a vanilla thrown item (it travels as a snowball does, so every client already draws
 * it, as the book it carries) that hits for {@link CuratorMoves#BOOK_HIT} and knocks back, trailing paper (Lodestone,
 * {@link CuratorCues#bookTrail}) and bursting into pages where it lands. It's never saved: a book in flight when the
 * world closes is gone.
 */
public class CuratorBook extends ThrowableItemProjectile {
    /** Ticks it flies before it's gone. */
    static final int LIFE = 100;

    public CuratorBook(Level level, LivingEntity owner) {
        super(EntityType.SNOWBALL, owner, level);
        setItem(new ItemStack(Items.BOOK));
    }

    @Override
    protected Item getDefaultItem() {
        return Items.BOOK;
    }

    @Override
    public void tick() {
        super.tick();
        if (!(level() instanceof ServerLevel level) || isRemoved()) return;
        if (tickCount % 2 == 0) CuratorCues.bookTrail(level, position(), getDeltaMovement());
        if (tickCount > LIFE) discard();
    }

    @Override
    protected boolean canHitEntity(Entity e) {
        return super.canHitEntity(e) && !(e instanceof Guardian) && !(e instanceof CuratorBook);
    }

    @Override
    protected void onHitEntity(EntityHitResult r) {
        super.onHitEntity(r);
        Entity e = r.getEntity();
        if (e.hurt(damageSources().thrown(this, getOwner()), CuratorMoves.BOOK_HIT)) {
            Vec3 v = getDeltaMovement().multiply(1, 0, 1);
            if (v.lengthSqr() > 1e-6) {
                v = v.normalize().scale(0.7);
                e.push(v.x, 0.3, v.z);
                e.hurtMarked = true;
            }
        }
    }

    /** It lands: pages burst out (no vanilla particles: the hit isn't broadcast), and it's gone. */
    @Override
    protected void onHit(HitResult r) {
        super.onHit(r);
        if (level() instanceof ServerLevel level && !isRemoved()) {
            CuratorCues.bookHit(level, position());
            level.playSound(null, blockPosition(), ArchivistSounds.TOME, SoundSource.HOSTILE, 1.5f, 0.6f);
            discard();
        }
    }

    @Override
    public boolean shouldBeSaved() {
        return false;
    }
}

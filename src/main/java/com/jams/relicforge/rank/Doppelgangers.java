package com.jams.relicforge.rank;

import com.jams.relicforge.bearer.BearerEvents;
import com.jams.relicforge.bearer.RelicBearer;
import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.Targeting;
import com.jams.relicforge.cast.Visuals;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.rite.DoppelgangerRite;
import com.jams.relicforge.core.rite.Rite;
import com.jams.relicforge.effect.RelicSounds;
import com.jams.relicforge.entity.Doppelganger;
import com.jams.relicforge.network.VfxPacket;
import com.jams.relicforge.registry.ModEntities;
import com.jams.relicforge.rite.RiteHandler;
import com.jams.relicforge.spatial.SpatialCore;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/**
 * The Doppelganger in play (rf126, core.rite.DoppelgangerRite). Cast: your double stands up out of your shadow
 * beside you, in copies of your armour and with your weapons, with a share of your health, and fights for the
 * rite's time. It carries the other relics in your core that cast on their own (not passives, not other
 * doppelgangers) and casts them through the bearer goal at the rite's power. A new double replaces the old.
 */
public final class Doppelgangers {
    private Doppelgangers() {}

    public static final RiteHandler HANDLER = new RiteHandler() {
        @Override
        public Targeting.Hit cast(CastContext ctx, Rite rite) {
            if (ctx.echo() || ctx.depth() > 0 || !(ctx.caster() instanceof ServerPlayer p)) return Targeting.Hit.none();
            stand(ctx, p, rite);
            return Targeting.Hit.none();
        }
    };

    private static void stand(CastContext ctx, ServerPlayer p, Rite rite) {
        ServerLevel level = ctx.level();
        // One double at a time: an old one fades.
        for (Doppelganger old : level.getEntitiesOfClass(Doppelganger.class, p.getBoundingBox().inflate(64),
                d -> !d.decoy() && d.ownerId().map(p.getUUID()::equals).orElse(false))) { // decoys (rf225) aren't doubles
            fade(old);
        }
        Doppelganger d = ModEntities.DOPPELGANGER.get().create(level);
        if (d == null) return;
        Vec3 side = p.getLookAngle().multiply(1, 0, 1).normalize().yRot((float) -Math.PI / 2);
        Vec3 at = p.position().add(side.scale(1.4));
        d.moveTo(at.x, at.y, at.z, p.getYRot(), p.getXRot());
        d.setYHeadRot(p.getYHeadRot());
        int ticks = rite.integer("seconds", 18) * 20;
        d.bind(p, ticks, rite.num("power", 0.5));
        for (EquipmentSlot s : EquipmentSlot.values()) d.setItemSlot(s, p.getItemBySlot(s).copy());
        double health = Math.max(6, p.getMaxHealth() * rite.num("health", 0.5));
        var hp = d.getAttribute(Attributes.MAX_HEALTH);
        if (hp != null) hp.setBaseValue(health);
        d.setHealth((float) health);
        d.setCustomName(p.getDisplayName());
        level.addFreshEntity(d);
        RelicBearer.get(d).ifPresent(b -> {
            b.markRolled();
            SpatialCore.get(p).ifPresent(core -> {
                for (int i = 0; i < SpatialCore.SEATS; i++) {
                    RelicGenome g = core.genome(i);
                    if (g == null || g.seed() == ctx.genome().seed() || !g.hasDelivery() || DoppelgangerRite.ID.equals(g.delivery())) continue;
                    if (!g.isPassive() && !g.isReactive()) b.add(core.seatStack(i).copy());
                }
            });
            BearerEvents.armed(d, b);
        });
        Visuals.send(level, VfxPacket.Kind.DOPPELGANGER, ctx.genome(), at, p.position(), d.getBbHeight(), 1);
        RelicSounds.play(level, at.x, at.y, at.z, SoundEvents.ILLUSIONER_MIRROR_MOVE, SoundSource.PLAYERS, 1.2f, 0.9f);
        RelicSounds.play(level, at.x, at.y, at.z, SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 0.6f, 1.4f);
    }

    /** Its time is up (or its owner is gone): it comes apart and is gone, its lent relics with it. */
    public static void fade(Doppelganger d) {
        if (d.isRemoved()) return;
        RelicBearer.get(d).ifPresent(RelicBearer::clear);
        if (d.level() instanceof ServerLevel level) {
            RelicGenome look = null;
            var o = d.owner();
            if (o instanceof ServerPlayer p) {
                look = SpatialCore.get(p).map(c -> {
                    for (int i = 0; i < SpatialCore.SEATS; i++) {
                        RelicGenome g = c.genome(i);
                        if (g != null && DoppelgangerRite.ID.equals(g.delivery())) return g;
                    }
                    return null;
                }).orElse(null);
            }
            if (look != null) Visuals.send(level, VfxPacket.Kind.DOPPELGANGER, look, d.position(), d.position(), d.getBbHeight(), 0);
            RelicSounds.play(level, d.getX(), d.getY(), d.getZ(), SoundEvents.ILLUSIONER_MIRROR_MOVE, SoundSource.PLAYERS, 1.0f, 0.6f);
        }
        d.discard();
    }
}

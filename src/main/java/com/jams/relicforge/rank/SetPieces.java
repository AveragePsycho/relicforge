package com.jams.relicforge.rank;

import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.Targeting;
import com.jams.relicforge.core.rite.Rite;
import com.jams.relicforge.rite.RiteHandler;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * The Fabled set pieces in play (rf118): where each is cast, and the handlers rite.RiteRuntime runs for
 * them. A set piece lands where you aim, on the first creature the aim passes or one block short of the
 * first block, never farther than its range.
 */
public final class SetPieces {
    private SetPieces() {}

    public static final RiteHandler STASIS = new RiteHandler() {
        @Override
        public Targeting.Hit cast(CastContext ctx, Rite rite) {
            if (ctx.echo() || ctx.depth() > 0) return Targeting.Hit.none();
            double radius = rite.num("radius", 6);
            Vec3 at = aim(ctx, rite.num("range", 24), radius * 0.5);
            StillTime.open(ctx, at, radius, (int) Math.round(rite.num("seconds", 3.5) * 20), rite.num("held", 1.15),
                    StillTime.Kind.STASIS, null);
            return Targeting.Hit.none();
        }
    };

    public static final RiteHandler INVERSION = new RiteHandler() {
        @Override
        public Targeting.Hit cast(CastContext ctx, Rite rite) {
            if (ctx.echo() || ctx.depth() > 0) return Targeting.Hit.none();
            double radius = rite.num("radius", 5);
            Vec3 at = aim(ctx, rite.num("range", 24), radius * 0.6);
            Inversion.open(ctx, at, radius, Inversion.snap(ctx.caster().getLookAngle()),
                    (int) Math.round(rite.num("seconds", 7) * 20), rite.num("pull", 0.1));
            return Targeting.Hit.none();
        }
    };

    /**
     * Where a set piece lands: the first creature the aim passes, else just short of the first block, pulled
     * back by {@code back} so a bubble cast at a wall isn't half inside it.
     */
    static Vec3 aim(CastContext ctx, double range, double back) {
        LivingEntity caster = ctx.caster();
        Vec3 eye = caster.getEyePosition();
        Vec3 look = caster.getLookAngle();
        Vec3 end = Targeting.blockEnd(ctx, eye, look, range);
        List<LivingEntity> along = Targeting.alongRay(ctx, eye, end);
        if (!along.isEmpty()) return along.get(0).getBoundingBox().getCenter();
        double dist = Math.max(1.5, eye.distanceTo(end) - back);
        return eye.add(look.scale(Math.min(dist, eye.distanceTo(end))));
    }
}
